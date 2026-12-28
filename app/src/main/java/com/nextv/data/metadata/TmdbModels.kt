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
    private const val PROFILE_BASE = "https://image.tmdb.org/t/p/w300"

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

    fun profileUrl(path: String?): String? = formatUrl(PROFILE_BASE, path)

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
data class TmdbNetworkDto(
    val id: Long = 0L,
    val name: String = "",
    @SerialName("logo_path")
    val logoPath: String? = null,
    @SerialName("origin_country")
    val originCountry: String? = null,
)

@Serializable
data class TmdbContentRatingItemDto(
    @SerialName("iso_3166_1")
    val iso31661: String = "",
    val rating: String = "",
)

@Serializable
data class TmdbContentRatingsResponseDto(
    val results: List<TmdbContentRatingItemDto> = emptyList(),
)

@Serializable
data class TmdbReleaseDateEntryDto(
    val certification: String = "",
    val type: Int = 0,
)

@Serializable
data class TmdbReleaseDateGroupDto(
    @SerialName("iso_3166_1")
    val iso31661: String = "",
    @SerialName("release_dates")
    val releaseDates: List<TmdbReleaseDateEntryDto> = emptyList(),
)

@Serializable
data class TmdbMovieReleaseDatesResponseDto(
    val results: List<TmdbReleaseDateGroupDto> = emptyList(),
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
    @SerialName("production_companies")
    val productionCompanies: List<TmdbNetworkDto> = emptyList(),
    @SerialName("release_dates")
    val releaseDates: TmdbMovieReleaseDatesResponseDto? = null,
    @SerialName("belongs_to_collection")
    val belongsToCollection: TmdbBelongsToCollectionDto? = null,
    val credits: TmdbCreditsDto? = null,
    val recommendations: TmdbPagedResponse<TmdbMediaSummaryDto>? = null,
    val similar: TmdbPagedResponse<TmdbMediaSummaryDto>? = null,
    val videos: TmdbVideosResponseDto? = null,
    val images: TmdbImagesResponseDto? = null,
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
    @SerialName("episode_run_time")
    val episodeRunTime: List<Int> = emptyList(),
    val networks: List<TmdbNetworkDto> = emptyList(),
    @SerialName("content_ratings")
    val contentRatings: TmdbContentRatingsResponseDto? = null,
    @SerialName("last_episode_to_air")
    val lastEpisodeToAir: TmdbEpisodeDto? = null,
    @SerialName("vote_average")
    val voteAverage: Double = 0.0,
    @SerialName("external_ids")
    val externalIds: TmdbExternalIdsDto? = null,
    val genres: List<TmdbGenreDto> = emptyList(),
    val seasons: List<TmdbSeasonSummaryDto> = emptyList(),
    @SerialName("created_by")
    val createdBy: List<TmdbCreatorDto> = emptyList(),
    val credits: TmdbCreditsDto? = null,
    val recommendations: TmdbPagedResponse<TmdbMediaSummaryDto>? = null,
    val similar: TmdbPagedResponse<TmdbMediaSummaryDto>? = null,
    val videos: TmdbVideosResponseDto? = null,
    val images: TmdbImagesResponseDto? = null,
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

@Serializable
data class TmdbBelongsToCollectionDto(
    val id: Long = 0L,
    val name: String = "",
    @SerialName("poster_path")
    val posterPath: String? = null,
    @SerialName("backdrop_path")
    val backdropPath: String? = null,
)

@Serializable
data class TmdbCollectionDetailDto(
    val id: Long = 0L,
    val name: String = "",
    val overview: String? = null,
    @SerialName("poster_path")
    val posterPath: String? = null,
    @SerialName("backdrop_path")
    val backdropPath: String? = null,
    val parts: List<TmdbMediaSummaryDto> = emptyList(),
)

@Serializable
data class TmdbCastMemberDto(
    val id: Long = 0L,
    val name: String = "",
    val character: String? = null,
    @SerialName("profile_path")
    val profilePath: String? = null,
    val order: Int = Int.MAX_VALUE,
) {
    val profileUrl: String?
        get() = TmdbImageUrls.profileUrl(profilePath)
}

@Serializable
data class TmdbCrewMemberDto(
    val id: Long = 0L,
    val name: String = "",
    val job: String? = null,
    val department: String? = null,
    @SerialName("profile_path")
    val profilePath: String? = null,
)

@Serializable
data class TmdbCreditsDto(
    val cast: List<TmdbCastMemberDto> = emptyList(),
    val crew: List<TmdbCrewMemberDto> = emptyList(),
)

@Serializable
data class TmdbCreatorDto(
    val id: Long = 0L,
    val name: String = "",
    @SerialName("profile_path")
    val profilePath: String? = null,
)

@Serializable
data class TmdbVideoDto(
    val id: String = "",
    val key: String = "",
    val name: String = "",
    val site: String = "",
    val type: String = "",
    val official: Boolean = false,
    @SerialName("published_at")
    val publishedAt: String? = null,
)

@Serializable
data class TmdbVideosResponseDto(
    val results: List<TmdbVideoDto> = emptyList(),
)

@Serializable
data class TmdbPersonCreditDto(
    val id: Long = 0L,
    @SerialName("media_type")
    val mediaType: String? = null,
    val title: String? = null,
    val name: String? = null,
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
    @SerialName("vote_count")
    val voteCount: Int = 0,
    val popularity: Double = 0.0,
    val character: String? = null,
    val job: String? = null,
) {
    val displayTitle: String
        get() = title?.takeIf { it.isNotBlank() } ?: name.orEmpty()

    val posterUrl: String?
        get() = TmdbImageUrls.posterUrl(posterPath)

    val backdropUrl: String?
        get() = TmdbImageUrls.backdropUrl(backdropPath)

    val normalizedMediaType: String
        get() = when {
            mediaType.equals("tv", ignoreCase = true) || mediaType.equals("series", ignoreCase = true) -> "tv"
            mediaType.equals("movie", ignoreCase = true) -> "movie"
            title.isNullOrBlank() && !name.isNullOrBlank() -> "tv"
            else -> "movie"
        }
}

@Serializable
data class TmdbPersonCombinedCreditsDto(
    val cast: List<TmdbPersonCreditDto> = emptyList(),
    val crew: List<TmdbPersonCreditDto> = emptyList(),
)

@Serializable
data class TmdbPersonDetailDto(
    val id: Long = 0L,
    val name: String = "",
    val biography: String? = null,
    @SerialName("known_for_department")
    val knownForDepartment: String? = null,
    @SerialName("profile_path")
    val profilePath: String? = null,
    @SerialName("combined_credits")
    val combinedCredits: TmdbPersonCombinedCreditsDto? = null,
) {
    val profileUrl: String?
        get() = TmdbImageUrls.profileUrl(profilePath)
}

/**
 * Pure selection, sorting, and deduplication helpers for Phase 17 TMDB detail enrichment.
 */
object TmdbDetailEnrichment {
    const val NO_EPISODE_DESCRIPTION = "No episode description available."

    fun normalizeEpisodeOverview(rawOverview: String?): String =
        rawOverview?.trim()?.takeIf { it.isNotEmpty() } ?: NO_EPISODE_DESCRIPTION

    fun extractTvContentRating(
        ratings: TmdbContentRatingsResponseDto?,
        preferredCountry: String = "US",
    ): String? {
        val entries = ratings?.results.orEmpty()
            .filter { it.rating.trim().isNotEmpty() }
        if (entries.isEmpty()) return null
        return entries.firstOrNull { it.iso31661.equals(preferredCountry, ignoreCase = true) }
            ?.rating?.trim()
            ?: entries.firstOrNull { it.iso31661.equals("GB", ignoreCase = true) }?.rating?.trim()
            ?: entries.first().rating.trim()
    }

    fun extractMovieCertification(
        releaseDates: TmdbMovieReleaseDatesResponseDto?,
        preferredCountry: String = "US",
    ): String? {
        val groups = releaseDates?.results.orEmpty()
        if (groups.isEmpty()) return null
        val orderedGroups = buildList {
            groups.firstOrNull { it.iso31661.equals(preferredCountry, ignoreCase = true) }?.let(::add)
            groups.firstOrNull { it.iso31661.equals("GB", ignoreCase = true) }?.let(::add)
            addAll(groups)
        }.distinctBy { it.iso31661.uppercase() }
        for (group in orderedGroups) {
            val nonBlank = group.releaseDates.filter { it.certification.trim().isNotEmpty() }
            if (nonBlank.isNotEmpty()) {
                return nonBlank.firstOrNull { it.type == 3 }?.certification?.trim()
                    ?: nonBlank.first().certification.trim()
            }
        }
        return null
    }

    fun extractExtraVideos(
        videos: TmdbVideosResponseDto?,
        maxItems: Int = 12,
    ): List<TmdbVideoDto> {
        fun typeRank(video: TmdbVideoDto): Int = when (video.type.trim().lowercase()) {
            "trailer" -> 5
            "teaser" -> 4
            "clip" -> 3
            "featurette" -> 2
            "behind the scenes" -> 1
            else -> 0
        }
        return videos?.results
            ?.asSequence()
            ?.filter { video ->
                video.site.equals("YouTube", ignoreCase = true) &&
                    video.key.trim().isNotEmpty() &&
                    typeRank(video) > 0
            }
            ?.distinctBy { it.key.trim() }
            ?.sortedWith(
                compareByDescending<TmdbVideoDto> { typeRank(it) }
                    .thenByDescending { it.official }
                    .thenByDescending { it.publishedAt.orEmpty() },
            )
            ?.take(maxItems)
            ?.toList()
            .orEmpty()
    }

    fun selectBestClearLogoUrl(images: TmdbImagesResponseDto?): String? {
        val bestLogo = images?.logos
            ?.asSequence()
            ?.filter { asset ->
                val path = asset.filePath.trim()
                val cleanLang = asset.iso6391?.trim()
                path.isNotEmpty() &&
                    path.lowercase().endsWith(".png") &&
                    (cleanLang == null ||
                        cleanLang.equals("en", ignoreCase = true) ||
                        cleanLang.equals("null", ignoreCase = true))
            }
            ?.maxWithOrNull(
                compareBy<TmdbImageAssetDto> { it.voteCount }
                    .thenBy { it.voteAverage }
                    .thenBy { it.iso6391.equals("en", ignoreCase = true) }
                    .thenBy { it.width },
            )
        return bestLogo?.let { TmdbImageUrls.logoUrl(it.filePath) }
    }

    fun selectBestYouTubeTrailerKey(videos: TmdbVideosResponseDto?): String? {
        val best = videos?.results
            ?.asSequence()
            ?.filter { video ->
                video.site.equals("YouTube", ignoreCase = true) &&
                    video.key.trim().isNotEmpty()
            }
            ?.mapNotNull { video ->
                val type = video.type.trim()
                val name = video.name.trim()
                val isOfficialName = name.contains("official trailer", ignoreCase = true)
                val tier = when {
                    type.equals("Trailer", ignoreCase = true) && (video.official || isOfficialName) -> 4
                    type.equals("Trailer", ignoreCase = true) -> 3
                    type.equals("Teaser", ignoreCase = true) && video.official -> 2
                    type.equals("Teaser", ignoreCase = true) -> 1
                    else -> 0
                }
                if (tier > 0) video to tier else null
            }
            ?.maxWithOrNull(
                compareBy<Pair<TmdbVideoDto, Int>> { it.second }
                    .thenBy { it.first.official }
                    .thenBy { it.first.name.contains("official", ignoreCase = true) }
                    .thenBy { it.first.publishedAt.orEmpty() },
            )
        return best?.first?.key?.trim()?.takeIf { it.isNotEmpty() }
    }

    fun extractTopCast(
        credits: TmdbCreditsDto?,
        maxCast: Int = 15,
    ): List<TmdbCastMemberDto> =
        credits?.cast
            ?.asSequence()
            ?.filter { it.id > 0L && it.name.isNotBlank() }
            ?.sortedBy { it.order }
            ?.distinctBy { it.id }
            ?.take(maxCast)
            ?.toList()
            .orEmpty()

    fun extractDirectorOrCreatorLabel(
        isSeries: Boolean,
        credits: TmdbCreditsDto?,
        createdBy: List<TmdbCreatorDto> = emptyList(),
    ): String? {
        if (isSeries) {
            val creatorNames = createdBy
                .map { it.name.trim() }
                .filter { it.isNotEmpty() }
                .distinct()
                .take(2)
                .ifEmpty {
                    credits?.crew
                        ?.filter { member ->
                            member.job.equals("Creator", ignoreCase = true) ||
                                member.job.equals("Executive Producer", ignoreCase = true)
                        }
                        ?.map { it.name.trim() }
                        ?.filter { it.isNotEmpty() }
                        ?.distinct()
                        ?.take(2)
                        .orEmpty()
                }
            return creatorNames.takeIf { it.isNotEmpty() }?.let { "Created by ${it.joinToString(", ")}" }
        }
        val directorNames = credits?.crew
            ?.filter { it.job.equals("Director", ignoreCase = true) }
            ?.map { it.name.trim() }
            ?.filter { it.isNotEmpty() }
            ?.distinct()
            ?.take(2)
            .orEmpty()
        return directorNames.takeIf { it.isNotEmpty() }?.let { "Directed by ${it.joinToString(", ")}" }
    }

    fun sortCollectionParts(parts: List<TmdbMediaSummaryDto>): List<TmdbMediaSummaryDto> =
        parts.sortedWith(
            compareBy<TmdbMediaSummaryDto> { part ->
                val date = part.releaseDate?.trim().orEmpty()
                if (date.isEmpty()) "9999-99-99" else date
            }.thenBy { it.id },
        )

    fun extractMoreLikeThis(
        recommendations: TmdbPagedResponse<TmdbMediaSummaryDto>?,
        similar: TmdbPagedResponse<TmdbMediaSummaryDto>?,
        currentTmdbId: Long,
        fallbackMediaType: String,
        maxItems: Int = 20,
    ): List<TmdbMediaSummaryDto> {
        fun clean(source: TmdbPagedResponse<TmdbMediaSummaryDto>?): List<TmdbMediaSummaryDto> =
            source?.results
                ?.asSequence()
                ?.filter { it.id > 0L && it.id != currentTmdbId && !it.posterPath.isNullOrBlank() }
                ?.distinctBy { it.id }
                ?.map { item ->
                    if (item.mediaType.isNullOrBlank()) {
                        item.copy(mediaType = fallbackMediaType)
                    } else {
                        item
                    }
                }
                ?.take(maxItems)
                ?.toList()
                .orEmpty()

        val recs = clean(recommendations)
        return if (recs.isNotEmpty()) recs else clean(similar)
    }

    fun dedupeAndSortPersonFilmography(
        credits: TmdbPersonCombinedCreditsDto?,
        maxItems: Int = 60,
    ): List<TmdbPersonCreditDto> {
        if (credits == null) return emptyList()
        data class TaggedCredit(val credit: TmdbPersonCreditDto, val isCast: Boolean)

        val candidates = buildList {
            credits.cast.forEach { add(TaggedCredit(it, isCast = true)) }
            credits.crew.forEach { add(TaggedCredit(it, isCast = false)) }
        }
            .filter { tagged ->
                val c = tagged.credit
                val typeOk = c.mediaType.equals("movie", ignoreCase = true) ||
                    c.mediaType.equals("tv", ignoreCase = true)
                typeOk && c.id > 0L && c.displayTitle.isNotBlank() && !c.posterPath.isNullOrBlank()
            }

        val bestByKey = LinkedHashMap<String, TaggedCredit>()
        for (entry in candidates) {
            val key = "${entry.credit.normalizedMediaType}:${entry.credit.id}"
            val existing = bestByKey[key]
            if (existing == null) {
                bestByKey[key] = entry
            } else {
                val cmp = compareBy<TaggedCredit> { it.credit.popularity }
                    .thenBy { it.credit.voteCount }
                    .thenBy { it.isCast }
                    .compare(entry, existing)
                if (cmp > 0) {
                    bestByKey[key] = entry
                }
            }
        }

        return bestByKey.values
            .map { it.credit }
            .sortedWith(
                compareByDescending<TmdbPersonCreditDto> { it.popularity }
                    .thenByDescending { it.voteCount }
                    .thenBy { it.id },
            )
            .take(maxItems)
    }

    fun computeInitials(name: String): String {
        val words = name.trim()
            .split(Regex("\\s+"))
            .filter { it.isNotEmpty() }
        if (words.isEmpty()) return "?"
        return words.take(2)
            .mapNotNull { it.firstOrNull()?.uppercaseChar() }
            .joinToString("")
            .ifEmpty { "?" }
    }
}
