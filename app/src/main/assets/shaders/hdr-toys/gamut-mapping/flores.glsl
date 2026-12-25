// Flores | Default linear BT.2020 -> linear BT.709 | mpv OUTPUT
// Select the input and output profiles independently with flores_source
// and flores_target. Match the transfer functions separately.
// P3-DCI uses cinema white (0.314, 0.351). No gamma decoding is applied.
// Two-step CAT16 via equal energy E, Smet & Ma (2020), Eq. 10,
// doi:10.1002/col.22457. Keep reference_white fixed across conversions.
// It sets the luminance of E and the common D65 viewing white.
// Source and target white specify cd/m^2 at linear RGB = 1. Leave both
// at 0 after Astra to inherit reference_white. These are not HDR peaks.
// Endpoint D overrides flores_adaptation. Negative values inherit,
// then select automatic D with L_A = 0.2 times each endpoint white.
// Set D = 0 on both sides to preserve absolute XYZ before gamut fitting
// or D = 1 to match whites. Different conditions can tint neutral inputs.
// Use after linearization and tone mapping, before the display transfer function.
// Negative inputs clamp to zero. Superwhite channels roll off toward white.
// Output RGB is bounded to [0, 1]. Alpha passes through unchanged.
//
// ZCAM with average surround and a 20% background. Set reference_white
// to the luminance of RGB white in cd/m^2 (default 203), matching the tone mapper.
// Safdar et al. (2021), doi:10.1364/OE.413659.
// The working coordinates apply CAM16-UCS scaling to this model's J, M and h.
// Li et al. (2017), Appendix B, Eq. A3, doi:10.1002/col.22131.
//
// Soft RGB knees protect the gamut interior. Damped Gauss-Newton updates
// reduce perceptual error with extra weight on lightness and hue.
// Highly saturated colours, especially reds, may lose some chroma.
//
// Requires compute shaders, storage buffers and a floating-point LUT.
// Pass 1 derives both RGB transforms from the xy table and writes the
// shared buffer. Pass 2 solves all six updates on a shaped 64^3 grid
// and stores corrections before the RGB knees in the LUT.
// Pass 3 reads the RGB axes once per 16x8 workgroup. Each pixel
// blends two bilinear samples and reapplies its own RGB knees.
// Interpolation trades some accuracy for lower per-pixel cost.

//!PARAM flores_source
//!DESC Linear source RGB profile (0 = bt2020, 1 = bt709, 2 = p3-d65, 3 = p3-dci)
//!TYPE DEFINE
//!MINIMUM 0
//!MAXIMUM 3
0

//!PARAM flores_target
//!DESC Linear target RGB profile (0 = bt2020, 1 = bt709, 2 = p3-d65, 3 = p3-dci)
//!TYPE DEFINE
//!MINIMUM 0
//!MAXIMUM 3
1

//!PARAM flores_adaptation
//!DESC CAT16 degree (-1 auto, 0 none, 1 full)
//!TYPE float
//!MINIMUM -1.0
//!MAXIMUM 1.0
-1.0

//!PARAM flores_source_white
//!DESC Source white luminance in cd/m2 (0 inherits reference_white)
//!TYPE float
//!MINIMUM 0.0
//!MAXIMUM 10000.0
0.0

//!PARAM flores_source_adaptation
//!DESC Source CAT16 D (-1 inherits flores_adaptation)
//!TYPE float
//!MINIMUM -1.0
//!MAXIMUM 1.0
-1.0

//!PARAM flores_source_surround
//!DESC Source automatic CAT16 surround F (0.8 dark, 0.9 dim, 1 average)
//!TYPE float
//!MINIMUM 0.0
//!MAXIMUM 1.0
1.0

//!PARAM flores_target_white
//!DESC Target white luminance in cd/m2 (0 inherits reference_white)
//!TYPE float
//!MINIMUM 0.0
//!MAXIMUM 10000.0
0.0

//!PARAM flores_target_adaptation
//!DESC Target CAT16 D (-1 inherits flores_adaptation)
//!TYPE float
//!MINIMUM -1.0
//!MAXIMUM 1.0
-1.0

//!PARAM flores_target_surround
//!DESC Target automatic CAT16 surround F (0.8 dark, 0.9 dim, 1 average)
//!TYPE float
//!MINIMUM 0.0
//!MAXIMUM 1.0
1.0

//!PARAM reference_white
//!DESC Luminance of reference white in cd/m2 (shared with Astra)
//!TYPE float
//!MINIMUM 1.0
//!MAXIMUM 1000.0
203.0

//!BUFFER FLORES_TRANSFORM
//!VAR mat3 flores_rgb_axes
//!VAR mat3 flores_source_xyz
//!VAR mat3 flores_target_xyz
//!VAR vec3 flores_white_xyz
//!VAR float flores_input_scale
//!STORAGE

