package com.nextv.player

import com.nextv.data.cache.LiveLineupOrganizerStore
import com.nextv.feature.livetv.LiveTvUiState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import javax.inject.Inject
import javax.inject.Singleton

enum class LiveSessionUpdateSource {
    NONE,
    GUIDE,
    FULLSCREEN_PLAYER,
}

data class ActiveLiveSessionState(
    val activeGroupId: Long? = null,
    val activeCustomGroupId: String? = null,
    val activeChannelId: Long? = null,
    val lastUpdatedSource: LiveSessionUpdateSource = LiveSessionUpdateSource.NONE,
    val sequence: Long = 0L,
)

/**
 * Single-source-of-truth session state keeping the active Live TV group and channel
 * synchronized between the Live TV Guide and the fullscreen player drawer/surfing controls.
 */
@Singleton
class ActiveLiveSessionStore @Inject constructor() {
    private val _state = MutableStateFlow(ActiveLiveSessionState())
    val state: StateFlow<ActiveLiveSessionState> = _state.asStateFlow()

    fun updateActiveGroup(
        groupId: Long,
        customGroupId: String? = null,
        source: LiveSessionUpdateSource,
    ) {
        val cleanCustomId = customGroupId?.trim()?.takeIf { it.isNotEmpty() }
        _state.update { current ->
            if (current.activeGroupId == groupId &&
                current.activeCustomGroupId == cleanCustomId &&
                current.lastUpdatedSource == source
            ) {
                current
            } else {
                current.copy(
                    activeGroupId = groupId,
                    activeCustomGroupId = cleanCustomId,
                    lastUpdatedSource = source,
                    sequence = current.sequence + 1L,
                )
            }
        }
    }

    fun updateActiveChannel(
        groupId: Long?,
        customGroupId: String? = null,
        channelId: Long,
        source: LiveSessionUpdateSource,
    ) {
        if (channelId <= 0L) return
        val cleanCustomId = customGroupId?.trim()?.takeIf { it.isNotEmpty() }
        _state.update { current ->
            val resolvedGroupId = groupId ?: current.activeGroupId
            val resolvedCustomId = if (groupId != null) cleanCustomId else current.activeCustomGroupId
            if (current.activeGroupId == resolvedGroupId &&
                current.activeCustomGroupId == resolvedCustomId &&
                current.activeChannelId == channelId &&
                current.lastUpdatedSource == source
            ) {
                current
            } else {
                current.copy(
                    activeGroupId = resolvedGroupId,
                    activeCustomGroupId = resolvedCustomId,
                    activeChannelId = channelId,
                    lastUpdatedSource = source,
                    sequence = current.sequence + 1L,
                )
            }
        }
    }

    companion object {
        const val DRAWER_KEY_FAVORITES = "favorites"
        const val DRAWER_KEY_RECENT = "recent"
        const val DRAWER_KEY_ALL = "all"
        private const val DRAWER_KEY_CUSTOM_PREFIX = "custom:"
        private const val DRAWER_KEY_CATEGORY_PREFIX = "cat:"

        fun drawerKeyToGroup(groupKey: String): Pair<Long, String?> {
            val clean = groupKey.trim()
            return when {
                clean == DRAWER_KEY_FAVORITES -> LiveTvUiState.FAVORITES_CATEGORY_ID to null
                clean == DRAWER_KEY_RECENT -> LiveTvUiState.RECENT_CATEGORY_ID to null
                clean == DRAWER_KEY_ALL -> LiveTvUiState.ALL_CATEGORY_ID to null
                clean.startsWith(DRAWER_KEY_CUSTOM_PREFIX) -> {
                    val customId = clean.removePrefix(DRAWER_KEY_CUSTOM_PREFIX).trim()
                    if (customId.isEmpty()) {
                        LiveTvUiState.ALL_CATEGORY_ID to null
                    } else {
                        LiveLineupOrganizerStore.syntheticCategoryIdForCustomGroup(customId) to customId
                    }
                }
                clean.startsWith(DRAWER_KEY_CATEGORY_PREFIX) -> {
                    val catId = clean.removePrefix(DRAWER_KEY_CATEGORY_PREFIX).toLongOrNull()
                    if (catId != null && catId > 0L) {
                        catId to null
                    } else {
                        LiveTvUiState.ALL_CATEGORY_ID to null
                    }
                }
                else -> LiveTvUiState.ALL_CATEGORY_ID to null
            }
        }

        fun groupToDrawerKey(
            groupId: Long?,
            customGroupId: String?,
        ): String {
            val cleanCustomId = customGroupId?.trim()?.takeIf { it.isNotEmpty() }
            return when {
                cleanCustomId != null -> LiveLineupOrganizerStore.customGroupKey(cleanCustomId)
                groupId == LiveTvUiState.FAVORITES_CATEGORY_ID -> DRAWER_KEY_FAVORITES
                groupId == LiveTvUiState.RECENT_CATEGORY_ID -> DRAWER_KEY_RECENT
                groupId != null && groupId > 0L -> LiveLineupOrganizerStore.categoryGroupKey(groupId)
                else -> DRAWER_KEY_ALL
            }
        }
    }
}
