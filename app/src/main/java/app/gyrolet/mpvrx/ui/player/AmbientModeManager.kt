/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * Imported and adapted from mpvEx (app.marlboroadvance.mpvex).
 */

package app.gyrolet.mpvrx.ui.player

import java.util.Locale
import kotlin.math.abs

/**
 * Shader builder for the YouTube 2 ambient style (`//!HOOK OUTPUT`), adapted from mpvEx.
 */
object AmbientModeManager {
  private fun glslFloat(value: Double): String {
    val normalized = if (abs(value) < 0.0000005) 0.0 else value
    val formatted =
      String.format(Locale.US, "%.8f", normalized).trimEnd('0').trimEnd('.')
    return if (formatted.contains('.')) formatted else "$formatted.0"
  }

  /**
   * Builds a YouTube-style ambient GLSL shader using spatially fixed 4-quadrant sampling
   * (8 bilinear fetches total, 2 per quadrant) with smoothstep interpolation, early distance
   * culling, highp precision throughout, and screen-space IGN debanding.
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
    val glslSx = glslFloat(sx)
    val glslSy = glslFloat(sy)
    val glslCx = glslFloat(cx)
    val glslCy = glslFloat(cy)
    val glslSatBoost = glslFloat(satBoost.toDouble())
    val glslIntensity = glslFloat(intensity.toDouble())
    val glslFadeCurve = glslFloat(fadeCurve.toDouble())

    return """
//!HOOK OUTPUT
//!BIND HOOKED
//!DESC YouTube-Style Ambient Mode (Smooth Dynamic Bilinear Field)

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
    highp vec2 video_uv = (uv - vec2(CENTER_X, CENTER_Y)) * vec2(SCALE_X, SCALE_Y) + 0.5;

    // Return video pixel immediately if inside video bounds
    if (video_uv.x >= 0.0 && video_uv.x <= 1.0 &&
        video_uv.y >= 0.0 && video_uv.y <= 1.0) {
        highp vec2 half_texel = vec2(0.5) / HOOKED_size;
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

    // Smoothstep bilinear interpolation: both sides have separate dynamic colors with silky-smooth gradient
    highp vec2 s = smoothstep(0.0, 1.0, edge_uv);
    highp vec3 col_top = mix(col_tl, col_tr, s.x);
    highp vec3 col_bot = mix(col_bl, col_br, s.x);
    highp vec3 avg_color = mix(col_top, col_bot, s.y);

    // Boost saturation slightly for vibrant glow (YouTube ambient style)
    highp float luma = dot(avg_color, vec3(0.2126, 0.7152, 0.0722));
    avg_color = mix(vec3(luma), avg_color, $glslSatBoost);

    // Scale brightness and exponential falloff
    avg_color *= $glslIntensity * fade;

    // Debanding: high-precision screen-space dither noise to eliminate color banding
    highp float dither = (ign(uv * HOOKED_size) - 0.5) * 0.004;
    avg_color = clamp(avg_color + dither, 0.0, 1.0);

    return vec4(avg_color, 1.0);
}
      """.trimIndent()
  }
}
