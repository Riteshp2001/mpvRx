//!PARAM psat_amount
//!TYPE float
//!MINIMUM -100.0
//!MAXIMUM 100.0
0.0

//!PARAM psat_trc
//!TYPE float
//!MINIMUM 0.0
//!MAXIMUM 5.0
0.0

//!PARAM psat_prim
//!TYPE float
//!MINIMUM 0.0
//!MAXIMUM 2.0
0.0

//!HOOK OUTPUT
//!BIND HOOKED
//!DESC Perceptual Oklab Saturation & Soft Gamut Compression
//!WHEN psat_amount psat_amount * 0 >

/*
 * perceptual_saturation.glsl
 * ---------------------------------------------------------------------------
 * Single-pass, zero-extra-texture-lookup perceptual saturation & vibrance
 * shader calibrated for mobile Adreno/Mali GPUs across both mpv backends:
 *   - vo=gpu      (video/out/gpu/user_shaders.c)
 *   - vo=gpu-next (libplacebo/src/shaders/custom_mpv.c)
 *
 * NOTE on mpv user-shader directive ordering:
 *   All PARAM blocks must precede HOOK blocks because parse_hook() rejects
 *   PARAM commands, and BIND HOOKED must be declared so vo=gpu-next and vo=gpu
 *   provide HOOKED_tex(HOOKED_pos).
 *
 * Why native mpv `--saturation` distorts the image:
 *   Both vo=gpu (mp_get_csp_matrix) and vo=gpu-next (pl_color_repr_decode ->
 *   apply_hue_sat) scale [Cb, Cr] before EOTF linearization in non-linear
 *   Y'CbCr. Because OETF gamma is concave, pushing R/G/B symmetrically in Y'CbCr
 *   lowers true linear luminance Y (darker saturated regions, crushed shadow
 *   contrast), triggers Abney hue twist (blues -> violet, yellows -> orange),
 *   and hard-clips RGB channels out of gamut.
 *
 * Pipeline executed here in OUTPUT (post-upscale, post-tone-map, pre-dither):
 *   1. Exact EOTF decode per active output transfer (Gamma 2.2 / sRGB /
 *      BT.1886 / SMPTE ST 2084 PQ / ARIB STD-B67 HLG / Linear), with guarded
 *      positive power bases to prevent log2(0) NaN on mobile drivers.
 *   2. Grayscale fast-path exit for exact bit-identity on neutral ramps.
 *   3. Exact primary-specific transformation into Oklab (BT.709, Display-P3,
 *      BT.2020) -> perceptual chroma scaling with vibrance weighting and subtle
 *      human skin-tone attenuation around ~54 deg low-chroma Oklab angles.
 *   4. Iterative 7-step bisection + damped secant search along the constant
 *      Oklab lightness & iso-hue ray, re-normalizing every sample to exact
 *      initial linear luminance Y0 = dot(Yw, RGB), to find the physical gamut
 *      wall s_max inside [0, peak]^3.
 *   5. C1 monotonic hyperbolic roll-off: s_out = 1 + (H * gain) / (H + gain),
 *      H = max(s_max - 1, 0), preventing hue twist and flat highlight clipping.
 *   6. Exact OETF re-encoding matching `psat_trc`.
 */

// ITU-R BT.2408 HDR PQ diffuse reference white (203 cd/m^2): peak 10000 nits
// normalizes to 10000.0 / 203.0 so 1.0 matches SDR diffuse paper white.
const float PSAT_PQ_PEAK = 10000.0 / 203.0;
const float PSAT_PQ_M1   = 2610.0 / 16384.0;
const float PSAT_PQ_M2   = 2523.0 / 32.0;
const float PSAT_PQ_C1   = 3424.0 / 4096.0;
const float PSAT_PQ_C2   = 2413.0 / 128.0;
const float PSAT_PQ_C3   = 2392.0 / 128.0;

const float PSAT_HLG_A   = 0.17883277;
const float PSAT_HLG_B   = 0.28466892;
const float PSAT_HLG_C   = 0.55991073;

const mat3 PSAT_LMS_TO_OKLAB = mat3(
     0.2104542683,  1.9779985324,  0.0259040425,
     0.7936177747, -2.4285922420,  0.7827717125,
    -0.0040720430,  0.4505937096, -0.8086757549
);

