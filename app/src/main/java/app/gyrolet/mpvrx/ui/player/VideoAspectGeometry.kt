/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */

package app.gyrolet.mpvrx.ui.player

import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt

internal data class VideoDimensions(
  val width: Double,
  val height: Double,
)

/** Geometry shared by playback aspect modes and both Ambient implementations. */
internal object VideoAspectGeometry {
  private val cropDimensionsRegex = Regex("""^(\d+)x(\d+)""")

  /**
   * Returns the post-crop display aspect used by both Glow and YouTube Ambient.
   *
   * `video-params/aspect` describes the uncropped source, so it cannot size the YouTube Ambient
   * surface once `video-crop` trims the frame. Deriving the aspect from the effective
   * dimensions keeps both Ambient styles on the same geometry path.
   */
  fun currentEffectiveDisplayAspect(
    fallbackWidth: Double = 1920.0,
    fallbackHeight: Double = 1080.0,
  ): Double? {
    val source = currentSourceDimensions() ?: VideoDimensions(fallbackWidth, fallbackHeight)
    val override =
      PlaybackSession
        .getPropertyDouble("video-aspect-override")
        ?.takeIf { it.isFinite() && it > 0.0 }
    val par =
      if (override != null) {
        override * source.height / source.width
      } else {
        PlaybackSession.getPropertyDouble("video-out-params/par")
          ?: PlaybackSession.getPropertyDouble("video-params/par") ?: 1.0
      }
    return effectiveDisplayAspect(
      dimensions = currentCropDimensions() ?: source,
      pixelAspectRatio = par,
      rotationDegrees =
        PlaybackSession.getPropertyInt("video-out-params/rotate")
          ?: PlaybackSession.getPropertyInt("video-params/rotate") ?: 0,
    )
  }

  internal fun effectiveDisplayAspect(
    dimensions: VideoDimensions,
    pixelAspectRatio: Double,
    rotationDegrees: Int,
  ): Double? {
    if (!dimensions.width.isFinite() ||
      !dimensions.height.isFinite() ||
      dimensions.width <= 0.0 ||
      dimensions.height <= 0.0
    ) {
      return null
    }
    val par = pixelAspectRatio.takeIf { it.isFinite() && it > 0.0 } ?: 1.0
    val unrotated = dimensions.width * par / dimensions.height
    val normalizedRotation = ((rotationDegrees % 360) + 360) % 360
    return if (normalizedRotation == 90 || normalizedRotation == 270) 1.0 / unrotated else unrotated
  }

  /**
   * Converts a desired post-crop display ratio to mpv's full-source aspect override.
   *
   * mpv applies `video-crop` to the source rectangle before anamorphic/aspect stretching. Therefore
   * passing the viewport ratio directly makes a cropped image too wide or too tall. Compensating
   * for the crop keeps the final visible rectangle at the requested viewport ratio.
   */
  fun stretchAspectOverride(viewportRatio: Double): Double {
    if (!viewportRatio.isFinite() || viewportRatio <= 0.0) return viewportRatio
    val source = currentSourceDimensions() ?: return viewportRatio
    val crop = currentCropDimensions() ?: return viewportRatio
    val widthFraction = crop.width / source.width
    val heightFraction = crop.height / source.height
    if (widthFraction <= 0.0 || heightFraction <= 0.0) return viewportRatio
    return viewportRatio * heightFraction / widthFraction
  }

  private fun currentSourceDimensions(): VideoDimensions? {
    val width =
      (
        PlaybackSession.getPropertyInt("video-out-params/w")
          ?: PlaybackSession.getPropertyInt("video-params/w") ?: 0
      ).toDouble()
    val height =
      (
        PlaybackSession.getPropertyInt("video-out-params/h")
          ?: PlaybackSession.getPropertyInt("video-params/h") ?: 0
      ).toDouble()
    return VideoDimensions(width, height).takeIf { it.width > 0.0 && it.height > 0.0 }
  }

  private fun currentCropDimensions(): VideoDimensions? {
    val match =
      PlaybackSession
        .getPropertyString("video-crop")
        ?.let(cropDimensionsRegex::find)
        ?: return null
    val width = match.groupValues[1].toDoubleOrNull() ?: return null
    val height = match.groupValues[2].toDoubleOrNull() ?: return null
    return VideoDimensions(width, height).takeIf { it.width > 0.0 && it.height > 0.0 }
  }
}

