/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */

package app.gyrolet.mpvrx.ui.player

/** What resolving one media URI through MediaStore/documents yielded. */
internal data class ResolvedUriMetadata(
  val localPath: String? = null,
  val title: String? = null,
)

/**
 * Process-wide cache of MediaStore resolutions (URI string -> local path/title), filled by
 * bulk prefetch off the main thread (see PlayerActivity's URI warm-up). Publishing a queue
 * used to query MediaStore twice per item on the main thread; now it reads here and only
 * the item about to play is ever resolved synchronously. Entries are intentionally not
 * persisted: a bulk re-query after process death is a handful of chunked queries, and a
 * persisted path could go stale when a file moves.
 */
internal object MediaUriResolutionCache {
  private const val MAX_ENTRIES = 8_192

  private val entries =
    object : LinkedHashMap<String, ResolvedUriMetadata>(1024, 0.75f, true) {
      override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, ResolvedUriMetadata>): Boolean =
        size > MAX_ENTRIES
    }

  @Synchronized
  fun get(uri: String): ResolvedUriMetadata? = entries[uri]

  @Synchronized
  fun put(
    uri: String,
    metadata: ResolvedUriMetadata,
  ) {
    if (metadata.localPath.isNullOrBlank() && metadata.title.isNullOrBlank()) return
    entries[uri] = metadata
  }

  @Synchronized
  fun contains(uri: String): Boolean = entries.containsKey(uri)
}
