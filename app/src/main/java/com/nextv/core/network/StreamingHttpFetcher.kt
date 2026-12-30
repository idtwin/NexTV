package com.nextv.core.network

import io.ktor.client.HttpClient
import io.ktor.client.plugins.timeout
import io.ktor.client.request.prepareGet
import io.ktor.client.statement.bodyAsChannel
import io.ktor.utils.io.jvm.javaio.toInputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.InputStream
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Streams large HTTP GET payloads (M3U playlists, XMLTV feeds) as raw [InputStream]s on [Dispatchers.IO].
 */
interface StreamingHttpFetcher {
    suspend fun <T> getStream(
        url: String,
        block: suspend (statusCode: Int, inputStream: InputStream) -> T,
    ): T
}

@Singleton
class KtorStreamingHttpFetcher @Inject constructor(
    private val httpClient: HttpClient,
) : StreamingHttpFetcher {

    override suspend fun <T> getStream(
        url: String,
        block: suspend (statusCode: Int, inputStream: InputStream) -> T,
    ): T = withContext(Dispatchers.IO) {
        val cleanUrl = IptvUrlSanitizer.sanitize(url)
        require(cleanUrl.isNotBlank()) { "URL is empty." }
        httpClient.prepareGet(cleanUrl) {
            timeout {
                connectTimeoutMillis = 20_000L
                socketTimeoutMillis = 120_000L
                requestTimeoutMillis = 300_000L
            }
        }.execute { response ->
            val statusCode = response.status.value
            response.bodyAsChannel().toInputStream().use { inputStream ->
                block(statusCode, inputStream)
            }
        }
    }
}
