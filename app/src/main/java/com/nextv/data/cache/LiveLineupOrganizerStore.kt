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
data class CustomLiveGroup(
    val id: String,
    val name: String,
    val channelIds: List<Long> = emptyList(),
)

@Serializable
data class LiveLineupOrganizerState(
    val version: Int = STORE_VERSION,
    val customGroups: List<CustomLiveGroup> = emptyList(),
    val groupOrder: List<String> = emptyList(),
) {
    companion object {
        const val STORE_VERSION = 1
    }
}

@Serializable
data class LiveLineupExportPayload(
    val version: Int = LINEUP_EXPORT_VERSION,
    val exportedAtEpochMs: Long = 0L,
    val hiddenCategoryIds: List<Long> = emptyList(),
    val hiddenCategoryNames: List<String> = emptyList(),
    val pinnedCategories: List<String> = emptyList(),
    val groupOrder: List<String> = emptyList(),
    val customGroups: List<CustomLiveGroup> = emptyList(),
    val favoriteChannelIds: List<Long> = emptyList(),
) {
    companion object {
        const val LINEUP_EXPORT_VERSION = 1
    }
}

/**
 * Thread-safe persistent sidecar storing user-curated Live TV custom personal groups and
 * custom group display ordering (`groupOrder`) without bumping Room schema v6.
 *
 * Persisted atomically under `filesDir/startup_snapshots/live_lineup_organizer.json` and
 * registered as exempt from [StartupSnapshotCache] retention pruning.
 */
