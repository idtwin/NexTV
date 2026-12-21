package com.nextv.feature.epg

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nextv.core.crypto.VaultRepository
import com.nextv.data.db.dao.CategoryDao
import com.nextv.data.db.dao.ChannelDao
import com.nextv.data.db.dao.EpgProgramDao
import com.nextv.data.db.dao.IptvSourceDao
import com.nextv.data.db.entity.ChannelEntity
import com.nextv.data.iptv.ActiveIptvFilter
import com.nextv.data.iptv.EpgQueryHelper
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.withContext
import javax.inject.Inject

data class EpgChannelRow(
    val channel: ChannelEntity,
    val cells: List<EpgProgramCell>,
)

data class EpgFutureNotice(
    val channelName: String,
    val programTitle: String,
    val timeRange: String,
)

private data class EpgFocusState(
    val focusedChannelId: Long? = null,
    val focusedCellKey: String? = null,
    val anchorEpochMs: Long? = null,
    val futureNotice: EpgFutureNotice? = null,
)

data class EpgUiState(
    val timeline: EpgTimelineWindow = EpgGridBuilder.buildTimelineWindow(System.currentTimeMillis()),
    val rows: List<EpgChannelRow> = emptyList(),
    val focusedChannel: ChannelEntity? = null,
    val focusedCell: EpgProgramCell? = null,
    val anchorEpochMs: Long = timeline.nowMs,
    val futureNotice: EpgFutureNotice? = null,
)

@HiltViewModel
class EpgViewModel internal constructor(
    channelDao: ChannelDao,
    epgProgramDao: EpgProgramDao,
    private val epgQueryHelper: EpgQueryHelper,
    private val nowProvider: () -> Long,
    categoryDao: CategoryDao? = null,
    iptvSourceDao: IptvSourceDao? = null,
    vaultRepository: VaultRepository? = null,
) : ViewModel() {

    @Inject
    constructor(
        channelDao: ChannelDao,
        categoryDao: CategoryDao,
        iptvSourceDao: IptvSourceDao,
        vaultRepository: VaultRepository,
        epgProgramDao: EpgProgramDao,
        epgQueryHelper: EpgQueryHelper,
    ) : this(
        channelDao = channelDao,
        epgProgramDao = epgProgramDao,
        epgQueryHelper = epgQueryHelper,
        nowProvider = System::currentTimeMillis,
        categoryDao = categoryDao,
        iptvSourceDao = iptvSourceDao,
        vaultRepository = vaultRepository,
    )

    private val focusState = MutableStateFlow(EpgFocusState())

    private val scopeFilterFlow = combine(
        iptvSourceDao?.getAll() ?: flowOf(emptyList()),
        categoryDao?.getAll() ?: flowOf(emptyList()),
        vaultRepository?.secrets?.map { it.activeIptvProfileId }?.distinctUntilChanged() ?: flowOf(null),
    ) { sources, categories, activeProfileId ->
        Triple(sources, categories, activeProfileId)
    }

    val uiState: StateFlow<EpgUiState> = combine(
        channelDao.getAll(),
        epgProgramDao.observeCount(),
        focusState,
        scopeFilterFlow,
    ) { rawChannels, _, currentFocus, (sources, categories, activeProfileId) ->
        val channels = ActiveIptvFilter.filter(
            sources = sources,
            categories = categories,
            channels = rawChannels,
            activeProfileId = activeProfileId,
        ).channels
        val nowMs = nowProvider()
        val timeline = EpgGridBuilder.buildTimelineWindow(nowMs = nowMs)
        val anchorEpochMs = currentFocus.anchorEpochMs ?: nowMs

        if (channels.isEmpty()) {
            return@combine EpgUiState(
                timeline = timeline,
                rows = emptyList(),
                anchorEpochMs = anchorEpochMs,
                futureNotice = currentFocus.futureNotice,
            )
        }

        val epgIds = channels.mapNotNull { it.effectiveEpgChannelId }
        val programsByEpgId = if (epgIds.isEmpty()) {
            emptyMap()
        } else {
            epgQueryHelper.loadProgramsInWindow(
                epgChannelIds = epgIds,
                windowStartEpoch = timeline.windowStartMs,
                windowEndEpoch = timeline.windowEndMs,
            )
        }

        val rows = withContext(Dispatchers.Default) {
            channels.map { channel ->
                val programs = channel.effectiveEpgChannelId?.let { programsByEpgId[it].orEmpty() }.orEmpty()
                EpgChannelRow(
                    channel = channel,
                    cells = EpgGridBuilder.buildRowCells(
                        channelId = channel.id,
                        programs = programs,
                        window = timeline,
                    ),
                )
            }
        }

        val activeRow = rows.firstOrNull { it.channel.id == currentFocus.focusedChannelId }
            ?: rows.firstOrNull()
        val activeCell = activeRow?.let { row ->
            row.cells.firstOrNull { it.cellKey == currentFocus.focusedCellKey }
                ?: row.cells.getOrNull(EpgGridBuilder.findBestCellIndexForAnchor(row.cells, anchorEpochMs))
        }

        EpgUiState(
            timeline = timeline,
            rows = rows,
            focusedChannel = activeRow?.channel,
            focusedCell = activeCell,
            anchorEpochMs = anchorEpochMs,
            futureNotice = currentFocus.futureNotice,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = EpgUiState(),
    )

    fun onCellFocused(
        channel: ChannelEntity,
        cell: EpgProgramCell,
        preserveAnchor: Boolean,
    ) {
        val current = focusState.value
        val nextAnchor = if (preserveAnchor && current.anchorEpochMs != null) {
            current.anchorEpochMs
        } else {
            cell.visibleStartMs + ((cell.visibleEndMs - cell.visibleStartMs) / 2L)
        }
        focusState.value = current.copy(
            focusedChannelId = channel.id,
            focusedCellKey = cell.cellKey,
            anchorEpochMs = nextAnchor,
            futureNotice = null,
        )
    }

    fun onFutureProgramSelected(
        channel: ChannelEntity,
        cell: EpgProgramCell,
    ) {
        focusState.value = focusState.value.copy(
            futureNotice = EpgFutureNotice(
                channelName = channel.effectiveName,
                programTitle = cell.title,
                timeRange = EpgQueryHelper.formatClockRange(cell.startEpoch, cell.endEpoch),
            ),
        )
    }

    fun dismissFutureNotice() {
        focusState.value = focusState.value.copy(futureNotice = null)
    }
}