//!HOOK OUTPUT
//!BIND FLORES_TRANSFORM
//!SAVE FLORES_SETUP
//!WIDTH 1
//!HEIGHT 1
//!COMPUTE 1 1
//!DESC gamut mapping (flores, matrix generation)

const vec3 D65 = vec3(0.950455927052, 1.000000000000, 1.089057750760); // xy (0.3127, 0.329)
const vec3 DCI = vec3(0.894586894587, 1.000000000000, 0.954415954416); // xy (0.314, 0.351)
struct RGBProfile { vec2 r; vec2 g; vec2 b; vec3 white; };
const RGBProfile PROFILES[4] = RGBProfile[4](
    // 0 = bt2020
    RGBProfile(vec2(0.708, 0.292), vec2(0.17, 0.797), vec2(0.131, 0.046), D65),
    // 1 = bt709
    RGBProfile(vec2(0.64, 0.33), vec2(0.3, 0.6), vec2(0.15, 0.06), D65),
    // 2 = p3-d65
    RGBProfile(vec2(0.68, 0.32), vec2(0.265, 0.69), vec2(0.15, 0.06), D65),
    // 3 = p3-dci
    RGBProfile(vec2(0.68, 0.32), vec2(0.265, 0.69), vec2(0.15, 0.06), DCI)
);

const mat3 M16 = mat3(
     0.401288000000, -0.250268000000, -0.002079000000,
     0.650173000000,  1.204414000000,  0.048952000000,
    -0.051461000000,  0.045854000000,  0.953127000000
);

// Li et al. (2017), Appendix A, Step 0. Each endpoint estimates its
// adapting luminance from its own reference white. A manual degree
// overrides the shared setting, which defaults to automatic adaptation.
float adaptation_degree(float luminance, float surround, float setting) {
    float la = 0.2 * luminance;
    return setting < 0.0
        ? surround * (1.0 - exp(-(la + 42.0) / 92.0) / 3.6)
        : setting;
}

// Smet & Ma (2020), Eq. 10. For a unit-Y white W, rho = Yw / Y_E,
// the gain applied to relative RGB in M16 coordinates is
//     (1-D)*rho + D/(M16*W) = scale * (1-weight + weight/(M16*W)).
// Factor out the achromatic scale so the knees and LUT use target
// headroom even when the two reference luminances differ.
struct Adaptation {
    float scale;
    float weight;
};

Adaptation adaptation(float white, float surround, float setting) {
    float y = white > 0.0 ? white : reference_white;
    float d = adaptation_degree(y, surround, setting < 0.0 ? flores_adaptation : setting);
    if (y == reference_white || d == 1.0)
        return Adaptation(1.0, d);
    float scale = (1.0 - d) * (y / reference_white) + d;
    return Adaptation(scale, d / scale);
}

vec3 gains_to_e(vec3 white, float weight) {
    return (1.0 - weight) + weight / (M16 * white);
}

// Express the ratio of the two normalized gains as a change from
// identity, retaining precision for close whites and similar weights.
mat3 cat16(vec3 src, vec3 dst, float a, float b) {
    if (a == b && (a == 0.0 || all(equal(src, dst))))
        return mat3(1.0);
    vec3 inv_dst = 1.0 / (M16 * dst);
    vec3 delta = a * (1.0 / (M16 * src) - inv_dst) + (a - b) * (inv_dst - 1.0);
    vec3 k = delta / gains_to_e(dst, b);
    return mat3(1.0) + inverse(M16) * mat3(k * M16[0], k * M16[1], k * M16[2]);
}

// Difference of the two adapted unit whites in the common XYZ frame.
// Evaluate the small difference directly to preserve the neutral axis.
vec3 adapted_white_delta(vec3 src, vec3 dst, float a, float b, vec3 work_gain) {
    vec3 offset = (1.0 - a) * (M16 * (src - dst)) + (a - b) * (1.0 - M16 * dst);
    return inverse(M16) * (offset / work_gain);
}

// Each primary is a direction in XYZ. Solve the three scale factors
// together so that equal RGB maps to the profile white with relative Y = 1.
// Use column vectors here to keep the primary chromaticities visible.
vec3 primary_xyz(vec2 xy) {
    return vec3(xy, 1.0 - (xy.x + xy.y));
}

mat3 rgb_to_xyz(RGBProfile p) {
    mat3 axes = mat3(primary_xyz(p.r), primary_xyz(p.g), primary_xyz(p.b));
    vec3 scale = inverse(axes) * p.white;
    return mat3(axes[0] * scale.x, axes[1] * scale.y, axes[2] * scale.z);
}

