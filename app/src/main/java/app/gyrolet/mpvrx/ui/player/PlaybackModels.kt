/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as published
 * by the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package app.gyrolet.mpvrx.ui.player

import android.net.Uri
import androidx.compose.runtime.Immutable
import app.gyrolet.mpvrx.utils.media.HttpUtils
import app.gyrolet.mpvrx.utils.media.fileExtension
import app.gyrolet.mpvrx.utils.storage.FileTypeUtils
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put
import java.net.URI
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.atomic.AtomicLong

private val nextPlaybackQueueEntryId = AtomicLong(1L)

enum class RepeatMode {
  OFF,
  ONE,
  ALL,
}

/** Metadata needed to reopen a saved network item without putting credentials in a URI. */
data class NetworkPlaybackSource(
  val connectionId: Long,
  val relativePath: String,
  /** Size already supplied by a fresh directory listing, or -1 when reopening a saved reference. */
  val fileSize: Long = -1L,
)

/**
 * One self-contained queue item. Keeping these values together prevents URI/title/network path
 * lists from drifting out of alignment when a queue is moved or played in the background.
 */
@Immutable
data class PlaybackItem(
  val stableId: String,
  val originalUri: String,
  val playableUri: String = originalUri,
  val title: String? = null,
  val artist: String? = null,
  val mimeType: String? = null,
  val headers: Map<String, String> = emptyMap(),
  val networkSource: NetworkPlaybackSource? = null,
  val playlistItemId: Int? = null,
  val artworkUri: String? = null,
  val durationSeconds: Int? = null,
  val videoWidth: Int = 0,
  val videoHeight: Int = 0,
  /** File index inside a multi-file torrent; lets a series episode restart its stream. */
  val torrentFileIndex: Int? = null,
  val audiobook: AudiobookPlaybackInfo? = null,
  /** UI identity for this queue entry; copies and moves retain it even for duplicate media. */
  val queueEntryId: Long = nextPlaybackQueueEntryId.getAndIncrement(),
) {
  /** True while this torrent episode still points at its magnet/torrent source instead of a live stream URL. */
  fun requiresTorrentResolution(): Boolean = torrentFileIndex != null && playableUri == originalUri

  companion object {
    fun fromUri(
      uri: String,
      stableId: String? = null,
      playableUri: String = uri,
      title: String? = null,
      artist: String? = null,
      mimeType: String? = null,
      headers: Map<String, String> = emptyMap(),
      networkSource: NetworkPlaybackSource? = null,
      playlistItemId: Int? = null,
      artworkUri: String? = null,
      durationSeconds: Int? = null,
      videoWidth: Int = 0,
      videoHeight: Int = 0,
    ): PlaybackItem =
      PlaybackItem(
        stableId =
          stableId
            ?: networkSource?.let { PlaybackIdentity.forNetwork(it.connectionId, it.relativePath) }
            ?: PlaybackIdentity.forUri(uri),
        originalUri = uri,
        playableUri = playableUri,
        title = title,
        artist = artist,
        mimeType = mimeType,
        headers = headers,
        networkSource = networkSource,
        playlistItemId = playlistItemId,
        artworkUri = artworkUri,
        durationSeconds = durationSeconds,
        videoWidth = videoWidth,
        videoHeight = videoHeight,
      )
  }
}

/** A lazy queue entry may not yet have a name when next/previous selects it. */
internal fun intentTitleForPlaybackSource(
  launchSource: String?,
  currentSource: String?,
  title: String?,
  filename: String?,
): String? {
  if (launchSource == null || launchSource != currentSource) return null
  return sequenceOf(title, filename).firstOrNull { !HttpUtils.isLikelyJunkTitle(it) }
}

internal fun playbackLoadTitle(
  queuedTitle: String?,
  resolvedTitle: String?,
): String? =
  sequenceOf(queuedTitle, resolvedTitle)
    .filterNotNull()
    .firstOrNull { it.isNotBlank() && !it.startsWith("fd://", ignoreCase = true) }

