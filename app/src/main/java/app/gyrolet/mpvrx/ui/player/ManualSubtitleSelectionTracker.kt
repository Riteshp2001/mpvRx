/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as published
 * by the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package app.gyrolet.mpvrx.ui.player

/**
 * In-process record of subtitle selections the user made by hand, keyed by media identifier
 * (the PlaybackItem stable id that PlaybackStateEntity rows are also keyed by). This is the
 * subtitle counterpart of [ManualAudioSelectionTracker]: a saved `sid` alone cannot tell
 * "the user chose this track" from "this happened to be playing", and the automatic
 * preferred-language selection in TrackSelector must never override either one by mistake.
 *
 * A mark binds the exact primary/secondary pair the user picked (0 = that slot is off, so a
 * mark of (0, 0) is subtitles turned off by hand). Only the explicit pick actions in
 * PlayerViewModel create a mark. Automatic changes — mpv's preferred-language choice,
 * TrackSelector's correction, a subtitle added automatically — never create one, so a later
 * state save can tell a hand-made choice apart from an automatic result. The save path only
 * persists a mark when the pair current at save time is still the marked pair.
 *
 * A mark also records which load the pick was made in (the PlaybackSession generation at
 * pick time). What carries a pick across loads is the persisted record, applied by the
 * restore; the in-process mark only closes the "already decided" gate for the load the pick
 * was made in — a pick made while that load's restore and subtitle autoload were still
 * running, which the automatic correction must not override. A pick from an earlier load in
 * the same process must not close the gate: when this load's restore did not apply the saved
 * record, the automatic rules decide this open.
 */
internal object ManualSubtitleSelectionTracker {
  private data class Mark(
    val primaryId: Int,
    val secondaryId: Int,
    val generation: Long,
  )

  private val marks = mutableMapOf<String, Mark>()

  @Synchronized
  fun mark(
    identifier: String,
    primaryId: Int,
    secondaryId: Int,
  ) {
    if (identifier.isBlank()) return
    marks[identifier] = Mark(primaryId, secondaryId, PlaybackSession.state.value.generation)
  }

  @Synchronized
  fun markedPair(identifier: String): Pair<Int, Int>? =
    marks[identifier]?.let { it.primaryId to it.secondaryId }

  /**
   * True only when a pick for [identifier] was made during load [generation] itself.
   * Marks from earlier loads in this process do not count (see the class doc).
   */
  @Synchronized
  fun hasMarkForGeneration(
    identifier: String,
    generation: Long,
  ): Boolean = marks[identifier]?.generation == generation
}