// Both endpoints use the same D65 viewing frame for ZCAM. Its inverse
// leg cancels when composing the linear RGB conversion.
mat3 workspace_matrix(RGBProfile p, float weight, float work_d) {
    return cat16(p.white, D65, weight, work_d) * rgb_to_xyz(p);
}

void prepare_transform() {
    RGBProfile input_profile = PROFILES[flores_source];
    RGBProfile output_profile = PROFILES[flores_target];
    Adaptation a = adaptation(flores_source_white, flores_source_surround, flores_source_adaptation);
    Adaptation b = adaptation(flores_target_white, flores_target_surround, flores_target_adaptation);
    float work_d = adaptation_degree(reference_white, 1.0, flores_adaptation);
    mat3 src = workspace_matrix(input_profile, a.weight, work_d);
    mat3 dst = workspace_matrix(output_profile, b.weight, work_d);

    // The mapping domain is source RGB multiplied by a.scale / b.scale.
    // Both matrices therefore carry the remaining b.scale. The solver
    // uses row vectors and absolute XYZ with Y in cd/m^2.
    flores_input_scale = a.scale / b.scale;
    float luminance = reference_white * b.scale;
    flores_white_xyz = reference_white * D65;
    flores_source_xyz = luminance * transpose(src);
    flores_target_xyz = luminance * transpose(dst);

    // Store the normalized transform in the basis (R-G, B-G, G).
    mat3 from_xyz = inverse(dst);
    // Identical adaptation cancels. Use the native matrices directly
    // to retain the original constant-folded D65 conversion exactly.
    mat3 m;
    if (a.weight == b.weight && all(equal(input_profile.white, output_profile.white)))
        m = inverse(rgb_to_xyz(output_profile)) * rgb_to_xyz(input_profile);
    else
        m = from_xyz * src;
    vec3 delta = adapted_white_delta(input_profile.white, output_profile.white,
                                     a.weight, b.weight, gains_to_e(D65, work_d));
    vec3 gray = 1.0 + from_xyz * delta;
    flores_rgb_axes = mat3(m[0], m[2], gray);
}

void hook() { prepare_transform(); }

//!HOOK OUTPUT
//!BIND FLORES_TRANSFORM
//!SAVE FLORES_LUT
//!WIDTH 512
//!HEIGHT 512
//!COMPONENTS 4
//!COMPUTE 16 8
//!DESC gamut mapping (flores, lut generation)

// Apply the two differences and the actual image of unit gray.
// Even identical profiles can have different viewing conditions.
vec3 convert_rgb(vec3 source, mat3 axes) {
    if (flores_source == flores_target && all(equal(axes[2], vec3(1.0))))
        return source;
    vec2 d = source.rb - source.g;
    return source.g * axes[2] + (d.x * axes[0] + d.y * axes[1]);
}

// Signed distance beyond a knee of width w. The slope at the join is one.
vec3 shoulder(vec3 t, vec3 w) {
    return t * w * inversesqrt(max(w * w + t * t, vec3(1e-20)));
}

// Partial adaptation can push even a pure gray outside the target cube.
// Keep the soft fit on that axis. Fade in the hue correction as the
// input's distance from gray grows relative to the white-point shift.
float correction_weight(vec3 source, vec3 gray) {
    vec3 shift = gray - 1.0;
    float bias2 = dot(shift, shift);
    if (bias2 == 0.0)
        return 1.0;
    vec3 delta = source - source.gbr;
    float chroma2 = dot(delta, delta) / 3.0;
    float level = dot(source, vec3(1.0 / 3.0));
    return chroma2 / max(chroma2 + level * level * bias2, 1e-20);
}

// On a shifted gray axis only the upper knee can be active. Subtract
// the remaining gap from 1 last. Rounding 1 - high before adding back
// the shoulder can make a rising ramp toggle between adjacent fp16 codes.
vec3 fit_gray(vec3 raw, float high) {
    vec3 t = (raw - 1.0) + high;
    vec3 gap = high - shoulder(t, vec3(high));
    return mix(raw, 1.0 - gap, greaterThan(t, vec3(0.0)));
}

const mat3 XYZ_TO_XYZP = mat3(
     1.150000000000,  0.000000000000, -0.150000000000,
     0.340000000000,  0.660000000000,  0.000000000000,
     0.000000000000,  0.000000000000,  1.000000000000
);

const mat3 XYZP_TO_LMS = mat3(
     0.414789720000,  0.579999000000,  0.014648000000,
    -0.201510000000,  1.120649000000,  0.053100800000,
    -0.016600800000,  0.264800000000,  0.668479900000
);

