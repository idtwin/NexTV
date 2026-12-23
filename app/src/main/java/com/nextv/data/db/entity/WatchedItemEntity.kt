package com.nextv.data.db.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "watched_items",
    indices = [
        Index(value = ["tmdbId", "mediaType"]),
        Index(value = ["watchedAtEpoch"]),
    ],
)
data class WatchedItemEntity(
    @PrimaryKey
    val mediaKey: String,
    val tmdbId: Int,
    val mediaType: String,
    val seasonNumber: Int? = null,
    val episodeNumber: Int? = null,
    val watchedAtEpoch: Long,
)
