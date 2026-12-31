/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as published
 * by the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package app.gyrolet.mpvrx.ui.player

import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cbrt
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sign
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Builds the 1:1 GLSL shader implementation of Smoovie's Warm Glow (`warm_glow.cpp`) colour grade
 * for the `Color Temperature` post-processing preset.
 *
 * Operates at `//!HOOK OUTPUT` (display-encoded Rec.709 / gamma 2.2 `[0, 1]`, matching
 * `warm_glow.cpp`'s presenter transfer curve on both SDR and tone-mapped HDR), BEFORE any Ambient
 * Mode `//!HOOK OUTPUT` pass appended afterward.
 *
 * To avoid Adreno/mobile Vulkan fragment timeouts from per-pixel 360-entry array indexing and
 * iterative OKLab gamut bisection, the transform for `(kelvin, tint, skinProtect)` is baked on CPU
 * into a 2D-tiled `33x33x33` (`1089x33`) `rgba16f` `//!TEXTURE` LUT with linear filtering and
 * sampled in two hardware `textureLod` taps per pixel.
 */
object ColorTemperatureShaderBuilder {
  const val DEFAULT_STRENGTH = 1.0f
  const val DEFAULT_TEMPERATURE_K = 5300.0f
  const val DEFAULT_TINT = 0.2f
  const val DEFAULT_SKIN_PROTECT = 0.6f

  private const val MIN_TEMPERATURE_K = 4000.0f
  private const val MAX_TEMPERATURE_K = 25000.0f
  private const val D65_KELVIN = 6504.0f
  private const val DEG_TO_RAD = PI / 180.0

  internal const val LUT_SIZE = 33
  internal const val LUT_SLICE_WIDTH = LUT_SIZE * LUT_SIZE
  private const val LUT_CACHE_CAPACITY = 4
  private val HEX_CHARS = "0123456789abcdef".toCharArray()

  // sRGB / BT.709 primaries <-> CIE XYZ (D65) & Bradford chromatic adaptation matrices.
  private val RGB_TO_XYZ =
    doubleArrayOf(0.4124564, 0.3575761, 0.1804375, 0.2126729, 0.7151522, 0.0721750, 0.0193339, 0.1191920, 0.9503041)
  private val XYZ_TO_RGB =
    doubleArrayOf(
      3.2404542,
      -1.5371385,
      -0.4985314,
      -0.9692660,
      1.8760108,
      0.0415560,
      0.0556434,
      -0.2040259,
      1.0572252,
    )
  private val BRADFORD =
    doubleArrayOf(0.8951, 0.2664, -0.1614, -0.7502, 1.7135, 0.0367, 0.0389, -0.0685, 1.0296)
  private val BRADFORD_INV =
    doubleArrayOf(
      0.9869929,
      -0.1470543,
      0.1599627,
      0.4323053,
      0.5183603,
      0.0492912,
      -0.0085287,
      0.0400428,
      0.9684867,
    )

  private data class LutKey(
    val kelvinTenths: Int,
    val tintThousandths: Int,
    val skinThousandths: Int,
  )

  private val lutCacheLock = Any()
  private val lutHexCache =
    object : LinkedHashMap<LutKey, String>(LUT_CACHE_CAPACITY + 1, 0.75f, true) {
      override fun removeEldestEntry(eldest: MutableMap.MutableEntry<LutKey, String>): Boolean =
        size > LUT_CACHE_CAPACITY
    }

  /**
   * 360 OKLab gamut-cusp lightness entries (`0..359` deg), precomputed once identically to
   * `warm_glow.cpp::cusps()`.
   */
  private val cuspLightnessTable: FloatArray by lazy { computeCuspLightnessTable() }

  fun build(p: PostProcessingParams): String {
    val strength = p.ctStrength.coerceIn(0.0f, 1.0f)
    if (strength <= 0.0001f) {
      return """
//!HOOK OUTPUT
//!BIND HOOKED
//!DESC Color Temperature - Warm Glow (Pass-Through)

vec4 hook() {
    return HOOKED_tex(HOOKED_pos);
}
        """.trimIndent()
    }

    val kelvin =
      (if (p.ctAdvancedMode) p.ctTemperature else DEFAULT_TEMPERATURE_K)
        .coerceIn(MIN_TEMPERATURE_K, MAX_TEMPERATURE_K)
    val tint =
      (if (p.ctAdvancedMode) p.ctTint else DEFAULT_TINT)
        .coerceIn(-4.0f, 4.0f)
    val skinProtect =
      (if (p.ctAdvancedMode) p.ctSkinProtect else DEFAULT_SKIN_PROTECT)
        .coerceIn(0.0f, 1.0f)

    val lutHex = getOrComputeLutHex(kelvin.toDouble(), tint.toDouble(), skinProtect.toDouble())
    val strengthStr = formatFloat(strength)

    // Sample WG_LUT directly via textureLod: vo=gpu binds //!TEXTURE blocks as a raw
    // uniform sampler2D without generating *_tex() macros, while libplacebo (vo=gpu-next)
    // defines WG_LUT_tex(pos) as textureLod(WG_LUT, pos, 0.0).
    return buildString(lutHex.length + 1024) {
      append("//!TEXTURE WG_LUT\n")
      append("//!SIZE ")
      append(LUT_SLICE_WIDTH)
      append(' ')
      append(LUT_SIZE)
      append('\n')
      append("//!FORMAT rgba16f\n")
      append("//!FILTER LINEAR\n")
      append("//!BORDER CLAMP\n")
      append(lutHex)
      append('\n')
      append(
        """
//!HOOK OUTPUT
//!BIND HOOKED
//!BIND WG_LUT
//!DESC Color Temperature - Warm Glow (mpvRx)

#ifdef GL_ES
precision highp float;
#endif

#define CT_STRENGTH $strengthStr

vec4 hook() {
    vec4 orig = HOOKED_tex(HOOKED_pos);
    if (max(orig.r, max(orig.g, orig.b)) <= 1e-6) {
        return orig;
    }

    vec3 c = clamp(orig.rgb, 0.0, 1.0);
    float bz = c.b * 32.0;
    float b0 = floor(bz);
    float b1 = min(b0 + 1.0, 32.0);
    float fb = bz - b0;
    float rx = 0.5 + c.r * 32.0;
    float u0 = (b0 * 33.0 + rx) * (1.0 / 1089.0);
    float u1 = (b1 * 33.0 + rx) * (1.0 / 1089.0);
    float v = (0.5 + c.g * 32.0) * (1.0 / 33.0);

    vec3 graded = mix(
        textureLod(WG_LUT, vec2(u0, v), 0.0).rgb,
        textureLod(WG_LUT, vec2(u1, v), 0.0).rgb,
        fb
    );
    return vec4(mix(orig.rgb, graded, CT_STRENGTH), orig.a);
}
        """.trimIndent(),
      )
      append('\n')
    }
  }

  private fun getOrComputeLutHex(
    kelvin: Double,
    tint: Double,
    skinProtect: Double,
  ): String {
    val key =
      LutKey(
        kelvinTenths = (kelvin * 10.0).roundToInt(),
        tintThousandths = (tint * 1000.0).roundToInt(),
        skinThousandths = (skinProtect * 1000.0).roundToInt(),
      )
    synchronized(lutCacheLock) {
      lutHexCache[key]?.let { return it }
    }
    val computed = encodeLutHex(key.kelvinTenths / 10.0, key.tintThousandths / 1000.0, key.skinThousandths / 1000.0)
    synchronized(lutCacheLock) {
      lutHexCache.putIfAbsent(key, computed)
      return lutHexCache[key] ?: computed
    }
  }

  internal fun encodeLutHex(
    kelvin: Double,
    tint: Double,
    skinProtect: Double,
  ): String {
    val cusps = cuspLightnessTable
    val wbMain = whiteBalanceMatrix(kelvin, tint)
    val wbSkin = whiteBalanceMatrix(D65_KELVIN + (kelvin - D65_KELVIN) * 0.2, tint * 0.2)

    val lin = DoubleArray(3)
    val labMain = DoubleArray(3)
    val labOrig = DoubleArray(3)
    val labSkin = DoubleArray(3)
    val outRgb = FloatArray(3)

    // 1089 * 33 texels * 4 float32s * 8 hex chars = 1,149,984 hex chars (574,992 bytes).
    // mpv/libplacebo //!FORMAT rgba16f expects IEEE-754 float32 upload data (16 bytes/texel).
    val hex = StringBuilder(LUT_SLICE_WIDTH * LUT_SIZE * 32)
    val invMax = 1.0 / (LUT_SIZE - 1)

    for (gi in 0 until LUT_SIZE) {
      val g = gi * invMax
      for (bi in 0 until LUT_SIZE) {
        val b = bi * invMax
        for (ri in 0 until LUT_SIZE) {
          val r = ri * invMax
          evaluatePixel(
            r = r,
            g = g,
            b = b,
            wbMain = wbMain,
            wbSkin = wbSkin,
            skinProtect = skinProtect,
            cusps = cusps,
            lin = lin,
            labMain = labMain,
            labOrig = labOrig,
            labSkin = labSkin,
            outRgb = outRgb,
          )
          appendFloatHex(hex, outRgb[0])
          appendFloatHex(hex, outRgb[1])
          appendFloatHex(hex, outRgb[2])
          // Little-endian IEEE-754 float32 1.0f = 0x3F800000 -> "0000803f".
          hex.append("0000803f")
        }
      }
    }
    return hex.toString()
  }

  internal fun evaluatePixel(
    r: Double,
    g: Double,
    b: Double,
    wbMain: DoubleArray,
    wbSkin: DoubleArray,
    skinProtect: Double,
    cusps: FloatArray,
    lin: DoubleArray,
    labMain: DoubleArray,
    labOrig: DoubleArray,
    labSkin: DoubleArray,
    outRgb: FloatArray,
  ) {
    if (max(r, max(g, b)) <= 1e-6) {
      outRgb[0] = r.toFloat()
      outRgb[1] = g.toFloat()
      outRgb[2] = b.toFloat()
      return
    }
    lin[0] = dec22(r)
    lin[1] = dec22(g)
    lin[2] = dec22(b)

    gradeOne(
      lin0 = lin,
      wb = wbMain,
      sat = 0.03,
      vib = 0.10,
      shA = 0.008,
      shB = 0.012,
      hiA = 0.004,
      hiB = 0.020,
      hueSatG = -0.10,
      hueSatB = -0.18,
      hueShiftG = -6.0,
      outLab = labMain,
    )

    if (skinProtect > 1e-6) {
      toOklab(lin[0], lin[1], lin[2], labOrig)
      val w = skinProtect * skinWeight(labOrig[0], labOrig[1], labOrig[2])
      if (w > 0.0) {
        gradeOne(
          lin0 = lin,
          wb = wbSkin,
          sat = 0.015,
          vib = 0.035,
          shA = 0.002,
          shB = 0.003,
          hiA = 0.001,
          hiB = 0.005,
          hueSatG = -0.025,
          hueSatB = -0.045,
          hueShiftG = 0.0,
          outLab = labSkin,
        )
        labMain[0] += (labSkin[0] - labMain[0]) * w
        labMain[1] += (labSkin[1] - labMain[1]) * w
        labMain[2] += (labSkin[2] - labMain[2]) * w
      }
    }

    gamutMap(labMain[0], labMain[1], labMain[2], cusps, outRgb)
    outRgb[0] = enc22(outRgb[0].toDouble()).toFloat()
    outRgb[1] = enc22(outRgb[1].toDouble()).toFloat()
    outRgb[2] = enc22(outRgb[2].toDouble()).toFloat()
  }

  private fun gradeOne(
    lin0: DoubleArray,
    wb: DoubleArray,
    sat: Double,
    vib: Double,
    shA: Double,
    shB: Double,
    hiA: Double,
    hiB: Double,
    hueSatG: Double,
    hueSatB: Double,
    hueShiftG: Double,
    outLab: DoubleArray,
  ) {
    val wr = max(wb[0] * lin0[0] + wb[1] * lin0[1] + wb[2] * lin0[2], 0.0)
    val wg = max(wb[3] * lin0[0] + wb[4] * lin0[1] + wb[5] * lin0[2], 0.0)
    val wbCh = max(wb[6] * lin0[0] + wb[7] * lin0[1] + wb[8] * lin0[2], 0.0)

    toOklab(wr, wg, wbCh, outLab)
    val l0 = outLab[0]
    val x = l0.coerceIn(0.0, 1.0)
    var lightness = x + 4.0 * (-0.05) * (x - 0.45) * x * (1.0 - x)
    val toe = smoothstep(0.0, 0.16, lightness)
    lightness += 0.014 * toe * (1.0 - lightness)

    val ck = sqrt(max(lightness, 1e-4) / max(l0, 1e-4)).coerceIn(0.6, 1.6)
    val a0 = outLab[1] * ck
    val b0 = outLab[2] * ck
    var chroma = hypot(a0, b0)
    var hue = if (chroma > 1e-8) atan2(b0, a0) else 0.0
    val hd = hue / DEG_TO_RAD

    chroma *= (1.0 + sat)
    val muted = 1.0 - smoothstep(0.0, 0.20, chroma)
    chroma *= (1.0 + vib * (0.35 + 0.65 * muted))
    chroma *= (1.0 + hueCurve(hueSatG, hueSatB, hd))
    chroma = max(chroma, 0.0)

    if (hueShiftG != 0.0) {
      hue += hueCurve(hueShiftG, 0.0, hd) * DEG_TO_RAD
    }

    val ws = (1.0 - lightness) * (1.0 - lightness) * toe
    val wh = lightness * lightness
    outLab[0] = lightness
    outLab[1] = chroma * cos(hue) + shA * ws + hiA * wh
    outLab[2] = chroma * sin(hue) + shB * ws + hiB * wh
  }

  private fun hueCurve(
    vG: Double,
    vB: Double,
    hDeg: Double,
  ): Double {
    val h = ((hDeg % 360.0) + 360.0) % 360.0
    val hh = if (h < 29.23) h + 360.0 else h
    if (hh < 109.77) return 0.0
    if (hh < 142.50) return vG * smoothstep(0.0, 1.0, (hh - 109.77) / 32.73)
    if (hh < 194.77) return vG * (1.0 - smoothstep(0.0, 1.0, (hh - 142.50) / 52.27))
    if (hh < 264.05) return vB * smoothstep(0.0, 1.0, (hh - 194.77) / 69.28)
    if (hh < 328.36) return vB * (1.0 - smoothstep(0.0, 1.0, (hh - 264.05) / 64.31))
    return 0.0
  }

  private fun skinWeight(
    lightness: Double,
    a: Double,
    b: Double,
  ): Double {
    val chroma = hypot(a, b)
    val h = if (chroma > 1e-8) atan2(b, a) / DEG_TO_RAD else 0.0
    val modVal = (((h - 58.0 + 180.0) % 360.0) + 360.0) % 360.0 - 180.0
    val dh = abs(modVal)
    val wh = 1.0 - smoothstep(16.0, 36.0, dh)
    val wc = smoothstep(0.018, 0.04, chroma) * (1.0 - smoothstep(0.15, 0.21, chroma))
    val wl = smoothstep(0.28, 0.42, lightness) * (1.0 - smoothstep(0.93, 0.99, lightness))
    return wh * wc * wl
  }

  private fun cuspL(
    h: Double,
    cusps: FloatArray,
  ): Double {
    val d = ((h / DEG_TO_RAD) % 360.0 + 360.0) % 360.0
    val fl = floor(d)
    val frac = d - fl
    val i0 = fl.toInt() % 360
    val i1 = (i0 + 1) % 360
    val c0 = cusps[i0].toDouble()
    val c1 = cusps[i1].toDouble()
    return c0 + (c1 - c0) * frac
  }

  private fun gamutMap(
    lIn: Double,
    a: Double,
    b: Double,
    cusps: FloatArray,
    outRgb: FloatArray,
  ) {
    val lightness = lIn.coerceIn(0.0, 1.0)
    val chroma = hypot(a, b)
    if (chroma < 1e-6) {
      fromOklab(lightness, 0.0, 0.0, outRgb)
      outRgb[0] = outRgb[0].coerceIn(0.0f, 1.0f)
      outRgb[1] = outRgb[1].coerceIn(0.0f, 1.0f)
      outRgb[2] = outRgb[2].coerceIn(0.0f, 1.0f)
      return
    }
    val h = atan2(b, a)
    val ca = cos(h)
    val sa = sin(h)
    val l0 = lightness + (cuspL(h, cusps) - lightness) * 0.5
    val dL = lightness - l0

    val p1L = l0 + dL
    val in1 = p1L in 0.0..1.0 && fromOklabInGamut(p1L, chroma * ca, chroma * sa)
    val knee = 0.92
    val hiLimit = 1.0 / knee
    val pkL = l0 + hiLimit * dL
    val pkC = hiLimit * chroma
    val inK = in1 && pkL in 0.0..1.0 && fromOklabInGamut(pkL, pkC * ca, pkC * sa)

    var s = 1.0
    if (!(in1 && inK)) {
      var lo = if (in1) 1.0 else 0.0
      var hi = if (in1) hiLimit else 1.0
      val steps = if (in1) 14 else 20
      for (i in 0 until steps) {
        val mid = 0.5 * (lo + hi)
        val pmL = l0 + mid * dL
        val pmC = mid * chroma
        if (pmL in 0.0..1.0 && fromOklabInGamut(pmL, pmC * ca, pmC * sa)) {
          lo = mid
        } else {
          hi = mid
        }
      }
      val d = 1.0 / max(lo, 1e-4)
      val dk = if (d <= knee) d else knee + (1.0 - knee) * safeTanh((d - knee) / (1.0 - knee))
      s = dk / d
    }

    fromOklab(l0 + s * dL, (s * chroma) * ca, (s * chroma) * sa, outRgb)
    outRgb[0] = outRgb[0].coerceIn(0.0f, 1.0f)
    outRgb[1] = outRgb[1].coerceIn(0.0f, 1.0f)
    outRgb[2] = outRgb[2].coerceIn(0.0f, 1.0f)
  }

  private fun toOklab(
    r: Double,
    g: Double,
    b: Double,
    out: DoubleArray,
  ) {
    val l = cbrt(max(0.0, 0.4122214708 * r + 0.5363325363 * g + 0.0514459929 * b))
    val m = cbrt(max(0.0, 0.2119034982 * r + 0.6806995451 * g + 0.1073969566 * b))
    val s = cbrt(max(0.0, 0.0883024619 * r + 0.2817188376 * g + 0.6299787005 * b))
    out[0] = 0.2104542553 * l + 0.7936177850 * m - 0.0040720468 * s
    out[1] = 1.9779984951 * l - 2.4285922050 * m + 0.4505937099 * s
    out[2] = 0.0259040371 * l + 0.7827717662 * m - 0.8086757660 * s
  }

  private fun fromOklab(
    l: Double,
    a: Double,
    b: Double,
    outRgb: FloatArray,
  ) {
    val lmsL = l + 0.3963377774 * a + 0.2158037573 * b
    val lmsM = l - 0.1055613458 * a - 0.0638541728 * b
    val lmsS = l - 0.0894841775 * a - 1.2914855480 * b
    val lc = lmsL * lmsL * lmsL
    val mc = lmsM * lmsM * lmsM
    val sc = lmsS * lmsS * lmsS
    outRgb[0] = (4.0767416621 * lc - 3.3077115913 * mc + 0.2309699292 * sc).toFloat()
    outRgb[1] = (-1.2684380046 * lc + 2.6097574011 * mc - 0.3413193965 * sc).toFloat()
    outRgb[2] = (-0.0041960863 * lc - 0.7034186147 * mc + 1.7076147010 * sc).toFloat()
  }

  private fun dec22(v: Double): Double = if (v <= 0.0) 0.0 else v.pow(2.2)

  private fun enc22(v: Double): Double = if (v <= 0.0) 0.0 else v.pow(1.0 / 2.2)

  private fun smoothstep(
    e0: Double,
    e1: Double,
    x: Double,
  ): Double {
    val t = ((x - e0) / (e1 - e0)).coerceIn(0.0, 1.0)
    return t * t * (3.0 - 2.0 * t)
  }

  private fun safeTanh(x: Double): Double {
    if (abs(x) > 10.0) return x.sign
    val e2 = exp(2.0 * x)
    return (e2 - 1.0) / (e2 + 1.0)
  }

  /**
   * Encodes a finite IEEE-754 float32 as 8 lowercase little-endian hex characters for
   * `//!TEXTURE` upload.
   */
  private fun appendFloatHex(
    sb: StringBuilder,
    value: Float,
  ) {
    var bits = (if (value.isFinite()) value else 0.0f).toRawBits()
    repeat(4) {
      val b = bits and 0xFF
      sb.append(HEX_CHARS[b ushr 4]).append(HEX_CHARS[b and 0xF])
      bits = bits ushr 8
    }
  }

  private fun formatFloat(v: Float): String {
    val str = String.format(Locale.US, "%.6f", v)
    return if (str.contains('.')) str.trimEnd('0').trimEnd('.').let { if ('.' !in it) "$it.0" else it } else "$str.0"
  }

  internal fun whiteXyz(
    kelvin: Double,
    tint: Double,
  ): DoubleArray {
    val t = kelvin.coerceIn(MIN_TEMPERATURE_K.toDouble(), MAX_TEMPERATURE_K.toDouble())
    val x =
      if (t <= 7000.0) {
        -4.6070e9 / (t * t * t) + 2.9678e6 / (t * t) + 0.09911e3 / t + 0.244063
      } else {
        -2.0064e9 / (t * t * t) + 1.9018e6 / (t * t) + 0.24748e3 / t + 0.237040
      }
    val y = -3.0 * x * x + 2.870 * x - 0.275 - tint * 0.012
    return doubleArrayOf(x / y, 1.0, (1.0 - x - y) / y)
  }

  internal fun whiteBalanceMatrix(
    kelvin: Double,
    tint: Double,
  ): DoubleArray {
    val d65 = whiteXyz(D65_KELVIN.toDouble(), 0.0)
    val dst = whiteXyz(kelvin, tint)
    val a = mulMat3Vec3(BRADFORD, d65)
    val b = mulMat3Vec3(BRADFORD, dst)
    val gain = doubleArrayOf(b[0] / a[0], 0.0, 0.0, 0.0, b[1] / a[1], 0.0, 0.0, 0.0, b[2] / a[2])
    return mulMat3(XYZ_TO_RGB, mulMat3(BRADFORD_INV, mulMat3(gain, mulMat3(BRADFORD, RGB_TO_XYZ))))
  }

  private fun mulMat3Vec3(
    m: DoubleArray,
    v: DoubleArray,
  ): DoubleArray =
    doubleArrayOf(
      m[0] * v[0] + m[1] * v[1] + m[2] * v[2],
      m[3] * v[0] + m[4] * v[1] + m[5] * v[2],
      m[6] * v[0] + m[7] * v[1] + m[8] * v[2],
    )

  private fun mulMat3(
    a: DoubleArray,
    b: DoubleArray,
  ): DoubleArray {
    val r = DoubleArray(9)
    for (i in 0 until 3) {
      for (j in 0 until 3) {
        r[i * 3 + j] = a[i * 3] * b[j] + a[i * 3 + 1] * b[3 + j] + a[i * 3 + 2] * b[6 + j]
      }
    }
    return r
  }

  private fun fromOklabInGamut(
    l: Double,
    a: Double,
    b: Double,
  ): Boolean {
    val lmsL = l + 0.3963377774 * a + 0.2158037573 * b
    val lmsM = l - 0.1055613458 * a - 0.0638541728 * b
    val lmsS = l - 0.0894841775 * a - 1.2914855480 * b
    val lc = lmsL * lmsL * lmsL
    val mc = lmsM * lmsM * lmsM
    val sc = lmsS * lmsS * lmsS
    val r = 4.0767416621 * lc - 3.3077115913 * mc + 0.2309699292 * sc
    val g = -1.2684380046 * lc + 2.6097574011 * mc - 0.3413193965 * sc
    val blue = -0.0041960863 * lc - 0.7034186147 * mc + 1.7076147010 * sc
    val eps = 1e-4
    return r >= -eps && g >= -eps && blue >= -eps && r <= 1.0 + eps && g <= 1.0 + eps && blue <= 1.0 + eps
  }

  private fun maxChromaAt(
    lightness: Double,
    ca: Double,
    sa: Double,
  ): Double {
    var lo = 0.0
    var hi = 0.5
    for (i in 0 until 18) {
      val mid = 0.5 * (lo + hi)
      if (fromOklabInGamut(lightness, mid * ca, mid * sa)) {
        lo = mid
      } else {
        hi = mid
      }
    }
    return lo
  }

  internal fun computeCuspLightnessTable(): FloatArray {
    val table = FloatArray(360)
    for (d in 0 until 360) {
      val h = d * DEG_TO_RAD
      val ca = cos(h)
      val sa = sin(h)
      var lo = 0.02
      var hi = 0.999
      for (i in 0 until 40) {
        val m1 = lo + (hi - lo) / 3.0
        val m2 = hi - (hi - lo) / 3.0
        if (maxChromaAt(m1, ca, sa) < maxChromaAt(m2, ca, sa)) {
          lo = m1
        } else {
          hi = m2
        }
      }
      table[d] = (0.5 * (lo + hi)).toFloat()
    }
    return table
  }
}