// Interface between the appearance model and the working space.
// All derivatives are with respect to absolute D65 XYZ (Y in cd/m^2).
struct Appearance {
    float j;       // lightness / 100
    float m;       // colourfulness
    vec2 axis;     // (cos h, sin h)
    vec3 dj;
    vec3 dm;
    vec3 dh;       // radians
    vec3 hueNormal; // unnormalized local hue-plane normal, finite near neutral
};

// Safdar et al. (2021), section 4. Both the stimulus and the viewing
// white enter as absolute D65 XYZ. Equations 4 and 5 are linear.
const mat3 XYZ_TO_LMS = XYZ_TO_XYZP * XYZP_TO_LMS;
const vec3 AZ = vec3(3.524, -4.066708, 0.542708);
const vec3 BZ = vec3(0.199076, 1.096799, -1.295875);
const vec2 ECC = vec2(0.01678927854, -0.99985905013); // cos(h + 89.038°)
const float N = 2610.0 / 16384.0;
const float P = 1.7 * 2523.0 / 32.0;
const float C1 = 3424.0 / 4096.0;
const float C2 = 2413.0 / 128.0;
const float C3 = 2392.0 / 128.0;
const float IZ_OFFSET = 3.703522621019e-11;
// Average surround Fs = 0.69, background 20%, adapting field 0.2 * white.
const float ALPHA_J = 1.215926360123;

struct View {
    float lms_floor;
    float izw;
    float scale;
};

// The PQ-like ratio is nearly one. Raising a rounded ratio to P amplifies
// its error and produces false hue changes. Evaluate its log via atanh:
// ratio = 1 - z, log(1 - z) = -2 atanh(z / (2 - z)). Here z <= 1-C1.
vec3 cone_response(vec3 lms, out vec3 slope) {
    vec3 u = pow(lms * 1e-4, vec3(N));
    vec3 den = 1.0 + C3 * u;
    vec3 z = (1.0 - C1) * (1.0 - u) / den;
    vec3 t = z / (2.0 - z);
    vec3 q = t * t;
    vec3 log_ratio = -2.0 * t * (1.0 + q * (1.0/3.0 + q * (1.0/5.0 + q / 7.0)));
    vec3 r = exp(P * log_ratio);
    slope = (P * N * (C2 - C1 * C3)) * r * u / (lms * den * (C1 + C2 * u));
    return r;
}

View model_view(vec3 white_xyz) {
    vec3 unused;
    float izw = cone_response(white_xyz * XYZ_TO_LMS, unused).g - IZ_OFFSET;
    float la = 0.2 * white_xyz.y;
    float fl = 0.171 * pow(la, 1.0 / 3.0) * (1.0 - exp((-48.0 / 9.0) * la));
    float scale = 100.0 * pow(fl, 0.2) / (pow(0.2, 0.05) * pow(izw, 0.78));
    return View(1e-11 * white_xyz.y, izw, scale);
}

float lightness(float response, View view) {
    return pow(max(response - IZ_OFFSET, 1e-13) / view.izw, ALPHA_J);
}

vec2 opponent(vec3 r) {
    return vec2(dot(AZ, r), dot(BZ, r));
}

float eccentricity(vec2 axis) {
    return 1.015 + dot(ECC, axis);
}

const float RADIUS_POWER = 0.74;
const float ECC_POWER = 0.068;

Appearance appearance(vec3 xyz, View view) {
    vec3 slope;
    vec3 r = cone_response(max(xyz * XYZ_TO_LMS, vec3(view.lms_floor)), slope);
    float iz = max(r.g - IZ_OFFSET, 1e-13);
    float j = lightness(r.g, view);
    vec3 dj = (ALPHA_J * j * slope.g / iz) * XYZ_TO_LMS[1];

    vec2 ab = opponent(r);
    float radius = max(length(ab), 1e-9);
    vec2 v = ab / radius;
    vec2 t = vec2(-v.y, v.x);
    float e = eccentricity(v);
    float m = view.scale * pow(radius, RADIUS_POWER) * pow(e, ECC_POWER);

    // Differentiate both the opponent radius and the hue-dependent eccentricity.
    vec3 da = XYZ_TO_LMS * (AZ * slope);
    vec3 db = XYZ_TO_LMS * (BZ * slope);
    vec3 dr = v.x * da + v.y * db;
    vec3 normal = t.x * da + t.y * db;
    vec3 dh = normal / radius;
    vec3 dm = m * (RADIUS_POWER * dr / radius + (ECC_POWER * dot(ECC, t) / e) * dh);
    return Appearance(j, m, v, dj, dm, dh, normal);
}

// Return (lightness, a, b). Each matrix column is one coordinate gradient.
// Use a unit hue vector and its tangent to avoid a seam at the angle wrap.
vec3 cartesian(Appearance p, float light, float radius, vec3 dl, vec3 dr, out mat3 grad) {
    vec2 v = p.axis;
    grad = mat3(dl, v.x * dr - v.y * radius * p.dh, v.y * dr + v.x * radius * p.dh);
    return vec3(light, radius * v);
}

