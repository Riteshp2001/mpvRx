/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */

package app.gyrolet.mpvrx.ui.player

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** Orders Activity and service saves of the same file, including across queue transitions. */
internal class PlaybackStateWriteCoordinator(
  private val scope: CoroutineScope,
) {
  private data class Entry(
    val captureOrder: Long,
    val pending: Job?,
  )

  private val entries = mutableMapOf<String, Entry>()

  @Synchronized
  fun enqueue(
    snapshot: PlaybackStateSnapshot,
    write: suspend () -> Unit,
  ): Job? {
    val identifier = snapshot.mediaIdentifier
    val previous = entries[identifier]
    // A periodic service capture can be delayed on IO while the Activity captures EOF.
    // Reject it even when the newer write has already completed.
    if (previous != null && snapshot.captureOrder <= previous.captureOrder) return previous.pending

    val job =
      scope.launch(start = CoroutineStart.LAZY) {
        previous?.pending?.join()
        write()
      }
    entries[identifier] = Entry(snapshot.captureOrder, job)
    job.invokeOnCompletion {
      synchronized(this) {
        if (entries[identifier]?.pending === job) {
          entries[identifier] = Entry(snapshot.captureOrder, null)
        }
      }
    }
    job.start()
    return job
  }

  /** A fast re-open must not read a bookmark while the outgoing file's save is pending. */
  suspend fun awaitPending(identifier: String) {
    while (true) {
      val pending = synchronized(this) { entries[identifier]?.pending } ?: return
      pending.join()
    }
  }

  companion object {
    // Writes belong to the playback session, not the lifetime of either UI owner.
    val shared = PlaybackStateWriteCoordinator(CoroutineScope(SupervisorJob() + Dispatchers.IO))
  }
}
