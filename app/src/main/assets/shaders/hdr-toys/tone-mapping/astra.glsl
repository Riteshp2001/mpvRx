// Astra, a tone mapping operator designed to preserve the creator's intent
// Output is nonnegative linear BT.2020. Preserve superwhite channels for
// the downstream gamut mapper.

//!PARAM PTS
//!TYPE float
0.0

//!PARAM min_luma
//!TYPE float
0.0

//!PARAM max_luma
//!TYPE float
0.0

//!PARAM max_cll
//!TYPE float
0.0

//!PARAM max_fall
//!TYPE float
0.0

//!PARAM scene_max_r
//!TYPE float
0.0

//!PARAM scene_max_g
//!TYPE float
0.0

//!PARAM scene_max_b
//!TYPE float
0.0

//!PARAM scene_avg
//!TYPE float
0.0

//!PARAM max_pq_y
//!TYPE float
0.0

//!PARAM avg_pq_y
//!TYPE float
0.0

//!PARAM reference_white
//!TYPE float
//!MINIMUM 1.0
//!MAXIMUM 1000.0
203.0

//!PARAM contrast_ratio
//!TYPE float
//!MINIMUM 0.0
//!MAXIMUM 100000000.0
1000.0

//!PARAM auto_exposure_anchor
//!TYPE float
//!MINIMUM 0.0
//!MAXIMUM 1.0
0.6

//!PARAM auto_exposure_limit_negative
//!TYPE float
//!MINIMUM 0.0
//!MAXIMUM 5.0
2.3

//!PARAM auto_exposure_limit_positive
//!TYPE float
//!MINIMUM 0.0
//!MAXIMUM 5.0
0.0

//!PARAM auto_exposure_limit_input
//!TYPE uint
//!MINIMUM 0
//!MAXIMUM 1
1

//!PARAM exposure_value
//!TYPE float
//!MINIMUM -64
//!MAXIMUM  64
0.0

//!PARAM exposure_value_offset
//!TYPE float
//!MINIMUM -64
//!MAXIMUM  64
0.0

//!PARAM shadow_weight
//!TYPE float
//!MINIMUM 0.0
//!MAXIMUM 1.0
0.4

//!PARAM shadow_overshoot
//!TYPE float
//!MINIMUM 0.0
//!MAXIMUM 2.0
0.0

//!PARAM highlight_weight
//!TYPE float
//!MINIMUM 0.0
//!MAXIMUM 1.0
0.1

//!PARAM highlight_overshoot
//!TYPE float
//!MINIMUM 0.0
//!MAXIMUM 2.0
1.0

//!PARAM contrast_bias
//!TYPE float
//!MINIMUM -1.0
//!MAXIMUM  1.0
0.0

//!PARAM detail_recovery
//!TYPE float
//!MINIMUM 0.0
//!MAXIMUM 1.0
0.0

//!PARAM hk_effect_compensate_scaling
//!TYPE float
//!MINIMUM 0.0
//!MAXIMUM 1.0
1.0

//!PARAM chroma_correction_scaling
//!TYPE float
//!MINIMUM 0.0
//!MAXIMUM 5.0
1.0

//!PARAM chroma_correction_rate
//!TYPE float
//!MINIMUM 0.0
//!MAXIMUM 5.0
1.0

//!PARAM chroma_correction_threshold
//!TYPE float
//!MINIMUM 0.0
//!MAXIMUM 1.0
0.0

//!PARAM spatial_stable_level
//!TYPE DEFINE
//!MINIMUM 0
//!MAXIMUM 5
3

//!PARAM temporal_stable_duration
//!TYPE float
//!MINIMUM 0.0
//!MAXIMUM 2.0
0.33

//!PARAM temporal_stable_scene_change
//!TYPE uint
//!MINIMUM 0
//!MAXIMUM 1
1

//!PARAM enable_metering
//!TYPE uint
//!MINIMUM 0
//!MAXIMUM 2
2

//!PARAM force_metering
//!TYPE uint
//!MINIMUM 0
//!MAXIMUM 1
0

//!PARAM preview_metering
//!TYPE uint
//!MINIMUM 0
//!MAXIMUM 1
0

//!BUFFER METERED
//!VAR uint metered_max_rgb
//!VAR uint metered_max_i
//!VAR uint metered_min_i
//!VAR uint metered_avg_i
//!VAR uint metered_median_i
//!VAR uint metered_diffuse_white_i
//!VAR uint metered_histogram_count
//!VAR float metered_zone_average[144]
//!VAR float metered_zone_spread[144]
//!VAR float metered_zone_preview_weight[144]
//!VAR float metered_histogram_average
//!VAR float metered_matrix_average
//!VAR float metered_matrix_blend
//!VAR uint metered_region_changed
//!VAR uint metered_active_margins
//!VAR uint metered_use_average
//!VAR uint metered_observe_scene
//!VAR uint metered_scene_matrix
//!VAR uint metered_show_matrix
//!VAR uint metered_region_pending
//!STORAGE

//!BUFFER METERING_HISTOGRAM
//!VAR uint metered_histogram[1024]
//!STORAGE

//!BUFFER REGION_HISTORY
//!VAR uint region_valid
//!VAR uint region_for_output
//!VAR uint region_width
//!VAR uint region_height
//!VAR uint region_accepted
//!VAR uint region_candidate
//!VAR float region_pts
//!VAR float region_interval
//!VAR vec4 region_since
//!VAR vec4 region_reference
//!VAR uint region_map_ready
//!STORAGE
0000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000

//!BUFFER SCENE_DSM
//!VAR float dsm_weights[64]
//!VAR float dsm_age[64]
//!VAR vec4 dsm_precision[64]
//!VAR vec4 dsm_information[64]
//!VAR uint dsm_bank
//!VAR uint dsm_count
//!VAR uint dsm_valid
//!VAR uint dsm_matrix_observed
//!VAR uint dsm_spatial_level
//!VAR uint dsm_last_pts
//!VAR float dsm_accepted_age
//!VAR vec4 dsm_last_observation
//!STORAGE

//!BUFFER SCENE_RESPONSE
//!VAR float scene_fast_strength
//!VAR float scene_change_log_bayes
//!VAR uint scene_observation_pts
//!VAR uint scene_observation_valid
//!VAR uint scene_hard_cut
//!VAR float scene_confirmed_probability
//!VAR float scene_boundary_age
//!VAR float scene_boundary_confidence
//!STORAGE

//!BUFFER OUTPUT_TEMPORAL
//!VAR float exposure_temporal_ev
//!VAR float exposure_temporal_variance
//!VAR uint exposure_temporal_pts
//!VAR uint exposure_temporal_valid
//!VAR float exposure_protection_phase
//!VAR float exposure_previous_target
//!VAR uint curve_temporal_pts
//!VAR uint curve_temporal_valid
//!VAR vec4 previous_exposure_controls
//!VAR uvec4 previous_metering_controls
//!VAR vec2 previous_temporal_controls
//!VAR float curve_temporal_values[1024]
//!VAR vec4 previous_shape_controls
//!VAR vec4 previous_output_controls
//!VAR float curve_temporal_alpha
//!VAR float curve_history_alpha
//!VAR float curve_deferred_time
//!VAR uint curve_temporal_action
//!VAR vec2 curve_temporal_endpoints
//!STORAGE

//!BUFFER MAPPING
//!VAR vec4 display_snapshot
//!VAR vec2 curve_segments[1024]
//!STORAGE

//!BUFFER METADATA
//!VAR float exposure_scale
//!VAR float input_max_tone
//!VAR float input_min_tone
//!VAR float output_max_tone
//!VAR float output_min_tone
//!VAR float reverse_max_tone
//!STORAGE

//!BUFFER PREVIEW_DATA
//!VAR uint preview_active_mask
//!VAR uint preview_sources[7]
//!VAR float preview_values[7]
//!STORAGE

//!BUFFER PREVIEW_METRICS
//!VAR uvec4 preview_highlight_inputs
//!VAR uint preview_metrics_count
//!VAR uvec2 preview_metrics_breaks
//!VAR vec4 preview_metrics_colors[7]
//!VAR uint preview_metrics_glyphs[84]
//!STORAGE

//!BUFFER PREVIEW_HISTOGRAM
//!VAR uint preview_histogram_counts[64]
//!VAR float preview_histogram_current[64]
//!VAR float preview_histogram_curve[256]
//!STORAGE

//!BUFFER PREVIEW_VECTORSCOPE
//!VAR uvec4 preview_vectorscope_bins[9216]
//!STORAGE

//!HOOK OUTPUT
//!BIND HOOKED
//!SAVE METERING
//!COMPONENTS 2
//!WIDTH HOOKED.w HOOKED.w 1024 > HOOKED.h 1024 > * HOOKED.w 2 % HOOKED.h 2 % + ! * 1 + /
//!HEIGHT HOOKED.h HOOKED.w 1024 > HOOKED.h 1024 > * HOOKED.w 2 % HOOKED.h 2 % + ! * 1 + /
//!WHEN enable_metering 0 > max_pq_y 0 > ! scene_max_r 0 > scene_max_g 0 > + scene_max_b 0 > + ! * force_metering + * preview_metering +
//!DESC metering (intensity map)

// Keep the peak-metadata test aligned with measured_metering_enabled().
// Preview can request a map independently of the normal output policy.
// BIND METERING gates consumers on the availability of the current map.
// WHEN is evaluated before BIND; do not query a conditionally absent texture.
// Keep the shader directive marker (two slashes followed by an exclamation
// mark) out of GLSL body comments to avoid it being parsed as a directive.

const float m1 = 2610.0 / 4096.0 / 4.0;
const float m2 = 2523.0 / 4096.0 * 128.0;
const float c1 = 3424.0 / 4096.0;
const float c2 = 2413.0 / 4096.0 * 32.0;
const float c3 = 2392.0 / 4096.0 * 32.0;
const float pw = 10000.0;

float pq_eotf_inv(float x) {
    float t = pow(x / pw, m1);
    return pow((c1 + c2 * t) / (1.0 + c3 * t), m2);
}

float rgb_to_luminance(vec3 rgb) {
    const vec3 coefficients = vec3(0.2627002120112671, 0.6779980715188708, 0.05930171646986196);
    return dot(rgb, coefficients);
}

// Map NaN and values <= lower_bound to lower_bound; cap larger values.
// Requires finite bounds with lower_bound <= upper_bound.
float sanitize_bounded(float value, float lower_bound, float upper_bound) {
    return value > lower_bound ? min(value, upper_bound) : lower_bound;
}

// Encode reference-white-relative linear light as normalized PQ.
float metering_code(float relative) {
    return pq_eotf_inv(
        sanitize_bounded(relative * reference_white, 0.0, pw)
    );
}

float metering_intensity(vec3 rgb) {
    return metering_code(rgb_to_luminance(rgb));
}

float metering_max_rgb(vec3 rgb) {
    return metering_code(max(max(rgb.r, rgb.g), rgb.b));
}

// METERING stores PQ of linear Rec. 2020 luminance in .x and PQ of the
// largest linear RGB channel in .y. The resampling and optional blur
// operate in PQ on both channels. Only .xy are stored.
vec2 metering_pair(vec3 rgb) {
    return vec2(metering_intensity(rgb), metering_max_rgb(rgb));
}

// Spacing of binary16 values in the nonnegative PQ range. The smallest
// normal exponent also gives the fixed spacing of subnormals near black.
vec2 pq_half_step(vec2 value) {
    const float min_normal = 1.0 / 16384.0;
    uvec2 exponent = floatBitsToUint(max(value, vec2(min_normal))) & 0x7f800000u;
    return uintBitsToFloat(exponent - (10u << 23u));
}

vec2 metering_texel(ivec2 p) {
    vec3 rgb = HOOKED_mul * texelFetch(HOOKED_raw, p, 0).rgb;
    vec2 pq = metering_pair(rgb);
    // Reproduce the intermediate FP16 render target before filtering.
    vec2 spacing = pq_half_step(pq);
    return floor(pq / spacing) * spacing;
}

// Match the measured 2:1 linear filter on RTX 3080 (D3D11 and Vulkan).
// Align the four samples per channel with four extra fractional bits,
// then round the average to the nearest half, breaking ties upwards.
vec2 metering_quad(ivec2 p) {
    vec2 a = metering_texel(p);
    vec2 b = metering_texel(p + ivec2(1, 0));
    vec2 c = metering_texel(p + ivec2(0, 1));
    vec2 d = metering_texel(p + ivec2(1, 1));
    vec2 quantum = pq_half_step(max(max(a, b), max(c, d))) / 16.0;
    vec2 sum = floor(a / quantum) + floor(b / quantum) +
               floor(c / quantum) + floor(d / quantum);
    vec2 mean = sum * (0.25 * quantum);
    vec2 spacing = pq_half_step(mean);
    return floor(mean / spacing + 0.5) * spacing;
}

vec4 hook() {
    // Match WIDTH, HEIGHT and the first halving pass. Only even dimensions
    // above both orientations' thresholds guarantee a centered 2x2 footprint.
    ivec2 size = ivec2(HOOKED_size);
    if (all(greaterThan(size, ivec2(1024))) && all(equal(size & 1, ivec2(0)))) {
        return vec4(metering_quad(ivec2(gl_FragCoord.xy) * 2), 0.0, 1.0);
    }
    vec3 rgb = HOOKED_tex(HOOKED_pos).rgb;
    return vec4(metering_pair(rgb), 0.0, 1.0);
}

//!HOOK OUTPUT
//!BIND HOOKED
//!BIND METERING
//!SAVE METERING
//!COMPONENTS 2
//!WIDTH METERING.w METERING.w 1024 448 HOOKED.h HOOKED.w > * - > 1 + /
//!HEIGHT METERING.h METERING.h 576 448 HOOKED.h HOOKED.w > * + > 1 + /
//!WHEN HOOKED.w 1024 > HOOKED.h 1024 > + HOOKED.w 576 > HOOKED.h 576 > * + HOOKED.w 1025 < HOOKED.h 1025 < + HOOKED.w 2 % + HOOKED.h 2 % + *
//!DESC metering (spatial stabilization, halve 1)

// Skip this pass when the intensity map already halved both axes.
// Otherwise halve only axes above twice the analysis size (1024x576
// landscape). Swap the thresholds by 1024 - 576 = 448 for portrait.
vec4 hook() { return METERING_tex(METERING_pos); }

//!HOOK OUTPUT
//!BIND HOOKED
//!BIND METERING
//!SAVE METERING
//!COMPONENTS 2
//!WIDTH METERING.w METERING.w 1024 448 HOOKED.h HOOKED.w > * - > 1 + /
//!HEIGHT METERING.h METERING.h 576 448 HOOKED.h HOOKED.w > * + > 1 + /
//!WHEN HOOKED.w 2048 > HOOKED.h 2048 > + HOOKED.w 1152 > HOOKED.h 1152 > * +
//!DESC metering (spatial stabilization, halve 2)
vec4 hook() { return METERING_tex(METERING_pos); }

//!HOOK OUTPUT
//!BIND HOOKED
//!BIND METERING
//!SAVE METERING
//!COMPONENTS 2
//!WIDTH METERING.w METERING.w 1024 448 HOOKED.h HOOKED.w > * - > 1 + /
//!HEIGHT METERING.h METERING.h 576 448 HOOKED.h HOOKED.w > * + > 1 + /
//!WHEN HOOKED.w 4096 > HOOKED.h 4096 > + HOOKED.w 2304 > HOOKED.h 2304 > * +
//!DESC metering (spatial stabilization, halve 3)
vec4 hook() { return METERING_tex(METERING_pos); }

//!HOOK OUTPUT
//!BIND HOOKED
//!BIND METERING
//!SAVE METERING
//!COMPONENTS 2
//!WIDTH METERING.w METERING.w 1024 448 HOOKED.h HOOKED.w > * - > 1 + /
//!HEIGHT METERING.h METERING.h 576 448 HOOKED.h HOOKED.w > * + > 1 + /
//!WHEN HOOKED.w 8192 > HOOKED.h 8192 > + HOOKED.w 4608 > HOOKED.h 4608 > * +
//!DESC metering (spatial stabilization, halve 4)
vec4 hook() { return METERING_tex(METERING_pos); }

//!HOOK OUTPUT
//!BIND HOOKED
//!BIND METERING
//!SAVE METERING
//!COMPONENTS 2
//!WIDTH 512
//!HEIGHT 288
//!DESC metering (spatial stabilization, downscaling)

vec2 metering_source_position(vec2 position, bool portrait) {
    // Rotate portrait analysis clockwise into the landscape metering layout.
    return portrait
        ? vec2(position.y, 1.0 - position.x)
        : position;
}

vec2 sample_metering_oriented(vec2 position, bool portrait) {
    return (METERING_mul * textureLod(
        METERING_raw,
        metering_source_position(position, portrait),
        0.0
    )).xy;
}

vec3 metering_area_axis(float position, float scale, float size) {
    if (scale <= 1.0) {
        return vec3(position, position, 0.0);
    }

    float left = position * size - 0.5 * scale;
    float first = floor(left);
    float right = left + scale;
    float w0 = first + 1.0 - left;
    float w1 = min(first + 2.0, right) - (first + 1.0);
    float w2 = max(right - (first + 2.0), 0.0);
    float pair = w0 + w1;

    return vec3(
        (first + w1 / pair + 0.5) / size,
        (first + 2.5) / size,
        w2 / scale
    );
}

vec2 sample_metering_downscaled() {
    const vec2 analysis_size = vec2(512.0, 288.0);
    // Texel pitch is the reciprocal of the original output size.
    bool portrait = HOOKED_pt.x > HOOKED_pt.y;
    vec2 oriented_size = portrait ? METERING_size.yx : METERING_size;
    vec2 scale = oriented_size / analysis_size;

    if (all(lessThanEqual(scale, vec2(1.0)))) {
        return sample_metering_oriented(METERING_pos, portrait);
    }

    if (any(greaterThan(scale, vec2(2.0)))) {
        vec2 offset = 0.5 * max(scale - vec2(1.0), vec2(0.0)) / oriented_size;
        return 0.25 * (
            sample_metering_oriented(METERING_pos + vec2(-offset.x, -offset.y), portrait) +
            sample_metering_oriented(METERING_pos + vec2( offset.x, -offset.y), portrait) +
            sample_metering_oriented(METERING_pos + vec2(-offset.x,  offset.y), portrait) +
            sample_metering_oriented(METERING_pos + vec2( offset.x,  offset.y), portrait)
        );
    }

    vec3 x = metering_area_axis(METERING_pos.x, scale.x, oriented_size.x);
    vec3 y = metering_area_axis(METERING_pos.y, scale.y, oriented_size.y);
    vec2 top = mix(
        sample_metering_oriented(vec2(x.x, y.x), portrait),
        sample_metering_oriented(vec2(x.y, y.x), portrait),
        x.z
    );
    vec2 bottom = mix(
        sample_metering_oriented(vec2(x.x, y.y), portrait),
        sample_metering_oriented(vec2(x.y, y.y), portrait),
        x.z
    );
    return mix(top, bottom, y.z);
}

vec4 hook() { return vec4(sample_metering_downscaled(), 0.0, 1.0); }

//!HOOK OUTPUT
//!BIND METERING
//!BIND HOOKED
//!BIND REGION_HISTORY
//!BIND METERING_HISTOGRAM
//!BIND METERED
//!SAVE EMPTY
//!WIDTH 1024
//!HEIGHT 1
//!COMPUTE 1024 1 256 1
//!DESC metering (initialize)

// Determine the active picture before spatial smoothing spreads the matte
// into the image. Measurements and preview share the accepted rectangle.
// Each margin counts whole zones from its edge of the metering map.
const uint MATRIX_ZONE_COLUMNS = 16u;
const uint MATRIX_ZONE_ROWS = 9u;
const uint MATRIX_ZONE_SIZE = 32u;
const uvec2 METERING_MAP_SIZE = uvec2(MATRIX_ZONE_COLUMNS, MATRIX_ZONE_ROWS) * MATRIX_ZONE_SIZE;
const uvec2 REGION_MIN_ACTIVE_ZONES = uvec2(4u, 3u);
const uvec2 REGION_MAX_MARGINS =
    uvec2(MATRIX_ZONE_COLUMNS, MATRIX_ZONE_ROWS) - REGION_MIN_ACTIVE_ZONES;

// One mask bit per ray. Each side processes two sets of rays in parallel.
const uint BORDER_SIDE_COUNT = 4u;
const uint BORDER_RAY_COUNT = 32u;
const uint BORDER_LANES_PER_SIDE = 64u;
const uint BORDER_RAY_GROUPS = BORDER_LANES_PER_SIDE / BORDER_RAY_COUNT;
const uint BORDER_RAY_STRATUM = 8u;
const uint BORDER_HALF_RAYS = BORDER_RAY_COUNT / 2u;
const uint BORDER_HALF_MASK = (1u << BORDER_HALF_RAYS) - 1u;
const uint BORDER_CENTER_INSET = 4u;
const uint BORDER_FLANK_INSET = 2u;
const uint BORDER_FLANK_WIDTH = 6u;
const uint BORDER_FLANK_MASK = (1u << BORDER_FLANK_WIDTH) - 1u;
const uint BORDER_FIRST_FLANK = BORDER_FLANK_MASK << BORDER_FLANK_INSET;
const uint BORDER_LAST_FLANK =
    BORDER_FLANK_MASK << (BORDER_RAY_COUNT - BORDER_FLANK_INSET - BORDER_FLANK_WIDTH);

// Include the midpoint zone and both ends of the step search interval.
const uint BORDER_X_STOPS = MATRIX_ZONE_COLUMNS / 2u + 1u;
const uint BORDER_Y_STOPS = MATRIX_ZONE_ROWS / 2u + 1u;
const uint BORDER_ZONE_STRIDE = max(BORDER_X_STOPS, BORDER_Y_STOPS);
const uint BORDER_STEP_STRIDE = 8u;
const uint BORDER_STEP_COUNT = MATRIX_ZONE_SIZE / BORDER_STEP_STRIDE + 1u;
const uint BORDER_STEP_OFFSET = BORDER_STEP_STRIDE / 2u;

const int BORDER_OUTER_MIN_VOTES = 26;
const uint BORDER_CENTER_MIN_VOTES = 22u;
const int BORDER_ZONE_MIN_VOTES = 20;
const int BORDER_SUPPORT_MIN_VOTES = 12;
const int BORDER_STEP_MIN_VOTES = 22;
const int BORDER_DARK_STEP_MIN_VOTES = 11;
const int BORDER_HALF_MIN_VOTES = 2;
const int BORDER_FLANK_MIN_VOTES = 5;

const float JND = 1.0 / 720.0;
const float BORDER_FLAT_TOLERANCE = 3 * JND;
const float BORDER_STEP_MIN = 7 * JND;
const float BORDER_NEAR_BLACK = 0.10;
const float BORDER_DARK_TOLERANCE = 7 * JND;

shared float border_outer[BORDER_SIDE_COUNT * BORDER_RAY_COUNT];
shared uint border_outer_mask[BORDER_SIDE_COUNT];
shared uint border_center_support[BORDER_SIDE_COUNT];
shared uint border_zone_masks[BORDER_SIDE_COUNT * BORDER_ZONE_STRIDE];
shared uint border_zone_count[BORDER_SIDE_COUNT];
shared uint border_support[BORDER_SIDE_COUNT];
shared uint border_step_masks[BORDER_SIDE_COUNT * BORDER_STEP_COUNT];
shared float border_reference[BORDER_SIDE_COUNT];
shared uint border_confirmed[BORDER_SIDE_COUNT];

// Every probe on a ray follows the same inward normal.
struct BorderRay {
    ivec2 origin;
    ivec2 inward;
};

BorderRay border_ray(uint side, uint ray) {
    uint span = side < 2u ? METERING_MAP_SIZE.y : METERING_MAP_SIZE.x;
    // Jitter each ray within its stratum, away from the endpoints.
    uint phase = (5u * ray) % (BORDER_RAY_STRATUM - 1u);
    int along = int((BORDER_RAY_STRATUM * ray + 1u + phase) * span /
                    (BORDER_RAY_STRATUM * BORDER_RAY_COUNT));
    int inward = (side & 1u) == 0u ? 1 : -1;
    if (side < 2u) {
        return BorderRay(ivec2(side == 0u ? 0 : int(METERING_MAP_SIZE.x) - 1, along), ivec2(inward, 0));
    }
    return BorderRay(ivec2(along, side == 2u ? 0 : int(METERING_MAP_SIZE.y) - 1), ivec2(0, inward));
}

float border_probe(BorderRay path, uint depth) {
    ivec2 p = path.origin + int(depth) * path.inward;
    return METERING_mul * texelFetch(METERING_raw, p, 0).x;
}

float border_edge_reference(uint side) {
    uint i = side * BORDER_RAY_COUNT;
    float a = border_outer[i + 3u];
    float b = border_outer[i + 9u];
    float c = border_outer[i + 15u];
    float d = border_outer[i + 22u];
    // Clamp the fifth reference probe to the middle pair of the other four.
    float lo = max(min(a, b), min(c, d));
    float hi = min(max(a, b), max(c, d));
    return clamp(border_outer[i + 28u], min(lo, hi), max(lo, hi));
}

bool border_covered(uint mask, int required) {
    // Keep independent votes from both flanks when text covers the center.
    return bitCount(mask) >= required ||
           (bitCount(mask & BORDER_FIRST_FLANK) >= BORDER_FLANK_MIN_VOTES &&
            bitCount(mask & BORDER_LAST_FLANK) >= BORDER_FLANK_MIN_VOTES);
}

bool border_fills_zone(BorderRay path, uint zone, float reference) {
    uint depth = (zone + 1u) * MATRIX_ZONE_SIZE;
    uint last = depth - 1u;
    // A matching endpoint alone can hide picture detail inside the strip.
    if (abs(border_probe(path, depth - MATRIX_ZONE_SIZE / 2u) - reference) > BORDER_FLAT_TOLERANCE) {
        return false;
    }
    float residual = abs(border_probe(path, last) - reference);
    if (residual <= BORDER_FLAT_TOLERANCE) {
        return true;
    }
    // Filtering can lift several texels just inside a black matte. Allow
    // that shoulder only when it is small relative to the picture step.
    if (reference <= BORDER_NEAR_BLACK && residual <= 2.0 * BORDER_DARK_TOLERANCE) {
        float outer = abs(border_probe(path, depth - BORDER_STEP_OFFSET) - reference);
        float inner = abs(border_probe(path, depth + BORDER_STEP_OFFSET) - reference);
        if (outer <= BORDER_DARK_TOLERANCE && residual <= 0.10 * inner) {
            return true;
        }
    }
    // Downscaling mixes the last matte texel with the picture. In that
    // case the last texel should still be on the matte half of the step.
    return abs(border_probe(path, last - 2u) - reference) <= BORDER_FLAT_TOLERANCE &&
           residual <= 0.5 * abs(border_probe(path, last + 2u) - reference);
}

bool border_ray_has_step(BorderRay path, uint depth, float reference) {
    float outside = border_probe(path, depth - BORDER_STEP_OFFSET);
    // This is also the outer sample of the filtered shoulder above.
    float tolerance = reference <= BORDER_NEAR_BLACK ? BORDER_DARK_TOLERANCE : BORDER_FLAT_TOLERANCE;
    if (abs(outside - reference) > tolerance) {
        return false;
    }
    float before = border_probe(path, depth - BORDER_STEP_STRIDE);
    float inside = border_probe(path, depth + BORDER_STEP_OFFSET);
    return abs(inside - outside) >= max(BORDER_STEP_MIN, 3.0 * abs(outside - before));
}

bool border_straight_step(uint side, bool dark) {
    // A sky or wall can be as flat as a matte. Require broad agreement
    // at one depth. A black matte can lose central rays to subtitles.
    for (uint i = 0u; i < BORDER_STEP_COUNT; i++) {
        uint mask = border_step_masks[BORDER_STEP_COUNT * side + i];
        int votes = bitCount(mask);
        ivec2 halves = bitCount(uvec2(mask & BORDER_HALF_MASK, mask >> BORDER_HALF_RAYS));
        if (votes >= BORDER_STEP_MIN_VOTES ||
            (dark && votes >= BORDER_DARK_STEP_MIN_VOTES &&
             all(greaterThanEqual(halves, ivec2(BORDER_HALF_MIN_VOTES))))) {
            return true;
        }
    }
    return false;
}

uint border_side_margin(uint side) {
    uint opposite = side ^ 1u;
    uint count = border_zone_count[side];
    // Only matching black mattes may borrow a step from the opposite side.
    bool paired = all(bvec3(max(border_reference[side], border_reference[opposite]) <= BORDER_NEAR_BLACK,
                            border_confirmed[opposite] != 0u, border_zone_count[opposite] == count));
    return border_confirmed[side] != 0u || paired ? count : 0u;
}

void measure_borders(uint tid) {
    uint side = tid / BORDER_LANES_PER_SIDE;
    uint lane = tid % BORDER_LANES_PER_SIDE;
    uint ray = lane % BORDER_RAY_COUNT;
    BorderRay path = border_ray(side, ray);
    if (lane < BORDER_RAY_COUNT) {
        border_outer[side * BORDER_RAY_COUNT + ray] = border_probe(path, 2u);
    }
    if (lane == 0u) {
        border_outer_mask[side] = 0u;
        border_center_support[side] = 0u;
    }
    if (tid < BORDER_SIDE_COUNT * BORDER_ZONE_STRIDE) {
        border_zone_masks[tid] = 0u;
    }
    if (tid < BORDER_SIDE_COUNT * BORDER_STEP_COUNT) {
        border_step_masks[tid] = 0u;
    }
    barrier();
    float reference = border_edge_reference(side);
    if (lane < BORDER_RAY_COUNT) {
        float residual = abs(border_outer[side * BORDER_RAY_COUNT + ray] - reference);
        if (residual <= BORDER_FLAT_TOLERANCE) {
            atomicOr(border_outer_mask[side], 1u << ray);
        }
        // On a windowboxed frame the two corners may belong to the other
        // pair of mattes. A tightly uniform central span still qualifies.
        if (ray >= BORDER_CENTER_INSET && ray < BORDER_RAY_COUNT - BORDER_CENTER_INSET &&
            residual <= JND) {
            atomicAdd(border_center_support[side], 1u);
        }
    }
    barrier();
    bool possible = border_covered(border_outer_mask[side], BORDER_OUTER_MIN_VOTES) ||
                    border_center_support[side] >= BORDER_CENTER_MIN_VOTES;
    // Probe one zone past the midpoint to confirm the innermost boundary.
    uint stops = side < 2u ? BORDER_X_STOPS : BORDER_Y_STOPS;
    if (possible) {
        for (uint zone = lane / BORDER_RAY_COUNT; zone < stops; zone += BORDER_RAY_GROUPS) {
            if (border_fills_zone(path, zone, reference)) {
                atomicOr(border_zone_masks[BORDER_ZONE_STRIDE * side + zone], 1u << ray);
            }
        }
    }
    barrier();
    if (lane == 0u) {
        uint count = 0u;
        uint support = stops;
        for (uint zone = 0u; zone < stops; zone++) {
            uint mask = border_zone_masks[BORDER_ZONE_STRIDE * side + zone];
            if (!border_covered(mask, BORDER_ZONE_MIN_VOTES)) {
                count = zone;
                // Partial coverage can briefly support an existing matte.
                // It can never establish a new margin.
                support = zone + uint(bitCount(mask) >= BORDER_SUPPORT_MIN_VOTES);
                break;
            }
        }
        border_zone_count[side] = count;
        border_support[side] = support;
    }
    barrier();
    uint count = border_zone_count[side];
    if (count != 0u) {
        // Search only the first mixed zone. Enough rays must cross a
        // shared step at the same depth, as on a straight matte boundary.
        for (uint sample_id = lane / BORDER_RAY_COUNT;
             sample_id < BORDER_STEP_COUNT; sample_id += BORDER_RAY_GROUPS) {
            uint depth = count * MATRIX_ZONE_SIZE + sample_id * BORDER_STEP_STRIDE;
            if (border_ray_has_step(path, depth, reference)) {
                atomicOr(border_step_masks[BORDER_STEP_COUNT * side + sample_id], 1u << ray);
            }
        }
    }
    barrier();
    if (lane == 0u) {
        border_reference[side] = reference;
        border_confirmed[side] = uint(border_straight_step(side, reference <= BORDER_NEAR_BLACK));
    }
    barrier();
}

