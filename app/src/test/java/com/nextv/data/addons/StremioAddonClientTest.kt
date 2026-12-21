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
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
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
class StremioAddonClientTest {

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
    fun normalizeBaseUrl_andManifestAndSeriesStreamParsing() = runTest {
        val secretConfigSegment = "user-cfg-secret-token-9876543210abcdef"
        val rawManifestUrl = "stremio://addon.example.invalid/$secretConfigSegment/manifest.json"

        val client = createClient { request ->
            when (request.url.encodedPath) {
                "/$secretConfigSegment/manifest.json" -> respondJson(
                    """
                    {
                      "id": "org.example.byo",
                      "name": "Example BYO Add-on",
                      "version": "1.4.0",
                      "description": "Test add-on",
                      "resources": [
                        "catalog",
                        {"name": "stream", "types": ["movie", "series"]},
                        "subtitles"
                      ],
                      "types": ["movie", "series"],
                      "catalogs": [{"type": "movie", "id": "top", "name": "Top Picks"}]
                    }
                    """.trimIndent(),
                )
                "/$secretConfigSegment/stream/series/tt1234567:1:2.json" -> respondJson(
                    """
                    {
                      "streams": [
                        {
                          "name": "Direct Source\n4K DV HEVC Atmos",
                          "title": "Show.S01E02.2160p.DV.HEVC.Atmos.mkv",
                          "url": "https://cdn.example.invalid/s01e02.mkv",
                          "behaviorHints": {"bingeGroup": "bg-4k", "videoSize": 2500000000}
                        },
                        {
                          "name": "Torrent Source\n1080p x264",
                          "description": "Show.S01E02.1080p.WEB.x264.mkv",
                          "infoHash": "abcdef0123456789abcdef0123456789abcdef01",
                          "fileIdx": 1
                        }
                      ]
                    }
                    """.trimIndent(),
                )
                else -> respond(content = "Not Found", status = HttpStatusCode.NotFound)
            }
        }

        assertEquals(
            "https://addon.example.invalid/$secretConfigSegment",
            client.normalizeBaseUrl(rawManifestUrl),
        )

        val manifest = client.fetchManifest(rawManifestUrl)
        assertEquals("Example BYO Add-on", manifest.name)
        assertEquals(listOf("catalog", "stream", "subtitles"), manifest.resources)
        assertEquals("Top Picks", manifest.catalogs.single().name)

        val streams = client.fetchStreams(rawManifestUrl, type = "series", id = "tt1234567:1:2")
        assertEquals(2, streams.size)
        assertEquals(listOf("4K", "DV", "HEVC", "Atmos"), streams[0].badges)
        assertEquals(2500000000L, streams[0].videoSizeBytes)
        assertEquals("abcdef0123456789abcdef0123456789abcdef01", streams[1].infoHash)
        assertEquals(1, streams[1].fileIdx)

        val candidate = streams[1].toDebridCandidate(season = 1, episode = 2, addonName = manifest.name)
        assertEquals(1, candidate.season)
        assertEquals(2, candidate.episode)
        assertEquals(1, candidate.fileIdx)
    }

