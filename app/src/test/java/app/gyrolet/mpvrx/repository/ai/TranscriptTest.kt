// SPDX-License-Identifier: AGPL-3.0-or-later
package app.gyrolet.mpvrx.repository.ai

import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

class TranscriptTest {
  @Test fun liveCacheCannotPromoteAudioAfterASeekAcrossAGap() {
    val dir =
      java.nio.file.Files
        .createTempDirectory("mpvrx-live")
        .toFile()
    try {
      val file = dir.resolve("video.srt")
      val archive = LiveArchive(file, 12_000)
      val speech = SpeechTranscript("Hello", listOf(SpeechSegment(100, 500, "Hello")))
      archive.put(8000, speech)
      assertFalse(file.exists())
      assertTrue(archive.prefix().isEmpty())
      archive.put(0, speech)
      assertEquals(500L, TranscriptJournal(file, 12_000).resumeMs)
      val restored = LiveArchive(file, 12_000)
      assertEquals(speech, restored.get(8000))
      assertNull(restored.get(4000))
      restored.put(4000, speech)
      assertTrue(file.exists())
      assertEquals(listOf(100L, 4100L, 8100L), file.dialogues().map { it.startMs })
      assertNull(LiveArchive(file, 14_000).get(8000))
    } finally {
      dir.deleteRecursively()
    }
  }

  @Test fun exportAndParse() {
    val row =
      Dialogue(3_720_120, 3_722_200, "Hello, \"world\"", listOf(TimedWord(3_720_120, 3_722_200, "Hello", false)))
    val rows = listOf(row)
    assertEquals(rows, Json.decodeFromString<List<Dialogue>>(rows.export("json")))
    assertEquals(row.text, rows.export("txt"))
    assertTrue(rows.export("vtt").contains("01:02:00.120 --> 01:02:02.200"))
    assertTrue(rows.export("csv").contains("\"Hello, \"\"world\"\"\""))
    assertTrue(rows.export("ass").contains("{\\kf208}Hello"))
    assertTrue(rows.export("lrc").startsWith("[62:00.12]<62:00.12>"))
    assertEquals(
      listOf(row.copy(words = emptyList())),
      parseDialogue("1\r\n01:02:00,120 --> 01:02:02,200\r\nHello, \"world\"\r\n\r\n"),
    )
  }

  @Test fun requiresUniqueConsistentMatches() {
    val rows = (1L..5L).map { Dialogue(it * 5000, it * 5000 + 2000, "Sentence number $it") }
    val shifted = rows.map { it.copy(startMs = it.startMs + 3000) }
    assertEquals(-3000L, estimateDelay(rows, shifted))
    assertNull(estimateDelay(rows, shifted.take(2)))
    assertNull(estimateDelay(rows + rows, shifted))
    assertNull(estimateDelay(rows, rows.map { it.copy(startMs = it.startMs * 2) }))
  }

  @Test fun resumeRestoresCompletedWordsWithoutDuplicatingTime() {
    val dir =
      java.nio.file.Files
        .createTempDirectory("mpvrx-resume")
        .toFile()
    try {
      val file = dir.resolve("test.srt")
      val journal = TranscriptJournal(file, 120000)
      journal.word(TimedWord(59000, 60000, "one", false))
      journal.cue(5900, 6000, "one", 0)
      assertEquals(0L, TranscriptJournal(file, 150000).resumeMs)
      val restored = TranscriptJournal(file, 120000)
      assertEquals(60000L, restored.resumeMs)
      val result = TimedText(false)
      restored.restore(result)
      assertTrue(result.toString().contains("00:00:59,000 --> 00:01:00,000"))
      restored.word(TimedWord(100, 1000, "two", false))
      restored.cue(10, 100, "two", restored.resumeMs)
      restored.finish()
      assertEquals(
        60100L,
        file
          .dialogues()
          .last()
          .words
          .single()
          .startMs,
      )
      assertFalse(file.companionFile("partial").exists())
    } finally {
      dir.deleteRecursively()
    }
  }
}
