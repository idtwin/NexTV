package com.nextv.feature.vod

import com.nextv.data.db.entity.VodFavoriteEntity
import com.nextv.data.db.entity.normalizeVodMediaType
import com.nextv.data.db.entity.vodMediaKey
import com.nextv.data.metadata.TmdbMediaSummaryDto

enum class VodCatalogKind(
    val mediaType: String,
    val screenTitle: String,
) {
    MOVIES(mediaType = "movie", screenTitle = "On-Demand Movies (Debrid)"),
    SERIES(mediaType = "tv", screenTitle = "TV Series"),
}

enum class VodCatalogFilter(
    val label: String,
) {
    TRENDING(label = "Trending"),
    POPULAR(label = "Popular"),
}

data class VodPosterItem(
    val tmdbId: Long,
    val mediaType: String,
    val title: String,
    val posterUrl: String?,
    val backdropUrl: String?,
    val yearLabel: String?,
    val ratingLabel: String?,
    val rawRating: Double? = null,
) {
    val mediaKey: String
        get() = vodMediaKey(mediaType, tmdbId)

    val typeBadgeLabel: String
        get() = if (normalizeVodMediaType(mediaType) == "tv") "SERIES" else "MOVIE"
}

fun extractReleaseYear(rawDate: String?): String? =
    rawDate
        ?.trim()
        ?.take(4)
        ?.takeIf { it.length == 4 && it.all(Char::isDigit) }

fun formatTmdbRating(voteAverage: Double): String? =
    voteAverage
        .takeIf { it > 0.0 }
        ?.let { "★ %.1f".format(it) }

fun TmdbMediaSummaryDto.toVodPosterItem(forcedMediaType: String? = null): VodPosterItem {
    val inferred = forcedMediaType
        ?: mediaType
        ?: if (title.isNullOrBlank() && !name.isNullOrBlank()) "tv" else "movie"
    val normalizedType = normalizeVodMediaType(inferred)
    return VodPosterItem(
        tmdbId = id,
        mediaType = normalizedType,
        title = displayTitle.ifBlank { "Untitled" },
        posterUrl = posterUrl,
        backdropUrl = backdropUrl,
        yearLabel = extractReleaseYear(releaseDate ?: firstAirDate),
        ratingLabel = formatTmdbRating(voteAverage),
        rawRating = voteAverage.takeIf { it > 0.0 },
    )
}

fun VodFavoriteEntity.toVodPosterItem(): VodPosterItem =
    VodPosterItem(
        tmdbId = tmdbId,
        mediaType = normalizeVodMediaType(mediaType),
        title = title,
        posterUrl = posterUrl,
        backdropUrl = backdropUrl,
        yearLabel = releaseYear,
        ratingLabel = rating?.let(::formatTmdbRating),
        rawRating = rating,
    )

fun formatFileSizeBytes(bytes: Long): String {
    if (bytes <= 0L) return ""
    val gb = 1024.0 * 1024.0 * 1024.0
    val mb = 1024.0 * 1024.0
    return when {
        bytes >= gb -> "%.2f GB".format(bytes / gb)
        bytes >= mb -> "%.0f MB".format(bytes / mb)
        else -> "${(bytes / 1024L).coerceAtLeast(1L)} KB"
    }
}
