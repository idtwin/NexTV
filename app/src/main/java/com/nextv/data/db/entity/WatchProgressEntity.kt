package com.nextv.data.db.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Playback resume position across VOD movies, series episodes, or recent streams.
 */
@Entity(
    tableName = "watch_progress",
    indices = [
        Index(value = ["updatedAtEpoch"]),
    ],
)
data class WatchProgressEntity(
    @PrimaryKey
    val mediaKey: String,
    val mediaType: String,
    val title: String,
    val posterUrl: String? = null,
    val positionMs: Long,
    val durationMs: Long,
    val updatedAtEpoch: Long,
    val isCompleted: Boolean = false,
)