// Li et al., CAM16-UCS A3 applied to the supplied J, M, h correlates.
float project_lightness(float j) {
    return 170.0 * j / (1.0 + 0.7 * j);
}

float project_colourfulness(float m) {
    return log(1.0 + 0.0228 * m) / 0.0228;
}

vec3 project(Appearance p, out mat3 grad) {
    float den = 1.0 + 0.7 * p.j;
    float light = project_lightness(p.j);
    float radius = project_colourfulness(p.m);
    return cartesian(p, light, radius, (170.0 / (den * den)) * p.dj,
                     p.dm / (1.0 + 0.0228 * p.m), grad);
}

// Evaluate absolute D65 XYZ (Y in cd/m^2). Each gradient column is the
// derivative of one working coordinate with respect to X, Y and Z.
vec3 evaluate_xyz(vec3 xyz, View view, out mat3 grad) {
    return project(appearance(xyz, view), grad);
}

// RGB adapter. The viewing white is independent of both sets of primaries.
View make_view() {
    return model_view(flores_white_xyz);
}

// The desired appearance comes directly from the prepared source.
// It is independent of the output primaries and any RGB excursions.
vec3 source_coordinates(vec3 source, View view) {
    mat3 unused;
    return evaluate_xyz(source * flores_source_xyz, view, unused);
}

// Pull each XYZ gradient back to the linear target RGB used by the solver.
// With row vectors, gradient columns transform by left multiplication.
vec3 evaluate_target(vec3 rgb, View view, out mat3 grad) {
    mat3 xyz_grad;
    vec3 xyz = rgb * flores_target_xyz;
    vec3 value = evaluate_xyz(xyz, view, xyz_grad);
    grad = flores_target_xyz * xyz_grad;
    return value;
}

void local_axes(vec3 rgb, View view, out vec3 light, out vec3 hue) {
    mat3 basis = flores_target_xyz;
    Appearance p = appearance(rgb * basis, view);
    light = normalize(basis * p.dj);
    hue = basis * p.hueNormal;
}

const float LOW_BASE = 0.015;
const float LOW_GROWTH = 0.012;
const float GREEN_SCALE = 0.50;
const float HIGH_WIDTH = 0.032;
const float WHITE_RADIUS = 0.12;
const float WHITE_ROLLOFF = 7.0;
const float WHITE_FADE = 0.04;
const float J_WEIGHT = 1.15;
const float HUE_WEIGHT = 1.60;
const float REGULARIZATION = 0.08;
const float RELAXATION = 0.65;
const int ITERATIONS = 6;

vec3 fit(vec3 rgb, vec3 low, float high) {
    vec3 core = clamp(rgb, low, vec3(1.0 - high));
    vec3 t = rgb - core;
    vec3 w = mix(low, vec3(high), greaterThan(t, vec3(0.0)));
    return core + shoulder(t, w);
}

vec3 initial_fit(vec3 raw, float d, float room, out vec3 low, out float high) {
    low = d * (LOW_BASE + LOW_GROWTH * d) * vec3(1.0, GREEN_SCALE, 1.0);
    high = HIGH_WIDTH * room * max(3.0 - room * room, 0.0);
    return fit(raw, low, high);
}

vec3 solve(vec3 target, View view, vec3 raw, vec3 low, float high, vec3 first, vec3 gray) {
    vec3 y = first;
    mat3 grad;
    vec2 tangent = vec2(-target.z, target.y) / max(length(target.yz), 1e-9);

    // Damped diagonal Gauss-Newton. In addition to squared distance,
    // weight the lightness and hue-tangential residuals. Anchor the RGB
    // proposal to the source to retain separation beyond the first knee.
    for (int i = 0; i < ITERATIONS; ++i) {
        vec3 error = target - evaluate_target(y, view, grad);
        vec3 hue = tangent.x * grad[1] + tangent.y * grad[2];
        vec3 force = J_WEIGHT * error.x * grad[0] + error.y * grad[1] + error.z * grad[2]
                   + (HUE_WEIGHT - 1.0) * dot(tangent, error.yz) * hue;
        vec3 diag = J_WEIGHT * grad[0] * grad[0] + grad[1] * grad[1] + grad[2] * grad[2]
                  + (HUE_WEIGHT - 1.0) * hue * hue;
        float anchor = REGULARIZATION * dot(diag, vec3(1.0 / 3.0));
        vec3 proposal = y + (force + anchor * (raw - y)) / (diag + anchor);
        y = mix(y, fit(proposal, low, high), RELAXATION);
    }

    // Keep the solver independent of the gray-axis correction. When the
    // adapted whites coincide there is no extra appearance evaluation.
    if (all(equal(gray, vec3(1.0))))
        return y;

    // The first fit can cross the neutral axis. Reduce the correction
    // when its chromatic error dominates either radius. Limit the penalty
    // by the gray shift so it vanishes for matched viewing conditions.
    vec2 actual = evaluate_target(first, view, grad).yz;
    vec2 error = target.yz - actual;
    vec3 shift = gray - 1.0;
    float limit = dot(shift, shift) * target.x * target.x;
    float penalty = min(limit, 2.0 * dot(error, error));
    float r2 = min(dot(actual, actual), dot(target.yz, target.yz));
    float weight = r2 / max(r2 + penalty, 1e-20);
    return mix(first, y, weight);
}