/** Only descriptor transports lose the file name. A configured native title takes precedence. */
internal fun descriptorLoadTitle(
  loadUri: String,
  title: String?,
  configuredTitle: String?,
  configOwnsTitle: Boolean,
): String? =
  title?.takeIf {
    loadUri.startsWith("fd://", ignoreCase = true) &&
      it.isNotBlank() && !it.startsWith("fd://", ignoreCase = true) &&
      configuredTitle.isNullOrBlank() && !configOwnsTitle
  }

/** Wait for both asynchronous option values: the stock format is not a custom title. */
internal fun customMediaTitleFormat(
  format: String?,
  defaultFormat: String?,
): String? = format?.takeIf { defaultFormat != null && it != defaultFormat && it.isNotBlank() }

internal enum class DeclaredPlaybackMediaKind {
  AUDIO,
  VIDEO,
  UNKNOWN,
}

internal fun PlaybackItem.declaredMediaKind(): DeclaredPlaybackMediaKind {
  if (mimeType?.startsWith("audio/", ignoreCase = true) == true) return DeclaredPlaybackMediaKind.AUDIO
  if (mimeType?.startsWith("video/", ignoreCase = true) == true) return DeclaredPlaybackMediaKind.VIDEO
  if (HttpUtils.isMusicStreamingUrl(originalUri) ||
    HttpUtils.isMusicStreamingUrl(playableUri) ||
    HttpUtils.isDirectRadioUrl(Uri.parse(originalUri)) ||
    (playableUri != originalUri && HttpUtils.isDirectRadioUrl(Uri.parse(playableUri)))
  ) {
    return DeclaredPlaybackMediaKind.AUDIO
  }

  val extensions =
    sequenceOf(originalUri, playableUri, title)
      .filterNotNull()
      .map(String::fileExtension)
      .filter(String::isNotBlank)
      .toSet()
  if (extensions.any(FileTypeUtils.VIDEO_EXTENSIONS::contains)) return DeclaredPlaybackMediaKind.VIDEO
  if (extensions.any(FileTypeUtils.AUDIO_EXTENSIONS::contains)) return DeclaredPlaybackMediaKind.AUDIO
  if (sequenceOf(originalUri, playableUri).any { candidate ->
      candidate.contains("/Audio/", ignoreCase = true) ||
        candidate.contains("includeItemTypes=Audio", ignoreCase = true)
    }
  ) {
    return DeclaredPlaybackMediaKind.AUDIO
  }
  return DeclaredPlaybackMediaKind.UNKNOWN
}

/**
 * A disc image that [loadUri], the URI given to mpv, no longer names, e.g. a content:// file opened
 * as fd://N. Paths that keep the name are left to mpv's own disc probing, which prefers DVD-Audio
 * on hybrid discs.
 */
internal fun PlaybackItem.isIsoWithoutIsoUri(loadUri: String): Boolean =
  !loadUri.endsWith(".iso", ignoreCase = true) &&
    sequenceOf(
      originalUri,
      playableUri,
      title,
    ).filterNotNull().any { it.fileExtension().equals("iso", ignoreCase = true) }

data class AudiobookPlaybackInfo(
  val bookId: Long,
  val trackId: Long,
)

internal fun PlaybackItem.isDefinitelyAudioOnly(): Boolean = declaredMediaKind() == DeclaredPlaybackMediaKind.AUDIO

internal enum class PlaybackVideoSelection {
  DISABLED,
  IMMEDIATE,
}

internal fun PlaybackItem.videoSelection(): PlaybackVideoSelection =
  when (declaredMediaKind()) {
    DeclaredPlaybackMediaKind.AUDIO -> PlaybackVideoSelection.DISABLED
    DeclaredPlaybackMediaKind.VIDEO,
    DeclaredPlaybackMediaKind.UNKNOWN,
    -> PlaybackVideoSelection.IMMEDIATE
  }

