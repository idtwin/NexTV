package com.nextv.feature.vod

/**
 * Curated top-level subcategories for Movies (10) and TV Series (9).
 * Maps cleanly to TMDB `/trending`, `/now_playing`, `/airing_today`, `/top_rated`, or `/discover`,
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
) {
    // Movies (10)
    MOVIE_TRENDING(
        kind = VodCatalogKind.MOVIES,
        label = "Trending",
    ),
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

    // Series (9)
    SERIES_TRENDING(
        kind = VodCatalogKind.SERIES,
        label = "Trending",
    ),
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
        private val movieEntries: List<VodSubcategory> = entries.filter { it.kind == VodCatalogKind.MOVIES }
        private val seriesEntries: List<VodSubcategory> = entries.filter { it.kind == VodCatalogKind.SERIES }

        fun forKind(kind: VodCatalogKind): List<VodSubcategory> = when (kind) {
            VodCatalogKind.MOVIES -> movieEntries
            VodCatalogKind.SERIES -> seriesEntries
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
    HBO_MAX(
        id = "hbo_max",
        label = "HBO / Max",
        tvNetworkIds = listOf(49, 3186),
        watchProviderIds = listOf(1899),
    ),
    APPLE_TV_PLUS(
        id = "apple_tv_plus",
        label = "Apple TV+",
        tvNetworkIds = listOf(2552),
        watchProviderIds = listOf(350),
    ),
    NETFLIX(
        id = "netflix",
        label = "Netflix",
        tvNetworkIds = listOf(213),
        watchProviderIds = listOf(8),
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