const int GRID = 64;
const int TILES = 8;
const float GRID_WHITE = 46.0;
// A slice spans red and green. Consecutive slices advance blue.
// In the unit cube, divide RGB and the stored displacement by the
// square root of peak RGB. This keeps shadow colours well sampled.
float peak_rgb(vec3 v) {
    return max(v.r, max(v.g, v.b));
}

// The grid has a node at white. Two quadratics meet with equal slope
// at JOIN and reach white with slope WHITE_SLOPE. Above white a rational
// extension concentrates nodes near white while covering 1 + sqrt(2),
// the maximum prepared channel when the other two are black.
const float JOIN = 0.625;
const float WHITE_SLOPE = 0.4;
const float EXTENSION = 0.625;
const float HEADROOM = 1.42;
const float KNOT = JOIN * (1.0 - 0.5 * WHITE_SLOPE * (1.0 - JOIN));
const float TOE = KNOT / (JOIN * JOIN);
const float SHOULDER = (1.0 - KNOT - WHITE_SLOPE * (1.0 - JOIN))
                     / ((1.0 - JOIN) * (1.0 - JOIN));
const float SPAN = float(GRID - 1) / GRID_WHITE - 1.0;
const float ABOVE = (HEADROOM / (1.0 + EXTENSION * HEADROOM)
                   - WHITE_SLOPE * SPAN) / (SPAN * SPAN);

// Undo the last RGB shoulder before interpolating. Its inverse is
// t*w/sqrt(w^2 - t^2) around the same knee. Cap the inverse gain
// in case a saturated value rounds to the endpoint.
vec3 undo_fit(vec3 y, vec3 low, float high) {
    vec3 core = clamp(y, low, vec3(1.0 - high));
    vec3 t = y - core;
    vec3 w = mix(low, vec3(high), greaterThan(t, vec3(0.0)));
    vec3 denom = max(w * w - t * t, max(1e-6 * w * w, vec3(1e-24)));
    return core + t * w * inversesqrt(denom);
}

// At a sampled node, fitting raw + correction recovers the six-step
// solution. Keep the protected interval and white-tip fade per pixel.
vec3 correction(vec3 source) {
    vec3 raw = convert_rgb(source, flores_rgb_axes);
    float room = length(max(1.0 - source, 0.0));
    vec3 low;
    float high;
    vec3 first = initial_fit(raw, length(source), room, low, high);
    if (all(equal(first, raw)))
        return vec3(0.0);

    View view = make_view();
    vec3 target = source_coordinates(source, view);
    vec3 y = solve(target, view, raw, low, high, first, flores_rgb_axes[2]);
    return undo_fit(y, low, high) - raw;
}

vec3 from_grid(vec3 q) {
    vec3 d = q - 1.0;
    vec3 c = mix(vec3(-SHOULDER), vec3(ABOVE), greaterThan(d, vec3(0.0)));
    vec3 x = mix(TOE * q * q, 1.0 + d * (WHITE_SLOPE + c * d),
                 greaterThan(q, vec3(JOIN)));
    vec3 excess = max(x - 1.0, 0.0);
    return min(x, 1.0) + excess / (1.0 - EXTENSION * excess);
}

vec3 grid_entry(ivec3 node) {
    vec3 q = vec3(node) / GRID_WHITE;
    // The superwhite shoulder limits each excess to the remaining room.
    // If even the lower corner of the adjacent cells exceeds that bound,
    // this node cannot contribute to any prepared pixel.
    vec3 lower = from_grid(max(q - 1.0 / GRID_WHITE, 0.0));
    vec3 gap = max(1.0 - lower, 0.0);
    float excess = peak_rgb(lower) - 1.0;
    if (excess > 0.0 && excess * excess > dot(gap, gap))
        return vec3(0.0);

    vec3 x = from_grid(q);
    float scale = min(peak_rgb(x), 1.0);
    return correction(x * scale) / max(scale, 1e-10);
}

