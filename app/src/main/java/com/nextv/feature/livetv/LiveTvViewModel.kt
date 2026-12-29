package com.nextv.feature.livetv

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
import com.nextv.data.db.entity.EpgProgramEntity
import com.nextv.data.db.entity.IptvSourceEntity
import com.nextv.data.iptv.ActiveIptvFilter
import com.nextv.data.iptv.EpgQueryHelper
import com.nextv.data.iptv.EpgXmltvChannelIndex
import com.nextv.data.iptv.IptvSyncManager
import com.nextv.data.iptv.XmltvChannelEntry
import com.nextv.feature.epg.EpgGridBuilder
import com.nextv.player.LivePiPController
import com.nextv.player.LivePiPState
import com.nextv.player.PlaybackRequest
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

data class LiveTvCategoryItem(
    val id: Long,
    val name: String,
    val channelCount: Int,
    val isPinned: Boolean = false,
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

data class LiveTvCategoryPosition(
    val lastFocusedChannelId: Long? = null,
    val firstVisibleItemIndex: Int = 0,
    val firstVisibleItemScrollOffset: Int = 0,
)

data class LiveTvPersistedBrowseState(
    val selectedCategoryId: Long = LiveTvUiState.ALL_CATEGORY_ID,
    val lastFocusedChannelId: Long? = null,
    val categoryPositions: Map<Long, LiveTvCategoryPosition> = emptyMap(),
)

/**
 * Pure-Kotlin policy for the collapsible Live TV Categories menu.
 * Categories stay hidden by default to give the Mini PiP and channel list full horizontal width.
 */
object LiveTvCategoriesPolicy {
    const val DEFAULT_CATEGORIES_OPEN: Boolean = false

    fun formatCategoriesPillLabel(
        selectedCategoryId: Long,
        selectedCategoryName: String?,
    ): String {
        if (selectedCategoryId == LiveTvUiState.ALL_CATEGORY_ID) return "Categories"
        val clean = selectedCategoryName?.trim().orEmpty()
        return clean.ifEmpty { "Categories" }
    }
}

/**
 * Deterministic focus restoration target for `LiveTvScreen`:
 * prioritizes the active Mini PiP channel (if visible in the active category), then the
 * category's last focused channel, then the global last focused channel, and finally the
 * first visible channel row — never falling back to the categories column while channels exist.
 */
object LiveTvReturnFocusPolicy {
    fun resolveChannelId(
        visibleChannels: List<LiveTvChannelRowUi>,
        activePipChannelId: Long?,
        categoryLastChannelId: Long?,
        globalLastChannelId: Long?,
    ): Long? {
        if (visibleChannels.isEmpty()) return null
        val visibleIds = visibleChannels.mapTo(HashSet(visibleChannels.size)) { it.channel.id }
        return when {
            activePipChannelId != null && activePipChannelId in visibleIds -> activePipChannelId
            categoryLastChannelId != null && categoryLastChannelId in visibleIds -> categoryLastChannelId
            globalLastChannelId != null && globalLastChannelId in visibleIds -> globalLastChannelId
            else -> visibleChannels.first().channel.id
        }
    }
}

data class LiveTvUiState(
    val totalChannelCount: Int = 0,
    val totalUnfilteredChannelCount: Int = 0,
    val categories: List<LiveTvCategoryItem> = emptyList(),
    val selectedCategoryId: Long = ALL_CATEGORY_ID,
    val channels: List<LiveTvChannelRowUi> = emptyList(),
    val searchQuery: String = "",
    val filterState: LiveTvFilterState = LiveTvFilterState(),
    val profileOptions: List<LiveTvProfileOption> = listOf(LiveTvProfileOption.ALL_ENABLED),
    val lastFocusedChannelId: Long? = null,
    val categoryPositions: Map<Long, LiveTvCategoryPosition> = emptyMap(),
) {
    companion object {
        const val ALL_CATEGORY_ID = -1L
        const val FAVORITES_CATEGORY_ID = -2L
    }
}

private data class LiveTvSnapshot(
    val sources: List<IptvSourceEntity> = emptyList(),
    val categories: List<CategoryEntity> = emptyList(),
    val channels: List<ChannelEntity> = emptyList(),
    val activeProgramsByChannelId: Map<Long, EpgProgramEntity> = emptyMap(),
    val pinnedCategories: List<String> = emptyList(),
)

private data class LiveTvInteractiveFilter(
    val categoryId: Long = LiveTvUiState.ALL_CATEGORY_ID,
    val searchQuery: String = "",
    val favoritesOnly: Boolean = false,
    val hasLiveEpgOnly: Boolean = false,
    val sortOption: LiveTvSortOption = LiveTvSortOption.CHANNEL_NUMBER,
)

@UnstableApi
@HiltViewModel
class LiveTvViewModel internal constructor(
    private val channelDao: ChannelDao,
    categoryDao: CategoryDao,
    private val epgProgramDao: EpgProgramDao,
    private val epgQueryHelper: EpgQueryHelper,
    private val nowProvider: () -> Long,
    iptvSourceDao: IptvSourceDao? = null,
    private val vaultRepository: VaultRepository? = null,
    private val epgChannelIndex: EpgXmltvChannelIndex = EpgXmltvChannelIndex(),
    private val iptvSyncManager: IptvSyncManager? = null,
    private val livePiPController: LivePiPController? = null,
    private val warmTabStateStore: WarmTabStateStore? = null,
) : ViewModel() {

    @Inject
    constructor(
        channelDao: ChannelDao,
        categoryDao: CategoryDao,
        epgProgramDao: EpgProgramDao,
        iptvSourceDao: IptvSourceDao,
        vaultRepository: VaultRepository,
        epgQueryHelper: EpgQueryHelper,
        epgChannelIndex: EpgXmltvChannelIndex,
        iptvSyncManager: IptvSyncManager,
        livePiPController: LivePiPController,
        warmTabStateStore: WarmTabStateStore,
    ) : this(
        channelDao = channelDao,
        categoryDao = categoryDao,
        epgProgramDao = epgProgramDao,
        epgQueryHelper = epgQueryHelper,
        nowProvider = System::currentTimeMillis,
        iptvSourceDao = iptvSourceDao,
        vaultRepository = vaultRepository,
        epgChannelIndex = epgChannelIndex,
        iptvSyncManager = iptvSyncManager,
        livePiPController = livePiPController,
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

    private val initialBrowseState = warmTabStateStore?.getLiveTvBrowseState() ?: LiveTvPersistedBrowseState()
    private val localBrowseMemory = MutableStateFlow(initialBrowseState)
    private val browseMemory: StateFlow<LiveTvPersistedBrowseState> =
        warmTabStateStore?.liveTvBrowseStateFlow ?: localBrowseMemory
    private val interactiveFilter = MutableStateFlow(
        LiveTvInteractiveFilter(categoryId = initialBrowseState.selectedCategoryId),
    )

    private fun updateBrowseMemory(updated: LiveTvPersistedBrowseState) {
        if (warmTabStateStore != null) {
            warmTabStateStore.saveLiveTvBrowseState(updated)
        } else {
            localBrowseMemory.value = updated
        }
    }
    private val profileOverride = MutableStateFlow<String?>(null)
    private var hasLocalProfileOverride = false

    @Volatile
    private var latestSnapshot = LiveTvSnapshot()

    private val profileScopeFlow = combine(
        iptvSourceDao?.getAll() ?: flowOf(emptyList()),
        vaultRepository?.secrets?.map { it.activeIptvProfileId }?.distinctUntilChanged() ?: flowOf(null),
        profileOverride,
        vaultRepository?.playbackPrefs?.map { it.pinnedLiveCategories }?.distinctUntilChanged() ?: flowOf(emptyList()),
    ) { sources, vaultProfileId, overrideProfileId, pinnedCategories ->
        Triple(
            sources,
            if (hasLocalProfileOverride) overrideProfileId else vaultProfileId,
            pinnedCategories,
        )
    }

    private val baseUiStateFlow = combine(
        channelDao.getAll(),
        categoryDao.getAll(),
        epgProgramDao.observeCount(),
        interactiveFilter,
        profileScopeFlow,
    ) { rawChannels, rawCategories, _, filterInputs, (sources, activeProfileId, pinnedCategories) ->
        val allEnabledCount = ActiveIptvFilter.filter(
            sources = sources,
            categories = rawCategories,
            channels = rawChannels,
            activeProfileId = null,
        ).channels.size

        val nowMs = nowProvider()
        val allEpgIds = rawChannels.mapNotNull { it.effectiveEpgChannelId }.distinct()
        val programsByEpgId = if (allEpgIds.isEmpty()) {
            emptyMap()
        } else {
            epgQueryHelper.loadProgramsInWindow(
                epgChannelIds = allEpgIds,
                windowStartEpoch = nowMs - EPG_LOOKUP_PADDING_MS,
                windowEndEpoch = nowMs + EPG_LOOKUP_PADDING_MS,
            )
        }
        val activeProgramsByChannelId = HashMap<Long, EpgProgramEntity>(rawChannels.size)
        val activeTitlesByChannelId = HashMap<Long, String>(rawChannels.size)
        rawChannels.forEach { channel ->
            val epgId = channel.effectiveEpgChannelId ?: return@forEach
            val programs = programsByEpgId[epgId].orEmpty()
            val active = programs.firstOrNull { nowMs in it.startEpoch until it.endEpoch }
            if (active != null) {
                activeProgramsByChannelId[channel.id] = active
                activeTitlesByChannelId[channel.id] = active.title
            }
        }

        latestSnapshot = LiveTvSnapshot(
            sources = sources,
            categories = rawCategories,
            channels = rawChannels,
            activeProgramsByChannelId = activeProgramsByChannelId,
            pinnedCategories = pinnedCategories,
        )

        val filterState = LiveTvFilterState(
            profileId = activeProfileId,
            categoryId = filterInputs.categoryId,
            favoritesOnly = filterInputs.favoritesOnly,
            hasLiveEpgOnly = filterInputs.hasLiveEpgOnly,
            sortOption = filterInputs.sortOption,
        )

        val result = LiveTvFilterEngine.filterAndSort(
            sources = sources,
            categories = rawCategories,
            channels = rawChannels,
            activeProgramTitlesByChannelId = activeTitlesByChannelId,
            filter = filterState,
            searchQuery = filterInputs.searchQuery,
            pinnedCategories = pinnedCategories,
        )

        val orderedIds = result.matchingChannels.map { it.channel.id }
        val categoryScopeId = result.resolvedCategoryId.takeIf { it > 0L }

        val rows = result.matchingChannels.map { item ->
            val channel = item.channel
            val activeProgram = activeProgramsByChannelId[channel.id]
            val progress = activeProgram?.let {
                EpgQueryHelper.computeElapsedProgress(it.startEpoch, it.endEpoch, nowMs)
            } ?: 0f

            LiveTvChannelRowUi(
                channel = channel,
                displayNumber = item.displayNumber,
                currentProgramTitle = activeProgram?.title ?: EpgGridBuilder.NO_GUIDE_TITLE,
                currentProgramTimeRange = activeProgram?.let {
                    EpgQueryHelper.formatClockRange(it.startEpoch, it.endEpoch)
                },
                progressFraction = progress,
                hasGuideData = activeProgram != null,
                playbackRequest = PlaybackRequest.LiveChannel(
                    channelId = channel.id,
                    streamUrl = channel.streamUrl,
                    channelName = channel.effectiveName,
                    logoUrl = channel.logoUrl,
                    currentProgramTitle = activeProgram?.title,
                    categoryId = categoryScopeId,
                    channelIdsOrder = orderedIds,
                ),
            )
        }

        LiveTvUiState(
            totalChannelCount = result.profileChannels.size,
            totalUnfilteredChannelCount = allEnabledCount,
            categories = result.categoryItems,
            selectedCategoryId = result.resolvedCategoryId,
            channels = rows,
            searchQuery = filterInputs.searchQuery,
            filterState = filterState.copy(categoryId = result.resolvedCategoryId),
            profileOptions = LiveTvFilterEngine.buildProfileOptions(sources),
        )
    }.flowOn(Dispatchers.Default)

    val uiState: StateFlow<LiveTvUiState> = combine(
        baseUiStateFlow,
        browseMemory,
    ) { base, memory ->
        base.copy(
            lastFocusedChannelId = memory.lastFocusedChannelId,
            categoryPositions = memory.categoryPositions,
        )
    }.onEach { state ->
        warmTabStateStore?.saveLiveTvUiState(state)
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = (warmTabStateStore?.getLiveTvUiState() ?: LiveTvUiState()).copy(
            selectedCategoryId = initialBrowseState.selectedCategoryId,
            lastFocusedChannelId = initialBrowseState.lastFocusedChannelId,
            categoryPositions = initialBrowseState.categoryPositions,
        ),
    )

    fun selectCategory(categoryId: Long) {
        val currentMemory = browseMemory.value
        val nextLastChannelId = currentMemory.categoryPositions[categoryId]?.lastFocusedChannelId
            ?: currentMemory.lastFocusedChannelId
        val updatedMemory = currentMemory.copy(
            selectedCategoryId = categoryId,
            lastFocusedChannelId = nextLastChannelId,
        )
        updateBrowseMemory(updatedMemory)
        interactiveFilter.value = interactiveFilter.value.copy(categoryId = categoryId)
    }

    fun rememberFocusedChannel(
        categoryId: Long,
        channelId: Long,
        firstVisibleItemIndex: Int = 0,
        firstVisibleItemScrollOffset: Int = 0,
    ) {
        val currentMemory = browseMemory.value
        val existingPos = currentMemory.categoryPositions[categoryId]
        val nextPos = LiveTvCategoryPosition(
            lastFocusedChannelId = channelId,
            firstVisibleItemIndex = firstVisibleItemIndex.coerceAtLeast(0),
            firstVisibleItemScrollOffset = firstVisibleItemScrollOffset.coerceAtLeast(0),
        )
        if (currentMemory.lastFocusedChannelId == channelId && existingPos == nextPos) return
        val updatedMemory = currentMemory.copy(
            lastFocusedChannelId = channelId,
            categoryPositions = currentMemory.categoryPositions + (categoryId to nextPos),
        )
        updateBrowseMemory(updatedMemory)
    }

    fun rememberCategoryScroll(
        categoryId: Long,
        firstVisibleItemIndex: Int,
        firstVisibleItemScrollOffset: Int,
    ) {
        val currentMemory = browseMemory.value
        val existingPos = currentMemory.categoryPositions[categoryId]
        val nextPos = LiveTvCategoryPosition(
            lastFocusedChannelId = existingPos?.lastFocusedChannelId,
            firstVisibleItemIndex = firstVisibleItemIndex.coerceAtLeast(0),
            firstVisibleItemScrollOffset = firstVisibleItemScrollOffset.coerceAtLeast(0),
        )
        if (existingPos == nextPos) return
        val updatedMemory = currentMemory.copy(
            categoryPositions = currentMemory.categoryPositions + (categoryId to nextPos),
        )
        updateBrowseMemory(updatedMemory)
    }

    fun resolveReturnChannelId(
        visibleChannels: List<LiveTvChannelRowUi>,
        activePipChannelId: Long?,
    ): Long? {
        val memory = browseMemory.value
        return LiveTvReturnFocusPolicy.resolveChannelId(
            visibleChannels = visibleChannels,
            activePipChannelId = activePipChannelId,
            categoryLastChannelId = memory.categoryPositions[interactiveFilter.value.categoryId]?.lastFocusedChannelId,
            globalLastChannelId = memory.lastFocusedChannelId,
        )
    }

    fun updateSearchQuery(query: String) {
        interactiveFilter.value = interactiveFilter.value.copy(searchQuery = query)
    }

    fun clearSearchQuery() {
        interactiveFilter.value = interactiveFilter.value.copy(searchQuery = "")
    }

    fun applyFilter(filter: LiveTvFilterState) {
        hasLocalProfileOverride = true
        profileOverride.value = filter.profileId
        val updatedMemory = browseMemory.value.copy(selectedCategoryId = filter.categoryId)
        updateBrowseMemory(updatedMemory)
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

    fun togglePinCategory(categoryName: String) {
        val cleanName = categoryName.trim()
        if (cleanName.isEmpty()) return
        val repo = vaultRepository ?: return
        viewModelScope.launch {
            repo.updatePlaybackPrefs { current ->
                val exists = current.pinnedLiveCategories.any { it.equals(cleanName, ignoreCase = true) }
                val updated = if (exists) {
                    current.pinnedLiveCategories.filterNot { it.equals(cleanName, ignoreCase = true) }
                } else {
                    (current.pinnedLiveCategories + cleanName)
                        .map { it.trim() }
                        .filter { it.isNotEmpty() }
                        .distinctBy { it.lowercase() }
                }
                current.copy(pinnedLiveCategories = updated)
            }
        }
    }

    fun countMatchingChannels(draft: LiveTvFilterState): Int {
        val snap = latestSnapshot
        val titles = snap.activeProgramsByChannelId.mapValues { it.value.title }
        return LiveTvFilterEngine.filterAndSort(
            sources = snap.sources,
            categories = snap.categories,
            channels = snap.channels,
            activeProgramTitlesByChannelId = titles,
            filter = draft,
            searchQuery = interactiveFilter.value.searchQuery,
        ).matchingChannels.size
    }

    fun toggleFavorite(channelId: Long, isCurrentlyFavorite: Boolean) {
        viewModelScope.launch {
            channelDao.setFavorite(channelId = channelId, isFavorite = !isCurrentlyFavorite)
        }
    }

    fun hideChannel(
        channelId: Long,
        preferredNextChannelId: Long? = null,
    ) {
        if (warmTabStateStore != null) {
            warmTabStateStore.updateLiveTvFocusAfterChannelHidden(
                hiddenChannelId = channelId,
                nextChannelId = preferredNextChannelId,
            )
        } else {
            val currentMemory = localBrowseMemory.value
            val cleanedPositions = currentMemory.categoryPositions.mapValues { (_, pos) ->
                if (pos.lastFocusedChannelId == channelId) {
                    pos.copy(lastFocusedChannelId = preferredNextChannelId)
                } else {
                    pos
                }
            }
            localBrowseMemory.value = currentMemory.copy(
                lastFocusedChannelId = if (currentMemory.lastFocusedChannelId == channelId) {
                    preferredNextChannelId
                } else {
                    currentMemory.lastFocusedChannelId
                },
                categoryPositions = cleanedPositions,
            )
        }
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
        const val EPG_LOOKUP_PADDING_MS = 60L * 60L * 1_000L
    }
}
