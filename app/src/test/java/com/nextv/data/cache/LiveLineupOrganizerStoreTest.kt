package com.nextv.data.cache

import com.nextv.core.network.NexTVHttpClientFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class LiveLineupOrganizerStoreTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val json = NexTVHttpClientFactory.createNexTVJson()

    @Test
    fun customGroupsCrud_deduplicatesPersistsAtomicallyAndUpdatesOrder() {
        val dir = File(tempFolder.root, StartupSnapshotCache.SNAPSHOTS_DIR_NAME).apply { mkdirs() }
        val file = File(dir, LiveLineupOrganizerStore.FILE_NAME)
        val store = LiveLineupOrganizerStore(storeFile = file, json = json)

        val sports = store.createCustomGroup("  My Sports  ", listOf(10L, 20L, 10L, -5L, 30L))
        assertNotNull(sports)
        assertEquals("My Sports", sports!!.name)
        assertEquals(listOf(10L, 20L, 30L), sports.channelIds)
        assertNull(store.createCustomGroup("   "))

        // Add/remove deduplication
        store.addChannelToCustomGroup(sports.id, 20L)
        store.addChannelToCustomGroup(sports.id, 40L)
        assertEquals(listOf(10L, 20L, 30L, 40L), store.getCustomGroup(sports.id)?.channelIds)
        store.removeChannelFromCustomGroup(sports.id, 20L)
        assertEquals(listOf(10L, 30L, 40L), store.getCustomGroup(sports.id)?.channelIds)

        // Rename
        val renamed = store.renameCustomGroup(sports.id, "Matchday")
        assertEquals("Matchday", renamed?.name)

        // Ordering
        val order = store.moveGroupInOrder(
            key = "cat:2",
            direction = -1,
            allKeysInView = listOf("cat:1", "cat:2", "cat:3"),
        )
        assertEquals(listOf("cat:2", "cat:1", "cat:3"), order)

        // Reload from disk confirms atomic persistence & zero leftover .tmp files
        val reloaded = LiveLineupOrganizerStore(storeFile = file, json = json)
        assertEquals("Matchday", reloaded.getCustomGroup(sports.id)?.name)
        assertEquals(listOf(10L, 30L, 40L), reloaded.getCustomGroup(sports.id)?.channelIds)
        assertEquals(listOf("cat:2", "cat:1", "cat:3"), reloaded.currentState().groupOrder)
        assertTrue(dir.listFiles().orEmpty().none { it.name.endsWith(".tmp") })

        // Synthetic IDs never collide with built-in ALL/FAVORITES/RECENT
        val syntheticId = LiveLineupOrganizerStore.syntheticCategoryIdForCustomGroup(sports.id)
        assertTrue(syntheticId <= -1_000L)

        // Delete removes group + order entry
        reloaded.setGroupOrder(listOf(LiveLineupOrganizerStore.customGroupKey(sports.id), "cat:1"))
        assertTrue(reloaded.deleteCustomGroup(sports.id))
        assertNull(reloaded.getCustomGroup(sports.id))
        assertEquals(listOf("cat:1"), reloaded.currentState().groupOrder)
    }

    @Test
    fun startupSnapshotCache_exemptsLiveLineupOrganizerFromRetentionPruning() {
        val dir = File(tempFolder.root, StartupSnapshotCache.SNAPSHOTS_DIR_NAME).apply { mkdirs() }
        val file = File(dir, LiveLineupOrganizerStore.FILE_NAME)
        val store = LiveLineupOrganizerStore(storeFile = file, json = json)
        store.createCustomGroup("Saved", listOf(1L))
        // Age well past retention window
        file.setLastModified(1_000L)

        val cache = StartupSnapshotCache(
            snapshotsDir = dir,
            json = json,
            nowProvider = { 1_700_000_000_000L },
        )
        assertTrue(StartupSnapshotCache.KEY_LIVE_LINEUP_ORGANIZER in StartupSnapshotCache.VALID_KEYS)
        assertTrue(StartupSnapshotCache.KEY_LIVE_LINEUP_ORGANIZER in StartupSnapshotCache.EXEMPT_FROM_RETENTION_KEYS)

        cache.pruneUnusedAndStale()
        assertTrue(file.exists())
    }

    @Test
    fun lineupExportImport_roundTripsAndRejectsInvalidPayload() {
        val dir = File(tempFolder.root, StartupSnapshotCache.SNAPSHOTS_DIR_NAME).apply { mkdirs() }
        val store = LiveLineupOrganizerStore(storeFile = File(dir, LiveLineupOrganizerStore.FILE_NAME), json = json)
        val original = LiveLineupExportPayload(
            exportedAtEpochMs = 1_700_000_000_000L,
            hiddenCategoryIds = listOf(5L, 5L, -1L, 9L),
            hiddenCategoryNames = listOf("Adult", "adult", "Foreign"),
            pinnedCategories = listOf("Sports", "sports", "News"),
            groupOrder = listOf("custom:cg_1", "cat:2", "cat:2"),
            customGroups = listOf(CustomLiveGroup("cg_1", "My Picks", listOf(100L, 100L, 200L))),
            favoriteChannelIds = listOf(100L, 200L, 100L),
        )
        val encoded = store.encodeLineupExport(original)
        val decoded = store.decodeLineupExport(encoded)

        assertEquals(LiveLineupExportPayload.LINEUP_EXPORT_VERSION, decoded.version)
        assertEquals(listOf(5L, 9L), decoded.hiddenCategoryIds)
        assertEquals(listOf("Adult", "Foreign"), decoded.hiddenCategoryNames)
        assertEquals(listOf("Sports", "News"), decoded.pinnedCategories)
        assertEquals(listOf("custom:cg_1", "cat:2"), decoded.groupOrder)
        assertEquals(1, decoded.customGroups.size)
        assertEquals(listOf(100L, 200L), decoded.customGroups.first().channelIds)
        assertEquals(listOf(100L, 200L), decoded.favoriteChannelIds)

        var rejectedBadJson = false
        try {
            store.decodeLineupExport("{not json")
        } catch (_: IllegalArgumentException) {
            rejectedBadJson = true
        }
        assertTrue(rejectedBadJson)

        var rejectedBadVersion = false
        try {
            store.decodeLineupExport("""{"version":99}""")
        } catch (_: IllegalArgumentException) {
            rejectedBadVersion = true
        }
        assertTrue(rejectedBadVersion)
    }
}
