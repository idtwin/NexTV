package com.nextv.data.metadata

/**
 * Standard TMDB movie & TV genre ID mappings used for display labels and Filter & Browse discovery.
 */
data class VodGenreOption(
    val label: String,
    val movieGenreId: Int?,
    val tvGenreId: Int?,
)

object TmdbGenreCatalog {
    private val genreNamesById: Map<Int, String> = mapOf(
        28 to "Action",
        12 to "Adventure",
        16 to "Animation",
        35 to "Comedy",
        80 to "Crime",
        99 to "Documentary",
        18 to "Drama",
        10751 to "Family",
        14 to "Fantasy",
        36 to "History",
        27 to "Horror",
        10402 to "Music",
        9648 to "Mystery",
        10749 to "Romance",
        878 to "Sci-Fi",
        10770 to "TV Movie",
        53 to "Thriller",
        10752 to "War",
        37 to "Western",
        10759 to "Action & Adventure",
        10762 to "Kids",
        10763 to "News",
        10764 to "Reality",
        10765 to "Sci-Fi & Fantasy",
        10766 to "Soap",
        10767 to "Talk",
        10768 to "War & Politics",
    )

    val browseGenres: List<VodGenreOption> = listOf(
        VodGenreOption(label = "All", movieGenreId = null, tvGenreId = null),
        VodGenreOption(label = "Action", movieGenreId = 28, tvGenreId = 10759),
        VodGenreOption(label = "Sci-Fi", movieGenreId = 878, tvGenreId = 10765),
        VodGenreOption(label = "Adventure", movieGenreId = 12, tvGenreId = 10759),
        VodGenreOption(label = "Drama", movieGenreId = 18, tvGenreId = 18),
        VodGenreOption(label = "Comedy", movieGenreId = 35, tvGenreId = 35),
        VodGenreOption(label = "Thriller", movieGenreId = 53, tvGenreId = 9648),
        VodGenreOption(label = "Horror", movieGenreId = 27, tvGenreId = 27),
        VodGenreOption(label = "Animation", movieGenreId = 16, tvGenreId = 16),
        VodGenreOption(label = "Crime", movieGenreId = 80, tvGenreId = 80),
        VodGenreOption(label = "Fantasy", movieGenreId = 14, tvGenreId = 10765),
        VodGenreOption(label = "Documentary", movieGenreId = 99, tvGenreId = 99),
    )

    fun resolveGenreNames(
        genreIds: List<Int>,
        maxCount: Int = 3,
    ): List<String> =
        genreIds
            .asSequence()
            .mapNotNull { id -> genreNamesById[id] }
            .distinct()
            .take(maxCount.coerceAtLeast(1))
            .toList()

    fun findBrowseOption(label: String): VodGenreOption =
        browseGenres.firstOrNull { it.label.equals(label, ignoreCase = true) }
            ?: browseGenres.first()
}
