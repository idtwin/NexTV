package com.nextv.data.metadata

import io.ktor.client.HttpClient
import io.ktor.client.plugins.timeout
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.client.statement.bodyAsText
import io.ktor.http.isSuccess
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.roundToLong

enum class SkipSegmentType {
    INTRO,
    RECAP,
    OUTRO,
    CREDITS,
    PREVIEW,
    ;

    fun isIntroOrRecap(): Boolean = this == INTRO || this == RECAP

    fun isOutroOrCredits(): Boolean = this == OUTRO || this == CREDITS
}

data class SkipSegment(
    val type: SkipSegmentType,
    val startMs: Long,
    val endMs: Long,
) {
    val isValid: Boolean
        get() = startMs >= 0L && endMs > startMs

    val stableKey: String
        get() = "${type.name}:$startMs:$endMs"
}

@Serializable
private data class IntroDbResponseDto(
    val intro: IntroDbSegmentDto? = null,
    val recap: IntroDbSegmentDto? = null,
    val outro: IntroDbSegmentDto? = null,
)

@Serializable
private data class IntroDbSegmentDto(
    @SerialName("start_sec")
    val startSec: Double? = null,
    @SerialName("end_sec")
    val endSec: Double? = null,
)

@Serializable
private data class TheIntroDbV4ResponseDto(
    val intro: List<TheIntroDbV4SegmentDto> = emptyList(),
    val recap: List<TheIntroDbV4SegmentDto> = emptyList(),
    val credits: List<TheIntroDbV4SegmentDto> = emptyList(),
    val preview: List<TheIntroDbV4SegmentDto> = emptyList(),
)

@Serializable
private data class TheIntroDbV4SegmentDto(
    @SerialName("start_ms")
    val startMs: Long? = null,
    @SerialName("end_ms")
    val endMs: Long? = null,
)

/**
 * Fetches intro/recap/outro/credits skip markers using IntroDB as the zero-auth primary
 * and TheIntroDB v4 as automatic fallback. Enforces a strict 4s timeout so slow skip
 * lookups never delay playback startup.
 */
