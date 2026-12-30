package com.nextv.feature.livetv

import android.app.Application
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.nextv.core.crypto.LiveGuideLayout
import com.nextv.core.crypto.PairingSubmission
import com.nextv.core.crypto.PlaybackPrefs
import com.nextv.core.crypto.VaultRepository
import com.nextv.core.crypto.VaultSecrets
import com.nextv.data.cache.LiveLineupOrganizerStore
import com.nextv.data.cache.RecentLiveChannelsStore
import com.nextv.data.db.NexTVDatabase
import com.nextv.data.db.entity.CategoryEntity
import com.nextv.data.db.entity.ChannelEntity
import com.nextv.data.db.entity.EpgProgramEntity
import com.nextv.data.db.entity.IptvSourceEntity
import com.nextv.data.iptv.EpgQueryHelper
import com.nextv.feature.epg.EpgGridBuilder
import kotlinx.serialization.json.Json
import java.io.File
import kotlin.io.path.createTempDirectory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class LiveTvViewModelTest {

    private lateinit var database: NexTVDatabase

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room
            .inMemoryDatabaseBuilder(context, NexTVDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() {
        database.close()
        Dispatchers.resetMain()
    }

    @Test
    fun emptyDatabase_exposesZeroChannelsAndAllAndFavoritesCategories() = runBlocking {
        val viewModel = LiveTvViewModel(
            channelDao = database.channelDao(),
            categoryDao = database.categoryDao(),
            epgProgramDao = database.epgProgramDao(),
            epgQueryHelper = EpgQueryHelper(database.epgProgramDao()),
            nowProvider = { 1_700_000_000_000L },
        )

        val state = withTimeout(5_000L) {
            viewModel.uiState.first { it.categories.isNotEmpty() }
        }

        assertEquals(0, state.totalChannelCount)
        assertEquals(2, state.categories.size)
        assertTrue(state.channels.isEmpty())
    }

    @Test
    fun categoryFilteringAndFavoriteTogglePersistToRoom() = runBlocking {
        val nowMs = 1_700_000_000_000L
        val sourceId = database.iptvSourceDao().insert(
            IptvSourceEntity(
                name = "Mock Source",
                type = "XTREAM",
                serverUrl = "https://mock.example.invalid",
                createdAtEpoch = 1_700_000_000L,
            ),
        )
        val newsCatId = database.categoryDao().insert(
            CategoryEntity(
                sourceId = sourceId,
                externalId = "news",
                name = "News",
                type = "LIVE",
                sortOrder = 1,
            ),
        )
        val sportsCatId = database.categoryDao().insert(
            CategoryEntity(
                sourceId = sourceId,
                externalId = "sports",
                name = "Sports",
                type = "LIVE",
                sortOrder = 2,
            ),
        )

        val insertedIds = database.channelDao().insertAll(
            listOf(
                ChannelEntity(
                    sourceId = sourceId,
                    categoryId = newsCatId,
                    externalId = "ch-news",
                    epgChannelId = "epg.news",
                    name = "Mock News HD",
                    streamUrl = "https://mock.example.invalid/live/1.m3u8",
                    sortOrder = 1,
                ),
                ChannelEntity(
                    sourceId = sourceId,
                    categoryId = sportsCatId,
                    externalId = "ch-sports",
                    epgChannelId = null,
                    name = "Mock Sports 1",
                    streamUrl = "https://mock.example.invalid/live/2.ts",
                    sortOrder = 2,
                ),
            ),
        )

        database.epgProgramDao().insertAll(
            listOf(
                EpgProgramEntity(
                    epgChannelId = "epg.news",
                    title = "Evening Report",
                    startEpoch = nowMs - 600_000L,
                    endEpoch = nowMs + 1_200_000L,
                ),
            ),
        )

        val viewModel = LiveTvViewModel(
            channelDao = database.channelDao(),
            categoryDao = database.categoryDao(),
            epgProgramDao = database.epgProgramDao(),
            epgQueryHelper = EpgQueryHelper(database.epgProgramDao()),
            nowProvider = { nowMs },
        )

        val initial = withTimeout(5_000L) {
            viewModel.uiState.first { it.totalChannelCount == 2 && it.channels.size == 2 }
        }
        assertEquals("Evening Report", initial.channels[0].currentProgramTitle)
        assertTrue(initial.channels[0].hasGuideData)
        assertEquals(EpgGridBuilder.NO_GUIDE_TITLE, initial.channels[1].currentProgramTitle)
        assertFalse(initial.channels[1].hasGuideData)

        // Filter to Sports category
        viewModel.selectCategory(sportsCatId)
        val sportsState = withTimeout(5_000L) {
            viewModel.uiState.first { it.selectedCategoryId == sportsCatId && it.channels.size == 1 }
        }
        assertEquals("Mock Sports 1", sportsState.channels.single().channel.name)

        // Toggle favorite on News channel and inspect Favorites category
        viewModel.toggleFavorite(channelId = insertedIds[0], isCurrentlyFavorite = false)
        viewModel.selectCategory(LiveTvUiState.FAVORITES_CATEGORY_ID)
        val favState = withTimeout(5_000L) {
            viewModel.uiState.first {
                it.selectedCategoryId == LiveTvUiState.FAVORITES_CATEGORY_ID &&
                    it.channels.size == 1
            }
        }
        assertEquals("Mock News HD", favState.channels.single().channel.name)
        assertEquals(1, favState.categories.first { it.id == LiveTvUiState.FAVORITES_CATEGORY_ID }.channelCount)
    }

    @Test
    fun activeProfileHiddenCategoriesAndCustomChannelOverridesAreApplied() = runBlocking {
        val nowMs = 1_700_000_000_000L
        val srcA = database.iptvSourceDao().insert(
            IptvSourceEntity(
                profileId = "prof-a",
                name = "Profile A",
                type = "XTREAM",
                serverUrl = "https://a.example.invalid",
                isEnabled = true,
                createdAtEpoch = 100L,
            ),
        )
        val srcB = database.iptvSourceDao().insert(
            IptvSourceEntity(
                profileId = "prof-b",
                name = "Profile B",
                type = "M3U",
                serverUrl = "vault://m3u",
                isEnabled = true,
                createdAtEpoch = 200L,
            ),
        )
        val catVisible = database.categoryDao().insert(
            CategoryEntity(sourceId = srcA, externalId = "vis", name = "Visible Cat", type = "LIVE", isHidden = false),
        )
        val catHidden = database.categoryDao().insert(
            CategoryEntity(sourceId = srcA, externalId = "hid", name = "Hidden Cat", type = "LIVE", isHidden = true),
        )
        val catB = database.categoryDao().insert(
            CategoryEntity(sourceId = srcB, externalId = "bcat", name = "Profile B Cat", type = "LIVE", isHidden = false),
        )

        database.channelDao().insertAll(
            listOf(
                ChannelEntity(
                    sourceId = srcA,
                    categoryId = catVisible,
                    externalId = "a1",
                    epgChannelId = "old.epg",
                    name = "Raw A1",
                    customName = "Renamed A1",
                    customNumber = 55,
                    customEpgChannelId = "mapped.epg",
                    streamUrl = "https://a.example.invalid/1.ts",
                ),
                ChannelEntity(
                    sourceId = srcA,
                    categoryId = catHidden,
                    externalId = "a2",
                    name = "In Hidden Cat",
                    streamUrl = "https://a.example.invalid/2.ts",
                ),
                ChannelEntity(
                    sourceId = srcB,
                    categoryId = catB,
                    externalId = "b1",
                    name = "Profile B Channel",
                    streamUrl = "https://b.example.invalid/1.m3u8",
                ),
            ),
        )
        database.epgProgramDao().insertAll(
            listOf(
                EpgProgramEntity(
                    epgChannelId = "mapped.epg",
                    title = "Mapped Guide Show",
                    startEpoch = nowMs - 60_000L,
                    endEpoch = nowMs + 600_000L,
                ),
            ),
        )

        val fakeVault = FakeLiveTvVault(VaultSecrets(activeIptvProfileId = "prof-a"))
        val viewModel = LiveTvViewModel(
            channelDao = database.channelDao(),
            categoryDao = database.categoryDao(),
            epgProgramDao = database.epgProgramDao(),
            epgQueryHelper = EpgQueryHelper(database.epgProgramDao()),
            nowProvider = { nowMs },
            iptvSourceDao = database.iptvSourceDao(),
            vaultRepository = fakeVault,
        )

        val scoped = withTimeout(5_000L) {
            viewModel.uiState.first { it.channels.size == 1 && it.categories.size == 3 }
        }
        assertEquals(1, scoped.totalChannelCount)
        assertEquals("Renamed A1", scoped.channels.single().playbackRequest.channelName)
        assertEquals(55, scoped.channels.single().displayNumber)
        assertEquals("Mapped Guide Show", scoped.channels.single().currentProgramTitle)
        assertEquals(listOf("All Channels", "Favorites", "Visible Cat"), scoped.categories.map { it.name })

        // Switch to All Enabled Profiles (null)
        fakeVault.setActiveIptvProfile(null)
        val merged = withTimeout(5_000L) {
            viewModel.uiState.first { it.totalChannelCount == 2 }
        }
        assertEquals(listOf("All Channels", "Favorites", "Profile B Cat", "Visible Cat"), merged.categories.map { it.name })
    }

    @Test
    fun recentGroup_appearsBelowFavorites_preservesRecencyOrder_andAutoHidesWhenEmpty() = runBlocking {
        val tempDir = createTempDirectory("livetv_recent_vm_").toFile()
        try {
            val recentStore = RecentLiveChannelsStore(
                storeFile = File(tempDir, RecentLiveChannelsStore.FILE_NAME),
                json = Json { ignoreUnknownKeys = true },
            )
            val sourceId = database.iptvSourceDao().insert(
                IptvSourceEntity(name = "Mock", type = "XTREAM", serverUrl = "https://mock.invalid", createdAtEpoch = 1L),
            )
            val newsCatId = database.categoryDao().insert(
                CategoryEntity(sourceId = sourceId, externalId = "news", name = "News", type = "LIVE", sortOrder = 0),
            )
            val ids = database.channelDao().insertAll(
                listOf(
                    ChannelEntity(sourceId = sourceId, categoryId = newsCatId, externalId = "c1", name = "Channel One", streamUrl = "https://x.invalid/1.m3u8", sortOrder = 0),
                    ChannelEntity(sourceId = sourceId, categoryId = newsCatId, externalId = "c2", name = "Channel Two", streamUrl = "https://x.invalid/2.m3u8", sortOrder = 1),
                    ChannelEntity(sourceId = sourceId, categoryId = newsCatId, externalId = "c3", name = "Channel Three", streamUrl = "https://x.invalid/3.m3u8", sortOrder = 2),
                ),
            )

            val vm = LiveTvViewModel(
                channelDao = database.channelDao(),
                categoryDao = database.categoryDao(),
                epgProgramDao = database.epgProgramDao(),
                epgQueryHelper = EpgQueryHelper(database.epgProgramDao()),
                nowProvider = { 1_700_000_000_000L },
                iptvSourceDao = database.iptvSourceDao(),
                recentLiveChannelsStore = recentStore,
            )

            // Initially empty -> Recent group must be hidden
            val emptyRecent = withTimeout(5_000L) {
                vm.uiState.first { it.totalChannelCount == 3 && it.categories.isNotEmpty() }
            }
            assertEquals(listOf("All Channels", "Favorites", "News"), emptyRecent.categories.map { it.name })

            // Record channel 1 then 3 -> Recent appears directly below Favorites with order [3, 1]
            recentStore.recordTuned(ids[0])
            recentStore.recordTuned(ids[2])
            val withRecent = withTimeout(5_000L) {
                vm.uiState.first { it.categories.any { c -> c.id == LiveTvUiState.RECENT_CATEGORY_ID && c.channelCount == 2 } }
            }
            assertEquals(listOf("All Channels", "Favorites", "Recent", "News"), withRecent.categories.map { it.name })

            vm.selectCategory(LiveTvUiState.RECENT_CATEGORY_ID)
            val recentList = withTimeout(5_000L) {
                vm.uiState.first { it.selectedCategoryId == LiveTvUiState.RECENT_CATEGORY_ID && it.channels.size == 2 }
            }
            assertEquals(listOf(ids[2], ids[0]), recentList.channels.map { it.channel.id })

            // Hiding both channels auto-hides the Recent group again
            vm.hideChannel(ids[2])
            vm.hideChannel(ids[0])
            val afterHide = withTimeout(5_000L) {
                vm.uiState.first { it.categories.none { c -> c.id == LiveTvUiState.RECENT_CATEGORY_ID } }
            }
            assertFalse(afterHide.categories.any { it.id == LiveTvUiState.RECENT_CATEGORY_ID })
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun customGroupsAndKeepOnlyWhitelist_hydrateInOrderAndSortByGroupOrder() = runBlocking {
        val tempDir = createTempDirectory("livetv_organizer_vm_").toFile()
        try {
            val organizerStore = LiveLineupOrganizerStore(
                storeFile = File(tempDir, LiveLineupOrganizerStore.FILE_NAME),
                json = Json { ignoreUnknownKeys = true },
            )
            val sourceId = database.iptvSourceDao().insert(
                IptvSourceEntity(name = "Mock", type = "XTREAM", serverUrl = "https://mock.invalid", createdAtEpoch = 1L),
            )
            val catUsNews = database.categoryDao().insert(
                CategoryEntity(sourceId = sourceId, externalId = "c1", name = "US | News", type = "LIVE", sortOrder = 0),
            )
            val catUsSports = database.categoryDao().insert(
                CategoryEntity(sourceId = sourceId, externalId = "c2", name = "US | Sports", type = "LIVE", sortOrder = 1),
            )
            val catUkMovies = database.categoryDao().insert(
                CategoryEntity(sourceId = sourceId, externalId = "c3", name = "UK | Movies", type = "LIVE", sortOrder = 2),
            )
            val ids = database.channelDao().insertAll(
                listOf(
                    ChannelEntity(sourceId = sourceId, categoryId = catUsNews, externalId = "1", name = "News 1", streamUrl = "https://x.invalid/1.m3u8"),
                    ChannelEntity(sourceId = sourceId, categoryId = catUsSports, externalId = "2", name = "Sports 1", streamUrl = "https://x.invalid/2.m3u8"),
                    ChannelEntity(sourceId = sourceId, categoryId = catUkMovies, externalId = "3", name = "Movie 1", streamUrl = "https://x.invalid/3.m3u8", isHidden = true),
                ),
            )

            // Create custom group with reversed order + a missing ID (99999) + a hidden channel
            val customGroup = organizerStore.createCustomGroup(
                name = "My Lineup",
                channelIds = listOf(ids[1], 99_999L, ids[2], ids[0]),
            )!!
            // Place UK | Movies first via groupOrder
            organizerStore.setGroupOrder(
                listOf(
                    LiveLineupOrganizerStore.categoryGroupKey(catUkMovies),
                    LiveLineupOrganizerStore.categoryGroupKey(catUsSports),
                    LiveLineupOrganizerStore.categoryGroupKey(catUsNews),
                ),
            )

            val vm = LiveTvViewModel(
                channelDao = database.channelDao(),
                categoryDao = database.categoryDao(),
                epgProgramDao = database.epgProgramDao(),
                epgQueryHelper = EpgQueryHelper(database.epgProgramDao()),
                nowProvider = { 1_700_000_000_000L },
                iptvSourceDao = database.iptvSourceDao(),
                liveLineupOrganizerStore = organizerStore,
            )

            val state = withTimeout(5_000L) {
                vm.uiState.first { it.categories.any { c -> c.isCustomGroup } }
            }
            assertEquals(
                listOf("All Channels", "Favorites", "My Lineup", "UK | Movies", "US | Sports", "US | News"),
                state.categories.map { it.name },
            )
            // Select custom group -> preserves exact order [ids[1], ids[0]] and ignores missing/hidden IDs
            val syntheticId = LiveLineupOrganizerStore.syntheticCategoryIdForCustomGroup(customGroup.id)
            vm.selectCategory(syntheticId)
            val customState = withTimeout(5_000L) {
                vm.uiState.first { it.selectedCategoryId == syntheticId && it.channels.size == 2 }
            }
            assertEquals(listOf(ids[1], ids[0]), customState.channels.map { it.channel.id })
            assertEquals(customGroup.id, customState.channels.first().playbackRequest.customGroupId)
            // Saved definition must remain intact even when missing IDs were ignored at display time
            assertEquals(listOf(ids[1], 99_999L, ids[2], ids[0]), organizerStore.getCustomGroup(customGroup.id)?.channelIds)

            // Keep Only Filtered (whitelist only US groups, hiding UK | Movies)
            vm.keepOnlyCategories(listOf(catUsNews, catUsSports))
            val afterKeepOnly = withTimeout(5_000L) {
                vm.uiState.first { it.hiddenCategoryCount == 1 }
            }
            assertEquals(
                listOf("All Channels", "Favorites", "My Lineup", "US | Sports", "US | News"),
                afterKeepOnly.categories.map { it.name },
            )
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun guideLayout_defaultsToTimeline_andUpdatesReactivelyWithoutDroppingCategories() = runBlocking {
        val sourceId = database.iptvSourceDao().insert(
            IptvSourceEntity(
                name = "Layout Source",
                type = "XTREAM",
                serverUrl = "https://mock.example.invalid",
                createdAtEpoch = 1_700_000_000L,
            ),
        )
        val catId = database.categoryDao().insert(
            CategoryEntity(sourceId = sourceId, externalId = "news", name = "News", type = "LIVE", sortOrder = 1),
        )
        database.channelDao().insertAll(
            listOf(
                ChannelEntity(
                    sourceId = sourceId,
                    categoryId = catId,
                    externalId = "ch-1",
                    name = "News HD",
                    streamUrl = "https://mock.example.invalid/1.ts",
                    channelNumber = 1,
                    sortOrder = 1,
                ),
            ),
        )
        val fakeVault = FakeLiveTvVault(VaultSecrets())
        val vm = LiveTvViewModel(
            channelDao = database.channelDao(),
            categoryDao = database.categoryDao(),
            epgProgramDao = database.epgProgramDao(),
            epgQueryHelper = EpgQueryHelper(database.epgProgramDao()),
            nowProvider = { 1_700_000_000_000L },
            iptvSourceDao = database.iptvSourceDao(),
            vaultRepository = fakeVault,
        )

        val initial = withTimeout(5_000L) {
            vm.uiState.first { it.channels.size == 1 }
        }
        assertEquals(LiveGuideLayout.TIMELINE, initial.guideLayout)
        assertEquals(listOf("All Channels", "Favorites", "News"), initial.categories.map { it.name })

        fakeVault.updatePlaybackPrefs { it.copy(liveGuideLayout = LiveGuideLayout.COMPACT) }
        val compact = withTimeout(5_000L) {
            vm.uiState.first { it.guideLayout == LiveGuideLayout.COMPACT }
        }
        assertEquals(1, compact.channels.size)
        assertEquals(listOf("All Channels", "Favorites", "News"), compact.categories.map { it.name })

        fakeVault.updatePlaybackPrefs { it.copy(liveGuideLayout = LiveGuideLayout.TIMELINE) }
        val timelineAgain = withTimeout(5_000L) {
            vm.uiState.first { it.guideLayout == LiveGuideLayout.TIMELINE }
        }
        assertEquals(1, timelineAgain.channels.size)
    }

    private class FakeLiveTvVault(initial: VaultSecrets) : VaultRepository {
        private val _secrets = MutableStateFlow(initial)
        private val _prefs = MutableStateFlow(PlaybackPrefs())
        override val secrets: Flow<VaultSecrets> = _secrets
        override val playbackPrefs: Flow<PlaybackPrefs> = _prefs
        override suspend fun currentSecrets(): VaultSecrets = _secrets.value
        override suspend fun setActiveIptvProfile(profileId: String?) {
            _secrets.value = _secrets.value.copy(activeIptvProfileId = profileId)
        }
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
            _prefs.value = transform(_prefs.value)
        }
    }
}
