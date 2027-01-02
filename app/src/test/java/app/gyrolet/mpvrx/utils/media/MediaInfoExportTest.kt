// SPDX-License-Identifier: AGPL-3.0-or-later
package app.gyrolet.mpvrx.utils.media

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MediaInfoExportTest {
  private fun export(raw: String) = requireNotNull(MediaInfoExportPolicy.parseExportDescriptor(raw))

  @Test
  fun `identifies PGS even when FFmpeg does not provide a Matroska track id`() {
    val pgs = export("s|3|0|0|94214|sup|656e67")
    val other = export("s|4|1|0|94230|ass|")
    assertEquals(pgs, MediaInfoExportPolicy.matchSubtitleExport(listOf(pgs, other), 2, 0, 4))
    assertNull(MediaInfoExportPolicy.matchSubtitleExport(listOf(pgs, other), 3, 0, 4))
    assertEquals("clip-subtitle-1-eng", MediaInfoExportPolicy.exportBaseName("clip.mkv", pgs))
  }

  @Test
  fun `framework report missing PGS retains exact native subtitle indices`() {
    val pgs = export("s|3|0|0|94214|sup|656e67")
    val ass = export("s|4|1|0|94230|ass|6a706e")
    val font = export("a|6|0|0|98304|ttf|666f6e742e747466")
    val entries = listOf(pgs, ass, font)
    assertEquals(listOf(pgs, ass), MediaInfoExportPolicy.fallbackSubtitleExports(entries, 0))
    // A partial report cannot safely map its single row to either stream by ordinal.
    assertEquals(listOf(pgs, ass), MediaInfoExportPolicy.fallbackSubtitleExports(entries, 1))
    assertTrue(MediaInfoExportPolicy.fallbackSubtitleExports(entries, 2).isEmpty())
    assertTrue(MediaInfoExportPolicy.fallbackSubtitleExports(emptyList(), 1).isEmpty())
    assertEquals(
      listOf("Format" to "PGS", "Language" to "eng", "Export format" to "SUP"),
      MediaInfoExportPolicy.subtitleExportProperties(pgs),
    )
  }

  @Test
  fun `framework report with no attachment inventory discovers every supported native attachment`() {
    val pgs = export("s|3|0|0|94214|sup|656e67")
    val a = export("a|5|0|0|98304|ttf|666f6e742e747466")
    val b = export("a|6|0|0|98304|ttf|666f6e742e747466")
    val cover = export("a|7|0|0|7|jpg|")
    val items = listOf(pgs, a, b, cover)
    assertEquals(listOf(a, b, cover), MediaInfoExportPolicy.fallbackAttachmentExports(items, emptyList()))
    assertTrue(MediaInfoExportPolicy.fallbackAttachmentExports(items, listOf("font.ttf")).isEmpty())
  }

  @Test
  fun `fallback labels never claim an unknown codec is an export container`() {
    val unknown = export("s|2|0|5|94299|mks|")
    assertEquals(
      listOf("ID" to "5", "Export format" to "MKS"),
      MediaInfoExportPolicy.subtitleExportProperties(unknown),
    )
  }

  @Test
  fun `never uses an unsupported extension or malformed descriptor`() {
    assertNull(MediaInfoExportPolicy.parseExportDescriptor("a|1|0|0|1|exe|6161"))
    assertNull(MediaInfoExportPolicy.parseExportDescriptor("a|1|0|0|1|ttf|zz"))
    assertFalse(export("s|2|0|0|1||").canExport)
  }

  @Test
  fun `attachment name traversal and collisions cannot overwrite existing documents`() {
    val entry = export("a|4|0|0|98304|ttf|2e2e2f2e2e2f666f6e742e747466")
    val base = MediaInfoExportPolicy.exportBaseName("clip.mkv", entry)
    assertEquals("font", base)
    assertEquals("font (2).ttf", MediaInfoExportPolicy.uniqueExportName(base, "ttf", setOf("font.ttf", "font (1).ttf")))
    val malicious = MediaInfoExportPolicy.uniqueExportName("../..\\mpv.conf", "ttf", emptySet())
    assertTrue(malicious.endsWith(".ttf"))
    assertFalse(malicious.startsWith("."))
    assertFalse(malicious.contains('/'))
    assertFalse(malicious.contains('\\'))
  }

  @Test
  fun `duplicate attachment names match only a verified ordered inventory`() {
    val a = export("a|5|0|0|98304|ttf|666f6e742e747466")
    val b = export("a|6|0|0|98304|ttf|666f6e742e747466")
    assertNull(MediaInfoExportPolicy.matchAttachmentExport(listOf(a, b), listOf("font.ttf"), 0, "font.ttf"))
    assertEquals(
      b,
      MediaInfoExportPolicy.matchAttachmentExport(listOf(a, b), listOf("font.ttf", "font.ttf"), 1, "font.ttf"),
    )
  }
}
