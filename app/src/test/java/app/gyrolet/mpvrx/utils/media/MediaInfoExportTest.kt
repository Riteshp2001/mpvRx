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
    assertEquals(b, MediaInfoExportPolicy.matchAttachmentExport(listOf(a, b), listOf("font.ttf", "font.ttf"), 1, "font.ttf"))
  }
}
