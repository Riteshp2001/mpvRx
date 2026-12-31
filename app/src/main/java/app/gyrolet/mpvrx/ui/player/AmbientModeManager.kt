/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * Imported and adapted from mpvEx (app.marlboroadvance.mpvex).
 */

package app.gyrolet.mpvrx.ui.player

import java.util.Locale
import kotlin.math.abs

/**
 * Shader builder for the Halo ambient style (`//!HOOK OUTPUT`), adapted from mpvEx.
 */
object AmbientModeManager {
  private fun glslFloat(
    value: Double,
    fallback: Double = 0.0,
  ): String {
    val finite = if (value.isFinite()) value else fallback
    val normalized = if (abs(finite) < 0.0000005) 0.0 else finite
    val formatted =
      String.format(Locale.US, "%.8f", normalized).trimEnd('0').trimEnd('.')
    return if (formatted.contains('.')) formatted else "$formatted.0"
  }

  /**
   * Builds a smooth ambient GLSL shader using spatially fixed 4-quadrant sampling
   * (8 bilinear fetches total, 2 per quadrant) with smoothstep interpolation, early distance
   * culling, highp precision throughout, gamut-safe clamping, and screen-space IGN debanding.
   */
  fun buildAmbientShader(
    sx: Double,
    sy: Double,
    cx: Double = 0.5,
    cy: Double = 0.5,
    @Suppress("UNUSED_PARAMETER") samples: Int = 8,
    satBoost: Float = 1.3f,
    intensity: Float = 0.30f,
    fadeCurve: Float = 2.5f,
  ): String {
    val safeSx = if (sx.isFinite() && sx > 0.0001) sx else 1.0
    val safeSy = if (sy.isFinite() && sy > 0.0001) sy else 1.0
    val glslSx = glslFloat(safeSx, fallback = 1.0)
    val glslSy = glslFloat(safeSy, fallback = 1.0)
    val glslCx = glslFloat(cx, fallback = 0.5)
    val glslCy = glslFloat(cy, fallback = 0.5)
    val glslSatBoost = glslFloat(satBoost.toDouble().coerceAtLeast(0.0), fallback = 1.3)
    val glslIntensity = glslFloat(intensity.toDouble().coerceAtLeast(0.0), fallback = 0.30)
    val glslFadeCurve = glslFloat(fadeCurve.toDouble().coerceAtLeast(0.0), fallback = 2.5)

    return """
//!HOOK OUTPUT
//!BIND HOOKED
//!DESC Halo Ambient Mode (Smooth Dynamic Bilinear Field)

#ifndef GL_ES
#define highp
#endif

#define SCALE_X    $glslSx
#define SCALE_Y    $glslSy
#define CENTER_X   $glslCx
#define CENTER_Y   $glslCy

// Fast screen-space Interleaved Gradient Noise for 8-bit panel debanding
highp float ign(highp vec2 p) {
    highp vec3 magic = vec3(0.06711056, 0.00583715, 52.9829189);
    return fract(magic.z * fract(dot(p, magic.xy)));
}

vec4 hook() {
    highp vec2 uv = HOOKED_pos;
    highp vec2 safe_size = max(HOOKED_size, vec2(1.0));
    highp vec2 video_uv = (uv - vec2(CENTER_X, CENTER_Y)) * vec2(SCALE_X, SCALE_Y) + 0.5;

    // Return video pixel immediately if inside video bounds
    if (video_uv.x >= 0.0 && video_uv.x <= 1.0 &&
        video_uv.y >= 0.0 && video_uv.y <= 1.0) {
        highp vec2 half_texel = vec2(0.5) / safe_size;
        return HOOKED_tex(clamp(video_uv, half_texel, vec2(1.0) - half_texel));
    }

    // Distance from the nearest video edge
    highp vec2 edge_uv = clamp(video_uv, 0.0, 1.0);
    highp float dist = length(video_uv - edge_uv);

    // Early out: smooth exponential fade below 8-bit visibility skips all 8 corner fetches
    if (dist >= 2.4) {
        return vec4(0.0, 0.0, 0.0, 1.0);
    }
    highp float fade = exp(-dist * $glslFadeCurve);
    if (fade * $glslIntensity < 0.0015) {
        return vec4(0.0, 0.0, 0.0, 1.0);
    }

    // 8 total texture fetches across the 4 corners/quadrants (2 taps each).
    // Inset 18%-28% to avoid hardcoded black borders and corner channel watermarks.
    highp vec3 col_tl = (HOOKED_tex(vec2(0.18, 0.20)).rgb +
                         HOOKED_tex(vec2(0.28, 0.28)).rgb) * 0.5;

    highp vec3 col_tr = (HOOKED_tex(vec2(0.82, 0.20)).rgb +
                         HOOKED_tex(vec2(0.72, 0.28)).rgb) * 0.5;

    highp vec3 col_bl = (HOOKED_tex(vec2(0.18, 0.80)).rgb +
                         HOOKED_tex(vec2(0.28, 0.72)).rgb) * 0.5;

    highp vec3 col_br = (HOOKED_tex(vec2(0.82, 0.80)).rgb +
                         HOOKED_tex(vec2(0.72, 0.72)).rgb) * 0.5;

    // Smoothstep bilinear interpolation: each quadrant contributes a smooth dynamic color gradient
    highp vec2 s = smoothstep(0.0, 1.0, edge_uv);
    highp vec3 col_top = mix(col_tl, col_tr, s.x);
    highp vec3 col_bot = mix(col_bl, col_br, s.x);
    highp vec3 avg_color = mix(col_top, col_bot, s.y);

    // Boost saturation slightly while clamping to [0, 1] to avoid negative RGB on wide-gamut surfaces
    highp float luma = dot(avg_color, vec3(0.2126, 0.7152, 0.0722));
    avg_color = clamp(mix(vec3(luma), avg_color, $glslSatBoost), 0.0, 1.0);

    // Scale brightness and exponential falloff
    avg_color *= $glslIntensity * fade;

    // Debanding: high-precision screen-space dither noise to eliminate color banding
    highp float dither = (ign(uv * safe_size) - 0.5) * 0.004;
    avg_color = clamp(avg_color + dither, 0.0, 1.0);

    return vec4(avg_color, 1.0);
}
      """.trimIndent()
  }
}