void hook() {
    ivec2 pos = ivec2(gl_GlobalInvocationID.xy);
    ivec3 node = ivec3(pos % GRID, (pos.y / GRID) * TILES + pos.x / GRID);
    if (pos.x < GRID * TILES && node.z < GRID)
        imageStore(out_image, pos, vec4(grid_entry(node), 1.0));
}

//!HOOK OUTPUT
//!BIND HOOKED
//!BIND FLORES_TRANSFORM
//!BIND FLORES_LUT
//!COMPUTE 16 8
//!DESC gamut mapping (flores)

// Apply the two differences and the actual image of unit gray.
// Even identical profiles can have different viewing conditions.
vec3 convert_rgb(vec3 source, mat3 axes) {
    if (flores_source == flores_target && all(equal(axes[2], vec3(1.0))))
        return source;
    vec2 d = source.rb - source.g;
    return source.g * axes[2] + (d.x * axes[0] + d.y * axes[1]);
}

// Signed distance beyond a knee of width w. The slope at the join is one.
vec3 shoulder(vec3 t, vec3 w) {
    return t * w * inversesqrt(max(w * w + t * t, vec3(1e-20)));
}

// Partial adaptation can push even a pure gray outside the target cube.
// Keep the soft fit on that axis. Fade in the hue correction as the
// input's distance from gray grows relative to the white-point shift.
float correction_weight(vec3 source, vec3 gray) {
    vec3 shift = gray - 1.0;
    float bias2 = dot(shift, shift);
    if (bias2 == 0.0)
        return 1.0;
    vec3 delta = source - source.gbr;
    float chroma2 = dot(delta, delta) / 3.0;
    float level = dot(source, vec3(1.0 / 3.0));
    return chroma2 / max(chroma2 + level * level * bias2, 1e-20);
}

// On a shifted gray axis only the upper knee can be active. Subtract
// the remaining gap from 1 last. Rounding 1 - high before adding back
// the shoulder can make a rising ramp toggle between adjacent fp16 codes.
vec3 fit_gray(vec3 raw, float high) {
    vec3 t = (raw - 1.0) + high;
    vec3 gap = high - shoulder(t, vec3(high));
    return mix(raw, 1.0 - gap, greaterThan(t, vec3(0.0)));
}

const float LOW_BASE = 0.015;
const float LOW_GROWTH = 0.012;
const float GREEN_SCALE = 0.50;
const float HIGH_WIDTH = 0.032;
const float WHITE_RADIUS = 0.12;
const float WHITE_ROLLOFF = 7.0;
const float WHITE_FADE = 0.04;
const float J_WEIGHT = 1.15;
const float HUE_WEIGHT = 1.60;
const float REGULARIZATION = 0.08;
const float RELAXATION = 0.65;
const int ITERATIONS = 6;

vec3 fit(vec3 rgb, vec3 low, float high) {
    vec3 core = clamp(rgb, low, vec3(1.0 - high));
    vec3 t = rgb - core;
    vec3 w = mix(low, vec3(high), greaterThan(t, vec3(0.0)));
    return core + shoulder(t, w);
}

vec3 initial_fit(vec3 raw, float d, float room, out vec3 low, out float high) {
    low = d * (LOW_BASE + LOW_GROWTH * d) * vec3(1.0, GREEN_SCALE, 1.0);
    high = HIGH_WIDTH * room * max(3.0 - room * room, 0.0);
    return fit(raw, low, high);
}

const int GRID = 64;
const int TILES = 8;
const float GRID_WHITE = 46.0;
// A slice spans red and green. Consecutive slices advance blue.
// In the unit cube, divide RGB and the stored displacement by the
// square root of peak RGB. This keeps shadow colours well sampled.
float peak_rgb(vec3 v) {
    return max(v.r, max(v.g, v.b));
}

// The grid has a node at white. Two quadratics meet with equal slope
// at JOIN and reach white with slope WHITE_SLOPE. Above white a rational
// extension concentrates nodes near white while covering 1 + sqrt(2),
// the maximum prepared channel when the other two are black.
const float JOIN = 0.625;
const float WHITE_SLOPE = 0.4;
const float EXTENSION = 0.625;
const float HEADROOM = 1.42;
const float KNOT = JOIN * (1.0 - 0.5 * WHITE_SLOPE * (1.0 - JOIN));
const float TOE = KNOT / (JOIN * JOIN);
const float SHOULDER = (1.0 - KNOT - WHITE_SLOPE * (1.0 - JOIN))
                     / ((1.0 - JOIN) * (1.0 - JOIN));
const float SPAN = float(GRID - 1) / GRID_WHITE - 1.0;
const float ABOVE = (HEADROOM / (1.0 + EXTENSION * HEADROOM)
                   - WHITE_SLOPE * SPAN) / (SPAN * SPAN);

