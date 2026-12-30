package com.nextv.data.metadata

import com.nextv.core.crypto.VaultRepository
import com.nextv.core.network.ETagCache
import com.nextv.core.network.SafeNetworkError
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.isSuccess
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/**
 * TMDB v3 REST client supporting automatic dual authentication (v3 API key query param
 * or v4 Read Access JWT Bearer header), trending/search/detail endpoints, and ETag caching.
 */
@Singleton
class TmdbApiClient internal constructor(
    baseUrl: String,
    private val httpClient: HttpClient,
    private val json: Json,
    private val etagCache: ETagCache,
) {
    @Inject
    constructor(
        httpClient: HttpClient,
        json: Json,
        etagCache: ETagCache,
    ) : this(
        baseUrl = TmdbBaseUrlProvider.resolveBaseUrl(),
        httpClient = httpClient,
        json = json,
        etagCache = etagCache,
    )

    private val normalizedBaseUrl = baseUrl.trimEnd('/')
    private val clearLogoCache = ConcurrentHashMap<String, String>()
    private val trailerKeyCache = ConcurrentHashMap<String, String>()
    private val backdropCache = ConcurrentHashMap<String, String>()
    private val collectionCache = ConcurrentHashMap<Long, TmdbCollectionDetailDto>()
    private val personFilmographyCache = ConcurrentHashMap<Long, TmdbPersonDetailDto>()
    private val seasonDetailCache = object : LinkedHashMap<String, TmdbSeasonDetailDto>(48, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, TmdbSeasonDetailDto>?): Boolean =
            size > MAX_SEASON_CACHE_ENTRIES
    }
    private val recommendationsCache = object : LinkedHashMap<String, List<TmdbMediaSummaryDto>>(36, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, List<TmdbMediaSummaryDto>>?): Boolean =
            size > MAX_RECOMMENDATIONS_CACHE_ENTRIES
    }

    fun isBearerCredential(apiKeyOrToken: String): Boolean {
        val trimmed = apiKeyOrToken.trim()
        return trimmed.contains('.') || trimmed.length > 40
    }

    suspend fun verifyKey(apiKeyOrToken: String): Boolean {
        executeGet(
            credential = apiKeyOrToken,
            path = "/configuration",
            bypassCache = true,
        )
        return true
    }

    suspend fun getTrendingMovies(
        apiKeyOrToken: String,
        page: Int = 1,
    ): TmdbPagedResponse<TmdbMediaSummaryDto> {
        val body = executeGet(
            credential = apiKeyOrToken,
            path = "/trending/movie/week",
            queryParams = mapOf("page" to page.coerceAtLeast(1).toString()),
        )
        return decodeJson(body)
    }

    suspend fun getTrendingTv(
        apiKeyOrToken: String,
        page: Int = 1,
    ): TmdbPagedResponse<TmdbMediaSummaryDto> {
        val body = executeGet(
            credential = apiKeyOrToken,
            path = "/trending/tv/week",
            queryParams = mapOf("page" to page.coerceAtLeast(1).toString()),
        )
        return decodeJson(body)
    }

    suspend fun getPopularMovies(
        apiKeyOrToken: String,
        page: Int = 1,
    ): TmdbPagedResponse<TmdbMediaSummaryDto> {
        val body = executeGet(
            credential = apiKeyOrToken,
            path = "/movie/popular",
            queryParams = mapOf("page" to page.coerceAtLeast(1).toString()),
        )
        return decodeJson(body)
    }

    suspend fun getPopularTv(
        apiKeyOrToken: String,
        page: Int = 1,
    ): TmdbPagedResponse<TmdbMediaSummaryDto> {
        val body = executeGet(
            credential = apiKeyOrToken,
            path = "/tv/popular",
            queryParams = mapOf("page" to page.coerceAtLeast(1).toString()),
        )
        return decodeJson(body)
    }

    suspend fun getTopRatedMovies(
        apiKeyOrToken: String,
        page: Int = 1,
    ): TmdbPagedResponse<TmdbMediaSummaryDto> {
        val body = executeGet(
            credential = apiKeyOrToken,
            path = "/movie/top_rated",
            queryParams = mapOf("page" to page.coerceAtLeast(1).toString()),
        )
        return decodeJson(body)
    }

    suspend fun getTopRatedTv(
        apiKeyOrToken: String,
        page: Int = 1,
    ): TmdbPagedResponse<TmdbMediaSummaryDto> {
        val body = executeGet(
            credential = apiKeyOrToken,
            path = "/tv/top_rated",
            queryParams = mapOf("page" to page.coerceAtLeast(1).toString()),
        )
        return decodeJson(body)
    }

    suspend fun getNowPlayingMovies(
        apiKeyOrToken: String,
        page: Int = 1,
    ): TmdbPagedResponse<TmdbMediaSummaryDto> {
        val body = executeGet(
            credential = apiKeyOrToken,
            path = "/movie/now_playing",
            queryParams = mapOf("page" to page.coerceAtLeast(1).toString()),
        )
        return decodeJson(body)
    }

    suspend fun getAiringTodayTv(
        apiKeyOrToken: String,
        page: Int = 1,
    ): TmdbPagedResponse<TmdbMediaSummaryDto> {
        val body = executeGet(
            credential = apiKeyOrToken,
            path = "/tv/airing_today",
            queryParams = mapOf("page" to page.coerceAtLeast(1).toString()),
        )
        return decodeJson(body)
    }

    suspend fun discoverMovies(
        apiKeyOrToken: String,
        sortBy: String = "popularity.desc",
        genreId: Int? = null,
        minRating: Double? = null,
        page: Int = 1,
    ): TmdbPagedResponse<TmdbMediaSummaryDto> {
        val params = buildMap {
            put("page", page.coerceAtLeast(1).toString())
            put("include_adult", "false")
            put("sort_by", sortBy)
            if (genreId != null) {
                put("with_genres", genreId.toString())
            }
            if (minRating != null) {
                put("vote_average.gte", "%.1f".format(java.util.Locale.US, minRating))
            }
            if (minRating != null || sortBy == "vote_average.desc") {
                put("vote_count.gte", "100")
            }
        }
        val body = executeGet(
            credential = apiKeyOrToken,
            path = "/discover/movie",
            queryParams = params,
        )
        return decodeJson(body)
    }

    suspend fun discoverTv(
        apiKeyOrToken: String,
        sortBy: String = "popularity.desc",
        genreId: Int? = null,
        minRating: Double? = null,
        page: Int = 1,
    ): TmdbPagedResponse<TmdbMediaSummaryDto> {
        val params = buildMap {
            put("page", page.coerceAtLeast(1).toString())
            put("include_adult", "false")
            put("sort_by", sortBy)
            if (genreId != null) {
                put("with_genres", genreId.toString())
            }
            if (minRating != null) {
                put("vote_average.gte", "%.1f".format(java.util.Locale.US, minRating))
            }
            if (minRating != null || sortBy == "vote_average.desc") {
                put("vote_count.gte", "50")
            }
        }
        val body = executeGet(
            credential = apiKeyOrToken,
            path = "/discover/tv",
            queryParams = params,
        )
        return decodeJson(body)
    }

    suspend fun discoverMovies(
        apiKeyOrToken: String,
        query: TmdbDiscoverQuery,
    ): TmdbPagedResponse<TmdbMediaSummaryDto> {
        val params = buildDiscoverParams(
            query = query,
            releaseDateGteParam = "primary_release_date.gte",
            releaseDateLteParam = "primary_release_date.lte",
        )
        val body = executeGet(
            credential = apiKeyOrToken,
            path = "/discover/movie",
            queryParams = params,
        )
        return decodeJson(body)
    }

    suspend fun discoverTv(
        apiKeyOrToken: String,
        query: TmdbDiscoverQuery,
    ): TmdbPagedResponse<TmdbMediaSummaryDto> {
        val params = buildDiscoverParams(
            query = query,
            releaseDateGteParam = "first_air_date.gte",
            releaseDateLteParam = "first_air_date.lte",
        )
        val body = executeGet(
            credential = apiKeyOrToken,
            path = "/discover/tv",
            queryParams = params,
        )
        return decodeJson(body)
    }

    suspend fun searchMovies(
        apiKeyOrToken: String,
        query: String,
        page: Int = 1,
    ): TmdbPagedResponse<TmdbMediaSummaryDto> {
        val cleanQuery = query.trim()
        if (cleanQuery.isEmpty()) return TmdbPagedResponse()
        val body = executeGet(
            credential = apiKeyOrToken,
            path = "/search/movie",
            queryParams = mapOf(
                "query" to cleanQuery,
                "page" to page.coerceAtLeast(1).toString(),
                "include_adult" to "false",
            ),
        )
        return decodeJson(body)
    }

    suspend fun searchTv(
        apiKeyOrToken: String,
        query: String,
        page: Int = 1,
    ): TmdbPagedResponse<TmdbMediaSummaryDto> {
        val cleanQuery = query.trim()
        if (cleanQuery.isEmpty()) return TmdbPagedResponse()
        val body = executeGet(
            credential = apiKeyOrToken,
            path = "/search/tv",
            queryParams = mapOf(
                "query" to cleanQuery,
                "page" to page.coerceAtLeast(1).toString(),
                "include_adult" to "false",
            ),
        )
        return decodeJson(body)
    }

    suspend fun findByImdbId(
        apiKeyOrToken: String,
        imdbId: String,
    ): TmdbFindResponseDto {
        val cleanImdb = imdbId.trim()
        if (cleanImdb.isEmpty()) return TmdbFindResponseDto()
        val body = executeGet(
            credential = apiKeyOrToken,
            path = "/find/$cleanImdb",
            queryParams = mapOf("external_source" to "imdb_id"),
        )
        return decodeJson(body)
    }

    internal fun buildDiscoverParams(
        query: TmdbDiscoverQuery,
        releaseDateGteParam: String,
        releaseDateLteParam: String,
    ): Map<String, String> = buildMap {
        put("page", query.page.coerceAtLeast(1).toString())
        put("include_adult", "false")
        put("sort_by", query.sortBy)
        when {
            query.genreIds.isNotEmpty() -> {
                put("with_genres", query.genreIds.distinct().joinToString(","))
            }
            query.orGenreIds.isNotEmpty() -> {
                put("with_genres", query.orGenreIds.distinct().joinToString("|"))
            }
        }
        if (query.keywordIds.isNotEmpty()) {
            put("with_keywords", query.keywordIds.distinct().joinToString(","))
        }
        if (query.minRating != null) {
            put("vote_average.gte", "%.1f".format(java.util.Locale.US, query.minRating))
        }
        val voteCountGte = query.minVoteCount
            ?: if (query.sortBy == "vote_average.desc" || query.minRating != null) {
                DEFAULT_TOP_RATED_VOTE_COUNT
            } else {
                null
            }
        if (voteCountGte != null && voteCountGte > 0) {
            put("vote_count.gte", voteCountGte.toString())
        }
        if (!query.releaseDateGte.isNullOrBlank()) {
            put(releaseDateGteParam, query.releaseDateGte.trim())
        }
        if (!query.releaseDateLte.isNullOrBlank()) {
            put(releaseDateLteParam, query.releaseDateLte.trim())
        }
        if (!query.airDateGte.isNullOrBlank()) {
            put("air_date.gte", query.airDateGte.trim())
        }
        if (!query.airDateLte.isNullOrBlank()) {
            put("air_date.lte", query.airDateLte.trim())
        }
        if (query.networkIds.isNotEmpty()) {
            put("with_networks", query.networkIds.distinct().joinToString("|"))
        }
        if (query.watchProviderIds.isNotEmpty()) {
            put("with_watch_providers", query.watchProviderIds.distinct().joinToString("|"))
            put("watch_region", "US")
        }
        if (query.tvType != null) {
            put("with_type", query.tvType.toString())
        }
    }

    suspend fun searchMulti(
        apiKeyOrToken: String,
        query: String,
        page: Int = 1,
    ): TmdbPagedResponse<TmdbMediaSummaryDto> {
        val cleanQuery = query.trim()
        if (cleanQuery.isEmpty()) return TmdbPagedResponse()
        val body = executeGet(
            credential = apiKeyOrToken,
            path = "/search/multi",
            queryParams = mapOf(
                "query" to cleanQuery,
                "page" to page.coerceAtLeast(1).toString(),
                "include_adult" to "false",
            ),
        )
        return decodeJson(body)
    }

    suspend fun getMovieDetail(
        apiKeyOrToken: String,
        movieId: Long,
        includeEnrichment: Boolean = true,
    ): TmdbMovieDetailDto {
        val params = if (includeEnrichment) {
            mapOf(
                "append_to_response" to MOVIE_DETAIL_APPEND_TO_RESPONSE,
                "include_image_language" to "en,null",
            )
        } else {
            mapOf("append_to_response" to "external_ids")
        }
        val body = executeGet(
            credential = apiKeyOrToken,
            path = "/movie/$movieId",
            queryParams = params,
        )
        val dto = decodeJson<TmdbMovieDetailDto>(body)
        cacheMediaDerivedAssets(
            mediaType = "movie",
            tmdbId = movieId,
            backdropUrl = dto.backdropUrl,
            images = if (includeEnrichment) dto.images else null,
            videos = if (includeEnrichment) dto.videos else null,
        )
        return dto
    }

    suspend fun getTvDetail(
        apiKeyOrToken: String,
        tvId: Long,
        includeEnrichment: Boolean = true,
    ): TmdbTvDetailDto {
        val params = if (includeEnrichment) {
            mapOf(
                "append_to_response" to TV_DETAIL_APPEND_TO_RESPONSE,
                "include_image_language" to "en,null",
            )
        } else {
            mapOf("append_to_response" to "external_ids")
        }
        val body = executeGet(
            credential = apiKeyOrToken,
            path = "/tv/$tvId",
            queryParams = params,
        )
        val dto = decodeJson<TmdbTvDetailDto>(body)
        cacheMediaDerivedAssets(
            mediaType = "tv",
            tmdbId = tvId,
            backdropUrl = dto.backdropUrl,
            images = if (includeEnrichment) dto.images else null,
            videos = if (includeEnrichment) dto.videos else null,
        )
        return dto
    }

    suspend fun getMovieRecommendations(
        apiKeyOrToken: String,
        movieId: Long,
        page: Int = 1,
    ): TmdbPagedResponse<TmdbMediaSummaryDto> {
        val body = executeGet(
            credential = apiKeyOrToken,
            path = "/movie/$movieId/recommendations",
            queryParams = mapOf("page" to page.coerceAtLeast(1).toString()),
        )
        return decodeJson(body)
    }

    suspend fun getTvRecommendations(
        apiKeyOrToken: String,
        tvId: Long,
        page: Int = 1,
    ): TmdbPagedResponse<TmdbMediaSummaryDto> {
        val body = executeGet(
            credential = apiKeyOrToken,
            path = "/tv/$tvId/recommendations",
            queryParams = mapOf("page" to page.coerceAtLeast(1).toString()),
        )
        return decodeJson(body)
    }

    suspend fun getRecommendationsCached(
        apiKeyOrToken: String,
        mediaType: String,
        tmdbId: Long,
        page: Int = 1,
    ): List<TmdbMediaSummaryDto> {
        if (tmdbId <= 0L || apiKeyOrToken.isBlank()) return emptyList()
        val normalizedType = normalizeTmdbType(mediaType)
        val safePage = page.coerceAtLeast(1)
        val cacheKey = "$normalizedType:$tmdbId:$safePage"
        synchronized(recommendationsCache) {
            recommendationsCache[cacheKey]?.let { return it }
        }
        return try {
            val response = if (normalizedType == "tv") {
                getTvRecommendations(apiKeyOrToken, tmdbId, safePage)
            } else {
                getMovieRecommendations(apiKeyOrToken, tmdbId, safePage)
            }
            val normalizedResults = response.results.map { dto ->
                if (dto.mediaType.isNullOrBlank()) {
                    dto.copy(mediaType = normalizedType)
                } else {
                    dto
                }
            }
            synchronized(recommendationsCache) {
                recommendationsCache[cacheKey] = normalizedResults
            }
            normalizedResults
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Throwable) {
            emptyList()
        }
    }

    suspend fun getSeasonDetail(
        apiKeyOrToken: String,
        tvId: Long,
        seasonNumber: Int,
    ): TmdbSeasonDetailDto {
        val cacheKey = "$tvId:$seasonNumber"
        synchronized(seasonDetailCache) {
            seasonDetailCache[cacheKey]?.let { return it }
        }
        val body = executeGet(
            credential = apiKeyOrToken,
            path = "/tv/$tvId/season/$seasonNumber",
        )
        val dto = decodeJson<TmdbSeasonDetailDto>(body)
        synchronized(seasonDetailCache) {
            seasonDetailCache[cacheKey] = dto
        }
        return dto
    }

    suspend fun getClearLogoUrl(
        apiKeyOrToken: String,
        mediaType: String,
        tmdbId: Long,
    ): String? {
        if (tmdbId <= 0L || apiKeyOrToken.isBlank()) return null
        val normalizedType = normalizeTmdbType(mediaType)
        val key = "$normalizedType:$tmdbId"
        clearLogoCache[key]?.let { cached ->
            return cached.takeIf { it.isNotEmpty() }
        }
        return try {
            val body = executeGet(
                credential = apiKeyOrToken,
                path = "/$normalizedType/$tmdbId/images",
                queryParams = mapOf("include_image_language" to "en,null"),
            )
            val dto = decodeJson<TmdbImagesResponseDto>(body)
            val logo = TmdbDetailEnrichment.selectBestClearLogoUrl(dto)
            clearLogoCache[key] = logo.orEmpty()
            logo
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Throwable) {
            clearLogoCache[key] = ""
            null
        }
    }

    suspend fun getTrailerKey(
        apiKeyOrToken: String,
        mediaType: String,
        tmdbId: Long,
    ): String? {
        if (tmdbId <= 0L || apiKeyOrToken.isBlank()) return null
        val normalizedType = normalizeTmdbType(mediaType)
        val key = "$normalizedType:$tmdbId"
        trailerKeyCache[key]?.let { cached ->
            return cached.takeIf { it.isNotEmpty() }
        }
        return try {
            val body = executeGet(
                credential = apiKeyOrToken,
                path = "/$normalizedType/$tmdbId/videos",
            )
            val dto = decodeJson<TmdbVideosResponseDto>(body)
            val trailerKey = TmdbDetailEnrichment.selectBestYouTubeTrailerKey(dto)
            trailerKeyCache[key] = trailerKey.orEmpty()
            trailerKey
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Throwable) {
            trailerKeyCache[key] = ""
            null
        }
    }

    suspend fun getCollectionDetail(
        apiKeyOrToken: String,
        collectionId: Long,
    ): TmdbCollectionDetailDto? {
        if (collectionId <= 0L || apiKeyOrToken.isBlank()) return null
        collectionCache[collectionId]?.let { return it }
        return try {
            val body = executeGet(
                credential = apiKeyOrToken,
                path = "/collection/$collectionId",
            )
            val dto = decodeJson<TmdbCollectionDetailDto>(body)
            collectionCache[collectionId] = dto
            dto
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Throwable) {
            null
        }
    }

    suspend fun getPersonFilmography(
        apiKeyOrToken: String,
        personId: Long,
    ): TmdbPersonDetailDto? {
        if (personId <= 0L || apiKeyOrToken.isBlank()) return null
        personFilmographyCache[personId]?.let { return it }
        return try {
            val body = executeGet(
                credential = apiKeyOrToken,
                path = "/person/$personId",
                queryParams = mapOf("append_to_response" to "combined_credits"),
            )
            val dto = decodeJson<TmdbPersonDetailDto>(body)
            personFilmographyCache[personId] = dto
            dto
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Throwable) {
            null
        }
    }

    suspend fun getBackdropUrl(
        apiKeyOrToken: String,
        mediaType: String,
        tmdbId: Long,
    ): String? {
        if (tmdbId <= 0L || apiKeyOrToken.isBlank()) return null
        val normalizedType = normalizeTmdbType(mediaType)
        val key = "$normalizedType:$tmdbId"
        backdropCache[key]?.let { cached ->
            return cached.takeIf { it.isNotEmpty() }
        }
        return try {
            val backdrop = if (normalizedType == "tv") {
                getTvDetail(apiKeyOrToken, tmdbId, includeEnrichment = false).backdropUrl
            } else {
                getMovieDetail(apiKeyOrToken, tmdbId, includeEnrichment = false).backdropUrl
            }
            backdropCache[key] = backdrop.orEmpty()
            backdrop
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Throwable) {
            backdropCache[key] = ""
            null
        }
    }

    private fun normalizeTmdbType(mediaType: String): String =
        if (mediaType.equals("tv", ignoreCase = true) ||
            mediaType.equals("series", ignoreCase = true)
        ) {
            "tv"
        } else {
            "movie"
        }

    private fun cacheMediaDerivedAssets(
        mediaType: String,
        tmdbId: Long,
        backdropUrl: String?,
        images: TmdbImagesResponseDto?,
        videos: TmdbVideosResponseDto?,
    ) {
        if (tmdbId <= 0L) return
        val key = "${normalizeTmdbType(mediaType)}:$tmdbId"
        if (!backdropUrl.isNullOrBlank()) {
            backdropCache[key] = backdropUrl
        }
        if (images != null) {
            clearLogoCache[key] = TmdbDetailEnrichment.selectBestClearLogoUrl(images).orEmpty()
        }
        if (videos != null) {
            trailerKeyCache[key] = TmdbDetailEnrichment.selectBestYouTubeTrailerKey(videos).orEmpty()
        }
    }

    private suspend fun executeGet(
        credential: String,
        path: String,
        queryParams: Map<String, String> = emptyMap(),
        bypassCache: Boolean = false,
    ): String = withContext(Dispatchers.IO) {
        val cleanCredential = credential.trim()
        require(cleanCredential.isNotEmpty()) { "TMDB API key is not configured." }

        val fullUrl = "$normalizedBaseUrl$path"
        val cacheId = buildString {
            append(fullUrl)
            if (queryParams.isNotEmpty()) {
                append('?')
                queryParams.entries.sortedBy { it.key }.forEachIndexed { idx, entry ->
                    if (idx > 0) append('&')
                    append(entry.key).append('=').append(entry.value)
                }
            }
        }
        val cacheKey = etagCache.keyFor(url = cacheId, authScope = cleanCredential)
        val cached = if (!bypassCache) etagCache.get(cacheKey) else null
        val useBearer = isBearerCredential(cleanCredential)

        val response = try {
            httpClient.get(fullUrl) {
                if (useBearer) {
                    header(HttpHeaders.Authorization, "Bearer $cleanCredential")
                } else {
                    parameter("api_key", cleanCredential)
                }
                queryParams.forEach { (key, value) ->
                    parameter(key, value)
                }
                if (cached != null) {
                    header(HttpHeaders.IfNoneMatch, cached.etag)
                }
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            throw IllegalStateException(SafeNetworkError.summarize(t), t)
        }

        if (response.status == HttpStatusCode.NotModified && cached != null) {
            return@withContext cached.body
        }

        val bodyText = response.bodyAsText()
        if (!response.status.isSuccess()) {
            val statusMessage = when (response.status.value) {
                401 -> "Invalid TMDB API key or token (HTTP 401)."
                404 -> "TMDB resource not found (HTTP 404)."
                429 -> "TMDB rate limit reached (HTTP 429)."
                else -> "TMDB request failed (HTTP ${response.status.value})."
            }
            throw IllegalStateException(statusMessage)
        }

        val responseEtag = response.headers[HttpHeaders.ETag]
        if (!responseEtag.isNullOrBlank()) {
            etagCache.put(key = cacheKey, etag = responseEtag, body = bodyText)
        }
        bodyText
    }

    private inline fun <reified T> decodeJson(rawBody: String): T =
        try {
            json.decodeFromString<T>(rawBody)
        } catch (t: Throwable) {
            throw IllegalStateException("Unexpected JSON format from TMDB.", t)
        }

    companion object {
        const val DEFAULT_BASE_URL = "https://api.themoviedb.org/3"
        const val DEFAULT_TOP_RATED_VOTE_COUNT = 150
        const val DETAIL_APPEND_TO_RESPONSE = "external_ids,credits,recommendations,similar,videos,images"
        const val MOVIE_DETAIL_APPEND_TO_RESPONSE = "external_ids,credits,recommendations,similar,videos,images,release_dates"
        const val TV_DETAIL_APPEND_TO_RESPONSE = "external_ids,credits,recommendations,similar,videos,images,content_ratings"
        const val MAX_SEASON_CACHE_ENTRIES = 40
        const val MAX_RECOMMENDATIONS_CACHE_ENTRIES = 30
    }
}

@Singleton
class TmdbRepository @Inject constructor(
    private val vaultRepository: VaultRepository,
    private val tmdbApiClient: TmdbApiClient,
) : MetadataRepositoryContract {

    override suspend fun isConfigured(): Boolean =
        vaultRepository.currentSecrets().hasTmdbApiKey

    suspend fun verifyStoredKey(): Boolean {
        val key = vaultRepository.currentSecrets().tmdbApiKey
        return tmdbApiClient.verifyKey(key)
    }
}