@Singleton
class LiveLineupOrganizerStore internal constructor(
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
    private var current: LiveLineupOrganizerState = LiveLineupOrganizerState()
    private val _state = MutableStateFlow(LiveLineupOrganizerState())
    val state: StateFlow<LiveLineupOrganizerState> = _state.asStateFlow()

    init {
        synchronized(lock) {
            ensureLoadedLocked()
            _state.value = current
        }
    }

    fun currentState(): LiveLineupOrganizerState = synchronized(lock) {
        ensureLoadedLocked()
        current
    }

    fun getCustomGroup(groupId: String): CustomLiveGroup? = synchronized(lock) {
        ensureLoadedLocked()
        val cleanId = groupId.trim()
        if (cleanId.isEmpty()) return@synchronized null
        current.customGroups.firstOrNull { it.id == cleanId }
    }

    fun createCustomGroup(
        name: String,
        channelIds: List<Long> = emptyList(),
    ): CustomLiveGroup? {
        val cleanName = name.trim()
        if (cleanName.isEmpty()) return null
        val sanitizedChannels = sanitizeChannelIds(channelIds)
        return synchronized(lock) {
            ensureLoadedLocked()
            val newId = "cg_${UUID.randomUUID().toString().replace("-", "").take(8)}"
            val created = CustomLiveGroup(
                id = newId,
                name = cleanName,
                channelIds = sanitizedChannels,
            )
            val nextGroups = current.customGroups + created
            updateAndPersistLocked(current.copy(customGroups = nextGroups))
            created
        }
    }

    fun renameCustomGroup(
        groupId: String,
        newName: String,
    ): CustomLiveGroup? {
        val cleanId = groupId.trim()
        val cleanName = newName.trim()
        if (cleanId.isEmpty() || cleanName.isEmpty()) return null
        return synchronized(lock) {
            ensureLoadedLocked()
            var updated: CustomLiveGroup? = null
            val nextGroups = current.customGroups.map { group ->
                if (group.id == cleanId) {
                    group.copy(name = cleanName).also { updated = it }
                } else {
                    group
                }
            }
            if (updated != null) {
                updateAndPersistLocked(current.copy(customGroups = nextGroups))
            }
            updated
        }
    }

    fun deleteCustomGroup(groupId: String): Boolean {
        val cleanId = groupId.trim()
        if (cleanId.isEmpty()) return false
        return synchronized(lock) {
            ensureLoadedLocked()
            val nextGroups = current.customGroups.filterNot { it.id == cleanId }
            if (nextGroups.size == current.customGroups.size) return@synchronized false
            val removedKey = customGroupKey(cleanId)
            val nextOrder = current.groupOrder.filterNot { it == removedKey }
            updateAndPersistLocked(
                current.copy(
                    customGroups = nextGroups,
                    groupOrder = nextOrder,
                ),
            )
            true
        }
    }

    fun setCustomGroupChannels(
        groupId: String,
        channelIds: List<Long>,
    ): CustomLiveGroup? {
        val cleanId = groupId.trim()
        if (cleanId.isEmpty()) return null
        val sanitized = sanitizeChannelIds(channelIds)
        return synchronized(lock) {
            ensureLoadedLocked()
            var updated: CustomLiveGroup? = null
            val nextGroups = current.customGroups.map { group ->
                if (group.id == cleanId) {
                    group.copy(channelIds = sanitized).also { updated = it }
                } else {
                    group
                }
            }
            if (updated != null) {
                updateAndPersistLocked(current.copy(customGroups = nextGroups))
            }
            updated
        }
    }

    fun addChannelToCustomGroup(
        groupId: String,
        channelId: Long,
    ): CustomLiveGroup? {
        if (channelId <= 0L) return getCustomGroup(groupId)
        val cleanId = groupId.trim()
        if (cleanId.isEmpty()) return null
        return synchronized(lock) {
            ensureLoadedLocked()
            var updated: CustomLiveGroup? = null
            var changed = false
            val nextGroups = current.customGroups.map { group ->
                if (group.id == cleanId) {
                    val nextIds = if (channelId in group.channelIds) {
                        group.channelIds
                    } else {
                        changed = true
                        group.channelIds + channelId
                    }
                    group.copy(channelIds = nextIds).also { updated = it }
                } else {
                    group
                }
            }
            if (changed) {
                updateAndPersistLocked(current.copy(customGroups = nextGroups))
            }
            updated
        }
    }

    fun removeChannelFromCustomGroup(
        groupId: String,
        channelId: Long,
    ): CustomLiveGroup? {
        val cleanId = groupId.trim()
        if (cleanId.isEmpty()) return null
        return synchronized(lock) {
            ensureLoadedLocked()
            var updated: CustomLiveGroup? = null
            var changed = false
            val nextGroups = current.customGroups.map { group ->
                if (group.id == cleanId) {
                    val nextIds = group.channelIds.filterNot { it == channelId }
                    if (nextIds.size != group.channelIds.size) {
                        changed = true
                    }
                    group.copy(channelIds = nextIds).also { updated = it }
                } else {
                    group
                }
            }
            if (changed) {
                updateAndPersistLocked(current.copy(customGroups = nextGroups))
            }
            updated
        }
    }

    fun setGroupOrder(orderedKeys: List<String>) {
        val sanitized = sanitizeGroupOrder(orderedKeys)
        synchronized(lock) {
            ensureLoadedLocked()
            updateAndPersistLocked(current.copy(groupOrder = sanitized))
        }
    }

    fun moveGroupInOrder(
        key: String,
        direction: Int,
        allKeysInView: List<String>,
    ): List<String> {
        val cleanKey = key.trim()
        if (cleanKey.isEmpty() || direction == 0) return currentState().groupOrder
        return synchronized(lock) {
            ensureLoadedLocked()
            val merged = LinkedHashSet<String>()
            current.groupOrder.forEach { k ->
                val trimmed = k.trim()
                if (trimmed.isNotEmpty()) merged.add(trimmed)
            }
            allKeysInView.forEach { k ->
                val trimmed = k.trim()
                if (trimmed.isNotEmpty()) merged.add(trimmed)
            }
            val list = merged.toMutableList()
            val currentIdx = list.indexOf(cleanKey)
            if (currentIdx < 0) return@synchronized current.groupOrder
            val targetIdx = (currentIdx + if (direction > 0) 1 else -1).coerceIn(0, list.lastIndex)
            if (targetIdx != currentIdx) {
                val moved = list.removeAt(currentIdx)
                list.add(targetIdx, moved)
                updateAndPersistLocked(current.copy(groupOrder = list))
            }
            current.groupOrder
        }
    }

    fun replaceAll(
        customGroups: List<CustomLiveGroup>,
        groupOrder: List<String>,
    ) {
        val seenIds = HashSet<String>()
        val sanitizedGroups = customGroups.mapNotNull { group ->
            val id = group.id.trim().ifEmpty { "cg_${UUID.randomUUID().toString().replace("-", "").take(8)}" }
            val name = group.name.trim()
            if (name.isEmpty() || !seenIds.add(id)) return@mapNotNull null
            CustomLiveGroup(
                id = id,
                name = name,
                channelIds = sanitizeChannelIds(group.channelIds),
            )
        }
        val sanitizedOrder = sanitizeGroupOrder(groupOrder)
        synchronized(lock) {
            ensureLoadedLocked()
            updateAndPersistLocked(
                LiveLineupOrganizerState(
                    version = LiveLineupOrganizerState.STORE_VERSION,
                    customGroups = sanitizedGroups,
                    groupOrder = sanitizedOrder,
                ),
            )
        }
    }

    fun encodeLineupExport(payload: LiveLineupExportPayload): String {
        val normalized = payload.copy(
            version = LiveLineupExportPayload.LINEUP_EXPORT_VERSION,
            hiddenCategoryIds = payload.hiddenCategoryIds.filter { it > 0L }.distinct(),
            hiddenCategoryNames = payload.hiddenCategoryNames.map { it.trim() }.filter { it.isNotEmpty() }.distinctBy { it.lowercase() },
            pinnedCategories = payload.pinnedCategories.map { it.trim() }.filter { it.isNotEmpty() }.distinctBy { it.lowercase() },
            groupOrder = sanitizeGroupOrder(payload.groupOrder),
            customGroups = payload.customGroups.mapNotNull { g ->
                val id = g.id.trim()
                val name = g.name.trim()
                if (id.isEmpty() || name.isEmpty()) null else CustomLiveGroup(id, name, sanitizeChannelIds(g.channelIds))
            }.distinctBy { it.id },
            favoriteChannelIds = sanitizeChannelIds(payload.favoriteChannelIds),
        )
        return json.encodeToString(LiveLineupExportPayload.serializer(), normalized)
    }

    fun decodeLineupExport(rawJson: String): LiveLineupExportPayload {
        val trimmed = rawJson.trim()
        if (trimmed.isEmpty()) {
            throw IllegalArgumentException("Lineup JSON file is empty.")
        }
        val decoded = try {
            json.decodeFromString(LiveLineupExportPayload.serializer(), trimmed)
        } catch (t: Throwable) {
            throw IllegalArgumentException("Invalid lineup JSON format: ${t.message ?: "parse error"}")
        }
        if (decoded.version != LiveLineupExportPayload.LINEUP_EXPORT_VERSION) {
            throw IllegalArgumentException("Unsupported lineup backup version: ${decoded.version}")
        }
        return decoded
    }

    private fun updateAndPersistLocked(next: LiveLineupOrganizerState) {
        current = next
        persistLocked(next)
        _state.value = next
    }

    private fun sanitizeChannelIds(channelIds: List<Long>): List<Long> =
        channelIds.filter { it > 0L }.distinct()

    private fun sanitizeGroupOrder(orderedKeys: List<String>): List<String> =
        orderedKeys.map { it.trim() }.filter { it.isNotEmpty() }.distinct()

    private fun ensureLoadedLocked() {
        if (loaded) return
        loaded = true
        current = LiveLineupOrganizerState()
        if (!storeFile.exists() || !storeFile.isFile) return
        try {
            val raw = storeFile.readText(Charsets.UTF_8)
            if (raw.isBlank()) {
                runCatching { storeFile.delete() }
                return
            }
            val parsed = json.decodeFromString(LiveLineupOrganizerState.serializer(), raw)
            if (parsed.version != LiveLineupOrganizerState.STORE_VERSION) {
                runCatching { storeFile.delete() }
                return
            }
            val seenIds = HashSet<String>()
            val cleanGroups = parsed.customGroups.mapNotNull { group ->
                val id = group.id.trim()
                val name = group.name.trim()
                if (id.isEmpty() || name.isEmpty() || !seenIds.add(id)) return@mapNotNull null
                CustomLiveGroup(
                    id = id,
                    name = name,
                    channelIds = sanitizeChannelIds(group.channelIds),
                )
            }
            current = LiveLineupOrganizerState(
                version = LiveLineupOrganizerState.STORE_VERSION,
                customGroups = cleanGroups,
                groupOrder = sanitizeGroupOrder(parsed.groupOrder),
            )
        } catch (_: Throwable) {
            current = LiveLineupOrganizerState()
            runCatching { storeFile.delete() }
        }
    }

    private fun persistLocked(snapshot: LiveLineupOrganizerState) {
        var tempFile: File? = null
        try {
            val parent = storeFile.parentFile
            if (parent != null && !parent.exists() && !parent.mkdirs()) {
                return
            }
            val encoded = json.encodeToString(LiveLineupOrganizerState.serializer(), snapshot)
            tempFile = File(
                parent ?: storeFile.absoluteFile.parentFile,
                "$KEY_LIVE_LINEUP_ORGANIZER.${UUID.randomUUID()}.tmp",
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
        const val KEY_LIVE_LINEUP_ORGANIZER = StartupSnapshotCache.KEY_LIVE_LINEUP_ORGANIZER
        const val FILE_NAME = "$KEY_LIVE_LINEUP_ORGANIZER.json"
        private const val CUSTOM_PREFIX = "custom:"
        private const val CATEGORY_PREFIX = "cat:"

        fun customGroupKey(groupId: String): String = "$CUSTOM_PREFIX${groupId.trim()}"

        fun categoryGroupKey(categoryId: Long): String = "$CATEGORY_PREFIX$categoryId"

        /**
         * Deterministic negative synthetic ID strictly `<= -1000L` so custom groups never collide
         * with `ALL_CATEGORY_ID (-1L)`, `FAVORITES_CATEGORY_ID (-2L)`, `RECENT_CATEGORY_ID (-3L)`,
         * or positive Room category IDs.
         */
        fun syntheticCategoryIdForCustomGroup(groupId: String): Long {
            val hash = groupId.trim().hashCode().toLong() and 0x7fffffffL
            return -(1_000L + (hash % 1_000_000_000L))
        }
    }
}
