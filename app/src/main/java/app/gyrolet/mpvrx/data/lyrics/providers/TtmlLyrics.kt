/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * Apple Music's word-timed lyric format, parsed for the providers that serve
 * it. Derived from BitChord's TTML reader
 * (https://github.com/kushagrasinghx/BitChord), GPL-3.0-or-later.
 */

package app.gyrolet.mpvrx.data.lyrics.providers

import app.gyrolet.mpvrx.domain.lyrics.SyncedLine
import app.gyrolet.mpvrx.domain.lyrics.SyncedWord
import org.w3c.dom.Element
import org.w3c.dom.Node
import org.w3c.dom.NodeList
import org.xml.sax.InputSource
import java.io.StringReader
import javax.xml.XMLConstants
import javax.xml.parsers.DocumentBuilderFactory

/**
 * A document is one `<p>` per sung line, each holding a `<span>` per syllable
 * with its own `begin` and `end`:
 *
 * ```xml
 * <p begin="27.395" end="28.960" ttm:agent="v1">
 *   <span begin="27.395" end="27.549">I</span>
 *   <span begin="27.549" end="27.740">been</span>
 * </p>
 * ```
 *
 * Syllables of one word are written as adjacent spans with no whitespace
 * between them ("e" + "nough"), so whitespace — not the span boundary — is what
 * separates words. That is the whole trick to reading this format.
 */
internal object TtmlLyrics {
  /** Roles that are not sung lead text: alternate renderings attached as metadata. */
  private const val TRANSLATION_ROLE = "x-translation"
  private const val ROMANIZATION_ROLE = "x-roman"

  /** Apple's marker for the backing or answering voice. */
  private const val BACKGROUND_ROLE = "x-bg"

  fun looksLike(ttml: String): Boolean =
    unescapeTtml(ttml).let { content ->
      content.contains(Regex("""<tt(?:\s|>)""", RegexOption.IGNORE_CASE)) ||
        content.contains("http://www.w3.org/ns/ttml", ignoreCase = true)
    }

  fun parse(ttml: String): List<SyncedLine>? =
    runCatching {
      // A DOCTYPE alone declares nothing we resolve (the entity resolver below answers
      // every fetch with empty input), and generic TTML writers commonly emit one, so
      // strip it rather than rejecting the whole file. A document that actually
      // defines entities is still refused outright.
      require(!ttml.contains("<!ENTITY", ignoreCase = true))
      val content = stripDoctype(unescapeTtml(ttml))
      val factory =
        DocumentBuilderFactory.newInstance().apply {
          // The document declares four namespaces and attributes are addressed by
          // their qualified names (ttm:agent), so prefixes are left intact.
          isNamespaceAware = false
          // Lyrics arrive from a third-party host; nothing it asks for is fetched.
          // Every one of these is optional and Android's Expat-backed factory
          // rejects some of the Apache names outright, so each is attempted on its
          // own and the hardening is whatever the parser in hand agrees to.
          harden("http://apache.org/xml/features/disallow-doctype-decl")
          harden("http://xml.org/sax/features/external-general-entities", false)
          harden("http://xml.org/sax/features/external-parameter-entities", false)
          harden(XMLConstants.FEATURE_SECURE_PROCESSING)
          val _ = runCatching { isExpandEntityReferences = false }
        }
      val builder =
        factory.newDocumentBuilder().apply {
          setEntityResolver { _, _ -> InputSource(StringReader("")) }
        }
      val document = builder.parse(InputSource(StringReader(content)))
      val agentTypes = parseAgentTypes(document)
      val headTranslations = parseHeadTextMap(document, "translation")
      val headTransliterations = parseHeadTextMap(document, "transliteration")
      val paragraphs = timedParagraphs(document)
      val lines = ArrayList<TimedLine>(paragraphs.size)
      for (paragraph in paragraphs) {
        lineFrom(paragraph, headTranslations, headTransliterations)?.let(lines::add)
      }
      lines.withDuetAlignment(agentTypes).withInstrumentalGaps()
    }.getOrNull()?.takeIf { lines -> lines.any { it.line.isNotBlank() } }

  /** Extracts untimed `<p>` lines from an unsynced TTML document as plain lyrics. */
  fun parsePlain(ttml: String): List<String>? =
    runCatching {
      require(!ttml.contains("<!ENTITY", ignoreCase = true))
      val content = stripDoctype(unescapeTtml(ttml))
      val factory =
        DocumentBuilderFactory.newInstance().apply {
          isNamespaceAware = false
          harden("http://apache.org/xml/features/disallow-doctype-decl")
          harden("http://xml.org/sax/features/external-general-entities", false)
          harden("http://xml.org/sax/features/external-parameter-entities", false)
          harden(XMLConstants.FEATURE_SECURE_PROCESSING)
          val _ = runCatching { isExpandEntityReferences = false }
        }
      val builder =
        factory.newDocumentBuilder().apply {
          setEntityResolver { _, _ -> InputSource(StringReader("")) }
        }
      val document = builder.parse(InputSource(StringReader(content)))
      timedParagraphs(document)
        .mapNotNull { paragraph ->
          val sb = StringBuilder()
          appendPlainText(paragraph, sb)
          sb
            .toString()
            .replace(Regex("\\s+"), " ")
            .trim()
            .takeIf { it.isNotEmpty() }
        }
    }.getOrNull()?.takeIf { it.isNotEmpty() }

  private fun appendPlainText(
    node: Node,
    out: StringBuilder,
  ) {
    val children = node.childNodes
    for (i in 0 until children.length) {
      when (val child = children.item(i)) {
        is Element -> {
          val role = child.qualified("ttm:role")
          if (role == TRANSLATION_ROLE || role == ROMANIZATION_ROLE) continue
          appendPlainText(child, out)
        }
        else -> if (child.nodeType == Node.TEXT_NODE) out.append(child.textContent.orEmpty())
      }
    }
  }

  /** Reads `<iTunesMetadata><songwriters><songwriter>` credits if present. */
  fun parseSongwriters(ttml: String): List<String> =
    runCatching {
      require(!ttml.contains("<!ENTITY", ignoreCase = true))
      val content = stripDoctype(unescapeTtml(ttml))
      val factory =
        DocumentBuilderFactory.newInstance().apply {
          isNamespaceAware = false
          harden("http://apache.org/xml/features/disallow-doctype-decl")
          harden("http://xml.org/sax/features/external-general-entities", false)
          harden("http://xml.org/sax/features/external-parameter-entities", false)
          harden(XMLConstants.FEATURE_SECURE_PROCESSING)
          val _ = runCatching { isExpandEntityReferences = false }
        }
      val builder =
        factory.newDocumentBuilder().apply {
          setEntityResolver { _, _ -> InputSource(StringReader("")) }
        }
      val document = builder.parse(InputSource(StringReader(content)))
      val nodes = document.getElementsByTagName("songwriter")
      (0 until nodes.length)
        .mapNotNull {
          nodes
            .item(it)
            ?.textContent
            ?.trim()
            ?.takeIf { name -> name.isNotEmpty() }
        }.distinct()
    }.getOrDefault(emptyList())

  /** Removes a `<!DOCTYPE ...>` declaration, honouring quoted strings and an internal subset. */
  private fun stripDoctype(content: String): String {
    val start = content.indexOf("<!DOCTYPE", ignoreCase = true)
    if (start < 0) return content
    var inSubset = false
    var quote: Char? = null
    var i = start
    while (i < content.length) {
      val c = content[i]
      val activeQuote = quote
      when {
        activeQuote != null -> if (c == activeQuote) quote = null
        c == '"' || c == '\'' -> quote = c
        c == '[' -> inSubset = true
        c == ']' -> inSubset = false
        c == '>' && !inSubset -> return content.removeRange(start, i + 1)
      }
      i++
    }
    return content
  }

  /**
   * The line paragraphs of the document. Apple writes bare `<p>`; some writers
   * prefix every tag (`<tt:p>`), which the literal tag search would miss entirely.
   */
  private fun timedParagraphs(document: org.w3c.dom.Document): List<Element> {
    fun NodeList.elements(): List<Element> = (0 until length).mapNotNull { item(it) as? Element }
    val plain = document.getElementsByTagName("p").elements()
    if (plain.isNotEmpty()) return plain
    return document
      .getElementsByTagName("*")
      .elements()
      .filter { it.tagName.equals("p", ignoreCase = true) || it.tagName.endsWith(":p", ignoreCase = true) }
  }

  /** One optional parser feature, set if this parser has it. */
  private fun DocumentBuilderFactory.harden(
    feature: String,
    value: Boolean = true,
  ) {
    val _ = runCatching { setFeature(feature, value) }
  }

  /**
   * An attribute named with a prefix, read the same way on both DOM
   * implementations this runs on: the JVM's keeps `ttm:agent` whole, while
   * Android's Expat-backed parser files it under its local name.
   */
  private fun Element.qualified(name: String): String {
    getAttribute(name).takeIf { it.isNotEmpty() }?.let { return it }
    val local = name.substringAfter(':')
    val found = attributes ?: return ""
    for (i in 0 until found.length) {
      val attribute = found.item(i) ?: continue
      if (attribute.nodeName == name || attribute.nodeName == local || attribute.localName == local) {
        return attribute.nodeValue.orEmpty()
      }
    }
    return ""
  }

  private fun parseAgentTypes(document: org.w3c.dom.Document): Map<String, String> {
    val map = HashMap<String, String>()
    val nodes = document.getElementsByTagName("*")
    for (i in 0 until nodes.length) {
      val el = nodes.item(i) as? Element ?: continue
      if (!el.tagName.equals("agent", ignoreCase = true) && !el.tagName.endsWith(":agent", ignoreCase = true)) {
        continue
      }
      val id = el.qualified("xml:id").ifEmpty { el.getAttribute("id") }
      val type = el.getAttribute("type").lowercase()
      if (id.isNotEmpty() && type.isNotEmpty()) map[id] = type
    }
    return map
  }

  /**
   * Apple Music / AMLL alternating duet alignment:
   * - `group` agents (`v1000` / `type="group"`) always stay on the lead side (left)
   *   and do NOT affect alternation between solo singers.
   * - First non-group line starts on the right (`alignEnd = true`) if `type="other"`
   *   (e.g. `v2000`), otherwise left.
   * - Each subsequent non-group line flips sides when the agent ID changes and keeps
   *   its side when the same agent continues singing.
   */
  private fun List<TimedLine>.withDuetAlignment(agentTypes: Map<String, String>): List<TimedLine> {
    val distinctNonGroup =
      mapNotNull { timed ->
        val id = timed.agent
        if (id.isEmpty()) return@mapNotNull null
        val type = agentTypes[id]
        if (type == "group" || id.endsWith("1000")) null else id
      }.distinct()
    if (distinctNonGroup.size < 2) return this

    var lastPersonAgentId: String? = null
    var lastPersonIsDuet = false
    return map { timed ->
      val id = timed.agent.ifEmpty { "v1" }
      val type = agentTypes[id]
      val isGroup = type == "group" || id.endsWith("1000")
      val isOther = type == "other" || id.endsWith("2000")
      val alignEnd =
        if (isGroup) {
          false
        } else if (lastPersonAgentId == null) {
          lastPersonAgentId = id
          lastPersonIsDuet = isOther
          lastPersonIsDuet
        } else if (lastPersonAgentId == id) {
          lastPersonIsDuet
        } else {
          lastPersonAgentId = id
          lastPersonIsDuet = !lastPersonIsDuet
          lastPersonIsDuet
        }
      timed.copy(line = timed.line.copy(alignEnd = alignEnd))
    }
  }

  private fun parseHeadTextMap(
    document: org.w3c.dom.Document,
    containerLocalName: String,
  ): Map<String, String> {
    val result = HashMap<String, String>()
    val containers = document.getElementsByTagName("*")
    for (i in 0 until containers.length) {
      val container = containers.item(i) as? Element ?: continue
      val tag = container.tagName
      if (!tag.equals(containerLocalName, ignoreCase = true) &&
        !tag.endsWith(":$containerLocalName", ignoreCase = true)
      ) {
        continue
      }
      val children = container.childNodes
      for (j in 0 until children.length) {
        val textEl = children.item(j) as? Element ?: continue
        val textTag = textEl.tagName
        if (!textTag.equals("text", ignoreCase = true) && !textTag.endsWith(":text", ignoreCase = true)) continue
        val key = textEl.getAttribute("for").trim()
        if (key.isEmpty() || result.containsKey(key)) continue
        val text =
          textEl.textContent
            ?.replace(Regex("\\s+"), " ")
            ?.trim()
            .orEmpty()
        if (text.isNotEmpty()) result[key] = text
      }
    }
    return result
  }

  private fun lineFrom(
    paragraph: Element,
    headTranslations: Map<String, String> = emptyMap(),
    headTransliterations: Map<String, String> = emptyMap(),
  ): TimedLine? {
    val pieces = mutableListOf<Piece>()
    val backing = mutableListOf<Piece>()
    val translations = mutableListOf<String>()
    val romanizations = mutableListOf<String>()
    collect(paragraph, pieces, backing, translations, romanizations)
    var words = mergeIntoWords(pieces)
    var backingWords = mergeIntoWords(backing)
    // A paragraph that is only the backing voice is just a line.
    if (words.isEmpty() && backingWords.isNotEmpty()) {
      words = backingWords
      backingWords = emptyList()
    }
    val agent = paragraph.qualified("ttm:agent")
    val lineKey = paragraph.qualified("itunes:key").trim()
    val section =
      (paragraph.parentNode as? Element)
        ?.qualified("itunes:songPart")
        ?.takeIf { it.isNotBlank() }
    val translation =
      translations
        .joinToString(" ")
        .trim()
        .takeIf { it.isNotEmpty() }
        ?: headTranslations[lineKey]
    val romanization =
      romanizations
        .joinToString(" ")
        .trim()
        .takeIf { it.isNotEmpty() }
        ?: headTransliterations[lineKey]

    if (words.isEmpty()) {
      // Line-synced TTML: a <p> with a stamp and bare text, no spans.
      val text = paragraph.textContent?.trim().orEmpty()
      val begin = time(paragraph.getAttribute("begin")) ?: return null
      if (text.isEmpty()) return null
      val end = time(paragraph.getAttribute("end"))?.takeIf { it > begin } ?: begin
      return TimedLine(
        SyncedLine(
          time = begin,
          line = text,
          endTime = end,
          translation = translation,
          romanization = romanization,
          section = section,
        ),
        end,
        agent,
      )
    }

    // Prefer the paragraph's own stamp: Apple sets it a hair before the first
    // syllable on lines that open with a soft consonant, and that lead-in is
    // when the line should appear.
    val begin = time(paragraph.getAttribute("begin")) ?: words.first().time
    val end =
      time(paragraph.getAttribute("end"))
        ?: (words.lastOrNull()?.let { it.time + 1 } ?: begin)
    val leadEnd = pieces.filterIsInstance<Piece.Timed>().maxOfOrNull { it.end }
    val backingLine =
      unbracketed(backingWords).takeIf { it.isNotEmpty() }?.let { bw ->
        SyncedLine(
          time = bw.first().time,
          line = joinWords(bw),
          words = bw,
          endTime = backing.filterIsInstance<Piece.Timed>().maxOfOrNull { it.end },
        )
      }
    return TimedLine(
      line =
        SyncedLine(
          time = minOf(begin, words.first().time),
          line = joinWords(words),
          words = words,
          translation = translation,
          romanization = romanization,
          endTime = leadEnd ?: end,
          background = backingLine,
          section = section,
        ),
      endMs = maxOf(end, begin),
      agent = agent,
    )
  }

  /** The backing voice is already set apart by size, so the brackets Apple wraps it in go. */
  private fun unbracketed(words: List<SyncedWord>): List<SyncedWord> {
    if (words.isEmpty()) return words
    val last = words.lastIndex
    return words.mapIndexedNotNull { index, word ->
      var text = word.word
      if (index == 0) text = text.trimStart('(', '[')
      if (index == last) text = text.trimEnd(')', ']')
      text.takeIf { it.isNotBlank() }?.let { word.copy(word = it) }
    }
  }

  /**
   * Flattens a paragraph into timed spans and the whitespace between them.
   * Nested spans (Apple wraps background vocals, and occasionally whole
   * phrases, in an outer timed span) recurse to their leaves, so only the
   * innermost timings — the ones actually per-syllable — survive.
   */
  private fun collect(
    node: Node,
    out: MutableList<Piece>,
    backing: MutableList<Piece>,
    translations: MutableList<String>,
    romanizations: MutableList<String>,
  ) {
    val children = node.childNodes
    for (i in 0 until children.length) {
      when (val child = children.item(i)) {
        is Element -> {
          val role = child.qualified("ttm:role")
          if (role == TRANSLATION_ROLE) {
            child.textContent
              ?.trim()
              ?.takeIf { it.isNotEmpty() }
              ?.let(translations::add)
            continue
          }
          if (role == ROMANIZATION_ROLE) {
            child.textContent
              ?.trim()
              ?.takeIf { it.isNotEmpty() }
              ?.let(romanizations::add)
            continue
          }
          val begin = time(child.getAttribute("begin"))
          // Some writers give a span `begin` + `dur` instead of an explicit end.
          val end =
            time(child.getAttribute("end"))
              ?: begin?.let { start -> time(child.getAttribute("dur"))?.let { start + it } }
          if (role == BACKGROUND_ROLE) {
            // The backing voice keeps its own timings rather than being folded
            // into the lead, so the two can overlap.
            if (begin != null && end != null && !hasTimedChild(child)) {
              backing += Piece.Timed(child.textContent.orEmpty(), begin, end)
            } else {
              collect(child, backing, backing, translations, romanizations)
            }
          } else if (begin != null && end != null && !hasTimedChild(child)) {
            out += Piece.Timed(child.textContent.orEmpty(), begin, end)
          } else {
            collect(child, out, backing, translations, romanizations)
          }
        }
        else ->
          if (child.nodeType == Node.TEXT_NODE) {
            val text = child.textContent.orEmpty()
            if (text.isNotEmpty()) out += Piece.Text(text)
          }
      }
    }
  }

  private fun hasTimedChild(element: Element): Boolean {
    val children = element.childNodes
    for (i in 0 until children.length) {
      val child = children.item(i) as? Element ?: continue
      if (child.getAttribute("begin").isNotEmpty() || hasTimedChild(child)) return true
    }
    return false
  }

  /**
   * Preserves per-syllable timings from TTML spans while marking word boundaries
   * with [SyncedWord.startsNewWord]. Adjacent timed spans with no whitespace
   * between them ("sep" + "a" + "ra" + "ted") stay glued as one word visually,
   * while each syllable keeps its own `begin` and `end` timestamps.
   */
  private fun mergeIntoWords(pieces: List<Piece>): List<SyncedWord> {
    val words = mutableListOf<SyncedWord>()
    var sawSpace = true

    pieces.forEach { piece ->
      when (piece) {
        is Piece.Text -> {
          if (piece.text.isBlank()) {
            sawSpace = true
          } else {
            val trimmed = piece.text.trim()
            if (words.isNotEmpty() && !piece.text.first().isWhitespace()) {
              val last = words.last()
              words[words.lastIndex] = last.copy(word = last.word + trimmed)
            }
            if (piece.text.last().isWhitespace()) sawSpace = true
          }
        }
        is Piece.Timed -> {
          if (piece.text.isBlank()) {
            sawSpace = true
            return@forEach
          }
          val leadingSpace = piece.text.first().isWhitespace()
          val trailingSpace = piece.text.last().isWhitespace()
          val clean = piece.text.trim()
          if (clean.isEmpty()) {
            sawSpace = true
            return@forEach
          }
          val startsNew = words.isEmpty() || sawSpace || leadingSpace
          words +=
            SyncedWord(
              time = piece.start,
              word = clean,
              startsNewWord = startsNew,
              endTime = piece.end.takeIf { it > piece.start },
            )
          sawSpace = trailingSpace
        }
      }
    }
    return words
  }

  private fun joinWords(words: List<SyncedWord>): String =
    buildString {
      words.forEachIndexed { index, word ->
        if (index > 0 && word.startsNewWord) append(' ')
        append(word.word)
      }
    }

  /**
   * TTML clock values: `27.395`, `1:05.20`, `1:02:03.4`, or a plain number with
   * an `s`/`ms` unit. Returned in milliseconds.
   */
  internal fun time(value: String?): Int? {
    val raw = value?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    if (raw.endsWith("ms")) return raw.dropLast(2).toDoubleOrNull()?.toInt()
    val stripped = raw.removeSuffix("s")
    val parts = stripped.split(':')
    val seconds =
      when (parts.size) {
        1 -> parts[0].toDoubleOrNull()
        2 -> parts[0].toDoubleOrNull()?.let { m -> parts[1].toDoubleOrNull()?.let { m * 60 + it } }
        3 ->
          parts[0].toDoubleOrNull()?.let { h ->
            parts[1].toDoubleOrNull()?.let { m ->
              parts[2].toDoubleOrNull()?.let { h * 3600 + m * 60 + it }
            }
          }
        else -> null
      } ?: return null
    return (seconds * 1000).toInt()
  }

  private sealed interface Piece {
    data class Text(
      val text: String,
    ) : Piece

    data class Timed(
      val text: String,
      val start: Int,
      val end: Int,
    ) : Piece
  }
}
