/* SPDX-License-Identifier: AGPL-3.0-or-later */
package app.gyrolet.mpvrx.ui.player

import org.junit.Assert.assertEquals
import org.junit.Test

class SubtitleGestureHighlightTest {
  private class FakeCore {
    val booleans = mutableMapOf("sub-visibility" to true, "secondary-sub-visibility" to true)
    val strings =
      mutableMapOf(
        "sub-border-style" to "outline",
        "sub-back-color" to "#FF000000",
        "sub-shadow-offset" to "2",
      )
    val floats = mutableMapOf<String, Float>()
    var ownsBoxStyleOptions = false
    val fallback = SubtitleGestureBoxStyle("outline", "#FF000000", "2")

    fun newHighlight(stash: SubtitleGestureHighlight.Stash = SubtitleGestureHighlight.Stash()) =
      SubtitleGestureHighlight(
        getBooleanProperty = { booleans[it] },
        setBooleanProperty = { property, value -> booleans[property] = value },
        getStringProperty = { strings[it] },
        setStringProperty = { property, value -> strings[property] = value },
        setFloatProperty = { property, value -> floats[property] = value },
        fallbackBoxStyle = { fallback },
        ownsBoxStyleOptions = { ownsBoxStyleOptions },
        stash = stash,
      )
  }

  @Test
  fun highlightHidesTheOtherTrackUntilRestore() {
    val core = FakeCore()
    val highlight = core.newHighlight()
    highlight.highlight(SubtitleGestureTarget.Secondary)
    assertEquals(false, core.booleans["sub-visibility"])
    assertEquals(true, core.booleans["secondary-sub-visibility"])
    assertEquals("background-box", core.strings["sub-border-style"])
    highlight.restore()
    assertEquals(true, core.booleans["sub-visibility"])
    assertEquals("outline", core.strings["sub-border-style"])
    assertEquals("#FF000000", core.strings["sub-back-color"])
    assertEquals("2", core.strings["sub-shadow-offset"])
  }

  @Test
  fun restoreWithoutHighlightLeavesTheCoreAlone() {
    val core = FakeCore()
    core.newHighlight().restore()
    assertEquals(true, core.booleans["sub-visibility"])
    assertEquals("outline", core.strings["sub-border-style"])
  }

  @Test
  fun trackHiddenBeforeTheGestureStaysHidden() {
    val core = FakeCore()
    core.booleans["secondary-sub-visibility"] = false
    val highlight = core.newHighlight()
    highlight.highlight(SubtitleGestureTarget.Primary)
    highlight.restore()
    assertEquals(false, core.booleans["secondary-sub-visibility"])
  }

  @Test
  fun droppedRestoreIsHealedByTheNextOwner() {
    val core = FakeCore()
    val stash = SubtitleGestureHighlight.Stash()
    core.newHighlight(stash).highlight(SubtitleGestureTarget.Secondary)
    // The ViewModel that started the gesture is destroyed before its restore runs. Its stash
    // survives at process scope and the next owner restores it on start-up.
    core.newHighlight(stash).restore()
    assertEquals(true, core.booleans["sub-visibility"])
    assertEquals("outline", core.strings["sub-border-style"])
    assertEquals("2", core.strings["sub-shadow-offset"])
  }

  @Test
  fun secondHighlightWhilePendingKeepsTheFirstSnapshot() {
    val core = FakeCore()
    val highlight = core.newHighlight()
    highlight.highlight(SubtitleGestureTarget.Secondary)
    highlight.highlight(SubtitleGestureTarget.Primary)
    highlight.restore()
    assertEquals("outline", core.strings["sub-border-style"])
    assertEquals(true, core.booleans["sub-visibility"])
  }

  @Test
  fun configOwnedBoxStyleOptionsAreNotTouched() {
    val core = FakeCore()
    core.ownsBoxStyleOptions = true
    val highlight = core.newHighlight()
    highlight.highlight(SubtitleGestureTarget.Secondary)
    assertEquals("outline", core.strings["sub-border-style"])
    assertEquals(true, core.booleans["sub-visibility"])
  }

  @Test
  fun highlightPaddingKeepsLargerUserMargins() {
    val small = FakeCore()
    small.newHighlight().highlight(null)
    assertEquals(8f, small.floats["sub-shadow-offset"] ?: 0f, 0f)

    val large = FakeCore()
    large.strings["sub-shadow-offset"] = "20"
    large.newHighlight().highlight(null)
    assertEquals(20f, large.floats["sub-shadow-offset"] ?: 0f, 0f)
    assertEquals(true, large.booleans["sub-visibility"])
  }
}
