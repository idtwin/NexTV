package com.nextv.data.iptv

import android.content.Context
import com.nextv.data.cache.StartupSnapshotCache
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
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
data class ChannelHealthRecord(
    val channelId: Long,
    val consecutiveFailures: Int = 0,
    val lastFailureEpochMs: Long = 0L,
    val lastErrorReason: String? = null,
) {
    val isFlaggedDead: Boolean
        get() = consecutiveFailures >= ChannelHealthTracker.DEAD_CHANNEL_FAILURE_THRESHOLD
}

@Serializable
private data class ChannelHealthStorePayload(
    val version: Int = STORE_VERSION,
    val entries: Map<String, ChannelHealthRecord> = emptyMap(),
) {
    companion object {
        const val STORE_VERSION = 1
    }
}

enum class LiveErrorPrimaryAction {
    BACK,
    RETRY,
    HIDE_CHANNEL,
}

data class LiveErrorOverlayModel(
    val headline: String,
    val message: String,
    val secondaryDetail: String? = null,
    val showHideChannel: Boolean = false,
    val primaryAction: LiveErrorPrimaryAction = LiveErrorPrimaryAction.RETRY,
)

/**
 * Pure-Kotlin filter distinguishing genuine live stream failures (HTTP/network/timeout/parsing)
 * from normal cancellations, rapid zapping switches, or lifecycle stops.
 */
fun isGenuineLiveStreamFailure(error: Throwable?): Boolean {
    if (error == null) return false
    var cursor: Throwable? = error
    var depth = 0
    while (cursor != null && depth < 10) {
        if (cursor is CancellationException) return false
        cursor = cursor.cause
        depth++
    }
    return true
}

/**
 * Pure-Kotlin model for the player error overlay copy and primary focus target.
 * When a live channel fails `>= 2` consecutive times, `Hide Channel` becomes the calm primary action.
 */
fun buildLiveErrorOverlayModel(
    isLive: Boolean,
    canHideChannel: Boolean,
    canRetry: Boolean,
    rawErrorMessage: String,
    consecutiveFailures: Int,
): LiveErrorOverlayModel {
    val cleanError = rawErrorMessage.trim()
    val isRepeatedFailure = isLive &&
        canHideChannel &&
        consecutiveFailures >= ChannelHealthTracker.DEAD_CHANNEL_FAILURE_THRESHOLD
    return if (isRepeatedFailure) {
        LiveErrorOverlayModel(
            headline = "Channel Unavailable",
            message = "Failed to load $consecutiveFailures times in a row — hide this channel from your guide?",
            secondaryDetail = cleanError.takeIf { it.isNotEmpty() },
            showHideChannel = true,
            primaryAction = LiveErrorPrimaryAction.HIDE_CHANNEL,
        )
    } else {
        LiveErrorOverlayModel(
            headline = "Playback Error",
            message = cleanError.ifEmpty { "Unable to play this stream." },
            secondaryDetail = null,
            showHideChannel = isLive && canHideChannel,
            primaryAction = if (canRetry) LiveErrorPrimaryAction.RETRY else LiveErrorPrimaryAction.BACK,
        )
    }
}

/**
 * Thread-safe passive dead-channel tracker persisted atomically as compact JSON at
 * `filesDir/startup_snapshots/channel_health.json` with zero Room schema bump (Room stays v6).
 */
