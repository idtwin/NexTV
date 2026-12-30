package com.nextv.data.cache

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

@Serializable
private data class RecentLiveChannelsPayload(
    val version: Int = STORE_VERSION,
    val recentIds: List<Long> = emptyList(),
    val previousChannelId: Long? = null,
) {
    companion object {
        const val STORE_VERSION = 1
    }
}

/**
 * Thread-safe persistent sidecar storing up to [MAX_RECENT_CHANNELS] most-recently-tuned Live TV
 * channel IDs (most recent first, deduplicated) plus the immediately preceding channel ID for
 * instant `Right`-key Last-Channel Bounce.
 *
 * Persisted atomically under `filesDir/startup_snapshots/recent_live_channels.json` with zero
 * Room schema bump (Room stays v6) and exempt from [StartupSnapshotCache] pruning.
 */
@Singleton
class RecentLiveChannelsStore internal constructor(
    private val storeFile: File,
    private val json: Json,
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
    )

    private val lock = Any()
    private var loaded: Boolean = false
    private val recentIds = ArrayList<Long>(MAX_RECENT_CHANNELS)
    private var previousChannelId: Long? = null
    private val _recentChannelIdsFlow = MutableStateFlow<List<Long>>(emptyList())
    val recentChannelIdsFlow: StateFlow<List<Long>> = _recentChannelIdsFlow.asStateFlow()

    init {
        synchronized(lock) {
            ensureLoadedLocked()
            _recentChannelIdsFlow.value = recentIds.toList()
        }
    }

    fun recentChannelIds(): List<Long> = synchronized(lock) {
        ensureLoadedLocked()
        recentIds.toList()
    }

    fun getPreviousChannelId(currentChannelId: Long?): Long? = synchronized(lock) {
        ensureLoadedLocked()
        val stored = previousChannelId?.takeIf { it > 0L && it != currentChannelId }
        if (stored != null) return@synchronized stored
        recentIds.firstOrNull { it != currentChannelId }
    }

    fun recordTuned(channelId: Long) {
        if (channelId <= 0L) return
        synchronized(lock) {
            ensureLoadedLocked()
            val head = recentIds.firstOrNull()
            if (head == channelId) {
                // Idempotent for Mini PiP -> Fullscreen handoff or retry; keep previousChannelId intact.
                return@synchronized
            }
            if (head != null && head > 0L) {
                previousChannelId = head
            }
            recentIds.remove(channelId)
            recentIds.add(0, channelId)
            while (recentIds.size > MAX_RECENT_CHANNELS) {
                recentIds.removeAt(recentIds.lastIndex)
            }
            persistLocked()
            _recentChannelIdsFlow.value = recentIds.toList()
        }
    }

    fun removeChannel(channelId: Long) {
        if (channelId <= 0L) return
        synchronized(lock) {
            ensureLoadedLocked()
            val removedFromRecent = recentIds.remove(channelId)
            val removedFromPrev = if (previousChannelId == channelId) {
                previousChannelId = recentIds.getOrNull(1)
                true
            } else {
                false
            }
            if (removedFromRecent || removedFromPrev) {
                persistLocked()
                _recentChannelIdsFlow.value = recentIds.toList()
            }
        }
    }

    private fun ensureLoadedLocked() {
        if (loaded) return
        loaded = true
        recentIds.clear()
        previousChannelId = null
        if (!storeFile.exists() || !storeFile.isFile) return
        try {
            val raw = storeFile.readText(Charsets.UTF_8)
            if (raw.isBlank()) {
                runCatching { storeFile.delete() }
                return
            }
            val payload = json.decodeFromString(RecentLiveChannelsPayload.serializer(), raw)
            if (payload.version != RecentLiveChannelsPayload.STORE_VERSION) {
                runCatching { storeFile.delete() }
                return
            }
            payload.recentIds
                .asSequence()
                .filter { it > 0L }
                .distinct()
                .take(MAX_RECENT_CHANNELS)
                .forEach { recentIds.add(it) }
            val loadedPrev = payload.previousChannelId?.takeIf { it > 0L && it != recentIds.firstOrNull() }
            previousChannelId = loadedPrev
        } catch (_: Throwable) {
            recentIds.clear()
            previousChannelId = null
            runCatching { storeFile.delete() }
        }
    }

    private fun persistLocked() {
        var tempFile: File? = null
        try {
            val parent = storeFile.parentFile
            if (parent != null && !parent.exists() && !parent.mkdirs()) {
                return
            }
            val encoded = json.encodeToString(
                RecentLiveChannelsPayload.serializer(),
                RecentLiveChannelsPayload(
                    recentIds = recentIds.toList(),
                    previousChannelId = previousChannelId?.takeIf { it > 0L },
                ),
            )
            tempFile = File(
                parent ?: storeFile.absoluteFile.parentFile,
                "$KEY_RECENT_LIVE_CHANNELS.${UUID.randomUUID()}.tmp",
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
        const val KEY_RECENT_LIVE_CHANNELS = StartupSnapshotCache.KEY_RECENT_LIVE_CHANNELS
        const val FILE_NAME = "$KEY_RECENT_LIVE_CHANNELS.json"
        const val MAX_RECENT_CHANNELS = 15
    }
}