struct BorderObservation {
    uvec4 margin;
    uvec4 support;
    vec4 reference;
};

uvec4 limit_border_margins(uvec4 margin, uvec4 fallback) {
    // Keep at least four columns and three rows. Conflicting votes on
    // one axis must not discard an independently established matte.
    return uvec4(margin.x + margin.y <= REGION_MAX_MARGINS.x ? margin.xy : fallback.xy,
                 margin.z + margin.w <= REGION_MAX_MARGINS.y ? margin.zw : fallback.zw);
}

BorderObservation read_border_observation() {
    uvec4 margin = uvec4(border_side_margin(0u), border_side_margin(1u),
                         border_side_margin(2u), border_side_margin(3u));
    uvec4 support = uvec4(border_support[0], border_support[1], border_support[2], border_support[3]);
    vec4 reference = vec4(border_reference[0], border_reference[1], border_reference[2], border_reference[3]);
    return BorderObservation(limit_border_margins(margin, uvec4(0u)), support, reference);
}

// One byte per edge in left, right, top, bottom order. Zero denotes a full frame.
uint pack_margins(uvec4 margin) {
    return margin.x | (margin.y << 8u) | (margin.z << 16u) | (margin.w << 24u);
}

uvec4 unpack_margins(uint bits) {
    return uvec4(bits, bits >> 8u, bits >> 16u, bits >> 24u) & 255u;
}

bool measured_metering_enabled() {
    bool has_pq_peak = max_pq_y > 0.0;
    bool has_scene_peak = scene_max_r > 0.0 || scene_max_g > 0.0 ||
                          scene_max_b > 0.0;
    return enable_metering > 0 &&
           (force_metering > 0 || (!has_pq_peak && !has_scene_peak));
}

// The map can exist only for diagnostics. Decide once which consumers may
// use this observation. The unconditional metadata pass consumes the ready
// flag even on repeated PTS draws, so a skipped map never exposes stale data.
void publish_metering_policy(bool for_output) {
    bool full = enable_metering > 1u;
    bool preview = preview_metering > 0u;
    bool show_matrix = preview && full;
    bool observe_scene = temporal_stable_duration > 0.0 &&
                         (temporal_stable_scene_change > 0u || preview);
    // A diagnostic matrix must not change the output detector's features.
    bool scene_matrix = observe_scene && full && (!for_output || auto_exposure_anchor > 0.0);
    metered_use_average = uint(for_output && full);
    metered_show_matrix = uint(show_matrix);
    metered_observe_scene = uint(observe_scene);
    metered_scene_matrix = uint(scene_matrix);
    region_map_ready = 1u;
}

// All passes classify the same media clock against their own history.
// Only the region pass needs the original image geometry.
struct FrameContext {
    float pts;
    bool valid_pts;
};

FrameContext read_frame_context() {
    return FrameContext(PTS, !isnan(PTS) && !isinf(PTS));
}

const float PTS_EPSILON = 1e-6;
const uint TIME_INITIAL = 0u;
const uint TIME_ADVANCE = 1u;
const uint TIME_REPEAT = 2u;
const uint TIME_REVERSE = 3u;
const uint TIME_GAP = 4u;
const uint TIME_INVALID = 5u;

struct TemporalStep {
    float elapsed;
    uint event;
};

TemporalStep evaluate_temporal_step(
    FrameContext frame, bool valid, float previous, float max_gap
) {
    // A single result avoids nested early exits when this is inlined in HLSL.
    bool initialized = valid && !any(bvec2(isnan(previous), isinf(previous)));
    float dt = frame.pts - previous;
    bool repeat = abs(dt) <= PTS_EPSILON;
    uint movement = dt < 0.0 ? TIME_REVERSE : (dt > max_gap ? TIME_GAP : TIME_ADVANCE);
    uint event = !frame.valid_pts ? TIME_INVALID :
                 !initialized ? TIME_INITIAL : (repeat ? TIME_REPEAT : movement);
    return TemporalStep(frame.valid_pts && initialized && !repeat ? dt : 0.0, event);
}

// Keep border confirmation independent of the output smoothing controls.
const float REGION_CONFIRM_SECONDS = 0.25;
const float REGION_HOLD_SECONDS = REGION_CONFIRM_SECONDS * 0.5;
const float REGION_MAX_GAP = 0.5;
const float REGION_MAX_CADENCE_TOLERANCE = 0.5;
const float REGION_CADENCE_TOLERANCE_RATIO = 0.25;

// Each edge can gain zones, reveal picture, or briefly lose its step to
// an obstruction. A shorter confirmed margin always reveals picture now.
uvec4 resolve_active_margins(
    BorderObservation candidate, uvec4 previous, vec4 previous_reference, vec4 elapsed
) {
    uvec4 confirmed = mix(min(previous, candidate.margin), candidate.margin,
                          greaterThanEqual(elapsed, vec4(REGION_CONFIRM_SECONDS)));
    // Only hold a missing step while the old strip and matte level still
    // have support. An exposed edge or a change of level cancels the hold.
    uvec4 held = mix(previous, uvec4(0u), notEqual(candidate.margin, uvec4(0u)));
    held = mix(held, uvec4(0u), lessThan(candidate.support, previous));
    held = mix(held, uvec4(0u), greaterThan(abs(candidate.reference - previous_reference),
                                           vec4(BORDER_STEP_MIN)));
    held = mix(held, uvec4(0u), greaterThanEqual(elapsed, vec4(REGION_HOLD_SECONDS)));
    return limit_border_margins(max(confirmed, held), confirmed);
}

void update_active_region(FrameContext frame, uvec2 size, BorderObservation candidate, uint role) {
    TemporalStep step = evaluate_temporal_step(frame, region_valid > 0u, region_pts, REGION_MAX_GAP);
    bool pts_advanced = step.event == TIME_ADVANCE || step.event == TIME_GAP;
    uint packed_candidate = pack_margins(candidate.margin);
    bool replaced = step.event == TIME_REPEAT && packed_candidate != region_candidate;
    bool history_restarted = step.event == TIME_INITIAL || step.event == TIME_INVALID ||
                             step.event == TIME_REVERSE || replaced ||
                             role != region_for_output || size != uvec2(region_width, region_height);
    if (history_restarted) {
        region_interval = 0.0;
    } else if (pts_advanced) {
        // PTS is the only playback clock. Repeated slow steps establish cadence
        // after the first long gap resets the crop. Redraws keep the last step.
        float tolerance = min(REGION_MAX_CADENCE_TOLERANCE,
                              REGION_CADENCE_TOLERANCE_RATIO * region_interval);
        history_restarted = step.event == TIME_GAP && abs(step.elapsed - region_interval) > tolerance;
        region_interval = step.elapsed;
    }
    // A subtitle on one edge must not restart the other three clocks.
    uint previous = history_restarted ? 0u : region_accepted;
    bvec4 changed = notEqual(candidate.margin, unpack_margins(region_candidate));
    vec4 since = history_restarted ? vec4(frame.pts) : mix(region_since, vec4(frame.pts), changed);
    uvec4 accepted = resolve_active_margins(
        candidate, unpack_margins(previous), region_reference, vec4(frame.pts) - since
    );
    region_since = since;
    region_candidate = packed_candidate;
    region_reference = mix(region_reference, candidate.reference, notEqual(candidate.margin, uvec4(0u)));
    region_accepted = pack_margins(accepted);
    // Only a change to the sampled region invalidates the scene model.
    // Until a new matte is confirmed, its pixels can mimic a shot cut.
    metered_region_changed = uint(history_restarted || region_accepted != previous);
    metered_region_pending = uint(any(greaterThan(candidate.margin, accepted)));
    metered_active_margins = region_accepted;
    region_for_output = role;
    region_width = size.x;
    region_height = size.y;
    if (history_restarted || pts_advanced) {
        region_pts = frame.pts;
    }
    region_valid = uint(frame.valid_pts);
}

void hook() {
    uint lane = gl_LocalInvocationIndex;
    const uint bins_per_lane = uint(metered_histogram.length()) / gl_WorkGroupSize.x;
    uint first = lane * bins_per_lane;
    for (uint offset = 0u; offset < bins_per_lane; ++offset) {
        metered_histogram[first + offset] = 0u;
    }
    measure_borders(lane);
    if (lane == 0u) {
        BorderObservation candidate = read_border_observation();
        bool for_output = measured_metering_enabled();
        publish_metering_policy(for_output);
        update_active_region(read_frame_context(), uvec2(HOOKED_size), candidate, uint(for_output));
        metered_max_rgb = 0u;
    }
}

//!HOOK OUTPUT
//!BIND METERING
//!SAVE METERING
//!COMPONENTS 2
//!WIDTH METERING.w
//!HEIGHT METERING.h
//!WHEN spatial_stable_level 0 >
//!COMPUTE 16 16 16 16
//!DESC metering (spatial stabilization)

// The 512x288 analysis map fills exactly 32x18 workgroups of 16x16 texels.
// Clamp the source halo before filtering and keep the horizontal intermediate
// in shared FP32 memory, avoiding a second dispatch and intermediate texture.
// Sigma in analysis texels is 1.25^(level - 1), with radius ceil(3 * sigma).
// Normalize the truncated Gaussian so the center tap plus twice the sum
// of the remaining taps equals one in each direction.
// Both directions use the kernel selected at compile time.

#if spatial_stable_level <= 1
const int radius = 3;
const float weights[radius + 1] = float[](
    0.39905027965245493, 0.24203622937611435, 0.054005582622414498,
    0.0044330481752437459
);
#elif spatial_stable_level == 2
const int radius = 4;
const float weights[radius + 1] = float[](
    0.31922423439085301, 0.2318043704135041, 0.088756244369270459,
    0.017919576688438448, 0.0019076913333604809
);
#elif spatial_stable_level == 3
const int radius = 5;
const float weights[radius + 1] = float[](
    0.25541096969073107, 0.20811147917447398, 0.11258110482738368,
    0.040434116389630952, 0.0096414729606384107, 0.0015263418025074776
);
#elif spatial_stable_level == 4
const int radius = 6;
const float weights[radius + 1] = float[](
    0.20441532859407782, 0.17930384925879744, 0.12100911201124059,
    0.062834598207420683, 0.025103363688158426, 0.0077164456396147515,
    0.001824966897729268
);
#else
const int radius = 8;
const float weights[radius + 1] = float[](
    0.16348116029814891, 0.15032681281591539, 0.11688066256203568,
    0.076839823134770308, 0.042713732645968346, 0.020076415263730153,
    0.0079788865860050892, 0.0026812412389485853, 0.00076184560355203445
);
#endif

const int BLUR_BLOCK_SIZE = int(gl_WorkGroupSize.x);
const uint BLUR_THREAD_COUNT = gl_WorkGroupSize.x * gl_WorkGroupSize.y;
const int tile_width = BLUR_BLOCK_SIZE + 2 * radius;
shared vec2 tile[tile_width * tile_width];
shared vec2 horizontal_tile[BLUR_BLOCK_SIZE * tile_width];

vec2 filter_horizontal(int center) {
    const int stride = 1;
    vec2 sum = tile[center] * weights[0];
    for (int tap = 1; tap <= radius; ++tap) {
        sum += (tile[center - tap * stride] +
                tile[center + tap * stride]) * weights[tap];
    }
    return sum;
}

vec2 filter_vertical(int center) {
    const int stride = BLUR_BLOCK_SIZE;
    vec2 sum = horizontal_tile[center] * weights[0];
    for (int tap = 1; tap <= radius; ++tap) {
        sum += (horizontal_tile[center - tap * stride] +
                horizontal_tile[center + tap * stride]) * weights[tap];
    }
    return sum;
}

void hook() {
    uint tid = gl_LocalInvocationIndex;
    ivec2 origin = ivec2(gl_WorkGroupID.xy) * BLUR_BLOCK_SIZE - ivec2(radius);
    for (uint i = tid; i < uint(tile_width * tile_width); i += BLUR_THREAD_COUNT) {
        ivec2 p = origin + ivec2(int(i) % tile_width, int(i) / tile_width);
        p = clamp(p, ivec2(0), ivec2(METERING_size) - 1);
        tile[i] = METERING_mul * texelFetch(METERING_raw, p, 0).xy;
    }
    barrier();
    for (uint i = tid; i < uint(BLUR_BLOCK_SIZE * tile_width); i += BLUR_THREAD_COUNT) {
        int center = (int(i) / BLUR_BLOCK_SIZE) * tile_width + int(i) % BLUR_BLOCK_SIZE + radius;
        horizontal_tile[i] = filter_horizontal(center);
    }
    barrier();
    ivec2 p = ivec2(gl_GlobalInvocationID.xy);
    ivec2 local = ivec2(gl_LocalInvocationID.xy);
    int center = (local.y + radius) * BLUR_BLOCK_SIZE + local.x;
    imageStore(out_image, p, vec4(filter_vertical(center), 0.0, 1.0));
}

//!HOOK OUTPUT
//!BIND METERING
//!BIND METERING_HISTOGRAM
//!BIND METERED
//!SAVE EMPTY
//!WIDTH METERING.w
//!HEIGHT METERING.h
//!COMPUTE 32 32 16 16
//!DESC metering (collect measurements)

const uint MATRIX_ZONE_COLUMNS = 16u;
const uint MATRIX_ZONE_ROWS = 9u;
const uint MATRIX_ZONE_SIZE = 32u;
const uvec2 METERING_MAP_SIZE = uvec2(MATRIX_ZONE_COLUMNS, MATRIX_ZONE_ROWS) * MATRIX_ZONE_SIZE;

const uint MATRIX_ZONE_SAMPLE_SIDE = MATRIX_ZONE_SIZE / 2u;
const uint MATRIX_ZONE_SAMPLE_COUNT = MATRIX_ZONE_SAMPLE_SIDE * MATRIX_ZONE_SAMPLE_SIDE;
const uint METERING_HISTOGRAM_BITS = 10u;
const uint METERING_HISTOGRAM_SIZE = 1u << METERING_HISTOGRAM_BITS;

shared uint shistogram[METERING_HISTOGRAM_SIZE];
shared uint smax_rgb;

float sanitize_bounded(float value, float lower_bound, float upper_bound) {
    return value > lower_bound ? min(value, upper_bound) : lower_bound;
}

// Round sanitized PQ to a 12-bit code, then group four codes per histogram
// bin. Sanitize before conversion so every input to uint() is in range.
const uint METERING_CODE_BITS = 12u;
const float METERING_CODE_SCALE = float((1u << METERING_CODE_BITS) - 1u);

const uint METERING_BIN_SHIFT = METERING_CODE_BITS - METERING_HISTOGRAM_BITS;

uint metering_bin_from_code(uint code) {
    return code >> METERING_BIN_SHIFT;
}

uint pq_to_uint(float value) {
    return uint(sanitize_bounded(value, 0.0, 1.0) * METERING_CODE_SCALE + 0.5);
}

uint to_histogram_bin(float x) {
    return metering_bin_from_code(pq_to_uint(x));
}

// Each lane reads a complete 2x2 quad from the fixed 512x288 map.
vec2 fetch_metering(ivec2 position) {
    return (METERING_mul * texelFetch(METERING_raw, position, 0)).xy;
}

void fetch_metering_quad(
    ivec2 position,
    out vec4 intensities,
    out vec4 maxima
) {
    vec2 sample0 = fetch_metering(position);
    vec2 sample1 = fetch_metering(position + ivec2(1, 0));
    vec2 sample2 = fetch_metering(position + ivec2(0, 1));
    vec2 sample3 = fetch_metering(position + ivec2(1, 1));
    intensities = vec4(sample0.x, sample1.x, sample2.x, sample3.x);
    maxima = vec4(sample0.y, sample1.y, sample2.y, sample3.y);
}

void clear_workgroup_histogram(uint tid) {
    for (uint offset = 0u; offset < METERING_HISTOGRAM_SIZE; offset += MATRIX_ZONE_SAMPLE_COUNT) {
        shistogram[tid + offset] = 0u;
    }
    if (tid == 0u) {
        smax_rgb = 0u;
    }
}

uvec4 unpack_margins(uint bits) {
    return uvec4(bits, bits >> 8u, bits >> 16u, bits >> 24u) & 255u;
}

// Each packed margin counts complete matrix zones from its own edge.
uvec4 active_zone_bounds(uint bits) {
    uvec4 margin = unpack_margins(bits);
    return uvec4(margin.x, MATRIX_ZONE_COLUMNS - margin.y,
                 margin.z, MATRIX_ZONE_ROWS - margin.w);
}

bool metering_zone_inside_bounds(uvec2 zone, uvec4 bounds) {
    return all(greaterThanEqual(zone, bounds.xz)) && all(lessThan(zone, bounds.yw));
}

void accumulate_workgroup_histogram(vec4 intensities) {
    atomicAdd(shistogram[to_histogram_bin(intensities.x)], 1u);
    atomicAdd(shistogram[to_histogram_bin(intensities.y)], 1u);
    atomicAdd(shistogram[to_histogram_bin(intensities.z)], 1u);
    atomicAdd(shistogram[to_histogram_bin(intensities.w)], 1u);
}

void accumulate_workgroup_peak(vec4 maxima) {
    float maximum = max(max(maxima.x, maxima.y), max(maxima.z, maxima.w));
    // atomicMax compares uint bit patterns. Sanitize to positive finite
    // values or +0 so the bit order matches the float order. metered_max_rgb
    // keeps this bit representation and is decoded with uintBitsToFloat.
    maximum = sanitize_bounded(maximum, 0.0, 1.0);
    atomicMax(
        smax_rgb,
        floatBitsToUint(maximum)
    );
}

void merge_workgroup_histogram(uint tid) {
    for (uint offset = 0u; offset < METERING_HISTOGRAM_SIZE; offset += MATRIX_ZONE_SAMPLE_COUNT) {
        uint bin = tid + offset;
        uint count = shistogram[bin];
        if (count > 0u) {
            atomicAdd(metered_histogram[bin], count);
        }
    }
}

// Each workgroup covers 32x32 texels of the 512x288 map for the global
// histogram and takes one filtered sample per lane for a 16x16 matrix zone.
// Keep the filtered sampling path for the zone. Its rounding can move
// samples between bins if replaced with an average of texelFetch results.

// Each of the 16x9 zones publishes the trimmed PQ mean and P90 minus P10
// bin distance of its active samples. The spread is normalized by 63.
const uint MATRIX_ZONE_HISTOGRAM_BITS = 6u;
const uint MATRIX_ZONE_HISTOGRAM_SIZE = 1u << MATRIX_ZONE_HISTOGRAM_BITS;

// Each bin packs the count in 9 low bits and the sum in 23 high bits.
// The zone has at most 256 samples and 256 * 32767 fits in the sum field.
const uint MATRIX_ZONE_COUNT_BITS = 9u;
const uint MATRIX_ZONE_COUNT_MASK =
    (1u << MATRIX_ZONE_COUNT_BITS) - 1u;

// Map 15-bit values to 64 bins independently of the packed count field.
const uint MATRIX_ZONE_VALUE_BITS = 15u;
const uint MATRIX_ZONE_HISTOGRAM_SHIFT =
    MATRIX_ZONE_VALUE_BITS - MATRIX_ZONE_HISTOGRAM_BITS;

// Full scale of the 15-bit code one sample contributes.
const float MATRIX_ZONE_VALUE_SCALE = float((1u << MATRIX_ZONE_VALUE_BITS) - 1u);
const float MATRIX_ZONE_TRIM_PERCENTILE = 0.05;
const float MATRIX_ZONE_LOW_PERCENTILE = 0.10;
const float MATRIX_ZONE_HIGH_PERCENTILE = 0.90;
const vec2 MATRIX_METERING_SIZE = vec2(METERING_MAP_SIZE) * 0.5;

// Each entry contains (sum_of_15_bit_values << MATRIX_ZONE_COUNT_BITS)
// | sample_count.
shared uint zone_histogram[MATRIX_ZONE_HISTOGRAM_SIZE];
shared uint zone_prefix[2][MATRIX_ZONE_HISTOGRAM_SIZE];
shared uint zone_retained_count[MATRIX_ZONE_HISTOGRAM_SIZE];
shared uint zone_low_bin;
shared uint zone_high_bin;

uint matrix_zone_value_code(float value) {
    return uint(sanitize_bounded(value, 0.0, 1.0) *
                MATRIX_ZONE_VALUE_SCALE + 0.5);
}

uint matrix_zone_histogram_bin(uint value_code) {
    return value_code >> MATRIX_ZONE_HISTOGRAM_SHIFT;
}

uint matrix_zone_packed_sample(uint value_code) {
    return (value_code << MATRIX_ZONE_COUNT_BITS) + 1u;
}

uint matrix_zone_bin_count(uint packed_value) {
    return packed_value & MATRIX_ZONE_COUNT_MASK;
}

// Estimate a partially retained bin's contribution using its mean.
// Each bin stores only its sample count and sum.
float matrix_zone_retained_sum(
    uint packed_value,
    uint sample_count,
    uint retained
) {
    if (retained == 0u) {
        return 0.0;
    }

    uint value_sum = packed_value >> MATRIX_ZONE_COUNT_BITS;
    float retained_fraction = retained == sample_count
        ? 1.0
        : float(retained) / float(sample_count);
    return float(value_sum) / MATRIX_ZONE_VALUE_SCALE *
           retained_fraction;
}

float sample_matrix_metering(vec2 position) {
    return (
        METERING_mul * textureLod(METERING_raw, position, 0.0)
    ).x;
}

// D3D11 needs a uniform condition around workgroup barriers. Use only
// shader parameters here. The map binding already excludes inactive output
// frames unless diagnostics requested the map. Match the other matrix pass.
bool matrix_collection_requested() {
    bool preview = preview_metering > 0u;
    bool scene = temporal_stable_duration > 0.0 && temporal_stable_scene_change > 0u;
    bool automatic_or_scene = auto_exposure_anchor > 0.0 && (exposure_value == 0.0 || scene);
    return enable_metering > 1u && (preview || automatic_or_scene);
}

void clear_zone_histogram(uint tid) {
    if (tid < MATRIX_ZONE_HISTOGRAM_SIZE) {
        zone_histogram[tid] = 0u;
    }
}

uint retained_count(
    uint cumulative_before,
    uint cumulative,
    uint lower_target,
    uint upper_target
) {
    uint first = max(cumulative_before, lower_target);
    uint last = min(cumulative, upper_target);
    return last > first ? last - first : 0u;
}

// Round up to a one-based rank with a minimum of one.
uint percentile_target(uint sample_count, float percentile) {
    return max(uint(ceil(float(sample_count) * percentile)), 1u);
}

void publish_matrix_zone(uint tid, uint zone_index, bool keep_zone) {
    uint trim = uint(floor(
        float(MATRIX_ZONE_SAMPLE_COUNT) * MATRIX_ZONE_TRIM_PERCENTILE
    ));
    uint upper_target = MATRIX_ZONE_SAMPLE_COUNT - trim;
    uint low_target = percentile_target(
        MATRIX_ZONE_SAMPLE_COUNT, MATRIX_ZONE_LOW_PERCENTILE
    );
    uint high_target = percentile_target(
        MATRIX_ZONE_SAMPLE_COUNT, MATRIX_ZONE_HIGH_PERCENTILE
    );

    uint packed_value = 0u;
    uint sample_count = 0u;
    if (tid < MATRIX_ZONE_HISTOGRAM_SIZE) {
        packed_value = zone_histogram[tid];
        sample_count = matrix_zone_bin_count(packed_value);
        zone_prefix[0][tid] = sample_count;
    }
    barrier();

    // Separate read/write banks need only one workgroup barrier per step.
    uint bank = 0u;
    for (uint offset = 1u; offset < MATRIX_ZONE_HISTOGRAM_SIZE; offset <<= 1u) {
        if (tid < MATRIX_ZONE_HISTOGRAM_SIZE) {
            uint inclusive = zone_prefix[bank][tid];
            if (tid >= offset) {
                inclusive += zone_prefix[bank][tid - offset];
            }
            zone_prefix[1u - bank][tid] = inclusive;
        }
        barrier();
        bank = 1u - bank;
    }

    if (tid < MATRIX_ZONE_HISTOGRAM_SIZE) {
        uint cumulative = zone_prefix[bank][tid];
        uint before = cumulative - sample_count;
        uint retained = retained_count(before, cumulative, trim, upper_target);
        zone_retained_count[tid] = retained;
        if (before < low_target && cumulative >= low_target) {
            zone_low_bin = tid;
        }
        if (before < high_target && cumulative >= high_target) {
            zone_high_bin = tid;
        }
    }
    barrier();

    if (tid == 0u) {
        if (!keep_zone) {
            metered_zone_average[zone_index] = 0.0;
            metered_zone_spread[zone_index] = 0.0;
            return;
        }
        // Sum bin contributions serially in bin order. Reassociation or
        // storing the intermediate contributions can change rounding.
        float sum = 0.0;
        for (uint i = 0u; i < MATRIX_ZONE_HISTOGRAM_SIZE; i++) {
            uint packed_bin = zone_histogram[i];
            sum += matrix_zone_retained_sum(
                packed_bin, matrix_zone_bin_count(packed_bin), zone_retained_count[i]
            );
        }
        metered_zone_average[zone_index] = sum /
            float(max(upper_target - trim, 1u));
        metered_zone_spread[zone_index] = float(zone_high_bin - zone_low_bin) /
            float(MATRIX_ZONE_HISTOGRAM_SIZE - 1u);
    }
}

void hook() {
    uint tid = gl_LocalInvocationIndex;
    ivec2 position = ivec2(gl_GlobalInvocationID.xy) * 2;
    vec4 intensities;
    vec4 maxima;
    fetch_metering_quad(position, intensities, maxima);
    // Clear both small shared arrays at the same unconditional barrier.
    clear_workgroup_histogram(tid);
    clear_zone_histogram(tid);
    barrier();

    uvec4 bounds = active_zone_bounds(metered_active_margins);
    bool keep_zone = metering_zone_inside_bounds(gl_WorkGroupID.xy, bounds);
    bool collect_matrix = matrix_collection_requested();
    if (keep_zone) {
        // The RGB white point and intensity statistics cover the same picture.
        accumulate_workgroup_peak(maxima);
        accumulate_workgroup_histogram(intensities);
        if (collect_matrix) {
            vec2 zone_position = (vec2(gl_GlobalInvocationID.xy) + 0.5) / MATRIX_METERING_SIZE;
            uint value_code = matrix_zone_value_code(sample_matrix_metering(zone_position));
            atomicAdd(zone_histogram[matrix_zone_histogram_bin(value_code)],
                      matrix_zone_packed_sample(value_code));
        }
    }
    barrier();

    if (keep_zone) {
        if (tid == 0u) {
            atomicMax(metered_max_rgb, smax_rgb);
        }
        merge_workgroup_histogram(tid);
    }
    // Only the uniform frame decision encloses the shared-memory scan.
    if (collect_matrix) {
        uint zone_index = gl_WorkGroupID.y * MATRIX_ZONE_COLUMNS + gl_WorkGroupID.x;
        publish_matrix_zone(tid, zone_index, keep_zone);
    }
}

//!HOOK OUTPUT
//!BIND METERING
//!BIND METERING_HISTOGRAM
//!BIND METERED
//!SAVE EMPTY
//!WIDTH 256
//!HEIGHT 1
//!COMPUTE 256 1 256 1
//!DESC metering (statistics reduction)

// Nominal PQ code-distance unit used by metering thresholds.
const float JND = 1.0 / 720.0;

// Quantization scale for PQ12 intensity statistics.
const uint METERING_CODE_BITS = 12u;
const float METERING_CODE_SCALE = float((1u << METERING_CODE_BITS) - 1u);

// Histogram statistics.
const uint METERING_HISTOGRAM_BITS = 10u;
const uint METERING_HISTOGRAM_SIZE = 1u << METERING_HISTOGRAM_BITS;
const uint METERING_BIN_SHIFT = METERING_CODE_BITS - METERING_HISTOGRAM_BITS;
const uint METERING_BIN_WIDTH = 1u << METERING_BIN_SHIFT;
const uint METERING_BIN_LAST = METERING_BIN_WIDTH - 1u;
const float METERING_BIN_CENTER = 0.5 * float(METERING_BIN_LAST);

// The scan reads one uvec4 per thread, independent of the PQ bin width.
const uint METERING_REDUCTION_SIZE = 256u;
const uint METERING_BINS_PER_THREAD = METERING_HISTOGRAM_SIZE / METERING_REDUCTION_SIZE;

// P0.5 and P99.5 define the robust intensity range. Store each as the
// outer 12-bit code of its bin, and use representative codes for P50 and
// P80. The mean trims both tails. P99.5 constrains exposure, while the
// separately measured maximum RGB channel sets the curve's input white.
const float METERING_BLACK_PERCENTILE = 0.005;
const float METERING_WHITE_PERCENTILE = 0.995;
const float METERING_MEDIAN_PERCENTILE = 0.50;
const float METERING_DIFFUSE_WHITE_PERCENTILE = 0.80;
const float METERING_AVERAGE_TRIM_PERCENTILE = 0.05;

// Matrix refinement of the histogram-derived average.
const uint MATRIX_ZONE_COLUMNS = 16u;
const uint MATRIX_ZONE_ROWS = 9u;
const uint MATRIX_ZONE_COUNT = MATRIX_ZONE_COLUMNS * MATRIX_ZONE_ROWS;
const float METERING_MATRIX_WEIGHT = 0.50;
const float METERING_MATRIX_SPATIAL_SCALE = 3.0;
const vec2 METERING_MATRIX_CENTER_RADII = vec2(1.10, 0.95);
const float METERING_MATRIX_CENTER_FALLOFF = 2.5;
const float METERING_MATRIX_BRIGHT_EVIDENCE = 0.75;
const float METERING_MATRIX_BASE_EMPHASIS = 0.5;
const float METERING_MATRIX_SPREAD_PENALTY = 0.5;
const float METERING_MATRIX_COHERENCE_PENALTY = 0.5;
const float METERING_MATRIX_DIFFERENCE_MIN = 36 * JND;
const float METERING_MATRIX_DIFFERENCE_MAX = 144 * JND;
const float METERING_MATRIX_SPREAD_MIN = 48 * JND;
const float METERING_MATRIX_SPREAD_MAX = 216 * JND;
const float METERING_MATRIX_COHERENCE_MIN = 24 * JND;
const float METERING_MATRIX_COHERENCE_MAX = 132 * JND;

shared uint histogram_scan[2][METERING_REDUCTION_SIZE];
shared float average_partial[METERING_REDUCTION_SIZE];
shared float histogram_average;

shared vec2 matrix_partial[METERING_REDUCTION_SIZE];

// Use the exact center for averages and the upper middle code for integer ranks.
uint metering_bin_first_code(uint bin) {
    return bin << METERING_BIN_SHIFT;
}