// Dynamic crop by Nikitendo, Mpv-infinity PR #238 (ea76c343), adapted for mpvRx with permission.
// https://github.com/ZHINFINITY/Mpv-infinity/pull/238

/** Width of the picture within an mpv Fit surface, using its display aspect including SAR. */
internal fun fittedVideoWidth(
  width: Int,
  height: Int,
  displayAspect: Double,
): Int {
  if (width <= 0 || height <= 0 || displayAspect <= 0.0 || !displayAspect.isFinite()) return 0
  return (height * displayAspect).roundToInt().coerceIn(1, width)
}

/**
 * Worker-side measurement of a small copy of the decoder surface. Null means "unknown",
 * whereas inset = 0 requires positive evidence at BOTH outside edges of the picture.
 * Only these measurements cross to the UI thread; never retain the video pixels.
 */
internal class LetterboxDetector {
  companion object {
    const val WIDTH = 80
    const val HEIGHT = 256
    private const val OUTER_QUARTERS = 0xf00f // Four of the 16 sections on each side.
  }

  data class Evidence(
    val inset: Int,
    val strong: Boolean,
    val clearEdges: Boolean = strong,
  )

  private val sections = IntArray(HEIGHT)
  private val faint = IntArray(HEIGHT)
  private val lit = IntArray(HEIGHT)
  private val left = IntArray(HEIGHT)
  private val right = IntArray(HEIGHT)
  private val bright = IntArray(HEIGHT)

  private fun luminance(c: Int): Int = 54 * (c shr 16 and 255) + 183 * (c shr 8 and 255) + 19 * (c and 255)

  fun measure(argb: IntArray): Evidence? {
    for (row in 0 until HEIGHT) {
      var count = 0
      var l = 0
      var r = 0
      var highlights = 0
      for (x in 0 until WIDTH) {
        val y = luminance(argb[row * WIDTH + x])
        if (y >= 11 * 256) {
          count++
          if (x < 20) l++
          if (x >= 60) r++
        }
        if (y >= 28 * 256) highlights++
      }
      lit[row] = count
      left[row] = l
      right[row] = r
      bright[row] = highlights
    }

    val top = edge(0, 1)
    var bottom = edge(HEIGHT - 1, -1)
    if (top < 0 || bottom < 0) return null
    // mpv can composite subtitles into the bottom bar. Accept a sparse overlay
    // only when the mirrored boundary is distinct and the picture starts there.
    if (bottom < top - 2 && sparseCaptionAboveBoundary(top)) bottom = top
    if (abs(top - bottom) > 2) return null
    val upper = boundaryStrength(top, 1)
    val lower = boundaryStrength(HEIGHT - 1 - bottom, -1)
    if (min(upper, lower) == 0) return null

    val inset = min(top, bottom).takeIf { it >= 3 } ?: 0
    var total = 0
    var broad = 0
    var highlights = 0
    var l = 0
    var r = 0
    // Each bit represents an outer quarter of the picture in one of four
    // horizontal bands. Small centered logos and pools of light cannot fill these.
    var wings = 0
    val visible = HEIGHT - 2 * inset
    for (i in 0 until 32) {
      val row = inset + visible * (2 * i + 1) / 64
      total += lit[row]
      highlights += bright[row]
      l += left[row]
      r += right[row]
      if (lit[row] >= 20) broad++
      if (left[row] >= 5) wings = wings or (1 shl (i / 8))
      if (right[row] >= 5) wings = wings or (16 shl (i / 8))
    }
    if (broad < 18 || total < 800 || highlights < 96 || min(l, r) < 100 ||
      Integer.bitCount(wings) < 6
    ) {
      return null
    }
    val clear = min(upper, lower) == 2
    return Evidence(inset, clear && broad >= 24 && highlights >= 256, clear)
  }

