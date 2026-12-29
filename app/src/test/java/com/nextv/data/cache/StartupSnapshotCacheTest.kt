package com.nextv.data.cache

import com.nextv.core.network.NexTVHttpClientFactory
import com.nextv.feature.vod.VodCatalogKind
import com.nextv.feature.vod.VodSubcategory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.concurrent.atomic.AtomicLong

class StartupSnapshotCacheTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val json = NexTVHttpClientFactory.createNexTVJson()

    private fun createCache(nowMs: AtomicLong = AtomicLong(1_700_000_000_000L)): StartupSnapshotCache =
        StartupSnapshotCache(
            snapshotsDir = File(tempFolder.root, "startup_snapshots"),
            json = json,
            nowProvider = nowMs::get,
        )

    @Test
    fun roundTripSerialization_writesAtomicallyAndLeavesNoTempFiles() {
        val now = AtomicLong(1_700_000_000_000L)
        val cache = createCache(now)
        val fp = StartupConfigFingerprint.compute(
            tmdbApiKey = "secret_tmdb_123",
            enabledAddonManifestUrls = listOf("https://addon.example.invalid/manifest.json"),
            playlistSourceIds = listOf("prof-1"),
            activeProfileId = null,
        )

        val homePayload = HomeCatalogSnapshot(
            items = listOf(
                CachedVodCard(
                    tmdbId = 101L,
                    mediaType = "movie",
                    title = "Signal Horizon",
                    posterUrl = "https://image.tmdb.org/t/p/w500/p.jpg",
                    backdropUrl = "https://image.tmdb.org/t/p/w1280/b.jpg",
                    yearLabel = "2026",
                    ratingLabel = "★ 8.4",
                    rawRating = 8.4,
                    overview = "Sci-fi thriller.",
                    genreNames = listOf("Sci-Fi"),
                ),
            ),
            topMovieBackdropUrl = "https://image.tmdb.org/t/p/w1280/b.jpg",
            topMovieOverview = "Sci-fi thriller.",
        )

        assertTrue(cache.writeHomeCatalog(homePayload, configFingerprint = fp))
        val readHome = cache.readHomeCatalog(fp)
        assertNotNull(readHome)
        assertEquals(homePayload, readHome!!.payload)
        assertEquals(now.get(), readHome.cachedAtEpochMs)
        assertEquals(fp, readHome.configFingerprint)

        val syncMeta = IptvSyncMetaSnapshot(
            playlistLastSyncedByProfile = mapOf("prof-1" to 1234L),
            epgLastSyncedByProfile = mapOf("prof-1" to 5678L),
            headerEpgUrlsByProfile = mapOf("prof-1" to listOf("https://epg.example.invalid/guide.xml")),
        )
        assertTrue(cache.writeIptvSyncMeta(syncMeta, configFingerprint = fp))
        assertEquals(syncMeta, cache.readIptvSyncMeta(fp)?.payload)

        // Overwrite works cleanly and leaves zero .tmp files
        val updatedHome = homePayload.copy(topMovieOverview = "Updated overview")
        assertTrue(cache.writeHomeCatalog(updatedHome, configFingerprint = fp))
        assertEquals("Updated overview", cache.readHomeCatalog(fp)?.payload?.topMovieOverview)

        val files = File(tempFolder.root, "startup_snapshots").listFiles().orEmpty()
        assertTrue(files.none { it.name.endsWith(".tmp") })
        assertTrue(cache.totalSizeBytes() > 0L)

        // Raw secret must never appear inside JSON on disk
        val rawJson = File(tempFolder.root, "startup_snapshots/home_catalog.json").readText()
        assertFalse(rawJson.contains("secret_tmdb_123"))
        assertFalse(rawJson.contains("addon.example.invalid"))
    }

    @Test
    fun corruptJsonAndSchemaMismatch_returnNullAndDeleteFile() {
        val dir = File(tempFolder.root, "startup_snapshots").apply { mkdirs() }
        val cache = createCache()
        val fp = "abc123"

        val corruptFile = File(dir, "home_catalog.json")
        corruptFile.writeText("{not valid json", Charsets.UTF_8)
        assertNull(cache.readHomeCatalog(fp))
        assertFalse(corruptFile.exists())

        // Wrong schemaVersion
        val oldSchemaFile = File(dir, "home_catalog.json")
        oldSchemaFile.writeText(
            """{"schemaVersion":999,"cachedAtEpochMs":1,"configFingerprint":"abc123","payload":{"items":[]}}""",
            Charsets.UTF_8,
        )
        assertNull(cache.readHomeCatalog(fp))
        assertFalse(oldSchemaFile.exists())
    }

    @Test
    fun configFingerprint_changesOnTmdbAddonOrPlaylistChangesAndInvalidatesSnapshot() {
        val base = StartupConfigFingerprint.compute(
            tmdbApiKey = "keyA",
            enabledAddonManifestUrls = listOf("https://a.invalid/manifest.json"),
            playlistSourceIds = listOf("src1"),
            activeProfileId = null,
        )
        val sameReordered = StartupConfigFingerprint.compute(
            tmdbApiKey = "keyA",
            enabledAddonManifestUrls = listOf("https://a.invalid/manifest.json", "https://a.invalid/manifest.json"),
            playlistSourceIds = listOf("src1"),
            activeProfileId = "",
        )
        val diffTmdb = StartupConfigFingerprint.compute(
            tmdbApiKey = "keyB",
            enabledAddonManifestUrls = listOf("https://a.invalid/manifest.json"),
            playlistSourceIds = listOf("src1"),
            activeProfileId = null,
        )
        val diffAddon = StartupConfigFingerprint.compute(
            tmdbApiKey = "keyA",
            enabledAddonManifestUrls = listOf("https://b.invalid/manifest.json"),
            playlistSourceIds = listOf("src1"),
            activeProfileId = null,
        )
        val diffPlaylist = StartupConfigFingerprint.compute(
            tmdbApiKey = "keyA",
            enabledAddonManifestUrls = listOf("https://a.invalid/manifest.json"),
            playlistSourceIds = listOf("src2"),
            activeProfileId = null,
        )

        assertEquals(base, sameReordered)
        assertNotEquals(base, diffTmdb)
        assertNotEquals(base, diffAddon)
        assertNotEquals(base, diffPlaylist)

        val cache = createCache()
        cache.writeHomeCatalog(
            snapshot = HomeCatalogSnapshot(items = listOf(CachedVodCard(1L, "movie", "Test"))),
            configFingerprint = base,
        )
        assertNotNull(cache.readHomeCatalog(base))
        assertNull(cache.readHomeCatalog(diffTmdb))
        assertFalse(cache.exists(StartupSnapshotCache.KEY_HOME_CATALOG))
    }

    @Test
    fun ttlFreshnessAndBoundaryChecks_behaveDeterministically() {
        val cachedAt = 1_000_000L
        val ttl = 20L * 60L * 1_000L
        val snap = CachedSnapshot(payload = "ok", cachedAtEpochMs = cachedAt, configFingerprint = "fp")

        assertTrue(snap.isFresh(cachedAt, ttl))
        assertTrue(snap.isFresh(cachedAt + ttl - 1L, ttl))
        assertFalse(snap.isFresh(cachedAt + ttl, ttl))
        assertTrue(snap.isStale(cachedAt + ttl, ttl))
        assertTrue(snap.isStale(cachedAt - 1L, ttl))
    }

    @Test
    fun vodHubWrite_capsShelvesAndItemsPerShelf_andPruneCleansOrphans() {
        val now = AtomicLong(1_700_000_000_000L)
        val cache = createCache(now)
        val fp = "fp-cap"

        val manyShelves = (0 until 10).map { sIdx ->
            CachedVodShelf(
                subcategoryName = VodSubcategory.forKind(VodCatalogKind.MOVIES)[sIdx].name,
                cachedAtEpochMs = now.get(),
                items = (1..30).map { id ->
                    CachedVodCard(tmdbId = id.toLong(), mediaType = "movie", title = "Movie $id")
                },
            )
        }
        assertTrue(
            cache.writeVodHub(
                kind = VodCatalogKind.MOVIES,
                snapshot = VodHubSnapshot(kindName = "MOVIES", shelves = manyShelves),
                configFingerprint = fp,
            ),
        )
        val readBack = cache.readVodHub(VodCatalogKind.MOVIES, fp)!!
        assertEquals(MAX_SNAPSHOT_SHELVES, readBack.payload.shelves.size)
        assertTrue(readBack.payload.shelves.all { it.items.size == MAX_SNAPSHOT_ITEMS_PER_SHELF })

        val dir = File(tempFolder.root, "startup_snapshots")
        val orphanTmp = File(dir, "home_catalog.old.tmp").apply { writeText("partial") }
        val unusedJson = File(dir, "obsolete_cache.json").apply { writeText("{}") }
        val expiredJson = File(dir, "vod_hub_series.json").apply {
            writeText("{}")
            setLastModified(now.get() - StartupSnapshotCache.MAX_RETENTION_MS - 10_000L)
        }
        cache.pruneUnusedAndStale()
        assertFalse(orphanTmp.exists())
        assertFalse(unusedJson.exists())
        assertFalse(expiredJson.exists())
        assertTrue(File(dir, "vod_hub_movies.json").exists())
    }
}
