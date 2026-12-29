package com.nextv.feature.vod

import com.nextv.data.addons.StremioCatalogOption
import com.nextv.data.addons.StremioMetaPreview
import com.nextv.data.db.entity.VodFavoriteEntity
import com.nextv.data.db.entity.normalizeVodMediaType
import com.nextv.data.db.entity.vodMediaKey
import com.nextv.data.metadata.SeasonalCollection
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
    val dropdownLabel: String,
    val movieDiscoverSort: String,
    val tvDiscoverSort: String,
) {
    TRENDING(
        label = "Trending",
        dropdownLabel = "Trending Today",
        movieDiscoverSort = "popularity.desc",
        tvDiscoverSort = "popularity.desc",
    ),
    POPULAR(
        label = "Popular",
        dropdownLabel = "Most Popular",
        movieDiscoverSort = "popularity.desc",
        tvDiscoverSort = "popularity.desc",
    ),
    TOP_RATED(
        label = "Top Rated",
        dropdownLabel = "Top Rated",
        movieDiscoverSort = "vote_average.desc",
        tvDiscoverSort = "vote_average.desc",
    ),
    NEWEST(
        label = "Newest",
        dropdownLabel = "Newest Releases",
        movieDiscoverSort = "primary_release_date.desc",
        tvDiscoverSort = "first_air_date.desc",
    ),
    MOST_VOTED(
        label = "Most Voted",
        dropdownLabel = "Most Voted",
        movieDiscoverSort = "vote_count.desc",
        tvDiscoverSort = "vote_count.desc",
    ),
}

sealed interface VodCatalogSource {
    val key: String
    val label: String

    data object TmdbDiscover : VodCatalogSource {
        override val key: String = "tmdb"
        override val label: String = "TMDB Discover (Built-in)"
    }

