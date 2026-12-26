package com.nextv.data.metadata

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Memory-bounded TMDB image URL formatters sized for Android TV hardware.
 */
object TmdbImageUrls {
    private const val POSTER_BASE = "https://image.tmdb.org/t/p/w500"
    private const val BACKDROP_BASE = "https://image.tmdb.org/t/p/w1280"
    private const val BACKDROP_ORIGINAL_BASE = "https://image.tmdb.org/t/p/original"
    private const val STILL_BASE = "https://image.tmdb.org/t/p/w780"

    fun posterUrl(path: String?): String? = formatUrl(POSTER_BASE, path)

    fun backdropUrl(path: String?): String? = formatUrl(BACKDROP_BASE, path)

    fun hdBackdropUrl(path: String?): String? = formatUrl(BACKDROP_ORIGINAL_BASE, path)

    fun upgradeBackdropUrl(url: String?): String? {
        val trimmed = url?.trim().orEmpty()
        if (trimmed.isEmpty() || trimmed.equals("null", ignoreCase = true)) return null
        return trimmed
            .replace("image.tmdb.org/t/p/w300/", "image.tmdb.org/t/p/original/")
            .replace("image.tmdb.org/t/p/w780/", "image.tmdb.org/t/p/original/")
            .replace("image.tmdb.org/t/p/w1280/", "image.tmdb.org/t/p/original/")
    }

    fun stillUrl(path: String?): String? = formatUrl(STILL_BASE, path)

    fun logoUrl(path: String?): String? = formatUrl(POSTER_BASE, path)

    private fun formatUrl(base: String, rawPath: String?): String? {
        val trimmed = rawPath?.trim().orEmpty()
        if (trimmed.isEmpty() || trimmed.equals("null", ignoreCase = true)) return null
        val normalizedPath = if (trimmed.startsWith('/')) trimmed else "/$trimmed"
        return "$base$normalizedPath"
    }
}

@Serializable
data class TmdbPagedResponse<T>(
    val page: Int = 1,
    val results: List<T> = emptyList(),
    @SerialName("total_pages")
    val totalPages: Int = 1,
    @SerialName("total_results")
    val totalResults: Int = 0,
)

@Serializable
data class TmdbMediaSummaryDto(
    val id: Long,
    @SerialName("media_type")
    val mediaType: String? = null,
    val title: String? = null,
    val name: String? = null,
    val overview: String? = null,
    @SerialName("poster_path")
    val posterPath: String? = null,
    @SerialName("backdrop_path")
    val backdropPath: String? = null,
    @SerialName("release_date")
    val releaseDate: String? = null,
    @SerialName("first_air_date")
    val firstAirDate: String? = null,
    @SerialName("vote_average")
    val voteAverage: Double = 0.0,
    @SerialName("genre_ids")
    val genreIds: List<Int> = emptyList(),
) {
    val displayTitle: String
        get() = title?.takeIf { it.isNotBlank() } ?: name.orEmpty()

    val posterUrl: String?
        get() = TmdbImageUrls.posterUrl(posterPath)

    val backdropUrl: String?
        get() = TmdbImageUrls.backdropUrl(backdropPath)
}

@Serializable
data class TmdbExternalIdsDto(
    @SerialName("imdb_id")
    val imdbId: String? = null,
    @SerialName("tvdb_id")
    val tvdbId: Long? = null,
)

@Serializable
data class TmdbGenreDto(
    val id: Int = 0,
    val name: String = "",
)

@Serializable
data class TmdbSeasonSummaryDto(
    val id: Long = 0L,
    val name: String = "",
    @SerialName("season_number")
    val seasonNumber: Int = 0,
    @SerialName("episode_count")
    val episodeCount: Int = 0,
    @SerialName("air_date")
    val airDate: String? = null,
    @SerialName("poster_path")
    val posterPath: String? = null,
)

