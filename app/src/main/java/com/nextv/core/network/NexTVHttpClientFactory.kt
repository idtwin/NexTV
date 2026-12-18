package com.nextv.core.network

import io.ktor.client.HttpClient
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.http.ContentType
import io.ktor.serialization.kotlinx.json.json
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.json.Json

/**
 * Builds lenient JSON serializers and configured Ktor clients shared across NexTV and JVM tests.
 */
object NexTVHttpClientFactory {
    @OptIn(ExperimentalSerializationApi::class)
    fun createNexTVJson(): Json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
        explicitNulls = false
    }

    fun createHttpClient(
        engine: HttpClientEngine,
        json: Json = createNexTVJson(),
    ): HttpClient = HttpClient(engine) {
        followRedirects = true
        install(ContentNegotiation) {
            json(json)
            json(json, contentType = ContentType.Text.Plain)
        }
        install(HttpTimeout) {
            connectTimeoutMillis = 20_000L
            socketTimeoutMillis = 120_000L
            requestTimeoutMillis = 300_000L
        }
    }
}