  // Only for Native Direct. If standard checks fail, distinguish a dark
  // picture from flat bars using spatial support within the same bitmap.
  fun measureDirect(argb: IntArray): Evidence? {
    measure(argb)?.let { standard ->
      val inset = standard.inset
      if (inset == 0) return standard
      // Bright side lights can pass the standard checks. Inspect only the
      // middle half at the proposed boundaries, without a second full scan.
      return standard.takeIf {
        hasMiddleDetail(argb, inset, 1) || hasMiddleDetail(argb, HEIGHT - 1 - inset, -1)
      }
    }
    for (row in 0 until HEIGHT) {
      var mask = 0
      var count = 0
      var l = 0
      var r = 0
      for (x in 0 until WIDTH) {
        val y = luminance(argb[row * WIDTH + x])
        if (y < 5 * 256) continue
        count++
        mask = mask or (1 shl (x / 5))
        if (x < 20) l++
        if (x >= 60) r++
      }
      faint[row] = count
      sections[row] = mask
      left[row] = l
      right[row] = r
    }
    val top = dimEdge(0, 1)
    if (top < 0) return null
    val bottom = dimEdge(HEIGHT - 1, -1)
    if (bottom < 0 || abs(top - bottom) > 2) return null
    val edge = min(top, bottom)
    // Tiny, weak borders can be encoding noise. Never learn them as a new format.
    if (edge in 3..7) return null
    val inset = if (edge < 3) 0 else edge
    val upperMask = dimSections(inset, 1)
    val lowerMask = dimSections(HEIGHT - 1 - inset, -1)
    // Side lights alone can end at matching rows in a full-frame night shot.
    // Require sustained detail in the middle half at either proposed bar.
    if (inset > 0 && ((upperMask or lowerMask) and OUTER_QUARTERS.inv()) == 0) return null
    val upper = Integer.bitCount(upperMask)
    val lower = Integer.bitCount(lowerMask)
    if (min(upper, lower) < 3 || maxOf(upper, lower) < 5) return null
    // A non-black pedestal can fill the faint mask even in the bars.
    // Require detail above the normal threshold at both outside edges.
    if (inset == 0 && (
        min(upper, lower) < 5 ||
          !fullEdge(0, 1) || !fullEdge(HEIGHT - 1, -1)
      )
    ) {
      return null
    }
    var broad = 0
    var detail = 0
    var highlights = 0
    var l = 0
    var r = 0
    // Use every row so periodic details cannot fall between probes.
    val visible = HEIGHT - 2 * inset
    var occupied = 0
    for (band in 0 until 4) {
      var rowsLeft = 0
      var rowsRight = 0
      val start = inset + visible * band / 4
      val end = inset + visible * (band + 1) / 4
      for (row in start until end) {
        if (faint[row] >= 12) broad++
        if (left[row] >= 3) rowsLeft++
        if (right[row] >= 3) rowsRight++
        l += left[row]
        r += right[row]
        detail += lit[row]
        highlights += bright[row]
      }
      if (rowsLeft * 4 >= end - start) occupied++
      if (rowsRight * 4 >= end - start) occupied++
    }
    if (occupied < 6 || min(l, r) * 4 < 9 * visible || broad * 16 < 9 * visible ||
      detail < 10 * visible || highlights < 2 * visible
    ) {
      return null
    }
    return Evidence(inset, strong = false, clearEdges = inset == 0)
  }

  private fun dimEdge(
    start: Int,
    step: Int,
  ): Int {
    var stray = 0
    for (i in 0 until 72) {
      val y = start + step * i
      if (faint[y] >= 3 && faint[y + step] >= 2 && faint[y + 2 * step] >= 2) return i
      stray += faint[y]
      if (stray > 6 + i / 2 || lit[y] > 4) return -1
    }
    return -1
  }

  private fun hasMiddleDetail(
    argb: IntArray,
    start: Int,
    step: Int,
  ): Boolean {
    for (i in 0 until 10) {
      val row = start + i * step
      var mask = 0
      for (x in 20 until 60) {
        if (luminance(argb[row * WIDTH + x]) >= 11 * 256) mask = mask or (1 shl (x / 5))
      }
      sections[row] = mask
    }
    return supportedSections(start, step) != 0
  }

  private fun dimSections(
    start: Int,
    step: Int,
  ): Int {
    var normal = 0
    for (i in 0 until 10) normal += lit[start + i * step]
    if (normal < 6) return 0
    val supported = supportedSections(start, step)
    return if ((supported and OUTER_QUARTERS) == 0) 0 else supported
  }

  // Six of ten adjacent rows must contain detail in the same section.
  private fun supportedSections(
    start: Int,
    step: Int,
  ): Int {
    var supported = 0
    for (section in 0 until 16) {
      val bit = 1 shl section
      var rows = 0
      for (i in 0 until 10) if ((sections[start + i * step] and bit) != 0) rows++
      if (rows >= 6) supported = supported or bit
    }
    return supported
  }