@Serializable
data class TmdbMovieDetailDto(
    val id: Long,
    val title: String = "",
    val overview: String? = null,
    @SerialName("poster_path")
    val posterPath: String? = null,
    @SerialName("backdrop_path")
    val backdropPath: String? = null,
    @SerialName("release_date")
    val releaseDate: String? = null,
    val runtime: Int? = null,
    @SerialName("vote_average")
    val voteAverage: Double = 0.0,
    @SerialName("imdb_id")
    val rawImdbId: String? = null,
    @SerialName("external_ids")
    val externalIds: TmdbExternalIdsDto? = null,
    val genres: List<TmdbGenreDto> = emptyList(),
) {
    val imdbId: String?
        get() = externalIds?.imdbId?.trim()?.takeIf { it.isNotEmpty() }
            ?: rawImdbId?.trim()?.takeIf { it.isNotEmpty() }

    val posterUrl: String?
        get() = TmdbImageUrls.posterUrl(posterPath)

    val backdropUrl: String?
        get() = TmdbImageUrls.backdropUrl(backdropPath)
}

@Serializable
data class TmdbTvDetailDto(
    val id: Long,
    val name: String = "",
    val overview: String? = null,
    @SerialName("poster_path")
    val posterPath: String? = null,
    @SerialName("backdrop_path")
    val backdropPath: String? = null,
    @SerialName("first_air_date")
    val firstAirDate: String? = null,
    @SerialName("number_of_seasons")
    val numberOfSeasons: Int = 0,
    @SerialName("number_of_episodes")
    val numberOfEpisodes: Int = 0,
    @SerialName("last_episode_to_air")
    val lastEpisodeToAir: TmdbEpisodeDto? = null,
    @SerialName("vote_average")
    val voteAverage: Double = 0.0,
    @SerialName("external_ids")
    val externalIds: TmdbExternalIdsDto? = null,
    val genres: List<TmdbGenreDto> = emptyList(),
    val seasons: List<TmdbSeasonSummaryDto> = emptyList(),
) {
    val imdbId: String?
        get() = externalIds?.imdbId?.trim()?.takeIf { it.isNotEmpty() }

    val posterUrl: String?
        get() = TmdbImageUrls.posterUrl(posterPath)

    val backdropUrl: String?
        get() = TmdbImageUrls.backdropUrl(backdropPath)
}

@Serializable
data class TmdbEpisodeDto(
    val id: Long = 0L,
    val name: String = "",
    val overview: String? = null,
    @SerialName("episode_number")
    val episodeNumber: Int = 0,
    @SerialName("season_number")
    val seasonNumber: Int = 0,
    @SerialName("air_date")
    val airDate: String? = null,
    @SerialName("still_path")
    val stillPath: String? = null,
    val runtime: Int? = null,
) {
    val stillUrl: String?
        get() = TmdbImageUrls.stillUrl(stillPath)
}

@Serializable
data class TmdbSeasonDetailDto(
    val id: Long = 0L,
    val name: String = "",
    @SerialName("season_number")
    val seasonNumber: Int = 0,
    val episodes: List<TmdbEpisodeDto> = emptyList(),
)

@Serializable
data class TmdbFindResponseDto(
    @SerialName("movie_results")
    val movieResults: List<TmdbMediaSummaryDto> = emptyList(),
    @SerialName("tv_results")
    val tvResults: List<TmdbMediaSummaryDto> = emptyList(),
)

@Serializable
data class TmdbImageAssetDto(
    @SerialName("file_path")
    val filePath: String = "",
    @SerialName("iso_639_1")
    val iso6391: String? = null,
    @SerialName("vote_average")
    val voteAverage: Double = 0.0,
    @SerialName("vote_count")
    val voteCount: Int = 0,
    val width: Int = 0,
    val height: Int = 0,
)

@Serializable
data class TmdbImagesResponseDto(
    val id: Long = 0L,
    val logos: List<TmdbImageAssetDto> = emptyList(),
)
