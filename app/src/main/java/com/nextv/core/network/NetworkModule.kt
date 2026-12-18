package com.nextv.core.network

import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit
import javax.inject.Named
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object NetworkModule {
    @Provides
    @Singleton
    fun provideNexTVJson(): Json = NexTVHttpClientFactory.createNexTVJson()

    @Provides
    @Singleton
    @Named("streamingOkHttp")
    fun provideStreamingOkHttpClient(): OkHttpClient =
        OkHttpClient.Builder()
            .followRedirects(true)
            .followSslRedirects(true)
            .retryOnConnectionFailure(true)
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .build()

    @Provides
    @Singleton
    fun provideHttpClient(json: Json): HttpClient {
        val engine = OkHttp.create {
            config {
                followRedirects(true)
                followSslRedirects(true)
                connectTimeout(20, TimeUnit.SECONDS)
                readTimeout(120, TimeUnit.SECONDS)
                writeTimeout(30, TimeUnit.SECONDS)
            }
        }
        return NexTVHttpClientFactory.createHttpClient(engine = engine, json = json)
    }

    @Provides
    @Singleton
    fun provideStreamingHttpFetcher(httpClient: HttpClient): StreamingHttpFetcher =
        KtorStreamingHttpFetcher(httpClient)

    @Provides
    @Singleton
    @Named("realDebridRateLimiter")
    fun provideRealDebridRateLimiter(): RateLimiter =
        RateLimiter(
            maxRequests = RateLimiter.REAL_DEBRID_SAFE_RPM,
            windowMillis = RateLimiter.DEFAULT_WINDOW_MILLIS,
        )

    @Provides
    @Singleton
    fun provideETagCache(): ETagCache = ETagCache()
}
