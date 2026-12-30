package com.nextv.data.cache

import android.content.Context
import com.nextv.feature.vod.VodCatalogKind
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.Json
import java.io.File
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Thread-safe persistent JSON snapshot cache stored inside `filesDir/startup_snapshots/`.
 *
 * Uses temp-file + atomic rename so partial writes never corrupt cached startup data.
 * Room schema v6 stays untouched.
 */
@Singleton
class StartupSnapshotCache internal constructor(
    private val snapshotsDir: File,
    private val json: Json,
    private val nowProvider: () -> Long = System::currentTimeMillis,
) {
    @Inject
    constructor(
        @ApplicationContext context: Context,
        json: Json,
    ) : this(
        snapshotsDir = File(context.filesDir, SNAPSHOTS_DIR_NAME),
        json = json,
        nowProvider = System::currentTimeMillis,
    )

    private val locks = ConcurrentHashMap<String, Any>()

    fun <T> write(
        key: String,
        serializer: KSerializer<T>,
        payload: T,
        configFingerprint: String,
        cachedAtEpochMs: Long = nowProvider(),
    ): Boolean {
        val safeKey = sanitizeKey(key)
        val lock = locks.computeIfAbsent(safeKey) { Any() }
        return synchronized(lock) {
            var tempFile: File? = null
            try {
                if (!snapshotsDir.exists() && !snapshotsDir.mkdirs()) {
                    return@synchronized false
                }
                val envelope = SnapshotEnvelope(
                    schemaVersion = STARTUP_SNAPSHOT_SCHEMA_VERSION,
                    cachedAtEpochMs = cachedAtEpochMs,
                    configFingerprint = configFingerprint,
                    payload = payload,
                )
                val encoded = json.encodeToString(SnapshotEnvelope.serializer(serializer), envelope)
                tempFile = File(snapshotsDir, "$safeKey.${UUID.randomUUID()}.tmp")
                tempFile.writeText(encoded, Charsets.UTF_8)
                val targetFile = File(snapshotsDir, "$safeKey.json")
                moveAtomically(source = tempFile, target = targetFile)
                tempFile = null
                true
            } catch (_: Throwable) {
                runCatching { tempFile?.delete() }
                false
            }
        }
    }

    fun <T> read(
        key: String,
        serializer: KSerializer<T>,
        expectedFingerprint: String,
    ): CachedSnapshot<T>? {
        val safeKey = sanitizeKey(key)
        val lock = locks.computeIfAbsent(safeKey) { Any() }
        return synchronized(lock) {
            val targetFile = File(snapshotsDir, "$safeKey.json")
            if (!targetFile.exists() || !targetFile.isFile) return@synchronized null
            val envelope = try {
                val raw = targetFile.readText(Charsets.UTF_8)
                if (raw.isBlank()) {
                    targetFile.delete()
                    return@synchronized null
                }
                json.decodeFromString(SnapshotEnvelope.serializer(serializer), raw)
            } catch (_: Throwable) {
                runCatching { targetFile.delete() }
                return@synchronized null
            }
            if (envelope.schemaVersion != STARTUP_SNAPSHOT_SCHEMA_VERSION) {
                runCatching { targetFile.delete() }
                return@synchronized null
            }
            if (envelope.configFingerprint != expectedFingerprint) {
                runCatching { targetFile.delete() }
                return@synchronized null
            }
            CachedSnapshot(
                payload = envelope.payload,
                cachedAtEpochMs = envelope.cachedAtEpochMs,
                configFingerprint = envelope.configFingerprint,
            )
        }
    }

    fun readHomeCatalog(expectedFingerprint: String): CachedSnapshot<HomeCatalogSnapshot>? =
        read(
            key = KEY_HOME_CATALOG,
            serializer = HomeCatalogSnapshot.serializer(),
            expectedFingerprint = expectedFingerprint,
        )

    fun writeHomeCatalog(
        snapshot: HomeCatalogSnapshot,
        configFingerprint: String,
        cachedAtEpochMs: Long = nowProvider(),
    ): Boolean {
        val cappedLogos = snapshot.clearLogosByKey
            .asSequence()
            .filter { (k, v) -> k.isNotBlank() && v.isNotBlank() }
            .take(MAX_SNAPSHOT_HOME_CLEAR_LOGOS)
            .associate { (k, v) -> k to v }
        val capped = snapshot.copy(
            items = snapshot.items.take(MAX_SNAPSHOT_HOME_ITEMS),
            spotlightItems = snapshot.spotlightItems.take(MAX_SNAPSHOT_HOME_SPOTLIGHT),
            topTenItems = snapshot.topTenItems.take(MAX_SNAPSHOT_HOME_TOP_TEN),
            becauseYouWatchedRows = snapshot.becauseYouWatchedRows
                .take(MAX_SNAPSHOT_HOME_BYW_ROWS)
                .map { row -> row.copy(items = row.items.take(MAX_SNAPSHOT_HOME_BYW_ITEMS)) },
            clearLogosByKey = cappedLogos,
        )
        return write(
            key = KEY_HOME_CATALOG,
            serializer = HomeCatalogSnapshot.serializer(),
            payload = capped,
            configFingerprint = configFingerprint,
            cachedAtEpochMs = cachedAtEpochMs,
        )
    }

    fun readVodHub(
        kind: VodCatalogKind,
        expectedFingerprint: String,
    ): CachedSnapshot<VodHubSnapshot>? =
        read(
            key = vodHubKey(kind),
            serializer = VodHubSnapshot.serializer(),
            expectedFingerprint = expectedFingerprint,
        )

    fun writeVodHub(
        kind: VodCatalogKind,
        snapshot: VodHubSnapshot,
        configFingerprint: String,
        cachedAtEpochMs: Long = nowProvider(),
    ): Boolean {
        val capped = snapshot.copy(
            kindName = kind.name,
            shelves = snapshot.shelves
                .take(MAX_SNAPSHOT_SHELVES)
                .map { shelf -> shelf.copy(items = shelf.items.take(MAX_SNAPSHOT_ITEMS_PER_SHELF)) },
        )
        return write(
            key = vodHubKey(kind),
            serializer = VodHubSnapshot.serializer(),
            payload = capped,
            configFingerprint = configFingerprint,
            cachedAtEpochMs = cachedAtEpochMs,
        )
    }

    fun readIptvSyncMeta(expectedFingerprint: String): CachedSnapshot<IptvSyncMetaSnapshot>? =
        read(
            key = KEY_IPTV_SYNC_META,
            serializer = IptvSyncMetaSnapshot.serializer(),
            expectedFingerprint = expectedFingerprint,
        )

    fun writeIptvSyncMeta(
        meta: IptvSyncMetaSnapshot,
        configFingerprint: String,
        cachedAtEpochMs: Long = nowProvider(),
    ): Boolean = write(
        key = KEY_IPTV_SYNC_META,
        serializer = IptvSyncMetaSnapshot.serializer(),
        payload = meta,
        configFingerprint = configFingerprint,
        cachedAtEpochMs = cachedAtEpochMs,
    )

    fun exists(key: String): Boolean {
        val safeKey = sanitizeKey(key)
        val file = File(snapshotsDir, "$safeKey.json")
        return file.exists() && file.isFile
    }

    fun delete(key: String) {
        val safeKey = sanitizeKey(key)
        val lock = locks.computeIfAbsent(safeKey) { Any() }
        synchronized(lock) {
            runCatching { File(snapshotsDir, "$safeKey.json").delete() }
        }
    }

    fun pruneUnusedAndStale(
        validKeys: Set<String> = VALID_KEYS,
        maxRetentionMs: Long = MAX_RETENTION_MS,
    ) {
        if (!snapshotsDir.exists() || !snapshotsDir.isDirectory) return
        val nowMs = nowProvider()
        val files = snapshotsDir.listFiles() ?: return
        for (file in files) {
            if (!file.isFile) continue
            val name = file.name
            val key = name.removeSuffix(".json")
            val shouldDelete = when {
                name.endsWith(".tmp") -> true
                !name.endsWith(".json") -> true
                key !in validKeys -> true
                key !in EXEMPT_FROM_RETENTION_KEYS &&
                    maxRetentionMs > 0L &&
                    (nowMs - file.lastModified()) > maxRetentionMs -> true
                else -> false
            }
            if (shouldDelete) {
                runCatching { file.delete() }
            }
        }
    }

    fun totalSizeBytes(): Long {
        if (!snapshotsDir.exists() || !snapshotsDir.isDirectory) return 0L
        return snapshotsDir.listFiles()
            ?.filter { it.isFile && it.name.endsWith(".json") }
            ?.sumOf { it.length() }
            ?: 0L
    }

    fun vodHubKey(kind: VodCatalogKind): String = when (kind) {
        VodCatalogKind.MOVIES -> KEY_VOD_HUB_MOVIES
        VodCatalogKind.SERIES -> KEY_VOD_HUB_SERIES
    }

    private fun moveAtomically(source: File, target: File) {
        try {
            Files.move(
                source.toPath(),
                target.toPath(),
                StandardCopyOption.REPLACE_EXISTING,
                StandardCopyOption.ATOMIC_MOVE,
            )
        } catch (_: AtomicMoveNotSupportedException) {
            fallbackMove(source, target)
        } catch (_: UnsupportedOperationException) {
            fallbackMove(source, target)
        }
    }

    private fun fallbackMove(source: File, target: File) {
        try {
            Files.move(
                source.toPath(),
                target.toPath(),
                StandardCopyOption.REPLACE_EXISTING,
            )
        } catch (_: Throwable) {
            if (target.exists()) target.delete()
            if (!source.renameTo(target)) {
                source.copyTo(target, overwrite = true)
                source.delete()
            }
        }
    }

    private fun sanitizeKey(raw: String): String =
        raw.trim().replace(Regex("[^a-zA-Z0-9._-]"), "_").ifEmpty { "snapshot" }

    companion object {
        const val SNAPSHOTS_DIR_NAME = "startup_snapshots"
        const val KEY_HOME_CATALOG = "home_catalog"
        const val KEY_VOD_HUB_MOVIES = "vod_hub_movies"
        const val KEY_VOD_HUB_SERIES = "vod_hub_series"
        const val KEY_IPTV_SYNC_META = "iptv_sync_meta"
        const val KEY_CHANNEL_HEALTH = "channel_health"
        const val KEY_SERIES_LAST_SEASON = "series_last_season"
        const val KEY_RECENT_LIVE_CHANNELS = "recent_live_channels"
        const val KEY_CHANNEL_ASPECT_RATIOS = "channel_aspect_ratios"
        const val KEY_LIVE_LINEUP_ORGANIZER = "live_lineup_organizer"
        val VALID_KEYS: Set<String> = setOf(
            KEY_HOME_CATALOG,
            KEY_VOD_HUB_MOVIES,
            KEY_VOD_HUB_SERIES,
            KEY_IPTV_SYNC_META,
            KEY_CHANNEL_HEALTH,
            KEY_SERIES_LAST_SEASON,
            KEY_RECENT_LIVE_CHANNELS,
            KEY_CHANNEL_ASPECT_RATIOS,
            KEY_LIVE_LINEUP_ORGANIZER,
        )
        val EXEMPT_FROM_RETENTION_KEYS: Set<String> = setOf(
            KEY_IPTV_SYNC_META,
            KEY_CHANNEL_HEALTH,
            KEY_SERIES_LAST_SEASON,
            KEY_RECENT_LIVE_CHANNELS,
            KEY_CHANNEL_ASPECT_RATIOS,
            KEY_LIVE_LINEUP_ORGANIZER,
        )
        const val MAX_RETENTION_MS = 7L * 24L * 60L * 60L * 1_000L
    }
}
