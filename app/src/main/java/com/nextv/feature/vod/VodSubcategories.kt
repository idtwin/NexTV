package com.nextv.feature.vod

import com.nextv.core.crypto.VodBrowseRowsConfig

/**
 * Grouping for customizable Movies & TV Series browse hub shelves.
 */
enum class VodShelfGroup {
    TRENDING,
    STREAMING_PROVIDER,
    GENRE_CATEGORY,
}

/**
 * Curated top-level subcategories for Movies and TV Series.
 * Maps cleanly to TMDB `/trending`, `/now_playing`, `/airing_today`, `/top_rated`, or `/discover`
 * (including streaming providers via `with_networks` / `with_watch_providers`),
 * while also providing genre hints for Stremio/Cinemeta-only catalog fallback.
 */
enum class VodSubcategory(
    val kind: VodCatalogKind,
    val label: String,
    val genreIds: List<Int> = emptyList(),
    val orGenreIds: List<Int> = emptyList(),
    val defaultSort: VodSortOption = VodSortOption.TRENDING,
    val minVoteCount: Int? = null,
    val tvType: Int? = null,
    val stremioGenreHint: String? = null,
    val networkFacet: VodNetworkFacet = VodNetworkFacet.ALL,
    val shelfGroup: VodShelfGroup = VodShelfGroup.GENRE_CATEGORY,
) {
    // Movies — Trending
    MOVIE_TRENDING(
        kind = VodCatalogKind.MOVIES,
        label = "Trending Today",
        shelfGroup = VodShelfGroup.TRENDING,
    ),

    // Movies — Streaming Providers (Default ON)
    MOVIE_NETFLIX(
        kind = VodCatalogKind.MOVIES,
        label = "Netflix",
        networkFacet = VodNetworkFacet.NETFLIX,
        shelfGroup = VodShelfGroup.STREAMING_PROVIDER,
    ),
    MOVIE_MAX(
        kind = VodCatalogKind.MOVIES,
        label = "Max",
        networkFacet = VodNetworkFacet.HBO_MAX,
        shelfGroup = VodShelfGroup.STREAMING_PROVIDER,
    ),
    MOVIE_DISNEY_PLUS(
        kind = VodCatalogKind.MOVIES,
        label = "Disney+",
        networkFacet = VodNetworkFacet.DISNEY_PLUS,
        shelfGroup = VodShelfGroup.STREAMING_PROVIDER,
    ),
    MOVIE_PRIME_VIDEO(
        kind = VodCatalogKind.MOVIES,
        label = "Prime Video",
        networkFacet = VodNetworkFacet.PRIME_VIDEO,
        shelfGroup = VodShelfGroup.STREAMING_PROVIDER,
    ),
    MOVIE_APPLE_TV_PLUS(
        kind = VodCatalogKind.MOVIES,
        label = "Apple TV+",
        networkFacet = VodNetworkFacet.APPLE_TV_PLUS,
        shelfGroup = VodShelfGroup.STREAMING_PROVIDER,
    ),
    MOVIE_HULU(
        kind = VodCatalogKind.MOVIES,
        label = "Hulu",
        networkFacet = VodNetworkFacet.HULU,
        shelfGroup = VodShelfGroup.STREAMING_PROVIDER,
    ),

    // Movies — Genres & Categories (Default OFF)
    MOVIE_NEW_RELEASES(
        kind = VodCatalogKind.MOVIES,
        label = "New Releases",
    ),
    MOVIE_ACTION_ADVENTURE(
        kind = VodCatalogKind.MOVIES,
        label = "Action & Adventure",
        orGenreIds = listOf(28, 12),
        stremioGenreHint = "Action",
    ),
    MOVIE_COMEDY(
        kind = VodCatalogKind.MOVIES,
        label = "Comedy",
        genreIds = listOf(35),
        stremioGenreHint = "Comedy",
    ),
    MOVIE_SCIFI_FANTASY(
        kind = VodCatalogKind.MOVIES,
        label = "Sci-Fi & Fantasy",
        orGenreIds = listOf(878, 14),
        stremioGenreHint = "Sci-Fi",
    ),
    MOVIE_THRILLER_CRIME(
        kind = VodCatalogKind.MOVIES,
        label = "Thriller & Crime",
        orGenreIds = listOf(53, 80),
        stremioGenreHint = "Thriller",
    ),
    MOVIE_HORROR(
        kind = VodCatalogKind.MOVIES,
        label = "Horror",
        genreIds = listOf(27),
        stremioGenreHint = "Horror",
    ),
    MOVIE_DOCUMENTARY(
        kind = VodCatalogKind.MOVIES,
        label = "Documentary",
        genreIds = listOf(99),
        stremioGenreHint = "Documentary",
    ),
    MOVIE_ANIMATION(
        kind = VodCatalogKind.MOVIES,
        label = "Animation",
        genreIds = listOf(16),
        stremioGenreHint = "Animation",
    ),
    MOVIE_TOP_RATED(
        kind = VodCatalogKind.MOVIES,
        label = "Top Rated",
        defaultSort = VodSortOption.TOP_RATED,
        minVoteCount = 500,
    ),

    // Series — Trending
    SERIES_TRENDING(
        kind = VodCatalogKind.SERIES,
        label = "Trending Today",
        shelfGroup = VodShelfGroup.TRENDING,
    ),

    // Series — Streaming Providers (Default ON)
    SERIES_NETFLIX(
        kind = VodCatalogKind.SERIES,
        label = "Netflix",
        networkFacet = VodNetworkFacet.NETFLIX,
        shelfGroup = VodShelfGroup.STREAMING_PROVIDER,
    ),
    SERIES_MAX(
        kind = VodCatalogKind.SERIES,
        label = "Max",
        networkFacet = VodNetworkFacet.HBO_MAX,
        shelfGroup = VodShelfGroup.STREAMING_PROVIDER,
    ),
    SERIES_DISNEY_PLUS(
        kind = VodCatalogKind.SERIES,
        label = "Disney+",
        networkFacet = VodNetworkFacet.DISNEY_PLUS,
        shelfGroup = VodShelfGroup.STREAMING_PROVIDER,
    ),
    SERIES_PRIME_VIDEO(
        kind = VodCatalogKind.SERIES,
        label = "Prime Video",
        networkFacet = VodNetworkFacet.PRIME_VIDEO,
        shelfGroup = VodShelfGroup.STREAMING_PROVIDER,
    ),
    SERIES_APPLE_TV_PLUS(
        kind = VodCatalogKind.SERIES,
        label = "Apple TV+",
        networkFacet = VodNetworkFacet.APPLE_TV_PLUS,
        shelfGroup = VodShelfGroup.STREAMING_PROVIDER,
    ),
    SERIES_HULU(
        kind = VodCatalogKind.SERIES,
        label = "Hulu",
        networkFacet = VodNetworkFacet.HULU,
        shelfGroup = VodShelfGroup.STREAMING_PROVIDER,
    ),

    // Series — Genres & Categories (Default OFF)
    SERIES_AIRING_TODAY(
        kind = VodCatalogKind.SERIES,
        label = "Airing Today",
    ),
    SERIES_DRAMA(
        kind = VodCatalogKind.SERIES,
        label = "Drama",
        genreIds = listOf(18),
        stremioGenreHint = "Drama",
    ),
    SERIES_SCIFI_FANTASY(
        kind = VodCatalogKind.SERIES,
        label = "Sci-Fi & Fantasy",
        genreIds = listOf(10765),
        stremioGenreHint = "Sci-Fi",
    ),
    SERIES_CRIME_MYSTERY(
        kind = VodCatalogKind.SERIES,
        label = "Crime & Mystery",
        orGenreIds = listOf(80, 9648),
        stremioGenreHint = "Crime",
    ),
    SERIES_COMEDY(
        kind = VodCatalogKind.SERIES,
        label = "Comedy",
        genreIds = listOf(35),
        stremioGenreHint = "Comedy",
    ),
    SERIES_DOCUSERIES(
        kind = VodCatalogKind.SERIES,
        label = "Docuseries",
        genreIds = listOf(99),
        stremioGenreHint = "Documentary",
    ),
    SERIES_ANIMATION(
        kind = VodCatalogKind.SERIES,
        label = "Animation",
        genreIds = listOf(16),
        stremioGenreHint = "Animation",
    ),
    SERIES_LIMITED(
        kind = VodCatalogKind.SERIES,
        label = "Limited Series",
        tvType = 2,
        minVoteCount = 50,
        stremioGenreHint = "Drama",
    ),
    ;

    fun isDefaultForKind(targetKind: VodCatalogKind): Boolean = this == defaultFor(targetKind)

    companion object {
        private val movieClassicEntries: List<VodSubcategory> = entries.filter {
            it.kind == VodCatalogKind.MOVIES && it.shelfGroup != VodShelfGroup.STREAMING_PROVIDER
        }
        private val seriesClassicEntries: List<VodSubcategory> = entries.filter {
            it.kind == VodCatalogKind.SERIES && it.shelfGroup != VodShelfGroup.STREAMING_PROVIDER
        }
        private val movieProviderEntries: List<VodSubcategory> = entries.filter {
            it.kind == VodCatalogKind.MOVIES && it.shelfGroup == VodShelfGroup.STREAMING_PROVIDER
        }
        private val seriesProviderEntries: List<VodSubcategory> = entries.filter {
            it.kind == VodCatalogKind.SERIES && it.shelfGroup == VodShelfGroup.STREAMING_PROVIDER
        }
        private val movieGenreEntries: List<VodSubcategory> = entries.filter {
            it.kind == VodCatalogKind.MOVIES && it.shelfGroup == VodShelfGroup.GENRE_CATEGORY
        }
        private val seriesGenreEntries: List<VodSubcategory> = entries.filter {
            it.kind == VodCatalogKind.SERIES && it.shelfGroup == VodShelfGroup.GENRE_CATEGORY
        }

        fun forKind(kind: VodCatalogKind): List<VodSubcategory> = when (kind) {
            VodCatalogKind.MOVIES -> movieClassicEntries
            VodCatalogKind.SERIES -> seriesClassicEntries
        }

        fun streamingProvidersFor(kind: VodCatalogKind): List<VodSubcategory> = when (kind) {
            VodCatalogKind.MOVIES -> movieProviderEntries
            VodCatalogKind.SERIES -> seriesProviderEntries
        }

        fun genresFor(kind: VodCatalogKind): List<VodSubcategory> = when (kind) {
            VodCatalogKind.MOVIES -> movieGenreEntries
            VodCatalogKind.SERIES -> seriesGenreEntries
        }

        /**
         * Ordered catalog shelves for Movies or TV Series according to the 4-toggle
         * [VodBrowseRowsConfig] (Continue Watching is interleaved after Trending at Row #2
         * inside [buildOrderedVodHubRows]).
         */
        fun shelvesFor(
            kind: VodCatalogKind,
            config: VodBrowseRowsConfig,
        ): List<VodSubcategory> = buildList {
            if (config.showTrendingToday) {
                add(defaultFor(kind))
            }
            if (config.showStreamingProviders) {
                addAll(streamingProvidersFor(kind))
            }
            if (config.showGenresAndCategories) {
                addAll(genresFor(kind))
            }
        }

        fun defaultFor(kind: VodCatalogKind): VodSubcategory = when (kind) {
            VodCatalogKind.MOVIES -> MOVIE_TRENDING
            VodCatalogKind.SERIES -> SERIES_TRENDING
        }
    }
}

