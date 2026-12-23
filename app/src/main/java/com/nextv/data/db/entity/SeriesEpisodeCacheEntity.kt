package com.nextv.data.db.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "series_episode_cache")
data class SeriesEpisodeCacheEntity(
    @PrimaryKey
    val tmdbId: Int,
    val totalAiredEpisodes: Int,
    val latestSeasonNumber: Int,
    val latestEpisodeNumber: Int,
    val lastSyncedEpoch: Long,
)
