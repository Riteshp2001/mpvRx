/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as published
 * by the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package app.gyrolet.mpvrx.ui.player

import app.gyrolet.mpvrx.domain.playbackstate.repository.PlaybackStateRepository
import app.gyrolet.mpvrx.preferences.PlayerPreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.koin.core.context.GlobalContext

/**
 * Decides whether an audio file resumes from its saved position, following the
 * "Resume audio position" setting ([AudioResumeMode]). Songs read their position from the
 * playback state store; audiobooks keep their own progress in [AudiobookPlayback], which asks
 * this policy before restoring it.
 */
internal object AudioResumePolicy {
  /** Positions this close to the start are treated as "not played yet". */
  private const val MIN_RESUME_SECONDS = 3

  private val preferences by lazy { GlobalContext.get().get<PlayerPreferences>() }
  private val playbackStateRepository by lazy { GlobalContext.get().get<PlaybackStateRepository>() }

  fun mode(): AudioResumeMode = preferences.audioResumeMode.get()

  /**
   * True when this item may resume: audio only, and its kind is enabled by the setting.
   * [forceResume] is for launches that are themselves an explicit resume request (the
   * history/FAB "Resume last audio"): the user already asked to continue this exact file, so
   * the kind gate — which exists to keep ordinary song taps starting at the beginning — must
   * not override it. Plain long-form audio (a long audio-story mp3) is not an imported
   * audiobook, so without this it could never resume under the Audiobooks mode (#1204).
   */
  fun resumes(
    item: PlaybackItem?,
    forceResume: Boolean = false,
  ): Boolean {
    if (item == null || !item.isDefinitelyAudioOnly()) return false
    if (forceResume) return true
    return when (mode()) {
      AudioResumeMode.PlayFromStart -> false
      AudioResumeMode.Always -> true
      AudioResumeMode.Audiobooks -> item.audiobook != null
      AudioResumeMode.Songs -> item.audiobook == null
    }
  }

  /** Saved song position in seconds, or null when this item must start at the beginning. */
  suspend fun savedSongPositionSeconds(
    item: PlaybackItem,
    forceResume: Boolean = false,
  ): Double? {
    if (item.audiobook != null || item.stableId.isBlank() || !resumes(item, forceResume)) return null
    val state = playbackStateRepository.getVideoDataByTitle(item.stableId) ?: return null
    return state.lastPosition.takeIf { it > MIN_RESUME_SECONDS }?.toDouble()
  }

  /**
   * [savedSongPositionSeconds] for synchronous load paths (the mini player's plain
   * [PlaybackSession.load]). The single indexed row read runs on the IO dispatcher while the
   * caller waits, mirroring how PlaybackSession resolves its network source.
   */
  fun savedSongPositionSecondsBlocking(
    item: PlaybackItem,
    forceResume: Boolean = false,
  ): Double? =
    runBlocking { withContext(Dispatchers.IO) { savedSongPositionSeconds(item, forceResume) } }
}
