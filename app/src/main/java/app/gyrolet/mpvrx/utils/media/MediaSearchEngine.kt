/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as published
 * by the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package app.gyrolet.mpvrx.utils.media

import app.gyrolet.mpvrx.domain.media.model.Video
import app.gyrolet.mpvrx.domain.media.model.VideoFolder

// Holds pre-processed video data for fast searching
private data class VideoIndex(
  val video: Video,
  val nameLower: String,
  val tokens: List<String>,
)

// Holds pre-processed folder data for fast searching
private data class FolderIndex(
  val folder: VideoFolder,
  val nameLower: String,
  val tokens: List<String>,
)

object MediaSearchEngine {
  // Maps file/folder paths to their pre-processed index data
  private val videoMap = HashMap<String, VideoIndex>()
  private val folderMap = HashMap<String, FolderIndex>()

  // -------------------------
  // INDEXING
  // -------------------------

  /**
   * Builds the search index. Call this ONCE when entering the search screen.
   * Pre-lowercasing and tokenizing here prevents expensive string operations during typing.
   */
  fun buildIndex(
    folders: List<VideoFolder>,
    videosByFolder: Map<String, List<Video>>,
  ) {
    videoMap.clear()
    folderMap.clear()

    for (folder in folders) {
      val searchableText = "${folder.name} ${folder.path}"
      folderMap[folder.path] =
        FolderIndex(
          folder = folder,
          nameLower = searchableText.lowercase(),
          tokens = tokenize(searchableText),
        )

      // Optimization: Skip folders with no videos to save memory and loop time
      val videos = videosByFolder[folder.bucketId] ?: continue
      for (video in videos) {
        val vName = video.displayName
        videoMap[video.path] =
          VideoIndex(
            video = video,
            nameLower = vName.lowercase(),
            tokens = tokenize(vName),
          )
      }
    }
  }

  // -------------------------
  // SEARCH
  // -------------------------

  /**
   * Searches the pre-built index.
   * Matches keywords in any order (see [score]) and filters out zero-score results before
   * sorting to ensure maximum performance on every keystroke.
   */
  fun search(
    query: String,
    limit: Int = 50,
  ): List<Any> {
    if (query.isBlank()) return emptyList()

    val q = query.trim().lowercase()
    val qTokens = tokenize(q)

    // Optimization: Pre-allocate ArrayList capacity to avoid internal array resizing
    val results = ArrayList<Pair<Any, Int>>(videoMap.size + folderMap.size)

    for (folder in folderMap.values) {
      val score = score(folder.nameLower, folder.tokens, q, qTokens)
      if (score > 0) results.add(folder.folder to score)
    }

    for (video in videoMap.values) {
      val score = score(video.nameLower, video.tokens, q, qTokens)
      if (score > 0) results.add(video.video to score)
    }

    // Optimization: Filter out non-matches BEFORE sorting to drastically reduce sort time
    return results
      .filter { it.second > 0 }
      .sortedByDescending { it.second }
      .take(limit)
      .map { it.first }
  }

  /** Searches a supplied video collection using the same fuzzy scoring as global search. */
  fun searchVideos(
    query: String,
    videos: List<Video>,
    limit: Int = 50,
  ): List<Video> {
    if (query.isBlank()) return emptyList()

    val q = query.trim().lowercase()
    val qTokens = tokenize(q)
    return videos
      .map { video ->
        val name = video.displayName.lowercase()
        video to score(name, tokenize(name), q, qTokens)
      }.filter { it.second > 0 }
      .sortedByDescending { it.second }
      .take(limit)
      .map { it.first }
  }

  // -------------------------
  // SCORING & HELPERS
  // -------------------------

  /**
   * Calculates a relevance score.
   * Full-string matches are left-to-right, but individual keywords may match in any order and
   * may skip words in between. Uses early exits to skip unnecessary calculations once a high
   * score is achieved or a match fails.
   */
  private fun score(
    text: String,
    tokens: List<String>,
    query: String,
    qTokens: List<String>,
  ): Int {
    // 1. Exact match: Highest possible score, return immediately
    if (text == query) return 1000

    var score = 0

    // 2. Strict left-to-right prefix match
    if (text.startsWith(query)) {
      score += 200
      // Optimization: If the query is long enough, a prefix match is practically perfect.
      // Skip the heavier token loops entirely to save CPU cycles.
      if (query.length > 3) return score
    }

    // 3. Token matching: every query token must match some title token, in any order, so
    // keywords can skip words and be typed out of order. Exact token beats prefix beats substring.
    val tokenScoreStart = score
    var allTokensMatched = true
    for (qt in qTokens) {
      var best = 0
      for (token in tokens) {
        if (token == qt) {
          best = 80
          break // Move to the next query token
        } else if (token.startsWith(qt)) {
          best = maxOf(best, 40)
        } else if (token.contains(qt)) {
          best = maxOf(best, 20)
        }
      }
      if (best == 0) {
        allTokensMatched = false
        break
      }
      score += best
    }
    if (!allTokensMatched) {
      // A keyword matched no token: drop the partial token score and let only the loose
      // sequential-character match below rescue this candidate (e.g. initials like "bg prb").
      score = tokenScoreStart
    }

    // 4. Sequential character match (fuzzy left-to-right, e.g., "bg prb" matches "big problem")
    if (isSequentialMatch(text, query)) score += 60
    return score
  }

  /**
   * Splits text into searchable tokens.
   * Optimization: split() with vararg chars is significantly faster than Regex.
   */
  private fun tokenize(text: String): List<String> =
    text.lowercase().split(' ', '_', '-', '.', '/').filter { it.isNotEmpty() }

  /**
   * Checks if the query characters appear in the text in the exact same order,
   * even if other characters are between them (e.g., query "bg" matches "biG").
   * Optimization: Cached query.length to avoid repeated property access in the loop.
   */
  private fun isSequentialMatch(
    text: String,
    query: String,
  ): Boolean {
    var i = 0
    val qLen = query.length
    for (c in text) {
      if (i < qLen && c == query[i]) {
        i++
      }
    }
    return i == qLen
  }
}
