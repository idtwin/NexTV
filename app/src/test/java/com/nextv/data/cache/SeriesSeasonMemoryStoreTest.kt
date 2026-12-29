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

class SeriesSeasonMemoryStoreTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun recordAndReload_persistsAtomicallyAcrossInstances() {
        val dir = tempFolder.newFolder("snapshots")
        val file = File(dir, SeriesSeasonMemoryStore.FILE_NAME)
        var now = 1_000L

        val store1 = SeriesSeasonMemoryStore(file, json) { now }
        assertNull(store1.getLastSeason(101L))

        store1.recordSeason(101L, 3)
        now = 2_000L
        store1.recordSeason(202L, 5)
        assertTrue(file.exists())

        val store2 = SeriesSeasonMemoryStore(file, json) { now }
        assertEquals(3, store2.getLastSeason(101L))
        assertEquals(5, store2.getLastSeason(202L))
        assertNull(store2.getLastSeason(999L))

        store2.clear(101L)
        val store3 = SeriesSeasonMemoryStore(file, json) { now }
        assertNull(store3.getLastSeason(101L))
        assertEquals(5, store3.getLastSeason(202L))
    }

    @Test
    fun recordSeason_ignoresInvalidValuesAndCapsAtMaxEntries() {
        val dir = tempFolder.newFolder("snapshots_cap")
        val file = File(dir, SeriesSeasonMemoryStore.FILE_NAME)
        var now = 10_000L

        val store = SeriesSeasonMemoryStore(file, json) { now++ }
        store.recordSeason(0L, 2)
        store.recordSeason(-5L, 2)
        store.recordSeason(42L, 0)
        store.recordSeason(42L, -1)
        assertEquals(0, store.entryCount())

        val total = SeriesSeasonMemoryStore.MAX_ENTRIES + 25
        for (i in 1..total) {
            store.recordSeason(i.toLong(), (i % 7) + 1)
        }
        assertEquals(SeriesSeasonMemoryStore.MAX_ENTRIES, store.entryCount())

        val reloaded = SeriesSeasonMemoryStore(file, json) { now }
        assertEquals(SeriesSeasonMemoryStore.MAX_ENTRIES, reloaded.entryCount())
        // Oldest 25 entries evicted
        assertNull(reloaded.getLastSeason(1L))
        assertNull(reloaded.getLastSeason(25L))
        // Newest entry retained
        assertEquals((total % 7) + 1, reloaded.getLastSeason(total.toLong()))
    }

    @Test
    fun corruptBlankOrWrongVersionFile_recoversGracefully() {
        val dir = tempFolder.newFolder("snapshots_corrupt")
        val file = File(dir, SeriesSeasonMemoryStore.FILE_NAME)

        file.writeText("{not valid json", Charsets.UTF_8)
        val s1 = SeriesSeasonMemoryStore(file, json)
        assertNull(s1.getLastSeason(10L))
        assertFalse(file.exists())

        file.writeText("   ", Charsets.UTF_8)
        val s2 = SeriesSeasonMemoryStore(file, json)
        assertNull(s2.getLastSeason(10L))
        assertFalse(file.exists())

        file.writeText("""{"version":99,"entries":{"10":{"seasonNumber":4,"updatedAtEpochMs":100}}}""", Charsets.UTF_8)
        val s3 = SeriesSeasonMemoryStore(file, json)
        assertNull(s3.getLastSeason(10L))
        assertFalse(file.exists())
    }

    @Test
    fun startupSnapshotCachePrune_exemptsSeriesLastSeasonFile() {
        val dir = tempFolder.newFolder("snapshots_prune")
        val seasonFile = File(dir, SeriesSeasonMemoryStore.FILE_NAME)
        val store = SeriesSeasonMemoryStore(seasonFile, json) { 1_000L }
        store.recordSeason(77L, 4)
        // Age well past MAX_RETENTION_MS
        assertTrue(seasonFile.setLastModified(1_000L))

        val cache = StartupSnapshotCache(
            snapshotsDir = dir,
            json = json,
            nowProvider = { StartupSnapshotCache.MAX_RETENTION_MS + 100_000L },
        )
        cache.pruneUnusedAndStale()
        assertTrue(seasonFile.exists())
        assertEquals(4, SeriesSeasonMemoryStore(seasonFile, json).getLastSeason(77L))
    }

    @Test
    fun resolveInitialSeriesSeason_prioritizesRememberedThenCwThenSeason1AndClamps() {
        val seasons = listOf(1, 2, 3, 5)
        // Remembered wins over Continue Watching
        assertEquals(3, resolveInitialSeriesSeason(seasons, rememberedSeason = 3, continueWatchingSeason = 2))
        // Fallback to Continue Watching when no remembered season
        assertEquals(2, resolveInitialSeriesSeason(seasons, rememberedSeason = null, continueWatchingSeason = 2))
        // Fallback to Season 1 when neither is set
        assertEquals(1, resolveInitialSeriesSeason(seasons, rememberedSeason = null, continueWatchingSeason = null))
        // Clamps unavailable remembered season to closest valid season
        assertEquals(5, resolveInitialSeriesSeason(seasons, rememberedSeason = 9, continueWatchingSeason = 1))
        assertEquals(3, resolveInitialSeriesSeason(seasons, rememberedSeason = 4, continueWatchingSeason = 1))
        // Non-1-based available seasons fallback to first available
        assertEquals(2, resolveInitialSeriesSeason(listOf(2, 3), rememberedSeason = null, continueWatchingSeason = null))
        // Empty available list
        assertEquals(3, resolveInitialSeriesSeason(emptyList(), rememberedSeason = 3, continueWatchingSeason = 2))
        assertEquals(1, resolveInitialSeriesSeason(emptyList(), rememberedSeason = null, continueWatchingSeason = null))
    }
}
