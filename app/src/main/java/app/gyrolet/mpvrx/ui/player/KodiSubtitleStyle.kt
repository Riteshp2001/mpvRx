// SPDX-License-Identifier: AGPL-3.0-or-later

package app.gyrolet.mpvrx.ui.player

import android.content.Context
import app.gyrolet.kodilib.settings.KodiSettingIds
import app.gyrolet.mpvrx.preferences.DEFAULT_SUBTITLE_FONT_FAMILY
import app.gyrolet.mpvrx.preferences.LEGACY_DEFAULT_SUBTITLE_FONT_FAMILY
import app.gyrolet.mpvrx.utils.logging.Log
import java.io.File
import java.io.IOException
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * The subtitle look chosen in the app, in the units its controls use, and the Kodi settings that
 * render it. Kodi measures font size, outline and shadow for a 720-line frame like the app does;
 * its outline and shadow settings are in tenths of those pixels.
 */
internal data class KodiSubtitleStyle(
  val font: String = DEFAULT_SUBTITLE_FONT_FAMILY,
  val fontSize: Int = 55,
  val scale: Double = 1.0,
  val bold: Boolean = false,
  val italic: Boolean = false,
  val textColor: String = "#FFFFFFFF",
  val borderColor: String = "#FF000000",
  val backColor: String = "#00000000",
  val shadowColor: String = "#FF000000",
  val borderSize: Double = 3.0,
  val shadowOffset: Double = 0.0,
  val borderStyle: String = OUTLINE_AND_SHADOW,
  val position: Int = 100,
  val forceAssOverride: Boolean = false,
) {
  fun kodiSettings(): Map<String, Any> {
    val text = parseSubtitleColor(textColor) ?: WHITE
    val border = parseSubtitleColor(borderColor) ?: BLACK
    val shadow = parseSubtitleColor(shadowColor) ?: BLACK
    // An opaque box takes the outline colour, a background box the back colour, as in libass.
    val box = if (borderStyle == OPAQUE_BOX) border else parseSubtitleColor(backColor) ?: TRANSPARENT
    val (align, margin) = kodiSubtitlePlacement(position)
    return mapOf(
      KodiSettingIds.SUBTITLES_FONT_NAME to kodiFontName(font),
      KodiSettingIds.SUBTITLES_FONT_SIZE to kodiFontSize(fontSize, scale),
      KodiSettingIds.SUBTITLES_STYLE to (if (bold) 1 else 0) + (if (italic) 2 else 0),
      KodiSettingIds.SUBTITLES_COLOR to kodiRgb(text),
      KodiSettingIds.SUBTITLES_OPACITY to kodiOpacity(text),
      KodiSettingIds.SUBTITLES_BORDER_COLOR to kodiRgb(border),
      KodiSettingIds.SUBTITLES_BORDER_SIZE to (borderSize * 10).roundToInt().coerceIn(0, 100),
      KodiSettingIds.SUBTITLES_BACKGROUND_TYPE to kodiBackgroundType(borderStyle, shadowOffset),
      KodiSettingIds.SUBTITLES_BACKGROUND_COLOR to kodiRgb(box),
      KodiSettingIds.SUBTITLES_BACKGROUND_OPACITY to kodiOpacity(box),
      KodiSettingIds.SUBTITLES_SHADOW_COLOR to kodiRgb(shadow),
      KodiSettingIds.SUBTITLES_SHADOW_OPACITY to kodiOpacity(shadow),
      KodiSettingIds.SUBTITLES_SHADOW_SIZE to (abs(shadowOffset) * 10).roundToInt().coerceIn(0, 100),
      KodiSettingIds.SUBTITLES_ALIGN to align,
      KodiSettingIds.SUBTITLES_MARGIN_VERTICAL to margin,
      KodiSettingIds.SUBTITLES_OVERRIDE_STYLES to if (forceAssOverride) OVERRIDE_STYLES_AND_POSITIONS else 0,
      KodiSettingIds.SUBTITLES_OVERRIDE_FONTS to forceAssOverride,
    )
  }

  companion object {
    const val OUTLINE_AND_SHADOW = "outline-and-shadow"
    const val OPAQUE_BOX = "opaque-box"
    const val BACKGROUND_BOX = "background-box"
    const val KODI_MIN_FONT_SIZE = 12
    const val KODI_MAX_FONT_SIZE = 74
    const val KODI_MAX_BORDER = 10
    const val KODI_MAX_SHADOW = 10
    private const val OVERRIDE_STYLES_AND_POSITIONS = 3
    private const val WHITE = 0xFFFFFFFF.toInt()
    private const val BLACK = 0xFF000000.toInt()
    private const val TRANSPARENT = 0
  }
}