uint metering_bin_last_code(uint bin) {
    return min(metering_bin_first_code(bin) + METERING_BIN_LAST, uint(METERING_CODE_SCALE));
}

uint metering_bin_center_code(uint bin) {
    return min(metering_bin_first_code(bin) + METERING_BIN_WIDTH / 2u, uint(METERING_CODE_SCALE));
}

float metering_bin_center_pq(uint bin) {
    return (float(metering_bin_first_code(bin)) + METERING_BIN_CENTER) / METERING_CODE_SCALE;
}

uvec4 load_histogram_block(uint first) {
    return uvec4(
        metered_histogram[first],
        metered_histogram[first + 1u],
        metered_histogram[first + 2u],
        metered_histogram[first + 3u]
    );
}

uint sum_histogram_block(uvec4 counts) {
    return counts.x + counts.y + counts.z + counts.w;
}

void scan_histogram_blocks(uint tid, uint block_count) {
    histogram_scan[0][tid] = block_count;
    barrier();

    // Ping-pong storage preserves the add order without a pre-write barrier.
    // The fixed power-of-four size has an even number of rounds: bank 0 wins.
    uint bank = 0u;
    for (uint offset = 1u; offset < METERING_REDUCTION_SIZE; offset <<= 1u) {
        uint inclusive = histogram_scan[bank][tid];
        if (tid >= offset) {
            inclusive += histogram_scan[bank][tid - offset];
        }
        histogram_scan[1u - bank][tid] = inclusive;
        barrier();
        bank = 1u - bank;
    }
}

uvec2 average_trim_targets(uint total) {
    uint trim = uint(
        floor(float(total) * METERING_AVERAGE_TRIM_PERCENTILE)
    );
    return uvec2(trim, total - trim);
}

float global_histogram_average_partial(
    uvec4 counts,
    uint first,
    uint cumulative_before,
    uvec2 targets
) {
    float sum = 0.0;
    uint cumulative = cumulative_before;
    uint retained_before = clamp(cumulative, targets.x, targets.y);

    for (uint i = 0u; i < METERING_BINS_PER_THREAD; i++) {
        uint next = cumulative + counts[i];
        uint retained_through = clamp(next, targets.x, targets.y);
        uint retained = retained_through - retained_before;
        retained_before = retained_through;
        float value = metering_bin_center_pq(first + i);
        sum += value * float(retained);
        cumulative = next;
    }

    return sum;
}

void reduce_average_partials(uint tid, float partial) {
    average_partial[tid] = partial;
    barrier();

    for (uint size = METERING_REDUCTION_SIZE >> 1u;
         size > 0u;
         size >>= 1u) {
        if (tid < size) {
            average_partial[tid] += average_partial[tid + size];
        }
        barrier();
    }
}

// Ordered-comparison sanitizer; see the metering intensity pass.
float sanitize_bounded(float value, float lower_bound, float upper_bound) {
    return value > lower_bound ? min(value, upper_bound) : lower_bound;
}

uint pq_to_uint(float value) {
    return uint(sanitize_bounded(value, 0.0, 1.0) * METERING_CODE_SCALE + 0.5);
}

uvec4 unpack_margins(uint bits) {
    return uvec4(bits, bits >> 8u, bits >> 16u, bits >> 24u) & 255u;
}

// Each packed margin counts complete matrix zones from its own edge.
uvec4 active_zone_bounds(uint bits) {
    uvec4 margin = unpack_margins(bits);
    return uvec4(margin.x, MATRIX_ZONE_COLUMNS - margin.y,
                 margin.z, MATRIX_ZONE_ROWS - margin.w);
}

float matrix_zone_neighbor_difference(uint index, float value, uvec4 bounds) {
    uint x = index % MATRIX_ZONE_COLUMNS;
    uint y = index / MATRIX_ZONE_COLUMNS;
    float difference = 0.0;
    uint count = 0u;

    if (x > bounds.x) {
        difference += abs(value - metered_zone_average[index - 1u]);
        count++;
    }
    if (x + 1u < bounds.y) {
        difference += abs(value - metered_zone_average[index + 1u]);
        count++;
    }
    if (y > bounds.z) {
        difference += abs(
            value - metered_zone_average[index - MATRIX_ZONE_COLUMNS]
        );
        count++;
    }
    if (y + 1u < bounds.w) {
        difference += abs(
            value - metered_zone_average[index + MATRIX_ZONE_COLUMNS]
        );
        count++;
    }

    return difference / float(max(count, 1u));
}

float matrix_center_emphasis(uvec2 zone, uvec4 bounds) {
    // Scale in active-picture coordinates. The wider axis follows the
    // oriented grid, and the fourth-power falloff keeps the thirds near peak.
    vec2 position = (vec2(zone - bounds.xz) + 0.5) / vec2(bounds.yw - bounds.xz);
    vec2 centered = (2.0 * position - vec2(1.0)) / METERING_MATRIX_CENTER_RADII;
    float radius_squared = dot(centered, centered);
    return exp2(-METERING_MATRIX_CENTER_FALLOFF * radius_squared * radius_squared);
}

float matrix_subject_evidence(float delta) {
    float contrast = smoothstep(
        METERING_MATRIX_DIFFERENCE_MIN,
        METERING_MATRIX_DIFFERENCE_MAX,
        abs(delta)
    );
    // Limit the extra emphasis on bright windows and lights. Both signs
    // share the same baseline and meet at zero contrast.
    return delta > 0.0 ? METERING_MATRIX_BRIGHT_EVIDENCE * contrast : contrast;
}

float matrix_zone_reliability(uint index, float zone_average, uvec4 bounds) {
    // Mixed zones and isolated outliers are less reliable than coherent image
    // regions, but neither can be discarded completely.
    float spread_reliability = 1.0 - METERING_MATRIX_SPREAD_PENALTY * smoothstep(
        METERING_MATRIX_SPREAD_MIN,
        METERING_MATRIX_SPREAD_MAX,
        metered_zone_spread[index]
    );
    float neighbor_difference = matrix_zone_neighbor_difference(
        index, zone_average, bounds
    );
    float coherence_reliability = 1.0 - METERING_MATRIX_COHERENCE_PENALTY * smoothstep(
        METERING_MATRIX_COHERENCE_MIN,
        METERING_MATRIX_COHERENCE_MAX,
        neighbor_difference
    );
    return spread_reliability * coherence_reliability;
}

vec2 matrix_zone_partial(uint index, float reference_average) {
    if (index >= MATRIX_ZONE_COUNT) {
        return vec2(0.0);
    }

    uvec4 bounds = active_zone_bounds(metered_active_margins);
    uvec2 zone = uvec2(index % MATRIX_ZONE_COLUMNS, index / MATRIX_ZONE_COLUMNS);
    if (any(lessThan(zone, bounds.xz)) || any(greaterThanEqual(zone, bounds.yw))) {
        return vec2(0.0);
    }

    float zone_average = metered_zone_average[index];
    float emphasis = matrix_center_emphasis(zone, bounds);
    float evidence = matrix_subject_evidence(zone_average - reference_average);
    float spatial_weight = 1.0 + METERING_MATRIX_SPATIAL_SCALE * emphasis *
                           mix(METERING_MATRIX_BASE_EMPHASIS, 1.0, evidence);
    float weight = spatial_weight * matrix_zone_reliability(index, zone_average, bounds);
    return vec2(zone_average * weight, weight);
}

void reduce_matrix_partials(uint tid, vec2 partial) {
    matrix_partial[tid] = partial;

    for (uint size = METERING_REDUCTION_SIZE >> 1u;
         size >= 4u;
         size >>= 1u) {
        barrier();
        if (tid < size) {
            matrix_partial[tid] += matrix_partial[tid + size];
        }
    }
    barrier();
    // Finish the same reduction tree in the thread that publishes the result.
    if (tid == 0u) {
        matrix_partial[0] = (matrix_partial[0] + matrix_partial[2]) +
                            (matrix_partial[1] + matrix_partial[3]);
    }
}

void publish_averages(float matrix_average, float matrix_weight) {
    // Exposure uses the separate histogram and matrix averages below: each
    // branch solves and constrains its own EV before the EVs are blended.
    // The blended PQ average is published for reporting and the auto-exposure
    // enable check; it is not the average used to solve either exposure branch.
    metered_histogram_average = histogram_average;
    metered_matrix_average = matrix_average;
    metered_matrix_blend = matrix_weight;
    metered_avg_i = pq_to_uint(
        mix(histogram_average, matrix_average, matrix_weight)
    );
}

void publish_matrix_average(uint tid) {
    if (tid != 0u) return;
    if (!(matrix_partial[0].y > 0.0)) {
        publish_averages(histogram_average, 0.0);
        return;
    }
    float average = matrix_partial[0].x / matrix_partial[0].y;
    publish_averages(average, METERING_MATRIX_WEIGHT);
}

// A block owns four consecutive bins. The first bin reaching the target
// is preceded by exactly as many cumulative counts below it. Strict
// comparison keeps one-based ranks correct across empty bins.
uint find_percentile_bin(uint first, uvec3 cumulative, uint target) {
    uvec3 below = uvec3(lessThan(cumulative, uvec3(target)));
    return first + below.x + below.y + below.z;
}

// Round up to a one-based rank with a minimum of one.
uint percentile_target(uint sample_count, float percentile) {
    return max(uint(ceil(float(sample_count) * percentile)), 1u);
}

void publish_histogram_statistics(uint tid, uint first, uvec4 counts) {
    uint cumulative_before = tid == 0u ? 0u : histogram_scan[0][tid - 1u];
    uint cumulative = histogram_scan[0][tid];
    uint total = histogram_scan[0][METERING_REDUCTION_SIZE - 1u];
    if (tid == 0u) {
        metered_histogram_count = total;
    }
    // Each rank belongs to one block, including when several ranks coincide.
    uint x = cumulative_before + counts.x;
    uint y = x + counts.y;
    uvec3 prefix = uvec3(x, y, y + counts.z);
    uint black = percentile_target(total, METERING_BLACK_PERCENTILE);
    uint white = percentile_target(total, METERING_WHITE_PERCENTILE);
    uint median = percentile_target(total, METERING_MEDIAN_PERCENTILE);
    uint diffuse = percentile_target(total, METERING_DIFFUSE_WHITE_PERCENTILE);
    if (cumulative_before < black && black <= cumulative) {
        metered_min_i = metering_bin_first_code(find_percentile_bin(first, prefix, black));
    }
    if (cumulative_before < white && white <= cumulative) {
        uint index = find_percentile_bin(first, prefix, white);
        metered_max_i = metering_bin_last_code(index);
    }
    if (cumulative_before < median && median <= cumulative) {
        uint index = find_percentile_bin(first, prefix, median);
        metered_median_i = metering_bin_center_code(index);
    }
    if (cumulative_before < diffuse && diffuse <= cumulative) {
        uint index = find_percentile_bin(first, prefix, diffuse);
        metered_diffuse_white_i = metering_bin_center_code(index);
    }
}

void reduce_histogram_average(
    uint tid,
    uint first,
    uvec4 counts
) {
    scan_histogram_blocks(tid, sum_histogram_block(counts));

    uint global_total = histogram_scan[0][METERING_REDUCTION_SIZE - 1u];
    uvec2 global_targets = average_trim_targets(global_total);
    uint global_before = tid == 0u ? 0u : histogram_scan[0][tid - 1u];

    reduce_average_partials(
        tid,
        global_histogram_average_partial(
            counts,
            first,
            global_before,
            global_targets
        )
    );

    if (tid == 0u) {
        uint global_retained = global_targets.y - global_targets.x;
        histogram_average = average_partial[0] /
                            float(max(global_retained, 1u));
    }
    barrier();
}

// D3D11 needs a uniform condition around workgroup barriers. Use only
// shader parameters here. The map binding already excludes inactive output
// frames unless diagnostics requested the map. Match the other matrix pass.
bool matrix_collection_requested() {
    bool preview = preview_metering > 0u;
    bool scene = temporal_stable_duration > 0.0 && temporal_stable_scene_change > 0u;
    bool automatic_or_scene = auto_exposure_anchor > 0.0 && (exposure_value == 0.0 || scene);
    return enable_metering > 1u && (preview || automatic_or_scene);
}

void refine_average_with_matrix(uint tid) {
    // All invocations must participate in the shared-memory barriers.
    vec2 partial = matrix_zone_partial(tid, histogram_average);
    if (preview_metering > 0u && tid < MATRIX_ZONE_COUNT) {
        // Publish weights separately; zone spreads remain read-only in this pass.
        metered_zone_preview_weight[tid] = partial.y;
    }

    reduce_matrix_partials(tid, partial);

    publish_matrix_average(tid);
}

void reduce_metering_statistics() {
    uint tid = gl_LocalInvocationIndex;
    uint first = tid * METERING_BINS_PER_THREAD;
    uvec4 counts = load_histogram_block(first);

    reduce_histogram_average(tid, first, counts);
    publish_histogram_statistics(tid, first, counts);
    if (matrix_collection_requested()) {
        refine_average_with_matrix(tid);
    } else if (tid == 0u) {
        // Replace last frame's matrix result. No zone array is read on this path.
        publish_averages(histogram_average, 0.0);
    }
}

void hook() { reduce_metering_statistics(); }

//!HOOK OUTPUT
//!BIND METERING
//!BIND METERED
//!BIND SCENE_DSM
//!BIND SCENE_RESPONSE
//!SAVE EMPTY
//!WIDTH 32
//!HEIGHT 1
//!COMPUTE 32 1 32 1
//!WHEN temporal_stable_duration 0 > temporal_stable_scene_change preview_metering + *
//!DESC metering (scene adaptation)

// Online changepoint detection with diffusion score matching (DSM) and a
// diagonal Gaussian model with known observation variance. A new-shot
// hypothesis begins immediately before the current observation.
// [Robust and Scalable Bayesian Online Changepoint Detection](https://proceedings.mlr.press/v202/altamirano23a.html)
//
// The prior uses shot-mean statistics rotated into their covariance
// eigenbasis. Each axis stores inverse variance as precision and
// precision times mean as information. Isotropic observation noise
// stays diagonal under the rotation. The empirical prior was calibrated
// on the first half of one film.
const float TAU = 6.283185307179586;
const uint DSM_CAPACITY = 32u;

// Center and scale the PQ features before rotation. Changes to these units
// require recalibrating the prior, noise model and missing-matrix offset.
const float DSM_OBSERVATION_CENTER = 0.5;
const float DSM_OBSERVATION_SCALE = 10.0;
const float DSM_SIGMA_SQUARED = 0.0625;
// Diffusion scale in the rotated observation coordinates; independent of
// the broad prior variance even though their current values coincide.
const float DSM_DIFFUSION_SCALE_SQUARED = 9.0;
const vec4 DSM_PRIOR_PRECISION = vec4(
    20.0, 20.0, 12.07577751, 0.28347464
);
const vec4 DSM_PRIOR_INFORMATION = vec4(
    -0.48453845, -4.1910885, -9.1981883, 0.45147989
);
const mat4 DSM_PRIOR_ROTATION = mat4(
    vec4(0.7886, 0.3150, 0.2151, -0.4823),
    vec4(-0.1829, -0.6728, 0.4965, -0.5170),
    vec4(-0.0119, -0.2056, -0.8273, -0.5226),
    vec4(-0.5870, 0.6370, 0.1510, -0.4763)
);
const float DSM_MATRIX_IMPUTATION_Z = 0.02433227;
// A broad zero-mean Gaussian with variance 9 per axis gives unusual new
// shots an alternative to the narrower empirical prior.
const float DSM_PRIOR_BROAD_WEIGHT = 0.1;
const float DSM_PRIOR_BROAD_VARIANCE = 9.0;
const float DSM_OUTLIER_VARIANCE = 64.0;
const float DSM_CONTAMINATION = 0.02;
const float DSM_SHOT_SECONDS = 5.0;
const float DSM_SHORT_SECONDS = 0.15;
const float DSM_MAX_GAP = 1.0;
const float DSM_FAST_RESPONSE_MIN = 0.20;
const float DSM_FAST_RESPONSE_MAX = 0.80;
const float DSM_CUT_PROBABILITY = 0.95;

shared vec4 dsm_z;
shared vec4 dsm_precision_step;
shared vec4 dsm_information_step;
shared float dsm_logits[DSM_CAPACITY + 1u];
shared float dsm_ages[DSM_CAPACITY + 1u];
shared uint dsm_selected[DSM_CAPACITY];
shared uint dsm_operation;
shared uint dsm_old_count;
shared uint dsm_next_count;
shared uint dsm_read_bank;
shared uint dsm_bad_history;
shared float dsm_dt;
shared float dsm_log_hazard;
shared float dsm_log_kept;
shared vec2 dsm_terms[DSM_CAPACITY];
shared float dsm_log_outlier;
shared vec4 dsm_new_prior_precision;
shared vec4 dsm_new_prior_information;

// All passes classify the same media clock against their own history.
// Only the region pass needs the original image geometry.
struct FrameContext {
    float pts;
    bool valid_pts;
};

FrameContext read_frame_context() {
    return FrameContext(PTS, !isnan(PTS) && !isinf(PTS));
}

const float PTS_EPSILON = 1e-6;
const uint TIME_INITIAL = 0u;
const uint TIME_ADVANCE = 1u;
const uint TIME_REPEAT = 2u;
const uint TIME_REVERSE = 3u;
const uint TIME_GAP = 4u;
const uint TIME_INVALID = 5u;

struct TemporalStep {
    float elapsed;
    uint event;
};

TemporalStep evaluate_temporal_step(
    FrameContext frame, bool valid, float previous, float max_gap
) {
    // A single result avoids nested early exits when this is inlined in HLSL.
    bool initialized = valid && !any(bvec2(isnan(previous), isinf(previous)));
    float dt = frame.pts - previous;
    bool repeat = abs(dt) <= PTS_EPSILON;
    uint movement = dt < 0.0 ? TIME_REVERSE : (dt > max_gap ? TIME_GAP : TIME_ADVANCE);
    uint event = !frame.valid_pts ? TIME_INVALID :
                 !initialized ? TIME_INITIAL : (repeat ? TIME_REPEAT : movement);
    return TemporalStep(frame.valid_pts && initialized && !repeat ? dt : 0.0, event);
}

bool dsm_finite(float x) {
    return !any(bvec2(isnan(x), isinf(x)));
}

float dsm_log_add_exp(float a, float b) {
    float largest = max(a, b);
    return largest + log(exp(a - largest) + exp(b - largest));
}

void dsm_clear_response(FrameContext frame) {
    scene_fast_strength = 0.0;
    scene_change_log_bayes = 0.0;
    scene_hard_cut = 0u;
    scene_confirmed_probability = 0.0;
    scene_boundary_age = 0.0;
    scene_boundary_confidence = 0.0;
    scene_observation_valid = 0u;
    scene_observation_pts = floatBitsToUint(frame.pts);
}

// Evaluate independent checks together. Short-circuit chains expand into
// nested branches and repeated buffer loads in the D3D11 translation.
bool dsm_valid_pq(float value) {
    return all(bvec3(dsm_finite(value), value >= 0.0, value <= 1.0));
}

const uint METERING_CODE_BITS = 12u;
const uint METERING_HISTOGRAM_BITS = 10u;
const uint METERING_HISTOGRAM_SIZE = 1u << METERING_HISTOGRAM_BITS;
const uint METERING_BIN_SHIFT = METERING_CODE_BITS - METERING_HISTOGRAM_BITS;

uint metering_bin_from_code(uint code) {
    return code >> METERING_BIN_SHIFT;
}

// The calibrated scene model uses normalized bin centers on the histogram grid.
float dsm_percentile_pq(uint code) {
    return (float(metering_bin_from_code(code)) + 0.5) / float(METERING_HISTOGRAM_SIZE);
}

vec4 dsm_observation() {
    // Normal output only uses matrix zones requested by the exposure policy.
    float matrix = metered_matrix_average;
    bool matrix_valid = all(bvec3(metered_scene_matrix > 0u, metered_matrix_blend > 0.0,
                                  dsm_valid_pq(matrix)));
    vec4 observation = (vec4(
        metered_histogram_average,
        dsm_percentile_pq(metered_median_i),
        dsm_percentile_pq(metered_diffuse_white_i),
        matrix_valid ? matrix : DSM_OBSERVATION_CENTER
    ) - DSM_OBSERVATION_CENTER) * DSM_OBSERVATION_SCALE;
    // Impute a missing matrix average with the histogram average plus a
    // calibrated offset in scaled feature units. The rotation mixes all four
    // inputs, so substituting zero would skew the other axes too.
    if (!matrix_valid) {
        observation.w = observation.x + DSM_MATRIX_IMPUTATION_Z;
    }
    return DSM_PRIOR_ROTATION * observation;
}

const uint HISTORY_HOLD = 0u;
const uint HISTORY_RESET = 1u;
const uint HISTORY_UPDATE = 2u;
const uint HISTORY_INVALIDATE = 5u;

bool dsm_updating() {
    return dsm_operation == HISTORY_RESET || dsm_operation == HISTORY_UPDATE;
}

bool dsm_observation_available() {
    return all(bvec3(metered_region_pending == 0u, metered_histogram_count > 0u,
                     dsm_valid_pq(metered_histogram_average)));
}

// A different active region, matrix source or spatial filter starts a new model.
bool dsm_model_matches() {
    return all(bvec3(metered_region_changed == 0u, dsm_matrix_observed == metered_scene_matrix,
                     dsm_spatial_level == uint(spatial_stable_level)));
}

bool dsm_posterior_valid() {
    uint count = dsm_count;
    float age = dsm_accepted_age;
    bool valid_age = all(bvec2(dsm_finite(age), age >= 0.0));
    return all(bvec4(count > 0u, count <= DSM_CAPACITY, dsm_bank <= 1u, valid_age));
}

uint dsm_history_action(TemporalStep step, bool same_observation, bool posterior_valid) {
    // Replacing a paused clip can reuse both its PTS and the storage buffers.
    bool redraw = step.event == TIME_REPEAT && same_observation;
    bool advance = all(bvec3(step.event == TIME_ADVANCE, posterior_valid, dsm_finite(step.elapsed)));
    return redraw ? HISTORY_HOLD : (advance ? HISTORY_UPDATE : HISTORY_RESET);
}

struct DsmUpdate {
    float log_outlier;
    vec4 precision_step;
    vec4 information_step;
};

DsmUpdate dsm_observation_update(vec4 z) {
    float log_outlier = log(DSM_CONTAMINATION) - 0.5 * dot(vec4(1.0),
        vec4(log(TAU * DSM_OUTLIER_VARIANCE)) +
        z * z / DSM_OUTLIER_VARIANCE
    );
    vec4 a = 1.0 / (1.0 + z * z / DSM_DIFFUSION_SCALE_SQUARED);
    vec4 derivative = -2.0 * z * a * a / DSM_DIFFUSION_SCALE_SQUARED;
    // omega=sigma²/2: prec += a/sigma², information += a*z/sigma²-a'.
    return DsmUpdate(log_outlier, a / DSM_SIGMA_SQUARED,
                     (a * z / DSM_SIGMA_SQUARED) - derivative);
}

float dsm_log_cut_prior(float elapsed) {
    float h = elapsed / DSM_SHOT_SECONDS;
    float hazard = h < 0.001 ? h * (1.0 - h * 0.5 + h * h / 6.0)
                              : 1.0 - exp(-h);
    return log(max(hazard, 1e-12));
}

void dsm_prepare(FrameContext frame) {
    dsm_bad_history = 0u;
    bool compatible = dsm_model_matches();
    if (!frame.valid_pts || !dsm_observation_available()) {
        // A missing sample clears the response. A clock or model change
        // also discards the posterior before the next usable observation.
        bool discard_history = !frame.valid_pts || !compatible;
        dsm_operation = discard_history ? HISTORY_INVALIDATE : HISTORY_HOLD;
        if (discard_history) dsm_valid = 0u;
        dsm_clear_response(frame);
        return;
    }
    TemporalStep step = evaluate_temporal_step(
        frame, compatible && dsm_valid > 0u, uintBitsToFloat(dsm_last_pts), DSM_MAX_GAP
    );
    dsm_z = dsm_observation();
    dsm_operation = dsm_history_action(
        step, all(equal(dsm_z, dsm_last_observation)), dsm_posterior_valid()
    );
    if (!dsm_updating()) return;

    dsm_dt = step.elapsed;
    bool reset = dsm_operation == HISTORY_RESET;
    dsm_old_count = reset ? 0u : dsm_count;
    dsm_read_bank = reset ? 0u : dsm_bank;
    if (!reset) dsm_log_hazard = dsm_log_cut_prior(dsm_dt);
    DsmUpdate update = dsm_observation_update(dsm_z);
    dsm_log_outlier = update.log_outlier;
    dsm_precision_step = update.precision_step;
    dsm_information_step = update.information_step;
}

float dsm_predictive(vec4 prec, vec4 information) {
    vec4 variance = DSM_SIGMA_SQUARED + 1.0 / prec;
    vec4 residual = dsm_z - information / prec;
    float normal = -0.5 * dot(vec4(1.0),
        log(TAU * variance) + residual * residual / variance
    ) + log(1.0 - DSM_CONTAMINATION);
    return dsm_log_add_exp(normal, dsm_log_outlier);
}

// Score a new shot under both prior components, adding observation variance
// to each. Report which component contributes more predictive mass.
float dsm_prior_log_normal(vec4 w, out bool core) {
    vec4 core_variance = 1.0 / DSM_PRIOR_PRECISION + DSM_SIGMA_SQUARED;
    vec4 core_residual = w - DSM_PRIOR_INFORMATION / DSM_PRIOR_PRECISION;
    float log_core = log(1.0 - DSM_PRIOR_BROAD_WEIGHT) - 0.5 * dot(vec4(1.0),
        log(TAU * core_variance) +
        core_residual * core_residual / core_variance
    );
    float broad_variance = DSM_PRIOR_BROAD_VARIANCE + DSM_SIGMA_SQUARED;
    float log_broad = log(DSM_PRIOR_BROAD_WEIGHT) - 0.5 * dot(vec4(1.0),
        vec4(log(TAU * broad_variance)) +
        w * w / broad_variance
    );
    core = log_core >= log_broad;
    return dsm_log_add_exp(log_core, log_broad);
}

// Choose the new-shot state prior by the normal-component responsibility.
// This is a hard assignment, not a full posterior mixture; the state stays
// one Gaussian per hypothesis.
void dsm_prepare_new_hypothesis() {
    bool core;
    float prior_normal = dsm_prior_log_normal(dsm_z, core) +
                         log(1.0 - DSM_CONTAMINATION);
    dsm_new_prior_precision = core
        ? DSM_PRIOR_PRECISION : vec4(1.0 / DSM_PRIOR_BROAD_VARIANCE);
    dsm_new_prior_information = core
        ? DSM_PRIOR_INFORMATION : vec4(0.0);

    // Thread zero seeds the extra candidate so every lane can score an old hypothesis.
    if (dsm_operation == HISTORY_UPDATE) {
        dsm_next_count = min(dsm_old_count + 1u, DSM_CAPACITY);
        dsm_selected[0] = dsm_old_count;
        float log_predictive = dsm_log_add_exp(prior_normal, dsm_log_outlier);
        dsm_logits[dsm_old_count] = dsm_log_hazard + log_predictive;
        dsm_ages[dsm_old_count] = 0.0;
    }
}

void dsm_candidate(uint index) {
    uint slot = dsm_read_bank * DSM_CAPACITY + index;
    vec4 prec = dsm_precision[slot];
    vec4 information = dsm_information[slot];
    float weight = dsm_weights[slot];
    float age = dsm_age[slot];
    bool valid_state = all(bvec3(dsm_finite(weight), dsm_finite(age), age >= 0.0));
    bool valid_model = all(bvec4(all(greaterThan(prec, vec4(0.0))), !any(isinf(prec)),
                                 !any(isnan(information)), !any(isinf(information))));
    bool valid = valid_state && valid_model;
    if (!valid) {
        atomicOr(dsm_bad_history, 1u);
        return;
    }
    float logit = weight - dsm_dt / DSM_SHOT_SECONDS + dsm_predictive(prec, information);
    // Ages avoid subtracting two large absolute timestamps for short runs.
    float next_age = age + dsm_dt;
    dsm_logits[index] = logit;
    dsm_ages[index] = next_age;
    if (!all(bvec2(dsm_finite(logit), dsm_finite(next_age)))) {
        atomicOr(dsm_bad_history, 1u);
    }
}

void dsm_rank(uint index) {
    // Each old hypothesis owns one unique rank; ties retain index order.
    // Slot zero always retains the new hypothesis, regardless of its weight.
    float score = dsm_logits[index];
    uint rank = 1u;
    for (uint j = 0u; j < dsm_old_count; j++) {
        float other = dsm_logits[j];
        rank += uint(j < index ? other >= score : other > score);
    }
    if (rank < DSM_CAPACITY) {
        dsm_selected[rank] = index;
    }
}

void dsm_mass_terms(uint index) {
    float old_largest = dsm_logits[dsm_selected[1]];
    float largest = max(old_largest, dsm_logits[dsm_old_count]);
    if (index < dsm_next_count) {
        // The two sums consume terms in input order and retained rank order.
        dsm_terms[index] = vec2(
            index < dsm_old_count ? exp(dsm_logits[index] - old_largest) : 0.0,
            exp(dsm_logits[dsm_selected[index]] - largest)
        );
    }
}

struct DsmPosterior {
    float log_bayes;
    float log_total;
    float log_kept;
};

struct DsmResponse {
    float log_bayes;
    float strength;
    float confirmed_probability;
    float boundary_age;
    float boundary_confidence;
};

bool dsm_confirmed_cut(DsmResponse response) {
    return response.confirmed_probability >= DSM_CUT_PROBABILITY;
}

DsmResponse dsm_scene_response(DsmPosterior posterior, float accepted_age) {
    float short_mass = 0.0;
    float confirmed_mass = 0.0;
    float peak_mass = 0.0;
    float boundary_age = 0.0;
    // At low frame rates, allow the next observation to confirm a cut.
    float confirmation_window = max(DSM_SHORT_SECONDS, dsm_dt);
    for (uint i = 0u; i <= dsm_old_count; i++) {
        if (dsm_ages[i] <= confirmation_window + PTS_EPSILON) {
            float mass = exp(dsm_logits[i] - posterior.log_total);
            if (dsm_ages[i] <= DSM_SHORT_SECONDS + PTS_EPSILON) {
                short_mass += mass;
            }
            // Require a second observation and exclude every hypothesis
            // already present when the last event (or bootstrap) was accepted.
            if (dsm_ages[i] > PTS_EPSILON && dsm_ages[i] < accepted_age - PTS_EPSILON) {
                confirmed_mass += mass;
                if (mass > peak_mass) {
                    peak_mass = mass;
                    boundary_age = dsm_ages[i];
                }
            }
        }
    }
    float strength = smoothstep(
        DSM_FAST_RESPONSE_MIN, DSM_FAST_RESPONSE_MAX, clamp(short_mass, 0.0, 1.0)
    );
    // Declare a cut only after enough posterior mass has survived a
    // second observation. The exposure layer can react earlier when the
    // predictive evidence and EV step also meet its protection thresholds.
    // Conditional on a recent eligible boundary, how much of the mass
    // agrees on its most likely start time? Zero age means no candidate.
    float confidence = confirmed_mass > 0.0 ? peak_mass / confirmed_mass : 0.0;
    return DsmResponse(posterior.log_bayes, strength, clamp(confirmed_mass, 0.0, 1.0),
                       boundary_age, clamp(confidence, 0.0, 1.0));
}

