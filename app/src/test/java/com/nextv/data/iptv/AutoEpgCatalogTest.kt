package com.nextv.data.iptv

import android.app.Application
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.nextv.core.crypto.IptvMode
import com.nextv.core.crypto.IptvProfileSecret
import com.nextv.core.crypto.PairingSubmission
import com.nextv.core.crypto.PlaybackPrefs
import com.nextv.core.crypto.VaultRepository
import com.nextv.core.crypto.VaultSecrets
import com.nextv.core.network.KtorStreamingHttpFetcher
import com.nextv.core.network.NexTVHttpClientFactory
import com.nextv.data.db.NexTVDatabase
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.io.File
import java.time.Instant
import java.util.zip.GZIPOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class AutoEpgCatalogTest {

    private lateinit var database: NexTVDatabase
    private lateinit var cacheDir: File
    private val fixedNow = Instant.parse("2026-12-18T12:00:00Z").toEpochMilli()

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, NexTVDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        cacheDir = File(context.cacheDir, "auto_epg_test_${System.nanoTime()}").apply { mkdirs() }
    }

    @After
    fun tearDown() {
        database.close()
        cacheDir.deleteRecursively()
    }

    @Test
    fun detectPlaylistRegions_ranksDominantRegionsAndCapsToTopThree() {
        val channels = buildList {
            repeat(5) { add(ChannelRegionHint(name = "ID - RCTI $it", groupTitle = "Indonesia")) }
            repeat(4) { add(ChannelRegionHint(name = "UK: BBC One $it", tvgId = "bbc$it.uk")) }
            repeat(3) { add(ChannelRegionHint(name = "US| NBC $it", tvgId = "nbc$it.us")) }
            repeat(2) { add(ChannelRegionHint(name = "DE| ARD $it", groupTitle = "Germany")) }
            add(ChannelRegionHint(name = "FR| TF1", groupTitle = "France"))
        }

        val detected = AutoEpgCatalog.detectPlaylistRegions(channels, maxRegions = 3)
        assertEquals(listOf("ID", "UK", "US"), detected)
    }

    @Test
    fun waterfall_fallsBackFromFailingPrimaryToMirrorWithoutAbortingSync() = runTest {
        val vault = FakeVault(
            secrets = VaultSecrets(
                iptvProfiles = listOf(
                    IptvProfileSecret(
                        id = "prof-id",
                        name = "ID Playlist",
                        mode = IptvMode.M3U,
                        m3uUrl = "https://playlist.example.invalid/id.m3u",
                        enabled = true,
                    ),
                ),
            ),
            prefs = PlaybackPrefs(autoEpgFallbackEnabled = true),
        )

        val m3u = """
            #EXTM3U
            #EXTINF:-1 group-title="Indonesia",ID - TransTV HD
            https://streams.example.invalid/transtv.m3u8
            #EXTINF:-1 group-title="Indonesia",ID - Kompas TV FHD
            https://streams.example.invalid/kompas.m3u8
        """.trimIndent()

        val mirrorXml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <tv>
              <channel id="TransTV.id"><display-name>Trans TV</display-name></channel>
              <channel id="KompasTV.id"><display-name>Kompas TV</display-name></channel>
              <channel id="Unrelated.id"><display-name>Random Other</display-name></channel>
              <programme start="20261218113000 +0000" stop="20261218130000 +0000" channel="TransTV.id">
                <title>Afternoon News ID</title>
              </programme>
              <programme start="20261218113000 +0000" stop="20261218130000 +0000" channel="Unrelated.id">
                <title>Should Be Discarded</title>
              </programme>
            </tv>
        """.trimIndent()
        val mirrorGz = ByteArrayOutputStream().also { out ->
            GZIPOutputStream(out).use { it.write(mirrorXml.toByteArray(Charsets.UTF_8)) }
        }.toByteArray()

        val requestedUrls = mutableListOf<String>()
        val json = NexTVHttpClientFactory.createNexTVJson()
        val httpClient = NexTVHttpClientFactory.createHttpClient(
            engine = MockEngine { request ->
                val url = request.url.toString()
                requestedUrls.add(url)
                when {
                    url == "https://playlist.example.invalid/id.m3u" -> respond(
                        content = m3u,
                        status = HttpStatusCode.OK,
                        headers = headersOf(HttpHeaders.ContentType, ContentType.Text.Plain.toString()),
                    )
                    url.contains("epgshare01.online/epgshare01/epg_ripper_ID1.xml.gz") ->
                        respond(content = "Upstream down", status = HttpStatusCode.ServiceUnavailable)
                    url.contains("open-epg.com/files/indonesia.xml.gz") -> respond(
                        content = mirrorGz,
                        status = HttpStatusCode.OK,
                        headers = headersOf(HttpHeaders.ContentType, ContentType.Application.OctetStream.toString()),
                    )
                    else -> respond(content = "Not Found", status = HttpStatusCode.NotFound)
                }
            },
            json = json,
        )

        val manager = IptvSyncManager(
            vaultRepository = vault,
            iptvSourceDao = database.iptvSourceDao(),
            categoryDao = database.categoryDao(),
            channelDao = database.channelDao(),
            epgProgramDao = database.epgProgramDao(),
            xtreamApiClient = XtreamApiClient(httpClient, json),
            streamingHttpFetcher = KtorStreamingHttpFetcher(httpClient),
            m3uParser = M3uStreamingParser(),
            xmltvParser = XmltvStreamingParser(),
            nowProvider = { fixedNow },
            cacheDirProvider = { cacheDir },
        )

        manager.syncProfile("prof-id")

        val state = manager.syncState.value as IptvSyncState.Success
        assertEquals(2, state.channelCount)
        assertEquals(1, state.programCount)
        assertEquals(1, state.matchedChannelCount)
        assertEquals(2, state.visibleChannelCount)
        assertEquals("EPG matched 1 / 2 channels", state.epgMatchSummary)
        assertNull(state.warning)
        assertTrue(requestedUrls.any { it.contains("epg_ripper_ID1.xml.gz") })
        assertTrue(requestedUrls.any { it.contains("open-epg.com/files/indonesia.xml.gz") })

        // Verify unmatched channel was discarded
        assertEquals(1, database.epgProgramDao().countAll())
        // Verify auto-matched epgChannelId was persisted
        val source = database.iptvSourceDao().getByProfileId("prof-id")!!
        val channels = database.channelDao().getBySourceOnce(source.id)
        val transTv = channels.first { it.name.contains("TransTV") }
        assertEquals("TransTV.id", transTv.epgChannelId)
        assertNotNull(cacheDir.listFiles())
        assertTrue(cacheDir.listFiles().orEmpty().isEmpty())
    }

    @Test
    fun catalogUrls_neverContainDeadIptvOrgEpgDomain() {
        AutoEpgCatalog.FEEDS_BY_REGION.values.forEach { feed ->
            assertFalse(feed.primaryUrl.contains("iptv-org.github.io/epg"))
            feed.mirrorUrls.forEach { mirror ->
                assertFalse(mirror.contains("iptv-org.github.io/epg"))
            }
        }
    }

    @Test
    fun syncSingleFeed_closesHttpStreamBeforePass1MatchingAndPass2Run() = runTest {
        val vault = FakeVault(
            secrets = VaultSecrets(
                iptvProfiles = listOf(
                    IptvProfileSecret(
                        id = "prof-stream-close",
                        name = "Close Scope Test",
                        mode = IptvMode.M3U,
                        m3uUrl = "https://playlist.example.invalid/close.m3u",
                        xmltvUrl = "https://epg.example.invalid/feed.xml.gz",
                        enabled = true,
                    ),
                ),
            ),
            prefs = PlaybackPrefs(autoEpgFallbackEnabled = false),
        )
        val m3u = """
            #EXTM3U
            #EXTINF:-1 group-title="US",US| Test One HD
            https://streams.example.invalid/one.m3u8
        """.trimIndent()
        val xml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <tv>
              <channel id="TestOne.us2"><display-name>Test One</display-name></channel>
              <programme start="20261218113000 +0000" stop="20261218130000 +0000" channel="TestOne.us2">
                <title>Live Show</title>
              </programme>
            </tv>
        """.trimIndent()
        val gzBytes = ByteArrayOutputStream().also { out ->
            GZIPOutputStream(out).use { it.write(xml.toByteArray(Charsets.UTF_8)) }
        }.toByteArray()

        var epgStreamOpen = false
        var wasOpenDuringDbInsert = false
        val trackingFetcher = object : com.nextv.core.network.StreamingHttpFetcher {
            override suspend fun <T> getStream(
                url: String,
                block: suspend (statusCode: Int, inputStream: java.io.InputStream) -> T,
            ): T {
                return if (url.endsWith(".m3u")) {
                    block(200, java.io.ByteArrayInputStream(m3u.toByteArray(Charsets.UTF_8)))
                } else {
                    epgStreamOpen = true
                    try {
                        block(200, java.io.ByteArrayInputStream(gzBytes))
                    } finally {
                        epgStreamOpen = false
                    }
                }
            }
        }

        val json = NexTVHttpClientFactory.createNexTVJson()
        val dummyHttp = NexTVHttpClientFactory.createHttpClient(MockEngine { respond("") }, json)
        val manager = IptvSyncManager(
            vaultRepository = vault,
            iptvSourceDao = database.iptvSourceDao(),
            categoryDao = database.categoryDao(),
            channelDao = database.channelDao(),
            epgProgramDao = object : com.nextv.data.db.dao.EpgProgramDao by database.epgProgramDao() {
                override suspend fun insertAll(programs: List<com.nextv.data.db.entity.EpgProgramEntity>): List<Long> {
                    wasOpenDuringDbInsert = epgStreamOpen
                    return database.epgProgramDao().insertAll(programs)
                }
            },
            xtreamApiClient = XtreamApiClient(dummyHttp, json),
            streamingHttpFetcher = trackingFetcher,
            m3uParser = M3uStreamingParser(),
            xmltvParser = XmltvStreamingParser(),
            nowProvider = { fixedNow },
            cacheDirProvider = { cacheDir },
        )

        manager.syncProfile("prof-stream-close")

        val state = manager.syncState.value as IptvSyncState.Success
        assertEquals(1, state.programCount)
        assertEquals(1, state.matchedChannelCount)
        assertFalse("HTTP stream must be closed before Pass 2 DB insert runs", wasOpenDuringDbInsert)
        assertTrue(cacheDir.listFiles().orEmpty().isEmpty())
    }

    private class FakeVault(
        secrets: VaultSecrets,
        prefs: PlaybackPrefs,
    ) : VaultRepository {
        private val secretsFlow = MutableStateFlow(secrets)
        private val prefsFlow = MutableStateFlow(prefs)
        override val secrets: Flow<VaultSecrets> = secretsFlow
        override val playbackPrefs: Flow<PlaybackPrefs> = prefsFlow
        override suspend fun currentSecrets(): VaultSecrets = secretsFlow.value
        override suspend fun applyPairingUpdate(submission: PairingSubmission) = Unit
        override suspend fun updateXtreamSource(serverUrl: String, username: String, password: String) = Unit
        override suspend fun updateM3uSource(m3uUrl: String, xmltvUrl: String) = Unit
        override suspend fun clearIptvConfig() = Unit
        override suspend fun updateRealDebridToken(token: String) = Unit
        override suspend fun clearRealDebridToken() = Unit
        override suspend fun updateTmdbApiKey(apiKey: String) = Unit
        override suspend fun clearTmdbApiKey() = Unit
        override suspend fun addAddonManifestUrl(rawUrl: String) = Unit
        override suspend fun setAddonEnabled(addonId: String, enabled: Boolean) = Unit
        override suspend fun removeAddon(addonId: String, manifestUrl: String) = Unit
        override suspend fun updatePlaybackPrefs(transform: (PlaybackPrefs) -> PlaybackPrefs) {
            prefsFlow.value = transform(prefsFlow.value)
        }
    }
}