data class PlaybackQueueState(
  val items: List<PlaybackItem> = emptyList(),
  val currentIndex: Int = -1,
  val isExplicitQueue: Boolean = false,
  val isM3u: Boolean = false,
  val repeatMode: RepeatMode = RepeatMode.OFF,
  val shuffleEnabled: Boolean = false,
  val shuffleOrder: List<Int> = emptyList(),
  val shufflePosition: Int = -1,
) {
  val currentItem: PlaybackItem?
    get() = items.getOrNull(currentIndex)

  val hasItems: Boolean
    get() = items.isNotEmpty()

  internal val playbackMode: QueuePlaybackMode
    get() =
      if (shuffleEnabled) {
        QueuePlaybackMode.SHUFFLE
      } else {
        when (repeatMode) {
          RepeatMode.OFF -> QueuePlaybackMode.OFF
          RepeatMode.ALL -> QueuePlaybackMode.REPEAT_ALL
          RepeatMode.ONE -> QueuePlaybackMode.REPEAT_ONE
        }
      }
}

internal enum class QueuePlaybackMode(
  val repeatMode: RepeatMode,
  val shuffleEnabled: Boolean = false,
) {
  OFF(RepeatMode.OFF),
  REPEAT_ALL(RepeatMode.ALL),
  REPEAT_ONE(RepeatMode.ONE),
  SHUFFLE(RepeatMode.OFF, shuffleEnabled = true),
}

internal object PlaybackQueueReducer {
  fun replace(
    previous: PlaybackQueueState,
    items: List<PlaybackItem>,
    requestedIndex: Int,
    isExplicitQueue: Boolean,
    isM3u: Boolean,
  ): PlaybackQueueState {
    if (items.isEmpty()) {
      return previous.copy(
        items = emptyList(),
        currentIndex = -1,
        isExplicitQueue = false,
        isM3u = false,
        shuffleOrder = emptyList(),
        shufflePosition = -1,
      )
    }

    val index = requestedIndex.coerceIn(items.indices)
    return rebuildShuffle(
      previous.copy(
        items = items.toList(),
        currentIndex = index,
        isExplicitQueue = isExplicitQueue,
        isM3u = isM3u,
      ),
    )
  }

  fun select(
    previous: PlaybackQueueState,
    index: Int,
  ): PlaybackQueueState? {
    if (index !in previous.items.indices) return null
    val selected = previous.copy(currentIndex = index)
    if (!selected.shuffleEnabled) return selected

    val existingPosition = selected.shuffleOrder.indexOf(index)
    return if (existingPosition >= 0) {
      selected.copy(shufflePosition = existingPosition)
    } else {
      rebuildShuffle(selected)
    }
  }

  fun move(
    previous: PlaybackQueueState,
    from: Int,
    to: Int,
  ): PlaybackQueueState? {
    if (from !in previous.items.indices || to !in previous.items.indices) return null
    if (from == to) return previous

    val reordered = previous.items.toMutableList()
    reordered.add(to, reordered.removeAt(from))
    val newCurrentIndex =
      when {
        from == previous.currentIndex -> to
        from < previous.currentIndex && to >= previous.currentIndex -> previous.currentIndex - 1
        from > previous.currentIndex && to <= previous.currentIndex -> previous.currentIndex + 1
        else -> previous.currentIndex
      }

    return rebuildShuffle(previous.copy(items = reordered, currentIndex = newCurrentIndex))
  }

  fun insertNext(
    previous: PlaybackQueueState,
    additions: List<PlaybackItem>,
  ): PlaybackQueueState? = insert(previous, additions, playNext = true)

  fun append(
    previous: PlaybackQueueState,
    additions: List<PlaybackItem>,
  ): PlaybackQueueState? = insert(previous, additions, playNext = false)

  fun remove(
    previous: PlaybackQueueState,
    index: Int,
  ): PlaybackQueueState? {
    if (index !in previous.items.indices) return null
    val items = previous.items.toMutableList()
    items.removeAt(index)
    val newCurrentIndex =
      if (items.isEmpty()) {
        -1
      } else {
        when {
          index == previous.currentIndex -> previous.currentIndex.coerceIn(0, items.lastIndex)
          index < previous.currentIndex -> previous.currentIndex - 1
          else -> previous.currentIndex
        }
      }
    return previous.copy(
      items = items.toList(),
      currentIndex = newCurrentIndex,
      shuffleOrder = emptyList(),
      shufflePosition = -1,
    )
  }