/**
 * Optional network/streaming-provider facet mapped to TMDB `with_networks` (TV) and
 * `with_watch_providers` (Movies, `watch_region=US`).
 */
enum class VodNetworkFacet(
    val id: String,
    val label: String,
    val tvNetworkIds: List<Int> = emptyList(),
    val watchProviderIds: List<Int> = emptyList(),
) {
    ALL(
        id = "all",
        label = "All Networks",
    ),
    NETFLIX(
        id = "netflix",
        label = "Netflix",
        tvNetworkIds = listOf(213),
        watchProviderIds = listOf(8),
    ),
    HBO_MAX(
        id = "hbo_max",
        label = "HBO / Max",
        tvNetworkIds = listOf(49, 3186),
        watchProviderIds = listOf(1899),
    ),
    DISNEY_PLUS(
        id = "disney_plus",
        label = "Disney+",
        tvNetworkIds = listOf(2739),
        watchProviderIds = listOf(337),
    ),
    PRIME_VIDEO(
        id = "prime_video",
        label = "Prime Video",
        tvNetworkIds = listOf(1024),
        watchProviderIds = listOf(9),
    ),
    APPLE_TV_PLUS(
        id = "apple_tv_plus",
        label = "Apple TV+",
        tvNetworkIds = listOf(2552),
        watchProviderIds = listOf(350),
    ),
    HULU(
        id = "hulu",
        label = "Hulu",
        tvNetworkIds = listOf(453),
        watchProviderIds = listOf(15),
    ),
}

