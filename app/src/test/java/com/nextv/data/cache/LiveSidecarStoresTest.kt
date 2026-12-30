package com.nextv.data.cache

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class LiveSidecarStoresTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun recentLiveChannelsStore_persistsDedupesCapsAt15_andTracksPreviousChannelBounce() {
        val dir = tempFolder.newFolder("recent_snaps")
        val file = File(dir, RecentLiveChannelsStore.FILE_NAME)

        val store = RecentLiveChannelsStore(file, json)
        assertTrue(store.recentChannelIds().isEmpty())
        assertNull(store.getPreviousChannelId(null))

        store.recordTuned(10L)
        assertEquals(listOf(10L), store.recentChannelIds())
        assertNull(store.getPreviousChannelId(10L))

        // Repeat tune on same head must be idempotent and not overwrite previous
        store.recordTuned(20L)
        assertEquals(listOf(20L, 10L), store.recentChannelIds())
        assertEquals(10L, store.getPreviousChannelId(20L))
        store.recordTuned(20L)
        assertEquals(10L, store.getPreviousChannelId(20L))

        // Bounce back 20 -> 10: previous becomes 20
        store.recordTuned(10L)
        assertEquals(listOf(10L, 20L), store.recentChannelIds())
        assertEquals(20L, store.getPreviousChannelId(10L))

        // Fill past MAX_RECENT_CHANNELS (15)
        for (id in 1L..20L) {
            store.recordTuned(100L + id)
        }
        assertEquals(RecentLiveChannelsStore.MAX_RECENT_CHANNELS, store.recentChannelIds().size)
        assertEquals(120L, store.recentChannelIds().first())
        assertEquals(119L, store.getPreviousChannelId(120L))

        // Reload from disk verifies atomic persistence
        val reloaded = RecentLiveChannelsStore(file, json)
        assertEquals(store.recentChannelIds(), reloaded.recentChannelIds())
        assertEquals(119L, reloaded.getPreviousChannelId(120L))

        // Remove channel updates both list and previous bounce target
        reloaded.removeChannel(119L)
        assertFalse(119L in reloaded.recentChannelIds())
        assertEquals(118L, reloaded.getPreviousChannelId(120L))
    }

    @Test
    fun channelAspectRatioStore_persistsFitFillOverrides_andCapsAt500() {
        val dir = tempFolder.newFolder("aspect_snaps")
        val file = File(dir, ChannelAspectRatioStore.FILE_NAME)
        var now = 1_000L

        val store = ChannelAspectRatioStore(file, json) { now++ }
        assertNull(store.getMode(1L))

        store.setMode(1L, ChannelAspectMode.FILL)
        store.setMode(2L, ChannelAspectMode.FIT)

        val reloaded = ChannelAspectRatioStore(file, json) { now++ }
        assertEquals(ChannelAspectMode.FILL, reloaded.getMode(1L))
        assertEquals(ChannelAspectMode.FIT, reloaded.getMode(2L))

        val total = ChannelAspectRatioStore.MAX_ENTRIES + 15
        for (id in 10L until 10L + total) {
            reloaded.setMode(id, if (id % 2L == 0L) ChannelAspectMode.FILL else ChannelAspectMode.FIT)
        }
        assertEquals(ChannelAspectRatioStore.MAX_ENTRIES, reloaded.entryCount())
        assertNull(reloaded.getMode(1L))
        val lastId = 10L + total - 1
        assertEquals(ChannelAspectMode.FILL, reloaded.getMode(lastId))

        reloaded.clear(lastId)
        assertNull(reloaded.getMode(lastId))
    }

    @Test
    fun corruptFilesRecover_andStartupSnapshotCachePruneExemptsBothSidecars() {
        val dir = tempFolder.newFolder("sidecar_prune")
        val recentFile = File(dir, RecentLiveChannelsStore.FILE_NAME)
        val aspectFile = File(dir, ChannelAspectRatioStore.FILE_NAME)

        recentFile.writeText("{bad json", Charsets.UTF_8)
        assertTrue(RecentLiveChannelsStore(recentFile, json).recentChannelIds().isEmpty())
        assertFalse(recentFile.exists())

        aspectFile.writeText("""{"version":999,"entries":{}}""", Charsets.UTF_8)
        assertNull(ChannelAspectRatioStore(aspectFile, json).getMode(5L))
        assertFalse(aspectFile.exists())

        RecentLiveChannelsStore(recentFile, json).recordTuned(55L)
        ChannelAspectRatioStore(aspectFile, json) { 1_000L }.setMode(55L, ChannelAspectMode.FILL)
        assertTrue(recentFile.setLastModified(1_000L))
        assertTrue(aspectFile.setLastModified(1_000L))

        val cache = StartupSnapshotCache(
            snapshotsDir = dir,
            json = json,
            nowProvider = { StartupSnapshotCache.MAX_RETENTION_MS + 100_000L },
        )
        cache.pruneUnusedAndStale()

        assertTrue(recentFile.exists())
        assertTrue(aspectFile.exists())
        assertEquals(listOf(55L), RecentLiveChannelsStore(recentFile, json).recentChannelIds())
        assertEquals(ChannelAspectMode.FILL, ChannelAspectRatioStore(aspectFile, json).getMode(55L))
    }
}