  fun setRepeatMode(
    previous: PlaybackQueueState,
    repeatMode: RepeatMode,
  ): PlaybackQueueState = previous.copy(repeatMode = repeatMode)

  fun setShuffleEnabled(
    previous: PlaybackQueueState,
    enabled: Boolean,
  ): PlaybackQueueState =
    if (previous.shuffleEnabled == enabled) {
      previous
    } else if (enabled) {
      rebuildShuffle(previous.copy(shuffleEnabled = true))
    } else {
      previous.copy(
        shuffleEnabled = false,
        shuffleOrder = emptyList(),
        shufflePosition = -1,
      )
    }

  fun cyclePlaybackMode(previous: PlaybackQueueState): PlaybackQueueState? {
    val item = previous.currentItem ?: return null
    if (item.audiobook != null) return null
    val hasPlaylist = previous.isExplicitQueue
    val nextMode =
      when (previous.playbackMode) {
        QueuePlaybackMode.OFF -> if (hasPlaylist) QueuePlaybackMode.REPEAT_ALL else QueuePlaybackMode.REPEAT_ONE
        QueuePlaybackMode.REPEAT_ALL -> QueuePlaybackMode.REPEAT_ONE
        QueuePlaybackMode.REPEAT_ONE -> if (hasPlaylist) QueuePlaybackMode.SHUFFLE else QueuePlaybackMode.OFF
        QueuePlaybackMode.SHUFFLE -> QueuePlaybackMode.OFF
      }
    return setShuffleEnabled(setRepeatMode(previous, nextMode.repeatMode), nextMode.shuffleEnabled)
  }

  fun next(previous: PlaybackQueueState): PlaybackQueueState? = advance(previous, forward = true)

  fun previous(previous: PlaybackQueueState): PlaybackQueueState? = advance(previous, forward = false)

  fun hasNext(previous: PlaybackQueueState): Boolean = peek(previous, forward = true) != null

  fun hasPrevious(previous: PlaybackQueueState): Boolean = peek(previous, forward = false) != null

  fun peekNext(previous: PlaybackQueueState): PlaybackItem? = peek(previous, forward = true)

  fun peekPrevious(previous: PlaybackQueueState): PlaybackItem? = peek(previous, forward = false)

  private fun advance(
    previous: PlaybackQueueState,
    forward: Boolean,
  ): PlaybackQueueState? {
    if (previous.items.isEmpty()) return null

    val prepared =
      if (previous.shuffleEnabled && previous.shuffleOrder.size != previous.items.size) {
        rebuildShuffle(previous)
      } else {
        previous
      }

    val nextIndex = peekIndex(prepared, forward) ?: return null
    return if (prepared.shuffleEnabled) {
      prepared.copy(
        currentIndex = prepared.shuffleOrder[nextIndex],
        shufflePosition = nextIndex,
      )
    } else {
      prepared.copy(currentIndex = nextIndex)
    }
  }

  private fun peek(
    previous: PlaybackQueueState,
    forward: Boolean,
  ): PlaybackItem? {
    if (previous.items.isEmpty()) return null
    val prepared =
      if (previous.shuffleEnabled && previous.shuffleOrder.size != previous.items.size) {
        rebuildShuffle(previous)
      } else {
        previous
      }
    val nextIndex = peekIndex(prepared, forward) ?: return null
    val itemIndex = if (prepared.shuffleEnabled) prepared.shuffleOrder[nextIndex] else nextIndex
    return prepared.items.getOrNull(itemIndex)
  }

  private fun peekIndex(
    state: PlaybackQueueState,
    forward: Boolean,
  ): Int? {
    val position = if (state.shuffleEnabled) state.shufflePosition else state.currentIndex
    val lastIndex = if (state.shuffleEnabled) state.shuffleOrder.lastIndex else state.items.lastIndex
    if (position !in 0..lastIndex) return null

    return if (forward) {
      when {
        position < lastIndex -> position + 1
        state.repeatMode == RepeatMode.ALL -> 0
        else -> null
      }
    } else {
      when {
        position > 0 -> position - 1
        state.repeatMode == RepeatMode.ALL -> lastIndex
        else -> null
      }
    }
  }

