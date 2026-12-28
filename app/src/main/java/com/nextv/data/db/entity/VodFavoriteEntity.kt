package com.nextv.data.db.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Persisted On-Demand Movie or TV Series saved in the user's watchlist.
 */
@Entity(
    tableName = "vod_favorites",
    indices = [
        Index(value = ["addedAtEpoch"]),
        Index(value = ["tmdbId", "mediaType"]),
    ],
)
data class VodFavoriteEntity(
    @PrimaryKey
    val mediaKey: String,
    val tmdbId: Long,
    val mediaType: String,
    val title: String,
    val posterUrl: String? = null,
    val backdropUrl: String? = null,
    val releaseYear: String? = null,
    val rating: Double? = null,
    val addedAtEpoch: Long,
)

fun normalizeVodMediaType(rawType: String): String =
    when (rawType.trim().lowercase()) {
        "tv", "series" -> "tv"
        else -> "movie"
    }

fun vodMediaKey(mediaType: String, tmdbId: Long): String =
    "${normalizeVodMediaType(mediaType)}:$tmdbId"

fun vodParentSeriesKey(tmdbId: Long): String = "tv:$tmdbId"

fun vodEpisodeWatchlistKey(tmdbId: Long, seasonNumber: Int, episodeNumber: Int): String =
    vodEpisodeWatchlistKeyForSeriesKey(vodParentSeriesKey(tmdbId), seasonNumber, episodeNumber)

fun vodEpisodeWatchlistKeyForSeriesKey(
    seriesMediaKey: String,
    seasonNumber: Int,
    episodeNumber: Int,
): String = "$seriesMediaKey:s$seasonNumber:e$episodeNumber"

fun isEpisodeWatchlistKey(mediaKey: String): Boolean =
    (mediaKey.startsWith("tv:") || mediaKey.startsWith("stremio:tv:")) &&
        mediaKey.contains(":s") &&
        mediaKey.contains(":e")
