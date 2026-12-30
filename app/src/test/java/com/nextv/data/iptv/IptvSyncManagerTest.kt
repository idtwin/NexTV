package com.nextv.data.iptv

import android.app.Application
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.nextv.core.crypto.IptvMode
import com.nextv.core.crypto.IptvProfileSecret
import com.nextv.core.crypto.LiveStreamFormat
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
import kotlinx.coroutines.flow.first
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
import com.google.crypto.tink.KeyTemplates
import com.google.crypto.tink.KeysetHandle
import com.google.crypto.tink.RegistryConfiguration
import com.google.crypto.tink.StreamingAead
import com.google.crypto.tink.streamingaead.StreamingAeadConfig
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.time.Instant
import java.util.zip.GZIPOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class IptvSyncManagerTest {

    private lateinit var database: NexTVDatabase
    private lateinit var vaultRepository: InMemoryVaultRepository
    private val fixedNowMillis = Instant.parse("2026-12-18T12:00:00Z").toEpochMilli()

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room
            .inMemoryDatabaseBuilder(context, NexTVDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        vaultRepository = InMemoryVaultRepository()
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun xtreamSync_populatesCategoriesChannelsAndEpg_andPreservesFavoritesOnResync() = runTest {
        vaultRepository.setSecrets(
            VaultSecrets(
                serverUrl = "https://portal.example.invalid",
                username = "mock_user",
                password = "mock_password",
                activeIptvMode = IptvMode.XTREAM,
            ),
        )
        vaultRepository.setPlaybackPrefs(PlaybackPrefs(liveStreamFormat = LiveStreamFormat.TS))

        val manager = createSyncManager { request ->
            val path = request.url.encodedPath
            when {
                path.endsWith("/player_api.php") -> when (request.url.parameters["action"]) {
                    null -> respondJson("""{"user_info":{"status":"Active","auth":1,"exp_date":1893456000}}""")
                    "get_live_categories" -> respondJson(
                        """[{"category_id":"10","category_name":"News"},{"category_id":"20","category_name":"Sports"}]""",
                    )
                    "get_live_streams" -> respondJson(
                        """
                        [
                          {"stream_id":"101","name":"News One","category_id":"10","epg_channel_id":"epg.news","num":1},
                          {"stream_id":"202","name":"Sports Live","category_id":"20","epg_channel_id":"epg.sports","num":2}
                        ]
                        """.trimIndent(),
                    )
                    else -> respondJson("[]")
                }

                path.endsWith("/xmltv.php") -> respondXml(sampleXmltvFixture())
                else -> respond(content = "Not Found", status = HttpStatusCode.NotFound)
            }
        }

        manager.syncNow()

        val state = manager.syncState.value
        assertTrue(state is IptvSyncState.Success)
        val success = state as IptvSyncState.Success
        assertEquals(2, success.channelCount)
        assertEquals(2, success.programCount)
        assertNull(success.warning)
        assertEquals("Active", success.accountStatus)

        val channels = database.channelDao().getAll().first()
        assertEquals(2, channels.size)
        assertEquals("https://portal.example.invalid/live/mock_user/mock_password/101.ts", channels[0].streamUrl)

        val programs = database.epgProgramDao().getProgramsInWindow(
            epgChannelId = "epg.news",
            windowStartEpoch = fixedNowMillis - 60_000L,
            windowEndEpoch = fixedNowMillis + 7_200_000L,
        )
        assertEquals(listOf("Midday Report"), programs.map { it.title })

        // Mark first channel as favorite, switch stream format to HLS, and re-sync.
        database.channelDao().setFavorite(channels[0].id, true)
        vaultRepository.setPlaybackPrefs(PlaybackPrefs(liveStreamFormat = LiveStreamFormat.HLS))

        manager.syncNow()

        val resyncedChannels = database.channelDao().getAll().first()
        assertEquals(2, resyncedChannels.size)
        assertEquals("https://portal.example.invalid/live/mock_user/mock_password/101.m3u8", resyncedChannels[0].streamUrl)
        assertTrue(resyncedChannels[0].isFavorite)
        assertEquals(false, resyncedChannels[1].isFavorite)

        val source = database.iptvSourceDao().getPrimary()
        assertEquals(IptvSyncManager.STATUS_CONNECTED, source?.status)
        assertEquals(fixedNowMillis, source?.lastSyncedEpoch)
    }

    @Test
    fun xtreamSync_xmltv404_keepsChannelsWithNonFatalWarning() = runTest {
        vaultRepository.setSecrets(
            VaultSecrets(
                serverUrl = "http://portal.example.invalid",
                username = "mock_user",
                password = "mock_password",
                activeIptvMode = IptvMode.XTREAM,
            ),
        )

        val manager = createSyncManager { request ->
            val path = request.url.encodedPath
            when {
                path.endsWith("/player_api.php") -> when (request.url.parameters["action"]) {
                    null -> respondJson("""{"user_info":{"status":"Active","auth":1}}""")
                    "get_live_categories" -> respondJson("""[{"category_id":"10","category_name":"News"}]""")
                    "get_live_streams" -> respondJson(
                        """[{"stream_id":"101","name":"News One","category_id":"10","epg_channel_id":"epg.news"}]""",
                    )
                    else -> respondJson("[]")
                }

                path.endsWith("/xmltv.php") -> respond(content = "Not Found", status = HttpStatusCode.NotFound)
                else -> respond(content = "Not Found", status = HttpStatusCode.NotFound)
            }
        }

        manager.syncNow()

        val success = manager.syncState.value as IptvSyncState.Success
        assertEquals(1, success.channelCount)
        assertEquals(0, success.programCount)
        assertNotNull(success.warning)
        assertTrue(success.warning!!.contains("404"))
        assertEquals(1, database.channelDao().countAll().first())
        assertEquals(IptvSyncManager.STATUS_CONNECTED_NO_EPG, database.iptvSourceDao().getPrimary()?.status)
    }

    @Test
    fun m3uSync_streamsGzipPlaylistAndXmltvIntoRoom() = runTest {
        vaultRepository.setSecrets(
            VaultSecrets(
                m3uUrl = "https://cdn.example.invalid/playlist.m3u.gz",
                xmltvUrl = "https://cdn.example.invalid/guide.xml",
                activeIptvMode = IptvMode.M3U,
            ),
        )

        val m3uBody = """
            #EXTM3U
            #EXTINF:-1 tvg-id="epg.news" group-title="News",Daily News
            https://streams.example.invalid/news.m3u8
            #EXTINF:-1 tvg-id="epg.sports",Match Day
            #EXTGRP:Sports
            https://streams.example.invalid/sports.m3u8
        """.trimIndent()
        val gzippedM3u = ByteArrayOutputStream().also { out ->
            GZIPOutputStream(out).use { it.write(m3uBody.toByteArray(Charsets.UTF_8)) }
        }.toByteArray()

        val manager = createSyncManager { request ->
            when (request.url.encodedPath) {
                "/playlist.m3u.gz" -> respond(
                    content = gzippedM3u,
                    status = HttpStatusCode.OK,
                    headers = headersOf(HttpHeaders.ContentType, ContentType.Application.OctetStream.toString()),
                )
                "/guide.xml" -> respondXml(sampleXmltvFixture())
                else -> respond(content = "Not Found", status = HttpStatusCode.NotFound)
            }
        }

        manager.syncNow()

        val success = manager.syncState.value as IptvSyncState.Success
        assertEquals(2, success.channelCount)
        assertEquals(2, success.programCount)
        assertNull(success.warning)

        val source = database.iptvSourceDao().getPrimary()!!
        val categories = database.categoryDao().getBySource(source.id).first()
        assertEquals(listOf("News", "Sports"), categories.map { it.name })
        assertEquals(2, database.epgProgramDao().countAll())
    }

    @Test
    fun syncError_doesNotLeakCredentialsAndMarksSourceError() = runTest {
        vaultRepository.setSecrets(
            VaultSecrets(
                serverUrl = "https://portal.example.invalid",
                username = "alice_secret",
                password = "password_999",
                activeIptvMode = IptvMode.XTREAM,
            ),
        )

        val manager = createSyncManager { _ ->
            error("Request to https://portal.example.invalid/player_api.php?username=alice_secret&password=password_999 failed")
        }

        manager.syncNow()

        val errorState = manager.syncState.value as IptvSyncState.Error
        assertFalse(errorState.message.contains("alice_secret"))
        assertFalse(errorState.message.contains("password_999"))
        assertFalse(errorState.message.contains("portal.example.invalid"))
        assertEquals(IptvSyncManager.STATUS_ERROR, database.iptvSourceDao().getPrimary()?.status)
    }

    @Test
    fun multiProfileSync_appliesEpgOffsetIngestsExtraXmltvAndPreservesAllCustomizations() = runTest {
        val xtreamProfile = IptvProfileSecret(
            id = "prof-xtream",
            name = "Main Xtream",
            mode = IptvMode.XTREAM,
            serverUrl = "https://xtream.example.invalid",
            username = "user1",
            password = "pw1",
            xmltvUrl = "https://xtream.example.invalid/primary.xml",
            extraXmltvUrls = listOf("https://epg.example.invalid/extra.xml"),
            epgTimeOffsetMinutes = 60, // +1 hour shift
            enabled = true,
        )
        val m3uProfile = IptvProfileSecret(
            id = "prof-m3u",
            name = "Backup M3U",
            mode = IptvMode.M3U,
            m3uUrl = "https://m3u.example.invalid/list.m3u",
            xmltvUrl = "https://m3u.example.invalid/guide.xml",
            enabled = true,
        )
        vaultRepository.setSecrets(
            VaultSecrets(iptvProfiles = listOf(xtreamProfile, m3uProfile)),
        )

        val extraXmltv = """
            <?xml version="1.0" encoding="UTF-8"?>
            <tv>
              <programme start="20261218113000 +0000" stop="20261218130000 +0000" channel="epg.extra">
                <title>Extra Feed Show</title>
              </programme>
            </tv>
        """.trimIndent()
        val m3uBody = """
            #EXTM3U
            #EXTINF:-1 tvg-id="epg.m3u" group-title="Movies",Cinema One
            https://m3u.example.invalid/cinema1.m3u8
        """.trimIndent()

        val manager = createSyncManager { request ->
            val host = request.url.host
            val path = request.url.encodedPath
            when {
                host == "xtream.example.invalid" && path.endsWith("/player_api.php") -> when (request.url.parameters["action"]) {
                    null -> respondJson("""{"user_info":{"status":"Active","auth":1}}""")
                    "get_live_categories" -> respondJson("""[{"category_id":"10","category_name":"News"},{"category_id":"20","category_name":"Sports"}]""")
                    "get_live_streams" -> respondJson(
                        """
                        [
                          {"stream_id":"101","name":"News One","category_id":"10","epg_channel_id":"epg.news","num":1},
                          {"stream_id":"202","name":"Sports Live","category_id":"20","epg_channel_id":"epg.sports","num":2}
                        ]
                        """.trimIndent(),
                    )
                    else -> respondJson("[]")
                }
                host == "xtream.example.invalid" && path == "/primary.xml" -> respondXml(sampleXmltvFixture())
                host == "epg.example.invalid" && path == "/extra.xml" -> respondXml(extraXmltv)
                host == "m3u.example.invalid" && path == "/list.m3u" -> respond(
                    content = m3uBody,
                    status = HttpStatusCode.OK,
                    headers = headersOf(HttpHeaders.ContentType, ContentType.Text.Plain.toString()),
                )
                host == "m3u.example.invalid" && path == "/guide.xml" -> respondXml(
                    """
                    <?xml version="1.0" encoding="UTF-8"?>
                    <tv>
                      <programme start="20261218120000 +0000" stop="20261218140000 +0000" channel="epg.m3u">
                        <title>M3U Movie Night</title>
                      </programme>
                    </tv>
                    """.trimIndent(),
                )
                else -> respond(content = "Not Found", status = HttpStatusCode.NotFound)
            }
        }

        manager.syncAllEnabledProfiles()

        val allSources = database.iptvSourceDao().getAllOnce()
        assertEquals(2, allSources.size)
        val xtreamSource = database.iptvSourceDao().getByProfileId("prof-xtream")!!
        val m3uSource = database.iptvSourceDao().getByProfileId("prof-m3u")!!
        assertEquals(2, database.channelDao().countAllBySource(xtreamSource.id))
        assertEquals(1, database.channelDao().countAllBySource(m3uSource.id))

        // Verify +1 hour EPG time-shift offset applied to Xtream primary XMLTV
        val newsPrograms = database.epgProgramDao().getProgramsInWindow(
            epgChannelId = "epg.news",
            windowStartEpoch = Instant.parse("2026-12-18T12:00:00Z").toEpochMilli(),
            windowEndEpoch = Instant.parse("2026-12-18T15:00:00Z").toEpochMilli(),
        )
        assertEquals(1, newsPrograms.size)
        assertEquals(Instant.parse("2026-12-18T12:30:00Z").toEpochMilli(), newsPrograms.single().startEpoch)
        assertEquals(Instant.parse("2026-12-18T14:00:00Z").toEpochMilli(), newsPrograms.single().endEpoch)

        // Verify extra XMLTV URL ingested
        val extraPrograms = database.epgProgramDao().getProgramsInWindow(
            epgChannelId = "epg.extra",
            windowStartEpoch = Instant.parse("2026-12-18T12:00:00Z").toEpochMilli(),
            windowEndEpoch = Instant.parse("2026-12-18T15:00:00Z").toEpochMilli(),
        )
        assertEquals(listOf("Extra Feed Show"), extraPrograms.map { it.title })

        // Apply user customizations on Xtream categories & channels
        val xtreamCats = database.categoryDao().getBySourceOnce(xtreamSource.id)
        val sportsCat = xtreamCats.first { it.externalId == "20" }
        database.categoryDao().setHidden(sportsCat.id, true)

        val xtreamChannels = database.channelDao().getBySourceOnce(xtreamSource.id)
        val newsCh = xtreamChannels.first { it.externalId == "101" }
        database.channelDao().setFavorite(newsCh.id, true)
        database.channelDao().updateEdits(
            channelId = newsCh.id,
            customName = "My News HD",
            customNumber = 77,
            customEpgChannelId = "epg.extra",
            isHidden = false,
        )
        val sportsCh = xtreamChannels.first { it.externalId == "202" }
        database.channelDao().setHidden(sportsCh.id, true)

        // Re-sync ONLY the Xtream profile
        manager.syncProfile("prof-xtream")

        // M3U profile remains intact
        assertEquals(1, database.channelDao().countAllBySource(m3uSource.id))

        // Xtream customizations survived re-sync
        val afterCats = database.categoryDao().getBySourceOnce(xtreamSource.id)
        assertTrue(afterCats.first { it.externalId == "20" }.isHidden)
        assertFalse(afterCats.first { it.externalId == "10" }.isHidden)

        val afterChannels = database.channelDao().getBySourceOnce(xtreamSource.id)
        val afterNews = afterChannels.first { it.externalId == "101" }
        assertTrue(afterNews.isFavorite)
        assertEquals("My News HD", afterNews.customName)
        assertEquals(77, afterNews.customNumber)
        assertEquals("epg.extra", afterNews.customEpgChannelId)
        assertFalse(afterNews.isHidden)

        val afterSports = afterChannels.first { it.externalId == "202" }
        assertTrue(afterSports.isHidden)
    }

    @Test
    fun localUploadedM3uGzSync_autoDetectsHeaderEpgAndPreservesCustomizationsOnReupload() = runTest {
        StreamingAeadConfig.register()
        val streamingAead = KeysetHandle
            .generateNew(KeyTemplates.get("AES256_GCM_HKDF_4KB"))
            .getPrimitive(RegistryConfiguration.get(), StreamingAead::class.java)
        val tempDir = File(ApplicationProvider.getApplicationContext<Context>().cacheDir, "m3u_sync_test_${System.nanoTime()}")
        val localStore = LocalM3uPlaylistStore(
            storageDir = tempDir,
            streamingAeadFactory = { streamingAead },
        )

        try {
            val playlistV1 = """
                #EXTM3U url-tvg="https://epg.example.invalid/auto-guide.xml"
                #EXTINF:-1 tvg-id="epg.news" group-title="News",News One
                https://streams.example.invalid/live/news.m3u8
            """.trimIndent()
            val gz1 = ByteArrayOutputStream().also { out ->
                GZIPOutputStream(out).use { it.write(playlistV1.toByteArray(Charsets.UTF_8)) }
            }.toByteArray()
            localStore.saveFromStream("prof-local-m3u", ByteArrayInputStream(gz1), gz1.size.toLong())

            vaultRepository.setSecrets(
                VaultSecrets(
                    iptvProfiles = listOf(
                        IptvProfileSecret(
                            id = "prof-local-m3u",
                            name = "Uploaded Playlist",
                            mode = IptvMode.M3U,
                            m3uUrl = "",
                            localM3uFilename = "my_list.m3u.gz",
                            hasLocalM3u = true,
                            enabled = true,
                        ),
                    ),
                ),
            )

            var fetchedEpgUrl: String? = null
            val manager = createSyncManager(localM3uPlaylistStore = localStore) { request ->
                if (request.url.encodedPath.endsWith("/auto-guide.xml")) {
                    fetchedEpgUrl = request.url.toString()
                    respondXml(sampleXmltvFixture())
                } else {
                    respond(content = "Not Found", status = HttpStatusCode.NotFound)
                }
            }

            manager.syncProfile("prof-local-m3u")
            val firstState = manager.syncState.value as IptvSyncState.Success
            assertEquals(1, firstState.channelCount)
            assertEquals(2, firstState.programCount)
            assertEquals("https://epg.example.invalid/auto-guide.xml", fetchedEpgUrl)

            val source = database.iptvSourceDao().getByProfileId("prof-local-m3u")!!
            val ch = database.channelDao().getBySourceOnce(source.id).single()
            database.channelDao().setFavorite(ch.id, true)
            database.channelDao().updateEdits(
                channelId = ch.id,
                customName = "Pinned News",
                customNumber = 5,
                customEpgChannelId = "epg.news",
                isHidden = false,
            )

            // Re-upload updated playlist with an extra channel
            val playlistV2 = """
                #EXTM3U url-tvg="https://epg.example.invalid/auto-guide.xml"
                #EXTINF:-1 tvg-id="epg.news" group-title="News",News One HD
                https://streams.example.invalid/live/news.m3u8
                #EXTINF:-1 tvg-id="epg.sports" group-title="Sports",Sports One
                https://streams.example.invalid/live/sports.m3u8
            """.trimIndent().toByteArray(Charsets.UTF_8)
            localStore.saveFromStream("prof-local-m3u", ByteArrayInputStream(playlistV2), playlistV2.size.toLong())

            manager.syncProfile("prof-local-m3u")
            val secondState = manager.syncState.value as IptvSyncState.Success
            assertEquals(2, secondState.channelCount)

            val updatedChannels = database.channelDao().getBySourceOnce(source.id)
            val newsAfter = updatedChannels.first { it.externalId == "epg.news" }
            assertTrue(newsAfter.isFavorite)
            assertEquals("Pinned News", newsAfter.customName)
            assertEquals(5, newsAfter.customNumber)
            assertEquals("News One HD", newsAfter.name)
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun resolveAdaptiveEpgWindow_tightensHorizonAboveLargePlaylistThreshold() {
        val small = resolveAdaptiveEpgWindow(5_000)
        assertEquals(XmltvStreamingParser.TWO_PASS_PAST_WINDOW_MILLIS, small.pastWindowMillis)
        assertEquals(XmltvStreamingParser.TWO_PASS_FUTURE_WINDOW_MILLIS, small.futureWindowMillis)

        val large = resolveAdaptiveEpgWindow(5_001)
        assertEquals(2L * 60L * 60L * 1_000L, large.pastWindowMillis)
        assertEquals(24L * 60L * 60L * 1_000L, large.futureWindowMillis)
    }

    @Test
    fun shouldRunAutoEpgFallback_skipsWhenProviderAlreadyPopulatedSufficientGuide() {
        assertFalse(
            shouldRunAutoEpgFallback(
                autoEpgEnabled = false,
                providerOrCustomAttempted = false,
                matchedChannelCount = 0,
                visibleChannelCount = 100,
                programsImported = 0,
            ),
        )
        assertFalse(
            shouldRunAutoEpgFallback(
                autoEpgEnabled = true,
                providerOrCustomAttempted = true,
                matchedChannelCount = 1_000,
                visibleChannelCount = 43_000,
                programsImported = 50_000,
            ),
        )
        assertFalse(
            shouldRunAutoEpgFallback(
                autoEpgEnabled = true,
                providerOrCustomAttempted = true,
                matchedChannelCount = 50,
                visibleChannelCount = 100,
                programsImported = 500,
            ),
        )
        assertTrue(
            shouldRunAutoEpgFallback(
                autoEpgEnabled = true,
                providerOrCustomAttempted = true,
                matchedChannelCount = 49,
                visibleChannelCount = 100,
                programsImported = 500,
            ),
        )
        assertTrue(
            shouldRunAutoEpgFallback(
                autoEpgEnabled = true,
                providerOrCustomAttempted = true,
                matchedChannelCount = 0,
                visibleChannelCount = 100,
                programsImported = 0,
            ),
        )
        assertTrue(
            shouldRunAutoEpgFallback(
                autoEpgEnabled = true,
                providerOrCustomAttempted = false,
                matchedChannelCount = 0,
                visibleChannelCount = 100,
                programsImported = 0,
            ),
        )
    }

    @Test
    fun autoEpgStage3_skippedWhenProviderMatchesHalf_andRunsWhenProviderReturns404() = runTest {
        val m3u = """
            #EXTM3U
            #EXTINF:-1 tvg-id="espn.us" group-title="US",US| ESPN HD
            https://streams.example.invalid/espn.m3u8
            #EXTINF:-1 group-title="US",US| Unmatched Local
            https://streams.example.invalid/local.m3u8
        """.trimIndent()
        val providerXml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <tv>
              <channel id="espn.us"><display-name>ESPN</display-name></channel>
              <programme start="20261218113000 +0000" stop="20261218130000 +0000" channel="espn.us">
                <title>SportsCenter</title>
              </programme>
            </tv>
        """.trimIndent()

        vaultRepository.setPlaybackPrefs(PlaybackPrefs(autoEpgFallbackEnabled = true))
        vaultRepository.setSecrets(
            VaultSecrets(
                iptvProfiles = listOf(
                    IptvProfileSecret(
                        id = "prof-stage3-gate",
                        name = "US List",
                        mode = IptvMode.M3U,
                        m3uUrl = "https://cdn.example.invalid/us.m3u",
                        xmltvUrl = "https://cdn.example.invalid/provider.xml",
                        enabled = true,
                    ),
                ),
            ),
        )

        var requestedUrls = mutableListOf<String>()
        val managerCovered = createSyncManager { request ->
            val url = request.url.toString()
            requestedUrls.add(url)
            when (request.url.encodedPath) {
                "/us.m3u" -> respond(
                    content = m3u,
                    status = HttpStatusCode.OK,
                    headers = headersOf(HttpHeaders.ContentType, ContentType.Text.Plain.toString()),
                )
                "/provider.xml" -> respondXml(providerXml)
                else -> respond(content = "Not Found", status = HttpStatusCode.NotFound)
            }
        }
        managerCovered.syncProfile("prof-stage3-gate")
        val coveredState = managerCovered.syncState.value as IptvSyncState.Success
        assertEquals(1, coveredState.matchedChannelCount)
        assertEquals(2, coveredState.visibleChannelCount)
        assertEquals(1, coveredState.programCount)
        assertFalse(requestedUrls.any { it.contains("epgshare01.online") })

        requestedUrls = mutableListOf()
        val managerFallback = createSyncManager { request ->
            val url = request.url.toString()
            requestedUrls.add(url)
            when {
                request.url.encodedPath == "/us.m3u" -> respond(
                    content = m3u,
                    status = HttpStatusCode.OK,
                    headers = headersOf(HttpHeaders.ContentType, ContentType.Text.Plain.toString()),
                )
                request.url.encodedPath == "/provider.xml" -> respond(content = "Missing", status = HttpStatusCode.NotFound)
                url.contains("epgshare01.online/epgshare01/epg_ripper_US2.xml.gz") -> respondXml(providerXml)
                else -> respond(content = "Not Found", status = HttpStatusCode.NotFound)
            }
        }
        managerFallback.syncProfile("prof-stage3-gate")
        val fallbackState = managerFallback.syncState.value as IptvSyncState.Success
        assertTrue(requestedUrls.any { it.contains("epgshare01.online") })
        assertEquals(1, fallbackState.programCount)
    }

    @Test
    fun cleanupOrphanedSyncTempFiles_deletesOnlyKnownSyncTempArtifacts() {
        val tempDir = File(
            ApplicationProvider.getApplicationContext<Context>().cacheDir,
            "orphan_cleanup_test_${System.nanoTime()}",
        ).apply { mkdirs() }
        try {
            val m3u = File(tempDir, "m3u_sync_123.m3u").apply { writeText("m3u") }
            val epg = File(tempDir, "epg_feed_456.tmp").apply { writeText("epg") }
            val xtream = File(tempDir, "xtream_live_789.json").apply { writeText("[]") }
            val keep = File(tempDir, "keep_me.dat").apply { writeText("keep") }
            val nestedDir = File(tempDir, "m3u_sync_dir.m3u").apply { mkdirs() }

            cleanupOrphanedSyncTempFiles(tempDir)

            assertFalse(m3u.exists())
            assertFalse(epg.exists())
            assertFalse(xtream.exists())
            assertTrue(keep.exists())
            assertTrue(nestedDir.exists())
        } finally {
            tempDir.deleteRecursively()
        }
    }

    private fun createSyncManager(
        localM3uPlaylistStore: LocalM3uPlaylistStore? = null,
        handler: suspend io.ktor.client.engine.mock.MockRequestHandleScope.(
            io.ktor.client.request.HttpRequestData,
        ) -> io.ktor.client.request.HttpResponseData,
    ): IptvSyncManager {
        val json = NexTVHttpClientFactory.createNexTVJson()
        val httpClient = NexTVHttpClientFactory.createHttpClient(
            engine = MockEngine { request -> handler(request) },
            json = json,
        )
        return IptvSyncManager(
            vaultRepository = vaultRepository,
            iptvSourceDao = database.iptvSourceDao(),
            categoryDao = database.categoryDao(),
            channelDao = database.channelDao(),
            epgProgramDao = database.epgProgramDao(),
            xtreamApiClient = XtreamApiClient(httpClient = httpClient, json = json),
            streamingHttpFetcher = KtorStreamingHttpFetcher(httpClient = httpClient),
            m3uParser = M3uStreamingParser(),
            xmltvParser = XmltvStreamingParser(),
            nowProvider = { fixedNowMillis },
            localM3uPlaylistStore = localM3uPlaylistStore,
        )
    }

    private fun io.ktor.client.engine.mock.MockRequestHandleScope.respondJson(body: String) =
        respond(
            content = body,
            status = HttpStatusCode.OK,
            headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
        )

    private fun io.ktor.client.engine.mock.MockRequestHandleScope.respondXml(body: String) =
        respond(
            content = body,
            status = HttpStatusCode.OK,
            headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Xml.toString()),
        )

    private fun sampleXmltvFixture(): String = """
        <?xml version="1.0" encoding="UTF-8"?>
        <tv>
          <programme start="20261218113000 +0000" stop="20261218130000 +0000" channel="epg.news">
            <title>Midday Report</title>
            <desc>Mock EPG program</desc>
          </programme>
          <programme start="20261218120000 +0000" stop="20261218140000 +0000" channel="epg.sports">
            <title>Stadium Live</title>
          </programme>
        </tv>
    """.trimIndent()

    private class InMemoryVaultRepository : VaultRepository {
        private val secretsFlow = MutableStateFlow(VaultSecrets())
        private val prefsFlow = MutableStateFlow(PlaybackPrefs())

        override val secrets: Flow<VaultSecrets> = secretsFlow
        override val playbackPrefs: Flow<PlaybackPrefs> = prefsFlow

        fun setSecrets(secrets: VaultSecrets) {
            secretsFlow.value = secrets
        }

        fun setPlaybackPrefs(prefs: PlaybackPrefs) {
            prefsFlow.value = prefs
        }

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