DsmPosterior dsm_finalize_posterior() {
    // Compare the old mixture's predictive evidence with the new hypothesis.
    // Rank one is the strongest old hypothesis because rank zero is reserved for the new one.
    float old_largest = dsm_logits[dsm_selected[1]];
    vec2 sums = vec2(0.0);
    for (uint i = 0u; i < dsm_next_count; i++) {
        sums += dsm_terms[i];
    }
    float old_total = sums.x;
    float log_old_predictive = old_largest + log(old_total) +
                               dsm_dt / DSM_SHOT_SECONDS;
    // Compare predictive explanations before the time-based cut prior. This
    // evidence can drive temporary exposure protection without confirming a cut.
    float log_bayes = dsm_logits[dsm_old_count] - dsm_log_hazard - log_old_predictive;

    // The old candidates were already reduced for predictive evidence.
    // Rescale that sum and add the new hypothesis instead of reducing again.
    float new_logit = dsm_logits[dsm_old_count];
    float largest = max(old_largest, new_logit);
    float total = old_total * exp(old_largest - largest) +
                  exp(new_logit - largest);
    float log_total = largest + log(total);
    return DsmPosterior(log_bayes, log_total, largest + log(sums.y));
}

void dsm_write(uint index) {
    uint selected = dsm_operation == HISTORY_RESET ? 0u : dsm_selected[index];
    bool prior = dsm_operation == HISTORY_RESET || selected == dsm_old_count;
    uint source = dsm_read_bank * DSM_CAPACITY + selected;
    uint target = (1u - dsm_read_bank) * DSM_CAPACITY + index;
    dsm_weights[target] = dsm_operation == HISTORY_RESET ? 0.0 :
                          dsm_logits[selected] - dsm_log_kept;
    dsm_age[target] = prior ? 0.0 : dsm_ages[selected];
    vec4 prec = prior ? dsm_new_prior_precision : dsm_precision[source];
    vec4 information = prior ? dsm_new_prior_information : dsm_information[source];
    dsm_precision[target] = prec + dsm_precision_step;
    dsm_information[target] = information + dsm_information_step;
}

// Publish only after all lanes have written the new bank.
void dsm_commit_history(FrameContext frame, float accepted_age) {
    dsm_bank = 1u - dsm_read_bank;
    dsm_count = dsm_next_count;
    dsm_last_pts = floatBitsToUint(frame.pts);
    dsm_last_observation = dsm_z;
    dsm_accepted_age = accepted_age;
    dsm_matrix_observed = metered_scene_matrix;
    dsm_spatial_level = uint(spatial_stable_level);
    dsm_valid = 1u;
}

void dsm_publish_scene_response(FrameContext frame, DsmResponse response) {
    scene_change_log_bayes = response.log_bayes;
    scene_fast_strength = response.strength;
    scene_confirmed_probability = response.confirmed_probability;
    scene_boundary_age = response.boundary_age;
    scene_boundary_confidence = response.boundary_confidence;
    scene_hard_cut = uint(dsm_confirmed_cut(response));
    scene_observation_pts = floatBitsToUint(frame.pts);
    scene_observation_valid = 1u;
}

void hook() {
    uint tid = gl_LocalInvocationIndex;
    FrameContext frame = read_frame_context();
    if (tid == 0u) {
        dsm_prepare(frame);
        if (dsm_updating()) {
            dsm_prepare_new_hypothesis();
        }
    }
    barrier();
    if (!dsm_updating()) return;

    // A reset has zero old hypotheses. Keep the barriers uniform while
    // restricting each stage to the lanes that own an input or output.
    bool candidate = tid < dsm_old_count;
    if (candidate) dsm_candidate(tid);
    barrier();
    bool retain = dsm_operation == HISTORY_UPDATE && dsm_bad_history == 0u;
    if (retain && candidate) dsm_rank(tid);
    barrier();
    if (retain) dsm_mass_terms(tid);
    barrier();
    DsmResponse response = DsmResponse(0.0, 0.0, 0.0, 0.0, 0.0);
    float accepted_age = 0.0;
    if (tid == 0u) {
        if (dsm_bad_history > 0u) {
            dsm_operation = HISTORY_RESET;
        }
        if (dsm_operation == HISTORY_RESET) {
            dsm_next_count = 1u;
        } else {
            DsmPosterior posterior = dsm_finalize_posterior();
            dsm_log_kept = posterior.log_kept;
            accepted_age = dsm_accepted_age + dsm_dt;
            response = dsm_scene_response(posterior, accepted_age);
            if (dsm_confirmed_cut(response)) accepted_age = 0.0;
        }
    }
    barrier();
    if (tid < dsm_next_count) dsm_write(tid);
    memoryBarrierBuffer();
    barrier();
    if (tid == 0u) {
        dsm_commit_history(frame, accepted_age);
        dsm_publish_scene_response(frame, response);
    }
}

//!HOOK OUTPUT
//!BIND REGION_HISTORY
//!BIND METERED
//!BIND SCENE_DSM
//!BIND SCENE_RESPONSE
//!BIND OUTPUT_TEMPORAL
//!BIND METADATA
//!BIND PREVIEW_DATA
//!SAVE DETAIL
//!WIDTH 1
//!HEIGHT 1
//!COMPUTE 1 1
//!DESC metering (metadata)

// Frame output contract. HOOKED carries linear BT.2020 relative to reference
// white. Apply exposure_scale once before the forward LUT or detail guide.
// Curve anchors are neutral J. LUT lightness includes H-K compensation (Jhk).
// The reverse LUT returns relative RGB. Only recover negative channels here.
// Leave display headroom and target gamut fitting to the downstream mapper.

// Exposure and curve history share OUTPUT_TEMPORAL to make room for
// PREVIEW_DATA within the existing seven storage buffer bindings.
// This unconditional pass only writes buffers. Its existing 1x1 target keeps
// DETAIL bindable. Only the enabled guide replaces it with sampled data.

// Metadata owns the curve clock and sends one policy to all LUT samples.
// Full protection displays the target without touching history. Partial
// protection moves the display toward the target while reducing its influence
// on history. A redraw keeps both the displayed and stored samples intact.

const float DEFAULT_PEAK_NITS = 1000.0;
const float EXPOSURE_MIN_LUMINANCE = 1e-6;

// Fixed histogram-branch policy: blend toward the content-white exposure
// constraint and retain half of the highlight headroom when limiting darkening.
const float AUTO_EXPOSURE_MEDIAN_WHITE_CAP = 1.5;
const float AUTO_EXPOSURE_WHITE_CONSTRAINT = 0.25;
const float AUTO_EXPOSURE_HEADROOM_RETENTION = 0.5;

// Matches the declared range of exposure_value and exposure_value_offset.
const float EXPOSURE_EV_LIMIT = 64.0;

// Shared minimum time constant for the exposure integrator and curve LUT ramp.
const float TEMPORAL_MIN_TIME_CONSTANT = 1.0 / 240.0;

// Filter automatic exposure in its final EV domain so observation noise cannot
// become a large nonlinear luminance change. Manual exposure remains direct.
const float EXPOSURE_RISE_TIME_SCALE = 0.50;
const float EXPOSURE_FALL_TIME_SCALE = 0.35;

// IMQ soft threshold in EV. Covariance is dimensionless, normalized so its
// unweighted continuous-time equilibrium is one; there is no reference fps.
const float EXPOSURE_WOLF_OUTLIER_EV = 0.5;
const float EXPOSURE_INITIAL_VARIANCE = 1.0;
const float EXPOSURE_WOLF_VARIANCE_MIN = 1e-6;
const float EXPOSURE_WOLF_VARIANCE_MAX = 1e6;

// Full protection requires a 4:1 change likelihood, a new target step,
// and a mismatch with the filter. Fade in over the last quarter of each
// threshold so a small metering change cannot toggle the whole correction.
const float EXPOSURE_PROTECTION_LOG_BAYES = 1.3862943611198906;
const float EXPOSURE_PROTECTION_TRIGGER_EV = 0.5;
const float EXPOSURE_PROTECTION_TARGET_STEP_EV = 0.2;
const float EXPOSURE_PROTECTION_ONSET = 0.75;

// Phase 0..1 controls the fade. The extra half unit holds full protection
// for up to half a release interval before the fade begins.
const float EXPOSURE_PROTECTION_RELEASE_SCALE = 0.375;
const float EXPOSURE_PROTECTION_RELEASE_MIN_SECONDS = 0.0625;
const float EXPOSURE_PROTECTION_RELEASE_MAX_SECONDS = 0.25;
const float EXPOSURE_PROTECTION_MAX_PHASE = 1.5;
const float EXPOSURE_PROTECTION_HOLD_EV = 0.1;
const float EXPOSURE_PROTECTION_END_EV = 0.05;

// Scene probability selects the faster exposure and curve response scales.
const float OUTPUT_TEMPORAL_SCENE_TIME_SCALE = 0.125;
const float CURVE_TEMPORAL_RESPONSE_TIME_SCALE = 0.0625;

// Compute the PTS-derived coefficients once per frame. Every LUT sample
// uses the same pair for display and history.
const float CURVE_TEMPORAL_TIME_SCALE = 0.35;

bool finite_float(float value) {
    return !isnan(value) && !isinf(value);
}

const float m1 = 2610.0 / 4096.0 / 4.0;
const float m2 = 2523.0 / 4096.0 * 128.0;
const float c1 = 3424.0 / 4096.0;
const float c2 = 2413.0 / 4096.0 * 32.0;
const float c3 = 2392.0 / 4096.0 * 32.0;
const float pw = 10000.0;

float pq_eotf_inv(float x) {
    float t = pow(x / pw, m1);
    return pow((c1 + c2 * t) / (1.0 + c3 * t), m2);
}

float pq_eotf(float x) {
    float t = pow(x, 1.0 / m2);
    return pow(max(t - c1, 0.0) / (c2 - c3 * t), 1.0 / m1) * pw;
}

const float m2_z = 1.7 * m2;

float iz_eotf_inv(float x) {
    float t = pow(x / pw, m1);
    return pow((c1 + c2 * t) / (1.0 + c3 * t), m2_z);
}

float iz_eotf(float x) {
    float t = pow(x, 1.0 / m2_z);
    return pow(max(t - c1, 0.0) / (c2 - c3 * t), 1.0 / m1) * pw;
}

const float d = -0.56;
const float d0 = 1.6295499532821566e-11;

float I_to_J(float I) {
    return ((1.0 + d) * I) / (1.0 + (d * I)) - d0;
}

float J_to_I(float J) {
    return (J + d0) / (1.0 + d - d * (J + d0));
}

float rgb_to_luminance(vec3 rgb) {
    const vec3 coefficients = vec3(0.2627002120112671, 0.6779980715188708, 0.05930171646986196);
    return dot(rgb, coefficients);
}

float sanitize_bounded(float value, float lower_bound, float upper_bound) {
    return value > lower_bound ? min(value, upper_bound) : lower_bound;
}

float sanitize_metadata_pq(float value) {
    return sanitize_bounded(value, 0.0, 1.0);
}

float sanitize_metadata_nits(float value) {
    // Cap metadata at the 10,000 cd/m^2 PQ ceiling used by the forward LUT.
    return sanitize_bounded(value, 0.0, pw);
}

vec3 sanitize_metadata_nits(vec3 value) {
    return vec3(
        sanitize_metadata_nits(value.r),
        sanitize_metadata_nits(value.g),
        sanitize_metadata_nits(value.b)
    );
}

float metadata_nits_to_pq(float value) {
    float luminance = sanitize_metadata_nits(value);
    return luminance > 0.0 ? pq_eotf_inv(luminance) : 0.0;
}

// Quantization scale for PQ12 intensity statistics.
const uint METERING_CODE_BITS = 12u;
const float METERING_CODE_SCALE = float((1u << METERING_CODE_BITS) - 1u);

float to_float(uint x) {
    return float(x) / METERING_CODE_SCALE;
}

// Record the winning source before clamping. A zero black point is valid.
const uint SOURCE_NONE = 0u;
const uint SOURCE_DEFAULT = 1u;
const uint SOURCE_MASTERING = 2u;
const uint SOURCE_MAX_CLL = 3u;
const uint SOURCE_PQ_Y = 4u;
const uint SOURCE_SCENE_RGB = 5u;
const uint SOURCE_SCENE_AVG = 6u;
const uint SOURCE_MEASURED = 7u;
const uint SOURCE_DERIVED = 8u;

bool is_dynamic_source(uint source) {
    return source == SOURCE_PQ_Y || source == SOURCE_SCENE_RGB || source == SOURCE_SCENE_AVG;
}

struct Metric {
    float value;
    uint source;
};

// Intensity constrains exposure. The RGB peak sets the curve input white.
// All luminances are normalized PQ, matrix_weight is a linear fraction.
struct MeteringRange {
    Metric maximum;
    Metric max_rgb;
    Metric minimum;
};

struct MeteringAverage {
    Metric mean;
    float histogram;
    float matrix;
    float matrix_weight;
    float median;
    float diffuse_white;
};

struct ResolvedMetering {
    MeteringRange range;
    MeteringAverage average;
};

// Clamp positive measurements; preserve zero as the missing-value sentinel.
float clamp_measured(float value, float lower, float upper) {
    return value > 0.0 ? clamp(value, lower, upper) : value;
}

// Bound measured averages and percentiles by the robust intensity range.
// In level-1 mixed mode, the average may come from metadata.
ResolvedMetering normalize_metering_metrics(MeteringRange range, MeteringAverage average) {
    float high = range.maximum.value;
    float low = min(range.minimum.value, high);
    range.max_rgb.value = max(range.max_rgb.value, high);
    range.minimum.value = low;
    average.mean.value = clamp_measured(average.mean.value, low, high);
    average.histogram = clamp_measured(average.histogram, low, high);
    average.matrix = clamp_measured(average.matrix, low, high);
    average.median = clamp_measured(average.median, low, high);
    average.diffuse_white = clamp_measured(average.diffuse_white, average.median, high);
    return ResolvedMetering(range, average);
}

// mpv's gpu-next supplies static and dynamic HDR metadata as shader parameters.
// [vo_gpu_next: add chroma location to shader parameters](https://github.com/mpv-player/mpv/pull/15239)
Metric metadata_peak(vec3 scene_rgb, bool has_scene_peak) {
    float pq = sanitize_metadata_pq(max_pq_y);
    float cll = sanitize_metadata_nits(max_cll);
    float white = sanitize_metadata_nits(max_luma);
    Metric peak = Metric(pq_eotf_inv(DEFAULT_PEAK_NITS), SOURCE_DEFAULT);
    if (pq > 0.0) {
        peak = Metric(pq, SOURCE_PQ_Y);
    } else if (has_scene_peak) {
        peak = Metric(metadata_nits_to_pq(rgb_to_luminance(scene_rgb)), SOURCE_SCENE_RGB);
    } else if (cll > 0.0) {
        peak = Metric(metadata_nits_to_pq(cll), SOURCE_MAX_CLL);
    } else if (white > 0.0) {
        peak = Metric(metadata_nits_to_pq(white), SOURCE_MASTERING);
    }
    return peak;
}

Metric metadata_average() {
    float pq = sanitize_metadata_pq(avg_pq_y);
    float average = sanitize_metadata_nits(scene_avg);
    // MaxFALL is the highest frame average across the title and can darken
    // dimmer scenes if used as an exposure anchor.
    return Metric(pq > 0.0 ? pq : metadata_nits_to_pq(average),
                  pq > 0.0 ? SOURCE_PQ_Y : average > 0.0 ? SOURCE_SCENE_AVG : SOURCE_NONE);
}

// Decode each part of the observation only if it contributes to output.
MeteringRange read_measured_range() {
    return MeteringRange(
        Metric(to_float(metered_max_i), SOURCE_MEASURED),
        Metric(uintBitsToFloat(metered_max_rgb), SOURCE_MEASURED),
        Metric(to_float(metered_min_i), SOURCE_MEASURED)
    );
}

MeteringAverage read_measured_average() {
    float mean = to_float(metered_avg_i);
    return MeteringAverage(
        Metric(mean, mean > 0.0 ? SOURCE_MEASURED : SOURCE_NONE),
        sanitize_metadata_pq(metered_histogram_average),
        sanitize_metadata_pq(metered_matrix_average),
        sanitize_bounded(metered_matrix_blend, 0.0, 1.0),
        to_float(metered_median_i), to_float(metered_diffuse_white_i)
    );
}

MeteringRange resolve_range(bool use_measured) {
    if (use_measured) return read_measured_range();

    vec3 scene_rgb = sanitize_metadata_nits(vec3(scene_max_r, scene_max_g, scene_max_b));
    bool has_scene_peak = any(greaterThan(scene_rgb, vec3(0.0)));
    Metric maximum = metadata_peak(scene_rgb, has_scene_peak);
    Metric max_rgb = Metric(maximum.value, SOURCE_DERIVED);
    if (has_scene_peak) {
        float peak = max(max(scene_rgb.r, scene_rgb.g), scene_rgb.b);
        max_rgb = Metric(metadata_nits_to_pq(peak), SOURCE_SCENE_RGB);
    }
    float black = sanitize_metadata_nits(min_luma);
    Metric minimum = Metric(
        metadata_nits_to_pq(black), black > 0.0 ? SOURCE_MASTERING : SOURCE_DEFAULT
    );
    return MeteringRange(maximum, max_rgb, minimum);
}

MeteringAverage resolve_average(bool use_measured) {
    if (use_measured && metered_use_average > 0u) return read_measured_average();
    Metric mean = metadata_average();
    return MeteringAverage(mean, mean.value, mean.value, 0.0, 0.0, 0.0);
}

ResolvedMetering resolve_metering_metrics(bool use_measured) {
    return normalize_metering_metrics(resolve_range(use_measured), resolve_average(use_measured));
}

// Exposure calibration is independent of the color and tone profiles.
// Solve EV from physical luminance, using neutral J for the anchor and cap.
float luminance_to_exposure_lightness(float nits) {
    return I_to_J(iz_eotf_inv(nits));
}

float exposure_lightness_to_luminance(float lightness) {
    return iz_eotf(J_to_I(lightness));
}

float calculate_content_white_exposure(MeteringAverage average) {
    float median = max(pq_eotf(average.median), 0.0);
    float diffuse_white = max(pq_eotf(average.diffuse_white), EXPOSURE_MIN_LUMINANCE);

    // Estimate content white from P80. Bound it by 1.5 * P50 and the PQ
    // peak, with all three quantities expressed in neutral J lightness.
    // The median cap keeps bright highlights from setting content white
    // too high relative to the midtones.
    float median_lightness = luminance_to_exposure_lightness(median);
    float maximum_lightness = luminance_to_exposure_lightness(pw);
    float white_lightness = min(
        luminance_to_exposure_lightness(diffuse_white),
        min(AUTO_EXPOSURE_MEDIAN_WHITE_CAP * median_lightness, maximum_lightness)
    );
    float content_white = max(
        exposure_lightness_to_luminance(max(white_lightness, 0.0)),
        EXPOSURE_MIN_LUMINANCE
    );

    return log2(reference_white / content_white);
}

float constrain_exposure_to_content_white(
    float exposure,
    MeteringAverage average
) {
    if (AUTO_EXPOSURE_WHITE_CONSTRAINT <= 0.0 ||
        average.median <= 0.0 ||
        average.diffuse_white <= 0.0) {
        return exposure;
    }

    float content_white_exposure = calculate_content_white_exposure(average);
    bool constrains_negative = exposure < 0.0 &&
                               content_white_exposure <= 0.0 &&
                               content_white_exposure > exposure;
    bool constrains_positive = exposure > 0.0 &&
                               content_white_exposure >= 0.0 &&
                               content_white_exposure < exposure;
    if (!constrains_negative && !constrains_positive) {
        return exposure;
    }

    return mix(
        exposure,
        content_white_exposure,
        clamp(AUTO_EXPOSURE_WHITE_CONSTRAINT, 0.0, 1.0)
    );
}

float limit_average_exposure(
    float exposure,
    float average,
    float maximum,
    float minimum,
    float negative_limit
) {
    float ev_limit_neg = negative_limit;
    float ev_limit_pos = auto_exposure_limit_positive;

    if (auto_exposure_limit_input > 0) {
        ev_limit_neg = min(ev_limit_neg, log2(maximum / average));
        ev_limit_pos = min(ev_limit_pos, log2(average / minimum));
    }

    return clamp(exposure, -ev_limit_neg, ev_limit_pos);
}

// Limit histogram-branch darkening by the retained highlight headroom.
float histogram_negative_exposure_limit(
    MeteringAverage average,
    float maximum
) {
    float histogram_negative_limit = auto_exposure_limit_negative;
    bool has_content_white = average.median > 0.0 &&
                             average.diffuse_white > 0.0;
    if (AUTO_EXPOSURE_HEADROOM_RETENTION > 0.0 && has_content_white) {
        float highlight_headroom = max(
            log2(maximum / max(reference_white, EXPOSURE_MIN_LUMINANCE)),
            0.0
        );
        float retained_headroom = clamp(
            AUTO_EXPOSURE_HEADROOM_RETENTION,
            0.0,
            1.0
        );
        histogram_negative_limit = min(
            histogram_negative_limit,
            (1.0 - retained_headroom) * highlight_headroom
        );
    }

    return histogram_negative_limit;
}

// Solve and constrain the two exposures separately, then blend in EV space.
// Using metrics.average.mean instead would blend PQ values before exposure solving
// and would bypass the distinct constraints of the two branches.
float calculate_auto_exposure(ResolvedMetering metrics) {
    float white = luminance_to_exposure_lightness(reference_white);
    float anchor = exposure_lightness_to_luminance(auto_exposure_anchor * white);

    float histogram_average = max(
        pq_eotf(metrics.average.histogram),
        EXPOSURE_MIN_LUMINANCE
    );
    float matrix_average = max(pq_eotf(metrics.average.matrix), EXPOSURE_MIN_LUMINANCE);
    float maximum = max(pq_eotf(metrics.range.maximum.value), EXPOSURE_MIN_LUMINANCE);
    float minimum = max(pq_eotf(metrics.range.minimum.value), EXPOSURE_MIN_LUMINANCE);

    float histogram_exposure = log2(anchor / histogram_average);
    float matrix_exposure = log2(anchor / matrix_average);

    // Content-distribution strategies belong to the histogram branch. The
    // matrix branch weights subjects within the same active picture.
    histogram_exposure = constrain_exposure_to_content_white(
        histogram_exposure,
        metrics.average
    );

    float histogram_negative_limit = histogram_negative_exposure_limit(
        metrics.average,
        maximum
    );

    histogram_exposure = limit_average_exposure(
        histogram_exposure,
        histogram_average,
        maximum,
        minimum,
        histogram_negative_limit
    );
    matrix_exposure = limit_average_exposure(
        matrix_exposure,
        matrix_average,
        maximum,
        minimum,
        auto_exposure_limit_negative
    );

    return mix(
        histogram_exposure,
        matrix_exposure,
        clamp(metrics.average.matrix_weight, 0.0, 1.0)
    );
}

const uint EXPOSURE_OFF = 0u;
const uint EXPOSURE_MANUAL = 1u;
const uint EXPOSURE_AUTO_METADATA = 2u;
const uint EXPOSURE_AUTO_MEASURED = 3u;

uint exposure_mode(Metric mean) {
    uint automatic = mean.source == SOURCE_MEASURED
        ? EXPOSURE_AUTO_MEASURED : EXPOSURE_AUTO_METADATA;
    bool enabled = mean.value > 0.0 && auto_exposure_anchor > 0.0;
    return exposure_value != 0.0 ? EXPOSURE_MANUAL : (enabled ? automatic : EXPOSURE_OFF);
}

// All passes classify the same media clock against their own history.
// Only the region pass needs the original image geometry.
struct FrameContext {
    float pts;
    bool valid_pts;
};

FrameContext read_frame_context() {
    return FrameContext(PTS, !isnan(PTS) && !isinf(PTS));
}

const float PTS_EPSILON = 1e-6;
const uint TIME_INITIAL = 0u;
const uint TIME_ADVANCE = 1u;
const uint TIME_REPEAT = 2u;
const uint TIME_REVERSE = 3u;
const uint TIME_GAP = 4u;
const uint TIME_INVALID = 5u;

struct TemporalStep {
    float elapsed;
    uint event;
};

TemporalStep evaluate_temporal_step(
    FrameContext frame, bool valid, float previous, float max_gap
) {
    // A single result avoids nested early exits when this is inlined in HLSL.
    bool initialized = valid && !any(bvec2(isnan(previous), isinf(previous)));
    float dt = frame.pts - previous;
    bool repeat = abs(dt) <= PTS_EPSILON;
    uint movement = dt < 0.0 ? TIME_REVERSE : (dt > max_gap ? TIME_GAP : TIME_ADVANCE);
    uint event = !frame.valid_pts ? TIME_INVALID :
                 !initialized ? TIME_INITIAL : (repeat ? TIME_REPEAT : movement);
    return TemporalStep(frame.valid_pts && initialized && !repeat ? dt : 0.0, event);
}

// Only a measured observation at the current PTS can affect the output.
struct OutputSceneResponse {
    bool current;
    bool hard_cut;
    float response_weight;
    float change_log_bayes;
    float boundary_age;
    float boundary_probability;
};

struct ExposureHistory {
    bool valid;
    float pts;
    float ev;
    float variance;
    float target;
    float protection_phase;
};

struct ExposurePolicy {
    uint action;
    float elapsed;
    float first_sample_probability;
};

struct ExposureFilterStep {
    float ev;
    float variance;
};

struct ExposureDecision {
    float display_ev;
    float protection_weight;
};

void dsm_clear_response(FrameContext frame) {
    scene_fast_strength = 0.0;
    scene_change_log_bayes = 0.0;
    scene_hard_cut = 0u;
    scene_confirmed_probability = 0.0;
    scene_boundary_age = 0.0;
    scene_boundary_confidence = 0.0;
    scene_observation_valid = 0u;
    scene_observation_pts = floatBitsToUint(frame.pts);
}

// REGION_HISTORY starts zeroed, including on a first frame without a map.
// A diagnostic observation may feed the scopes without affecting the output.
struct ObservationAvailability {
    bool map_ready;
    bool for_output;
    bool scene;
};

ObservationAvailability read_observation_availability() {
    bool ready = region_map_ready > 0u;
    return ObservationAvailability(
        ready, ready && region_for_output > 0u, ready && metered_observe_scene > 0u
    );
}

OutputSceneResponse read_output_scene_response(FrameContext frame, bool measured) {
    bool current = all(bvec4(measured, temporal_stable_scene_change > 0u,
                             scene_observation_valid > 0u, frame.valid_pts)) &&
                   abs(frame.pts - uintBitsToFloat(scene_observation_pts)) <= PTS_EPSILON;
    if (!current) {
        return OutputSceneResponse(false, false, 0.0, 0.0, 0.0, 0.0);
    }
    // Redraws of the same observation reuse its latched response.
    float weight = finite_float(scene_fast_strength)
        ? clamp(scene_fast_strength, 0.0, 1.0) : 0.0;
    float log_bayes = finite_float(scene_change_log_bayes) ? scene_change_log_bayes : 0.0;
    // Convert conditional confidence back to the mass of this exact start.
    float probability = scene_confirmed_probability * scene_boundary_confidence;
    return OutputSceneResponse(true, scene_hard_cut > 0u, weight, log_bayes,
                               scene_boundary_age, finite_float(probability) ? probability : 0.0);
}

const uint HISTORY_HOLD = 0u;
const uint HISTORY_RESET = 1u;
const uint HISTORY_UPDATE = 2u;
const uint HISTORY_BYPASS = 3u;
const uint HISTORY_DIRECT = 4u;

// Each owner checks its inputs against its own clock. Reusing a timestamp
// with a new target requires a fresh baseline. Actual redraws keep the
// decision latched on the original frame, including a confirmed cut.
uint output_history_action(
    TemporalStep step, bool same_input, bool direct, bool bypass, bool hard_cut
) {
    bool redraw = step.event == TIME_REPEAT && same_input;
    bool advance = step.event == TIME_ADVANCE && !hard_cut;
    uint action = redraw ? HISTORY_HOLD : (advance ? HISTORY_UPDATE : HISTORY_RESET);
    // Direct input takes precedence over bypass and disabled smoothing.
    if (temporal_stable_duration <= 0.0) action = HISTORY_RESET;
    if (bypass) action = HISTORY_BYPASS;
    if (direct || step.event == TIME_INVALID) action = HISTORY_DIRECT;
    return action;
}

ExposureHistory read_exposure_history() {
    return ExposureHistory(
        exposure_temporal_valid > 0u, uintBitsToFloat(exposure_temporal_pts),
        exposure_temporal_ev, exposure_temporal_variance, exposure_previous_target,
        exposure_protection_phase
    );
}

ExposurePolicy exposure_policy(
    FrameContext frame, ExposureHistory previous, float target,
    bool direct, bool reset, OutputSceneResponse scene
) {
    bool usable = all(bvec3(finite_float(previous.ev), finite_float(previous.variance),
                            previous.variance > 0.0));
    bool valid = !reset && previous.valid && usable;
    TemporalStep step = evaluate_temporal_step(
        frame, valid, previous.pts, temporal_stable_duration
    );
    uint action = output_history_action(
        step, target == previous.target, direct, false, scene.hard_cut
    );
    // Only a consecutive, advancing pair can reconstruct the start of the
    // new shot from the one raw target we retain. Never reuse the old EV.
    bool aligned = action == HISTORY_RESET && step.event == TIME_ADVANCE && scene.hard_cut &&
                   abs(scene.boundary_age - step.elapsed) <= PTS_EPSILON;
    return ExposurePolicy(action, step.elapsed, aligned ? scene.boundary_probability : 0.0);
}

float output_temporal_time_scale(float normal_scale, float response_scale, float weight) {
    return mix(normal_scale, min(normal_scale, response_scale), weight);
}

// Shared media-time decay for the opening exposure pair and the curve LUT.
float temporal_retention(float delta_time, float time_scale) {
    float time_constant = max(
        temporal_stable_duration * time_scale,
        TEMPORAL_MIN_TIME_CONSTANT
    );
    return exp(-delta_time / time_constant);
}

float ramp_alpha(float delta_time, float time_scale) {
    return 1.0 - temporal_retention(delta_time, time_scale);
}

struct WolfUpdate {
    float gain;
    float variance;
};

// Continuous-time adaptation of the WoLF IMQ weight in [Eq. (17)](https://arxiv.org/html/2405.05646v2#S3.E17).
// [Outlier-robust Kalman Filtering through Generalised Bayes](https://doi.org/10.48550/arXiv.2405.05646)
// With s = elapsed PTS / tau, integrate dP/ds = 1 - w^2 P^2 and
// dx/ds = w^2 P (target - x), holding target, w and tau over this interval.
// The closed-form evolution composes for a fixed target, weight and time
// scale. Sampling the residual-dependent weight per observation and
// clamping variance can change the result at different frame cadences.
WolfUpdate exposure_wolf_update(
    float delta_time, float time_constant, float residual, float previous_variance
) {
    float tau = max(time_constant, TEMPORAL_MIN_TIME_CONSTANT);
    float scaled_residual = residual / EXPOSURE_WOLF_OUTLIER_EV;
    float weight = inversesqrt(1.0 + scaled_residual * scaled_residual);
    float variance = clamp(previous_variance,
                           EXPOSURE_WOLF_VARIANCE_MIN,
                           EXPOSURE_WOLF_VARIANCE_MAX);
    float u = weight * delta_time / tau;
    float decay = exp(-u);
    // Avoid cancellation in 1-exp(-u) for very short PTS intervals.
    float one_minus_decay = u < 0.001
        ? u * (1.0 - 0.5 * u + u * u / 6.0)
        : 1.0 - decay;
    float one_minus_decay_squared = one_minus_decay * (1.0 + decay);
    float one_plus_decay_squared = 1.0 + decay * decay;
    float b = variance * weight;
    float denominator = one_plus_decay_squared + b * one_minus_decay_squared;
    float gain = one_minus_decay * (one_minus_decay + b * (1.0 + decay)) /
                 denominator;
    float hyperbolic_tangent = one_minus_decay_squared / one_plus_decay_squared;
    float next_variance = clamp(
        (variance + hyperbolic_tangent / weight) /
            (1.0 + b * hyperbolic_tangent),
        EXPOSURE_WOLF_VARIANCE_MIN, EXPOSURE_WOLF_VARIANCE_MAX
    );
    return WolfUpdate(clamp(gain, 0.0, 1.0), next_variance);
}