    @Test
    fun addonRepository_persistsManifestsAndAggregatesConcurrentlyWithoutLeakingUrls() = runBlocking {
        val secretPathHealthy = "cfg-healthy-token-1234567890abcdef"
        val secretPathBroken = "cfg-secret-token-should-never-leak-9999"
        val secretPathSlow = "cfg-slow-token-888888888888888888"

        val dao = database.addonDao()
        dao.upsert(
            AddonEntity(
                id = "a1",
                name = "addon1",
                manifestUrl = "https://healthy.example.invalid/$secretPathHealthy/manifest.json",
                version = "pending",
                isEnabled = true,
                priority = 0,
                installedAtEpoch = 100L,
            ),
        )
        dao.upsert(
            AddonEntity(
                id = "a2",
                name = "Slow Addon",
                manifestUrl = "https://slow.example.invalid/$secretPathSlow/manifest.json",
                version = "pending",
                isEnabled = true,
                priority = 1,
                installedAtEpoch = 200L,
            ),
        )
        dao.upsert(
            AddonEntity(
                id = "a3",
                name = "Broken Addon",
                manifestUrl = "https://broken.example.invalid/$secretPathBroken/manifest.json",
                version = "pending",
                isEnabled = true,
                priority = 2,
                installedAtEpoch = 300L,
            ),
        )

        val client = createClient { request ->
            val host = request.url.host
            val path = request.url.encodedPath
            when {
                host == "healthy.example.invalid" && path.endsWith("/manifest.json") -> respondJson(
                    """{"id":"id.a1","name":"Healthy Mock","version":"2.0.0","resources":["stream","catalog"]}""",
                )
                host == "healthy.example.invalid" && path.endsWith("/stream/movie/tt9999999.json") -> respondJson(
                    """{"streams":[{"name":"1080p HEVC","url":"https://stream.example.invalid/movie.mkv"}]}""",
                )
                host == "slow.example.invalid" -> {
                    delay(1_000L)
                    respondJson("""{"streams":[]}""")
                }
                host == "broken.example.invalid" -> {
                    error("Failed request to https://broken.example.invalid/$secretPathBroken/stream/movie/tt9999999.json")
                }
                else -> respond(content = "Not Found", status = HttpStatusCode.NotFound)
            }
        }

        val repo = AddonRepository(
            addonDao = dao,
            addonClient = client,
            json = NexTVHttpClientFactory.createNexTVJson(),
            perAddonTimeoutMillis = 300L,
        )

        val refreshSummary = repo.refreshAllManifests()
        assertEquals(1, refreshSummary.updatedCount)
        assertEquals(2, refreshSummary.failedCount)

        val storedHealthy = dao.getAll().first().first { it.id == "a1" }
        assertEquals("Healthy Mock", storedHealthy.name)
        assertEquals(listOf("stream", "catalog"), repo.parseResources(storedHealthy.resourcesJson))

        // Verify catalogsJson with extra filters round-trips cleanly
        dao.updateManifestMetadata(
            id = "a1",
            name = "Healthy Mock",
            version = "2.0.0",
            description = "Test",
            resourcesJson = """["stream","catalog"]""",
            catalogsJson = """[{"type":"movie","id":"top","name":"Top Picks","extra":[{"name":"genre","isRequired":false,"options":["Action","Drama"]}]}]""",
        )
        val parsedCatalogs = repo.parseCatalogs(dao.getById("a1")?.catalogsJson)
        assertEquals(1, parsedCatalogs.size)
        assertEquals("Top Picks", parsedCatalogs.single().name)
        assertEquals(listOf("Action", "Drama"), parsedCatalogs.single().extra.single().options)

        val aggregated = repo.fetchAggregatedStreams(type = "movie", id = "tt9999999")
        assertEquals(1, aggregated.allStreams.size)
        assertEquals("https://stream.example.invalid/movie.mkv", aggregated.allStreams.single().url)
        assertEquals(2, aggregated.errors.size)

        aggregated.errors.forEach { err ->
            assertFalse("Secret path leaked: ${err.message}", err.message.contains(secretPathBroken))
            assertFalse("Raw host leaked: ${err.message}", err.message.contains("broken.example.invalid"))
            assertTrue(err.message.isNotBlank())
        }
    }

    @Test
    fun addonRepository_previewsManifestRefreshesByIdAndPreservesPriorityOrder() = runBlocking {
        val dao = database.addonDao()
        val secretSegment = "secret-user-key-999"
        val client = createClient { request ->
            when {
                request.url.encodedPath.endsWith("/$secretSegment/manifest.json") -> respondJson(
                    """{"id":"id.preview","name":"Preview Mock","version":"2.4.0","resources":["stream","subtitles"]}""",
                )
                else -> respond(content = "Not Found", status = HttpStatusCode.NotFound)
            }
        }
        val repo = AddonRepository(
            addonDao = dao,
            addonClient = client,
            json = NexTVHttpClientFactory.createNexTVJson(),
        )

        val previewOk = repo.previewManifest("stremio://preview.example.invalid/$secretSegment")
        assertTrue(previewOk.ok)
        assertEquals("https://preview.example.invalid/$secretSegment/manifest.json", previewOk.normalizedUrl)
        assertEquals("https://preview.example.invalid", previewOk.maskedHost)
        assertEquals("Preview Mock", previewOk.manifest?.name)

        val previewFail = repo.previewManifest("https://missing.example.invalid/hidden-token-123/manifest.json")
        assertFalse(previewFail.ok)
        assertFalse(previewFail.errorMessage.orEmpty().contains("hidden-token-123"))

        dao.upsert(
            AddonEntity(
                id = "p1",
                name = "First",
                manifestUrl = "https://preview.example.invalid/$secretSegment/manifest.json",
                version = "pending",
                priority = 0,
                installedAtEpoch = 100L,
            ),
        )
        dao.upsert(
            AddonEntity(
                id = "p2",
                name = "Second",
                manifestUrl = "https://other.example.invalid/manifest.json",
                version = "1.0.0",
                priority = 1,
                installedAtEpoch = 200L,
            ),
        )
        val refreshed = repo.refreshManifestById("p1")
        assertTrue(refreshed?.succeeded == true)
        assertEquals("Preview Mock", dao.getById("p1")?.name)
        assertEquals("2.4.0", dao.getById("p1")?.version)

        dao.updatePriority("p2", 0)
        dao.updatePriority("p1", 1)
        assertEquals(listOf("p2", "p1"), dao.getAllOnce().map { it.id })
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
