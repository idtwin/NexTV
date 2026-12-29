package com.nextv.data.cache

import com.nextv.data.db.entity.normalizeVodMediaType
import com.nextv.data.db.entity.vodMediaKey
import com.nextv.feature.home.HomeOnDemandItem
import com.nextv.feature.vod.VodPosterItem
import com.nextv.feature.vod.formatTmdbRating
import com.nextv.player.PlaybackRequest
import kotlinx.serialization.Serializable

const val STARTUP_SNAPSHOT_SCHEMA_VERSION = 1
const val MAX_SNAPSHOT_HOME_ITEMS = 25
const val MAX_SNAPSHOT_SHELVES = 6
const val MAX_SNAPSHOT_ITEMS_PER_SHELF = 20

@Serializable
data class SnapshotEnvelope<T>(
    val schemaVersion: Int = STARTUP_SNAPSHOT_SCHEMA_VERSION,
    val cachedAtEpochMs: Long,
    val configFingerprint: String,
    val payload: T,
)

data class CachedSnapshot<T>(
    val payload: T,
    val cachedAtEpochMs: Long,
    val configFingerprint: String,
) {
    fun isFresh(nowMs: Long, ttlMs: Long): Boolean =
        ttlMs > 0L && (nowMs - cachedAtEpochMs) in 0L until ttlMs

    fun isStale(nowMs: Long, ttlMs: Long): Boolean = !isFresh(nowMs, ttlMs)
}

@Serializable
data class CachedVodCard(
    val tmdbId: Long,
    val mediaType: String,
    val title: String,
    val posterUrl: String? = null,
    val backdropUrl: String? = null,
    val yearLabel: String? = null,
    val ratingLabel: String? = null,
    val rawRating: Double? = null,
    val overview: String = "",
    val genreNames: List<String> = emptyList(),
    val imdbId: String? = null,
    val stremioId: String? = null,
    val stremioAddonId: String? = null,
    val explicitMediaKey: String? = null,
) {
    fun toVodPosterItem(): VodPosterItem {
        val normalizedType = normalizeVodMediaType(mediaType)
        return VodPosterItem(
            tmdbId = tmdbId,
            mediaType = normalizedType,
            title = title,
            posterUrl = posterUrl,
            backdropUrl = backdropUrl,
            yearLabel = yearLabel,
            ratingLabel = ratingLabel ?: rawRating?.let(::formatTmdbRating),
            rawRating = rawRating,
            overview = overview,
            genreNames = genreNames,
            imdbId = imdbId,
            stremioId = stremioId,
            stremioAddonId = stremioAddonId,
            explicitMediaKey = explicitMediaKey,
        )
    }

    fun toHomeOnDemandItem(): HomeOnDemandItem {
        val normalizedType = normalizeVodMediaType(mediaType)
        val isSeries = normalizedType == "tv"
        val resolvedKey = explicitMediaKey?.takeIf { it.isNotBlank() }
            ?: if (isSeries) "tmdb:tv:$tmdbId" else "tmdb:movie:$tmdbId"
        return HomeOnDemandItem(
            key = resolvedKey,
            tmdbId = tmdbId,
            mediaType = normalizedType,
            title = title,
            mediaTypeLabel = if (isSeries) "SERIES" else "MOVIE",
            yearLabel = yearLabel,
            ratingLabel = ratingLabel ?: rawRating?.let(::formatTmdbRating),
            posterUrl = posterUrl,
            backdropUrl = backdropUrl,
            playbackRequest = PlaybackRequest.VodStream(
                mediaKey = resolvedKey,
                title = title,
                streamUrl = "",
                posterUrl = posterUrl,
                backdropUrl = backdropUrl,
                tmdbId = tmdbId.takeIf { it > 0L },
                resumePositionMs = 0L,
                mediaType = normalizedType,
            ),
            overview = overview,
            genreNames = genreNames,
            rawRating = rawRating,
        )
    }
}

fun VodPosterItem.toCachedVodCard(): CachedVodCard = CachedVodCard(
    tmdbId = tmdbId,
    mediaType = normalizeVodMediaType(mediaType),
    title = title,
    posterUrl = posterUrl,
    backdropUrl = backdropUrl,
    yearLabel = yearLabel,
    ratingLabel = ratingLabel,
    rawRating = rawRating,
    overview = overview,
    genreNames = genreNames,
    imdbId = imdbId,
    stremioId = stremioId,
    stremioAddonId = stremioAddonId,
    explicitMediaKey = explicitMediaKey,
)

fun HomeOnDemandItem.toCachedVodCard(): CachedVodCard = CachedVodCard(
    tmdbId = tmdbId,
    mediaType = normalizeVodMediaType(mediaType),
    title = title,
    posterUrl = posterUrl,
    backdropUrl = backdropUrl,
    yearLabel = yearLabel,
    ratingLabel = ratingLabel,
    rawRating = rawRating,
    overview = overview,
    genreNames = genreNames,
    explicitMediaKey = key.takeIf { it.isNotBlank() } ?: vodMediaKey(mediaType, tmdbId),
)

@Serializable
data class HomeCatalogSnapshot(
    val items: List<CachedVodCard> = emptyList(),
    val topMovieBackdropUrl: String? = null,
    val topMovieOverview: String? = null,
)

@Serializable
data class CachedVodShelf(
    val subcategoryName: String,
    val cachedAtEpochMs: Long,
    val items: List<CachedVodCard> = emptyList(),
    val totalResults: Int = 0,
    val totalPages: Int = 1,
    val supportsPaging: Boolean = true,
)

@Serializable
data class VodHubSnapshot(
    val kindName: String,
    val sourceKey: String = "tmdb",
    val shelves: List<CachedVodShelf> = emptyList(),
)

@Serializable
data class IptvSyncMetaSnapshot(
    val playlistLastSyncedByProfile: Map<String, Long> = emptyMap(),
    val epgLastSyncedByProfile: Map<String, Long> = emptyMap(),
    val headerEpgUrlsByProfile: Map<String, List<String>> = emptyMap(),
)
