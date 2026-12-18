package com.nextv.core.network

import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import kotlinx.serialization.json.Json
import java.util.concurrent.TimeUnit
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object NetworkModule {
    @Provides
    @Singleton
    fun provideNexTVJson(): Json = NexTVHttpClientFactory.createNexTVJson()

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
}