  private fun insert(
    previous: PlaybackQueueState,
    additions: List<PlaybackItem>,
    playNext: Boolean,
  ): PlaybackQueueState? {
    if (additions.isEmpty() || previous.currentIndex !in previous.items.indices) return null

    if (!previous.shuffleEnabled) {
      val insertionIndex = if (playNext) previous.currentIndex + 1 else previous.items.size
      val items = previous.items.toMutableList().apply { addAll(insertionIndex, additions) }
      return previous.copy(
        items = items,
        isExplicitQueue = true,
        isM3u = false,
      )
    }

    val prepared =
      if (previous.shuffleOrder.size == previous.items.size) {
        previous
      } else {
        rebuildShuffle(previous)
      }
    val firstAddedIndex = prepared.items.size
    val addedIndexes = additions.indices.map { firstAddedIndex + it }
    val insertionPosition =
      if (playNext) {
        (prepared.shufflePosition + 1).coerceIn(0, prepared.shuffleOrder.size)
      } else {
        prepared.shuffleOrder.size
      }
    val shuffleOrder = prepared.shuffleOrder.toMutableList().apply { addAll(insertionPosition, addedIndexes) }
    return prepared.copy(
      items = prepared.items + additions,
      isExplicitQueue = true,
      isM3u = false,
      shuffleOrder = shuffleOrder,
    )
  }

  private fun rebuildShuffle(state: PlaybackQueueState): PlaybackQueueState {
    if (!state.shuffleEnabled || state.items.isEmpty()) {
      return state.copy(shuffleOrder = emptyList(), shufflePosition = -1)
    }
    val currentIndex = state.currentIndex.coerceIn(state.items.indices)
    val remaining =
      state.items.indices
        .filter { it != currentIndex }
        .shuffled()
    return state.copy(
      currentIndex = currentIndex,
      shuffleOrder = listOf(currentIndex) + remaining,
      shufflePosition = 0,
    )
  }
}

/**
 * The script bridge controls only mpvRx's temporary playback queue, not mpv's native playlist
 * or database playlists. A revision describes row identities/order and the selected row,
 * not incidental metadata backfills. Identical media can have different queue entry IDs.
 */
internal object ScriptQueueCommands {
  private const val MAX_REQUEST_LENGTH = 4096
  private const val DEFAULT_PAGE_SIZE = 100
  private const val MAX_PAGE_SIZE = 500

  data class Outcome(
    val response: String,
    val updatedQueue: PlaybackQueueState? = null,
  )

