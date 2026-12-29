package com.nextv.data.metadata

import java.time.LocalDate

/**
 * Parameterized query sent to TMDB `/discover/movie` and `/discover/tv`.
 */
data class TmdbDiscoverQuery(
    val sortBy: String = "popularity.desc",
    val genreIds: List<Int> = emptyList(),
    val orGenreIds: List<Int> = emptyList(),
    val keywordIds: List<Int> = emptyList(),
    val minRating: Double? = null,
    val minVoteCount: Int? = null,
    val releaseDateGte: String? = null,
    val releaseDateLte: String? = null,
    val airDateGte: String? = null,
    val airDateLte: String? = null,
    val networkIds: List<Int> = emptyList(),
    val watchProviderIds: List<Int> = emptyList(),
    val tvType: Int? = null,
    val page: Int = 1,
)

/**
 * Curated seasonal and collection presets mapped to TMDB Discover parameters.
 */
enum class SeasonalCollection(
    val id: String,
    val label: String,
    val keywordIds: List<Int> = emptyList(),
    val requiredGenreIds: List<Int> = emptyList(),
    val movieFallbackOrGenres: List<Int> = emptyList(),
    val tvFallbackOrGenres: List<Int> = emptyList(),
    val minRating: Double? = null,
    val minVoteCount: Int? = null,
    val isLastTwelveMonths: Boolean = false,
) {
    NONE(
        id = "none",
        label = "None (All Titles)",
    ),
    WINTER_HOLIDAY(
        id = "winter_holiday",
        label = "Winter Classics • Holiday",
        keywordIds = listOf(207317),
    ),
    HALLOWEEN_SPOOKY(
        id = "halloween_spooky",
        label = "Halloween & Spooky",
        keywordIds = listOf(3335),
        movieFallbackOrGenres = listOf(27, 53),
        tvFallbackOrGenres = listOf(27, 9648),
    ),
    AWARD_WINNERS(
        id = "award_winners",
        label = "Award Winners & Acclaimed",
        minRating = 7.8,
        minVoteCount = 500,
    ),
    FAMILY_NIGHT(
        id = "family_night",
        label = "Family Movie Night",
        requiredGenreIds = listOf(10751),
    ),
    COZY_FEEL_GOOD(
        id = "cozy_feel_good",
        label = "Cozy & Feel-Good",
        movieFallbackOrGenres = listOf(35, 10749, 16),
        tvFallbackOrGenres = listOf(35, 10749, 16),
    ),
    RECENT_RELEASES(
        id = "recent_releases",
        label = "Recent Releases (Last 12 Months)",
        isLastTwelveMonths = true,
    ),
    ;

    fun toDiscoverQuery(
        isSeries: Boolean,
        sortBy: String,
        userGenreIds: List<Int> = emptyList(),
        userMinRating: Double? = null,
        page: Int = 1,
        nowDateProvider: () -> LocalDate = LocalDate::now,
    ): TmdbDiscoverQuery {
        val cleanUserGenres = userGenreIds.distinct()
        val combinedGenres = (cleanUserGenres + requiredGenreIds).distinct()
        val orGenres = if (cleanUserGenres.isEmpty() && requiredGenreIds.isEmpty()) {
            if (isSeries) tvFallbackOrGenres else movieFallbackOrGenres
        } else {
            emptyList()
        }
        val effectiveMinRating = when {
            userMinRating != null && minRating != null -> maxOf(userMinRating, minRating)
            userMinRating != null -> userMinRating
            else -> minRating
        }
        val releaseDateGte = if (isLastTwelveMonths) {
            nowDateProvider().minusMonths(12).toString()
        } else {
            null
        }
        return TmdbDiscoverQuery(
            sortBy = sortBy,
            genreIds = combinedGenres,
            orGenreIds = orGenres,
            keywordIds = keywordIds,
            minRating = effectiveMinRating,
            minVoteCount = minVoteCount,
            releaseDateGte = releaseDateGte,
            page = page.coerceAtLeast(1),
        )
    }

    companion object {
        fun fromId(id: String?): SeasonalCollection =
            entries.firstOrNull { it.id.equals(id?.trim(), ignoreCase = true) } ?: NONE
    }
}
