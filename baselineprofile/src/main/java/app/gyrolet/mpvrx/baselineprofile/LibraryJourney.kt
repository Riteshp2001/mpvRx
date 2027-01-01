/* SPDX-License-Identifier: AGPL-3.0-or-later */
package app.gyrolet.mpvrx.baselineprofile

import android.content.ContentValues
import android.provider.MediaStore
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import org.junit.Assert.assertTrue

internal const val TARGET_PACKAGE = "app.gyrolet.mpvrx"
private const val FIXTURE_FOLDER = "mpvRxBenchmark"
private const val FIXTURE_PATH = "Movies/$FIXTURE_FOLDER/"
private const val FIXTURE_COUNT = 32
private const val FIRST_FIXTURE_NAME = "mpvrx-benchmark-01"

/** A deterministic local library on the benchmark device; no server or user media needed. */
internal fun prepareLibrary() {
  val instrumentation = InstrumentationRegistry.getInstrumentation()
  val device = UiDevice.getInstance(instrumentation)
  // Sideload builds use all-files access; media runtime grants alone leave onboarding closed.
  device.executeShellCommand("appops set --uid $TARGET_PACKAGE MANAGE_EXTERNAL_STORAGE allow")
  listOf("READ_MEDIA_VIDEO", "READ_MEDIA_AUDIO", "POST_NOTIFICATIONS").forEach { permission ->
    device.executeShellCommand("pm grant $TARGET_PACKAGE android.permission.$permission")
  }
  val context = instrumentation.context
  val resolver = context.contentResolver
  val collection = MediaStore.Video.Media.EXTERNAL_CONTENT_URI
  val selection = "${MediaStore.Video.Media.RELATIVE_PATH} = ? AND ${MediaStore.Video.Media.DISPLAY_NAME} LIKE ?"
  val args = arrayOf(FIXTURE_PATH, "mpvrx-benchmark-%")
  val existing = resolver.query(collection, arrayOf(MediaStore.Video.Media._ID), selection, args, null)
    ?.use { it.count } ?: 0
  if (existing == FIXTURE_COUNT) return
  // Only our test-owned files in this dedicated fixture folder are replaced.
  resolver.delete(collection, selection, args)
  repeat(FIXTURE_COUNT) { index ->
    val name = "mpvrx-benchmark-${(index + 1).toString().padStart(2, '0')}.mp4"
    val uri = checkNotNull(resolver.insert(collection, ContentValues().apply {
      put(MediaStore.Video.Media.DISPLAY_NAME, name)
      put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
      put(MediaStore.Video.Media.RELATIVE_PATH, FIXTURE_PATH)
      put(MediaStore.Video.Media.IS_PENDING, 1)
    }))
    try {
      context.assets.open("benchmark.mp4").use { input ->
        checkNotNull(resolver.openOutputStream(uri)).use { output -> input.copyTo(output) }
      }
      resolver.update(uri, ContentValues().apply { put(MediaStore.Video.Media.IS_PENDING, 0) }, null, null)
    } catch (error: Exception) {
      resolver.delete(uri, null, null)
      throw error
    }
  }
}

internal fun UiDevice.goHomeShell() {
  // Avoid UiAutomator pressHome() hanging on OEM launchers (e.g. vivo com.bbk.launcher2).
  executeShellCommand("input keyevent KEYCODE_HOME")
  Thread.sleep(500)
}

internal fun UiDevice.waitForLibrary() {
  assertTrue(
    "The folder library must be visible before measuring it",
    wait(Until.hasObject(By.desc("Folder")), 15_000) == true,
  )
  Thread.sleep(400)
}

private fun UiDevice.openFixtureFolder() {
  waitForLibrary()
  var folder = findObject(By.text(FIXTURE_FOLDER))
  var scrolls = 0
  while (folder == null && scrolls < 12) {
    val x = displayWidth / 2
    executeShellCommand("input swipe $x ${displayHeight * 3 / 4} $x ${displayHeight / 3} 300")
    Thread.sleep(400)
    folder = findObject(By.text(FIXTURE_FOLDER))
    scrolls++
  }
  checkNotNull(folder) { "Could not find seeded folder '$FIXTURE_FOLDER' in library" }.click()
  assertTrue("The video folder must open", wait(Until.hasObject(By.textContains("mpvrx-benchmark-")), 15_000) == true)
}

internal fun UiDevice.browseLibrary() {
  openFixtureFolder()
  val x = displayWidth / 2
  // Same gesture and fixture count on every run; no network or random UI selection.
  repeat(3) {
    executeShellCommand("input swipe $x ${displayHeight * 3 / 4} $x ${displayHeight / 4} 250")
    Thread.sleep(300)
  }
  repeat(3) {
    executeShellCommand("input swipe $x ${displayHeight / 4} $x ${displayHeight * 3 / 4} 250")
    Thread.sleep(300)
  }
}

internal fun UiDevice.playFirstFixture() {
  openFixtureFolder()
  val firstItem = wait(Until.findObject(By.textContains(FIRST_FIXTURE_NAME)), 15_000)
  checkNotNull(firstItem) { "First benchmark video must be visible" }.click()
  // Give PlayerActivity, libmpv, Color Temperature LUT bake, and Halo Ambient shader time to render.
  Thread.sleep(3_000)
  executeShellCommand("input keyevent KEYCODE_BACK")
  Thread.sleep(600)
}