  private fun fullEdge(
    start: Int,
    step: Int,
  ): Boolean {
    var content = 0
    for (i in 0 until 10) content += lit[start + i * step]
    return content >= 36
  }

  private fun sparseCaptionAboveBoundary(inset: Int): Boolean {
    if (inset < 10) return false
    var rows = 0
    var pixels = 0
    for (i in 0 until inset - 1) {
      val row = HEIGHT - 1 - i
      if (lit[row] >= 4) {
        if (i >= inset - 3 || (left[row] >= 10 && right[row] >= 10)) return false
        rows++
        pixels += lit[row]
      }
    }
    return rows <= 16 && pixels <= WIDTH * inset / 5 &&
      boundaryStrength(HEIGHT - 1 - inset, -1) == 2
  }

  private fun edge(
    start: Int,
    direction: Int,
  ): Int {
    for (i in 0 until 72) {
      val row = start + i * direction
      if (lit[row] >= 4 || bright[row] >= 2) return i
    }
    return -1
  }

  // Require sustained content on both sides just inside the boundary. Lifted
  // black levels, isolated stars and a subtitle in a bar do not prove expansion.
  private fun boundaryStrength(
    start: Int,
    direction: Int,
  ): Int {
    var total = 0
    var highlights = 0
    var l = 0
    var r = 0
    for (i in 1..4) {
      val row = start + i * direction
      total += lit[row]
      highlights += bright[row]
      l += left[row]
      r += right[row]
    }
    return when {
      total >= 156 && min(l, r) >= 16 && highlights >= 40 -> 2
      total >= 90 && min(l, r) >= 8 && highlights >= 8 -> 1
      else -> 0
    }
  }
}

/** Main-thread state for a single video. Store source insets, independent of screen size. */
internal class LetterboxTracker(
  private val directNative: Boolean = false,
) {
  private val known = IntArray(4)
  private var active = 0
  private var candidate = 0
  private var count = 0
  private var justSwitched = false
  private var unknownReads = 0

  fun reset() {
    known.fill(0)
    active = 0
    interrupt()
  }

  fun interrupt() {
    unknownReads = 0
    count = 0
    justSwitched = false
  }

  fun observe(
    sample: LetterboxDetector.Evidence?,
    failed: Boolean = false,
  ) {
    if (sample == null) {
      count = 0
      // Only successful reads can age the reversal guard in the dark.
      if (directNative && !failed && justSwitched) {
        unknownReads++
        if (unknownReads >= 3) justSwitched = false
      }
      return
    }
    unknownReads = 0
    val edge = sample.inset
    if (abs(edge - active) <= 2) {
      // Alternating conflicting samples must not re-arm the instant path.
      justSwitched = count != 0
      count = 0
      return
    }
    val match = known.indexOfFirst { it > 0 && abs(edge - it) <= 2 }
    val target = if (match >= 0) known[match] else edge
    val familiar = target == 0 || match >= 0
    // Direct Native can reopen on clear edges or return to an already
    // confirmed bar height in a dim scene. Keep the one-frame reversal guard.
    val decisive =
      (familiar && sample.strong) ||
        (directNative && target < active && sample.clearEdges) ||
        (directNative && target > active && match >= 0)
    val required =
      when {
        decisive && !justSwitched -> 1
        familiar || target < active -> 2
        else -> 3
      }
    if (count == 0 || abs(candidate - target) > 2) {
      candidate = target
      count = 1
    } else {
      candidate = min(candidate, target)
      count++
    }
    if (count < required) return
    active = if (familiar) target else candidate
    if (active > 0) {
      for (i in (if (match >= 0) match else known.lastIndex) downTo 1) known[i] = known[i - 1]
      known[0] = active
    }
    count = 0
    justSwitched = required == 1
  }

  fun scale(
    availableWidth: Int,
    surfaceWidth: Int,
  ): Float {
    if (surfaceWidth <= 0 || availableWidth <= surfaceWidth) return 1f
    val height = LetterboxDetector.HEIGHT
    return min(height.toFloat() / (height - 2 * active), availableWidth.toFloat() / surfaceWidth)
  }
}