@Singleton
class SkipSegmentsClient internal constructor(
    introDbBaseUrl: String,
    theIntroDbBaseUrl: String,
    private val httpClient: HttpClient,
    private val json: Json,
    private val timeoutMs: Long = DEFAULT_TIMEOUT_MS,
) {
    @Inject
    constructor(
        httpClient: HttpClient,
        json: Json,
    ) : this(
        introDbBaseUrl = DEFAULT_INTRODB_BASE_URL,
        theIntroDbBaseUrl = DEFAULT_THEINTRODB_BASE_URL,
        httpClient = httpClient,
        json = json,
        timeoutMs = DEFAULT_TIMEOUT_MS,
    )

    private val normalizedIntroDbBase = introDbBaseUrl.trimEnd('/')
    private val normalizedTheIntroDbBase = theIntroDbBaseUrl.trimEnd('/')

    suspend fun fetchSegments(
        imdbId: String?,
        tmdbId: Long?,
        season: Int? = null,
        episode: Int? = null,
    ): List<SkipSegment> = withContext(Dispatchers.IO) {
        val cleanImdb = imdbId?.trim()?.takeIf { it.isNotEmpty() }
        val validTmdbId = tmdbId?.takeIf { it > 0L }
        val validSeason = season?.takeIf { it >= 0 }
        val validEpisode = episode?.takeIf { it >= 0 }
        val isEpisode = validSeason != null && validEpisode != null

        if (cleanImdb != null) {
            val primary = fetchFromIntroDb(
                imdbId = cleanImdb,
                season = if (isEpisode) validSeason else null,
                episode = if (isEpisode) validEpisode else null,
            )
            if (primary.isNotEmpty()) {
                return@withContext primary
            }
        }

        if (validTmdbId != null || cleanImdb != null) {
            return@withContext fetchFromTheIntroDbV4(
                tmdbId = validTmdbId,
                imdbId = if (validTmdbId == null) cleanImdb else null,
                season = if (isEpisode) validSeason else null,
                episode = if (isEpisode) validEpisode else null,
            )
        }

        emptyList()
    }

    private suspend fun fetchFromIntroDb(
        imdbId: String,
        season: Int?,
        episode: Int?,
    ): List<SkipSegment> {
        val body = executeTimedGet(
            url = "$normalizedIntroDbBase/segments",
            params = buildMap {
                put("imdb_id", imdbId)
                if (season != null && episode != null) {
                    put("season", season.toString())
                    put("episode", episode.toString())
                }
            },
        ) ?: return emptyList()

        val dto = runCatching {
            json.decodeFromString<IntroDbResponseDto>(body)
        }.getOrNull() ?: return emptyList()

        return buildList {
            dto.intro?.toSegment(SkipSegmentType.INTRO)?.let(::add)
            dto.recap?.toSegment(SkipSegmentType.RECAP)?.let(::add)
            dto.outro?.toSegment(SkipSegmentType.OUTRO)?.let(::add)
        }.filter { it.isValid }.sortedBy { it.startMs }
    }

    private suspend fun fetchFromTheIntroDbV4(
        tmdbId: Long?,
        imdbId: String?,
        season: Int?,
        episode: Int?,
    ): List<SkipSegment> {
        val body = executeTimedGet(
            url = "$normalizedTheIntroDbBase/media",
            params = buildMap {
                if (tmdbId != null) {
                    put("tmdb_id", tmdbId.toString())
                } else if (imdbId != null) {
                    put("imdb_id", imdbId)
                }
                if (season != null && episode != null) {
                    put("season", season.toString())
                    put("episode", episode.toString())
                }
            },
        ) ?: return emptyList()

        val dto = runCatching {
            json.decodeFromString<TheIntroDbV4ResponseDto>(body)
        }.getOrNull() ?: return emptyList()

        return buildList {
            dto.intro.forEach { it.toSegment(SkipSegmentType.INTRO)?.let(::add) }
            dto.recap.forEach { it.toSegment(SkipSegmentType.RECAP)?.let(::add) }
            dto.credits.forEach { it.toSegment(SkipSegmentType.CREDITS)?.let(::add) }
            dto.preview.forEach { it.toSegment(SkipSegmentType.PREVIEW)?.let(::add) }
        }.filter { it.isValid }.sortedBy { it.startMs }
    }

    private suspend fun executeTimedGet(
        url: String,
        params: Map<String, String>,
    ): String? {
        return try {
            withTimeoutOrNull(timeoutMs) {
                val response = httpClient.get(url) {
                    timeout {
                        requestTimeoutMillis = timeoutMs
                        connectTimeoutMillis = timeoutMs
                        socketTimeoutMillis = timeoutMs
                    }
                    params.forEach { (key, value) ->
                        parameter(key, value)
                    }
                }
                if (!response.status.isSuccess()) {
                    null
                } else {
                    response.bodyAsText()
                }
            }
        } catch (_: TimeoutCancellationException) {
            null
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Throwable) {
            null
        }
    }

    private fun IntroDbSegmentDto.toSegment(type: SkipSegmentType): SkipSegment? {
        val rawEnd = endSec ?: return null
        if (!rawEnd.isFinite() || rawEnd <= 0.0) return null
        val rawStart = startSec?.takeIf { it.isFinite() && it >= 0.0 } ?: 0.0
        val startMs = (rawStart * 1_000.0).roundToLong()
        val endMs = (rawEnd * 1_000.0).roundToLong()
        val segment = SkipSegment(type = type, startMs = startMs, endMs = endMs)
        return segment.takeIf { it.isValid }
    }

    private fun TheIntroDbV4SegmentDto.toSegment(type: SkipSegmentType): SkipSegment? {
        val rawEnd = endMs ?: return null
        if (rawEnd <= 0L) return null
        val rawStart = (startMs ?: 0L).coerceAtLeast(0L)
        val segment = SkipSegment(type = type, startMs = rawStart, endMs = rawEnd)
        return segment.takeIf { it.isValid }
    }

    companion object {
        const val DEFAULT_INTRODB_BASE_URL = "https://api.introdb.app"
        const val DEFAULT_THEINTRODB_BASE_URL = "https://api.theintrodb.org/v4"
        const val DEFAULT_TIMEOUT_MS = 4_000L
    }
}