const mat3 PSAT_OKLAB_TO_LMS = mat3(
    1.0000000000,  1.0000000000,  1.0000000000,
    0.3963377774, -0.1055613458, -0.0894841775,
    0.2158037573, -0.0638541728, -1.2914855480
);

// GLSL-portable vector power: never evaluate pow(x, p) with x <= 0.0,
// avoiding exp2(p * log2(0.0)) = NaN under fast-math or speculative select.
vec3 psat_pow3_pos(vec3 v, float p) {
    vec3 pw = pow(max(v, vec3(1e-10)), vec3(p));
    return vec3(
        v.r > 0.0 ? pw.r : 0.0,
        v.g > 0.0 ? pw.g : 0.0,
        v.b > 0.0 ? pw.b : 0.0
    );
}

vec3 psat_srgb_to_linear(vec3 c) {
    vec3 lo = c / 12.92;
    vec3 hi = psat_pow3_pos((c + 0.055) / 1.055, 2.4);
    return vec3(
        c.r <= 0.04045 ? lo.r : hi.r,
        c.g <= 0.04045 ? lo.g : hi.g,
        c.b <= 0.04045 ? lo.b : hi.b
    );
}

vec3 psat_linear_to_srgb(vec3 c) {
    vec3 lo = c * 12.92;
    vec3 hi = 1.055 * psat_pow3_pos(c, 1.0 / 2.4) - 0.055;
    return vec3(
        c.r <= 0.0031308 ? lo.r : hi.r,
        c.g <= 0.0031308 ? lo.g : hi.g,
        c.b <= 0.0031308 ? lo.b : hi.b
    );
}

vec3 psat_pq_to_linear(vec3 n) {
    vec3 t = psat_pow3_pos(n, 1.0 / PSAT_PQ_M2);
    vec3 num = max(t - PSAT_PQ_C1, vec3(0.0));
    vec3 den = max(PSAT_PQ_C2 - PSAT_PQ_C3 * t, vec3(1e-7));
    return psat_pow3_pos(num / den, 1.0 / PSAT_PQ_M1) * PSAT_PQ_PEAK;
}

vec3 psat_linear_to_pq(vec3 l) {
    vec3 y = clamp(l / PSAT_PQ_PEAK, vec3(0.0), vec3(1.0));
    vec3 ym = psat_pow3_pos(y, PSAT_PQ_M1);
    vec3 num = PSAT_PQ_C1 + PSAT_PQ_C2 * ym;
    vec3 den = 1.0 + PSAT_PQ_C3 * ym;
    return psat_pow3_pos(num / den, PSAT_PQ_M2);
}

float psat_hlg_inv_ch(float e) {
    if (e <= 0.5) {
        return (e * e) / 3.0;
    }
    return (exp((e - PSAT_HLG_C) / PSAT_HLG_A) + PSAT_HLG_B) / 12.0;
}

vec3 psat_hlg_to_linear(vec3 c) {
    return vec3(psat_hlg_inv_ch(c.r), psat_hlg_inv_ch(c.g), psat_hlg_inv_ch(c.b));
}

float psat_hlg_fwd_ch(float e) {
    if (e <= (1.0 / 12.0)) {
        return sqrt(max(3.0 * e, 0.0));
    }
    return PSAT_HLG_A * log(max(12.0 * e - PSAT_HLG_B, 1e-7)) + PSAT_HLG_C;
}

vec3 psat_linear_to_hlg(vec3 c) {
    return vec3(psat_hlg_fwd_ch(c.r), psat_hlg_fwd_ch(c.g), psat_hlg_fwd_ch(c.b));
}

vec3 psat_to_linear(vec3 c, float trc) {
    if (trc < 0.5) {
        return psat_pow3_pos(c, 2.2);
    } else if (trc < 1.5) {
        return psat_srgb_to_linear(c);
    } else if (trc < 2.5) {
        return psat_pow3_pos(c, 2.4);
    } else if (trc < 3.5) {
        return psat_pq_to_linear(c);
    } else if (trc < 4.5) {
        return psat_hlg_to_linear(c);
    }
    return max(c, vec3(0.0));
}

vec3 psat_from_linear(vec3 c, float trc) {
    if (trc < 0.5) {
        return psat_pow3_pos(c, 1.0 / 2.2);
    } else if (trc < 1.5) {
        return psat_linear_to_srgb(c);
    } else if (trc < 2.5) {
        return psat_pow3_pos(c, 1.0 / 2.4);
    } else if (trc < 3.5) {
        return psat_linear_to_pq(c);
    } else if (trc < 4.5) {
        return psat_linear_to_hlg(c);
    }
    return c;
}

