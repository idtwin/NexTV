package com.nextv.feature.epg

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import com.nextv.core.crypto.VaultRepository
import com.nextv.data.cache.WarmTabStateStore
import com.nextv.data.db.dao.CategoryDao
import com.nextv.data.db.dao.ChannelDao
import com.nextv.data.db.dao.EpgProgramDao
import com.nextv.data.db.dao.IptvSourceDao
import com.nextv.data.db.entity.CategoryEntity
import com.nextv.data.db.entity.ChannelEntity
import com.nextv.data.db.entity.IptvSourceEntity
import com.nextv.data.iptv.ActiveIptvFilter
import com.nextv.data.iptv.EpgQueryHelper
import com.nextv.data.iptv.EpgXmltvChannelIndex
import com.nextv.data.iptv.IptvSyncManager
import com.nextv.data.iptv.XmltvChannelEntry
import com.nextv.feature.livetv.LiveTvCategoryItem
import com.nextv.feature.livetv.LiveTvFilterEngine
import com.nextv.feature.livetv.LiveTvFilterState
import com.nextv.feature.livetv.LiveTvProfileOption
import com.nextv.feature.livetv.LiveTvSortOption
import com.nextv.feature.livetv.LiveTvUiState
import com.nextv.player.LivePiPController
import com.nextv.player.LivePiPState
import com.nextv.player.PlaybackRequest
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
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

private data class EpgInteractiveFilter(
    val categoryId: Long = LiveTvUiState.ALL_CATEGORY_ID,
    val searchQuery: String = "",
    val favoritesOnly: Boolean = false,
    val hasLiveEpgOnly: Boolean = false,
    val sortOption: LiveTvSortOption = LiveTvSortOption.CHANNEL_NUMBER,
)

private data class EpgSnapshot(
    val sources: List<IptvSourceEntity> = emptyList(),
    val categories: List<CategoryEntity> = emptyList(),
    val channels: List<ChannelEntity> = emptyList(),
    val activeTitlesByChannelId: Map<Long, String> = emptyMap(),
    val pinnedCategories: List<String> = emptyList(),
)

data class EpgUiState(
    val timeline: EpgTimelineWindow = EpgGridBuilder.buildTimelineWindow(System.currentTimeMillis()),
    val rows: List<EpgChannelRow> = emptyList(),
    val totalUnfilteredChannelCount: Int = 0,
    val focusedChannel: ChannelEntity? = null,
    val focusedCell: EpgProgramCell? = null,
    val anchorEpochMs: Long = timeline.nowMs,
    val futureNotice: EpgFutureNotice? = null,
    val searchQuery: String = "",
    val filterState: LiveTvFilterState = LiveTvFilterState(),
    val profileOptions: List<LiveTvProfileOption> = listOf(LiveTvProfileOption.ALL_ENABLED),
)

