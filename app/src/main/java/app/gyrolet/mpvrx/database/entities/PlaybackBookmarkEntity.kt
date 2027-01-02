/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as published
 * by the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package app.gyrolet.mpvrx.database.entities

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import kotlinx.serialization.Serializable

@Serializable
@Entity(
  tableName = "playback_bookmarks",
  foreignKeys = [
    ForeignKey(
      entity = AudiobookTrackEntity::class,
      parentColumns = ["id"],
      childColumns = ["bookTrackId"],
      onDelete = ForeignKey.CASCADE,
    ),
  ],
  indices = [Index(value = ["mediaId"]), Index(value = ["bookTrackId"])],
)
data class PlaybackBookmarkEntity(
  @PrimaryKey(autoGenerate = true) val id: Long = 0,
  val mediaId: String,
  val positionMs: Long,
  val title: String,
  val createdAt: Long = System.currentTimeMillis(),
  val bookTrackId: Long? = null,
) {
  companion object {
    fun audiobookMediaId(bookId: Long): String = "audiobook:$bookId"
  }
}
