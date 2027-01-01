package app.gyrolet.mpvrx.domain.color

/**
 * Coordinates comma-separated `key=value` entries in mpv's `glsl-shader-opts`
 * option so independent shader pipelines (e.g. `hdr-toys` and
 * `perceptual_saturation.glsl`) can update or clear their own parameters
 * without overwriting one another.
 */
object MpvShaderOptions {
  const val SHADER_KEY_PREFIX = "perceptual_saturation/"
  const val KEY_AMOUNT = "${SHADER_KEY_PREFIX}psat_amount"
  const val KEY_TRC = "${SHADER_KEY_PREFIX}psat_trc"
  const val KEY_PRIM = "${SHADER_KEY_PREFIX}psat_prim"

  private val HDR_MANAGED_KEYS =
    setOf(
      "auto_exposure_limit_positive",
      "contrast_ratio",
      "reference_white",
    )

  private val PERCEPTUAL_KEYS =
    setOf(
      KEY_AMOUNT,
      KEY_TRC,
      KEY_PRIM,
      "psat_amount",
      "psat_trc",
      "psat_prim",
    )

  fun parse(raw: String?): LinkedHashMap<String, String> {
    val result = LinkedHashMap<String, String>()
    if (raw.isNullOrBlank()) return result
    raw.split(',').forEach { token ->
      val trimmed = token.trim()
      if (trimmed.isEmpty()) return@forEach
      val eqIndex = trimmed.indexOf('=')
      if (eqIndex <= 0) return@forEach
      val key = trimmed.substring(0, eqIndex).trim()
      val value = trimmed.substring(eqIndex + 1).trim()
      if (key.isNotEmpty()) {
        result[key] = value
      }
    }
    return result
  }

  fun format(entries: Map<String, String>): String = entries.entries.joinToString(",") { (k, v) -> "$k=$v" }

  fun replaceHdrOptions(
    currentRaw: String?,
    hdrRaw: String,
  ): String {
    val merged = parse(currentRaw)
    HDR_MANAGED_KEYS.forEach { merged.remove(it) }
    merged.putAll(parse(hdrRaw))
    return format(merged)
  }

  fun replacePerceptualOptions(
    currentRaw: String?,
    perceptualEntries: Map<String, String>,
  ): String {
    val merged = parse(currentRaw)
    PERCEPTUAL_KEYS.forEach { merged.remove(it) }
    merged.putAll(perceptualEntries)
    return format(merged)
  }
}