@Singleton
class ChannelHealthTracker internal constructor(
    private val healthFile: File,
    private val json: Json,
    private val nowProvider: () -> Long = System::currentTimeMillis,
) {
    @Inject
    constructor(
        @ApplicationContext context: Context,
        json: Json,
    ) : this(
        healthFile = File(
            File(context.filesDir, StartupSnapshotCache.SNAPSHOTS_DIR_NAME),
            FILE_NAME,
        ),
        json = json,
        nowProvider = System::currentTimeMillis,
    )

    private val lock = Any()
    private var loaded: Boolean = false
    private val records = LinkedHashMap<Long, ChannelHealthRecord>()

    fun getRecord(channelId: Long): ChannelHealthRecord? = synchronized(lock) {
        ensureLoadedLocked()
        records[channelId]
    }

    fun consecutiveFailures(channelId: Long): Int = synchronized(lock) {
        ensureLoadedLocked()
        records[channelId]?.consecutiveFailures ?: 0
    }

    fun isFlaggedDead(channelId: Long): Boolean =
        consecutiveFailures(channelId) >= DEAD_CHANNEL_FAILURE_THRESHOLD

    fun recordFailure(
        channelId: Long,
        errorReason: String? = null,
    ): ChannelHealthRecord = synchronized(lock) {
        ensureLoadedLocked()
        val previous = records[channelId]
        val nextCount = ((previous?.consecutiveFailures ?: 0) + 1).coerceAtLeast(1)
        val cleanReason = errorReason?.trim()?.take(MAX_REASON_LENGTH)?.takeIf { it.isNotEmpty() }
        val updated = ChannelHealthRecord(
            channelId = channelId,
            consecutiveFailures = nextCount,
            lastFailureEpochMs = nowProvider(),
            lastErrorReason = cleanReason,
        )
        records[channelId] = updated
        trimToCapLocked()
        persistLocked()
        updated
    }

    fun recordSuccess(channelId: Long) {
        synchronized(lock) {
            ensureLoadedLocked()
            val removed = records.remove(channelId)
            if (removed != null) {
                persistLocked()
            }
        }
    }

    fun clearChannel(channelId: Long) {
        recordSuccess(channelId)
    }

    private fun ensureLoadedLocked() {
        if (loaded) return
        loaded = true
        records.clear()
        if (!healthFile.exists() || !healthFile.isFile) return
        try {
            val raw = healthFile.readText(Charsets.UTF_8)
            if (raw.isBlank()) {
                runCatching { healthFile.delete() }
                return
            }
            val payload = json.decodeFromString(ChannelHealthStorePayload.serializer(), raw)
            if (payload.version != ChannelHealthStorePayload.STORE_VERSION) {
                runCatching { healthFile.delete() }
                return
            }
            payload.entries.values
                .filter { it.consecutiveFailures > 0 }
                .sortedByDescending { it.lastFailureEpochMs }
                .take(MAX_TRACKED_CHANNELS)
                .forEach { entry ->
                    records[entry.channelId] = entry
                }
        } catch (_: Throwable) {
            records.clear()
            runCatching { healthFile.delete() }
        }
    }

    private fun trimToCapLocked() {
        if (records.size <= MAX_TRACKED_CHANNELS) return
        val kept = records.values
            .sortedByDescending { it.lastFailureEpochMs }
            .take(MAX_TRACKED_CHANNELS)
        records.clear()
        kept.forEach { records[it.channelId] = it }
    }

    private fun persistLocked() {
        var tempFile: File? = null
        try {
            val parent = healthFile.parentFile
            if (parent != null && !parent.exists() && !parent.mkdirs()) {
                return
            }
            val serializedEntries = LinkedHashMap<String, ChannelHealthRecord>(records.size)
            records.values
                .filter { it.consecutiveFailures > 0 }
                .forEach { rec ->
                    serializedEntries[rec.channelId.toString()] = rec
                }
            val encoded = json.encodeToString(
                ChannelHealthStorePayload.serializer(),
                ChannelHealthStorePayload(entries = serializedEntries),
            )
            tempFile = File(parent ?: healthFile.absoluteFile.parentFile, "$KEY_CHANNEL_HEALTH.${UUID.randomUUID()}.tmp")
            tempFile.writeText(encoded, Charsets.UTF_8)
            moveAtomically(source = tempFile, target = healthFile)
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
        const val KEY_CHANNEL_HEALTH = StartupSnapshotCache.KEY_CHANNEL_HEALTH
        const val FILE_NAME = "$KEY_CHANNEL_HEALTH.json"
        const val DEAD_CHANNEL_FAILURE_THRESHOLD = 2
        const val MAX_TRACKED_CHANNELS = 1_000
        private const val MAX_REASON_LENGTH = 160
    }
}
