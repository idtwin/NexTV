package com.nextv.data.backup

import android.app.Application
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.nextv.core.crypto.AutoPlayNextMode
import com.nextv.core.crypto.IptvMode
import com.nextv.core.crypto.IptvProfileSecret
import com.nextv.core.crypto.LiveStreamFormat
import com.nextv.core.crypto.PairingSubmission
import com.nextv.core.crypto.PlaybackPrefs
import com.nextv.core.crypto.SecretMasker
import com.nextv.core.crypto.SkipIntroMode
import com.nextv.core.crypto.SmartQualityPref
import com.nextv.core.crypto.SubtitleScale
import com.nextv.core.crypto.VaultRepository
import com.nextv.core.crypto.VaultSecrets
import com.nextv.data.db.NexTVDatabase
import com.nextv.data.db.dao.AddonDao
import com.nextv.data.db.dao.IptvSourceDao
import com.nextv.data.db.entity.AddonEntity
import com.nextv.data.db.entity.CategoryEntity
import com.nextv.data.db.entity.ChannelEntity
import com.nextv.data.db.entity.IptvSourceEntity
import com.nextv.data.db.entity.VodFavoriteEntity
import com.nextv.data.db.entity.WatchedItemEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class VigilBackupManagerTest {
    private lateinit var sourceDb: NexTVDatabase
    private lateinit var sourceVault: InMemoryVaultRepository
    private lateinit var sourceManager: VigilBackupManager

    private lateinit var targetDb: NexTVDatabase
    private lateinit var targetVault: InMemoryVaultRepository
    private lateinit var targetManager: VigilBackupManager

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        sourceDb = Room.inMemoryDatabaseBuilder(context, NexTVDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        targetDb = Room.inMemoryDatabaseBuilder(context, NexTVDatabase::class.java)
            .allowMainThreadQueries()
            .build()

        sourceVault = InMemoryVaultRepository(
            iptvSourceDao = sourceDb.iptvSourceDao(),
            addonDao = sourceDb.addonDao(),
        )
        targetVault = InMemoryVaultRepository(
            iptvSourceDao = targetDb.iptvSourceDao(),
            addonDao = targetDb.addonDao(),
        )

        sourceManager = VigilBackupManager(sourceVault, sourceDb) { 1_700_000_000_000L }
        targetManager = VigilBackupManager(targetVault, targetDb) { 1_700_000_100_000L }
    }

    @After
    fun tearDown() {
        sourceDb.close()
        targetDb.close()
    }

    @Test
    fun exportWithIncludeSecretsFalse_redactsTokensPasswordsAndStreamSecrets() = runBlocking {
        seedRichSourceState()

        val json = sourceManager.exportBackupJson(includeSecrets = false)

        assertTrue(json.contains("\"version\": 1"))
        assertTrue(json.contains("\"includesSecrets\": false"))
        // Secrets must be stripped
        assertFalse(json.contains("RD_SUPER_SECRET_TOKEN"))
        assertFalse(json.contains("TMDB_SUPER_SECRET_KEY"))
        assertFalse(json.contains("XTREAM_SUPER_SECRET_PASS"))
        assertFalse(json.contains("https://secret-stream.example.invalid/live/alice/XTREAM_SUPER_SECRET_PASS/101.ts"))
        // Non-secret data must still be present
        assertTrue(json.contains("Main Xtream"))
        assertTrue(json.contains("https://addon-one.example.invalid/manifest.json"))
        assertTrue(json.contains("Dune: Part Two"))
        assertTrue(json.contains("Renamed News HD"))
        assertTrue(json.contains("\"preferredQuality\": \"FHD_1080P\""))

        val bundle = sourceManager.exportBackup(includeSecrets = false)
        assertEquals("", bundle.accounts.realDebridToken)
        assertEquals("", bundle.accounts.tmdbApiKey)
        assertTrue(bundle.iptvProfiles.all { it.password.isEmpty() })
        assertTrue(bundle.channelOverrides.all { it.streamUrl == null })
    }

    @Test
    fun exportWithIncludeSecretsTrue_roundTripsAllDataAtomically() = runBlocking {
        seedRichSourceState()

        // Pre-seed matching synced channel in targetDb so channel override can attach
        val targetSrcId = targetDb.iptvSourceDao().insert(
            IptvSourceEntity(
                profileId = "prof-main",
                name = "Main Xtream",
                type = "XTREAM",
                serverUrl = "https://portal.example.invalid:8080",
                status = "CONNECTED",
                createdAtEpoch = 50L,
            ),
        )
        targetDb.channelDao().insert(
            ChannelEntity(
                sourceId = targetSrcId,
                externalId = "ext-101",
                epgChannelId = "news.raw",
                name = "News Raw",
                streamUrl = "https://secret-stream.example.invalid/live/alice/XTREAM_SUPER_SECRET_PASS/101.ts",
                channelNumber = 1,
            ),
        )

        val json = sourceManager.exportBackupJson(includeSecrets = true)
        assertTrue(json.contains("RD_SUPER_SECRET_TOKEN"))
        assertTrue(json.contains("TMDB_SUPER_SECRET_KEY"))
        assertTrue(json.contains("XTREAM_SUPER_SECRET_PASS"))

        val summary = targetManager.importBackupJson(json)
        assertEquals(2, summary.profilesRestored)
        assertEquals(2, summary.addonsRestored)
        assertEquals(1, summary.favoritesRestored)
        assertEquals(1, summary.watchedRestored)
        assertEquals(1, summary.channelOverridesRestored)
        assertTrue(summary.playbackPrefsRestored)
        assertTrue(summary.secretsRestored)

        // Verify PlaybackPrefs
        val restoredPrefs = targetVault.playbackPrefs.first()
        assertEquals(LiveStreamFormat.HLS, restoredPrefs.liveStreamFormat)
        assertFalse(restoredPrefs.autoReconnectLive)
        assertEquals(SubtitleScale.LARGE, restoredPrefs.subtitleScale)
        assertEquals(SkipIntroMode.AUTO_SKIP, restoredPrefs.skipIntroMode)
        assertEquals(AutoPlayNextMode.POPUP_ONLY, restoredPrefs.autoPlayNextMode)
        assertFalse(restoredPrefs.smartPlayEnabled)
        assertEquals(SmartQualityPref.FHD_1080P, restoredPrefs.preferredQuality)
        assertEquals(15, restoredPrefs.maxFileSizeGb)
        assertFalse(restoredPrefs.excludeCamRips)

        // Verify Vault secrets & profiles
        val restoredSecrets = targetVault.currentSecrets()
        assertEquals("RD_SUPER_SECRET_TOKEN", restoredSecrets.realDebridToken)
        assertEquals("TMDB_SUPER_SECRET_KEY", restoredSecrets.tmdbApiKey)
        assertEquals("prof-main", restoredSecrets.activeIptvProfileId)
        assertEquals(2, restoredSecrets.iptvProfiles.size)
        assertEquals(
            "XTREAM_SUPER_SECRET_PASS",
            restoredSecrets.iptvProfiles.first { it.id == "prof-main" }.password,
        )

        // Verify add-ons ordering and enabled state
        val restoredAddons = targetDb.addonDao().getAllOnce()
        assertEquals(2, restoredAddons.size)
        assertEquals("https://addon-one.example.invalid/manifest.json", restoredAddons[0].manifestUrl)
        assertTrue(restoredAddons[0].isEnabled)
        assertEquals("https://addon-two.example.invalid/manifest.json", restoredAddons[1].manifestUrl)
        assertFalse(restoredAddons[1].isEnabled)

        // Verify Room favorites, watched items, and channel override
        val restoredFavs = targetDb.vodFavoriteDao().getAllOnce()
        assertEquals(1, restoredFavs.size)
        assertEquals("Dune: Part Two", restoredFavs.first().title)

        val restoredWatched = targetDb.watchedItemDao().getAllOnce()
        assertEquals(1, restoredWatched.size)
        assertEquals("movie:693134", restoredWatched.first().mediaKey)

        val targetChannels = targetDb.channelDao().getBySourceOnce(targetSrcId)
        assertEquals(1, targetChannels.size)
        val ch = targetChannels.first()
        assertEquals("Renamed News HD", ch.customName)
        assertEquals(7, ch.customNumber)
        assertEquals("news.custom", ch.customEpgChannelId)
        assertTrue(ch.isFavorite)
        assertEquals(3, ch.sortOrder)
    }

    @Test
    fun importRedactedBackup_preservesExistingSavedSecrets() = runBlocking {
        seedRichSourceState()
        val redactedJson = sourceManager.exportBackupJson(includeSecrets = false)

        // Target already has saved secrets
        targetVault.updateRealDebridToken("KEEP_MY_RD_TOKEN")
        targetVault.updateTmdbApiKey("KEEP_MY_TMDB_KEY")
        targetVault.upsertIptvProfile(
            IptvProfileSecret(
                id = "prof-main",
                name = "Existing Xtream",
                mode = IptvMode.XTREAM,
                serverUrl = "https://portal.example.invalid:8080",
                username = "alice",
                password = "KEEP_MY_XTREAM_PASSWORD",
                enabled = true,
            ),
        )

        val summary = targetManager.importBackupJson(redactedJson)
        assertFalse(summary.secretsRestored)

        val secrets = targetVault.currentSecrets()
        assertEquals("KEEP_MY_RD_TOKEN", secrets.realDebridToken)
        assertEquals("KEEP_MY_TMDB_KEY", secrets.tmdbApiKey)
        assertEquals(
            "KEEP_MY_XTREAM_PASSWORD",
            secrets.iptvProfiles.first { it.id == "prof-main" }.password,
        )
    }

    @Test
    fun importMalformedOrFutureVersionJson_rejectedWithoutWipingExistingData() = runBlocking {
        targetVault.updateRealDebridToken("SAFE_RD")
        targetVault.updatePlaybackPrefs { it.copy(maxFileSizeGb = 50) }
        targetDb.vodFavoriteDao().upsert(
            VodFavoriteEntity(
                mediaKey = "movie:1",
                tmdbId = 1L,
                mediaType = "movie",
                title = "Existing Favorite",
                addedAtEpoch = 10L,
            ),
        )

        val badInputs = listOf(
            "",
            "{not valid json",
            "[]",
            "{}",
            """{"version":"1"}""",
            """{"version":0}""",
            """{"version":99}""",
        )

        badInputs.forEach { bad ->
            val thrown = runCatching { targetManager.importBackupJson(bad) }.exceptionOrNull()
            assertTrue("Expected InvalidBackupException for input '$bad' but got $thrown", thrown is InvalidBackupException)
        }

        // Verify nothing was wiped or modified
        assertEquals("SAFE_RD", targetVault.currentSecrets().realDebridToken)
        assertEquals(50, targetVault.playbackPrefs.first().maxFileSizeGb)
        assertEquals(1, targetDb.vodFavoriteDao().getAllOnce().size)
        assertEquals("Existing Favorite", targetDb.vodFavoriteDao().getAllOnce().first().title)
        assertNull(targetVault.currentSecrets().activeIptvProfileId)
    }

    private suspend fun seedRichSourceState() {
        sourceVault.updatePlaybackPrefs {
            PlaybackPrefs(
                liveStreamFormat = LiveStreamFormat.HLS,
                autoReconnectLive = false,
                subtitleScale = SubtitleScale.LARGE,
                skipIntroMode = SkipIntroMode.AUTO_SKIP,
                autoPlayNextMode = AutoPlayNextMode.POPUP_ONLY,
                smartPlayEnabled = false,
                preferredQuality = SmartQualityPref.FHD_1080P,
                maxFileSizeGb = 15,
                excludeCamRips = false,
            )
        }
        sourceVault.updateRealDebridToken("RD_SUPER_SECRET_TOKEN")
        sourceVault.updateTmdbApiKey("TMDB_SUPER_SECRET_KEY")

        sourceVault.upsertIptvProfile(
            IptvProfileSecret(
                id = "prof-main",
                name = "Main Xtream",
                mode = IptvMode.XTREAM,
                serverUrl = "https://portal.example.invalid:8080",
                username = "alice",
                password = "XTREAM_SUPER_SECRET_PASS",
                xmltvUrl = "https://portal.example.invalid/epg.xml",
                epgTimeOffsetMinutes = 60,
                enabled = true,
            ),
        )
        sourceVault.upsertIptvProfile(
            IptvProfileSecret(
                id = "prof-m3u",
                name = "Backup M3U",
                mode = IptvMode.M3U,
                m3uUrl = "https://m3u.example.invalid/list.m3u",
                enabled = false,
            ),
        )
        sourceVault.setActiveIptvProfile("prof-main")

        val addon1 = "https://addon-one.example.invalid/manifest.json"
        val addon2 = "https://addon-two.example.invalid/manifest.json"
        sourceVault.addAddonManifestUrl(addon1)
        sourceVault.addAddonManifestUrl(addon2)
        sourceVault.setAddonEnabled(SecretMasker.addonIdFromUrl(addon2), false)

        val srcId = sourceDb.iptvSourceDao().getByProfileId("prof-main")!!.id
        val catId = sourceDb.categoryDao().insert(
            CategoryEntity(sourceId = srcId, externalId = "news", name = "News", type = "LIVE"),
        )
        sourceDb.channelDao().insert(
            ChannelEntity(
                sourceId = srcId,
                categoryId = catId,
                externalId = "ext-101",
                epgChannelId = "news.raw",
                name = "News Raw",
                streamUrl = "https://secret-stream.example.invalid/live/alice/XTREAM_SUPER_SECRET_PASS/101.ts",
                channelNumber = 1,
                isFavorite = true,
                customName = "Renamed News HD",
                customNumber = 7,
                customEpgChannelId = "news.custom",
                sortOrder = 3,
            ),
        )
        sourceDb.channelDao().insert(
            ChannelEntity(
                sourceId = srcId,
                categoryId = catId,
                externalId = "ext-102",
                name = "Unedited Channel",
                streamUrl = "https://secret-stream.example.invalid/live/alice/XTREAM_SUPER_SECRET_PASS/102.ts",
                channelNumber = 2,
            ),
        )

        sourceDb.vodFavoriteDao().upsert(
            VodFavoriteEntity(
                mediaKey = "movie:693134",
                tmdbId = 693134L,
                mediaType = "movie",
                title = "Dune: Part Two",
                posterUrl = "https://image.tmdb.org/t/p/w500/poster.jpg",
                releaseYear = "2024",
                rating = 8.4,
                addedAtEpoch = 1_699_000_000_000L,
            ),
        )
        sourceDb.watchedItemDao().upsert(
            WatchedItemEntity(
                mediaKey = "movie:693134",
                tmdbId = 693134,
                mediaType = "movie",
                watchedAtEpoch = 1_699_500_000_000L,
            ),
        )
    }

    @Test
    fun phase20_backupRoundTripsAutoEpgPrefsHiddenChannelsAndManualOverrides_andReadsLegacyV1() = runBlocking {
        // Legacy v1 JSON omitting autoEpgFallbackEnabled & customBackupEpgUrls must load safely with defaults
        val legacyJson = """{"version":1,"playbackPrefs":{"smartPlayEnabled":true}}"""
        val legacySummary = targetManager.importBackupJson(legacyJson)
        assertTrue(legacySummary.playbackPrefsRestored)
        val legacyPrefs = targetVault.playbackPrefs.first()
        assertTrue(legacyPrefs.autoEpgFallbackEnabled)
        assertTrue(legacyPrefs.customBackupEpgUrls.isEmpty())

        // Round-trip Phase 20 fields + hidden channel + manual EPG override
        seedRichSourceState()
        sourceVault.updatePlaybackPrefs {
            it.copy(
                autoEpgFallbackEnabled = false,
                customBackupEpgUrls = listOf(
                    "https://epg.example.invalid/backup1.xml.gz",
                    "ftp://invalid.example.invalid/ignored.xml",
                ),
            )
        }
        val srcId = sourceDb.iptvSourceDao().getByProfileId("prof-main")!!.id
        val ch102 = sourceDb.channelDao().getBySourceOnce(srcId).first { it.externalId == "ext-102" }
        sourceDb.channelDao().setHidden(ch102.id, true)
        sourceDb.channelDao().updateCustomEpgChannelId(ch102.id, "pinned.epg.id")

        // Pre-seed matching channel in targetDb
        val targetSrcId = targetDb.iptvSourceDao().insert(
            IptvSourceEntity(
                profileId = "prof-main",
                name = "Main Xtream",
                type = "XTREAM",
                serverUrl = "https://portal.example.invalid",
                isEnabled = true,
                createdAtEpoch = 1L,
            ),
        )
        val targetCatId = targetDb.categoryDao().insert(
            CategoryEntity(sourceId = targetSrcId, externalId = "news", name = "News", type = "LIVE"),
        )
        targetDb.channelDao().insert(
            ChannelEntity(
                sourceId = targetSrcId,
                categoryId = targetCatId,
                externalId = "ext-102",
                name = "Unedited Channel",
                streamUrl = "https://target.example.invalid/102.ts",
                channelNumber = 2,
            ),
        )

        val exported = sourceManager.exportBackupJson(includeSecrets = false)
        targetManager.importBackupJson(exported)

        val restoredPrefs = targetVault.playbackPrefs.first()
        assertFalse(restoredPrefs.autoEpgFallbackEnabled)
        assertEquals(
            listOf("https://epg.example.invalid/backup1.xml.gz"),
            restoredPrefs.customBackupEpgUrls,
        )

        val restoredCh = targetDb.channelDao().getBySourceOnce(targetSrcId).first { it.externalId == "ext-102" }
        assertTrue(restoredCh.isHidden)
        assertEquals("pinned.epg.id", restoredCh.customEpgChannelId)
    }
}

