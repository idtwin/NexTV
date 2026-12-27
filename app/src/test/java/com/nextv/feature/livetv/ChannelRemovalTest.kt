package com.nextv.feature.livetv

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
import com.nextv.data.db.entity.CategoryEntity
import com.nextv.data.db.entity.ChannelEntity
import com.nextv.data.db.entity.IptvSourceEntity
import com.nextv.data.iptv.ActiveIptvFilter
import com.nextv.data.iptv.IptvSyncManager
import com.nextv.data.iptv.M3uStreamingParser
import com.nextv.data.iptv.XmltvStreamingParser
import com.nextv.data.iptv.XtreamApiClient
import com.nextv.player.PreviousChannelHistory
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class ChannelRemovalTest {

    private lateinit var database: NexTVDatabase
    private lateinit var cacheDir: File

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, NexTVDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        cacheDir = File(context.cacheDir, "channel_removal_test_${System.nanoTime()}").apply { mkdirs() }
    }

    @After
    fun tearDown() {
        database.close()
        cacheDir.deleteRecursively()
    }

    @Test
    fun hidingChannel_removesFromLiveTvEpgFavoritesSearchAndHistory_andRestoresCleanly() = runTest {
        val srcId = database.iptvSourceDao().insert(
            IptvSourceEntity(
                profileId = "p1",
                name = "Test Source",
                type = "M3U",
                serverUrl = "vault://m3u",
                isEnabled = true,
                createdAtEpoch = 1L,
            ),
        )
        val catId = database.categoryDao().insert(
            CategoryEntity(sourceId = srcId, externalId = "c1", name = "General", type = "LIVE"),
        )
        val id1 = database.channelDao().insert(
            ChannelEntity(sourceId = srcId, categoryId = catId, externalId = "ext1", name = "Channel Alpha", streamUrl = "https://ex.invalid/1.ts", isFavorite = true),
        )
        val id2 = database.channelDao().insert(
            ChannelEntity(sourceId = srcId, categoryId = catId, externalId = "ext2", name = "Channel Beta", streamUrl = "https://ex.invalid/2.ts", isFavorite = true),
        )

        val alpha = database.channelDao().getById(id1)!!
        val beta = database.channelDao().getById(id2)!!
        val history = PreviousChannelHistory()
        history.onChannelStarted(alpha)
        history.onChannelStarted(beta)
        assertEquals(alpha.id, history.flipTarget()?.id)

        // Hide Alpha
        database.channelDao().setHidden(alpha.id, true)

        assertEquals(listOf("Channel Beta"), database.channelDao().getAll().first().map { it.name })
        assertEquals(listOf("Channel Beta"), database.channelDao().getFavorites().first().map { it.name })
        assertTrue(database.channelDao().searchByName("Alpha").first().isEmpty())
        assertEquals(listOf("Channel Alpha"), database.channelDao().getHiddenChannelsOnce().map { it.name })

        val visibleIds = database.channelDao().getAll().first().mapTo(HashSet()) { it.id }
        history.pruneNotIn(visibleIds)
        assertNull(history.flipTarget())

        val filtered = ActiveIptvFilter.filter(
            sources = database.iptvSourceDao().getAllOnce(),
            categories = database.categoryDao().getAll().first(),
            channels = database.channelDao().getAllIncludingHidden().first(),
            activeProfileId = null,
        )
        assertEquals(listOf("Channel Beta"), filtered.channels.map { it.name })

        // Restore single
        database.channelDao().setHidden(alpha.id, false)
        assertEquals(2, database.channelDao().getAll().first().size)
        assertTrue(database.channelDao().getHiddenChannelsOnce().isEmpty())

        // Hide both and Restore All
        database.channelDao().setHiddenByIds(listOf(alpha.id, beta.id), true)
        assertEquals(2, database.channelDao().getHiddenChannelsOnce().size)
        database.channelDao().restoreAllHidden()
        assertEquals(2, database.channelDao().getAll().first().size)
        assertTrue(database.channelDao().getHiddenChannelsOnce().isEmpty())
    }

    @Test
    fun hiddenChannel_persistsAcrossM3uAndXtreamResyncs() = runTest {
        val m3uBody = """
            #EXTM3U
            #EXTINF:-1 tvg-id="keep.1",Keep One
            https://streams.example.invalid/keep.m3u8
            #EXTINF:-1 tvg-id="hide.2",Hide Two
            https://streams.example.invalid/hide.m3u8
        """.trimIndent()
        val vault = SimpleVault(
            VaultSecrets(
                iptvProfiles = listOf(
                    IptvProfileSecret(
                        id = "m3u-p1",
                        name = "M3U P1",
                        mode = IptvMode.M3U,
                        m3uUrl = "https://ex.invalid/list.m3u",
                        enabled = true,
                    ),
                ),
            ),
            PlaybackPrefs(autoEpgFallbackEnabled = false),
        )
        val json = NexTVHttpClientFactory.createNexTVJson()
        val client = NexTVHttpClientFactory.createHttpClient(
            engine = MockEngine { request ->
                when (request.url.encodedPath) {
                    "/list.m3u" -> respond(
                        content = m3uBody,
                        status = HttpStatusCode.OK,
                        headers = headersOf(HttpHeaders.ContentType, ContentType.Text.Plain.toString()),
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
            xtreamApiClient = XtreamApiClient(client, json),
            streamingHttpFetcher = KtorStreamingHttpFetcher(client),
            m3uParser = M3uStreamingParser(),
            xmltvParser = XmltvStreamingParser(),
            nowProvider = { 1_700_000_000_000L },
            cacheDirProvider = { cacheDir },
        )

        manager.syncProfile("m3u-p1")
        val initial = database.channelDao().getAll().first()
        val hideTarget = initial.first { it.externalId == "hide.2" }
        database.channelDao().setHidden(hideTarget.id, true)

        // Re-sync must keep hide.2 hidden
        manager.syncProfile("m3u-p1")
        val visibleAfter = database.channelDao().getAll().first()
        assertEquals(listOf("Keep One"), visibleAfter.map { it.name })
        assertEquals(listOf("Hide Two"), database.channelDao().getHiddenChannelsOnce().map { it.name })
    }

    private class SimpleVault(
        secrets: VaultSecrets,
        prefs: PlaybackPrefs,
    ) : VaultRepository {
        private val s = MutableStateFlow(secrets)
        private val p = MutableStateFlow(prefs)
        override val secrets: Flow<VaultSecrets> = s
        override val playbackPrefs: Flow<PlaybackPrefs> = p
        override suspend fun currentSecrets(): VaultSecrets = s.value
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
            p.value = transform(p.value)
        }
    }
}