  fun execute(
    raw: String,
    queue: PlaybackQueueState,
    generation: Long,
    loadedEntryId: Long?,
  ): Outcome {
    val request = parse(raw)
    val id = request?.string("id")?.takeIf { it.isNotBlank() && it.length <= 128 }
    val action = request?.string("action")
    val revision = revision(queue)
    val restriction = restriction(queue, loadedEntryId)

    fun rejected(error: String) = Outcome(errorResponse(id, error))

    if (request == null || id == null || action == null) return rejected("invalid_request")
    if (action !in setOf("list", "remove", "clear")) return rejected("unknown_action")
    val offset = request.int("offset", 0) ?: return rejected("invalid_page")
    val limit = request.int("limit", DEFAULT_PAGE_SIZE) ?: return rejected("invalid_page")
    if (offset < 0 || limit !in 1..MAX_PAGE_SIZE) return rejected("invalid_page")

    fun success(
      next: PlaybackQueueState,
      changed: Boolean,
    ): Outcome =
      Outcome(
        buildJsonObject {
          put("id", id)
          put("ok", true)
          put("changed", changed)
          put(
            "queue",
            snapshot(next, generation, loadedEntryId, offset, limit, if (changed) revision(next) else revision),
          )
        }.toString(),
        updatedQueue = next.takeIf { changed },
      )

    if (action == "list") return success(queue, changed = false)
    // The caller must commit against the exact generation and queue it inspected.
    if (request.string("generation") != generation.toString() || request.string("revision") != revision) {
      return rejected("stale_queue")
    }
    restriction?.let { return rejected(it) }

    val removeIndex =
      if (action == "remove") {
        when {
          request.containsKey("entryId") && !request.containsKey("index") -> {
            val rowId =
              request.string("entryId")?.toLongOrNull()?.takeIf { it > 0L }
                ?: return rejected("invalid_target")
            val matches = queue.items.indices.filter { queue.items[it].queueEntryId == rowId }
            matches.singleOrNull() ?: return rejected("invalid_target")
          }
          request.containsKey("index") && !request.containsKey("entryId") -> {
            val index = request.int("index", -1) ?: return rejected("invalid_target")
            index.takeIf { it in queue.items.indices } ?: return rejected("invalid_target")
          }
          else -> return rejected("invalid_target")
        }
      } else {
        if (request.containsKey("entryId") || request.containsKey("index")) return rejected("invalid_target")
        null
      }

    if (removeIndex == queue.currentIndex) return rejected("current_item")
    val remainingIndexes =
      if (action == "clear") {
        listOf(queue.currentIndex)
      } else {
        queue.items.indices.filterNot { it == removeIndex }
      }
    if (remainingIndexes.size == queue.items.size) return success(queue, changed = false)

    // The saved playlist is never edited by a script. Detach its database row IDs from the
    // modified temporary queue so subsequent transport operations do not edit the saved list.
    val remaining = remainingIndexes.map { queue.items[it].copy(playlistItemId = null) }
    val currentIndex = remainingIndexes.indexOf(queue.currentIndex)
    val oldToNew = remainingIndexes.withIndex().associate { (new, old) -> old to new }
    val shuffleOrder =
      if (queue.shuffleEnabled && queue.shuffleOrder.size == queue.items.size) {
        queue.shuffleOrder.mapNotNull(oldToNew::get)
      } else {
        emptyList()
      }
    val next =
      queue.copy(
        items = remaining,
        currentIndex = currentIndex,
        shuffleOrder = shuffleOrder,
        shufflePosition = shuffleOrder.indexOf(currentIndex),
      )
    return success(next, changed = true)
  }

  fun busyResponse(raw: String): String =
    errorResponse(parse(raw)?.string("id")?.takeIf { it.isNotBlank() && it.length <= 128 }, "busy")

  fun matchesRequest(
    left: String?,
    right: String,
  ): Boolean {
    if (left == null) return false
    if (left == right) return true
    val parsed = parse(left) ?: return false
    return parsed == parse(right)
  }

  private fun restriction(
    queue: PlaybackQueueState,
    loadedEntryId: Long?,
  ): String? =
    when {
      queue.isM3u || queue.items.any { it.audiobook != null } -> "protected_queue"
      !queue.isExplicitQueue || queue.currentItem == null -> "no_playlist"
      loadedEntryId == null || queue.currentItem?.queueEntryId != loadedEntryId -> "not_ready"
      else -> null
    }

  private fun snapshot(
    queue: PlaybackQueueState,
    generation: Long,
    loadedEntryId: Long?,
    offset: Int,
    limit: Int,
    revision: String,
  ): JsonObject {
    val restriction = restriction(queue, loadedEntryId)
    val start = offset.coerceAtMost(queue.items.size)
    val end = start + limit.coerceAtMost(queue.items.size - start)
    return buildJsonObject {
      put("generation", generation.toString())
      put("revision", revision)
      put("mutable", restriction == null)
      restriction?.let { put("restriction", it) }
      put("count", queue.items.size)
      put("currentIndex", queue.currentIndex)
      put("offset", start)
      put(
        "entries",
        buildJsonArray {
          for (index in start until end) {
            val item = queue.items[index]
            add(
              buildJsonObject {
                put("entryId", item.queueEntryId.toString())
                put("index", index)
                put("current", index == queue.currentIndex)
                // No original/playable URI, headers, metadata credentials, or connection details.
                item.title
                  ?.takeIf {
                    it != item.originalUri && it != item.playableUri &&
                      !it.contains("://") && !it.contains('?') &&
                      !it.startsWith("/") && !it.contains('\\')
                  }?.take(256)
                  ?.let { put("title", it) }
              },
            )
          }
        },
      )
    }
  }