@UnstableApi
@HiltViewModel
class EpgViewModel internal constructor(
    private val channelDao: ChannelDao,
    private val epgProgramDao: EpgProgramDao,
    private val epgQueryHelper: EpgQueryHelper,
    private val nowProvider: () -> Long,
    categoryDao: CategoryDao? = null,
    iptvSourceDao: IptvSourceDao? = null,
    private val vaultRepository: VaultRepository? = null,
    private val livePiPController: LivePiPController? = null,
    private val epgChannelIndex: EpgXmltvChannelIndex = EpgXmltvChannelIndex(),
    private val iptvSyncManager: IptvSyncManager? = null,
    private val warmTabStateStore: WarmTabStateStore? = null,
) : ViewModel() {

    @Inject
    constructor(
        channelDao: ChannelDao,
        categoryDao: CategoryDao,
        iptvSourceDao: IptvSourceDao,
        vaultRepository: VaultRepository,
        epgProgramDao: EpgProgramDao,
        epgQueryHelper: EpgQueryHelper,
        livePiPController: LivePiPController,
        epgChannelIndex: EpgXmltvChannelIndex,
        iptvSyncManager: IptvSyncManager,
        warmTabStateStore: WarmTabStateStore,
    ) : this(
        channelDao = channelDao,
        epgProgramDao = epgProgramDao,
        epgQueryHelper = epgQueryHelper,
        nowProvider = System::currentTimeMillis,
        categoryDao = categoryDao,
        iptvSourceDao = iptvSourceDao,
        vaultRepository = vaultRepository,
        livePiPController = livePiPController,
        epgChannelIndex = epgChannelIndex,
        iptvSyncManager = iptvSyncManager,
        warmTabStateStore = warmTabStateStore,
    )

    init {
        iptvSyncManager?.let { syncMgr ->
            viewModelScope.launch(Dispatchers.IO) {
                syncMgr.syncIfStale()
            }
        }
    }

    private val emptyPiPState = MutableStateFlow(LivePiPState()).asStateFlow()
    private val emptyPiPPlayer = MutableStateFlow<ExoPlayer?>(null).asStateFlow()

    val livePiPState: StateFlow<LivePiPState> = livePiPController?.state ?: emptyPiPState
    val livePiPPlayer: StateFlow<ExoPlayer?> = livePiPController?.activePlayer ?: emptyPiPPlayer

    fun prepareFullscreenExpansion(request: PlaybackRequest.LiveChannel): PlaybackRequest.LiveChannel =
        livePiPController?.prepareFullscreenExpansion(request) ?: request

    fun swapPipChannel(request: PlaybackRequest.LiveChannel) {
        livePiPController?.swapChannelInPiP(request)
    }

    fun stopPip() {
        livePiPController?.stopAndRelease()
    }

    private val focusState = MutableStateFlow(EpgFocusState())
    private val interactiveFilter = MutableStateFlow(EpgInteractiveFilter())
    private val profileOverride = MutableStateFlow<String?>(null)
    private var hasLocalProfileOverride = false

    @Volatile
    private var latestSnapshot = EpgSnapshot()

    private val scopeFilterFlow = combine(
        iptvSourceDao?.getAll() ?: flowOf(emptyList()),
        categoryDao?.getAll() ?: flowOf(emptyList()),
        vaultRepository?.secrets?.map { it.activeIptvProfileId }?.distinctUntilChanged() ?: flowOf(null),
        profileOverride,
        vaultRepository?.playbackPrefs?.map { it.pinnedLiveCategories }?.distinctUntilChanged() ?: flowOf(emptyList()),
    ) { sources, categories, vaultProfileId, overrideProfileId, pinnedCategories ->
        EpgScopeData(
            sources = sources,
            categories = categories,
            activeProfileId = if (hasLocalProfileOverride) overrideProfileId else vaultProfileId,
            pinnedCategories = pinnedCategories,
        )
    }

    private data class EpgScopeData(
        val sources: List<IptvSourceEntity>,
        val categories: List<CategoryEntity>,
        val activeProfileId: String?,
        val pinnedCategories: List<String>,
    )

    @OptIn(ExperimentalCoroutinesApi::class)
    private val scopedChannelsFlow = combine(
        scopeFilterFlow,
        interactiveFilter,
    ) { scopeData, filterInputs ->
        scopeData to filterInputs
    }.flatMapLatest { (scopeData, filterInputs) ->
        val activeScope = ActiveIptvFilter.resolveSqlSourceScope(scopeData.sources, scopeData.activeProfileId)
        val allScope = ActiveIptvFilter.resolveSqlSourceScope(scopeData.sources, null)
        val allEnabledCountFlow = if (allScope.isEmptyMatch) {
            flowOf(0)
        } else {
            channelDao.observeVisibleChannelCount(allScope.useSourceFilter, allScope.sourceIds)
        }
        val channelsFlow = if (activeScope.isEmptyMatch) {
            flowOf(emptyList())
        } else {
            val cleanQuery = filterInputs.searchQuery.trim()
            val catId = filterInputs.categoryId.takeIf { it > 0L }
            when {
                cleanQuery.isNotEmpty() -> channelDao.searchVisibleChannels(
                    useSourceFilter = activeScope.useSourceFilter,
                    sourceIds = activeScope.sourceIds,
                    categoryId = catId,
                    favoritesOnly = if (filterInputs.favoritesOnly || filterInputs.categoryId == LiveTvUiState.FAVORITES_CATEGORY_ID) 1 else 0,
                    query = cleanQuery,
                    limit = MAX_EPG_DISPLAY_CHANNELS,
                )
                filterInputs.favoritesOnly || filterInputs.categoryId == LiveTvUiState.FAVORITES_CATEGORY_ID ->
                    channelDao.observeVisibleFavorites(activeScope.useSourceFilter, activeScope.sourceIds, MAX_EPG_DISPLAY_CHANNELS)
                catId != null ->
                    channelDao.observeVisibleByCategory(catId, activeScope.useSourceFilter, activeScope.sourceIds, MAX_EPG_DISPLAY_CHANNELS)
                else ->
                    channelDao.observeVisibleAllCapped(activeScope.useSourceFilter, activeScope.sourceIds, MAX_EPG_DISPLAY_CHANNELS)
            }
        }
        combine(channelsFlow, allEnabledCountFlow) { rawChannels, allEnabledCount ->
            Triple(rawChannels, allEnabledCount, scopeData to filterInputs)
        }
    }

    // DB/EPG work is completely decoupled from D-pad focusState so moving arrows never re-queries SQLite.
    private val baseUiStateFlow = combine(
        scopedChannelsFlow,
        epgProgramDao.observeCount(),
    ) { (rawChannels, allEnabledCount, scopeAndFilter), _ ->
        val (scopeData, filterInputs) = scopeAndFilter
        val sources = scopeData.sources
        val categories = scopeData.categories
        val activeProfileId = scopeData.activeProfileId
        val pinnedCategories = scopeData.pinnedCategories
        val nowMs = nowProvider()
        val timeline = EpgGridBuilder.buildTimelineWindow(nowMs = nowMs)

        val allEpgIds = rawChannels.mapNotNull { it.effectiveEpgChannelId }.distinct()
        val programsByEpgId = if (allEpgIds.isEmpty()) {
            emptyMap()
        } else {
            epgQueryHelper.loadProgramsInWindow(
                epgChannelIds = allEpgIds,
                windowStartEpoch = timeline.windowStartMs,
                windowEndEpoch = timeline.windowEndMs,
            )
        }
        val activeTitlesByChannelId = HashMap<Long, String>(rawChannels.size)
        rawChannels.forEach { channel ->
            val epgId = channel.effectiveEpgChannelId ?: return@forEach
            val active = programsByEpgId[epgId]
                .orEmpty()
                .firstOrNull { nowMs in it.startEpoch until it.endEpoch }
            if (active != null) {
                activeTitlesByChannelId[channel.id] = active.title
            }
        }

        latestSnapshot = EpgSnapshot(
            sources = sources,
            categories = categories,
            channels = rawChannels,
            activeTitlesByChannelId = activeTitlesByChannelId,
            pinnedCategories = pinnedCategories,
        )

        val filterState = LiveTvFilterState(
            profileId = activeProfileId,
            categoryId = filterInputs.categoryId,
            favoritesOnly = filterInputs.favoritesOnly,
            hasLiveEpgOnly = filterInputs.hasLiveEpgOnly,
            sortOption = filterInputs.sortOption,
        )
        val filterResult = LiveTvFilterEngine.filterAndSort(
            sources = sources,
            categories = categories,
            channels = rawChannels,
            activeProgramTitlesByChannelId = activeTitlesByChannelId,
            filter = filterState,
            searchQuery = filterInputs.searchQuery,
            pinnedCategories = pinnedCategories,
        )
        val channels = filterResult.matchingChannels.map { it.channel }.distinctBy { it.id }
        val profileOptions = LiveTvFilterEngine.buildProfileOptions(sources)

        val rows = if (channels.isEmpty()) {
            emptyList()
        } else {
            withContext(Dispatchers.Default) {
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
        }

        EpgUiState(
            timeline = timeline,
            rows = rows,
            totalUnfilteredChannelCount = allEnabledCount,
            anchorEpochMs = nowMs,
            searchQuery = filterInputs.searchQuery,
            filterState = filterState.copy(categoryId = filterResult.resolvedCategoryId),
            profileOptions = profileOptions,
        )
    }.flowOn(Dispatchers.Default)

    val uiState: StateFlow<EpgUiState> = combine(
        baseUiStateFlow,
        focusState,
    ) { base, currentFocus ->
        val anchorEpochMs = currentFocus.anchorEpochMs ?: base.anchorEpochMs
        val activeRow = base.rows.firstOrNull { it.channel.id == currentFocus.focusedChannelId }
            ?: base.rows.firstOrNull()
        val activeCell = activeRow?.let { row ->
            row.cells.firstOrNull { it.cellKey == currentFocus.focusedCellKey }
                ?: row.cells.getOrNull(EpgGridBuilder.findBestCellIndexForAnchor(row.cells, anchorEpochMs))
        }
        base.copy(
            focusedChannel = activeRow?.channel,
            focusedCell = activeCell,
            anchorEpochMs = anchorEpochMs,
            futureNotice = currentFocus.futureNotice,
        )
    }
        .onEach { state ->
            warmTabStateStore?.saveEpgUiState(state)
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = warmTabStateStore?.getEpgUiState() ?: EpgUiState(),
        )

    fun updateSearchQuery(query: String) {
        interactiveFilter.value = interactiveFilter.value.copy(searchQuery = query)
    }

    fun clearSearchQuery() {
        interactiveFilter.value = interactiveFilter.value.copy(searchQuery = "")
    }

    fun applyFilter(filter: LiveTvFilterState) {
        hasLocalProfileOverride = true
        profileOverride.value = filter.profileId
        interactiveFilter.value = interactiveFilter.value.copy(
            categoryId = filter.categoryId,
            favoritesOnly = filter.favoritesOnly,
            hasLiveEpgOnly = filter.hasLiveEpgOnly,
            sortOption = filter.sortOption,
        )
        vaultRepository?.let { repo ->
            viewModelScope.launch {
                repo.setActiveIptvProfile(filter.profileId)
                hasLocalProfileOverride = false
            }
        }
    }

    fun resetFilters() {
        clearSearchQuery()
        applyFilter(LiveTvFilterState())
    }

    fun getCategoriesForProfile(profileId: String?): List<LiveTvCategoryItem> {
        val snap = latestSnapshot
        return LiveTvFilterEngine.buildCategoriesForProfile(
            sources = snap.sources,
            categories = snap.categories,
            channels = snap.channels,
            profileId = profileId,
            pinnedCategories = snap.pinnedCategories,
        )
    }

    fun countMatchingChannels(draft: LiveTvFilterState): Int {
        val snap = latestSnapshot
        return LiveTvFilterEngine.filterAndSort(
            sources = snap.sources,
            categories = snap.categories,
            channels = snap.channels,
            activeProgramTitlesByChannelId = snap.activeTitlesByChannelId,
            filter = draft,
            searchQuery = interactiveFilter.value.searchQuery,
        ).matchingChannels.size
    }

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

    fun toggleFavorite(channelId: Long, isCurrentlyFavorite: Boolean) {
        viewModelScope.launch {
            channelDao.setFavorite(channelId = channelId, isFavorite = !isCurrentlyFavorite)
        }
    }

    fun hideChannel(channelId: Long) {
        viewModelScope.launch {
            if (livePiPController?.state?.value?.channelId == channelId) {
                livePiPController.stopAndRelease()
            }
            channelDao.setHidden(channelId = channelId, isHidden = true)
        }
    }

    fun assignCustomEpgChannelId(channelId: Long, xmltvChannelId: String?) {
        val clean = xmltvChannelId?.trim()?.takeIf { it.isNotEmpty() }
        viewModelScope.launch {
            channelDao.updateCustomEpgChannelId(channelId = channelId, customEpgChannelId = clean)
            val syncMgr = iptvSyncManager
            if (clean != null && syncMgr != null && epgProgramDao.countForChannel(clean) == 0) {
                val sourceId = channelDao.getById(channelId)?.sourceId
                if (sourceId != null) {
                    syncMgr.syncSource(sourceId)
                } else {
                    syncMgr.syncAllEnabledProfiles()
                }
            }
        }
    }

    suspend fun loadAssignableEpgChannels(channelNameHint: String): List<XmltvChannelEntry> =
        withContext(Dispatchers.IO) {
            val dbIds = runCatching { epgProgramDao.getDistinctChannelIds() }.getOrDefault(emptyList())
            epgChannelIndex.search(
                query = "",
                fallbackChannelIds = dbIds,
                channelNameHint = channelNameHint,
                limit = 200,
            )
        }

    private companion object {
        const val MAX_EPG_DISPLAY_CHANNELS = 200
    }
}
