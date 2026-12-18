package com.nextv.feature.livetv

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nextv.data.db.dao.CategoryDao
import com.nextv.data.db.dao.ChannelDao
import com.nextv.data.db.dao.EpgProgramDao
import com.nextv.data.db.entity.ChannelEntity
import com.nextv.data.iptv.EpgQueryHelper
import com.nextv.feature.epg.EpgGridBuilder
import com.nextv.player.PlaybackRequest
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class LiveTvCategoryItem(
    val id: Long,
    val name: String,
    val channelCount: Int,
)

data class LiveTvChannelRowUi(
    val channel: ChannelEntity,
    val displayNumber: Int,
    val currentProgramTitle: String,
    val currentProgramTimeRange: String?,
    val progressFraction: Float,
    val hasGuideData: Boolean,
    val playbackRequest: PlaybackRequest.LiveChannel,
)

data class LiveTvUiState(
    val totalChannelCount: Int = 0,
    val categories: List<LiveTvCategoryItem> = emptyList(),
    val selectedCategoryId: Long = ALL_CATEGORY_ID,
    val channels: List<LiveTvChannelRowUi> = emptyList(),
) {
    companion object {
        const val ALL_CATEGORY_ID = -1L
        const val FAVORITES_CATEGORY_ID = -2L
    }
}

@HiltViewModel
class LiveTvViewModel internal constructor(
    private val channelDao: ChannelDao,
    categoryDao: CategoryDao,
    epgProgramDao: EpgProgramDao,
    private val epgQueryHelper: EpgQueryHelper,
    private val nowProvider: () -> Long,
) : ViewModel() {

    @Inject
    constructor(
        channelDao: ChannelDao,
        categoryDao: CategoryDao,
        epgProgramDao: EpgProgramDao,
        epgQueryHelper: EpgQueryHelper,
    ) : this(
        channelDao = channelDao,
        categoryDao = categoryDao,
        epgProgramDao = epgProgramDao,
        epgQueryHelper = epgQueryHelper,
        nowProvider = System::currentTimeMillis,
    )

    private val selectedCategoryId = MutableStateFlow(LiveTvUiState.ALL_CATEGORY_ID)

    val uiState: StateFlow<LiveTvUiState> = combine(
        channelDao.getAll(),
        categoryDao.getAll(),
        epgProgramDao.observeCount(),
        selectedCategoryId,
    ) { allChannels, dbCategories, _, requestedCategoryId ->
        val countsByCat = allChannels
            .mapNotNull { it.categoryId }
            .groupingBy { it }
            .eachCount()

        val favoritesCount = allChannels.count { it.isFavorite }
        val categoryItems = buildList {
            add(
                LiveTvCategoryItem(
                    id = LiveTvUiState.ALL_CATEGORY_ID,
                    name = "All Channels",
                    channelCount = allChannels.size,
                ),
            )
            add(
                LiveTvCategoryItem(
                    id = LiveTvUiState.FAVORITES_CATEGORY_ID,
                    name = "Favorites",
                    channelCount = favoritesCount,
                ),
            )
            dbCategories.forEach { cat ->
                val count = countsByCat[cat.id] ?: 0
                if (count > 0 || cat.type.equals("LIVE", ignoreCase = true)) {
                    add(
                        LiveTvCategoryItem(
                            id = cat.id,
                            name = cat.name,
                            channelCount = count,
                        ),
                    )
                }
            }
        }

        val validCategoryId = if (categoryItems.any { it.id == requestedCategoryId }) {
            requestedCategoryId
        } else {
            LiveTvUiState.ALL_CATEGORY_ID
        }

        val filteredChannels = when (validCategoryId) {
            LiveTvUiState.ALL_CATEGORY_ID -> allChannels
            LiveTvUiState.FAVORITES_CATEGORY_ID -> allChannels.filter { it.isFavorite }
            else -> allChannels.filter { it.categoryId == validCategoryId }
        }

        val nowMs = nowProvider()
        val epgIds = filteredChannels.mapNotNull { it.epgChannelId?.trim()?.takeIf(String::isNotEmpty) }
        val programsByEpgId = if (epgIds.isEmpty()) {
            emptyMap()
        } else {
            epgQueryHelper.loadProgramsInWindow(
                epgChannelIds = epgIds,
                windowStartEpoch = nowMs - EPG_LOOKUP_PADDING_MS,
                windowEndEpoch = nowMs + EPG_LOOKUP_PADDING_MS,
            )
        }

        val orderedIds = filteredChannels.map { it.id }
        val categoryScopeId = validCategoryId.takeIf { it > 0L }

        val rows = filteredChannels.mapIndexed { index, channel ->
            val programs = channel.epgChannelId?.let { programsByEpgId[it].orEmpty() }.orEmpty()
            val activeProgram = programs.firstOrNull { nowMs in it.startEpoch until it.endEpoch }
            val progress = activeProgram?.let {
                EpgQueryHelper.computeElapsedProgress(it.startEpoch, it.endEpoch, nowMs)
            } ?: 0f

            LiveTvChannelRowUi(
                channel = channel,
                displayNumber = channel.channelNumber ?: (index + 1),
                currentProgramTitle = activeProgram?.title ?: EpgGridBuilder.NO_GUIDE_TITLE,
                currentProgramTimeRange = activeProgram?.let {
                    EpgQueryHelper.formatClockRange(it.startEpoch, it.endEpoch)
                },
                progressFraction = progress,
                hasGuideData = activeProgram != null,
                playbackRequest = PlaybackRequest.LiveChannel(
                    channelId = channel.id,
                    streamUrl = channel.streamUrl,
                    channelName = channel.name,
                    logoUrl = channel.logoUrl,
                    currentProgramTitle = activeProgram?.title,
                    categoryId = categoryScopeId,
                    channelIdsOrder = orderedIds,
                ),
            )
        }

        LiveTvUiState(
            totalChannelCount = allChannels.size,
            categories = categoryItems,
            selectedCategoryId = validCategoryId,
            channels = rows,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = LiveTvUiState(),
    )

    fun selectCategory(categoryId: Long) {
        selectedCategoryId.value = categoryId
    }

    fun toggleFavorite(channelId: Long, isCurrentlyFavorite: Boolean) {
        viewModelScope.launch {
            channelDao.setFavorite(channelId = channelId, isFavorite = !isCurrentlyFavorite)
        }
    }

    private companion object {
        const val EPG_LOOKUP_PADDING_MS = 60L * 60L * 1_000L
    }
}