// Bilinear filtering remains within one blue slice. Blend adjacent slices
// explicitly, including at tile row boundaries.
vec3 slice_at(vec2 rg, int b) {
    vec2 origin = float(GRID) * vec2(b % TILES, b / TILES);
    vec2 uv = (origin + rg + 0.5) * FLORES_LUT_pt;
    return textureLod(FLORES_LUT_raw, uv, 0.0).rgb;
}

// Invert the three grid segments. The rationalized quadratic root
// avoids cancellation at white. The grid also covers superwhite inputs.
vec3 to_grid(vec3 x) {
    vec3 d = x - 1.0;
    d /= 1.0 + EXTENSION * max(d, 0.0);
    vec3 c = mix(vec3(-SHOULDER), vec3(ABOVE), greaterThan(d, vec3(0.0)));
    vec3 upper = 1.0 + 2.0 * d / (sqrt(WHITE_SLOPE * WHITE_SLOPE + 4.0 * c * d)
                                + WHITE_SLOPE);
    vec3 q = mix(sqrt(x / TOE), upper, greaterThan(x, vec3(KNOT)));
    return min(q * GRID_WHITE, float(GRID - 1));
}

vec3 iterate(vec3 source, vec3 raw, vec3 low, float high, vec3 first) {
    float scale = sqrt(min(peak_rgb(source), 1.0));
    vec3 p = to_grid(source / max(scale, 1e-10));
    int b = min(int(p.z), GRID - 2);
    vec3 delta = scale * mix(slice_at(p.xy, b), slice_at(p.xy, b + 1), p.z - float(b));

    // Bound the correction by four times the initial displacement so it
    // vanishes continuously at the protected interval. Reapply the knees
    // here to keep their shape independent of the grid resolution.
    vec3 move = raw - first;
    delta *= sqrt(min(1.0, 16.0 * dot(move, move) / max(dot(delta, delta), 1e-20)));
    return fit(raw + delta, low, high);
}

vec3 prepare_source(vec3 source, out float room) {
    room = length(max(1.0 - source, 0.0));
    if (room == 0.0)
        return vec3(1.0);
    vec3 excess = shoulder(max(source - 1.0, 0.0), vec3(room));
    source = min(source, 1.0) + excess;

    // Roll superwhites toward white along a single ray. Only the part of
    // the radius above white drives this contraction. Scale the remaining
    // headroom with it so the knee follows the contracted source.
    float e2 = dot(excess, excess);
    if (e2 > 0.0) {
        float r2 = room * room;
        float radius2 = WHITE_RADIUS * WHITE_RADIUS;
        float fraction = e2 / (r2 + e2);
        float scale = inversesqrt(1.0 + WHITE_ROLLOFF * fraction * radius2 / (r2 + radius2));
        source += (1.0 - source) * (1.0 - scale);
        room *= scale;
    }
    return source;
}

vec3 map_gamut(vec3 source, vec3 raw, float room, vec3 gray) {
    vec3 low;
    float high;
    vec3 first = initial_fit(raw, length(source), room, low, high);
    if (all(equal(first, raw)))
        return raw;

    float weight = correction_weight(source, gray);
    if (weight == 0.0)
        return fit_gray(raw, high);

    vec3 y = iterate(source, raw, low, high, first);
    // Smoothly suppress ill-conditioned hue corrections at the white tip.
    float fade = room * room / (room * room + WHITE_FADE * WHITE_FADE);
    return mix(first, y, fade * weight);
}

// The mapping policy owns superwhite handling and knees in source RGB.
// Keep the unbounded target alongside the prepared source for the mapper.
vec4 map_pixel(vec4 pixel, mat3 axes, float input_scale) {
    float room;
    // Convert exposure before rolling off superwhites. A value above
    // source white can still be inside the target display range.
    vec3 source = prepare_source(max(pixel.rgb, 0.0) * input_scale, room);
    vec3 raw = convert_rgb(source, axes);
    pixel.rgb = clamp(map_gamut(source, raw, room, axes[2]), 0.0, 1.0);
    return pixel;
}

// Fetch the shared transform once per group. Even the lanes outside a
// partial edge tile must reach the barrier before any lane uses the data.
shared mat3 rgb_axes;
shared float input_scale;

void hook() {
    if (gl_LocalInvocationIndex == 0u) {
        rgb_axes = flores_rgb_axes;
        input_scale = flores_input_scale;
    }
    barrier();

    ivec2 pos = ivec2(gl_GlobalInvocationID.xy);
    if (all(lessThan(pos, imageSize(out_image))))
        imageStore(out_image, pos, map_pixel(HOOKED_tex(HOOKED_pos), rgb_axes, input_scale));
}