// A protected first observation may already be on screen when the second
// confirms the change. Give it bounded influence if the target is still
// moving. A normal cut, stale candidate or unprotected start resets directly.
float initial_exposure_ev(ExposureHistory previous, ExposurePolicy policy, float target) {
    if (policy.first_sample_probability <= 0.0 || previous.protection_phase <= 0.0) {
        return target;
    }

    float delta = previous.target - target;
    float motion = smoothstep(EXPOSURE_PROTECTION_TARGET_STEP_EV,
                              EXPOSURE_PROTECTION_TRIGGER_EV, abs(delta));
    float protection = smoothstep(0.0, 1.0, previous.protection_phase);
    // Normalize the decayed first sample against a unit-weight current
    // sample. The squared WoLF weight rejects an isolated first-frame flash.
    float scaled = delta / EXPOSURE_WOLF_OUTLIER_EV;
    float retained = temporal_retention(policy.elapsed, OUTPUT_TEMPORAL_SCENE_TIME_SCALE);
    float share = retained / (1.0 + retained + scaled * scaled);
    return target + delta * (policy.first_sample_probability * protection * motion * share);
}

ExposureFilterStep stabilize_auto_exposure(
    ExposureHistory previous, ExposurePolicy policy, float target, float response_weight
) {
    if (policy.action == HISTORY_HOLD) {
        return ExposureFilterStep(previous.ev, previous.variance);
    }
    if (policy.action == HISTORY_RESET) {
        return ExposureFilterStep(initial_exposure_ev(previous, policy, target), EXPOSURE_INITIAL_VARIANCE);
    }
    if (policy.action != HISTORY_UPDATE) {
        return ExposureFilterStep(target, EXPOSURE_INITIAL_VARIANCE);
    }

    float scale = target > previous.ev ? EXPOSURE_RISE_TIME_SCALE : EXPOSURE_FALL_TIME_SCALE;
    scale = output_temporal_time_scale(scale, OUTPUT_TEMPORAL_SCENE_TIME_SCALE, response_weight);
    WolfUpdate step = exposure_wolf_update(
        policy.elapsed, temporal_stable_duration * scale, target - previous.ev, previous.variance
    );
    return ExposureFilterStep(mix(previous.ev, target, step.gain), step.variance);
}

float exposure_protection_trigger(float target_step, float error_ev, float log_bayes) {
    // A target moving back toward the filter should not amplify existing
    // lag. Crossing the filtered EV can still trigger in the new direction.
    float outward_step = target_step * sign(error_ev);
    float evidence = min(
        outward_step / EXPOSURE_PROTECTION_TARGET_STEP_EV,
        min(abs(error_ev) / EXPOSURE_PROTECTION_TRIGGER_EV,
            log_bayes / EXPOSURE_PROTECTION_LOG_BAYES)
    );
    float phase = (evidence - EXPOSURE_PROTECTION_ONSET) / (1.0 - EXPOSURE_PROTECTION_ONSET);
    return clamp(phase, 0.0, EXPOSURE_PROTECTION_MAX_PHASE);
}

// Bound the response to a transient even at the extremes of output smoothing.
float exposure_protection_release_seconds() {
    return clamp(temporal_stable_duration * EXPOSURE_PROTECTION_RELEASE_SCALE,
                 EXPOSURE_PROTECTION_RELEASE_MIN_SECONDS,
                 EXPOSURE_PROTECTION_RELEASE_MAX_SECONDS);
}

float protect_auto_exposure(
    ExposureHistory previous, ExposurePolicy policy, float target, OutputSceneResponse scene
) {
    if (!scene.current) return 0.0;
    if (policy.action == HISTORY_HOLD) return previous.protection_phase;
    // Cuts start a fresh history. Never carry protection across the reset.
    if (policy.action != HISTORY_UPDATE) return 0.0;

    float error_ev = target - previous.ev;
    float trigger = exposure_protection_trigger(
        target - previous.target, error_ev, scene.change_log_bayes
    );
    // Release by elapsed time, ending early as the target returns to the
    // filtered level. A new event can renew protection during the fade.
    float remaining = previous.protection_phase - policy.elapsed / exposure_protection_release_seconds();
    // Limit the remaining phase to one at the hold threshold and zero at
    // the end threshold. Larger errors can retain the extra hold phase.
    const float width = EXPOSURE_PROTECTION_HOLD_EV - EXPOSURE_PROTECTION_END_EV;
    float mismatch = abs(error_ev) / width - EXPOSURE_PROTECTION_END_EV / width;
    return max(trigger, min(remaining, mismatch));
}

// Store the unprojected filter and the protection phase separately. Redraws
// reconstruct the display EV without advancing either state.
void commit_exposure_history(
    FrameContext frame, uint action, float target,
    ExposureFilterStep filtered, float protection_phase
) {
    if (action == HISTORY_DIRECT) {
        exposure_temporal_valid = 0u;
    } else if (action == HISTORY_RESET || action == HISTORY_UPDATE) {
        exposure_temporal_ev = filtered.ev;
        exposure_temporal_variance = filtered.variance;
        exposure_temporal_pts = floatBitsToUint(frame.pts);
        exposure_previous_target = target;
        exposure_temporal_valid = 1u;
    }
    exposure_protection_phase = protection_phase;
}

struct ExposedPQRange {
    float black;
    float peak_rgb;
};

// PTS identifies a video frame, not the user's rendering controls. Compare
// before either history can take its same-PTS shortcut. Preview-only controls
// never invalidate the output. Each measurement pass owns its observation clock.
struct ControlSnapshot {
    uvec4 metering;
    vec4 exposure;
    vec2 temporal;
    vec4 shape;
    float contrast;
    float white;
    float display_contrast;
    float offset;
};

struct ControlChanges {
    bool metering;
    bool exposure;
    bool compensation;
    bool curve;
    bool display;
    bool temporal;
};

ControlSnapshot read_controls() {
    return ControlSnapshot(
        uvec4(enable_metering, force_metering,
              auto_exposure_limit_input, uint(spatial_stable_level)),
        vec4(exposure_value, auto_exposure_anchor,
             auto_exposure_limit_negative, auto_exposure_limit_positive),
        vec2(temporal_stable_duration, float(temporal_stable_scene_change)),
        vec4(shadow_weight, highlight_weight, shadow_overshoot, highlight_overshoot),
        contrast_bias, reference_white, contrast_ratio, exposure_value_offset
    );
}

// Only these two functions know how the display controls are packed.
ControlSnapshot read_previous_controls() {
    return ControlSnapshot(
        previous_metering_controls, previous_exposure_controls,
        previous_temporal_controls, previous_shape_controls,
        previous_output_controls.x, previous_output_controls.y,
        previous_output_controls.z, previous_output_controls.w
    );
}

void commit_controls(ControlSnapshot controls) {
    previous_metering_controls = controls.metering;
    previous_exposure_controls = controls.exposure;
    previous_temporal_controls = controls.temporal;
    previous_shape_controls = controls.shape;
    previous_output_controls = vec4(
        controls.contrast, controls.white, controls.display_contrast, controls.offset
    );
}

ControlChanges compare_controls(ControlSnapshot previous, ControlSnapshot current) {
    bool white_changed = previous.white != current.white;
    return ControlChanges(
        any(notEqual(previous.metering, current.metering)),
        any(notEqual(previous.exposure, current.exposure)) || white_changed,
        previous.offset != current.offset,
        any(notEqual(previous.shape, current.shape)) || previous.contrast != current.contrast,
        white_changed || previous.display_contrast != current.display_contrast,
        any(notEqual(previous.temporal, current.temporal))
    );
}

struct HistoryInvalidation {
    bool region;
    bool scene;
    bool exposure;
    bool curve;
};

// A curve-only edit leaves measured EV intact. Skipped observations
// invalidate just the corresponding histories, even during a redraw.
HistoryInvalidation history_invalidation(
    ControlChanges changes, ObservationAvailability available
) {
    bool exposure = changes.metering || changes.exposure || changes.temporal;
    bool curve = exposure || changes.compensation || changes.curve || changes.display;
    return HistoryInvalidation(!available.map_ready, !available.scene, exposure, curve);
}

// Only the unconditional metadata pass can retire a skipped producer.
// Consume the ready flag once and clear any latched, obsolete cut response.
void retire_observation(FrameContext frame, HistoryInvalidation reset) {
    region_map_ready = 0u;
    if (reset.region) region_valid = 0u;
    if (reset.scene) {
        dsm_valid = 0u;
        dsm_clear_response(frame);
    }
}

struct CurvePolicy {
    uint action;
    float display_alpha;
    float history_alpha;
    float deferred_time;
};

CurvePolicy curve_policy(
    TemporalStep step, bool same_input, bool direct, float protection, OutputSceneResponse scene
) {
    uint action = output_history_action(step, same_input, direct, protection >= 1.0, scene.hard_cut);
    if (action != HISTORY_UPDATE) {
        float display_alpha = action == HISTORY_HOLD ? 0.0 : 1.0;
        float history_alpha = action == HISTORY_RESET ? 1.0 : 0.0;
        return CurvePolicy(action, display_alpha, history_alpha, 0.0);
    }

    // Share coefficients across the whole curve to preserve monotonicity.
    float time_scale = output_temporal_time_scale(
        CURVE_TEMPORAL_TIME_SCALE, CURVE_TEMPORAL_RESPONSE_TIME_SCALE, scene.response_weight
    );
    float alpha = ramp_alpha(step.elapsed, time_scale);
    if (protection <= 0.0) return CurvePolicy(action, alpha, alpha, 0.0);

    // Defer the protected fraction of the elapsed time just as a full
    // bypass leaves the clock untouched. The observation PTS stays exact.
    float deferred = protection * step.elapsed;
    float history_alpha = ramp_alpha(step.elapsed - deferred, time_scale);
    return CurvePolicy(action, mix(alpha, 1.0, protection), history_alpha, deferred);
}

void commit_curve_history(FrameContext frame, vec2 endpoints, CurvePolicy policy, bool reset) {
    if (policy.action == HISTORY_RESET || policy.action == HISTORY_UPDATE) {
        curve_temporal_pts = floatBitsToUint(frame.pts);
        curve_temporal_endpoints = endpoints;
        curve_deferred_time = policy.deferred_time;
        curve_temporal_valid = 1u;
    } else if (policy.action == HISTORY_DIRECT || reset) {
        // Direct output leaves no baseline. A flash preserves the previous
        // clock only if a control edit has not already invalidated it.
        curve_temporal_valid = 0u;
    }
}

CurvePolicy update_curve_history(
    FrameContext frame, ExposedPQRange range, bool direct, bool reset,
    float protection, OutputSceneResponse scene
) {
    TemporalStep step = evaluate_temporal_step(
        frame, !reset && curve_temporal_valid > 0u, uintBitsToFloat(curve_temporal_pts),
        temporal_stable_duration
    );
    if (step.event == TIME_ADVANCE) {
        step.elapsed = min(step.elapsed + curve_deferred_time, temporal_stable_duration);
    }
    vec2 endpoints = vec2(range.black, range.peak_rgb);
    bool same_input = all(equal(endpoints, curve_temporal_endpoints));
    CurvePolicy policy = curve_policy(step, same_input, direct, protection, scene);
    commit_curve_history(frame, endpoints, policy, reset);
    return policy;
}

float apply_exposure_to_pq(float value, float scale) {
    // Apply exposure in nits, cap at the PQ peak, and preserve the zero sentinel.
    return metadata_nits_to_pq(pq_eotf(value) * scale);
}

ExposedPQRange expose_curve_endpoints(float black_pq, float peak_rgb_pq, float scale) {
    if (scale == 1.0) {
        return ExposedPQRange(black_pq, peak_rgb_pq);
    }
    return ExposedPQRange(
        apply_exposure_to_pq(black_pq, scale),
        apply_exposure_to_pq(peak_rgb_pq, scale)
    );
}

// Tone profile. Encode physical neutral anchors on the same axis as the
// atlas. For Jzazbz the appearance compensation vanishes on neutrals.
float luminance_to_tone(float nits) {
    return I_to_J(iz_eotf_inv(nits));
}

struct ToneRange {
    float black;
    float white;
};

ToneRange curve_input_range(ExposedPQRange endpoints, ToneRange display) {
    float black = luminance_to_tone(pq_eotf(endpoints.black));
    float peak = luminance_to_tone(pq_eotf(endpoints.peak_rgb));
    return ToneRange(min(black, display.black), max(peak, display.white));
}

struct ExposureTarget {
    uint mode;
    float ev;
};

struct ExposureResult {
    uint mode;
    float offset;
    float final_ev;
    float scale;
    ExposedPQRange endpoints;
    float protection_weight;
    bool use_histogram;
    bool use_matrix;
};

ExposureTarget calculate_exposure_target(ResolvedMetering metrics) {
    uint mode = exposure_mode(metrics.average.mean);
    bool automatic = mode == EXPOSURE_AUTO_MEASURED || mode == EXPOSURE_AUTO_METADATA;
    return ExposureTarget(mode, automatic ? calculate_auto_exposure(metrics) : exposure_value);
}

ExposureDecision update_exposure_history(
    FrameContext frame, ExposureTarget target, bool reset, OutputSceneResponse scene
) {
    ExposureHistory previous = read_exposure_history();
    bool direct = target.mode != EXPOSURE_AUTO_MEASURED;
    float ev = finite_float(target.ev)
        ? clamp(target.ev, -EXPOSURE_EV_LIMIT, EXPOSURE_EV_LIMIT) : 0.0;
    ExposurePolicy policy = exposure_policy(frame, previous, ev, direct, reset, scene);
    ExposureFilterStep filtered = stabilize_auto_exposure(
        previous, policy, ev, scene.response_weight
    );
    float phase = finite_float(target.ev)
        ? protect_auto_exposure(previous, policy, ev, scene) : 0.0;
    commit_exposure_history(frame, policy.action, ev, filtered, phase);

    float weight = smoothstep(0.0, 1.0, phase);
    float display_ev = weight >= 1.0 ? ev : mix(filtered.ev, ev, weight);
    return ExposureDecision(display_ev, weight);
}

ExposureResult finalize_exposure(
    ResolvedMetering metrics, ExposureTarget target, ExposureDecision decision
) {
    // Apply compensation after smoothing so it stays out of automatic history.
    float final_ev = clamp(
        decision.display_ev + exposure_value_offset,
        -EXPOSURE_EV_LIMIT,
        EXPOSURE_EV_LIMIT
    );
    float scale = exp2(final_ev);
    ExposedPQRange endpoints = expose_curve_endpoints(
        metrics.range.minimum.value, metrics.range.max_rgb.value, scale
    );
    bool measured_auto = target.mode == EXPOSURE_AUTO_MEASURED;
    return ExposureResult(
        target.mode, exposure_value_offset, final_ev, scale, endpoints, decision.protection_weight,
        measured_auto,
        measured_auto && metrics.average.matrix_weight > 0.0
    );
}

bool has_authored_curve_input(MeteringRange range, ExposureResult exposure) {
    return any(bvec3(exposure.mode == EXPOSURE_AUTO_METADATA,
                     is_dynamic_source(range.maximum.source),
                     is_dynamic_source(range.max_rgb.source)));
}

// Publish only the selected input, participating branches and output.
// A cleared bit makes the corresponding slot unreadable for this frame.
// Labels, grouping, colors and units belong to the preview preparation pass.
const uint METRIC_MAX = 0u;
const uint METRIC_MIN = 1u;
const uint METRIC_AVG = 2u;
const uint METRIC_HST = 3u;
const uint METRIC_MAT = 4u;
const uint METRIC_EV  = 5u;
const uint METRIC_EMX = 6u;

void publish_metric(inout uint mask, uint slot, Metric metric) {
    if (metric.source == SOURCE_NONE) return;
    mask |= 1u << slot;
    preview_sources[slot] = metric.source;
    preview_values[slot] = metric.value;
}

void publish_preview_metrics(ResolvedMetering m, ExposureResult e) {
    uint mask = 0u;
    publish_metric(mask, METRIC_MAX, m.range.maximum);
    publish_metric(mask, METRIC_MIN, m.range.minimum);
    publish_metric(mask, METRIC_AVG, m.average.mean);
    if (e.use_histogram) {
        publish_metric(mask, METRIC_HST, Metric(m.average.histogram, SOURCE_MEASURED));
    }
    if (e.use_matrix) {
        publish_metric(mask, METRIC_MAT, Metric(m.average.matrix, SOURCE_MEASURED));
    }

    // Participation stays stable across zero EV and coincident peaks.
    bool exposure_active = e.mode != EXPOSURE_OFF || e.offset != 0.0;
    if (exposure_active) {
        publish_metric(mask, METRIC_EV, Metric(e.final_ev, SOURCE_DERIVED));
    }
    if (exposure_active || m.range.max_rgb.source != SOURCE_DERIVED) {
        publish_metric(mask, METRIC_EMX, Metric(e.endpoints.peak_rgb, SOURCE_DERIVED));
    }
    preview_active_mask = mask;
}

// Give the reverse LUT extra Jhk range above neutral white. The margin is
// 0.0096 lightness units at full H-K compensation. For ordered black and
// white anchors, use a contrast ratio of at least 1, or 0 for zero black.
const float REVERSE_LUT_HK_LIGHTNESS_MARGIN = 0.0096;

float reverse_tone_ceiling(float white) {
    return white + hk_effect_compensate_scaling * REVERSE_LUT_HK_LIGHTNESS_MARGIN;
}

ToneRange display_tone_range() {
    float black = contrast_ratio > 0.0
        ? luminance_to_tone(reference_white / contrast_ratio)
        : 0.0;
    return ToneRange(black, luminance_to_tone(reference_white));
}

void publish_output_state(ExposureResult exposure, CurvePolicy curve) {
    ToneRange display = display_tone_range();
    ToneRange source = curve_input_range(exposure.endpoints, display);
    exposure_scale = exposure.scale;
    curve_temporal_action = curve.action;
    curve_temporal_alpha = curve.display_alpha;
    curve_history_alpha = curve.history_alpha;
    output_min_tone = display.black;
    output_max_tone = display.white;
    reverse_max_tone = reverse_tone_ceiling(display.white);
    input_min_tone = source.black;
    input_max_tone = source.white;
}

void update_metering_metadata() {
    FrameContext frame = read_frame_context();
    ControlSnapshot controls = read_controls();
    ControlChanges changes = compare_controls(read_previous_controls(), controls);
    ObservationAvailability available = read_observation_availability();
    HistoryInvalidation reset = history_invalidation(changes, available);
    retire_observation(frame, reset);

    OutputSceneResponse scene = read_output_scene_response(frame, available.for_output);
    ResolvedMetering metrics = resolve_metering_metrics(available.for_output);
    ExposureTarget target = calculate_exposure_target(metrics);
    ExposureDecision decision = update_exposure_history(frame, target, reset.exposure, scene);
    ExposureResult exposure = finalize_exposure(metrics, target, decision);
    CurvePolicy curve = update_curve_history(
        frame, exposure.endpoints, has_authored_curve_input(metrics.range, exposure),
        reset.curve, exposure.protection_weight, scene
    );

    commit_controls(controls);
    publish_output_state(exposure, curve);
    if (preview_metering > 0u) {
        publish_preview_metrics(metrics, exposure);
    }
}

void hook() { update_metering_metadata(); }

//!HOOK OUTPUT
//!BIND METADATA
//!BIND OUTPUT_TEMPORAL
//!BIND MAPPING
//!SAVE LUTS
//!WIDTH 4225
//!HEIGHT 195
//!COMPUTE 128 1
//!DESC tone mapping (astra, lut generation)

const float m1 = 2610.0 / 4096.0 / 4.0;
const float m2 = 2523.0 / 4096.0 * 128.0;
const float c1 = 3424.0 / 4096.0;
const float c2 = 2413.0 / 4096.0 * 32.0;
const float c3 = 2392.0 / 4096.0 * 32.0;
const float pw = 10000.0;

float pq_eotf_inv(float x) {
    float t = pow(x / pw, m1);
    return pow((c1 + c2 * t) / (1.0 + c3 * t), m2);
}

vec3 pq_eotf_inv(vec3 x) {
    vec3 t = pow(x / pw, vec3(m1));
    return pow((c1 + c2 * t) / (1.0 + c3 * t), vec3(m2));
}

float pq_eotf(float x) {
    float t = pow(x, 1.0 / m2);
    return pow(max(t - c1, 0.0) / (c2 - c3 * t), 1.0 / m1) * pw;
}

vec3 pq_eotf(vec3 x) {
    vec3 t = pow(x, vec3(1.0 / m2));
    return pow(max(t - c1, 0.0) / (c2 - c3 * t), vec3(1.0 / m1)) * pw;
}

// Jzazbz added a factor to m2, which differs from the original PQ equation.
const float m2_z = 1.7 * m2;

float iz_eotf_inv(float x) {
    float t = pow(x / pw, m1);
    return pow((c1 + c2 * t) / (1.0 + c3 * t), m2_z);
}

vec3 iz_eotf_inv(vec3 x) {
    vec3 t = pow(x / pw, vec3(m1));
    return pow((c1 + c2 * t) / (1.0 + c3 * t), vec3(m2_z));
}

float iz_eotf(float x) {
    float t = pow(x, 1.0 / m2_z);
    return pow(max(t - c1, 0.0) / (c2 - c3 * t), 1.0 / m1) * pw;
}

vec3 iz_eotf(vec3 x) {
    vec3 t = pow(x, vec3(1.0 / m2_z));
    return pow(max(t - c1, 0.0) / (c2 - c3 * t), vec3(1.0 / m1)) * pw;
}

// RGB profile. XYZ and RGB here both carry absolute light. The two
// metering passes use this matrix's Y row in rgb_to_luminance().
vec3 rgb_to_xyz(vec3 RGB) {
    const mat3 M = mat3(
        0.6369580483012914, 0.14461690358620832,  0.1688809751641721,
        0.2627002120112671, 0.6779980715188708,   0.05930171646986196,
        0.0,                0.028072693049087428, 1.060985057710791
    );
    return RGB * M;
}

vec3 xyz_to_rgb(vec3 XYZ) {
    const mat3 M = mat3(
         1.716651187971268, -0.355670783776392, -0.25336628137366,
        -0.666684351832489,  1.616481236634939,  0.0157685458139111,
         0.017639857445311, -0.042770613257809,  0.942103121235474
    );
    return XYZ * M;
}

const float b = 1.15;
const float g = 0.66;

vec3 XYZ_to_XYZm(vec3 XYZ) {
    float Xm = (b * XYZ.x) - ((b - 1.0) * XYZ.z);
    float Ym = (g * XYZ.y) - ((g - 1.0) * XYZ.x);
    return vec3(Xm, Ym, XYZ.z);
}

vec3 XYZm_to_XYZ(vec3 XYZm) {
    float Xa = (XYZm.x + ((b - 1.0) * XYZm.z)) / b;
    float Ya = (XYZm.y + ((g - 1.0) * Xa)) / g;
    return vec3(Xa, Ya, XYZm.z);
}

vec3 XYZ_to_LMS(vec3 XYZ) {
    const mat3 M = mat3(
         0.41478972, 0.579999, 0.0146480,
        -0.2015100,  1.120649, 0.0531008,
        -0.0166008,  0.264800, 0.6684799
    );
    return XYZ * M;
}

vec3 LMS_to_XYZ(vec3 LMS) {
    const mat3 M = mat3(
         1.9242264357876067,  -1.0047923125953657,  0.037651404030618,
         0.35031676209499907,  0.7264811939316552, -0.06538442294808501,
        -0.09098281098284752, -0.3127282905230739,  1.5227665613052603
    );
    return LMS * M;
}

vec3 LMS_to_Iab(vec3 LMS) {
    const mat3 M = mat3(
        0.5,       0.5,       0.0,
        3.524000, -4.066708,  0.542708,
        0.199076,  1.096799, -1.295875
    );
    return LMS * M;
}

vec3 Iab_to_LMS(vec3 Iab) {
    const mat3 M = mat3(
        1.0,  0.13860504327153927,  0.05804731615611883,
        1.0, -0.1386050432715393,  -0.058047316156118904,
        1.0, -0.09601924202631895, -0.81189189605603900
    );
    return Iab * M;
}

// The optimized LMS-to-Iab pair uses the encoded M channel for I.
// The forward and inverse matrices use the same zero-offset convention.
// [A Uniform and Hue Linear Color Space for Perceptual Image Processing Including HDR and Wide Gamut Image Signals](https://doi.org/10.2352/ISSN.2169-2629.2017.25.264)
// [ZCAM, a colour appearance model based on a high dynamic range uniform colour space](https://doi.org/10.1364/OE.413659)
vec3 LMS_to_Iab_optimized(vec3 LMS) {
    const mat3 M = mat3(
        0.0,       1.0,       0.0,
        3.524000, -4.066708,  0.542708,
        0.199076,  1.096799, -1.295875
    );
    return LMS * M;
}

vec3 Iab_to_LMS_optimized(vec3 Iab) {
    const mat3 M = mat3(
        1.0, 0.2772100865430786,  0.1160946323122377,
        1.0, 0.0,                 0.0,
        1.0, 0.0425858012452203, -0.75384457989992
    );
    return Iab * M;
}

const float d = -0.56;
const float d0 = 1.6295499532821566e-11;

float I_to_J(float I) {
    return ((1.0 + d) * I) / (1.0 + (d * I)) - d0;
}

float J_to_I(float J) {
    return (J + d0) / (1.0 + d - d * (J + d0));
}

// CIELUV: -0.01585, -0.03017, -0.04556, -0.02667, -0.00295, 0.14592, 0.05084, -0.01900, -0.00764
// [Prediction of the Helmholtz-Kohlrausch effect using the CIELUV formula](https://doi.org/10.1002/(SICI)1520-6378(199608)21:4%3C252::AID-COL1%3E3.0.CO;2-P)
float hke_fh_nayatani(
    float h, float k1,
    float k2, float k3, float k4, float k5,
    float k6, float k7, float k8, float k9
) {
    float q = k1 +
        k2 * cos(h) + k3 * cos(2.0 * h) + k4 * cos(3.0 * h) + k5 * cos(4.0 * h) +
        k6 * sin(h) + k7 * sin(2.0 * h) + k8 * sin(3.0 * h) + k9 * sin(4.0 * h);
    return -q;
}

// CIECAM02: -0.218, 0.167, -0.500, 0.032, 0.887
// CAM16: -0.160, 0.132, -0.405, 0.080, 0.792
// [Extending CIECAM02 and CAM16 for the Helmholtz–Kohlrausch effect](https://doi.org/10.1002/col.22793)
float hke_fh_hellwig(float h, float a1, float a2, float a3, float a4, float a5) {
    return a1 * cos(h) + a2 * cos(2.0 * h) + a3 * sin(h) + a4 * sin(2.0 * h) + a5;
}

// CIELAB: 0.1644, 0.0603, 0.1307, 0.0060
// [The Helmholtz-Kohlrausch effect on display-based light colors and simulated substrate colors](https://doi.org/10.1002/col.22839)
float hke_fh_high(float h, float k1, float k2, float k3, float k4) {
    h = mod(mod(degrees(h), 360.0) + 360.0, 360.0);
    float by = k1 * abs(sin(radians((h - 90.0) / 2.0))) + k2;
    float r  = h <= 90.0 || h >= 270.0 ? k3 * abs(cos(radians(h))) + k4 : 0.0;
    return by + r;
}

// CIECAM16: 1.5940, 45.0, 2.6518
// CIELAB: 0.1644, 45.0, 0.1024
// [Lightness modifications of the CIECAM16 and CIELAB based on the Helmholtz-Kohlrausch effect](https://doi.org/10.1364/OE.534073)
float hke_fh_liao(float h, float k3, float k4, float k5) {
    h = mod(mod(degrees(h), 360.0) + 360.0, 360.0);
    return k3 * abs(log(((h + k4) / (90.0 + k4)))) + k5;
}

float hke_fh(float h) {
    float result = hke_fh_liao(h, 0.1351, 45.0, 0.1439);
    return result * hk_effect_compensate_scaling;
}

// WorkingColor exists before appearance compensation. The forward atlas
// packs the compensated tone coordinate followed by two chroma components.
struct WorkingColor {
    float lightness;
    vec2 chroma;
};

// Jzazbz profile with the optimized LMS-to-Iab matrix (CIC 2017).
// [Perceptually uniform color space for image signals including high dynamic range and wide gamut](https://doi.org/10.1364/OE.25.015131)
WorkingColor xyz_to_working(vec3 xyz) {
    vec3 lms = XYZ_to_LMS(XYZ_to_XYZm(xyz));
    vec3 iab = LMS_to_Iab_optimized(iz_eotf_inv(max(lms, vec3(0.0))));
    return WorkingColor(I_to_J(iab.x), iab.yz);
}

vec3 working_to_xyz(WorkingColor color) {
    vec3 iab = vec3(J_to_I(color.lightness), color.chroma);
    vec3 lms = iz_eotf(max(Iab_to_LMS_optimized(iab), vec3(0.0)));
    return XYZm_to_XYZ(LMS_to_XYZ(lms));
}

float working_chroma(WorkingColor color) {
    return length(color.chroma);
}

float working_hue(WorkingColor color) {
    return all(equal(color.chroma, vec2(0.0))) ? 0.0 : atan(color.chroma.y, color.chroma.x);
}

// The H-K lightness index of the form J + C * f(h).
// [Predicting the lightness of chromatic object colors using CIELAB](https://doi.org/10.1002/col.5080160608)
float appearance_lift(WorkingColor color) {
    return working_chroma(color) * hke_fh(working_hue(color));
}

WorkingColor apply_appearance_compensation(WorkingColor color) {
    color.lightness += appearance_lift(color);
    return color;
}

WorkingColor remove_appearance_compensation(WorkingColor color) {
    color.lightness -= appearance_lift(color);
    return color;
}

// The default tone axis is the compensated J coordinate. Keep both
// directions explicit so another profile can reparameterize that axis.
float working_to_tone(WorkingColor color) {
    return color.lightness;
}

WorkingColor apply_tone_lightness(float tone, vec2 chroma) {
    return WorkingColor(tone, chroma);
}

vec3 relative_rgb_to_tone_color(vec3 relative_rgb) {
    vec3 xyz = rgb_to_xyz(relative_rgb * reference_white);
    WorkingColor color = apply_appearance_compensation(xyz_to_working(xyz));
    return vec3(working_to_tone(color), color.chroma);
}

