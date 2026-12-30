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

/**
 * Per-channel Live TV resize override (`FIT` = `RESIZE_MODE_FIT` / `ContentScale.Fit`,
 * `FILL` = `RESIZE_MODE_ZOOM` / `ContentScale.Crop`).
 */
@Serializable
enum class ChannelAspectMode {
    FIT,
    FILL,
}

@Serializable
data class ChannelAspectRatioEntry(
    val mode: ChannelAspectMode,
    val updatedAtEpochMs: Long = 0L,
)

@Serializable
private data class ChannelAspectRatioPayload(
    val version: Int = STORE_VERSION,
    val entries: Map<String, ChannelAspectRatioEntry> = emptyMap(),
) {
    companion object {
        const val STORE_VERSION = 1
    }
}

/**
 * Thread-safe persistent sidecar remembering per-channel Live TV aspect ratio overrides (`FIT` vs `FILL`).
 * Persisted atomically at `filesDir/startup_snapshots/channel_aspect_ratios.json` with zero Room
 * schema bump (Room stays v6), capped at [MAX_ENTRIES], and exempt from [StartupSnapshotCache] pruning.
 */
@Singleton
class ChannelAspectRatioStore internal constructor(
    private val storeFile: File,
    private val json: Json,
    private val nowProvider: () -> Long = System::currentTimeMillis,
) {
    @Inject
    constructor(
        @ApplicationContext context: Context,
        json: Json,
    ) : this(
        storeFile = File(
            File(context.filesDir, StartupSnapshotCache.SNAPSHOTS_DIR_NAME),
            FILE_NAME,
        ),
        json = json,
        nowProvider = System::currentTimeMillis,
    )

    private val lock = Any()
    private var loaded: Boolean = false
    private val entries = LinkedHashMap<Long, ChannelAspectRatioEntry>()

    fun getMode(channelId: Long): ChannelAspectMode? = synchronized(lock) {
        if (channelId <= 0L) return@synchronized null
        ensureLoadedLocked()
        entries[channelId]?.mode
    }

    fun setMode(
        channelId: Long,
        mode: ChannelAspectMode,
    ) {
        if (channelId <= 0L) return
        synchronized(lock) {
            ensureLoadedLocked()
            entries[channelId] = ChannelAspectRatioEntry(
                mode = mode,
                updatedAtEpochMs = nowProvider(),
            )
            trimToCapLocked()
            persistLocked()
        }
    }

    fun clear(channelId: Long) {
        if (channelId <= 0L) return
        synchronized(lock) {
            ensureLoadedLocked()
            if (entries.remove(channelId) != null) {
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
        if (!storeFile.exists() || !storeFile.isFile) return
        try {
            val raw = storeFile.readText(Charsets.UTF_8)
            if (raw.isBlank()) {
                runCatching { storeFile.delete() }
                return
            }
            val payload = json.decodeFromString(ChannelAspectRatioPayload.serializer(), raw)
            if (payload.version != ChannelAspectRatioPayload.STORE_VERSION) {
                runCatching { storeFile.delete() }
                return
            }
            payload.entries.entries
                .mapNotNull { (key, value) ->
                    val id = key.toLongOrNull()?.takeIf { it > 0L } ?: return@mapNotNull null
                    id to value
                }
                .sortedByDescending { it.second.updatedAtEpochMs }
                .take(MAX_ENTRIES)
                .forEach { (id, entry) ->
                    entries[id] = entry
                }
        } catch (_: Throwable) {
            entries.clear()
            runCatching { storeFile.delete() }
        }
    }

    private fun trimToCapLocked() {
        if (entries.size <= MAX_ENTRIES) return
        val kept = entries.entries
            .toList()
            .asReversed()
            .sortedByDescending { it.value.updatedAtEpochMs }
            .take(MAX_ENTRIES)
        entries.clear()
        kept.forEach { (id, entry) -> entries[id] = entry }
    }

    private fun persistLocked() {
        var tempFile: File? = null
        try {
            val parent = storeFile.parentFile
            if (parent != null && !parent.exists() && !parent.mkdirs()) {
                return
            }
            val serialized = LinkedHashMap<String, ChannelAspectRatioEntry>(entries.size)
            entries.forEach { (id, entry) ->
                serialized[id.toString()] = entry
            }
            val encoded = json.encodeToString(
                ChannelAspectRatioPayload.serializer(),
                ChannelAspectRatioPayload(entries = serialized),
            )
            tempFile = File(
                parent ?: storeFile.absoluteFile.parentFile,
                "$KEY_CHANNEL_ASPECT_RATIOS.${UUID.randomUUID()}.tmp",
            )
            tempFile.writeText(encoded, Charsets.UTF_8)
            moveAtomically(source = tempFile, target = storeFile)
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
        const val KEY_CHANNEL_ASPECT_RATIOS = StartupSnapshotCache.KEY_CHANNEL_ASPECT_RATIOS
        const val FILE_NAME = "$KEY_CHANNEL_ASPECT_RATIOS.json"
        const val MAX_ENTRIES = 500
    }
}