private class InMemoryVaultRepository(
    private val iptvSourceDao: IptvSourceDao,
    private val addonDao: AddonDao,
) : VaultRepository {
    private val _secrets = MutableStateFlow(VaultSecrets())
    private val _prefs = MutableStateFlow(PlaybackPrefs())

    override val secrets: Flow<VaultSecrets> = _secrets.asStateFlow()
    override val playbackPrefs: Flow<PlaybackPrefs> = _prefs.asStateFlow()

    override suspend fun currentSecrets(): VaultSecrets = _secrets.value

    override suspend fun applyPairingUpdate(submission: PairingSubmission) = Unit

    override suspend fun updateXtreamSource(serverUrl: String, username: String, password: String) = Unit

    override suspend fun updateM3uSource(m3uUrl: String, xmltvUrl: String) = Unit

    override suspend fun upsertIptvProfile(
        profile: IptvProfileSecret,
        preserveBlankSecrets: Boolean,
    ): IptvProfileSecret {
        val current = _secrets.value
        val existing = current.iptvProfiles.firstOrNull { it.id == profile.id }
        val merged = profile.copy(
            password = profile.password.ifBlank { if (preserveBlankSecrets) existing?.password.orEmpty() else "" },
        )
        val nextList = current.iptvProfiles.toMutableList()
        val idx = nextList.indexOfFirst { it.id == merged.id }
        if (idx >= 0) nextList[idx] = merged else nextList.add(merged)
        _secrets.value = current.copy(iptvProfiles = nextList)

        val existingSrc = iptvSourceDao.getByProfileId(merged.id)
        iptvSourceDao.upsert(
            IptvSourceEntity(
                id = existingSrc?.id ?: 0L,
                profileId = merged.id,
                name = merged.name,
                type = merged.mode.name,
                serverUrl = SecretMasker.maskUrlForDisplay(merged.serverUrl),
                isEnabled = merged.enabled,
                epgOffsetMinutes = merged.epgTimeOffsetMinutes,
                status = existingSrc?.status ?: "READY_TO_SYNC",
                createdAtEpoch = existingSrc?.createdAtEpoch ?: 1L,
            ),
        )
        return merged
    }

    override suspend fun deleteIptvProfile(profileId: String) {
        val current = _secrets.value
        _secrets.value = current.copy(
            iptvProfiles = current.iptvProfiles.filterNot { it.id == profileId },
        )
        iptvSourceDao.deleteByProfileId(profileId)
    }

    override suspend fun setIptvProfileEnabled(profileId: String, enabled: Boolean) {
        _secrets.value = _secrets.value.copy(
            iptvProfiles = _secrets.value.iptvProfiles.map {
                if (it.id == profileId) it.copy(enabled = enabled) else it
            },
        )
    }

    override suspend fun setActiveIptvProfile(profileId: String?) {
        _secrets.value = _secrets.value.copy(activeIptvProfileId = profileId)
    }

    override suspend fun updateIptvProfileEpgOffset(profileId: String, offsetMinutes: Int) = Unit

    override suspend fun clearIptvConfig() {
        _secrets.value = _secrets.value.copy(iptvProfiles = emptyList(), activeIptvProfileId = null)
        iptvSourceDao.deleteAll()
    }

    override suspend fun updateRealDebridToken(token: String) {
        _secrets.value = _secrets.value.copy(realDebridToken = token.trim())
    }

    override suspend fun clearRealDebridToken() {
        _secrets.value = _secrets.value.copy(realDebridToken = "")
    }

    override suspend fun updateTmdbApiKey(apiKey: String) {
        _secrets.value = _secrets.value.copy(tmdbApiKey = apiKey.trim())
    }

    override suspend fun clearTmdbApiKey() {
        _secrets.value = _secrets.value.copy(tmdbApiKey = "")
    }

    override suspend fun addAddonManifestUrl(rawUrl: String) {
        val norm = SecretMasker.normalizeAddonUrl(rawUrl)
        if (norm.isEmpty()) return
        val current = _secrets.value
        if (norm !in current.addonManifestUrls) {
            _secrets.value = current.copy(addonManifestUrls = current.addonManifestUrls + norm)
        }
        val id = SecretMasker.addonIdFromUrl(norm)
        val existing = addonDao.getById(id)
        addonDao.upsert(
            AddonEntity(
                id = id,
                name = existing?.name ?: SecretMasker.addonDisplayNameFromUrl(norm),
                manifestUrl = norm,
                version = existing?.version ?: "pending",
                isEnabled = existing?.isEnabled ?: true,
                priority = existing?.priority ?: addonDao.getAllOnce().size,
                installedAtEpoch = existing?.installedAtEpoch ?: 10L,
            ),
        )
    }

    override suspend fun setAddonEnabled(addonId: String, enabled: Boolean) {
        addonDao.setEnabled(addonId, enabled)
    }

    override suspend fun removeAddon(addonId: String, manifestUrl: String) {
        _secrets.value = _secrets.value.copy(
            addonManifestUrls = _secrets.value.addonManifestUrls.filterNot { it == manifestUrl },
        )
        addonDao.deleteById(addonId)
    }

    override suspend fun reorderAddons(orderedIds: List<String>) {
        val all = addonDao.getAllOnce()
        val byId = all.associateBy { it.id }
        val ordered = orderedIds.mapNotNull { byId[it] } + all.filterNot { it.id in orderedIds }
        ordered.forEachIndexed { idx, addon -> addonDao.updatePriority(addon.id, idx) }
        _secrets.value = _secrets.value.copy(addonManifestUrls = ordered.map { it.manifestUrl })
    }

    override suspend fun moveAddon(addonId: String, delta: Int) = Unit

    override suspend fun updatePlaybackPrefs(transform: (PlaybackPrefs) -> PlaybackPrefs) {
        _prefs.value = transform(_prefs.value)
    }
}
