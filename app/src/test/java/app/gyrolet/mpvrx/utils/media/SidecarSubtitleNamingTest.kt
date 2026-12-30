// SPDX-License-Identifier: AGPL-3.0-or-later
package app.gyrolet.mpvrx.utils.media

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class SidecarSubtitleNamingTest {
  @get:Rule
  val tempFolder = TemporaryFolder()

  @Test
  fun `base name drops the extension and replaces illegal characters`() {
    assertEquals("Movie 2020", SidecarSubtitleNaming.baseName("/storage/emulated/0/Movies/Movie 2020.mkv"))
    assertEquals("Show.S01E02.1080p", SidecarSubtitleNaming.baseName("/media/Show.S01E02.1080p.webm"))
    assertEquals("a_b_c_", SidecarSubtitleNaming.baseName("/media/a:b*c?.mkv"))
  }

  @Test
  fun `file name includes the language when it is meaningful`() {
    assertEquals(
      "Movie 2020.en.srt",
      SidecarSubtitleNaming.fileName("/media/Movie 2020.mkv", "en", "srt"),
    )
    assertEquals(
      "Movie 2020.Ukrainian.ass",
      SidecarSubtitleNaming.fileName("/media/Movie 2020.mkv", "Ukrainian", "ASS"),
    )
  }

  @Test
  fun `file name omits generic or missing languages and normalizes the extension`() {
    assertEquals("Movie 2020.srt", SidecarSubtitleNaming.fileName("/media/Movie 2020.mkv", null, "srt"))
    assertEquals("Movie 2020.srt", SidecarSubtitleNaming.fileName("/media/Movie 2020.mkv", "", "srt"))
    assertEquals("Movie 2020.srt", SidecarSubtitleNaming.fileName("/media/Movie 2020.mkv", "und", "srt"))
    assertEquals("Movie 2020.srt", SidecarSubtitleNaming.fileName("/media/Movie 2020.mkv", "Unknown", "srt"))
    assertEquals("Movie 2020.srt", SidecarSubtitleNaming.fileName("/media/Movie 2020.mkv", "subtitles", "srt"))
  }

  @Test
  fun `unique name keeps the desired name when nothing collides`() {
    val directory = tempFolder.newFolder()
    assertEquals(
      "Movie 2020.en.srt",
      SidecarSubtitleNaming.uniqueFileName(directory, "Movie 2020.en.srt"),
    )
  }

  @Test
  fun `unique name appends a counter before the extension on collisions`() {
    val directory = tempFolder.newFolder()
    File(directory, "Movie 2020.en.srt").writeText("existing")
    assertEquals(
      "Movie 2020.en (2).srt",
      SidecarSubtitleNaming.uniqueFileName(directory, "Movie 2020.en.srt"),
    )
    File(directory, "Movie 2020.en (2).srt").writeText("existing")
    assertEquals(
      "Movie 2020.en (3).srt",
      SidecarSubtitleNaming.uniqueFileName(directory, "Movie 2020.en.srt"),
    )
  }

  @Test
  fun `unique name handles names without an extension`() {
    val directory = tempFolder.newFolder()
    File(directory, "Movie 2020").createNewFile()
    assertEquals(
      "Movie 2020 (2)",
      SidecarSubtitleNaming.uniqueFileName(directory, "Movie 2020"),
    )
  }
}