/**
 * Optional decade release-date facet for TMDB Discover date bounds and client-side
 * Stremio/Cinemeta filtering.
 */
enum class VodDecadeFacet(
    val id: String,
    val label: String,
    val startDate: String? = null,
    val endDate: String? = null,
    val startYear: Int? = null,
    val endYear: Int? = null,
) {
    ALL(
        id = "all",
        label = "All Years",
    ),
    DECADE_2020S(
        id = "2020s",
        label = "2020s",
        startDate = "2020-01-01",
        endDate = "2029-12-31",
        startYear = 2020,
        endYear = 2029,
    ),
    DECADE_2010S(
        id = "2010s",
        label = "2010s",
        startDate = "2010-01-01",
        endDate = "2019-12-31",
        startYear = 2010,
        endYear = 2019,
    ),
    DECADE_2000S(
        id = "2000s",
        label = "2000s",
        startDate = "2000-01-01",
        endDate = "2009-12-31",
        startYear = 2000,
        endYear = 2009,
    ),
    DECADE_1990S(
        id = "1990s",
        label = "1990s",
        startDate = "1990-01-01",
        endDate = "1999-12-31",
        startYear = 1990,
        endYear = 1999,
    ),
    CLASSICS_PRE_1990(
        id = "pre_1990",
        label = "Pre-1990",
        endDate = "1989-12-31",
        endYear = 1989,
    ),
    ;

    fun matchesYear(yearLabel: String?): Boolean {
        if (this == ALL) return true
        val parsed = yearLabel
            ?.trim()
            ?.take(4)
            ?.toIntOrNull()
            ?: return false
        val afterStart = startYear == null || parsed >= startYear
        val beforeEnd = endYear == null || parsed <= endYear
        return afterStart && beforeEnd
    }
}