vec3 tone_color_to_relative_rgb(vec3 tone_color) {
    WorkingColor color = apply_tone_lightness(tone_color.x, tone_color.yz);
    vec3 xyz = working_to_xyz(remove_appearance_compensation(color));
    return xyz_to_rgb(xyz) / max(reference_white, 1e-6);
}

const float CURVE_MIDPOINT = 0.5;

// Keep the contrast law and the nominal shoulder entrance identical in
// curve construction, chroma compensation and highlight recovery.
float curve_contrast_gain(float weight) {
    return exp2(contrast_bias * weight);
}

float curve_middle_slope() {
    return curve_contrast_gain(1.0);
}

float curve_highlight_knee(float white) {
    return mix(CURVE_MIDPOINT * white, white, highlight_weight);
}

// Points store (input tone, output tone). The nominal knee used for
// detail recovery can move along the middle line during construction.
struct ToneCurve {
    vec2 black;
    vec2 toe;
    vec2 shoulder;
    vec2 white;
    float slope;
    float intercept;
    float toe_overshoot;
    float shoulder_overshoot;
};

ToneCurve build_tone_curve(vec2 black, vec2 white) {
    float midgray = CURVE_MIDPOINT * white.y;
    float slope = curve_middle_slope();
    vec2 toe, shoulder;
    toe.x = mix(midgray, black.y, shadow_weight);
    shoulder.x = curve_highlight_knee(white.y);

    // Pivot around mid-gray. Move each junction along the same line
    // if the requested contrast would put it outside the display range.
    toe.y = midgray + slope * (toe.x - midgray);
    if (toe.y < black.y) {
        toe.y = black.y;
        toe.x = midgray + (toe.y - midgray) / slope;
    }
    shoulder.y = midgray + slope * (shoulder.x - midgray);
    if (shoulder.y > white.y) {
        shoulder.y = white.y;
        shoulder.x = midgray + (shoulder.y - midgray) / slope;
    }

    // Preserve the requested slope even when both junctions reach mid-gray.
    float intercept = toe.y - slope * toe.x;
    return ToneCurve(black, toe, shoulder, white, slope, intercept,
                     shadow_overshoot, highlight_overshoot);
}

float secant_slope(vec2 start, vec2 end) {
    float span = end.x - start.x;
    return abs(span) < 1e-6 ? 1.0 : (end.y - start.y) / span;
}

float evaluate_linear(ToneCurve curve, float x) {
    return curve.slope * x + curve.intercept;
}

// Generalized rational toe/shoulder inspired by:
// - Suzuki's hyperbolic segments, recovered here when overshoot = 0 (p = 1).
//   [Hyperbola tone mapping](https://technorgb.blogspot.com/2018/02/hyperbola-tone-mapping.html)
// - Hable's piecewise construction, slope matching, and shoulder overshoot.
//   [Filmic Tonemapping with Piecewise Power Curves](https://filmicworlds.com/blog/filmic-tonemapping-with-piecewise-power-curves/)
// This extension keeps both anchors and the join slope fixed while varying
// the denominator exponent; it does not use Hable's power-curve formula or
// his virtual-white-point construction. The toe reflects the shoulder.
// "rational" names the base family: for noninteger p the generalized form
// is generally not a rational function (a ratio of polynomials).
//
// Generalized rational toe, the reflection of f_shoulder_rational:
//
//   g(t) = t / (1 + a * (1 - t))^p
//
// For a positive span with normalized_slope >= 1, it passes through both
// anchors, matches the outgoing slope at t = 1, and stays increasing below
// the black point. Larger overshoot retains more slope near and below black.
float f_toe_rational(
    float x, float slope,
    float x0, float y0, float x1, float y1,
    float overshoot
) {
    float dx = x1 - x0;
    float dy = y1 - y0;
    float t = (x - x0) / dx;
    float normalized_slope = slope * dx / dy;
    float power = 1.0 / (1.0 + max(overshoot, 0.0));
    float curvature = (normalized_slope - 1.0) / power;
    float denominator = pow(1.0 + curvature * (1.0 - t), power);
    return y0 + dy * t / denominator;
}

// Generalized rational shoulder. In normalized coordinates t and g(t):
//
//   g(t) = 1 - (1 - t) / (1 + a * t)^p
//
// It passes through both anchors, matches the incoming slope at t = 0,
// remains increasing beyond t = 1, and has a monotonically decreasing slope.
// overshoot = 0 gives the Suzuki rational shoulder exactly; larger values
// retain more slope beyond the white point without adding a separate tail.
float f_shoulder_rational(
    float x, float slope,
    float x0, float y0, float x1, float y1,
    float overshoot
) {
    float dx = x1 - x0;
    float dy = y1 - y0;
    float t = (x - x0) / dx;
    float normalized_slope = slope * dx / dy;
    float power = 1.0 / (1.0 + max(overshoot, 0.0));
    float curvature = (normalized_slope - 1.0) / power;
    float denominator = pow(1.0 + curvature * t, power);
    float mapped = 1.0 - (1.0 - t) / denominator;
    return y0 + dy * mapped;
}

// Clip collapsed output spans. Bend only when the secant is shallower
// than the middle segment, so both joins retain the requested slope.
float evaluate_toe(ToneCurve curve, float x) {
    vec2 a = curve.black;
    vec2 b = curve.toe;
    if (b.y <= a.y) return a.y;
    if (secant_slope(a, b) >= curve.slope) return evaluate_linear(curve, x);
    return f_toe_rational(x, curve.slope, a.x, a.y, b.x, b.y, curve.toe_overshoot);
}

float evaluate_shoulder(ToneCurve curve, float x) {
    vec2 a = curve.shoulder;
    vec2 b = curve.white;
    if (a.y >= b.y) return b.y;
    if (secant_slope(a, b) >= curve.slope) return evaluate_linear(curve, x);
    return f_shoulder_rational(x, curve.slope, a.x, a.y, b.x, b.y, curve.shoulder_overshoot);
}

float evaluate_tone_curve(ToneCurve curve, float x) {
    if (x < curve.toe.x) return evaluate_toe(curve, x);
    if (x > curve.shoulder.x) return evaluate_shoulder(curve, x);
    return evaluate_linear(curve, x);
}

// LUTS atlas is 4225x195. Forward RGB uses x = r + 65*g and rows 0..64 for b.
// PQ coordinates encode absolute RGB in nits. Each entry stores curve-domain
// lightness and two signed working-space chroma components. The reverse LUT
// packs their shaped ratios as x = u + 65*v, with tone in rows 65..193.
// Row 194 dispatches 1024 curve samples at tone = index / 1023.
// The curve lives in the FP32 display buffer, independent of atlas precision.
// Keep the matching dimensions, offsets and shapers in the tone mapping,
// highlight lightness and vectorscope passes in sync.
// Size the OUTPUT_TEMPORAL history and display buffers to the curve sample count.
const int FORWARD_LUT_SIZE = 65;
const int FORWARD_LUT_LAST = FORWARD_LUT_SIZE - 1;
const int REVERSE_LIGHTNESS_LUT_SIZE = 129;
const int REVERSE_LIGHTNESS_LUT_LAST = REVERSE_LIGHTNESS_LUT_SIZE - 1;
const int REVERSE_CHROMA_LUT_SIZE = FORWARD_LUT_SIZE;
const int REVERSE_CHROMA_LUT_LAST = REVERSE_CHROMA_LUT_SIZE - 1;
const int LUT_ATLAS_WIDTH = FORWARD_LUT_SIZE * FORWARD_LUT_SIZE;
const int FORWARD_LUT_ROW = 0;
const int REVERSE_LUT_ROW = FORWARD_LUT_ROW + FORWARD_LUT_SIZE;
const int CURVE_ROW = REVERSE_LUT_ROW + REVERSE_LIGHTNESS_LUT_SIZE;
const int CURVE_SIZE = 1024;

// The signed chroma shaper concentrates both chroma ratio axes near
// neutral. The limits bound the two representable ratios independently.
const float CHROMA_RATIO_SCALE = 0.25;
const float CHROMA_X_LIMIT = 2.5;
const float CHROMA_Y_LIMIT = 3.0;

// The profile's chroma scale collapses the black row to neutral.
float chroma_unit(float tone) {
    return max(tone, 0.0);
}

vec3 decode_forward_coordinates(vec3 coordinates) {
    vec3 absolute_rgb = pq_eotf(coordinates);
    return absolute_rgb / max(reference_white, 1e-6);
}

float decode_signed_coordinate(float coordinate, float limit) {
    float qmax = limit / (limit + CHROMA_RATIO_SCALE);
    float signed_coordinate = 2.0 * coordinate - 1.0;
    // Atlas coordinates span [0, 1], so q <= qmax < 1.
    float q = abs(signed_coordinate) * qmax;
    float value = CHROMA_RATIO_SCALE * q / (1.0 - q);
    return sign(signed_coordinate) * value;
}

vec3 decode_reverse_coordinates(vec3 coordinates) {
    float tone = mix(output_min_tone, reverse_max_tone, coordinates.x);
    vec2 ratio = vec2(
        decode_signed_coordinate(coordinates.y, CHROMA_X_LIMIT),
        decode_signed_coordinate(coordinates.z, CHROMA_Y_LIMIT)
    );
    return vec3(tone, ratio * chroma_unit(tone));
}

vec3 atlas_to_forward_coordinates(ivec2 atlas_position) {
    uint column = uint(atlas_position.x);
    ivec3 lut_texel = ivec3(
        column % uint(FORWARD_LUT_SIZE),
        column / uint(FORWARD_LUT_SIZE),
        atlas_position.y - FORWARD_LUT_ROW
    );
    return vec3(lut_texel) / float(FORWARD_LUT_LAST);
}

vec3 atlas_to_reverse_coordinates(ivec2 atlas_position) {
    uint column = uint(atlas_position.x);
    ivec3 lut_texel = ivec3(
        atlas_position.y - REVERSE_LUT_ROW,
        column % uint(REVERSE_CHROMA_LUT_SIZE),
        column / uint(REVERSE_CHROMA_LUT_SIZE)
    );
    return vec3(
        float(lut_texel.x) / float(REVERSE_LIGHTNESS_LUT_LAST),
        float(lut_texel.y) / float(REVERSE_CHROMA_LUT_LAST),
        float(lut_texel.z) / float(REVERSE_CHROMA_LUT_LAST)
    );
}

void store_atlas(ivec2 atlas_position, vec3 value) {
    imageStore(out_image, atlas_position, vec4(value, 1.0));
}

void generate_forward_lut(ivec2 atlas_position) {
    vec3 coordinates = atlas_to_forward_coordinates(atlas_position);
    vec3 relative_rgb = decode_forward_coordinates(coordinates);
    store_atlas(atlas_position, relative_rgb_to_tone_color(relative_rgb));
}

void generate_reverse_lut(ivec2 atlas_position) {
    vec3 coordinates = atlas_to_reverse_coordinates(atlas_position);
    vec3 tone_color = decode_reverse_coordinates(coordinates);
    store_atlas(atlas_position, tone_color_to_relative_rgb(tone_color));
}

bool finite_float(float value) {
    return !isnan(value) && !isinf(value);
}

// Match the actions published by the metadata pass.
const uint HISTORY_HOLD = 0u;
const uint HISTORY_RESET = 1u;
const uint HISTORY_UPDATE = 2u;
const uint HISTORY_BYPASS = 3u;
const uint HISTORY_DIRECT = 4u;

struct CurveSample {
    float display_value;
    float history_value;
};

CurveSample stabilize_curve_value(uint action, vec2 alpha, float previous, float target) {
    float initial = finite_float(target) ? target : 0.0;
    if (action != HISTORY_UPDATE || !finite_float(previous)) {
        return CurveSample(initial, initial);
    }
    if (!finite_float(target)) return CurveSample(previous, previous);
    vec2 values = mix(vec2(previous), vec2(target), alpha);
    return CurveSample(
        finite_float(values.x) ? values.x : target,
        finite_float(values.y) ? values.y : target
    );
}

void publish_curve_sample(int index, uint action, CurveSample result) {
    if (action == HISTORY_RESET || action == HISTORY_UPDATE) {
        curve_temporal_values[index] = result.history_value;
    }
    // Each invocation owns one FP32 knot. Write it to its two neighboring
    // segments so a pixel can load both interpolation endpoints together.
    // The last segment repeats the final knot for a coordinate of exactly 1.
    curve_segments[index].x = result.display_value;
    if (index > 0) curve_segments[index - 1].y = result.display_value;
    if (index == CURVE_SIZE - 1) curve_segments[index].y = result.display_value;
}

void generate_curve_lut(int index) {
    // Exposure and the display range can change even on a held curve.
    if (index == 0) {
        display_snapshot = vec4(exposure_scale, output_min_tone, output_max_tone, reverse_max_tone);
    }
    uint action = curve_temporal_action;
    // During partial protection the last display differs from history.
    if (action == HISTORY_HOLD) return;

    float coordinate = float(index) / float(CURVE_SIZE - 1);
    ToneCurve curve = build_tone_curve(
        vec2(input_min_tone, output_min_tone), vec2(input_max_tone, output_max_tone)
    );
    float target = evaluate_tone_curve(curve, coordinate);
    float previous = action == HISTORY_UPDATE ? curve_temporal_values[index] : 0.0;
    vec2 alpha = vec2(curve_temporal_alpha, curve_history_alpha);
    CurveSample result = stabilize_curve_value(action, alpha, previous, target);
    publish_curve_sample(index, action, result);
}

void generate_lut_atlas_texel(ivec2 atlas_position) {
    if (atlas_position.x >= LUT_ATLAS_WIDTH ||
        atlas_position.y > CURVE_ROW) {
        return;
    }

    if (atlas_position.y < REVERSE_LUT_ROW) {
        generate_forward_lut(atlas_position);
    } else if (atlas_position.y < CURVE_ROW) {
        generate_reverse_lut(atlas_position);
    } else if (atlas_position.x < CURVE_SIZE) {
        generate_curve_lut(atlas_position.x);
    }
}

void hook() {
    generate_lut_atlas_texel(ivec2(gl_GlobalInvocationID.xy));
}

//!HOOK OUTPUT
//!BIND PREVIEW_VECTORSCOPE
//!BIND PREVIEW_HISTOGRAM
//!SAVE EMPTY
//!COMPONENTS 1
//!WIDTH 72
//!HEIGHT 1
//!COMPUTE 1 1 128 1
//!WHEN preview_metering
//!DESC metering (preview, reset scopes)

// 72 groups of 128 threads cover the 96x96 bins, one bin per thread.
void hook() {
    uint index = gl_GlobalInvocationID.x;
    if (index < uint(preview_histogram_counts.length())) {
        preview_histogram_counts[index] = 0u;
    }
    preview_vectorscope_bins[index] = uvec4(0u);
}

//!HOOK OUTPUT
//!BIND HOOKED
//!BIND LUTS
//!BIND METERING
//!BIND METADATA
//!BIND PREVIEW_VECTORSCOPE
//!BIND PREVIEW_HISTOGRAM
//!BIND METERED
//!SAVE EMPTY
//!COMPONENTS 1
//!WIDTH 256
//!HEIGHT 144
//!COMPUTE 16 16 16 16
//!WHEN preview_metering
//!DESC metering (preview, collect scope samples)

// Sample the linear RGB input before exposure, convert with the forward
// LUT and scatter chroma into a 96x96 density map. Points beyond the plotted
// range fall in the edge bins.
const int FORWARD_LUT_SIZE = 65;
const int FORWARD_LUT_LAST = FORWARD_LUT_SIZE - 1;
const int FORWARD_LUT_ROW = 0;
const uint VECTORSCOPE_SIZE = 96u;
const float VECTORSCOPE_CHROMA_RANGE = 0.36;
const float VECTORSCOPE_COLOR_SCALE = 65535.0;

const float m1 = 2610.0 / 4096.0 / 4.0;
const float m2 = 2523.0 / 4096.0 * 128.0;
const float c1 = 3424.0 / 4096.0;
const float c2 = 2413.0 / 4096.0 * 32.0;
const float c3 = 2392.0 / 4096.0 * 32.0;
const float pw = 10000.0;

vec3 pq_eotf_inv(vec3 x) {
    vec3 t = pow(x / pw, vec3(m1));
    return pow((c1 + c2 * t) / (1.0 + c3 * t), vec3(m2));
}

float sanitize_bounded(float value, float lower_bound, float upper_bound) {
    return value > lower_bound ? min(value, upper_bound) : lower_bound;
}

vec2 sanitize_bounded(vec2 value, float lower_bound, float upper_bound) {
    return vec2(
        sanitize_bounded(value.x, lower_bound, upper_bound),
        sanitize_bounded(value.y, lower_bound, upper_bound)
    );
}

vec3 sanitize_bounded(vec3 value, float lower_bound, float upper_bound) {
    return vec3(
        sanitize_bounded(value.r, lower_bound, upper_bound),
        sanitize_bounded(value.g, lower_bound, upper_bound),
        sanitize_bounded(value.b, lower_bound, upper_bound)
    );
}

// Convert relative linear BT.2020 to nits. Limit all channels together
// above the PQ ceiling and keep the bounded relative color for the trace.
vec3 relative_to_absolute_rgb(vec3 rgb, out vec3 bounded_rgb) {
    float white = sanitize_bounded(reference_white, 0.0, pw);
    bounded_rgb = sanitize_bounded(rgb, 0.0, pw);
    float peak = max(max(bounded_rgb.r, bounded_rgb.g), bounded_rgb.b);
    float limit = pw / max(white, 1e-6);
    if (peak > limit) {
        bounded_rgb *= limit / peak;
    }
    return bounded_rgb * white;
}

ivec2 forward_atlas_texel(ivec3 texel) {
    return ivec2(texel.x + texel.y * FORWARD_LUT_SIZE, FORWARD_LUT_ROW + texel.z);
}

vec3 fetch_vectorscope_lut(ivec3 texel) {
    return texelFetch(LUTS_raw, forward_atlas_texel(texel), 0).rgb;
}

void select_tetrahedron(
    vec3 fraction,
    out bvec3 second_axes,
    out bvec3 third_axes,
    out vec3 weights
) {
    // Step along the largest axis first, then the two largest axes.
    // Equal fractions step in x, y, z order.
    bool x_ge_y = fraction.x >= fraction.y;
    bool x_ge_z = fraction.x >= fraction.z;
    bool y_ge_z = fraction.y >= fraction.z;
    second_axes = bvec3(x_ge_y && x_ge_z, !x_ge_y && y_ge_z, !x_ge_z && !y_ge_z);
    third_axes = bvec3(x_ge_y || x_ge_z, !x_ge_y || y_ge_z, !x_ge_z || !y_ge_z);

    float xy_min = min(fraction.x, fraction.y);
    float xy_max = max(fraction.x, fraction.y);
    weights = vec3(
        max(xy_max, fraction.z),
        max(xy_min, min(xy_max, fraction.z)),
        min(xy_min, fraction.z)
    );
}

ivec3 select_lut_texel(ivec3 lower, ivec3 upper, bvec3 use_upper) {
    return ivec3(
        use_upper.x ? upper.x : lower.x,
        use_upper.y ? upper.y : lower.y,
        use_upper.z ? upper.z : lower.z
    );
}

vec3 sample_vectorscope_color(vec3 absolute_rgb) {
    ivec3 last_texel = ivec3(FORWARD_LUT_LAST);
    vec3 position = pq_eotf_inv(absolute_rgb) * float(FORWARD_LUT_LAST);
    ivec3 lower_texel = ivec3(floor(position));
    ivec3 upper_texel = min(lower_texel + 1, last_texel);

    bvec3 second_axes;
    bvec3 third_axes;
    vec3 weights;
    select_tetrahedron(fract(position), second_axes, third_axes, weights);
    ivec3 texel1 = select_lut_texel(lower_texel, upper_texel, second_axes);
    ivec3 texel2 = select_lut_texel(lower_texel, upper_texel, third_axes);

    vec3 value0 = fetch_vectorscope_lut(lower_texel);
    vec3 value1 = fetch_vectorscope_lut(texel1);
    vec3 value2 = fetch_vectorscope_lut(texel2);
    vec3 value3 = fetch_vectorscope_lut(upper_texel);
    vec3 interpolated = value0
                      + weights.x * (value1 - value0)
                      + weights.y * (value2 - value1)
                      + weights.z * (value3 - value2);
    return LUTS_mul * interpolated;
}

vec2 vectorscope_coordinates(vec2 chroma) {
    return vec2(
        0.5 + 0.5 * chroma.x / VECTORSCOPE_CHROMA_RANGE,
        0.5 - 0.5 * chroma.y / VECTORSCOPE_CHROMA_RANGE
    );
}

uint vectorscope_bin(vec2 chroma) {
    vec2 coordinate = vectorscope_coordinates(chroma);
    uvec2 bin = min(
        uvec2(sanitize_bounded(coordinate, 0.0, 1.0) *
              float(VECTORSCOPE_SIZE)),
        uvec2(VECTORSCOPE_SIZE - 1u)
    );
    return bin.y * VECTORSCOPE_SIZE + bin.x;
}

const uint PREVIEW_HISTOGRAM_SIZE = 64u;
shared uint local_histogram[PREVIEW_HISTOGRAM_SIZE];

const uint MATRIX_ZONE_COLUMNS = 16u;
const uint MATRIX_ZONE_ROWS = 9u;

// The histogram shares the measured crop and includes the displayed gain.
// The vectorscope samples unexposed source RGB over the complete frame.
vec4 exposed_metering_pq(vec4 codes) {
    if (exposure_scale == 1.0) {
        return codes;
    }

    // Apply the gain to (luminance / 10000)^m1, the common intermediate
    // of PQ decoding and encoding. Saturate at the PQ peak.
    vec4 t = pow(codes, vec4(1.0 / m2));
    vec4 light_to_m1 = max(t - c1, 0.0) / (c2 - c3 * t);
    vec4 exposed = min(light_to_m1 * pow(exposure_scale, m1), 1.0);
    return pow((c1 + c2 * exposed) / (1.0 + c3 * exposed), vec4(m2));
}

uvec4 unpack_margins(uint bits) {
    return uvec4(bits, bits >> 8u, bits >> 16u, bits >> 24u) & 255u;
}

// Each packed margin counts complete matrix zones from its own edge.
uvec4 active_zone_bounds(uint bits) {
    uvec4 margin = unpack_margins(bits);
    return uvec4(margin.x, MATRIX_ZONE_COLUMNS - margin.y,
                 margin.z, MATRIX_ZONE_ROWS - margin.w);
}

bool metering_zone_inside_bounds(uvec2 zone, uvec4 bounds) {
    return all(greaterThanEqual(zone, bounds.xz)) && all(lessThan(zone, bounds.yw));
}

void accumulate_preview_histogram() {
    uint tid = gl_LocalInvocationIndex;
    if (tid < PREVIEW_HISTOGRAM_SIZE) {
        local_histogram[tid] = 0u;
    }
    barrier();

    // Use the same complete zones as the unexposed histogram.
    uvec4 bounds = active_zone_bounds(metered_active_margins);
    if (metering_zone_inside_bounds(gl_WorkGroupID.xy, bounds)) {
        // Each lane gathers four distinct texels from the 512x288 map.
        ivec2 origin = ivec2(gl_GlobalInvocationID.xy) * 2;
        vec4 codes = METERING_mul * textureGather(
            METERING_raw, (vec2(origin) + 1.0) * METERING_pt, 0
        );
        codes = vec4(
            sanitize_bounded(codes.xy, 0.0, 1.0),
            sanitize_bounded(codes.zw, 0.0, 1.0)
        );
        uvec4 bins = min(
            uvec4(exposed_metering_pq(codes) * float(PREVIEW_HISTOGRAM_SIZE)),
            uvec4(PREVIEW_HISTOGRAM_SIZE - 1u)
        );
        atomicAdd(local_histogram[bins.x], 1u);
        atomicAdd(local_histogram[bins.y], 1u);
        atomicAdd(local_histogram[bins.z], 1u);
        atomicAdd(local_histogram[bins.w], 1u);
    }
    barrier();

    if (tid < PREVIEW_HISTOGRAM_SIZE) {
        uint count = local_histogram[tid];
        if (count > 0u) {
            atomicAdd(preview_histogram_counts[tid], count);
        }
    }
}

vec3 sample_vectorscope_input() {
    // Visit one of 8x8 subcell centers in each stratum. Every phase occurs
    // once per 8x8 tile, and opposite strata use complementary phases.
    uvec2 cell = gl_GlobalInvocationID.xy;
    uvec2 phase = (cell + 2u * cell.yx + 1u) & 7u;
    vec2 offset = (vec2(phase) + 0.5) / 8.0;
    const vec2 grid = vec2(uvec2(MATRIX_ZONE_COLUMNS, MATRIX_ZONE_ROWS) * gl_WorkGroupSize.xy);
    vec2 position = (vec2(cell) + offset) / grid;
    if (HOOKED_size.y > HOOKED_size.x) {
        position = vec2(position.y, 1.0 - position.x);
    }

    // HOOKED_map takes output pixel indices. Fetch one input texel to
    // keep source colors distinct at edges.
    vec2 uv = HOOKED_map(position * grid - 0.5);
    ivec2 texel = clamp(
        ivec2(uv * HOOKED_size), ivec2(0), ivec2(HOOKED_size) - 1
    );
    return HOOKED_mul * texelFetch(HOOKED_raw, texel, 0).rgb;
}

void hook() {
    accumulate_preview_histogram();
    vec3 rgb = sample_vectorscope_input();
    vec3 positive_rgb;
    vec3 absolute_rgb = relative_to_absolute_rgb(rgb, positive_rgb);
    vec3 tone_color = sample_vectorscope_color(absolute_rgb);
    uint index = vectorscope_bin(tone_color.yz);
    float encoding_peak = max(
        max(max(positive_rgb.r, positive_rgb.g), positive_rgb.b),
        1.0
    );
    uvec3 encoded_rgb = uvec3(
        positive_rgb / encoding_peak * VECTORSCOPE_COLOR_SCALE + 0.5
    );

    // The 256x144 sampling grid bounds each 16-bit channel sum below uint
    // overflow, even if every sample lands in the same vectorscope bin.
    atomicAdd(preview_vectorscope_bins[index].x, 1u);
    atomicAdd(preview_vectorscope_bins[index].y, encoded_rgb.r);
    atomicAdd(preview_vectorscope_bins[index].z, encoded_rgb.g);
    atomicAdd(preview_vectorscope_bins[index].w, encoded_rgb.b);
}

//!HOOK OUTPUT
//!BIND METERED
//!BIND PREVIEW_DATA
//!BIND MAPPING
//!BIND PREVIEW_HISTOGRAM
//!BIND PREVIEW_METRICS
//!SAVE EMPTY
//!WIDTH 256
//!HEIGHT 1
//!COMPUTE 256 1 256 1
//!WHEN preview_metering
//!DESC metering (preview, prepare overlay)

// Histogram heights are constant across each four-pixel bin, while the tone
// curve varies once per plot column. Convert counts to logarithmic heights
// and sample the curve once before drawing the panel.
// Each visible metric writes its own fixed-width row independently.

const uint PREVIEW_HISTOGRAM_SIZE = 64u;
const uint PREVIEW_HISTOGRAM_COLUMN_COUNT = uint(preview_histogram_curve.length());

const float m1 = 2610.0 / 4096.0 / 4.0;
const float m2 = 2523.0 / 4096.0 * 128.0;
const float c1 = 3424.0 / 4096.0;
const float c2 = 2413.0 / 4096.0 * 32.0;
const float c3 = 2392.0 / 4096.0 * 32.0;
const float pw = 10000.0;
const float m2_z = 1.7 * m2;
const float d = -0.56;
const float d0 = 1.6295499532821566e-11;

float pq_eotf(float x) {
    float t = pow(x, 1.0 / m2);
    return pow(max(t - c1, 0.0) / (c2 - c3 * t), 1.0 / m1) * pw;
}

// The encoders take finite, nonnegative absolute light in cd/m^2 and can
// return codes above 1.0 for values above pw. Clamp the result at call
// sites that require normalized PQ.
float pq_eotf_inv(float x) {
    float t = pow(x / pw, m1);
    return pow((c1 + c2 * t) / (1.0 + c3 * t), m2);
}

float iz_eotf_inv(float x) {
    float t = pow(x / pw, m1);
    return pow((c1 + c2 * t) / (1.0 + c3 * t), m2_z);
}

float iz_eotf(float x) {
    float t = pow(x, 1.0 / m2_z);
    return pow(max(t - c1, 0.0) / (c2 - c3 * t), 1.0 / m1) * pw;
}

float I_to_J(float I) {
    return ((1.0 + d) * I) / (1.0 + (d * I)) - d0;
}

float J_to_I(float J) {
    return (J + d0) / (1.0 + d - d * (J + d0));
}

// Project the neutral tone curve onto the PQ histogram. The default
// profile can convert directly since Iz uses 1.7 times the PQ exponent.
float pq_to_tone(float code) {
    const float pq_black = pow(c1, m2);
    return I_to_J(pow(clamp(code, pq_black, 1.0), 1.7));
}

float tone_to_pq(float tone) {
    const float pq_black = pow(c1, m2);
    float iz = max(J_to_I(tone), 0.0);
    return clamp(pow(iz, 1.0 / 1.7), pq_black, 1.0);
}
float sample_preview_curve(float coordinate) {
    const int last = curve_segments.length() - 1;
    float position = clamp(coordinate, 0.0, 1.0) * float(last);
    int lower_index = int(floor(position));
    vec2 segment = curve_segments[lower_index];
    return segment.x + fract(position) * (segment.y - segment.x);
}

float preview_curve_pq(float pq_coordinate) {
    float input_tone = pq_to_tone(pq_coordinate);
    return tone_to_pq(sample_preview_curve(input_tone));
}

void prepare_preview_histogram_bin(uint index) {
    float count = float(preview_histogram_counts[index]);
    preview_histogram_current[index] = log2(1.0 + count) /
        log2(1.0 + float(max(metered_histogram_count, 1u)));
}

void prepare_preview_curve_column(uint index) {
    // The first and last column centers are the PQ endpoints.
    float pq_input = float(index) / float(PREVIEW_HISTOGRAM_COLUMN_COUNT - 1u);
    preview_histogram_curve[index] = preview_curve_pq(pq_input);
}

const uint FONT_DIGITS[10] = uint[10](
    0x7B6Fu, 0x749Au, 0x73E7u, 0x79E7u, 0x49EDu,
    0x79CFu, 0x7BCFu, 0x4927u, 0x7BEFu, 0x79EFu
);
const uint FONT_LETTERS[26] = uint[26](
    0x5BEFu, 0x3AEBu, 0x724Fu, 0x3B6Bu, 0x72CFu, 0x12CFu, 0x7B4Fu,
    0x5BEDu, 0x7497u, 0x7B24u, 0x5AEDu, 0x7249u, 0x5BFDu, 0x5B6Fu,
    0x7B6Fu, 0x13EFu, 0x49EFu, 0x5AEFu, 0x388Eu, 0x2497u, 0x7B6Du,
    0x256Du, 0x5FEDu, 0x5AADu, 0x24ADu, 0x72A7u
);
const uint FONT_DOT   = 0x2000u;
const uint FONT_MINUS = 0x01C0u;
const uint FONT_SPACE = 0x0000u;

uint metric_label_glyph(uint ch) {
    return ch == 32u ? FONT_SPACE : FONT_LETTERS[ch - 65u];
}

// Source codes match the metering resolver. Color is a display decision.
const uint SOURCE_NONE = 0u;
const uint SOURCE_DEFAULT = 1u;
const uint SOURCE_MASTERING = 2u;
const uint SOURCE_MAX_CLL = 3u;
const uint SOURCE_PQ_Y = 4u;
const uint SOURCE_SCENE_RGB = 5u;
const uint SOURCE_SCENE_AVG = 6u;
const uint SOURCE_MEASURED = 7u;
const uint SOURCE_DERIVED = 8u;

