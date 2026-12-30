package com.nextv.player

import android.app.Application
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.nextv.data.cache.ChannelAspectMode
import com.nextv.data.cache.ChannelAspectRatioStore
import com.nextv.data.cache.RecentLiveChannelsStore
import com.nextv.data.db.NexTVDatabase
import com.nextv.data.db.entity.CategoryEntity
import com.nextv.data.db.entity.ChannelEntity
import com.nextv.data.db.entity.IptvSourceEntity
import com.nextv.data.iptv.ChannelBackupFinder
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class LiveSurfBounceAndBackupTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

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

    private fun channel(id: Long, name: String): ChannelEntity = ChannelEntity(
        id = id,
        sourceId = 1L,
        externalId = "ext-$id",
        name = name,
        streamUrl = "https://mock.example.invalid/$id.m3u8",
    )

    @Test
    fun rapidFiveDownTaps_skipIntermediateTunesUntil450ms_andOkCommitsImmediately() = runTest(StandardTestDispatcher()) {
        val channels = (0L..7L).map { idx -> channel(idx + 1L, "Ch ${idx + 1}") }
        val commits = mutableListOf<Pair<Long, Int>>()
        val controller = LiveSurfDebounceController(
            scope = this,
            debounceMs = 450L,
            onCommit = { ch, idx -> commits.add(ch.id to idx) },
        )

        // Rapid 5x Down taps (50ms apart) starting from index 0
        repeat(5) { tap ->
            val stepped = controller.step(
                channels = channels,
                activeChannelId = channels[0].id,
                activeIndex = 0,
                delta = +1,
            )
            assertEquals(channels[tap + 1].id, stepped?.first?.id)
            assertEquals(tap + 1, stepped?.second)
            advanceTimeBy(50L)
            runCurrent()
            assertTrue("Must not commit intermediate tap ${tap + 1}", commits.isEmpty())
        }

        // Wait until 449ms after tap 5 (already elapsed 50ms on tap 5 -> +399ms)
        advanceTimeBy(399L)
        runCurrent()
        assertTrue("Must still wait at 449ms", commits.isEmpty())

        // At exactly 450ms after tap 5 -> exactly ONE commit on index 5 (channel id 6)
        advanceTimeBy(1L)
        runCurrent()
        assertEquals(listOf(6L to 5), commits)

        // Instant commit on OK cancels pending debounce with zero duplicate commits
        commits.clear()
        val afterTwo = controller.step(channels, activeChannelId = 6L, activeIndex = 5, delta = +1)
        assertEquals(7L to 6, afterTwo?.let { it.first.id to it.second })
        controller.step(channels, activeChannelId = 6L, activeIndex = 5, delta = +1)
        advanceTimeBy(100L)
        runCurrent()
        assertTrue(commits.isEmpty())

        assertTrue(controller.commitNow())
        assertEquals(listOf(8L to 7), commits)

        advanceTimeBy(1_000L)
        runCurrent()
        assertEquals(1, commits.size)
        assertFalse(controller.commitNow())
    }

    @Test
    fun rightKeyLastChannelBounce_togglesCleanlyBetweenAAndB() {
        val hiddenLive = PlayerKeyContext(mode = PlayerUiMode.HUD_HIDDEN, isLive = true)
        assertEquals(PlayerKeyAction.FlipPreviousChannel, PlayerKeyRouter.route(hiddenLive, PlayerKey.DPAD_RIGHT))

        val chA = channel(10L, "US | ESPN HD")
        val chB = channel(20L, "UK: Sky Sports FHD")
        val recentStore = RecentLiveChannelsStore(
            storeFile = File(tempFolder.newFolder("bounce"), RecentLiveChannelsStore.FILE_NAME),
            json = Json { ignoreUnknownKeys = true },
        )
        val history = PreviousChannelHistory()

        // Only A tuned -> no previous target yet
        history.onChannelStarted(chA)
        recentStore.recordTuned(chA.id)
        assertNull(history.flipTarget())
        assertNull(recentStore.getPreviousChannelId(chA.id))

        // Tune B -> bounce target is A
        history.onChannelStarted(chB)
        recentStore.recordTuned(chB.id)
        assertEquals(chA.id, history.flipTarget()?.id)
        assertEquals(chA.id, recentStore.getPreviousChannelId(chB.id))

        // Bounce Right -> A; next bounce target is B
        history.onChannelStarted(chA)
        recentStore.recordTuned(chA.id)
        assertEquals(chB.id, history.flipTarget()?.id)
        assertEquals(chB.id, recentStore.getPreviousChannelId(chA.id))

        // Bounce Right -> B; next bounce target is A
        history.onChannelStarted(chB)
        recentStore.recordTuned(chB.id)
        assertEquals(chA.id, history.flipTarget()?.id)
        assertEquals(chA.id, recentStore.getPreviousChannelId(chB.id))
    }

    @Test
    fun findBackup_matchesNormalizedCoreName_excludesFailedAndHidden_andReturnsEmptyWhenUnique() = runBlocking {
        val sourceId = database.iptvSourceDao().insert(
            IptvSourceEntity(name = "Mock", type = "XTREAM", serverUrl = "https://mock.invalid", createdAtEpoch = 1L),
        )
        val sportsCat = database.categoryDao().insert(
            CategoryEntity(sourceId = sourceId, externalId = "s", name = "Sports", type = "LIVE"),
        )
        val newsCat = database.categoryDao().insert(
            CategoryEntity(sourceId = sourceId, externalId = "n", name = "News", type = "LIVE"),
        )
        val ids = database.channelDao().insertAll(
            listOf(
                ChannelEntity(sourceId = sourceId, categoryId = sportsCat, externalId = "c1", name = "US | ESPN HD", streamUrl = "https://x.invalid/1.ts"),
                ChannelEntity(sourceId = sourceId, categoryId = sportsCat, externalId = "c2", name = "VIP | ESPN 4K HEVC", streamUrl = "https://x.invalid/2.ts"),
                ChannelEntity(sourceId = sourceId, categoryId = sportsCat, externalId = "c3", name = "UK: ESPN (FHD) [BACKUP]", streamUrl = "https://x.invalid/3.ts"),
                ChannelEntity(sourceId = sourceId, categoryId = sportsCat, externalId = "c4", name = "ESPN RAW", isHidden = true, streamUrl = "https://x.invalid/4.ts"),
                ChannelEntity(sourceId = sourceId, categoryId = newsCat, externalId = "c5", name = "CNN HD", streamUrl = "https://x.invalid/5.ts"),
            ),
        )
        val failedEspn = database.channelDao().getById(ids[0])!!
        val uniqueCnn = database.channelDao().getById(ids[4])!!
        val categoryNames = mapOf(sportsCat to "Sports", newsCat to "News")

        val backups = ChannelBackupFinder.findBackups(
            targetChannel = failedEspn,
            channelDao = database.channelDao(),
            categoryNamesById = categoryNames,
        )
        assertEquals(listOf(ids[1], ids[2]), backups.map { it.channel.id })
        assertTrue(backups.none { it.channel.id == failedEspn.id })
        assertTrue(backups.none { it.channel.isHidden })
        assertEquals(listOf("ESPN", "ESPN [BACKUP]"), backups.map { it.displayName })
        assertEquals(listOf(listOf("4K", "HEVC"), listOf("FHD")), backups.map { it.qualityBadges })
        assertEquals(listOf("Sports", "Sports"), backups.map { it.groupName })

        val emptyBackups = ChannelBackupFinder.findBackups(
            targetChannel = uniqueCnn,
            channelDao = database.channelDao(),
            categoryNamesById = categoryNames,
        )
        assertTrue(emptyBackups.isEmpty())
    }

    @Test
    fun findBackup_searchesHiddenCategories_excludesFailedAndHiddenChannel_andRanksVisibleFirst() = runBlocking {
        val sourceId = database.iptvSourceDao().insert(
            IptvSourceEntity(name = "Mock", type = "XTREAM", serverUrl = "https://mock.invalid", createdAtEpoch = 1L),
        )
        val visibleSports = database.categoryDao().insert(
            CategoryEntity(sourceId = sourceId, externalId = "vs", name = "US Sports", type = "LIVE", isHidden = false),
        )
        val hiddenBackupCat = database.categoryDao().insert(
            CategoryEntity(sourceId = sourceId, externalId = "hs", name = "UK Sports Backup", type = "LIVE", isHidden = true),
        )
        val hiddenBackupAlt = database.categoryDao().insert(
            CategoryEntity(sourceId = sourceId, externalId = "hb", name = "RAW Feeds", type = "LIVE", isHidden = true),
        )
        val ids = database.channelDao().insertAll(
            listOf(
                ChannelEntity(sourceId = sourceId, categoryId = visibleSports, externalId = "f1", name = "US | ESPN HD", streamUrl = "https://x.invalid/failed.ts"),
                ChannelEntity(sourceId = sourceId, categoryId = hiddenBackupCat, externalId = "h1", name = "UK: ESPN 4K", streamUrl = "https://x.invalid/hidden4k.ts"),
                ChannelEntity(sourceId = sourceId, categoryId = visibleSports, externalId = "v1", name = "VIP | ESPN HD", streamUrl = "https://x.invalid/visiblehd.ts"),
                ChannelEntity(sourceId = sourceId, categoryId = hiddenBackupAlt, externalId = "h2", name = "ESPN FHD", streamUrl = "https://x.invalid/hiddenfhd.ts"),
                ChannelEntity(sourceId = sourceId, categoryId = hiddenBackupCat, externalId = "dead", name = "ESPN 4K", isHidden = true, streamUrl = "https://x.invalid/dead.ts"),
            ),
        )
        val failed = database.channelDao().getById(ids[0])!!
        val categoryNames = mapOf(
            visibleSports to "US Sports",
            hiddenBackupCat to "UK Sports Backup",
            hiddenBackupAlt to "RAW Feeds",
        )
        val hiddenCategoryIds = setOf(hiddenBackupCat, hiddenBackupAlt)

        val backups = ChannelBackupFinder.findBackups(
            targetChannel = failed,
            channelDao = database.channelDao(),
            categoryNamesById = categoryNames,
            hiddenCategoryIds = hiddenCategoryIds,
        )

        // Excludes failed channel (ids[0]) and individually hidden dead channel (ids[4]).
        // Includes mirrors from hidden categories, ranking visible category ahead of hidden,
        // and 4K ahead of FHD inside hidden categories.
        assertEquals(listOf(ids[2], ids[1], ids[3]), backups.map { it.channel.id })
        assertEquals(listOf(false, true, true), backups.map { it.isHiddenCategory })
        assertEquals(listOf("US Sports", "UK Sports Backup", "RAW Feeds"), backups.map { it.groupName })
    }

    @Test
    fun liveFullscreenOkAndBackSequence_andFitFillPersistence() {
        val hiddenLive = PlayerKeyContext(mode = PlayerUiMode.HUD_HIDDEN, isLive = true)
        val visibleLive = PlayerKeyContext(
            mode = PlayerUiMode.HUD_VISIBLE,
            isLive = true,
            focusedHudTarget = HudFocusTarget.PLAY_PAUSE,
        )

        // OK wakes minimal HUD (never ExitPlayer / minimize), Back #1 hides HUD, Back #2 exits to Mini PiP.
        assertEquals(PlayerKeyAction.WakeHud(HudFocusTarget.PLAY_PAUSE), PlayerKeyRouter.route(hiddenLive, PlayerKey.DPAD_CENTER))
        assertEquals(PlayerKeyAction.WakeHud(HudFocusTarget.PLAY_PAUSE), PlayerKeyRouter.route(hiddenLive, PlayerKey.ENTER))
        assertEquals(PlayerKeyAction.HideHud, PlayerKeyRouter.route(visibleLive, PlayerKey.BACK))
        assertEquals(PlayerKeyAction.ExitPlayer, PlayerKeyRouter.route(hiddenLive, PlayerKey.BACK))

        // Fit / Fill override persists atomically across store reloads.
        val storeFile = File(tempFolder.newFolder("aspect"), ChannelAspectRatioStore.FILE_NAME)
        val json = Json { ignoreUnknownKeys = true }
        val writer = ChannelAspectRatioStore(storeFile = storeFile, json = json)
        assertNull(writer.getMode(42L))

        writer.setMode(42L, ChannelAspectMode.FILL)
        val reloaded1 = ChannelAspectRatioStore(storeFile = storeFile, json = json)
        assertEquals(ChannelAspectMode.FILL, reloaded1.getMode(42L))

        reloaded1.setMode(42L, ChannelAspectMode.FIT)
        val reloaded2 = ChannelAspectRatioStore(storeFile = storeFile, json = json)
        assertEquals(ChannelAspectMode.FIT, reloaded2.getMode(42L))
    }
}