    data class StremioCatalog(
        val option: StremioCatalogOption,
    ) : VodCatalogSource {
        override val key: String get() = option.key
        override val label: String get() = option.displayLabel
    }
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
    val seasonalCollection: SeasonalCollection = SeasonalCollection.NONE,
    val selectedGenres: Set<String> = emptySet(),
    val catalogSource: VodCatalogSource = VodCatalogSource.TmdbDiscover,
    val subcategory: VodSubcategory? = null,
    val network: VodNetworkFacet = VodNetworkFacet.ALL,
    val decade: VodDecadeFacet = VodDecadeFacet.ALL,
) {
    val effectiveGenres: Set<String>
        get() = when {
            selectedGenres.isNotEmpty() -> selectedGenres
                .filterNot { it.equals("All", ignoreCase = true) || it.isBlank() }
                .toSet()
            !genreLabel.equals("All", ignoreCase = true) && genreLabel.isNotBlank() -> setOf(genreLabel)
            else -> emptySet()
        }

    private val hasNonDefaultSubcategory: Boolean
        get() = subcategory != null && !subcategory.isDefaultForKind(subcategory.kind)

    val isDefault: Boolean
        get() = sort == VodSortOption.TRENDING &&
            mediaFilter == HomeMediaFilter.ALL &&
            effectiveGenres.isEmpty() &&
            minRating == null &&
            seasonalCollection == SeasonalCollection.NONE &&
            catalogSource is VodCatalogSource.TmdbDiscover &&
            !hasNonDefaultSubcategory &&
            network == VodNetworkFacet.ALL &&
            decade == VodDecadeFacet.ALL

    fun isDefaultForCatalog(includeMediaFilter: Boolean): Boolean =
        sort == VodSortOption.TRENDING &&
            (!includeMediaFilter || mediaFilter == HomeMediaFilter.ALL) &&
            effectiveGenres.isEmpty() &&
            minRating == null &&
            seasonalCollection == SeasonalCollection.NONE &&
            catalogSource is VodCatalogSource.TmdbDiscover &&
            !hasNonDefaultSubcategory &&
            network == VodNetworkFacet.ALL &&
            decade == VodDecadeFacet.ALL

    fun selectedGenreOption(): VodGenreOption {
        val firstGenre = effectiveGenres.firstOrNull() ?: genreLabel
        return TmdbGenreCatalog.findBrowseOption(firstGenre)
    }

    fun selectedGenreIds(isSeries: Boolean): List<Int> =
        effectiveGenres
            .mapNotNull { label ->
                val option = TmdbGenreCatalog.findBrowseOption(label)
                if (isSeries) option.tvGenreId else option.movieGenreId
            }
            .distinct()

    fun activeFilterCount(includeMediaFilter: Boolean): Int {
        var count = 0
        if (sort != VodSortOption.TRENDING) count++
        if (includeMediaFilter && mediaFilter != HomeMediaFilter.ALL) count++
        if (effectiveGenres.isNotEmpty()) count++
        if (minRating != null) count++
        if (seasonalCollection != SeasonalCollection.NONE) count++
        if (catalogSource is VodCatalogSource.StremioCatalog) count++
        if (hasNonDefaultSubcategory) count++
        if (network != VodNetworkFacet.ALL) count++
        if (decade != VodDecadeFacet.ALL) count++
        return count
    }

    fun summaryLabel(includeMediaFilter: Boolean): String {
        val parts = buildList {
            if (includeMediaFilter && mediaFilter != HomeMediaFilter.ALL) {
                add(mediaFilter.label)
            }
            if (hasNonDefaultSubcategory) {
                subcategory?.let { add(it.label) }
            }
            if (catalogSource is VodCatalogSource.StremioCatalog) {
                add(catalogSource.label)
            }
            if (seasonalCollection != SeasonalCollection.NONE) {
                add(seasonalCollection.label)
            }
            if (network != VodNetworkFacet.ALL) {
                add(network.label)
            }
            if (decade != VodDecadeFacet.ALL) {
                add(decade.label)
            }
            add(sort.label)
            val genres = effectiveGenres
            if (genres.isNotEmpty()) {
                add(genres.joinToString(" + "))
            }
            if (minRating != null) {
                add("★ ${"%.1f".format(java.util.Locale.US, minRating)}+")
            }
        }
        return parts.joinToString(" • ")
    }

    fun withToggledGenre(genre: String): VodFilterState {
        val clean = genre.trim()
        if (clean.isEmpty() || clean.equals("All", ignoreCase = true)) {
            return copy(genreLabel = "All", selectedGenres = emptySet())
        }
        val current = effectiveGenres.toMutableSet()
        if (current.any { it.equals(clean, ignoreCase = true) }) {
            current.removeAll { it.equals(clean, ignoreCase = true) }
        } else {
            current.add(clean)
        }
        return copy(
            genreLabel = current.firstOrNull() ?: "All",
            selectedGenres = current,
        )
    }

    fun withPrimaryGenre(genre: String): VodFilterState {
        val clean = genre.trim()
        if (clean.isEmpty() || clean.equals("All", ignoreCase = true)) {
            return copy(genreLabel = "All", selectedGenres = emptySet())
        }
        return copy(
            genreLabel = clean,
            selectedGenres = setOf(clean),
        )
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
    val imdbId: String? = null,
    val stremioId: String? = null,
    val stremioAddonId: String? = null,
    val explicitMediaKey: String? = null,
) {
    val mediaKey: String
        get() = explicitMediaKey?.takeIf { it.isNotBlank() }
            ?: if (tmdbId > 0L) {
                vodMediaKey(mediaType, tmdbId)
            } else {
                "stremio:${normalizeVodMediaType(mediaType)}:${stremioId?.takeIf { it.isNotBlank() } ?: title}"
            }

    val typeBadgeLabel: String
        get() = if (normalizeVodMediaType(mediaType) == "tv") "SERIES" else "MOVIE"
}

fun StremioMetaPreview.toVodPosterItem(
    forcedMediaType: String,
    addonId: String,
): VodPosterItem {
    val normalizedType = normalizeVodMediaType(forcedMediaType)
    val parsedRating = imdbRating?.trim()?.toDoubleOrNull()?.takeIf { it > 0.0 }
    val year = releaseInfo?.trim()?.take(4)?.takeIf { it.length == 4 && it.all(Char::isDigit) }
        ?: releaseInfo?.trim()?.takeIf { it.isNotEmpty() }
    val cleanId = id.trim()
    return VodPosterItem(
        tmdbId = 0L,
        mediaType = normalizedType,
        title = name.ifBlank { "Untitled" },
        posterUrl = poster?.trim()?.takeIf { it.isNotEmpty() },
        backdropUrl = background?.trim()?.takeIf { it.isNotEmpty() } ?: poster?.trim()?.takeIf { it.isNotEmpty() },
        yearLabel = year,
        ratingLabel = parsedRating?.let(::formatTmdbRating),
        rawRating = parsedRating,
        overview = description?.trim().orEmpty(),
        imdbId = cleanId.takeIf { it.startsWith("tt", ignoreCase = true) },
        stremioId = cleanId,
        stremioAddonId = addonId,
    )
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
        explicitMediaKey = mediaKey,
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
