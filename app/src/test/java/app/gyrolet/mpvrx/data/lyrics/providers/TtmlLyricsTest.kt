/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */

package app.gyrolet.mpvrx.data.lyrics.providers

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TtmlLyricsTest {
  @Test
  fun preservesSyllablesAndEndTimesAndBackingVocals() {
    val ttml =
      """
      <tt xmlns="http://www.w3.org/ns/ttml" xmlns:itunes="http://music.apple.com/lyric-ttml-internal" xmlns:ttm="http://www.w3.org/ns/ttml#metadata" itunes:timing="Word" xml:lang="en">
        <head>
          <metadata>
            <ttm:agent type="person" xml:id="v1"/>
            <iTunesMetadata xmlns="http://music.apple.com/lyric-ttml-internal">
              <songwriters>
                <songwriter>Gaspard Auge</songwriter>
                <songwriter>The Weeknd</songwriter>
                <songwriter>Xavier de Rosnay</songwriter>
              </songwriters>
            </iTunesMetadata>
          </metadata>
        </head>
        <body>
          <div begin="33.464" end="39.488" itunes:songPart="Verse">
            <p begin="33.464" end="39.488" itunes:key="L2" ttm:agent="v1">
              <span begin="33.464" end="33.744">They</span>
              <span begin="35.142" end="35.555">sep</span><span begin="35.555" end="35.980">a</span><span begin="35.980" end="36.640">ra</span><span begin="36.640" end="38.237">ted</span>
              <span ttm:role="x-bg"><span begin="37.761" end="39.488">('Rated)</span></span>
              <span ttm:role="x-translation">Ellos nos separaron</span>
              <span ttm:role="x-roman">de sep-a-ra-ted</span>
            </p>
          </div>
        </body>
      </tt>
      """.trimIndent()

    val lines = TtmlLyrics.parse(ttml)
    assertNotNull(lines)
    val lyric = lines!!.first { it.line.isNotBlank() }

    assertEquals("They separated", lyric.line)
    assertEquals("Verse", lyric.section)
    assertEquals("Ellos nos separaron", lyric.translation)
    assertEquals("de sep-a-ra-ted", lyric.romanization)

    val words = lyric.words
    assertNotNull(words)
    assertEquals(5, words!!.size)
    assertTrue(words[0].startsNewWord)
    assertEquals(33744, words[0].endTime)
    assertTrue(words[1].startsNewWord)
    assertFalse(words[2].startsNewWord)
    assertFalse(words[3].startsNewWord)
    assertFalse(words[4].startsNewWord)
    assertEquals(38237, words[4].endTime)

    assertNotNull(lyric.background)
    assertEquals("'Rated", lyric.background!!.line)
    assertEquals(
      listOf("Gaspard Auge", "The Weeknd", "Xavier de Rosnay"),
      TtmlLyrics.parseSongwriters(ttml),
    )
  }

  @Test
  fun fallsBackToPlainLinesForUnsyncedTtml() {
    val ttml =
      """
      <tt xmlns="http://www.w3.org/ns/ttml" xmlns:ttm="http://www.w3.org/ns/ttml#metadata">
        <body>
          <div>
            <p>First unsynced line</p>
            <p>Second unsynced line <span ttm:role="x-translation">Ignored</span></p>
          </div>
        </body>
      </tt>
      """.trimIndent()

    assertNull(TtmlLyrics.parse(ttml))
    assertEquals(
      listOf("First unsynced line", "Second unsynced line"),
      TtmlLyrics.parsePlain(ttml),
    )
  }

  @Test
  fun onlyInsertsInstrumentalDotsForLongGaps() {
    val shortGap =
      listOf(
        TimedLine(
          line = app.gyrolet.mpvrx.domain.lyrics.SyncedLine(time = 1000, line = "One"),
          endMs = 2000,
        ),
        TimedLine(
          line = app.gyrolet.mpvrx.domain.lyrics.SyncedLine(time = 6500, line = "Two"),
          endMs = 7500,
        ),
      ).withInstrumentalGaps()
    assertTrue(shortGap.none { it.line.isBlank() })

    val longGap =
      listOf(
        TimedLine(
          line = app.gyrolet.mpvrx.domain.lyrics.SyncedLine(time = 1000, line = "One"),
          endMs = 2000,
        ),
        TimedLine(
          line = app.gyrolet.mpvrx.domain.lyrics.SyncedLine(time = 9500, line = "Two"),
          endMs = 10500,
        ),
      ).withInstrumentalGaps()
    assertTrue(longGap.any { it.line.isBlank() })
  }

  @Test
  fun alternatesMultiAgentVocalsLikeAppleMusicAndAmll() {
    val ttml =
      """
      <tt xmlns="http://www.w3.org/ns/ttml" xmlns:ttm="http://www.w3.org/ns/ttml#metadata">
        <head>
          <metadata>
            <ttm:agent type="person" xml:id="v1"/>
            <ttm:agent type="person" xml:id="v2"/>
            <ttm:agent type="person" xml:id="v3"/>
            <ttm:agent type="group" xml:id="v1000"/>
            <ttm:agent type="other" xml:id="v2000"/>
          </metadata>
        </head>
        <body>
          <div>
            <p begin="1.0" end="2.0" ttm:agent="v2000">State of emergency</p>
            <p begin="2.5" end="3.5" ttm:agent="v1">Remember the time</p>
            <p begin="4.0" end="5.0" ttm:agent="v2">Baby its alright</p>
            <p begin="5.5" end="6.5" ttm:agent="v1">Im about to strip</p>
            <p begin="7.0" end="8.0" ttm:agent="v2">I dont need the Gs</p>
            <p begin="8.5" end="9.5" ttm:agent="v1000">Now let me see you strip</p>
            <p begin="10.0" end="11.0" ttm:agent="v3">Yeah baby girl</p>
          </div>
        </body>
      </tt>
      """.trimIndent()

    val lines = TtmlLyrics.parse(ttml)!!.filter { it.line.isNotBlank() }
    assertEquals(7, lines.size)
    // v2000 (other) -> right, v1 -> left, v2 -> right, v1 -> left, v2 -> right, v1000 (group) -> left, v3 -> flips from v2 -> left
    assertEquals(listOf(true, false, true, false, true, false, false), lines.map { it.alignEnd })
  }

  @Test
  fun exportsAndRoundTripsWordSyncedTtml() {
    val source =
      app.gyrolet.mpvrx.domain.lyrics.Lyrics(
        synced =
          listOf(
            app.gyrolet.mpvrx.domain.lyrics.SyncedLine(
              time = 1_000,
              endTime = 3_500,
              line = "Hello world",
              section = "Chorus",
              words =
                listOf(
                  app.gyrolet.mpvrx.domain.lyrics.SyncedWord(time = 1_000, endTime = 1_800, word = "Hello"),
                  app.gyrolet.mpvrx.domain.lyrics.SyncedWord(time = 1_900, endTime = 2_700, word = "world"),
                ),
              background =
                app.gyrolet.mpvrx.domain.lyrics.SyncedLine(
                  time = 2_600,
                  endTime = 3_400,
                  line = "yeah",
                  words =
                    listOf(
                      app.gyrolet.mpvrx.domain.lyrics.SyncedWord(time = 2_600, endTime = 3_400, word = "yeah"),
                    ),
                ),
            ),
          ),
        songwriters = listOf("The Weeknd"),
      )

    assertEquals("ttml", app.gyrolet.mpvrx.utils.media.LyricsExporter.preferredExtension(source))
    val xml = app.gyrolet.mpvrx.utils.media.LyricsExporter.toTtml(source)
    val parsed = TtmlLyrics.parse(xml)!!.first { it.line.isNotBlank() }
    assertEquals("Hello world", parsed.line)
    assertEquals("Chorus", parsed.section)
    assertEquals(1_800, parsed.words!![0].endTime)
    assertEquals("yeah", parsed.background!!.line)
    assertEquals(listOf("The Weeknd"), TtmlLyrics.parseSongwriters(xml))
  }
}
