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
import androidx.room.OnConflictStrategy
import androidx.room.Query
import app.gyrolet.mpvrx.database.entities.RecentlyPlayedEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface RecentlyPlayedDao {
  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insert(recentlyPlayed: RecentlyPlayedEntity)

  @Query("SELECT * FROM RecentlyPlayedEntity WHERE filePath = :filePath LIMIT 1")
  suspend fun getByFilePath(filePath: String): RecentlyPlayedEntity?

  @Query("UPDATE RecentlyPlayedEntity SET timestamp = :timestamp, launchSource = 'normal' WHERE filePath = :filePath")
  suspend fun markLastPlayed(
    filePath: String,
    timestamp: Long,
  )

  // Existing history rows keep their id when they are replayed, while timestamp is refreshed.
  // Recency must therefore be ordered by timestamp (with id only as a deterministic tie-breaker)
  // or the browser can keep highlighting an older row as the current/recently played video.
  @Query("SELECT * FROM RecentlyPlayedEntity ORDER BY timestamp DESC, id DESC LIMIT 1")
  suspend fun getLastPlayed(): RecentlyPlayedEntity?

  @Query("SELECT * FROM RecentlyPlayedEntity ORDER BY timestamp DESC, id DESC LIMIT 1")
  fun observeLastPlayed(): Flow<RecentlyPlayedEntity?>

  @Query(
    """
    SELECT * FROM RecentlyPlayedEntity
    WHERE (launchSource IS NULL OR launchSource = '' OR launchSource = 'normal' OR launchSource = 'playlist' OR launchSource = 'video_list')
    AND (NOT (filePath LIKE '%.m3u%' OR filePath LIKE '%.m3u8%'))
    ORDER BY timestamp DESC, id DESC
    LIMIT 1
  """,
  )
  suspend fun getLastPlayedForHighlight(): RecentlyPlayedEntity?

  @Query(
    """
    SELECT * FROM RecentlyPlayedEntity
    WHERE (launchSource IS NULL OR launchSource = '' OR launchSource = 'normal' OR launchSource = 'playlist' OR launchSource = 'video_list')
    AND (NOT (filePath LIKE '%.m3u%' OR filePath LIKE '%.m3u8%'))
    ORDER BY timestamp DESC, id DESC
    LIMIT 1
  """,
  )
  fun observeLastPlayedForHighlight(): Flow<RecentlyPlayedEntity?>

  @Query(
    """
    SELECT * FROM RecentlyPlayedEntity
    WHERE (NOT (filePath LIKE '%.m3u%' OR filePath LIKE '%.m3u8%'))
    ORDER BY timestamp DESC, id DESC
    LIMIT :limit
  """,
  )
  suspend fun getRecentlyPlayed(limit: Int = 10): List<RecentlyPlayedEntity>

  @Query(
    """
    SELECT * FROM RecentlyPlayedEntity
    WHERE (NOT (filePath LIKE '%.m3u%' OR filePath LIKE '%.m3u8%'))
    ORDER BY timestamp DESC, id DESC
    LIMIT :limit
  """,
  )
  fun observeRecentlyPlayed(limit: Int = 50): Flow<List<RecentlyPlayedEntity>>

  @Query(
    """
    SELECT * FROM RecentlyPlayedEntity
    WHERE launchSource = :launchSource
    AND (NOT (filePath LIKE '%.m3u%' OR filePath LIKE '%.m3u8%'))
    ORDER BY timestamp DESC, id DESC
    LIMIT :limit
  """,
  )
  suspend fun getRecentlyPlayedBySource(
    launchSource: String,
    limit: Int = 10,
  ): List<RecentlyPlayedEntity>

  @Query("DELETE FROM RecentlyPlayedEntity")
  suspend fun clearAll()

  @Query("DELETE FROM RecentlyPlayedEntity WHERE filePath = :filePath")
  suspend fun deleteByFilePath(filePath: String)

  @Query("DELETE FROM RecentlyPlayedEntity WHERE playlistId = :playlistId")
  suspend fun deleteByPlaylistId(playlistId: Int)

  @Query("UPDATE RecentlyPlayedEntity SET filePath = :newPath, fileName = :newFileName WHERE filePath = :oldPath")
  suspend fun updateFilePath(
    oldPath: String,
    newPath: String,
    newFileName: String,
  )

  @Query("UPDATE RecentlyPlayedEntity SET videoTitle = :videoTitle WHERE filePath = :filePath")
  suspend fun updateVideoTitle(
    filePath: String,
    videoTitle: String,
  )

  @Query(
    "UPDATE RecentlyPlayedEntity SET videoTitle = :videoTitle, duration = :duration, fileSize = :fileSize, width = :width, height = :height WHERE filePath = :filePath",
  )
  suspend fun updateVideoMetadata(
    filePath: String,
    videoTitle: String?,
    duration: Long,
    fileSize: Long,
    width: Int,
    height: Int,
  )

  @Query("SELECT COUNT(*) FROM RecentlyPlayedEntity")
  suspend fun getRecentlyPlayedCount(): Int

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertAll(items: List<RecentlyPlayedEntity>)

  /** Newest-first history rows for device sync, capped so a huge history cannot flood the link. */
  @Query("SELECT * FROM RecentlyPlayedEntity ORDER BY timestamp DESC, id DESC LIMIT :limit")
  suspend fun getForSync(limit: Int): List<RecentlyPlayedEntity>

  @Query("SELECT * FROM RecentlyPlayedEntity WHERE fileName = :fileName ORDER BY timestamp DESC, id DESC LIMIT 1")
  suspend fun getNewestByFileName(fileName: String): RecentlyPlayedEntity?
}