// Reconstruct linear RGB for Oklab chroma scale `sc` along fixed Oklab
// lightness L0 and opponent direction `delta_r = OKLAB_TO_LMS * (0, a0, b0)`,
// locked to exact initial linear luminance `y0`.
vec3 psat_eval_rgb(
    float l0,
    vec3 delta_r,
    float sc,
    float y0,
    mat3 lms_to_rgb,
    vec3 yw
) {
    vec3 r = vec3(l0) + delta_r * sc;
    vec3 rgb = lms_to_rgb * (r * r * r);
    float ym = dot(yw, rgb);
    if (ym <= 1e-7) {
        return vec3(-1.0);
    }
    return rgb * (y0 / ym);
}

// Returns signed normalized gamut margin (>= 0 iff all channels stay in [0, peak]^3).
float psat_gamut_margin(
    float l0,
    vec3 delta_r,
    float sc,
    float y0,
    float peak,
    mat3 lms_to_rgb,
    vec3 yw
) {
    vec3 rgb = psat_eval_rgb(l0, delta_r, sc, y0, lms_to_rgb, yw);
    float lo_wall = min(rgb.r, min(rgb.g, rgb.b));
    float hi_wall = peak - max(rgb.r, max(rgb.g, rgb.b));
    return min(lo_wall, hi_wall) / max(y0, 0.05);
}