bool is_dynamic_source(uint source) {
    return source == SOURCE_PQ_Y || source == SOURCE_SCENE_RGB || source == SOURCE_SCENE_AVG;
}

const uint CH_SPACE = 32u;
const uint CH_A = 65u;
const uint CH_E = 69u;
const uint CH_G = 71u;
const uint CH_H = 72u;
const uint CH_I = 73u;
const uint CH_M = 77u;
const uint CH_N = 78u;
const uint CH_S = 83u;
const uint CH_T = 84u;
const uint CH_V = 86u;
const uint CH_X = 88u;

// Linear BT.2020 for #80BFFF and #D6A0FF after the default BT.709
// gamut mapping and BT.1886 encoding. Defaults share the static tint.
vec3 metric_label_color(uint source) {
    if (source == SOURCE_DEFAULT || source == SOURCE_MASTERING || source == SOURCE_MAX_CLL) {
        return vec3(0.352118, 0.507048, 0.945170);
    }
    if (is_dynamic_source(source)) {
        return vec3(0.582406, 0.382997, 0.937753);
    }
    return vec3(1.0);
}

const uint FORMAT_NITS = 0u;
const uint FORMAT_EV = 1u;
const float EXPOSURE_EV_LIMIT = 64.0;
const uint PREVIEW_ENDPOINT_BITS = 16u;

// Indexed by METRIC_* in the publisher. Group boundaries are slot indices,
// so omitted rows never leave holes or extra gaps in the compacted panel.
const uint METER_BEGIN = 3u;
const uint RESULT_BEGIN = 5u;
const uvec4 METRIC_FIELDS[7] = uvec4[](
    uvec4(CH_M, CH_A, CH_X, FORMAT_NITS),
    uvec4(CH_M, CH_I, CH_N, FORMAT_NITS),
    uvec4(CH_A, CH_V, CH_G, FORMAT_NITS),
    uvec4(CH_H, CH_S, CH_T, FORMAT_NITS),
    uvec4(CH_M, CH_A, CH_T, FORMAT_NITS),
    uvec4(CH_E, CH_V, CH_SPACE, FORMAT_EV),
    uvec4(CH_E, CH_M, CH_X, FORMAT_NITS)
);

// Reserve the full "MAX 10000.00" row even when the current values are short.
const uint PREVIEW_METRICS_CHARACTERS =
    uint(preview_metrics_glyphs.length() / preview_metrics_colors.length());

struct MetricNumber {
    uint hundredths;
    bool negative;
};

MetricNumber format_metric_number(float raw, uint format) {
    float value = format == FORMAT_NITS ? pq_eotf(raw) : raw;
    float limit = format == FORMAT_EV ? EXPOSURE_EV_LIMIT : pw;
    float magnitude = abs(value);
    uint rounded = magnitude >= 0.0 ? uint(min(magnitude, limit) * 100.0 + 0.5) : 0u;
    return MetricNumber(rounded, value < 0.0 && rounded != 0u);
}

void write_metric_row(uint row, uint slot) {
    uint start = row * PREVIEW_METRICS_CHARACTERS;
    uvec4 field = METRIC_FIELDS[slot];
    preview_metrics_glyphs[start] = metric_label_glyph(field.x);
    preview_metrics_glyphs[start + 1u] = metric_label_glyph(field.y);
    preview_metrics_glyphs[start + 2u] = metric_label_glyph(field.z);
    preview_metrics_colors[row] = vec4(metric_label_color(preview_sources[slot]), 1.0);

    MetricNumber number = format_metric_number(preview_values[slot], field.w);
    uint cursor = start + PREVIEW_METRICS_CHARACTERS;
    uint digits = number.hundredths;
    preview_metrics_glyphs[--cursor] = FONT_DIGITS[digits % 10u];
    preview_metrics_glyphs[--cursor] = FONT_DIGITS[(digits / 10u) % 10u];
    preview_metrics_glyphs[--cursor] = FONT_DOT;
    digits /= 100u;
    do {
        preview_metrics_glyphs[--cursor] = FONT_DIGITS[digits % 10u];
        digits /= 10u;
    } while (digits > 0u);
    if (number.negative) preview_metrics_glyphs[--cursor] = FONT_MINUS;
    while (cursor > start + 3u) preview_metrics_glyphs[--cursor] = FONT_SPACE;
}

void prepare_preview_metrics(uint index) {
    if (index >= uint(METRIC_FIELDS.length())) return;
    uint mask = preview_active_mask;
    uint bit = 1u << index;
    if ((mask & bit) == 0u) return;

    uint row = uint(bitCount(mask & (bit - 1u)));
    write_metric_row(row, index);
    if (row == 0u) {
        uint count = uint(bitCount(mask));
        uint inputs = uint(bitCount(mask & ((1u << METER_BEGIN) - 1u)));
        uint before_results = uint(bitCount(mask & ((1u << RESULT_BEGIN) - 1u)));
        // A break at count is outside the panel. Empty groups add no space.
        preview_metrics_breaks = uvec2(inputs, before_results > inputs ? before_results : count);
        preview_metrics_count = count;
    }
}

void hook() {
    // One 256-lane workgroup covers the entire plot.
    uint index = gl_LocalInvocationIndex;
    if (index == 0u) {
        // Keep the PQ12 endpoints in separate 16-bit halves so the overlay
        // can read the full highlight policy in one vector per pixel.
        preview_highlight_inputs = uvec4(
            metered_min_i | (metered_max_i << PREVIEW_ENDPOINT_BITS),
            metered_avg_i, metered_active_margins, metered_show_matrix
        );
    }
    if (index < PREVIEW_HISTOGRAM_SIZE) {
        prepare_preview_histogram_bin(index);
    }
    prepare_preview_curve_column(index);
    prepare_preview_metrics(index);
}

//!HOOK OUTPUT
//!BIND HOOKED
//!BIND LUTS
//!BIND METADATA
//!SAVE HIGHLIGHT_LIGHTNESS
//!COMPONENTS 1
//!WIDTH OUTPUT.w OUTPUT.w 2 % + 2 /
//!HEIGHT OUTPUT.h OUTPUT.h 2 % + 2 /
//!WHEN detail_recovery 0 >
//!COMPUTE 16 16
//!DESC tone mapping (astra, highlight lightness)

const int FORWARD_LUT_SIZE = 65;
const int FORWARD_LUT_LAST = FORWARD_LUT_SIZE - 1;
const int FORWARD_LUT_ROW = 0;

// SMPTE ST 2084 (PQ).
const float m1 = 2610.0 / 4096.0 / 4.0;
const float m2 = 2523.0 / 4096.0 * 128.0;
const float c1 = 3424.0 / 4096.0;
const float c2 = 2413.0 / 4096.0 * 32.0;
const float c3 = 2392.0 / 4096.0 * 32.0;
const float pw = 10000.0;

// Fuse the relative-to-nits conversion and PQ normalization for the guide.
// The peak limit matches relative_to_absolute_rgb in the application pass.
vec3 encode_guide_coordinates(vec3 exposed_rgb) {
    vec3 rgb = vec3(exposed_rgb.r > 0.0 ? min(exposed_rgb.r, pw) : 0.0,
                    exposed_rgb.g > 0.0 ? min(exposed_rgb.g, pw) : 0.0,
                    exposed_rgb.b > 0.0 ? min(exposed_rgb.b, pw) : 0.0);
    float peak = max(max(rgb.r, rgb.g), rgb.b);
    rgb *= min(reference_white / pw, 1.0 / max(peak, 1e-6));
    vec3 t = pow(rgb, vec3(m1));
    return pow((c1 + c2 * t) / (1.0 + c3 * t), vec3(m2));
}

// The guide interpolates R and B in two adjacent G slices of the forward LUT.
float sample_forward_tone(vec3 coordinates) {
    vec3 p = float(FORWARD_LUT_LAST) * coordinates;
    float g = min(floor(p.g), float(FORWARD_LUT_LAST - 1));
    vec2 texel = vec2(p.r + float(FORWARD_LUT_SIZE) * g, float(FORWARD_LUT_ROW) + p.b);
    vec2 uv = (texel + 0.5) / LUTS_size;
    float tone0 = textureLod(LUTS_raw, uv, 0.0).x;
    float slice_step = float(FORWARD_LUT_SIZE) / LUTS_size.x;
    float tone1 = textureLod(LUTS_raw, uv + vec2(slice_step, 0.0), 0.0).x;
    return LUTS_mul * mix(tone0, tone1, p.g - g);
}

// Project the four source texels before averaging tone. Mixing RGB first
// can introduce a false lightness edge between equally bright colors.
float source_texel_tone(ivec2 texel) {
    vec3 rgb = HOOKED_mul * texelFetch(HOOKED_raw, texel, 0).rgb;
    return sample_forward_tone(encode_guide_coordinates(rgb * exposure_scale));
}

float sample_guide_lightness(vec2 uv) {
    vec2 position = uv * HOOKED_size - 0.5;
    ivec2 base = ivec2(floor(position));
    ivec2 last = ivec2(HOOKED_size) - 1;
    ivec2 lower = clamp(base, ivec2(0), last);
    ivec2 upper = clamp(base + 1, ivec2(0), last);
    vec2 weight = fract(position);
    float top = mix(
        source_texel_tone(lower), source_texel_tone(ivec2(upper.x, lower.y)), weight.x
    );
    float bottom = mix(
        source_texel_tone(ivec2(lower.x, upper.y)), source_texel_tone(upper), weight.x
    );
    return mix(top, bottom, weight.y);
}

void hook() {
    ivec2 pixel = ivec2(gl_GlobalInvocationID.xy);
    if (any(greaterThanEqual(pixel, imageSize(out_image)))) {
        return;
    }
    float tone = sample_guide_lightness(HOOKED_pos);
    imageStore(out_image, pixel, vec4(tone, 0.0, 0.0, 1.0));
}

//!HOOK OUTPUT
//!BIND HIGHLIGHT_LIGHTNESS
//!BIND METADATA
//!SAVE DETAIL
//!COMPONENTS 2
//!WIDTH HIGHLIGHT_LIGHTNESS.w
//!HEIGHT HIGHLIGHT_LIGHTNESS.h
//!WHEN detail_recovery 0 >
//!COMPUTE 16 16
//!DESC tone mapping (astra, highlight detail guide)

// DETAIL stores center tone in R and the signed detail band in G.
float guide_lightness(ivec2 pixel) {
    return HIGHLIGHT_LIGHTNESS_mul * texelFetch(HIGHLIGHT_LIGHTNESS_raw, pixel, 0).x;
}

const float CURVE_MIDPOINT = 0.5;
const int DETAIL_RADIUS = 9;
const int DETAIL_BLOCK_SIZE = int(gl_WorkGroupSize.x);
const uint DETAIL_THREAD_COUNT = gl_WorkGroupSize.x * gl_WorkGroupSize.y;
const int DETAIL_TILE = DETAIL_BLOCK_SIZE + 2 * DETAIL_RADIUS;
const float DETAIL_RANGE_SCALE = 0.12;
const float DETAIL_GUIDE_MARGIN = 0.001;

float detail_range_width(float tone, float white) {
    return max(DETAIL_RANGE_SCALE * (white + tone), 1e-5);
}

shared float guide_tile[DETAIL_TILE * DETAIL_TILE];

// At the earliest knee the joint upsampler reaches furthest into shadows.
// Leave room for half-float rounding and keep at least half the midpoint.
float detail_guide_cutoff() {
    float earliest = CURVE_MIDPOINT * output_max_tone;
    float lower = earliest - detail_range_width(earliest, output_max_tone);
    return min(0.5 * earliest, lower - DETAIL_GUIDE_MARGIN * output_max_tone);
}

// Accumulate curvature from opposite sides. A straight ramp cancels, a
// flat-sided step has zero support, and a broad peak has support on both
// sides. The compact range kernel excludes neighbors across strong edges.
void add_detail_pair(int i, int offset, float spatial, float inv_range,
                     inout float band, inout float total) {
    float a = guide_tile[i] - guide_tile[i - offset];
    float b = guide_tile[i] - guide_tile[i + offset];
    float distance = max(abs(a), abs(b)) * inv_range;
    float range = max(1.0 - distance * distance, 0.0);
    float weight = spatial * range * range;
    float support = min(abs(a), abs(b)) / max(0.5 * (abs(a) + abs(b)), 1e-7);
    band += weight * support * (a + b);
    total += 2.0 * weight;
}

void hook() {
    ivec2 size = imageSize(out_image);
    ivec2 origin = ivec2(gl_WorkGroupID.xy) * DETAIL_BLOCK_SIZE - DETAIL_RADIUS;
    for (uint i = gl_LocalInvocationIndex; i < uint(DETAIL_TILE * DETAIL_TILE); i += DETAIL_THREAD_COUNT) {
        ivec2 p = origin + ivec2(i % uint(DETAIL_TILE), i / uint(DETAIL_TILE));
        // -1 is outside the range kernel of every valid tone. A pair with
        // a missing neighbor then has zero weight in both sums.
        bool inside = all(lessThan(uvec2(p), uvec2(size)));
        guide_tile[i] = inside ? guide_lightness(p) : -1.0;
    }
    barrier();
    ivec2 p = ivec2(gl_GlobalInvocationID.xy);
    if (any(greaterThanEqual(p, size))) return;

    ivec2 local = ivec2(gl_LocalInvocationID.xy) + DETAIL_RADIUS;
    int i = local.y * DETAIL_TILE + local.x;
    float tone = guide_tile[i];
    if (tone < detail_guide_cutoff()) {
        imageStore(out_image, p, vec4(tone, 0.0, 0.0, 1.0));
        return;
    }
    float inv_range = 1.0 / detail_range_width(tone, output_max_tone);
    // Gaussian spatial weights, sigma = 6 guide texels (12 output pixels).
    const float kernel[DETAIL_RADIUS + 1] = float[](
        1.000000, 0.986207, 0.945959, 0.882497, 0.800737,
        0.706648, 0.606531, 0.506336, 0.411112, 0.324652
    );
    float band = 0.0;
    float total = 1.0;
    for (int x = 1; x <= DETAIL_RADIUS; x++) {
        add_detail_pair(i, x, kernel[x], inv_range, band, total);
    }
    for (int y = 1; y <= DETAIL_RADIUS; y++) {
        for (int x = -DETAIL_RADIUS; x <= DETAIL_RADIUS; x++) {
            add_detail_pair(i, y * DETAIL_TILE + x, kernel[y] * kernel[abs(x)],
                            inv_range, band, total);
        }
    }
    imageStore(out_image, p, vec4(tone, band / total, 0.0, 1.0));
}

//!HOOK OUTPUT
//!BIND HOOKED
//!BIND LUTS
//!BIND DETAIL
//!BIND MAPPING
//!DESC tone mapping (astra)

// These dimensions and offsets match the LUTS atlas generation pass.
const int FORWARD_LUT_SIZE = 65;
const int FORWARD_LUT_LAST = FORWARD_LUT_SIZE - 1;
const int REVERSE_LIGHTNESS_LUT_SIZE = 129;
const int REVERSE_LIGHTNESS_LUT_LAST = REVERSE_LIGHTNESS_LUT_SIZE - 1;
const int REVERSE_CHROMA_LUT_SIZE = FORWARD_LUT_SIZE;
const int REVERSE_CHROMA_LUT_LAST = REVERSE_CHROMA_LUT_SIZE - 1;
const int FORWARD_LUT_ROW = 0;
const int REVERSE_LUT_ROW = FORWARD_LUT_ROW + FORWARD_LUT_SIZE;
const int CURVE_SIZE = curve_segments.length();
const int FORWARD_LUT = 0;
const int REVERSE_LUT = 1;

// The signed chroma shaper concentrates both chroma ratio axes near
// neutral. The limits bound the two representable ratios independently.
const float CHROMA_RATIO_SCALE = 0.25;
const float CHROMA_X_LIMIT = 2.5;
const float CHROMA_Y_LIMIT = 3.0;

// The profile's chroma scale collapses the black row to neutral.
float chroma_unit(float tone) {
    return max(tone, 0.0);
}

// SMPTE ST 2084 (PQ), converting absolute luminance in nit to code values.
const float m1 = 2610.0 / 4096.0 / 4.0;
const float m2 = 2523.0 / 4096.0 * 128.0;
const float c1 = 3424.0 / 4096.0;
const float c2 = 2413.0 / 4096.0 * 32.0;
const float c3 = 2392.0 / 4096.0 * 32.0;
const float pw = 10000.0;

vec3 pq_eotf_inv(vec3 x) {
    vec3 t = pow(x / pw, vec3(m1));
    return pow((c1 + c2 * t) / (1.0 + c3 * t), vec3(m2));
}

float sanitize_bounded(float value, float lower_bound, float upper_bound) {
    return value > lower_bound ? min(value, upper_bound) : lower_bound;
}

vec3 sanitize_bounded(vec3 value, float lower_bound, float upper_bound) {
    return vec3(
        sanitize_bounded(value.r, lower_bound, upper_bound),
        sanitize_bounded(value.g, lower_bound, upper_bound),
        sanitize_bounded(value.b, lower_bound, upper_bound)
    );
}

// Convert relative linear BT.2020 to nits. Limit all channels together
// above the PQ ceiling and keep the bounded relative color for the trace.
vec3 relative_to_absolute_rgb(vec3 rgb, out vec3 bounded_rgb) {
    float white = sanitize_bounded(reference_white, 0.0, pw);
    bounded_rgb = sanitize_bounded(rgb, 0.0, pw);
    float peak = max(max(bounded_rgb.r, bounded_rgb.g), bounded_rgb.b);
    float limit = pw / max(white, 1e-6);
    if (peak > limit) {
        bounded_rgb *= limit / peak;
    }
    return bounded_rgb * white;
}

ivec2 forward_atlas_texel(ivec3 texel) {
    return ivec2(texel.x + texel.y * FORWARD_LUT_SIZE, FORWARD_LUT_ROW + texel.z);
}

ivec2 reverse_atlas_texel(ivec3 texel) {
    return ivec2(texel.y + texel.z * REVERSE_CHROMA_LUT_SIZE, REVERSE_LUT_ROW + texel.x);
}

vec3 fetch_lut3d_raw(int lut, ivec3 texel) {
    ivec2 position = lut == FORWARD_LUT
        ? forward_atlas_texel(texel) : reverse_atlas_texel(texel);
    return texelFetch(LUTS_raw, position, 0).rgb;
}

// Select the two middle vertices of the tetrahedron and sort the fractional
// coordinates into the corresponding interpolation order.
void select_tetrahedron(
    vec3 fraction,
    out bvec3 second_axes,
    out bvec3 third_axes,
    out vec3 weights
) {
    // Step along the largest axis first, then the two largest axes.
    // Equal fractions step in x, y, z order.
    bool x_ge_y = fraction.x >= fraction.y;
    bool x_ge_z = fraction.x >= fraction.z;
    bool y_ge_z = fraction.y >= fraction.z;
    second_axes = bvec3(x_ge_y && x_ge_z, !x_ge_y && y_ge_z, !x_ge_z && !y_ge_z);
    third_axes = bvec3(x_ge_y || x_ge_z, !x_ge_y || y_ge_z, !x_ge_z || !y_ge_z);

    float xy_min = min(fraction.x, fraction.y);
    float xy_max = max(fraction.x, fraction.y);
    weights = vec3(
        max(xy_max, fraction.z),
        max(xy_min, min(xy_max, fraction.z)),
        min(xy_min, fraction.z)
    );
}

ivec3 select_lut_texel(ivec3 lower, ivec3 upper, bvec3 use_upper) {
    return ivec3(
        use_upper.x ? upper.x : lower.x,
        use_upper.y ? upper.y : lower.y,
        use_upper.z ? upper.z : lower.z
    );
}

vec3 sample_lut_tetrahedral(vec3 lut_coordinates, int lut) {
    ivec3 last_texel = lut == FORWARD_LUT
        ? ivec3(FORWARD_LUT_LAST)
        : ivec3(
            REVERSE_LIGHTNESS_LUT_LAST,
            REVERSE_CHROMA_LUT_LAST,
            REVERSE_CHROMA_LUT_LAST
        );
    vec3 position = sanitize_bounded(lut_coordinates, 0.0, 1.0) *
                    vec3(last_texel);
    ivec3 lower_texel = ivec3(floor(position));
    vec3 fraction = fract(position);

    bvec3 second_axes;
    bvec3 third_axes;
    vec3 weights;
    select_tetrahedron(fraction, second_axes, third_axes, weights);

    ivec3 upper_texel = min(lower_texel + 1, last_texel);
    ivec3 texel1 = select_lut_texel(lower_texel, upper_texel, second_axes);
    ivec3 texel2 = select_lut_texel(lower_texel, upper_texel, third_axes);

    vec3 value0 = fetch_lut3d_raw(lut, lower_texel);
    vec3 value1 = fetch_lut3d_raw(lut, texel1);
    vec3 value2 = fetch_lut3d_raw(lut, texel2);
    vec3 value3 = fetch_lut3d_raw(lut, upper_texel);

    vec3 interpolated = value0
                      + weights.x * (value1 - value0)
                      + weights.y * (value2 - value1)
                      + weights.z * (value3 - value2);
    return LUTS_mul * interpolated;
}

// Rational signed shaper mapping [-limit, limit] to [0, 1], with additional
// precision near the neutral axis.
float encode_signed_coordinate(float value, float limit) {
    float maximum_magnitude = limit / (limit + CHROMA_RATIO_SCALE);
    float signed_magnitude = value / (abs(value) + CHROMA_RATIO_SCALE) / maximum_magnitude;
    return clamp(0.5 + 0.5 * signed_magnitude, 0.0, 1.0);
}

vec2 encode_chroma_coordinates(vec2 ratio) {
    return vec2(
        encode_signed_coordinate(ratio.x, CHROMA_X_LIMIT),
        encode_signed_coordinate(ratio.y, CHROMA_Y_LIMIT)
    );
}

struct DisplayRange {
    float black;
    float white;
    float reverse_ceiling;
};

float encode_output_lightness(float lightness, DisplayRange display) {
    float range = max(display.reverse_ceiling - display.black, 1e-6);
    return clamp((lightness - display.black) / range, 0.0, 1.0);
}

vec3 encode_forward_coordinates(vec3 exposed_rgb) {
    vec3 bounded_rgb;
    return pq_eotf_inv(relative_to_absolute_rgb(exposed_rgb, bounded_rgb));
}

// Keep the LUT coordinate separate from the profile's physical chroma scale.
struct ReverseSlice {
    float coordinate;
    float unit;
};

ReverseSlice reverse_slice(float lightness, DisplayRange display) {
    float tone = max(lightness, 0.0);
    return ReverseSlice(encode_output_lightness(tone, display), chroma_unit(tone));
}

vec2 reverse_chroma_ratio(ReverseSlice slice, vec2 chroma) {
    // Fit only the representable LUT coordinates. Scale both axes together
    // to preserve hue when the requested point lies outside the rectangle.
    vec2 extent = abs(chroma) / vec2(CHROMA_X_LIMIT, CHROMA_Y_LIMIT);
    float divisor = max(max(slice.unit, 1e-6), max(extent.x, extent.y));
    return slice.unit > 0.0 ? chroma / divisor : vec2(0.0);
}

vec3 sample_forward_lut(vec3 rgb) {
    vec3 coordinates = encode_forward_coordinates(rgb);
    return sample_lut_tetrahedral(coordinates, FORWARD_LUT);
}

vec3 apply_exposure(vec3 rgb, float scale) {
    return rgb * scale;
}

vec3 sample_reverse_lut(ReverseSlice slice, vec2 ratio) {
    vec3 coordinates = vec3(slice.coordinate, encode_chroma_coordinates(ratio));
    return sample_lut_tetrahedral(coordinates, REVERSE_LUT);
}

bool finite_rgb(vec3 rgb) {
    return !any(isnan(rgb)) && !any(isinf(rgb));
}

bool valid_rgb(vec3 rgb) {
    return all(greaterThanEqual(rgb, vec3(0.0))) && finite_rgb(rgb);
}

// Intersection of a segment from an in-gamut sample to an out-of-gamut
// sample with the first RGB plane. Positive channels impose no upper bound.
float boundary_fraction(vec3 inside, vec3 outside) {
    vec3 t = inside / max(inside - outside, vec3(1e-20));
    t = mix(vec3(1.0), t, lessThan(outside, vec3(0.0)));
    return min(t.r, min(t.g, t.b));
}

// A tone change can reduce the available chroma at this hue. Keep every
// valid sample untouched, even at a primary or above reference white.
vec3 recover_gamut_rgb(ReverseSlice slice, vec2 chroma) {
    vec2 ratio = reverse_chroma_ratio(slice, chroma);
    vec3 outside = sample_reverse_lut(slice, ratio);
    if (valid_rgb(outside))
        return outside;

    // Start near the requested point. Double the retreat along the same
    // tone and hue until we bracket the boundary or reach neutral.
    float upper = 1.0;
    float lower = 0.0;
    vec3 inside = vec3(0.0);
    const float first_step = 1.0 / 32.0; // Five doublings reach zero chroma.
    for (float step_size = first_step; step_size <= 1.0; step_size *= 2.0) {
        lower = 1.0 - step_size;
        inside = sample_reverse_lut(slice, lower * ratio);
        if (valid_rgb(inside))
            break;
        upper = lower;
        outside = inside;
    }
    if (!valid_rgb(inside))
        return vec3(0.0);

    // Refine the intersection on the curved LUT path. A non-finite
    // outer sample cannot define a secant, so bisect that interval.
    float t = finite_rgb(outside) ? boundary_fraction(inside, outside) : 0.5;
    vec3 candidate = sample_reverse_lut(slice, mix(lower, upper, t) * ratio);
    if (valid_rgb(candidate))
        inside = candidate;
    else
        outside = candidate;

    if (!finite_rgb(outside))
        return inside;
    // Remove only round-off below zero at the final intersection.
    return max(mix(inside, outside, boundary_fraction(inside, outside)), 0.0);
}

const float CURVE_MIDPOINT = 0.5;

// Keep the contrast law and the nominal shoulder entrance identical in
// curve construction, chroma compensation and highlight recovery.
float curve_contrast_gain(float weight) {
    return exp2(contrast_bias * weight);
}

float curve_middle_slope() {
    return curve_contrast_gain(1.0);
}

float curve_highlight_knee(float white) {
    return mix(CURVE_MIDPOINT * white, white, highlight_weight);
}

float sample_tone_curve_lut(float x) {
    const int last = CURVE_SIZE - 1;
    float position = sanitize_bounded(x, 0.0, 1.0) * float(last);
    int lower_index = int(floor(position));
    vec2 segment = curve_segments[lower_index];
    return segment.x + fract(position) * (segment.y - segment.x);
}

float curve_local_slope(float x) {
    float position = sanitize_bounded(x, 0.0, 1.0) *
                     float(CURVE_SIZE - 1);
    int lower_index = min(int(floor(position)), CURVE_SIZE - 2);
    int upper_index = lower_index + 1;
    float weight = position - float(lower_index);

    // Estimate the slope from the same FP32 samples as the lightness lookup.
    vec2 segment = curve_segments[lower_index];
    float lower_value = segment.x;
    float upper_value = segment.y;
    float previous_value = lower_index > 0
        ? curve_segments[lower_index - 1].x
        : 2.0 * lower_value - upper_value;
    float next_value = upper_index < CURVE_SIZE - 1
        ? curve_segments[upper_index].y
        : 2.0 * upper_value - lower_value;

    // Derivative of a cubic B-spline reconstruction: blend three secant
    // slopes with nonnegative quadratic weights. The slope estimate is
    // C1 across LUT cells before the final nonnegative clamp.
    // Linear endpoint extrapolation preserves a constant curve slope.
    float left_weight = 0.5 * (1.0 - weight) * (1.0 - weight);
    float right_weight = 0.5 * weight * weight;
    float middle_weight = 1.0 - left_weight - right_weight;
    return max(0.0, float(CURVE_SIZE - 1) * (
        left_weight * (lower_value - previous_value) +
        middle_weight * (upper_value - lower_value) +
        right_weight * (next_value - upper_value)
    ));
}

float chroma_correction_attenuation(float x, float rate, float threshold) {
    // Preserve the identity endpoint; threshold == 1 remains a hard switch.
    if (x >= 1.0) {
        return 1.0;
    }
    if (threshold >= 1.0) {
        return 0.0;
    }

    float norm = clamp(
        (x - threshold) / (1.0 - threshold),
        0.0,
        1.0
    );
    // For threshold < 1, flat endpoint slopes smooth the cutoff and the
    // equal-lightness crossing.
    // Rate accelerates fading; rate == 0 retains the smoothstep baseline.
    float smooth_ratio = norm * norm * (3.0 - 2.0 * norm);
    return pow(smooth_ratio, 1.0 + rate);
}

// Relax towards unity as toe/shoulder compression flattens the curve.
// A flat segment leaves chroma unchanged by the contrast adjustment.
float curve_chroma_gain(float tone) {
    if (contrast_bias == 0.0) return 1.0;
    float weight = smoothstep(0.0, 1.0, curve_local_slope(tone) / curve_middle_slope());
    return curve_contrast_gain(weight);
}

// Adapt the BT.2390/BT.2408 ICtCp chroma ratio to Astra's lightness axis.
// Use the smaller-to-larger lightness ratio for both brightening and
// darkening, smooth its attenuation, and apply the local contrast gain.
// [Report ITU-R BT.2408](https://www.itu.int/pub/R-REP-BT.2408)
//
// For the perceptual meaning of saturation and vividness in Jzazbz, see
// [A Colour Appearance Model based on Jzazbz Colour Space](https://doi.org/10.2352/ISSN.2169-2629.2018.26.96)
// [Colour Image Enhancement using Perceptual Saturation and Vividness](https://doi.org/10.2352/ISSN.2169-2629.2019.27.43)
vec2 correct_chroma(vec2 chroma, float input_tone, float mapped_tone, float contrast_gain) {
    float ratio_min = min(input_tone, mapped_tone) / max(max(input_tone, mapped_tone), 1e-6);
    float ratio_scaled = mix(1.0, ratio_min, chroma_correction_scaling);
    float ratio_safe = max(ratio_scaled, 0.0);
    float attenuation = chroma_correction_attenuation(
        ratio_safe,
        chroma_correction_rate,
        chroma_correction_threshold
    );
    return chroma * contrast_gain * attenuation;
}

// Shoulder width and signal floor are fractions of display white in tone units.
const float DETAIL_SHOULDER_WIDTH = 0.15;
const float DETAIL_SIGNAL_FLOOR = 0.004;
const float DETAIL_FULL_SIGNAL_MULTIPLE = 3.0;
const float DETAIL_RANGE_SCALE = 0.12;

float highlight_detail_weight(float tone, float white) {
    float knee = curve_highlight_knee(white);
    float shoulder = smoothstep(knee, knee + max(DETAIL_SHOULDER_WIDTH * white, 1e-5), tone);
    return detail_recovery * shoulder;
}

float detail_range_width(float tone, float white) {
    return max(DETAIL_RANGE_SCALE * (white + tone), 1e-5);
}

