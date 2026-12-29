package com.nextv.data.cache

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.abs

@Serializable
data class SeriesSeasonMemoryEntry(
    val seasonNumber: Int,
    val updatedAtEpochMs: Long = 0L,
)

@Serializable
private data class SeriesSeasonMemoryPayload(
    val version: Int = STORE_VERSION,
    val entries: Map<String, SeriesSeasonMemoryEntry> = emptyMap(),
) {
    companion object {
        const val STORE_VERSION = 1
    }
}

/**
 * Pure-Kotlin initial season resolution for TV Series Detail:
 * Priority: [rememberedSeason] (clamped) -> [continueWatchingSeason] (clamped) -> Season 1 (if present) -> first available.
 */
fun resolveInitialSeriesSeason(
    availableSeasonNumbers: List<Int>,
    rememberedSeason: Int?,
    continueWatchingSeason: Int?,
): Int {
    val sorted = availableSeasonNumbers.distinct().sorted()
    if (sorted.isEmpty()) {
        return (rememberedSeason ?: continueWatchingSeason ?: 1).coerceAtLeast(1)
    }

    fun clampToAvailable(target: Int): Int {
        if (target in sorted) return target
        return sorted.minByOrNull { abs(it - target) } ?: sorted.first()
    }

    if (rememberedSeason != null && rememberedSeason > 0) {
        return clampToAvailable(rememberedSeason)
    }
    if (continueWatchingSeason != null && continueWatchingSeason > 0) {
        return clampToAvailable(continueWatchingSeason)
    }
    return if (1 in sorted) 1 else sorted.first()
}

/**
 * Thread-safe persistent store remembering the last-used season per TV series (`tmdbId -> seasonNumber`).
 * Persisted atomically as compact JSON at `filesDir/startup_snapshots/series_last_season.json`
 * with zero Room schema bump (Room stays v6) and exempt from [StartupSnapshotCache] pruning.
 */
@Singleton
class SeriesSeasonMemoryStore internal constructor(
    private val memoryFile: File,
    private val json: Json,
    private val nowProvider: () -> Long = System::currentTimeMillis,
) {
    @Inject
    constructor(
        @ApplicationContext context: Context,
        json: Json,
    ) : this(
        memoryFile = File(
            File(context.filesDir, StartupSnapshotCache.SNAPSHOTS_DIR_NAME),
            FILE_NAME,
        ),
        json = json,
        nowProvider = System::currentTimeMillis,
    )

    private val lock = Any()
    private var loaded: Boolean = false
    private val entries = LinkedHashMap<Long, SeriesSeasonMemoryEntry>()

    fun getLastSeason(tmdbId: Long): Int? = synchronized(lock) {
        if (tmdbId <= 0L) return@synchronized null
        ensureLoadedLocked()
        entries[tmdbId]?.seasonNumber?.takeIf { it > 0 }
    }

    fun recordSeason(
        tmdbId: Long,
        seasonNumber: Int,
    ) {
        if (tmdbId <= 0L || seasonNumber <= 0) return
        synchronized(lock) {
            ensureLoadedLocked()
            entries[tmdbId] = SeriesSeasonMemoryEntry(
                seasonNumber = seasonNumber,
                updatedAtEpochMs = nowProvider(),
            )
            trimToCapLocked()
            persistLocked()
        }
    }

    fun clear(tmdbId: Long) {
        if (tmdbId <= 0L) return
        synchronized(lock) {
            ensureLoadedLocked()
            val removed = entries.remove(tmdbId)
            if (removed != null) {
                persistLocked()
            }
        }
    }

    internal fun entryCount(): Int = synchronized(lock) {
        ensureLoadedLocked()
        entries.size
    }

    private fun ensureLoadedLocked() {
        if (loaded) return
        loaded = true
        entries.clear()
        if (!memoryFile.exists() || !memoryFile.isFile) return
        try {
            val raw = memoryFile.readText(Charsets.UTF_8)
            if (raw.isBlank()) {
                runCatching { memoryFile.delete() }
                return
            }
            val payload = json.decodeFromString(SeriesSeasonMemoryPayload.serializer(), raw)
            if (payload.version != SeriesSeasonMemoryPayload.STORE_VERSION) {
                runCatching { memoryFile.delete() }
                return
            }
            payload.entries.entries
                .mapNotNull { (key, value) ->
                    val id = key.toLongOrNull()?.takeIf { it > 0L } ?: return@mapNotNull null
                    if (value.seasonNumber <= 0) return@mapNotNull null
                    id to value
                }
                .sortedByDescending { it.second.updatedAtEpochMs }
                .take(MAX_ENTRIES)
                .forEach { (id, entry) ->
                    entries[id] = entry
                }
        } catch (_: Throwable) {
            entries.clear()
            runCatching { memoryFile.delete() }
        }
    }

    private fun trimToCapLocked() {
        if (entries.size <= MAX_ENTRIES) return
        val kept = entries.entries
            .sortedByDescending { it.value.updatedAtEpochMs }
            .take(MAX_ENTRIES)
        entries.clear()
        kept.forEach { (id, entry) -> entries[id] = entry }
    }

    private fun persistLocked() {
        var tempFile: File? = null
        try {
            val parent = memoryFile.parentFile
            if (parent != null && !parent.exists() && !parent.mkdirs()) {
                return
            }
            val serialized = LinkedHashMap<String, SeriesSeasonMemoryEntry>(entries.size)
            entries.forEach { (id, entry) ->
                if (entry.seasonNumber > 0) {
                    serialized[id.toString()] = entry
                }
            }
            val encoded = json.encodeToString(
                SeriesSeasonMemoryPayload.serializer(),
                SeriesSeasonMemoryPayload(entries = serialized),
            )
            tempFile = File(parent ?: memoryFile.absoluteFile.parentFile, "$KEY_SERIES_LAST_SEASON.${UUID.randomUUID()}.tmp")
            tempFile.writeText(encoded, Charsets.UTF_8)
            moveAtomically(source = tempFile, target = memoryFile)
            tempFile = null
        } catch (_: Throwable) {
            runCatching { tempFile?.delete() }
        }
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

    companion object {
        const val KEY_SERIES_LAST_SEASON = StartupSnapshotCache.KEY_SERIES_LAST_SEASON
        const val FILE_NAME = "$KEY_SERIES_LAST_SEASON.json"
        const val MAX_ENTRIES = 500
    }
}
