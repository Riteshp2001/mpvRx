// SPDX-License-Identifier: AGPL-3.0-or-later
package app.gyrolet.mpvrx.ui.player

import org.junit.Assert.assertEquals
import org.junit.Test

class SubtitleFitLayoutTest {
  @Test
  fun independentOptionsRespectOrientationAndPip() {
    assertEquals(SubtitleFitLayout.Request(true, true), SubtitleFitLayout.request(true, false, true, true))
    assertEquals(SubtitleFitLayout.Request(false, true), SubtitleFitLayout.request(false, false, true, true))
    assertEquals(SubtitleFitLayout.Request(false, false), SubtitleFitLayout.request(true, true, true, true))
    assertEquals(SubtitleFitLayout.Request(true, false), SubtitleFitLayout.request(true, false, true, false))
    assertEquals(SubtitleFitLayout.Request(false, false), SubtitleFitLayout.request(true, false, false, false))
  }

  @Test
  fun disablingRestoresOriginalValueAndNeverWritesConfigOwnedOptions() {
    val fit = SubtitleFitLayout()
    var value = "yes"
    var writes = 0

    fun apply(
      enabled: Boolean,
      owned: Boolean = false,
    ) = fit.apply("sub-use-margins", enabled, owned, { value }, {
      value = it
      writes++
    })
    apply(true, true)
    assertEquals(0, writes)
    apply(true)
    apply(true)
    assertEquals("no", value)
    assertEquals(1, writes)
    apply(false)
    assertEquals("yes", value)
    assertEquals(2, writes)
    apply(false)
    assertEquals(2, writes)
  }

  @Test
  fun layeredAmbientCanEnterOrExitBeforeOrAfterFit() {
    for (ambientFirst in listOf(false, true)) {
      for (ambientExitsFirst in listOf(false, true)) {
        val fit = SubtitleFitLayout()
        var current = "yes"
        var ambientOriginal: String? = null

        fun ambientOn() {
          ambientOriginal = current
          current = "no"
        }

        fun ambientOff() {
          current = ambientOriginal!!
          ambientOriginal = null
        }

        fun fitOn(enabled: Boolean) =
          fit.apply(
            "sub-use-margins",
            enabled,
            false,
            { ambientOriginal ?: current },
            { if (ambientOriginal != null) ambientOriginal = it else current = it },
          )
        if (ambientFirst) {
          ambientOn()
          fitOn(true)
        } else {
          fitOn(true)
          ambientOn()
        }
        assertEquals("no", current)
        if (ambientExitsFirst) {
          ambientOff()
          assertEquals("no", current)
          fitOn(false)
        } else {
          fitOn(false)
          assertEquals("no", current)
          ambientOff()
        }
        assertEquals("yes", current)
      }
    }
  }

  @Test
  fun coreResetDoesNotRestoreStaleNativeValues() {
    val fit = SubtitleFitLayout()
    var value = "yes"

    fun apply(enabled: Boolean) = fit.apply("sub-use-margins", enabled, false, { value }, { value = it })
    apply(true)
    fit.reset()
    value = "no"
    apply(false)
    assertEquals("no", value)
  }
}
