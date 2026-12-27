package com.nextv.data.addons

import android.app.Application
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.nextv.core.network.NexTVHttpClientFactory
import com.nextv.data.db.NexTVDatabase
import com.nextv.data.db.entity.AddonEntity
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class StremioSubtitleClientTest {

    private lateinit var database: NexTVDatabase

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room
            .inMemoryDatabaseBuilder(context, NexTVDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun fetchSubtitles_parsesMovieAndSeriesPaths_andFiltersInvalidUrls() = runBlocking {
        val requestedPaths = mutableListOf<String>()
        val client = createClient { request ->
            requestedPaths.add(request.url.encodedPath)
            when (request.url.encodedPath) {
                "/subtitles/movie/tt1234567.json" -> respondJson(
                    """
                    {
                      "subtitles": [
                        {"id": "1", "url": "https://subs.example.invalid/en.srt", "lang": "eng"},
                        {"id": "2", "url": "ftp://invalid.example.invalid/bad.srt", "lang": "spa"},
                        {"id": "3", "url": "not a url", "lang": "fra"},
                        {"id": "4", "url": "http://subs.example.invalid/es.vtt", "lang": "spa"}
                      ]
                    }
                    """.trimIndent(),
                )
                "/subtitles/series/tt1234567:1:1.json" -> respondJson(
                    """
                    {
                      "subtitles": [
                        {"id": "ep1", "url": "https://subs.example.invalid/s1e1-en.vtt", "lang": "en-US"}
                      ]
                    }
                    """.trimIndent(),
                )
                else -> respond(content = "Not Found", status = HttpStatusCode.NotFound)
            }
        }

        val movieSubs = client.fetchSubtitles("https://addon.example.invalid/manifest.json", "movie", "tt1234567")
        assertEquals(2, movieSubs.size)
        assertEquals("https://subs.example.invalid/en.srt", movieSubs[0].url)
        assertEquals("http://subs.example.invalid/es.vtt", movieSubs[1].url)

        val seriesSubs = client.fetchSubtitles("https://addon.example.invalid/manifest.json", "series", "tt1234567:1:1")
        assertEquals(1, seriesSubs.size)
        assertEquals("en-US", seriesSubs[0].lang)
        assertEquals(
            listOf("/subtitles/movie/tt1234567.json", "/subtitles/series/tt1234567:1:1.json"),
            requestedPaths,
        )
    }

    @Test
    fun fetchAggregatedSubtitles_prioritizesEnglish_attributesAddons_andIsolatesFailures() = runBlocking {
        val dao = database.addonDao()
        dao.upsert(
            AddonEntity(
                id = "sub-ok-1",
                name = "OpenSubs Mock",
                manifestUrl = "https://ok1.example.invalid/manifest.json",
                version = "1.0.0",
                resourcesJson = """["subtitles"]""",
                isEnabled = true,
                priority = 0,
                installedAtEpoch = 1L,
            ),
        )
        dao.upsert(
            AddonEntity(
                id = "sub-fail",
                name = "Broken Subs",
                manifestUrl = "https://fail.example.invalid/manifest.json",
                version = "1.0.0",
                resourcesJson = """["subtitles"]""",
                isEnabled = true,
                priority = 1,
                installedAtEpoch = 2L,
            ),
        )
        dao.upsert(
            AddonEntity(
                id = "sub-slow",
                name = "Slow Subs",
                manifestUrl = "https://slow.example.invalid/manifest.json",
                version = "1.0.0",
                resourcesJson = """["subtitles"]""",
                isEnabled = true,
                priority = 2,
                installedAtEpoch = 3L,
            ),
        )
        dao.upsert(
            AddonEntity(
                id = "stream-only",
                name = "Stream Only",
                manifestUrl = "https://streamonly.example.invalid/manifest.json",
                version = "1.0.0",
                resourcesJson = """["stream"]""",
                isEnabled = true,
                priority = 3,
                installedAtEpoch = 4L,
            ),
        )

        var streamOnlyCalled = false
        val client = createClient { request ->
            when (request.url.host) {
                "ok1.example.invalid" -> respondJson(
                    """
                    {
                      "subtitles": [
                        {"id": "es1", "url": "https://cdn.example.invalid/es.srt", "lang": "spa"},
                        {"id": "fr1", "url": "https://cdn.example.invalid/fr.srt", "lang": "fre"},
                        {"id": "en1", "url": "https://cdn.example.invalid/en.srt", "lang": "eng"},
                        {"id": "en-dup", "url": "https://cdn.example.invalid/en.srt", "lang": "en"},
                        {"id": "bad", "url": "javascript:alert(1)", "lang": "eng"}
                      ]
                    }
                    """.trimIndent(),
                )
                "fail.example.invalid" -> error("Simulated network failure")
                "slow.example.invalid" -> {
                    delay(1_000L)
                    respondJson("""{"subtitles":[]}""")
                }
                "streamonly.example.invalid" -> {
                    streamOnlyCalled = true
                    respondJson("""{"subtitles":[]}""")
                }
                else -> respond(content = "Not Found", status = HttpStatusCode.NotFound)
            }
        }

        val repo = AddonRepository(
            addonDao = dao,
            addonClient = client,
            json = NexTVHttpClientFactory.createNexTVJson(),
            perAddonTimeoutMillis = 250L,
        )

        val result = repo.fetchAggregatedSubtitles(type = "movie", id = "tt1234567")
        assertFalse(streamOnlyCalled)
        assertEquals(3, result.size)
        // English comes first, then French, then Spanish alphabetically
        assertEquals(listOf("eng", "fre", "spa"), result.map { it.lang })
        assertTrue(result.all { it.addonName == "OpenSubs Mock" && it.addonId == "sub-ok-1" })
        assertEquals("English", StremioSubtitleUtils.displayLanguageName("eng"))
        assertEquals("Portuguese (Brazil)", StremioSubtitleUtils.displayLanguageName("pob"))
    }

    private fun createClient(
        handler: suspend io.ktor.client.engine.mock.MockRequestHandleScope.(
            io.ktor.client.request.HttpRequestData,
        ) -> io.ktor.client.request.HttpResponseData,
    ): StremioAddonClient {
        val json = NexTVHttpClientFactory.createNexTVJson()
        val httpClient = NexTVHttpClientFactory.createHttpClient(
            engine = MockEngine { request -> handler(request) },
            json = json,
        )
        return StremioAddonClient(httpClient = httpClient, json = json)
    }

    private fun io.ktor.client.engine.mock.MockRequestHandleScope.respondJson(body: String) =
        respond(
            content = body,
            status = HttpStatusCode.OK,
            headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
        )
}