vec4 hook() {
    vec4 color = HOOKED_tex(HOOKED_pos);
    float amount = clamp(psat_amount * 0.01, -1.0, 1.0);
    if (abs(amount) < 1e-4) {
        return color;
    }

    // Clamp bounded signal EOTFs to [0, 1] before linearization to prevent
    // sharp-scaler ring overshoot (> 1.0) from destabilizing PQ/HLG denominators.
    vec3 sig = psat_trc < 4.5
        ? clamp(color.rgb, vec3(0.0), vec3(1.0))
        : max(color.rgb, vec3(0.0));
    vec3 lin0 = max(psat_to_linear(sig, psat_trc), vec3(0.0));

    float peak = 1.0;
    if (psat_trc >= 2.5 && psat_trc < 3.5) {
        peak = PSAT_PQ_PEAK;
    } else if (psat_trc >= 4.5) {
        peak = max(1.0, max(lin0.r, max(lin0.g, lin0.b)));
    }

    // Exact column-major Oklab matrices + CIE Y luminance weights per primaries.
    mat3 rgb_to_lms;
    mat3 lms_to_rgb;
    vec3 yw;
    if (psat_prim < 0.5) {
        // BT.709 / sRGB
        rgb_to_lms = mat3(
            0.4122214695, 0.2119034958, 0.0883024592,
            0.5363325373, 0.6806995506, 0.2817188391,
            0.0514459933, 0.1073969535, 0.6299787017
        );
        lms_to_rgb = mat3(
             4.0767416361, -1.2684379733, -0.0041960761,
            -3.3077115393,  2.6097573493, -0.7034186179,
             0.2309699032, -0.3413193760,  1.7076146941
        );
        yw = vec3(0.2126390059, 0.7151686788, 0.0721923154);
    } else if (psat_prim < 1.5) {
        // Display-P3
        rgb_to_lms = mat3(
            0.4813798527, 0.2288319418, 0.0839457523,
            0.4621183710, 0.6532168194, 0.2241652710,
            0.0565017762, 0.1179512388, 0.6918889767
        );
        lms_to_rgb = mat3(
             3.1277689714, -1.0910090184, -0.0260108019,
            -2.2571357626,  2.4133317103, -0.5080413317,
             0.1293667912, -0.3223226919,  1.5340521336
        );
        yw = vec3(0.2289745641, 0.6917385218, 0.0792869141);
    } else {
        // BT.2020
        rgb_to_lms = mat3(
            0.6167557849, 0.2651330594, 0.1001026295,
            0.3601984012, 0.6358393721, 0.2039065226,
            0.0230458139, 0.0990275685, 0.6959908479
        );
        lms_to_rgb = mat3(
             2.1399067304, -0.8847358358, -0.0485737464,
            -1.2463894938,  2.1632309384, -0.4545031497,
             0.1064827633, -0.2784951026,  1.5030768961
        );
        yw = vec3(0.2627002120, 0.6779980715, 0.0593017165);
    }

    float y0 = dot(yw, lin0);
    float cmax = max(lin0.r, max(lin0.g, lin0.b));
    float cmin = min(lin0.r, min(lin0.g, lin0.b));
    if ((cmax - cmin) <= 1e-6 || y0 <= 1e-7) {
        return color;
    }

    vec3 lms0 = rgb_to_lms * lin0;
    vec3 lms_cbrt = psat_pow3_pos(lms0, 1.0 / 3.0);
    vec3 lab0 = PSAT_LMS_TO_OKLAB * lms_cbrt;
    float L0 = lab0.x;
    float a0 = lab0.y;
    float b0 = lab0.z;
    float C0 = length(vec2(a0, b0));
    if (C0 <= 1e-6) {
        return color;
    }

    // Offset in Oklab's intermediate cbrt(LMS) space along fixed hue (a0, b0).
    vec3 delta_r = PSAT_OKLAB_TO_LMS * vec3(0.0, a0, b0);

    vec3 lin_out;
    if (amount < 0.0) {
        // Desaturation shrinks monotonically toward the neutral luminance axis,
        // guaranteed strictly inside the convex RGB cube without bisection.
        float sc_neg = 1.0 + amount;
        lin_out = psat_eval_rgb(L0, delta_r, sc_neg, y0, lms_to_rgb, yw);
    } else {
        // Adaptive perceptual gain:
        //   - Vibrance factor `vib` lifts pastel & subtle tones more cleanly
        //     than saturated primaries (replicating Adrenalin / Realme OS pop).
        //   - Skin-tone lobe (~54 deg Oklab hue, low/moderate chroma) softly
        //     attenuates boost by up to 45% so faces keep natural warmth while
        //     saturated reds (~29 deg) and vivid oranges stay unaffected.
        float rel_c = C0 / max(L0, 1e-3);
        float vib = 0.52 + 0.68 * (1.0 - smoothstep(0.05, 0.35, rel_c));

        float cos_skin = (a0 * 0.5877852523 + b0 * 0.8090169944) / C0;
        float skin_hue = smoothstep(0.88, 0.98, cos_skin);
        float skin_chr = smoothstep(0.02, 0.055, rel_c) * (1.0 - smoothstep(0.16, 0.24, rel_c));
        float skin_lum = smoothstep(0.20, 0.36, L0) * (1.0 - smoothstep(0.95, 1.05, L0));
        float skin_atten = 0.45 * skin_hue * skin_chr * skin_lum;

        float gain = amount * 1.55 * vib * (1.0 - skin_atten);

        // Locate gamut boundary `s_max` along iso-luminance, iso-hue ray [1.0, 5.0].
        float lo = 1.0;
        float hi = 5.0;
        float m_hi = psat_gamut_margin(L0, delta_r, hi, y0, peak, lms_to_rgb, yw);
        float s_max;
        if (m_hi >= 0.0) {
            s_max = hi;
        } else {
            float m_lo = psat_gamut_margin(L0, delta_r, lo, y0, peak, lms_to_rgb, yw);
            for (int i = 0; i < 7; i++) {
                float mid = 0.5 * (lo + hi);
                float mm = psat_gamut_margin(L0, delta_r, mid, y0, peak, lms_to_rgb, yw);
                if (mm >= 0.0) {
                    lo = mid;
                    m_lo = mm;
                } else {
                    hi = mid;
                    m_hi = mm;
                }
            }
            float denom = m_lo - m_hi;
            float frac = denom > 1e-9 ? clamp(m_lo / denom, 0.0, 1.0) * 0.95 : 0.0;
            s_max = lo + frac * (hi - lo);
        }

        // Smooth C1 hyperbolic chroma roll-off toward s_max (never clips hard).
        float headroom = max(s_max - 1.0, 0.0);
        float s_out = headroom > 1e-6 ? 1.0 + (headroom * gain) / (headroom + gain) : 1.0;

        lin_out = psat_eval_rgb(L0, delta_r, s_out, y0, lms_to_rgb, yw);
    }

    vec3 out_sig = psat_from_linear(clamp(lin_out, vec3(0.0), vec3(peak)), psat_trc);
    if (psat_trc < 4.5) {
        out_sig = clamp(out_sig, vec3(0.0), vec3(1.0));
    }
    return vec4(out_sig, color.a);
}
