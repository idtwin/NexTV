package com.nextv.data.debrid

import com.nextv.core.network.ETagCache
import com.nextv.core.network.RateLimiter
import com.nextv.core.network.SafeNetworkError
import io.ktor.client.HttpClient
import io.ktor.client.request.delete
import io.ktor.client.request.forms.FormDataContent
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.Parameters
import io.ktor.http.encodeURLPathPart
import io.ktor.http.isSuccess
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import javax.inject.Inject
import javax.inject.Named
import javax.inject.Singleton

/**
 * REST client for Real-Debrid v1.0 endpoints with 220 req/min rate limiting,
 * ETag 304 caching on GETs, and typed error mapping.
 * Never calls removed `/torrents/instantAvailability`.
 */
@Singleton
class RealDebridApiClient internal constructor(
    baseUrl: String,
    private val httpClient: HttpClient,
    private val json: Json,
    private val rateLimiter: RateLimiter,
    private val etagCache: ETagCache,
) {
    @Inject
    constructor(
        httpClient: HttpClient,
        json: Json,
        @Named("realDebridRateLimiter") rateLimiter: RateLimiter,
        etagCache: ETagCache,
    ) : this(
        baseUrl = DEFAULT_BASE_URL,
        httpClient = httpClient,
        json = json,
        rateLimiter = rateLimiter,
        etagCache = etagCache,
    )

    private val normalizedBaseUrl = baseUrl.trimEnd('/') + "/"

    suspend fun getUser(
        token: String,
        bypassCache: Boolean = true,
    ): RealDebridUserDto {
        val body = executeGet(
            token = token,
            url = "${normalizedBaseUrl}user",
            bypassCache = bypassCache,
        )
        return decodeJson(body)
    }

    suspend fun getTorrents(
        token: String,
        limit: Int = 50,
        bypassCache: Boolean = false,
    ): List<RealDebridTorrentSummaryDto> {
        val boundedLimit = limit.coerceIn(1, 5_000)
        val body = executeGet(
            token = token,
            url = "${normalizedBaseUrl}torrents?limit=$boundedLimit",
            bypassCache = bypassCache,
        )
        return decodeJson(body)
    }

    suspend fun getActiveCount(
        token: String,
        bypassCache: Boolean = false,
    ): RealDebridActiveCountDto {
        val body = executeGet(
            token = token,
            url = "${normalizedBaseUrl}torrents/activeCount",
            bypassCache = bypassCache,
        )
        return decodeJson(body)
    }

    suspend fun addMagnet(
        token: String,
        magnetUri: String,
    ): RealDebridAddMagnetDto {
        val cleanMagnet = magnetUri.trim()
        if (cleanMagnet.isEmpty()) {
            throw RealDebridError.BadRequest(httpStatus = 400, detail = "Magnet URI is empty.")
        }
        val body = executePostForm(
            token = token,
            url = "${normalizedBaseUrl}torrents/addMagnet",
            params = Parameters.build {
                append("magnet", cleanMagnet)
            },
        )
        return decodeJson(body)
    }

    suspend fun getTorrentInfo(
        token: String,
        torrentId: String,
        bypassCache: Boolean = true,
    ): RealDebridTorrentInfoDto {
        val encodedId = torrentId.trim().encodeURLPathPart()
        val body = executeGet(
            token = token,
            url = "${normalizedBaseUrl}torrents/info/$encodedId",
            bypassCache = bypassCache,
        )
        return decodeJson(body)
    }

    suspend fun selectFiles(
        token: String,
        torrentId: String,
        fileIds: List<Int>,
    ) {
        val filesValue = if (fileIds.isEmpty()) "all" else fileIds.joinToString(",")
        val encodedId = torrentId.trim().encodeURLPathPart()
        executePostForm(
            token = token,
            url = "${normalizedBaseUrl}torrents/selectFiles/$encodedId",
            params = Parameters.build {
                append("files", filesValue)
            },
        )
    }

    suspend fun deleteTorrent(
        token: String,
        torrentId: String,
    ) = withContext(Dispatchers.IO) {
        val cleanToken = requireToken(token)
        val encodedId = torrentId.trim().encodeURLPathPart()
        rateLimiter.acquire()
        val response = try {
            httpClient.delete("${normalizedBaseUrl}torrents/delete/$encodedId") {
                header(HttpHeaders.Authorization, "Bearer $cleanToken")
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            throw RealDebridError.NetworkError(SafeNetworkError.summarize(t), t)
        }
        if (!response.status.isSuccess() && response.status != HttpStatusCode.NotFound) {
            throw mapError(response.status.value, response.bodyAsText())
        }
    }

    suspend fun unrestrictLink(
        token: String,
        link: String,
    ): RealDebridUnrestrictedLinkDto {
        val cleanLink = link.trim()
        if (cleanLink.isEmpty()) {
            throw RealDebridError.BadRequest(httpStatus = 400, detail = "Host link is empty.")
        }
        val body = executePostForm(
            token = token,
            url = "${normalizedBaseUrl}unrestrict/link",
            params = Parameters.build {
                append("link", cleanLink)
            },
        )
        return decodeJson(body)
    }

    private suspend fun executeGet(
        token: String,
        url: String,
        bypassCache: Boolean,
    ): String = withContext(Dispatchers.IO) {
        val cleanToken = requireToken(token)
        val cacheKey = etagCache.keyFor(url = url, authScope = cleanToken)
        val cached = if (!bypassCache) etagCache.get(cacheKey) else null

        rateLimiter.acquire()
        val response = try {
            httpClient.get(url) {
                header(HttpHeaders.Authorization, "Bearer $cleanToken")
                if (cached != null) {
                    header(HttpHeaders.IfNoneMatch, cached.etag)
                }
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            throw RealDebridError.NetworkError(SafeNetworkError.summarize(t), t)
        }

        if (response.status == HttpStatusCode.NotModified && cached != null) {
            return@withContext cached.body
        }

        val bodyText = response.bodyAsText()
        if (!response.status.isSuccess()) {
            throw mapError(response.status.value, bodyText)
        }

        val responseEtag = response.headers[HttpHeaders.ETag]
        if (!responseEtag.isNullOrBlank()) {
            etagCache.put(key = cacheKey, etag = responseEtag, body = bodyText)
        }
        bodyText
    }

    private suspend fun executePostForm(
        token: String,
        url: String,
        params: Parameters,
    ): String = withContext(Dispatchers.IO) {
        val cleanToken = requireToken(token)
        rateLimiter.acquire()
        val response = try {
            httpClient.post(url) {
                header(HttpHeaders.Authorization, "Bearer $cleanToken")
                setBody(FormDataContent(params))
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            throw RealDebridError.NetworkError(SafeNetworkError.summarize(t), t)
        }

        val bodyText = response.bodyAsText()
        if (!response.status.isSuccess()) {
            throw mapError(response.status.value, bodyText)
        }
        bodyText
    }

    private inline fun <reified T> decodeJson(rawBody: String): T =
        try {
            json.decodeFromString<T>(rawBody)
        } catch (t: Throwable) {
            throw RealDebridError.NetworkError(
                detail = "Unexpected response format from Real-Debrid.",
                cause = t,
            )
        }

    private fun requireToken(token: String): String {
        val trimmed = token.trim()
        if (trimmed.isEmpty()) {
            throw RealDebridError.Unauthorized(detail = "Real-Debrid token is not configured.")
        }
        return trimmed
    }

    private fun mapError(
        httpStatus: Int,
        rawBody: String,
    ): RealDebridError {
        val parsedError = runCatching { json.decodeFromString<RealDebridErrorDto>(rawBody) }.getOrNull()
        val errorCode = parsedError?.errorCode
        val rawDetail = parsedError?.error?.takeIf { it.isNotBlank() } ?: "Real-Debrid HTTP $httpStatus"
        val cleanDetail = SafeNetworkError.sanitizeMessage(rawDetail)
        val lowerDetail = rawDetail.lowercase()

        return when {
            httpStatus == 401 || errorCode == 8 || errorCode == 9 ->
                RealDebridError.Unauthorized(errorCode = errorCode, detail = cleanDetail)

            httpStatus == 429 || errorCode == 34 ->
                RealDebridError.RateLimited(errorCode = errorCode, detail = cleanDetail)

            httpStatus == 451 ||
                errorCode in INFRINGING_ERROR_CODES ||
                lowerDetail.contains("infringing") ||
                lowerDetail.contains("copyright") ||
                lowerDetail.contains("unavailable_file") ||
                lowerDetail.contains("blocked") ->
                RealDebridError.InfringingOrBlocked(errorCode = errorCode, detail = cleanDetail)

            httpStatus in 500..599 || errorCode == 25 ->
                RealDebridError.ServiceUnavailable(
                    httpStatus = httpStatus,
                    errorCode = errorCode,
                    detail = cleanDetail,
                )

            else ->
                RealDebridError.BadRequest(
                    httpStatus = httpStatus,
                    errorCode = errorCode,
                    detail = cleanDetail,
                )
        }
    }

    companion object {
        const val DEFAULT_BASE_URL = "https://api.real-debrid.com/rest/1.0/"
        private val INFRINGING_ERROR_CODES = setOf(16, 24, 35)
    }
}
