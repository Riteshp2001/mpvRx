// SPDX-License-Identifier: AGPL-3.0-or-later

package app.gyrolet.mpvrx.ui.player

// ~45% opaque charcoal (#AARRGGBB): visible on bright scenes without hiding the video like solid black.
private const val SUBTITLE_GESTURE_HIGHLIGHT_COLOR = "#73202429"
private const val SUBTITLE_GESTURE_HIGHLIGHT_PADDING = 8f

internal data class SubtitleGestureBoxStyle(
  val borderStyle: String?,
  val backgroundColor: String?,
  val shadowOffset: String?,
)

/**
 * The mpv core state a subtitle drag/pinch highlight temporarily changes.
 *
 * mpv's own background box outlines the real rendered glyphs while a subtitle is dragged or
 * pinched. The style is shared by both tracks, so a highlight hides the other track's
 * `*-visibility` until release. Both values live in the mpv core, which outlives the
 * `PlayerViewModel` that starts the gesture, while the release-time restore runs on that
 * ViewModel's scope: when the ViewModel is destroyed before the restore executes (activity
 * recreation mid-gesture is routine on projector and TV form factors), a ViewModel-scoped stash
 * is lost with it and the core keeps rendering with the other track hidden and the highlight box
 * style applied for the rest of the process — every later file shows no subtitles at all. The
 * stash therefore lives here at process scope, and the next owner calls [restore] on start-up so
 * a dropped restore can never outlive the state it abandoned.
 */
internal class SubtitleGestureHighlight(
  private val getBooleanProperty: (String) -> Boolean?,
  private val setBooleanProperty: (String, Boolean) -> Unit,
  private val getStringProperty: (String) -> String?,
  private val setStringProperty: (String, String) -> Unit,
  private val setFloatProperty: (String, Float) -> Unit,
  private val fallbackBoxStyle: () -> SubtitleGestureBoxStyle,
  private val ownsBoxStyleOptions: () -> Boolean,
  private val highlightColor: String = SUBTITLE_GESTURE_HIGHLIGHT_COLOR,
  private val highlightPadding: Float = SUBTITLE_GESTURE_HIGHLIGHT_PADDING,
  private val stash: Stash = processStash,
) {
  /** Core state to hand back once the gesture ends. Shared by every owner of the same core. */
  internal class Stash {
    @Volatile var savedBoxStyle: SubtitleGestureBoxStyle? = null

    @Volatile var hiddenVisibility: String? = null
  }

  /** Applies the highlight box style for [target] and hides the other track until [restore]. */
  fun highlight(target: SubtitleGestureTarget?) {
    if (stash.savedBoxStyle != null) return
    if (ownsBoxStyleOptions()) return
    val style =
      SubtitleGestureBoxStyle(
        getStringProperty("sub-border-style"),
        getStringProperty("sub-back-color"),
        getStringProperty("sub-shadow-offset"),
      )
    stash.savedBoxStyle = style
    // For background-box, mpv uses sub-shadow-offset as padding around all text lines.
    // Keep larger user margins; restore the exact original value when the gesture ends.
    val padding =
      maxOf(
        style.shadowOffset?.toFloatOrNull()
          ?: fallbackBoxStyle().shadowOffset?.toFloatOrNull()
          ?: 0f,
        highlightPadding,
      )
    setFloatProperty("sub-shadow-offset", padding)
    setStringProperty("sub-border-style", "background-box")
    setStringProperty("sub-back-color", highlightColor)
    val other = SubtitleGestureTarget.entries.firstOrNull { target != null && it != target }
    val visibility = other?.let { "${it.prefix}-visibility" }
    if (visibility != null && getBooleanProperty(visibility) == true) {
      setBooleanProperty(visibility, false)
      stash.hiddenVisibility = visibility
    }
  }

  /** Hands back every value [highlight] changed. Safe to call when nothing is pending. */
  fun restore() {
    stash.hiddenVisibility?.let { setBooleanProperty(it, true) }
    stash.hiddenVisibility = null
    val style = stash.savedBoxStyle ?: return
    stash.savedBoxStyle = null
    // mpv may not have reported a value at gesture start; fall back to the user's saved choice.
    val fallback = fallbackBoxStyle()
    setStringProperty("sub-border-style", style.borderStyle ?: fallback.borderStyle.orEmpty())
    setStringProperty("sub-back-color", style.backgroundColor ?: fallback.backgroundColor.orEmpty())
    setStringProperty("sub-shadow-offset", style.shadowOffset ?: fallback.shadowOffset.orEmpty())
  }

  private companion object {
    val processStash = Stash()
  }
}
