/* SPDX-License-Identifier: AGPL-3.0-or-later */
package app.gyrolet.mpvrx.ui.player

enum class PlaybackPhase {
  UNINITIALIZED,
  INITIALIZING,
  IDLE,
  LOADING,
  READY,
  BACKGROUND,
  STOPPING,
  ERROR,
}

/** A verified position restore may reselect the saved track before releasing startup pause. */
internal fun canRestoreSuspendedVideoTrack(
  phase: PlaybackPhase,
  completingPositionRestore: Boolean,
): Boolean =
  phase in setOf(PlaybackPhase.READY, PlaybackPhase.BACKGROUND) ||
    (completingPositionRestore && phase == PlaybackPhase.LOADING)