  private fun revision(queue: PlaybackQueueState): String =
    MessageDigest
      .getInstance("SHA-256")
      .digest(
        buildString {
          append(queue.currentIndex).append(':')
          append(queue.isExplicitQueue).append(':').append(queue.isM3u).append(':')
          queue.items.forEach { append(it.queueEntryId).append(',') }
        }.toByteArray(Charsets.UTF_8),
      ).joinToString("") { (it.toInt() and 0xff).toString(16).padStart(2, '0') }

  private fun parse(raw: String): JsonObject? {
    if (raw.length > MAX_REQUEST_LENGTH) return null

    fun decode(value: String) = runCatching { Json.parseToJsonElement(value) }.getOrNull()
    var current = raw.trim()
    repeat(3) {
      when (val parsed = decode(current)) {
        is JsonObject -> return parsed
        is JsonPrimitive -> {
          if (!parsed.isString) return null
          current = parsed.content.trim()
        }
        else -> {
          // Some native builds strip outer quotes from an escaped JSON string.
          if (!current.startsWith("{") || !current.endsWith("}") || !current.contains('\\')) return null
          val wrapped = decode("\"$current\"") as? JsonPrimitive ?: return null
          current = wrapped.content.trim()
        }
      }
    }
    return null
  }

  private fun JsonObject.string(key: String): String? = (get(key) as? JsonPrimitive)?.takeIf { it.isString }?.content

  private fun JsonObject.int(
    key: String,
    default: Int,
  ): Int? = if (key !in this) default else (get(key) as? JsonPrimitive)?.takeUnless { it.isString }?.intOrNull

  private fun errorResponse(
    id: String?,
    error: String,
  ): String =
    buildJsonObject {
      put("id", id.orEmpty())
      put("ok", false)
      put("error", error)
    }.toString()
}

object PlaybackIdentity {
  private const val VERSION_PREFIX = "media:v2:"

  fun forNetwork(
    connectionId: Long,
    relativePath: String,
  ): String = digest("network\u0000$connectionId\u0000${normalizeNetworkPath(relativePath)}")

  fun forUri(uri: String): String = digest("uri\u0000${canonicalizeUri(uri)}")

  /** Gives every URI representation of the same local file one playback-state key. */
  fun forLocalPath(path: String): String = digest("local\u0000${normalizeLocalPath(path)}")

  fun forTorrent(
    infoHash: String,
    fileIndex: Int,
  ): String = digest("torrent\u0000${infoHash.trim().lowercase(Locale.ROOT)}\u0000$fileIndex")

  private fun digest(value: String): String {
    val bytes = MessageDigest.getInstance("SHA-256").digest(value.toByteArray(Charsets.UTF_8))
    return VERSION_PREFIX +
      bytes.joinToString(separator = "") { byte ->
        (byte.toInt() and 0xff).toString(16).padStart(2, '0')
      }
  }

  private fun normalizeNetworkPath(path: String): String {
    val normalized =
      path.replace('\\', '/').split('/').fold(mutableListOf<String>()) { parts, part ->
        when (part) {
          "", "." -> Unit
          ".." -> if (parts.isNotEmpty()) parts.removeAt(parts.lastIndex)
          else -> parts += part
        }
        parts
      }
    return normalized.joinToString("/")
  }

  private fun normalizeLocalPath(path: String): String =
    runCatching { URI(null, null, path.replace('\\', '/'), null).normalize().path }
      .getOrDefault(path.replace('\\', '/'))
      .trim()

  private fun canonicalizeUri(raw: String): String {
    val parsed = runCatching { URI(raw) }.getOrNull() ?: return raw.trim()
    val scheme = parsed.scheme?.lowercase(Locale.ROOT)
    if (scheme != "http" && scheme != "https") return parsed.normalize().toString()

    val host = parsed.host?.lowercase(Locale.ROOT)
    val port =
      parsed.port.takeUnless { port ->
        port == -1 || (scheme == "http" && port == 80) || (scheme == "https" && port == 443)
      } ?: -1
    return runCatching {
      URI(
        scheme,
        null,
        host,
        port,
        parsed.path.ifBlank { "/" },
        parsed.query,
        null,
      ).normalize().toString()
    }.getOrDefault(raw.trim())
  }
}
