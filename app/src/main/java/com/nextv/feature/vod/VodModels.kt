package com.nextv.feature.vod

import com.nextv.data.db.entity.VodFavoriteEntity
import com.nextv.data.db.entity.normalizeVodMediaType
import com.nextv.data.db.entity.vodMediaKey
import com.nextv.data.metadata.TmdbGenreCatalog
import com.nextv.data.metadata.TmdbMediaSummaryDto
import com.nextv.data.metadata.VodGenreOption

enum class VodCatalogKind(
    val mediaType: String,
    val screenTitle: String,
) {
    MOVIES(mediaType = "movie", screenTitle = "Movies"),
    SERIES(mediaType = "tv", screenTitle = "TV Series"),
}

enum class VodCatalogFilter(
    val label: String,
) {
    TRENDING(label = "Trending"),
    POPULAR(label = "Popular"),
}

enum class VodSortOption(
    val label: String,
    val movieDiscoverSort: String,
    val tvDiscoverSort: String,
) {
    TRENDING(
        label = "Trending",
        movieDiscoverSort = "popularity.desc",
        tvDiscoverSort = "popularity.desc",
    ),
    POPULAR(
        label = "Popular",
        movieDiscoverSort = "popularity.desc",
        tvDiscoverSort = "popularity.desc",
    ),
    TOP_RATED(
        label = "Top Rated",
        movieDiscoverSort = "vote_average.desc",
        tvDiscoverSort = "vote_average.desc",
    ),
    NEWEST(
        label = "Newest",
        movieDiscoverSort = "primary_release_date.desc",
        tvDiscoverSort = "first_air_date.desc",
    ),
}

enum class HomeMediaFilter(val label: String) {
    ALL("All"),
    MOVIES("Movies"),
    SERIES("TV Series"),
}

data class VodFilterState(
    val sort: VodSortOption = VodSortOption.TRENDING,
    val mediaFilter: HomeMediaFilter = HomeMediaFilter.ALL,
    val genreLabel: String = "All",
    val minRating: Double? = null,
) {
    val isDefault: Boolean
        get() = sort == VodSortOption.TRENDING &&
            mediaFilter == HomeMediaFilter.ALL &&
            genreLabel.equals("All", ignoreCase = true) &&
            minRating == null

    fun isDefaultForCatalog(includeMediaFilter: Boolean): Boolean =
        sort == VodSortOption.TRENDING &&
            (!includeMediaFilter || mediaFilter == HomeMediaFilter.ALL) &&
            genreLabel.equals("All", ignoreCase = true) &&
            minRating == null

    fun selectedGenreOption(): VodGenreOption = TmdbGenreCatalog.findBrowseOption(genreLabel)

    fun activeFilterCount(includeMediaFilter: Boolean): Int {
        var count = 0
        if (sort != VodSortOption.TRENDING) count++
        if (includeMediaFilter && mediaFilter != HomeMediaFilter.ALL) count++
        if (!genreLabel.equals("All", ignoreCase = true)) count++
        if (minRating != null) count++
        return count
    }

    fun summaryLabel(includeMediaFilter: Boolean): String {
        val parts = buildList {
            if (includeMediaFilter && mediaFilter != HomeMediaFilter.ALL) {
                add(mediaFilter.label)
            }
            add(sort.label)
            if (!genreLabel.equals("All", ignoreCase = true)) {
                add(genreLabel)
            }
            if (minRating != null) {
                add("★ ${"%.1f".format(java.util.Locale.US, minRating)}+")
            }
        }
        return parts.joinToString(" • ")
    }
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
    val overview: String = "",
    val genreNames: List<String> = emptyList(),
    val progressFraction: Float = 0f,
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
        ?.let { "★ %.1f".format(java.util.Locale.US, it) }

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
        overview = overview?.trim().orEmpty(),
        genreNames = TmdbGenreCatalog.resolveGenreNames(genreIds),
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