float sample_highlight_band(float tone, float white) {
    // Joint bilinear upsampling. A thin feature without a matching guide
    // sample gets proportionally less correction. Gather order is 01,11,10,00.
    vec2 position = DETAIL_pos * DETAIL_size - 0.5;
    vec2 f = fract(position);
    // Gather at the center of the same four texels used for the weights.
    // On odd frame sizes DETAIL_pos can fall close to a gather boundary.
    vec2 uv = (floor(position) + 1.0) * DETAIL_pt;
    vec4 spatial = vec4(1.0 - f.x, f.x, f.x, 1.0 - f.x) *
                   vec4(f.y, f.y, 1.0 - f.y, 1.0 - f.y);
    vec4 guide = DETAIL_mul * textureGather(DETAIL_raw, uv, 0);
    vec4 band = DETAIL_mul * textureGather(DETAIL_raw, uv, 1);
    vec4 distance = (guide - tone) / detail_range_width(tone, white);
    vec4 range = max(1.0 - distance * distance, 0.0);
    return dot(spatial * range * range, band);
}

float recover_highlight_lightness(float tone, float mapped, float weight, DisplayRange display) {
    float detail = sample_highlight_band(tone, display.white);
    float detail_floor = max(DETAIL_SIGNAL_FLOOR * display.white, 1e-6);
    if (abs(detail) <= detail_floor) {
        return mapped;
    }
    float mapped_base = sample_tone_curve_lut(tone - detail);

    // Compare actual secants on the displayed curve in tone units. Respect a
    // deliberately softened midtone slope and fade out sub-texture variation.
    float mapped_band = sign(detail) * (mapped - mapped_base);
    float target = abs(detail) * min(curve_middle_slope(), 1.0);
    float lost = clamp(target - mapped_band, 0.0, target);
    float signal = smoothstep(detail_floor, DETAIL_FULL_SIGNAL_MULTIPLE * detail_floor, abs(detail));
    float amount = weight * signal * lost;
    // Fade both signs near a display endpoint. The curve can already
    // overshoot nominal white; leave that part of the response untouched.
    float room = max(min(display.white - mapped, mapped - display.black), 0.0);
    return mapped + sign(detail) * amount * room / max(room + amount, 1e-8);
}

vec3 tone_mapping(vec3 tone_color, DisplayRange display) {
    float mapped_tone = sample_tone_curve_lut(tone_color.x);
    if (detail_recovery > 0.0) {
        float weight = highlight_detail_weight(tone_color.x, display.white);
        if (weight > 0.0) {
            mapped_tone = recover_highlight_lightness(tone_color.x, mapped_tone, weight, display);
        }
    }
    vec2 desired_chroma = correct_chroma(
        tone_color.yz, tone_color.x, mapped_tone, curve_chroma_gain(tone_color.x)
    );
    ReverseSlice slice = reverse_slice(mapped_tone, display);
    return recover_gamut_rgb(slice, desired_chroma);
}

vec4 hook() {
    vec4 color = HOOKED_tex(HOOKED_pos);
    vec4 state = display_snapshot;
    DisplayRange display = DisplayRange(state.y, state.z, state.w);
    vec3 exposed_rgb = apply_exposure(color.rgb, state.x);
    vec3 input_color = sample_forward_lut(exposed_rgb);
    color.rgb = tone_mapping(input_color, display);
    return color;
}

//!HOOK OUTPUT
//!BIND HOOKED
//!BIND METERING
//!BIND METERED
//!BIND SCENE_RESPONSE
//!BIND PREVIEW_VECTORSCOPE
//!BIND PREVIEW_HISTOGRAM
//!BIND PREVIEW_METRICS
//!WHEN preview_metering
//!DESC metering (preview, composite overlay)

// Nominal PQ code-distance unit used by metering thresholds.
const float JND = 1.0 / 720.0;

// Quantization scale for PQ12 intensity statistics.
const uint METERING_CODE_BITS = 12u;
const float METERING_CODE_SCALE = float((1u << METERING_CODE_BITS) - 1u);

float to_float(uint x) {
    return float(x) / METERING_CODE_SCALE;
}

// 3x5 bitmap font rendering
const float CHAR_W = 3.0;
const float CHAR_H = 5.0;
const float SPACING = 1.0;
const float MARGIN = 8.0;
const float PAD = 2.0;
const float SCALE = 4.0;
const float LINE_H = CHAR_H + 2.0;
const int METRIC_GROUP_GAP = 2;
const float GAP = 6.0 * SCALE;
const vec4 PREVIEW_PANEL_BACKGROUND = vec4(0.0, 0.0, 0.0, 0.95);
const vec3 PREVIEW_REFERENCE_COLOR = vec3(1.0, 0.78, 0.12);

// Cyan bars show the exposed frame distribution with logarithmic height.
// The yellow curve plots the neutral LUT in PQ, with exposed input on
// the horizontal axis and output on the vertical axis.
const float PREVIEW_HISTOGRAM_EXTENT = float(preview_histogram_curve.length());
const float PREVIEW_HISTOGRAM_BIN_WIDTH =
    PREVIEW_HISTOGRAM_EXTENT / float(preview_histogram_current.length());

// A confirmed shot cut marks the histogram's upper-left corner.
const float PREVIEW_CUT_MARKER_SIZE = 4.0 * SCALE;
const float PREVIEW_CUT_MARKER_INSET = SCALE;

// Normalize density to a fixed 128x128 reference grid.
const uint PREVIEW_VECTORSCOPE_SIZE = 96u;
const float PREVIEW_VECTORSCOPE_DENSITY_REFERENCE_SIZE = 128.0;
const float PREVIEW_VECTORSCOPE_EXTENT = 256.0;
const float VECTORSCOPE_CHROMA_RANGE = 0.36;
const float PREVIEW_VECTORSCOPE_COLOR_SCALE = 65535.0;

const uint MATRIX_ZONE_COLUMNS = 16u;
const uint MATRIX_ZONE_ROWS = 9u;
const uvec2 PREVIEW_MATRIX_SIZE = uvec2(MATRIX_ZONE_COLUMNS, MATRIX_ZONE_ROWS);
const float PREVIEW_MATRIX_DIFFERENCE_RANGE = 144 * JND;
const float METERING_MATRIX_SPATIAL_SCALE = 3.0;
const float PREVIEW_ZONE_WEIGHT_MAX = 1.0 + METERING_MATRIX_SPATIAL_SCALE;
const uint PREVIEW_ENDPOINT_BITS = 16u;
const uint PREVIEW_ENDPOINT_MASK = (1u << PREVIEW_ENDPOINT_BITS) - 1u;

// Layout units are output pixels at a short edge of 1080.
float preview_scale() {
    const float reference_short_edge = 1080.0;
    return min(HOOKED_size.x, HOOKED_size.y) / reference_short_edge;
}

// Positive for an overlap, negative for a gap.
float signed_interval_overlap(float lo_a, float hi_a, float lo_b, float hi_b) {
    return min(hi_a, hi_b) - max(lo_a, lo_b);
}

// Area of one output pixel inside a rectangle centered at the origin.
float rectangle_coverage(vec2 offset_px, vec2 half_extent_px) {
    vec2 lo = offset_px - 0.5;
    vec2 hi = offset_px + 0.5;
    float x = signed_interval_overlap(lo.x, hi.x, -half_extent_px.x, half_extent_px.x);
    float y = signed_interval_overlap(lo.y, hi.y, -half_extent_px.y, half_extent_px.y);
    return max(x, 0.0) * max(y, 0.0);
}

// Filter over one output pixel. Layout-space distances are negative inside.
float edge_coverage(float signed_distance) {
    return clamp(0.5 - signed_distance * preview_scale(), 0.0, 1.0);
}

// A subpixel stroke can cover at most its width in output pixels.
float stroke_coverage(float signed_distance, float width) {
    return min(width * preview_scale(), edge_coverage(signed_distance));
}

// The panel overlays, in the order render_metering_preview composites them.
// Mark raw observations on the analysis map, even in diagnostic-only mode.
// The numeric panel independently reports the values chosen for the output.
vec4 draw_highlights(float value, float pq_span, uvec2 levels, bool show_matrix) {
    const float tolerance = 5.0 * JND;
    float high = to_float(levels.x >> PREVIEW_ENDPOINT_BITS) - tolerance;
    float average = to_float(levels.y);
    float low = to_float(levels.x & PREVIEW_ENDPOINT_MASK) + tolerance;
    if (pq_span == 0.0) {
        vec3 matches = vec3(step(high, value),
                            float(show_matrix && abs(value - average) < tolerance),
                            step(value, low));
        return vec4(matches, 0.75 * max(max(matches.r, matches.g), matches.b));
    }

    // Map each PQ threshold to the fraction of the pixel below it.
    vec4 thresholds = vec4(high, average - tolerance, average + tolerance, low);
    vec4 below = clamp((thresholds - value) / pq_span + 0.5, 0.0, 1.0);
    if (!show_matrix) below.z = below.y;
    vec3 matches = vec3(1.0 - below.x, below.z - below.y, below.w);

    // Count overlapping colors once for opacity. Only the part of AVG in
    // the gap between MIN and MAX adds to their combined coverage.
    float coverage = min(matches.r + matches.b, 1.0) +
                     max(signed_interval_overlap(below.w, below.x, below.y, below.z), 0.0);
    return coverage > 0.0 ? vec4(matches / coverage, 0.75 * coverage) : vec4(0.0);
}

// Stripe zones that contribute zero weight. The caller draws weighted
// zones as outlines, blue below the histogram mean and orange above it.
vec4 draw_excluded_matrix_zone(vec2 position, vec2 offset_px, vec2 cell_size_px) {
    float interior = rectangle_coverage(offset_px, 0.5 * cell_size_px - preview_scale());
    float phase = fract((position.x + position.y) / 16.0);
    // One output pixel perpendicular to the stripe.
    float aa = 1.0 / (11.3137085 * preview_scale());
    float stripe = smoothstep(0.5 - aa, 0.5 + aa, phase) *
                   (1.0 - smoothstep(1.0 - aa, 1.0, phase));
    float stripe_gray = mix(0.04, 1.0, stripe);
    float alpha = mix(0.55, 0.80, interior);
    float gray = mix(0.82 * 0.55, stripe_gray * 0.80, interior) / alpha;
    return vec4(vec3(gray), alpha);
}

uvec4 unpack_margins(uint bits) {
    return uvec4(bits, bits >> 8u, bits >> 16u, bits >> 24u) & 255u;
}

// Each packed margin counts complete matrix zones from its own edge.
uvec4 active_zone_bounds(uint bits) {
    uvec4 margin = unpack_margins(bits);
    return uvec4(margin.x, MATRIX_ZONE_COLUMNS - margin.y,
                 margin.z, MATRIX_ZONE_ROWS - margin.w);
}

vec4 draw_matrix_metering(vec2 position) {
    vec2 matrix_size = vec2(PREVIEW_MATRIX_SIZE);
    vec2 clamped_position = clamp(
        position,
        vec2(0.0),
        vec2(1.0 - 1e-6)
    );
    uvec2 zone = min(
        uvec2(clamped_position * matrix_size),
        PREVIEW_MATRIX_SIZE - uvec2(1u)
    );
    uint index = zone.y * PREVIEW_MATRIX_SIZE.x + zone.x;

    vec2 oriented_size = HOOKED_size.y > HOOKED_size.x ? HOOKED_size.yx : HOOKED_size;
    vec2 cell_position = fract(clamped_position * matrix_size);
    vec2 cell_size_px = oriented_size / matrix_size;
    vec2 offset_px = (cell_position - 0.5) * cell_size_px;

    float zone_weight = metered_zone_preview_weight[index];
    float relative_weight = clamp(
        zone_weight / PREVIEW_ZONE_WEIGHT_MAX,
        0.0,
        1.0
    );
    if (zone_weight <= 0.0) {
        return draw_excluded_matrix_zone(
            clamped_position * oriented_size / preview_scale(),
            offset_px,
            cell_size_px
        );
    }

    // Center the two-layout-unit stroke on a rectangle spanning 30% of the cell.
    vec2 half_extent_px = 0.15 * cell_size_px;
    float half_stroke_px = preview_scale();
    float coverage = rectangle_coverage(offset_px, half_extent_px + half_stroke_px) -
                     rectangle_coverage(offset_px, half_extent_px - half_stroke_px);
    if (coverage <= 0.0) {
        return vec4(0.0);
    }

    float zone_average = metered_zone_average[index];
    float signed_difference = clamp(
        (zone_average - metered_histogram_average) /
        PREVIEW_MATRIX_DIFFERENCE_RANGE,
        -1.0,
        1.0
    );
    vec3 neutral = vec3(0.24);
    vec3 low = vec3(0.05, 0.30, 1.0);
    vec3 high = vec3(1.0, 0.28, 0.04);
    vec3 tint = mix(
        neutral,
        signed_difference < 0.0 ? low : high,
        abs(signed_difference)
    );
    float opacity = 0.95 * mix(0.40, 0.72, relative_weight);
    return vec4(tint, opacity * coverage);
}

float grid_line_coverage(float distance) {
    const float width = 0.6;
    return stroke_coverage(distance - 0.5 * width, width);
}

vec4 preview_plot_base(vec3 tint) {
    return any(greaterThan(tint, vec3(0.0)))
        ? vec4(tint, 1.0)
        : PREVIEW_PANEL_BACKGROUND;
}

bool outside_panel_bounds(vec2 position, vec2 lower_bound, vec2 upper_bound) {
    return any(lessThan(position, lower_bound)) ||
           any(greaterThan(position, upper_bound));
}

struct PlotPixel {
    vec2 lo;
    vec2 hi;
    float coverage;
    float padding_alpha;
};

// Clip the output pixel to the plot in layout coordinates. The uncovered
// part can contain panel padding and transparent space outside the panel.
bool preview_plot_pixel(
    vec2 px,
    vec2 origin,
    float extent,
    out vec2 local,
    out PlotPixel pixel,
    out vec4 colour
) {
    float scale = preview_scale();
    float half_pixel = 0.5 / scale;
    float padding = PAD * SCALE;
    local = px - origin;
    if (outside_panel_bounds(local, vec2(-padding - half_pixel),
                             vec2(extent + padding + half_pixel))) {
        colour = vec4(0.0);
        return false;
    }

    pixel.lo = max(local - half_pixel, 0.0);
    pixel.hi = min(local + half_pixel, extent);
    vec2 span = clamp((pixel.hi - pixel.lo) * scale, 0.0, 1.0);
    pixel.coverage = span.x * span.y;
    float panel = rectangle_coverage((local - 0.5 * extent) * scale,
                                     vec2((0.5 * extent + padding) * scale));
    pixel.padding_alpha = max(panel - pixel.coverage, 0.0) * PREVIEW_PANEL_BACKGROUND.a;
    colour = vec4(PREVIEW_PANEL_BACKGROUND.rgb, pixel.padding_alpha);
    return pixel.coverage > 0.0;
}

vec4 preview_chart_color(PlotPixel pixel, vec4 premultiplied_plot) {
    vec4 layer = premultiplied_plot * pixel.coverage +
                 vec4(PREVIEW_PANEL_BACKGROUND.rgb, 1.0) * pixel.padding_alpha;
    return vec4(layer.rgb / layer.a, layer.a);
}

// Paint the histogram's upper-left corner while the current frame is a
// confirmed shot cut.
bool preview_cut_marker(vec2 local) {
    return scene_hard_cut > 0u &&
           all(greaterThanEqual(
               local,
               vec2(PREVIEW_CUT_MARKER_INSET)
           )) &&
           all(lessThan(
               local,
               vec2(PREVIEW_CUT_MARKER_INSET + PREVIEW_CUT_MARKER_SIZE)
           ));
}

float preview_curve_coverage(float column, float row, float plot_span) {
    const float half_width = 1.0;
    float reach = half_width + 0.5 / preview_scale();
    uint first = uint(max(floor(column - reach), 0.0));
    uint last = uint(min(ceil(column + reach), plot_span));
    float y = preview_histogram_curve[first] * plot_span;
    float distance_sq = reach * reach;
    for (uint i = first; i < last; i++) {
        float next_y = preview_histogram_curve[i + 1u] * plot_span;
        vec2 segment = vec2(1.0, next_y - y);
        vec2 offset = vec2(column - float(i), row - y);
        float along = clamp(dot(offset, segment) / dot(segment, segment), 0.0, 1.0);
        vec2 delta = offset - along * segment;
        distance_sq = min(distance_sq, dot(delta, delta));
        y = next_y;
    }
    return stroke_coverage(sqrt(distance_sq) - half_width, 2.0 * half_width);
}

// Integrate the bars over the part of the output pixel inside the plot.
float histogram_bars_coverage(vec2 lo, vec2 hi) {
    uint first = uint(lo.x / PREVIEW_HISTOGRAM_BIN_WIDTH);
    uint end = uint(ceil(hi.x / PREVIEW_HISTOGRAM_BIN_WIDTH));
    float area = 0.0;
    for (uint bin = first; bin < end; bin++) {
        float height = preview_histogram_current[bin];
        if (height <= 0.0) continue;
        // Levels run between the first and last row centers. A full bar
        // includes the half row above the first center.
        float top = height >= 1.0 ? 0.0 :
                    0.5 + (1.0 - height) * (PREVIEW_HISTOGRAM_EXTENT - 1.0);
        float dy = max(hi.y - max(lo.y, top), 0.0);
        float left = float(bin) * PREVIEW_HISTOGRAM_BIN_WIDTH;
        float dx = signed_interval_overlap(lo.x, hi.x, left, left + PREVIEW_HISTOGRAM_BIN_WIDTH);
        area += dx * dy;
    }
    vec2 size = hi - lo;
    return clamp(area / (size.x * size.y), 0.0, 1.0);
}

vec4 draw_histogram(vec2 px) {
    vec2 origin = vec2(MARGIN * SCALE);
    vec2 local;
    PlotPixel pixel;
    vec4 colour;

    if (!preview_plot_pixel(
        px,
        origin,
        PREVIEW_HISTOGRAM_EXTENT,
        local,
        pixel,
        colour
    )) {
        return colour;
    }

    float plot_span = PREVIEW_HISTOGRAM_EXTENT - 1.0;
    // Curve samples sit at column centers; retain subpixel positions between them.
    vec2 plot = clamp(local - 0.5, 0.0, plot_span);
    float grid_spacing = plot_span * 0.25;
    float grid_distance = abs(plot.y - round(plot.y / grid_spacing) * grid_spacing);
    vec4 base = mix(PREVIEW_PANEL_BACKGROUND, vec4(vec3(0.10), 1.0),
                    grid_line_coverage(grid_distance));

    float bars = histogram_bars_coverage(pixel.lo, pixel.hi);
    base = mix(base, vec4(0.12, 0.72, 0.92, 1.0), bars);

    float diagonal_distance = abs(plot_span - plot.y - plot.x) * inversesqrt(2.0);
    base = mix(base, vec4(vec3(0.48), 1.0), grid_line_coverage(diagonal_distance));

    if (preview_cut_marker(local)) {
        return preview_chart_color(pixel, vec4(1.0, 0.0, 0.0, 1.0));
    }

    float coverage = preview_curve_coverage(plot.x, plot_span - plot.y, plot_span);
    return preview_chart_color(pixel, mix(base, vec4(PREVIEW_REFERENCE_COLOR, 1.0), coverage));
}

// ITU-R BT.2525-0 HLG reference for Fitzpatrick skin types 1-4. Saturation
// is C / C_{max}, where C_{max} is the largest Jzazbz chroma of the Rec. 2020
// primaries at the 1000-nit HLG nominal peak. The report's H-K-independent
// a/b coordinates match this vectorscope even when J compensation is active.
// [Report ITU-R BT.2525-0: A method of skin tone analysis for programme production](https://www.itu.int/pub/R-REP-BT.2525-2023)
const vec2 BT2525_SKIN_HUE_RANGE = vec2(35.4, 70.6);
const vec2 BT2525_SKIN_SATURATION_RANGE = vec2(0.085, 0.281);
const float BT2525_HLG_MAX_PRIMARY_CHROMA = 0.34074623;

float cross_2d(vec2 a, vec2 b) {
    return a.x * b.y - a.y * b.x;
}

// Profiles without a calibrated reference can omit the overlay.
bool profile_skin_reference(out vec2 hue_range, out vec2 radius_range) {
    hue_range = radians(BT2525_SKIN_HUE_RANGE);
    radius_range = BT2525_SKIN_SATURATION_RANGE *
                   BT2525_HLG_MAX_PRIMARY_CHROMA /
                   VECTORSCOPE_CHROMA_RANGE;
    return true;
}

void skin_tone_coverage(vec2 plane, float pixel_size, out float fill, out float dash) {
    vec2 hue_range, radius_range;
    if (!profile_skin_reference(hue_range, radius_range)) {
        fill = 0.0;
        dash = 0.0;
        return;
    }
    vec2 low_hue = vec2(cos(hue_range.x), sin(hue_range.x));
    vec2 high_hue = vec2(cos(hue_range.y), sin(hue_range.y));
    float radius = length(plane);
    float hue_inset = min(cross_2d(low_hue, plane), cross_2d(plane, high_hue));
    float radius_inset = min(radius - radius_range.x, radius_range.y - radius);
    fill = edge_coverage(-min(hue_inset, radius_inset) / pixel_size);

    // Four pixels on, four off. Filter both the sides and the ends of each dash.
    float center_hue = 0.5 * (hue_range.x + hue_range.y);
    vec2 direction = vec2(cos(center_hue), sin(center_hue));
    vec2 point = plane / pixel_size;
    float along = dot(point, direction);
    float across = abs(cross_2d(direction, point));
    float ray_length = 1.0 / pixel_size;
    float last_dash = ceil(ray_length / 8.0) - 1.0;
    float start = 8.0 * clamp(floor((along + 2.0) / 8.0), 0.0, last_dash);
    float end = min(start + 4.0, ray_length);
    const float dash_width = 1.0;
    float dash_edge = max(max(start - along, along - end), across - 0.5 * dash_width);
    dash = stroke_coverage(dash_edge, dash_width);
}

vec3 vectorscope_bin_trace(uvec4 bin_values) {
    float count = float(bin_values.x);
    // Scale counts by the squared grid-size ratio to compensate for bin
    // area relative to the 128x128 reference.
    float resolution_scale = float(PREVIEW_VECTORSCOPE_SIZE) /
                             PREVIEW_VECTORSCOPE_DENSITY_REFERENCE_SIZE;
    float normalized_count = count * resolution_scale * resolution_scale;
    float density = clamp(
        log2(1.0 + normalized_count) / 8.0,
        0.0,
        1.0
    );
    vec3 color_sum = vec3(bin_values.yzw);
    vec3 average_color = color_sum / max(
        count * PREVIEW_VECTORSCOPE_COLOR_SCALE,
        1.0
    );
    float color_peak = max(
        max(average_color.r, average_color.g),
        average_color.b
    );
    vec3 trace_color = color_peak > 1e-4
        ? average_color / color_peak
        : vec3(1.0);
    return trace_color * sqrt(density);
}

// Keep the layer premultiplied while averaging neighboring density bins.
vec4 vectorscope_layer(vec3 trace, float fill, float grid, float dash) {
    vec4 layer = mix(preview_plot_base(trace),
                     vec4(max(trace, vec3(0.10, 0.04, 0.01)), 1.0), fill);
    layer = mix(layer, vec4(max(trace, vec3(0.10)), 1.0), grid);
    return mix(layer, vec4(max(trace, PREVIEW_REFERENCE_COLOR), 1.0), dash);
}

vec4 filtered_vectorscope_layer(PlotPixel pixel, float fill, float grid, float dash) {
    const float bins_per_unit = float(PREVIEW_VECTORSCOPE_SIZE) / PREVIEW_VECTORSCOPE_EXTENT;
    vec2 lo = pixel.lo * bins_per_unit;
    vec2 hi = pixel.hi * bins_per_unit;
    uvec2 first = uvec2(floor(lo));
    uvec2 end = uvec2(ceil(hi));
    vec4 empty = vectorscope_layer(vec3(0.0), fill, grid, dash);
    vec4 sum = vec4(0.0);
    for (uint y = first.y; y < end.y; y++) {
        float height = signed_interval_overlap(lo.y, hi.y, float(y), float(y + 1u));
        for (uint x = first.x; x < end.x; x++) {
            uvec4 bin_values = preview_vectorscope_bins[y * PREVIEW_VECTORSCOPE_SIZE + x];
            if (bin_values.x == 0u) continue;
            float width = signed_interval_overlap(lo.x, hi.x, float(x), float(x + 1u));
            vec3 trace = vectorscope_bin_trace(bin_values);
            sum += width * height * (vectorscope_layer(trace, fill, grid, dash) - empty);
        }
    }
    vec2 size = hi - lo;
    return empty + sum / (size.x * size.y);
}

vec4 draw_vectorscope(vec2 px) {
    vec2 origin = vec2(
        MARGIN * SCALE,
        MARGIN * SCALE + PREVIEW_HISTOGRAM_EXTENT + GAP
    );
    vec2 local;
    PlotPixel pixel;
    vec4 colour;

    if (!preview_plot_pixel(
        px,
        origin,
        PREVIEW_VECTORSCOPE_EXTENT,
        local,
        pixel,
        colour
    )) {
        return colour;
    }

    vec2 unit = local / PREVIEW_VECTORSCOPE_EXTENT;

    vec2 plane = vec2(2.0 * unit.x - 1.0, 1.0 - 2.0 * unit.y);
    float radius = length(plane);
    float pixel_size = 2.0 / PREVIEW_VECTORSCOPE_EXTENT;
    float axis_distance = min(abs(plane.x), abs(plane.y));
    float ring_distance = min(abs(radius - 0.5), abs(radius - 1.0));

    float grid = grid_line_coverage(min(axis_distance, ring_distance) / pixel_size);
    float fill, dash;
    skin_tone_coverage(plane, pixel_size, fill, dash);

    return preview_chart_color(pixel, filtered_vectorscope_layer(pixel, fill, grid, dash));
}

const int PREVIEW_METRICS_CHARACTERS =
    preview_metrics_glyphs.length() / preview_metrics_colors.length();
const float PREVIEW_METRICS_WIDTH = float(PREVIEW_METRICS_CHARACTERS) *
                                    (CHAR_W + SPACING) - SPACING;

// The three panels share a left edge. Include plot filtering support before
// skipping the panel code and its buffer reads across the rest of the frame.
bool in_preview_strip(float x) {
    float charts = max(PREVIEW_HISTOGRAM_EXTENT, PREVIEW_VECTORSCOPE_EXTENT);
    float width = max(charts, PREVIEW_METRICS_WIDTH * SCALE);
    float padding = PAD * SCALE + 0.5 / preview_scale();
    float local = x - MARGIN * SCALE;
    return local >= -padding && local <= width + padding;
}

// Integrate premultiplied text color and coverage in font coordinates.
vec4 metrics_text_coverage(vec2 position, ivec2 breaks, int text_height) {
    const int advance = int(CHAR_W + SPACING);
    const int stride = int(LINE_H);
    float pixel_size = 1.0 / (SCALE * preview_scale());
    vec2 lo = position - 0.5 * pixel_size;
    vec2 hi = position + 0.5 * pixel_size;
    ivec2 first = max(ivec2(floor(lo)), ivec2(0));
    ivec2 end = ivec2(ceil(hi));
    vec4 ink = vec4(0.0);
    int row_end = min(end.x, PREVIEW_METRICS_CHARACTERS * advance);
    for (int y = first.y; y < min(end.y, text_height); y++) {
        // Collapse each extra gap onto the empty last cell of the prior line.
        int line_y = y;
        line_y -= clamp(line_y - breaks.x * stride + 1, 0, METRIC_GROUP_GAP);
        line_y -= clamp(line_y - breaks.y * stride + 1, 0, METRIC_GROUP_GAP);
        int glyph_y = line_y % stride;
        if (glyph_y >= int(CHAR_H)) continue;
        int row = line_y / stride;
        float height = signed_interval_overlap(lo.y, hi.y, float(y), float(y + 1));
        for (int x = first.x; x < row_end; x++) {
            int glyph_x = x % advance;
            if (glyph_x >= int(CHAR_W)) continue;
            int column = x / advance;
            uint glyph = preview_metrics_glyphs[row * PREVIEW_METRICS_CHARACTERS + column];
            uint bit = uint(glyph_y * int(CHAR_W) + glyph_x);
            if ((glyph & (1u << bit)) != 0u) {
                float width = signed_interval_overlap(lo.x, hi.x, float(x), float(x + 1));
                vec4 colors = preview_metrics_colors[row];
                vec3 color = column < 3 ? colors.rgb : colors.www;
                ink += vec4(color, 1.0) * (width * height);
            }
        }
    }
    return clamp(ink / (pixel_size * pixel_size), 0.0, 1.0);
}

vec4 draw_metrics_panel(vec2 px, float layout_height) {
    int row_count = int(preview_metrics_count);
    ivec2 breaks = ivec2(preview_metrics_breaks);
    int gaps = int(breaks.x < row_count) + int(breaks.y < row_count);
    int height = (row_count - 1) * int(LINE_H) + int(CHAR_H) + gaps * METRIC_GROUP_GAP;
    vec2 size = vec2(PREVIEW_METRICS_WIDTH, float(height)) * SCALE;
    vec2 o0 = vec2(MARGIN * SCALE, layout_height - MARGIN * SCALE - size.y);
    vec2 panel_min = o0 - vec2(PAD * SCALE);
    vec2 panel_max = o0 + size + vec2(PAD * SCALE);

    if (outside_panel_bounds(px, panel_min, panel_max)) {
        return vec4(0.0);
    }

    vec4 ink = metrics_text_coverage((px - o0) / SCALE, breaks, height);
    vec4 layer = ink + PREVIEW_PANEL_BACKGROUND * (1.0 - ink.a);
    return vec4(layer.rgb / layer.a, layer.a);
}

vec3 composite_preview_layer(vec3 color, vec4 layer) {
    return mix(color, layer.rgb, layer.a);
}

vec2 preview_metering_position(vec2 position) {
    // Map the current output position back into the landscape analysis map.
    // The caller must provide HOOKED_pos: METERING_pos is already local to
    // the bound landscape texture and is not a portrait output coordinate.
    return HOOKED_size.y > HOOKED_size.x
        ? vec2(1.0 - position.y, position.x)
        : position;
}

vec4 render_metering_preview() {
    vec4 color = HOOKED_tex(HOOKED_pos);
    vec2 layout_size = HOOKED_size / preview_scale();
    vec2 px = HOOKED_pos * layout_size;
    vec2 mp = preview_metering_position(HOOKED_pos);
    // Evaluate the screen-space derivative before clipping the highlight mask.
    float value = METERING_tex(mp).x;
    float pq_span = fwidth(value);
    uvec4 mask = preview_highlight_inputs;
    bool show_matrix = mask.w != 0u;
    vec4 bounds = vec4(active_zone_bounds(mask.z));
    vec2 matrix_position = mp * vec2(PREVIEW_MATRIX_SIZE);
    bool inside = all(greaterThanEqual(matrix_position, bounds.xz)) &&
                  all(lessThan(matrix_position, bounds.yw));
    if (inside) {
        vec4 highlights = draw_highlights(value, pq_span, mask.xy, show_matrix);
        color.rgb = composite_preview_layer(color.rgb, highlights);
    }
    if (show_matrix) {
        color.rgb = composite_preview_layer(color.rgb, draw_matrix_metering(mp));
    }
    if (in_preview_strip(px.x)) {
        color.rgb = composite_preview_layer(color.rgb, draw_histogram(px));
        color.rgb = composite_preview_layer(color.rgb, draw_vectorscope(px));
        color.rgb = composite_preview_layer(color.rgb, draw_metrics_panel(px, layout_size.y));
    }

    return color;
}

vec4 hook() { return render_metering_preview(); }