internal fun kodiFontName(font: String): String =
  font.trim().takeUnless {
    it.isEmpty() ||
      it.equals(DEFAULT_SUBTITLE_FONT_FAMILY, ignoreCase = true) ||
      it.equals(LEGACY_DEFAULT_SUBTITLE_FONT_FAMILY, ignoreCase = true)
  } ?: "DEFAULT"

/** Kodi's font size setting takes even sizes from 12 to 74. */
internal fun kodiFontSize(fontSize: Int, scale: Double): Int {
  val size = (fontSize * (scale.takeIf { it.isFinite() && it > 0.0 } ?: 1.0)).roundToInt()
  return (size / 2 * 2).coerceIn(KodiSubtitleStyle.KODI_MIN_FONT_SIZE, KodiSubtitleStyle.KODI_MAX_FONT_SIZE)
}

/** 0 outline only, 1 outline and shadow, 2 a box per line, 3 one box around all lines. */
internal fun kodiBackgroundType(borderStyle: String, shadowOffset: Double): Int =
  when (borderStyle) {
    KodiSubtitleStyle.OPAQUE_BOX -> 2
    KodiSubtitleStyle.BACKGROUND_BOX -> 3
    else -> if (shadowOffset != 0.0) 1 else 0
  }

/**
 * The app's position runs from 0 (top) through 100 (bottom) to 150 (below the frame). Kodi places
 * subtitles from the top or bottom of the screen with a margin in percent of the screen height.
 */
internal fun kodiSubtitlePlacement(position: Int): Pair<Int, Double> {
  val pos = position.coerceIn(0, 150)
  val (align, margin) =
    when {
      pos < 50 -> ALIGN_TOP_OF_SCREEN to pos * 0.9
      pos <= 100 -> ALIGN_BOTTOM_OF_SCREEN to KODI_DEFAULT_MARGIN + (100 - pos) * 0.9
      else -> ALIGN_BOTTOM_OF_SCREEN to KODI_DEFAULT_MARGIN * (150 - pos) / 50
    }
  return align to (margin.coerceIn(0.0, 50.0) * 20).roundToInt() / 20.0
}

private const val ALIGN_BOTTOM_OF_SCREEN = 2
private const val ALIGN_TOP_OF_SCREEN = 4
private const val KODI_DEFAULT_MARGIN = 4.95

/** Accepts the app's `#AARRGGBB` and `#RRGGBB`; returns ARGB. */
internal fun parseSubtitleColor(value: String): Int? {
  val hex = value.trim().removePrefix("#")
  val argb = hex.toLongOrNull(16) ?: return null
  return when (hex.length) {
    6 -> (0xFF000000 or argb).toInt()
    8 -> argb.toInt()
    else -> null
  }
}

private fun kodiRgb(argb: Int): String = "FF%06X".format(Locale.ROOT, argb and 0xFFFFFF)

private fun kodiOpacity(argb: Int): Int = ((argb ushr 24) * 100 / 255.0).roundToInt()

/**
 * Kodi's subtitle renderer loads font files from its user font folder when it opens a subtitle.
 * Mirror the app's subtitle fonts there so a family chosen in the app is available to Kodi.
 */
internal object KodiSubtitleFonts {
  private const val TAG = "KodiSubtitleFonts"
  private val extensions = setOf("ttf", "otf", "ttc")

  /** Returns true when a font file was added or replaced. */
  @Synchronized
  fun sync(context: Context): Boolean {
    val source = File(context.filesDir, "fonts")
    val target = File(context.filesDir, "kodilib/.kodi/media/Fonts")
    val fonts = source.listFiles()?.filter { it.isFile && it.extension.lowercase(Locale.ROOT) in extensions }.orEmpty()
    if (fonts.isEmpty()) return false
    if (!target.isDirectory && !target.mkdirs()) {
      Log.w(TAG, "Could not create Kodi's font folder")
      return false
    }
    var changed = false
    for (font in fonts) {
      val copy = File(target, font.name)
      if (copy.length() == font.length() && copy.lastModified() >= font.lastModified()) continue
      try {
        val partial = File(target, "${font.name}.part")
        font.copyTo(partial, overwrite = true)
        if (!partial.renameTo(copy)) {
          partial.delete()
          throw IOException("rename failed")
        }
        changed = true
      } catch (error: IOException) {
        Log.w(TAG, "Could not install a subtitle font for Kodi", error)
      }
    }
    return changed
  }
}
