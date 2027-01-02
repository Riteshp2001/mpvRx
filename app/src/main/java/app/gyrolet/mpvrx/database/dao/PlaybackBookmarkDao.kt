/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as published
 * by the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package app.gyrolet.mpvrx.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import app.gyrolet.mpvrx.database.entities.PlaybackBookmarkEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface PlaybackBookmarkDao {
  @Query("SELECT * FROM playback_bookmarks WHERE mediaId = :mediaId ORDER BY positionMs, createdAt")
  fun observe(mediaId: String): Flow<List<PlaybackBookmarkEntity>>

  @Insert
  suspend fun add(bookmark: PlaybackBookmarkEntity): Long

  @Query("UPDATE playback_bookmarks SET title = :title WHERE id = :id")
  suspend fun rename(
    id: Long,
    title: String,
  )

  @Query("DELETE FROM playback_bookmarks WHERE id = :id")
  suspend fun delete(id: Long)

  /** Bookmarks of plain media; audiobook-track bookmarks reference rows that exist only on this device. */
  @Query("SELECT * FROM playback_bookmarks WHERE bookTrackId IS NULL")
  suspend fun getAllForSync(): List<PlaybackBookmarkEntity>

  @Query(
    "SELECT COUNT(*) FROM playback_bookmarks WHERE mediaId = :mediaId AND positionMs = :positionMs AND title = :title",
  )
  suspend fun countMatching(
    mediaId: String,
    positionMs: Long,
    title: String,
  ): Int
}
