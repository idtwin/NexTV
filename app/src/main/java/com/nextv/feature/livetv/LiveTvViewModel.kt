package com.nextv.feature.livetv

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import com.nextv.core.crypto.LiveGuideLayout
import com.nextv.core.crypto.VaultRepository
import com.nextv.data.cache.LiveLineupOrganizerState
import com.nextv.data.cache.LiveLineupOrganizerStore
import com.nextv.data.cache.RecentLiveChannelsStore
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
import com.nextv.data.iptv.ChannelBackupCandidate
import com.nextv.data.iptv.ChannelBackupFinder
import com.nextv.data.iptv.ChannelDisplayFormatter
import com.nextv.data.iptv.EpgQueryHelper
import com.nextv.data.iptv.EpgXmltvChannelIndex
import com.nextv.data.iptv.IptvSyncManager
import com.nextv.data.iptv.IptvSyncProgress
import com.nextv.data.iptv.IptvSyncState
import com.nextv.data.iptv.SqlSourceScope
import com.nextv.data.iptv.XmltvChannelEntry
import com.nextv.feature.epg.EpgGridBuilder
import com.nextv.feature.epg.EpgProgramCell
import com.nextv.feature.epg.EpgTimelineWindow
import com.nextv.player.ActiveLiveSessionState
import com.nextv.player.ActiveLiveSessionStore
import com.nextv.player.LivePiPController
import com.nextv.player.LivePiPState
import com.nextv.player.LiveSessionUpdateSource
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

data class LiveTvCategoryItem(
    val id: Long,
    val name: String,
    val channelCount: Int,
    val isPinned: Boolean = false,
    val isHidden: Boolean = false,
    val sourceId: Long = 0L,
    val isCustomGroup: Boolean = false,
    val customGroupId: String? = null,
)

data class ManageGroupPreviewChannelUi(
    val channelId: Long,
    val displayNumber: Int,
    val displayName: String,
    val qualityBadges: List<String>,
)

data class ManageGroupPreviewState(
    val categoryId: Long? = null,
    val groupName: String = "",
    val totalCount: Int = 0,
    val channels: List<ManageGroupPreviewChannelUi> = emptyList(),
    val isLoading: Boolean = false,
) {
    val overflowCount: Int
        get() = (totalCount - channels.size).coerceAtLeast(0)
}

data class LiveTvChannelRowUi(
    val channel: ChannelEntity,
    val displayNumber: Int,
    val currentProgramTitle: String,
    val currentProgramTimeRange: String?,
    val progressFraction: Float,
    val hasGuideData: Boolean,
    val playbackRequest: PlaybackRequest.LiveChannel,
    val currentProgramDescription: String? = null,
    val nextProgramTitle: String? = null,
    val nextProgramTimeRange: String? = null,
    val timelineCells: List<EpgProgramCell> = emptyList(),
    val currentProgramIconUrl: String? = null,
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
 * TiviMate-style two-step `OK` behavior on Live TV channels:
 * - 1st `OK` previews the channel live inside the top-left 16:9 Mini PiP.
 * - 2nd `OK` on that already-previewing healthy channel expands seamlessly to fullscreen.
 */
enum class LiveTvOkAction {
    PREVIEW_IN_PIP,
    EXPAND_FULLSCREEN,
}

object LiveTvOkActionPolicy {
    fun resolve(
        activePipState: LivePiPState,
        tappedChannelId: Long,
    ): LiveTvOkAction {
        val isPreviewingSameHealthyChannel = activePipState.isEpgPipActive &&
            activePipState.channelId == tappedChannelId &&
            activePipState.errorMessage == null
        return if (isPreviewingSameHealthyChannel) {
            LiveTvOkAction.EXPAND_FULLSCREEN
        } else {
            LiveTvOkAction.PREVIEW_IN_PIP
        }
    }
}

/**
 * Smart landing group selection so huge 10,000+ channel playlists open straight into a crisp,
 * scannable group (`Favorites` when populated, otherwise first pinned/visible group) while
 * small playlists (`<= 250`) keep the intuitive `All Channels` default.
 */
object LiveTvDefaultCategoryPolicy {
    const val LARGE_PLAYLIST_THRESHOLD: Int = 250

    fun resolveInitialCategoryId(
        rememberedCategoryId: Long?,
        totalVisibleChannels: Int,
        favoriteCount: Int,
        categories: List<LiveTvCategoryItem>,
    ): Long {
        if (rememberedCategoryId != null && categories.any { it.id == rememberedCategoryId }) {
            return rememberedCategoryId
        }
        if (totalVisibleChannels > LARGE_PLAYLIST_THRESHOLD) {
            if (favoriteCount > 0) return LiveTvUiState.FAVORITES_CATEGORY_ID
            val firstReal = categories.firstOrNull { it.id > 0L && it.channelCount > 0 }
                ?: categories.firstOrNull { it.id > 0L }
            if (firstReal != null) return firstReal.id
        }
        return LiveTvUiState.ALL_CATEGORY_ID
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
    val timelineWindow: EpgTimelineWindow = EpgGridBuilder.buildTimelineWindow(
        nowMs = System.currentTimeMillis(),
        lookbackMs = 0L,
        lookaheadMs = LiveTvViewModel.INLINE_TIMELINE_LOOKAHEAD_MS,
        dpPerMinute = LiveTvViewModel.INLINE_TIMELINE_DP_PER_MINUTE,
    ),
    val isChannelListTruncated: Boolean = false,
    val manageableCategories: List<LiveTvCategoryItem> = emptyList(),
    val hiddenCategoryCount: Int = 0,
    val alphaJumpLetter: String? = null,
    val sqlAlphaBuckets: List<String> = emptyList(),
    val guideLayout: LiveGuideLayout = LiveGuideLayout.TIMELINE,
) {
    companion object {
        const val ALL_CATEGORY_ID = -1L
        const val FAVORITES_CATEGORY_ID = -2L
        const val RECENT_CATEGORY_ID = -3L
    }
}

internal fun windowChannelIdsAround(
    orderedIds: List<Long>,
    centerIndex: Int,
    maxWindow: Int = 120,
): List<Long> {
    if (maxWindow <= 0 || orderedIds.isEmpty()) return emptyList()
    if (orderedIds.size <= maxWindow) return orderedIds
    val safeCenter = centerIndex.coerceIn(0, orderedIds.lastIndex)
    val start = (safeCenter - (maxWindow / 2)).coerceIn(0, orderedIds.size - maxWindow)
    return orderedIds.subList(start, start + maxWindow).toList()
}

private data class LiveTvMetaSnapshot(
    val sources: List<IptvSourceEntity> = emptyList(),
    val rawCategories: List<CategoryEntity> = emptyList(),
    val activeProfileId: String? = null,
    val pinnedCategories: List<String> = emptyList(),
    val sqlScope: SqlSourceScope = SqlSourceScope.UNSCOPED,
    val profileChannelCount: Int = 0,
    val allEnabledChannelCount: Int = 0,
    val favoriteCount: Int = 0,
    val categoryChannelCounts: Map<Long, Int> = emptyMap(),
    val recentChannels: List<ChannelEntity> = emptyList(),
    val customGroupChannelsBySyntheticId: Map<Long, List<ChannelEntity>> = emptyMap(),
    val customGroupIdBySyntheticId: Map<Long, String> = emptyMap(),
    val visibleCategories: List<LiveTvCategoryItem> = emptyList(),
    val manageableCategories: List<LiveTvCategoryItem> = emptyList(),
    val hiddenCategoryCount: Int = 0,
)

private data class LiveTvInteractiveFilter(
    val categoryId: Long = LiveTvUiState.ALL_CATEGORY_ID,
    val searchQuery: String = "",
    val favoritesOnly: Boolean = false,
    val hasLiveEpgOnly: Boolean = false,
    val sortOption: LiveTvSortOption = LiveTvSortOption.CHANNEL_NUMBER,
    val alphaJumpLetter: String? = null,
)

private data class HydratedChannelEpg(
    val epgChannelId: String?,
    val activeProgram: EpgProgramEntity?,
    val nextProgram: EpgProgramEntity?,
    val timelineCells: List<EpgProgramCell>,
    val hydratedAtWindowStartMs: Long,
)

private data class ChannelQueryKey(
    val sqlScope: SqlSourceScope,
    val resolvedCategoryId: Long,
    val cleanQuery: String,
    val alphaLetter: String?,
    val effectiveFavoritesOnly: Boolean,
    val categoryScopeId: Long?,
    val cap: Int,
    val isRecentGroup: Boolean,
    val isCustomGroup: Boolean,
    val needSqlAlphaBuckets: Boolean,
    val inlineChannels: List<ChannelEntity>?,
)

private data class ChannelQueryOutput(
    val key: ChannelQueryKey,
    val rawChannels: List<ChannelEntity>,
    val sqlAlphaBuckets: List<String>,
)

private data class ScopedChannelsBundle(
    val meta: LiveTvMetaSnapshot,
    val filterInputs: LiveTvInteractiveFilter,
    val resolvedCategoryId: Long,
    val rawChannels: List<ChannelEntity>,
    val numberedChannels: List<NumberedChannelItem>,
    val isTruncated: Boolean,
    val sqlAlphaBuckets: List<String> = emptyList(),
)

private data class HydratedBaseResult(
    val bundle: ScopedChannelsBundle,
    val timeline: EpgTimelineWindow,
    val hydratedByChannelId: Map<Long, HydratedChannelEpg>,
)

@UnstableApi
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class LiveTvViewModel internal constructor(
    private val channelDao: ChannelDao,
    private val categoryDao: CategoryDao,
    private val epgProgramDao: EpgProgramDao,
    private val epgQueryHelper: EpgQueryHelper,
    private val nowProvider: () -> Long,
    iptvSourceDao: IptvSourceDao? = null,
    private val vaultRepository: VaultRepository? = null,
    private val epgChannelIndex: EpgXmltvChannelIndex = EpgXmltvChannelIndex(),
    private val iptvSyncManager: IptvSyncManager? = null,
    private val livePiPController: LivePiPController? = null,
    private val warmTabStateStore: WarmTabStateStore? = null,
    private val recentLiveChannelsStore: RecentLiveChannelsStore? = null,
    private val liveLineupOrganizerStore: LiveLineupOrganizerStore? = null,
    private val activeLiveSessionStore: ActiveLiveSessionStore? = null,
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
        recentLiveChannelsStore: RecentLiveChannelsStore,
        liveLineupOrganizerStore: LiveLineupOrganizerStore,
        activeLiveSessionStore: ActiveLiveSessionStore,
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
        recentLiveChannelsStore = recentLiveChannelsStore,
        liveLineupOrganizerStore = liveLineupOrganizerStore,
        activeLiveSessionStore = activeLiveSessionStore,
    )

    init {
        iptvSyncManager?.let { syncMgr ->
            viewModelScope.launch(Dispatchers.IO) {
                syncMgr.syncIfStale()
            }
        }
        activeLiveSessionStore?.let { store ->
            viewModelScope.launch {
                store.state.collect { session ->
                    if (session.lastUpdatedSource == LiveSessionUpdateSource.FULLSCREEN_PLAYER) {
                        applyExternalLiveSession(session)
                    }
                }
            }
        }
    }

    private val emptyPiPState = MutableStateFlow(LivePiPState()).asStateFlow()
    private val emptyPiPPlayer = MutableStateFlow<ExoPlayer?>(null).asStateFlow()
    private val emptySyncState = MutableStateFlow<IptvSyncState>(IptvSyncState.Idle).asStateFlow()
    private val emptySyncProgress = MutableStateFlow<IptvSyncProgress?>(null).asStateFlow()

    val livePiPState: StateFlow<LivePiPState> = livePiPController?.state ?: emptyPiPState
    val livePiPPlayer: StateFlow<ExoPlayer?> = livePiPController?.activePlayer ?: emptyPiPPlayer
    val syncState: StateFlow<IptvSyncState> = iptvSyncManager?.syncState ?: emptySyncState
    val syncProgress: StateFlow<IptvSyncProgress?> = iptvSyncManager?.syncProgress ?: emptySyncProgress

    fun activeSessionChannelId(): Long? = activeLiveSessionStore?.state?.value?.activeChannelId

    fun prepareFullscreenExpansion(request: PlaybackRequest.LiveChannel): PlaybackRequest.LiveChannel {
        val selectedCatId = uiState.value.selectedCategoryId
        val customGroupId = latestMetaSnapshot.customGroupIdBySyntheticId[selectedCatId] ?: request.customGroupId
        activeLiveSessionStore?.updateActiveChannel(
            groupId = selectedCatId,
            customGroupId = customGroupId,
            channelId = request.channelId,
            source = LiveSessionUpdateSource.GUIDE,
        )
        return livePiPController?.prepareFullscreenExpansion(request) ?: request
    }

    fun previewChannelInPip(request: PlaybackRequest.LiveChannel) {
        val selectedCatId = uiState.value.selectedCategoryId
        val customGroupId = latestMetaSnapshot.customGroupIdBySyntheticId[selectedCatId] ?: request.customGroupId
        activeLiveSessionStore?.updateActiveChannel(
            groupId = selectedCatId,
            customGroupId = customGroupId,
            channelId = request.channelId,
            source = LiveSessionUpdateSource.GUIDE,
        )
        livePiPController?.startOrSwapPiP(request)
        val store = recentLiveChannelsStore
        if (store != null && request.channelId > 0L) {
            viewModelScope.launch(Dispatchers.IO) {
                store.recordTuned(request.channelId)
            }
        }
    }

    fun swapPipChannel(request: PlaybackRequest.LiveChannel) {
        livePiPController?.swapChannelInPiP(request)
    }

    fun stopPip() {
        livePiPController?.stopAndRelease()
    }

    fun stopPipIfEpgMode() {
        livePiPController?.stopAndReleaseIfEpgPip()
    }

    private val initialSessionState = activeLiveSessionStore?.state?.value
    private val initialBrowseState = run {
        val base = warmTabStateStore?.getLiveTvBrowseState() ?: LiveTvPersistedBrowseState()
        val sessionGroupId = initialSessionState?.activeGroupId
            ?: initialSessionState?.activeCustomGroupId?.let {
                LiveLineupOrganizerStore.syntheticCategoryIdForCustomGroup(it)
            }
        if (sessionGroupId != null) {
            base.copy(
                selectedCategoryId = sessionGroupId,
                lastFocusedChannelId = initialSessionState?.activeChannelId ?: base.lastFocusedChannelId,
            )
        } else {
            base
        }
    }
    private val localBrowseMemory = MutableStateFlow(initialBrowseState)
    private val browseMemory: StateFlow<LiveTvPersistedBrowseState> =
        warmTabStateStore?.liveTvBrowseStateFlow ?: localBrowseMemory

    @Volatile
    private var hasExplicitCategorySelection: Boolean =
        initialSessionState?.activeGroupId != null ||
            initialSessionState?.activeCustomGroupId != null ||
            initialBrowseState.selectedCategoryId != LiveTvUiState.ALL_CATEGORY_ID

    private val interactiveFilter = MutableStateFlow(
        LiveTvInteractiveFilter(categoryId = initialBrowseState.selectedCategoryId),
    )
    private val visibleWindowRange = MutableStateFlow(0 to INITIAL_EPG_WINDOW_END_INDEX)

    private fun applyExternalLiveSession(session: ActiveLiveSessionState) {
        val targetGroupId = session.activeGroupId
            ?: session.activeCustomGroupId?.let { LiveLineupOrganizerStore.syntheticCategoryIdForCustomGroup(it) }
            ?: return
        hasExplicitCategorySelection = true
        val currentMemory = browseMemory.value
        val existingPos = currentMemory.categoryPositions[targetGroupId]
        val nextChannelId = session.activeChannelId
            ?: existingPos?.lastFocusedChannelId
            ?: currentMemory.lastFocusedChannelId
        val nextPositions = if (session.activeChannelId != null) {
            val nextPos = (existingPos ?: LiveTvCategoryPosition()).copy(
                lastFocusedChannelId = session.activeChannelId,
            )
            currentMemory.categoryPositions + (targetGroupId to nextPos)
        } else {
            currentMemory.categoryPositions
        }
        updateBrowseMemory(
            currentMemory.copy(
                selectedCategoryId = targetGroupId,
                lastFocusedChannelId = nextChannelId,
                categoryPositions = nextPositions,
            ),
        )
        val currentFilter = interactiveFilter.value
        val categoryChanged = currentFilter.categoryId != targetGroupId
        if (categoryChanged) {
            visibleWindowRange.value = 0 to INITIAL_EPG_WINDOW_END_INDEX
        }
        interactiveFilter.value = currentFilter.copy(
            categoryId = targetGroupId,
            alphaJumpLetter = null,
            searchQuery = if (session.activeChannelId != null) "" else currentFilter.searchQuery,
        )
    }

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
    private var latestMetaSnapshot = LiveTvMetaSnapshot()

    private val epgCacheLock = Any()
    private val hydratedEpgCache = object : LinkedHashMap<Long, HydratedChannelEpg>(128, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Long, HydratedChannelEpg>?): Boolean =
            size > MAX_HYDRATED_EPG_CACHE_ENTRIES
    }
    private var lastEpgCountSeen: Int = -1

    private val stableSourcesFlow = (iptvSourceDao?.getAll() ?: flowOf(emptyList()))
        .distinctUntilChanged { old, new ->
            old.size == new.size && old.zip(new).all { (a, b) ->
                a.id == b.id &&
                    a.profileId == b.profileId &&
                    a.name == b.name &&
                    a.type == b.type &&
                    a.isEnabled == b.isEnabled
            }
        }

    private val profileScopeFlow = combine(
        stableSourcesFlow,
        categoryDao.getAll(),
        vaultRepository?.secrets?.map { it.activeIptvProfileId }?.distinctUntilChanged() ?: flowOf(null),
        profileOverride,
        vaultRepository?.playbackPrefs?.map { it.pinnedLiveCategories }?.distinctUntilChanged() ?: flowOf(emptyList()),
    ) { sources, rawCategories, vaultProfileId, overrideProfileId, pinnedCategories ->
        val activeProfileId = if (hasLocalProfileOverride) overrideProfileId else vaultProfileId
        val activeScope = ActiveIptvFilter.resolveSqlSourceScope(sources, activeProfileId)
        val allScope = ActiveIptvFilter.resolveSqlSourceScope(sources, null)
        ScopeInputs(
            sources = sources,
            rawCategories = rawCategories,
            activeProfileId = activeProfileId,
            pinnedCategories = pinnedCategories,
            activeScope = activeScope,
            allScope = allScope,
        )
    }.distinctUntilChanged()

    private data class ScopeInputs(
        val sources: List<IptvSourceEntity>,
        val rawCategories: List<CategoryEntity>,
        val activeProfileId: String?,
        val pinnedCategories: List<String>,
        val activeScope: SqlSourceScope,
        val allScope: SqlSourceScope,
    )

    private val metaSnapshotFlow = profileScopeFlow.flatMapLatest { inputs ->
        val profileCountFlow = if (inputs.activeScope.isEmptyMatch) {
            flowOf(0)
        } else {
            channelDao.observeVisibleChannelCount(
                inputs.activeScope.useSourceFilter,
                inputs.activeScope.sourceIds,
            )
        }
        val allCountFlow = if (inputs.allScope.isEmptyMatch) {
            flowOf(0)
        } else {
            channelDao.observeVisibleChannelCount(
                inputs.allScope.useSourceFilter,
                inputs.allScope.sourceIds,
            )
        }
        val favCountFlow = if (inputs.activeScope.isEmptyMatch) {
            flowOf(0)
        } else {
            channelDao.observeFavoriteChannelCount(
                inputs.activeScope.useSourceFilter,
                inputs.activeScope.sourceIds,
            )
        }
        val catCountsFlow = if (inputs.activeScope.isEmptyMatch) {
            flowOf(emptyList())
        } else {
            channelDao.observeCategoryChannelCounts(
                inputs.activeScope.useSourceFilter,
                inputs.activeScope.sourceIds,
            )
        }

        val recentIdsFlow = recentLiveChannelsStore?.recentChannelIdsFlow ?: flowOf(emptyList())
        val organizerFlow = liveLineupOrganizerStore?.state ?: flowOf(LiveLineupOrganizerState())
        val sidecarFlow = combine(recentIdsFlow, organizerFlow) { recentIds, organizer ->
            recentIds to organizer
        }

        combine(
            profileCountFlow,
            allCountFlow,
            favCountFlow,
            catCountsFlow,
            sidecarFlow,
        ) { profileCount, allCount, favCount, catCounts, (recentIds, organizer) ->
            val countsById = catCounts.associate { it.categoryId to it.channelCount }
            val allowedSourceSet = if (inputs.activeScope.useSourceFilter == 1) {
                if (inputs.activeScope.isEmptyMatch) emptySet() else inputs.activeScope.sourceIds.toSet()
            } else {
                null
            }
            val scopedCats = if (allowedSourceSet == null) {
                inputs.rawCategories
            } else {
                inputs.rawCategories.filter { it.sourceId in allowedSourceSet }
            }
            val visibleCategoryIds = scopedCats.filterNot { it.isHidden }.mapTo(HashSet()) { it.id }
            val recentChannels = if (recentIds.isEmpty() || inputs.activeScope.isEmptyMatch) {
                emptyList()
            } else {
                val fetched = withContext(Dispatchers.IO) {
                    channelDao.getByIds(recentIds)
                }
                val byId = fetched.associateBy { it.id }
                recentIds.mapNotNull { id ->
                    val ch = byId[id] ?: return@mapNotNull null
                    if (allowedSourceSet != null && ch.sourceId !in allowedSourceSet) return@mapNotNull null
                    val catId = ch.categoryId
                    if (catId != null && catId !in visibleCategoryIds && scopedCats.any { it.id == catId }) {
                        return@mapNotNull null
                    }
                    ch
                }
            }

            // Batch hydrate custom groups via ChannelDao.getByIds(...) preserving exact custom order
            val allCustomChannelIds = organizer.customGroups
                .asSequence()
                .flatMap { it.channelIds.asSequence() }
                .filter { it > 0L }
                .distinct()
                .toList()
            val hydratedCustomById = if (allCustomChannelIds.isEmpty() || inputs.activeScope.isEmptyMatch) {
                emptyMap()
            } else {
                withContext(Dispatchers.IO) {
                    val fetched = ArrayList<ChannelEntity>()
                    allCustomChannelIds.chunked(500).forEach { chunk ->
                        fetched.addAll(channelDao.getByIds(chunk))
                    }
                    fetched.filter { allowedSourceSet == null || it.sourceId in allowedSourceSet }
                        .associateBy { it.id }
                }
            }
            val orderIndexByKey = organizer.groupOrder
                .mapIndexed { idx, key -> key to idx }
                .toMap()
            val customGroupChannelsBySyntheticId = LinkedHashMap<Long, List<ChannelEntity>>()
            val customGroupIdBySyntheticId = LinkedHashMap<Long, String>()
            val customGroupItems = organizer.customGroups
                .mapIndexed { idx, group ->
                    val key = LiveLineupOrganizerStore.customGroupKey(group.id)
                    val syntheticId = LiveLineupOrganizerStore.syntheticCategoryIdForCustomGroup(group.id)
                    val channelsInGroup = group.channelIds.mapNotNull { hydratedCustomById[it] }
                    customGroupChannelsBySyntheticId[syntheticId] = channelsInGroup
                    customGroupIdBySyntheticId[syntheticId] = group.id
                    val item = LiveTvCategoryItem(
                        id = syntheticId,
                        name = group.name,
                        channelCount = channelsInGroup.size,
                        isPinned = false,
                        isHidden = false,
                        sourceId = 0L,
                        isCustomGroup = true,
                        customGroupId = group.id,
                    )
                    Triple(orderIndexByKey[key] ?: Int.MAX_VALUE, idx, item)
                }
                .sortedWith(compareBy<Triple<Int, Int, LiveTvCategoryItem>> { it.first }.thenBy { it.second })
                .map { it.third }

            val pinnedLower = inputs.pinnedCategories.mapTo(HashSet()) { it.trim().lowercase() }
            val sourceIndexByCatId = scopedCats.mapIndexed { idx, c -> c.id to idx }.toMap()

            val visibleReal = scopedCats
                .filterNot { it.isHidden }
                .map { cat ->
                    val isPinned = cat.name.trim().lowercase() in pinnedLower
                    LiveTvCategoryItem(
                        id = cat.id,
                        name = cat.name,
                        channelCount = countsById[cat.id] ?: 0,
                        isPinned = isPinned,
                        isHidden = false,
                        sourceId = cat.sourceId,
                    )
                }
                .sortedWith(
                    compareByDescending<LiveTvCategoryItem> { it.isPinned }
                        .thenBy { orderIndexByKey[LiveLineupOrganizerStore.categoryGroupKey(it.id)] ?: Int.MAX_VALUE }
                        .thenBy { sourceIndexByCatId[it.id] ?: Int.MAX_VALUE },
                )

            val manageable = scopedCats
                .map { cat ->
                    LiveTvCategoryItem(
                        id = cat.id,
                        name = cat.name,
                        channelCount = countsById[cat.id] ?: 0,
                        isPinned = cat.name.trim().lowercase() in pinnedLower,
                        isHidden = cat.isHidden,
                        sourceId = cat.sourceId,
                    )
                }
                .sortedWith(
                    compareBy<LiveTvCategoryItem> { it.isHidden }
                        .thenByDescending { it.isPinned }
                        .thenBy { orderIndexByKey[LiveLineupOrganizerStore.categoryGroupKey(it.id)] ?: Int.MAX_VALUE }
                        .thenBy { it.name.lowercase() },
                )

            val visibleCategories = buildList {
                add(LiveTvCategoryItem(LiveTvUiState.ALL_CATEGORY_ID, "All Channels", profileCount))
                add(LiveTvCategoryItem(LiveTvUiState.FAVORITES_CATEGORY_ID, "Favorites", favCount))
                if (recentChannels.isNotEmpty()) {
                    add(LiveTvCategoryItem(LiveTvUiState.RECENT_CATEGORY_ID, "Recent", recentChannels.size))
                }
                addAll(customGroupItems)
                addAll(visibleReal)
            }

            LiveTvMetaSnapshot(
                sources = inputs.sources,
                rawCategories = inputs.rawCategories,
                activeProfileId = inputs.activeProfileId,
                pinnedCategories = inputs.pinnedCategories,
                sqlScope = inputs.activeScope,
                profileChannelCount = profileCount,
                allEnabledChannelCount = allCount,
                favoriteCount = favCount,
                categoryChannelCounts = countsById,
                recentChannels = recentChannels,
                customGroupChannelsBySyntheticId = customGroupChannelsBySyntheticId,
                customGroupIdBySyntheticId = customGroupIdBySyntheticId,
                visibleCategories = visibleCategories,
                manageableCategories = manageable,
                hiddenCategoryCount = scopedCats.count { it.isHidden },
            ).also { latestMetaSnapshot = it }
        }
    }

    private fun resolveCategoryIdFor(
        meta: LiveTvMetaSnapshot,
        filterInputs: LiveTvInteractiveFilter,
    ): Long = if (!hasExplicitCategorySelection && meta.profileChannelCount > 0) {
        LiveTvDefaultCategoryPolicy.resolveInitialCategoryId(
            rememberedCategoryId = null,
            totalVisibleChannels = meta.profileChannelCount,
            favoriteCount = meta.favoriteCount,
            categories = meta.visibleCategories,
        )
    } else if (meta.visibleCategories.any { it.id == filterInputs.categoryId }) {
        filterInputs.categoryId
    } else {
        LiveTvUiState.ALL_CATEGORY_ID
    }

    private val channelQueryKeyFlow = combine(
        metaSnapshotFlow,
        interactiveFilter,
    ) { meta, filterInputs ->
        val resolvedCategoryId = resolveCategoryIdFor(meta, filterInputs)
        val cleanQuery = filterInputs.searchQuery.trim()
        val alphaLetter = filterInputs.alphaJumpLetter?.trim()?.uppercase()?.takeIf { it.isNotEmpty() }
        val isGlobalSearch = cleanQuery.isNotEmpty()
        val isRecentGroup = !isGlobalSearch && alphaLetter == null && resolvedCategoryId == LiveTvUiState.RECENT_CATEGORY_ID
        val customGroupChannels = if (!isGlobalSearch && alphaLetter == null) {
            meta.customGroupChannelsBySyntheticId[resolvedCategoryId]
        } else {
            null
        }
        val isCustomGroup = customGroupChannels != null
        val effectiveFavoritesOnly = if (isGlobalSearch) {
            filterInputs.favoritesOnly
        } else {
            filterInputs.favoritesOnly || resolvedCategoryId == LiveTvUiState.FAVORITES_CATEGORY_ID
        }
        val categoryScopeId = if (isGlobalSearch || isRecentGroup || isCustomGroup) null else resolvedCategoryId.takeIf { it > 0L }
        val cap = when {
            isGlobalSearch -> MAX_SEARCH_RESULTS
            isRecentGroup -> RecentLiveChannelsStore.MAX_RECENT_CHANNELS
            isCustomGroup -> Int.MAX_VALUE
            alphaLetter != null -> MAX_ALL_CHANNELS_DISPLAY
            effectiveFavoritesOnly -> MAX_FAVORITES_DISPLAY
            categoryScopeId != null -> MAX_CATEGORY_CHANNELS_DISPLAY
            else -> MAX_ALL_CHANNELS_DISPLAY
        }
        val totalExpected = when {
            isGlobalSearch -> -1
            isRecentGroup -> meta.recentChannels.size
            isCustomGroup -> customGroupChannels.size
            alphaLetter != null -> -1
            effectiveFavoritesOnly -> meta.favoriteCount
            categoryScopeId != null -> meta.categoryChannelCounts[categoryScopeId] ?: meta.profileChannelCount
            else -> meta.profileChannelCount
        }
        val needSqlAlphaBuckets = !isGlobalSearch && !isRecentGroup && !isCustomGroup && (alphaLetter != null || totalExpected > cap)
        ChannelQueryKey(
            sqlScope = meta.sqlScope,
            resolvedCategoryId = resolvedCategoryId,
            cleanQuery = cleanQuery,
            alphaLetter = alphaLetter,
            effectiveFavoritesOnly = effectiveFavoritesOnly,
            categoryScopeId = categoryScopeId,
            cap = cap,
            isRecentGroup = isRecentGroup,
            isCustomGroup = isCustomGroup,
            needSqlAlphaBuckets = needSqlAlphaBuckets,
            inlineChannels = when {
                isRecentGroup -> meta.recentChannels
                customGroupChannels != null -> customGroupChannels
                else -> null
            },
        )
    }.distinctUntilChanged()

    private val channelQueryResultsFlow = channelQueryKeyFlow.flatMapLatest { key ->
        val alphaBucketsFlow = if (key.sqlScope.isEmptyMatch || !key.needSqlAlphaBuckets) {
            flowOf(emptyList())
        } else {
            channelDao.observeVisibleFirstChars(
                useSourceFilter = key.sqlScope.useSourceFilter,
                sourceIds = key.sqlScope.sourceIds,
                categoryId = key.categoryScopeId,
                favoritesOnly = if (key.effectiveFavoritesOnly) 1 else 0,
            ).map { chars ->
                val buckets = LinkedHashSet<String>()
                for (raw in chars) {
                    val c = raw.firstOrNull() ?: continue
                    if (c in 'A'..'Z') buckets.add(c.toString()) else buckets.add("#")
                }
                ChannelAlphaIndexer.ALL_BUCKETS.filter { it in buckets }
            }
        }

        val queryFlow = if (key.sqlScope.isEmptyMatch) {
            flowOf(emptyList())
        } else {
            when {
                key.inlineChannels != null -> flowOf(key.inlineChannels)
                key.cleanQuery.isNotEmpty() -> channelDao.searchVisibleChannels(
                    useSourceFilter = key.sqlScope.useSourceFilter,
                    sourceIds = key.sqlScope.sourceIds,
                    categoryId = key.categoryScopeId,
                    favoritesOnly = if (key.effectiveFavoritesOnly) 1 else 0,
                    query = key.cleanQuery,
                    limit = key.cap,
                )
                key.alphaLetter == "#" -> channelDao.observeVisibleByNonAlphaPrefix(
                    useSourceFilter = key.sqlScope.useSourceFilter,
                    sourceIds = key.sqlScope.sourceIds,
                    categoryId = key.categoryScopeId,
                    favoritesOnly = if (key.effectiveFavoritesOnly) 1 else 0,
                    limit = key.cap,
                )
                key.alphaLetter != null -> channelDao.observeVisibleByAlphaPrefix(
                    useSourceFilter = key.sqlScope.useSourceFilter,
                    sourceIds = key.sqlScope.sourceIds,
                    categoryId = key.categoryScopeId,
                    favoritesOnly = if (key.effectiveFavoritesOnly) 1 else 0,
                    prefix = key.alphaLetter,
                    limit = key.cap,
                )
                key.effectiveFavoritesOnly -> channelDao.observeVisibleFavorites(
                    useSourceFilter = key.sqlScope.useSourceFilter,
                    sourceIds = key.sqlScope.sourceIds,
                    limit = key.cap,
                )
                key.categoryScopeId != null -> channelDao.observeVisibleByCategory(
                    categoryId = key.categoryScopeId,
                    useSourceFilter = key.sqlScope.useSourceFilter,
                    sourceIds = key.sqlScope.sourceIds,
                    limit = key.cap,
                )
                else -> channelDao.observeVisibleAllCapped(
                    useSourceFilter = key.sqlScope.useSourceFilter,
                    sourceIds = key.sqlScope.sourceIds,
                    limit = key.cap,
                )
            }
        }

        combine(queryFlow, alphaBucketsFlow) { rawChannels, sqlBuckets ->
            ChannelQueryOutput(
                key = key,
                rawChannels = rawChannels,
                sqlAlphaBuckets = sqlBuckets,
            )
        }
    }

    private val scopedChannelsFlow = combine(
        metaSnapshotFlow,
        interactiveFilter,
        channelQueryResultsFlow,
    ) { meta, filterInputs, output ->
        val key = output.key
        val deduped = output.rawChannels.distinctBy { it.id }
        val sortedChannels = if ((key.isRecentGroup || key.isCustomGroup) && filterInputs.sortOption == LiveTvSortOption.CHANNEL_NUMBER) {
            deduped
        } else {
            sortChannels(deduped, filterInputs.sortOption)
        }
        val numbered = assignDisplayNumbers(sortedChannels)
        val totalExpected = when {
            key.cleanQuery.isNotEmpty() -> -1
            key.isRecentGroup -> meta.recentChannels.size
            key.isCustomGroup -> output.key.inlineChannels?.size ?: deduped.size
            key.alphaLetter != null -> -1
            key.effectiveFavoritesOnly -> meta.favoriteCount
            key.categoryScopeId != null -> meta.categoryChannelCounts[key.categoryScopeId] ?: meta.profileChannelCount
            else -> meta.profileChannelCount
        }
        val isTruncated = !key.isRecentGroup && !key.isCustomGroup && deduped.size >= key.cap && (totalExpected < 0 || totalExpected > key.cap)

        ScopedChannelsBundle(
            meta = meta,
            filterInputs = filterInputs,
            resolvedCategoryId = key.resolvedCategoryId,
            rawChannels = sortedChannels,
            numberedChannels = numbered,
            isTruncated = isTruncated,
            sqlAlphaBuckets = output.sqlAlphaBuckets,
        )
    }

    private val epgHydrationFlow = combine(
        scopedChannelsFlow,
        visibleWindowRange,
        epgProgramDao.observeCount().distinctUntilChanged(),
    ) { bundle, windowRange, epgCount ->
        val nowMs = nowProvider()
        val timeline = EpgGridBuilder.buildTimelineWindow(
            nowMs = nowMs,
            lookbackMs = 0L,
            lookaheadMs = INLINE_TIMELINE_LOOKAHEAD_MS,
            dpPerMinute = INLINE_TIMELINE_DP_PER_MINUTE,
        )

        synchronized(epgCacheLock) {
            if (lastEpgCountSeen != epgCount) {
                hydratedEpgCache.clear()
                lastEpgCountSeen = epgCount
            }
        }

        val channels = bundle.rawChannels
        if (channels.isEmpty()) {
            return@combine HydratedBaseResult(
                bundle = bundle,
                timeline = timeline,
                hydratedByChannelId = emptyMap(),
            )
        }

        val safeFirst = (windowRange.first - EPG_WINDOW_OVERSCAN).coerceIn(0, channels.lastIndex)
        val safeLast = (windowRange.second + EPG_WINDOW_OVERSCAN).coerceIn(safeFirst, channels.lastIndex)
        val windowSlice = channels.subList(safeFirst, safeLast + 1)

        val toFetch = ArrayList<ChannelEntity>(windowSlice.size)
        val resultMap = HashMap<Long, HydratedChannelEpg>(windowSlice.size)
        synchronized(epgCacheLock) {
            for (ch in windowSlice) {
                val cached = hydratedEpgCache[ch.id]
                if (cached != null &&
                    cached.epgChannelId == ch.effectiveEpgChannelId &&
                    cached.hydratedAtWindowStartMs == timeline.windowStartMs
                ) {
                    resultMap[ch.id] = cached
                } else {
                    toFetch.add(ch)
                }
            }
        }

        val epgIdsToFetch = toFetch.mapNotNull { it.effectiveEpgChannelId }.distinct()
        val programsByEpgId = if (epgIdsToFetch.isEmpty()) {
            emptyMap()
        } else {
            withContext(Dispatchers.IO) {
                epgQueryHelper.loadProgramsInWindow(
                    epgChannelIds = epgIdsToFetch,
                    windowStartEpoch = timeline.windowStartMs - ACTIVE_LOOKBACK_PAD_MS,
                    windowEndEpoch = timeline.windowEndMs,
                )
            }
        }

        val newlyHydrated = withContext(Dispatchers.Default) {
            HashMap<Long, HydratedChannelEpg>(toFetch.size).apply {
                for (ch in toFetch) {
                    val epgId = ch.effectiveEpgChannelId
                    val programs = epgId?.let { programsByEpgId[it].orEmpty() }.orEmpty()
                    val active = programs.firstOrNull { nowMs in it.startEpoch until it.endEpoch }
                    val next = programs
                        .filter { it.startEpoch >= (active?.endEpoch ?: nowMs) }
                        .minByOrNull { it.startEpoch }
                    val cells = if (programs.isEmpty()) {
                        emptyList()
                    } else {
                        EpgGridBuilder.buildRowCells(
                            channelId = ch.id,
                            programs = programs,
                            window = timeline,
                        ).take(MAX_INLINE_TIMELINE_CELLS)
                    }
                    put(
                        ch.id,
                        HydratedChannelEpg(
                            epgChannelId = epgId,
                            activeProgram = active,
                            nextProgram = next,
                            timelineCells = cells,
                            hydratedAtWindowStartMs = timeline.windowStartMs,
                        ),
                    )
                }
            }
        }

        synchronized(epgCacheLock) {
            newlyHydrated.forEach { (id, entry) ->
                hydratedEpgCache[id] = entry
                resultMap[id] = entry
            }
            // Keep any previously cached entries for channels already in the current list
            for (ch in channels) {
                if (ch.id !in resultMap) {
                    hydratedEpgCache[ch.id]?.let { resultMap[ch.id] = it }
                }
            }
        }

        HydratedBaseResult(
            bundle = bundle,
            timeline = timeline,
            hydratedByChannelId = resultMap,
        )
    }.flowOn(Dispatchers.Default)

    private val baseUiStateFlow = epgHydrationFlow.map { hydrated ->
        val bundle = hydrated.bundle
        val meta = bundle.meta
        val filterInputs = bundle.filterInputs
        val timeline = hydrated.timeline
        val nowMs = timeline.nowMs

        val visibleNumbered = if (filterInputs.hasLiveEpgOnly) {
            bundle.numberedChannels.filter { hydrated.hydratedByChannelId[it.channel.id]?.activeProgram != null }
        } else {
            bundle.numberedChannels
        }

        val orderedIds = visibleNumbered.map { it.channel.id }
        val categoryScopeId = bundle.resolvedCategoryId.takeIf { it > 0L }
        val activeCustomGroupId = meta.customGroupIdBySyntheticId[bundle.resolvedCategoryId]

        val rows = visibleNumbered.mapIndexed { rowIndex, item ->
            val channel = item.channel
            val epg = hydrated.hydratedByChannelId[channel.id]
            val activeProgram = epg?.activeProgram
            val nextProgram = epg?.nextProgram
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
                    channelIdsOrder = windowChannelIdsAround(orderedIds, rowIndex, MAX_ZAP_WINDOW_IDS),
                    customGroupId = activeCustomGroupId,
                ),
                currentProgramDescription = activeProgram?.description?.takeIf { it.isNotBlank() },
                nextProgramTitle = nextProgram?.title?.takeIf { it.isNotBlank() },
                nextProgramTimeRange = nextProgram?.let {
                    EpgQueryHelper.formatClockRange(it.startEpoch, it.endEpoch)
                },
                timelineCells = epg?.timelineCells.orEmpty(),
                currentProgramIconUrl = activeProgram?.iconUrl?.takeIf { it.isNotBlank() },
            )
        }

        val filterState = LiveTvFilterState(
            profileId = meta.activeProfileId,
            categoryId = bundle.resolvedCategoryId,
            favoritesOnly = filterInputs.favoritesOnly,
            hasLiveEpgOnly = filterInputs.hasLiveEpgOnly,
            sortOption = filterInputs.sortOption,
        )

        val consistentCategories = if (
            bundle.resolvedCategoryId == LiveTvUiState.FAVORITES_CATEGORY_ID &&
            filterInputs.searchQuery.isBlank() &&
            !filterInputs.hasLiveEpgOnly &&
            !bundle.isTruncated
        ) {
            meta.visibleCategories.map { cat ->
                if (cat.id == LiveTvUiState.FAVORITES_CATEGORY_ID) {
                    cat.copy(channelCount = rows.size)
                } else {
                    cat
                }
            }
        } else {
            meta.visibleCategories
        }

        LiveTvUiState(
            totalChannelCount = meta.profileChannelCount,
            totalUnfilteredChannelCount = meta.allEnabledChannelCount,
            categories = consistentCategories,
            selectedCategoryId = bundle.resolvedCategoryId,
            channels = rows,
            searchQuery = filterInputs.searchQuery,
            filterState = filterState,
            profileOptions = LiveTvFilterEngine.buildProfileOptions(meta.sources),
            timelineWindow = timeline,
            isChannelListTruncated = bundle.isTruncated,
            manageableCategories = meta.manageableCategories,
            hiddenCategoryCount = meta.hiddenCategoryCount,
            alphaJumpLetter = filterInputs.alphaJumpLetter,
            sqlAlphaBuckets = bundle.sqlAlphaBuckets,
        )
    }.flowOn(Dispatchers.Default)

    private val guideLayoutFlow = vaultRepository?.playbackPrefs
        ?.map { it.liveGuideLayout }
        ?.distinctUntilChanged()
        ?: flowOf(LiveGuideLayout.TIMELINE)

    val uiState: StateFlow<LiveTvUiState> = combine(
        baseUiStateFlow,
        browseMemory,
        guideLayoutFlow,
    ) { base, memory, layout ->
        base.copy(
            lastFocusedChannelId = memory.lastFocusedChannelId,
            categoryPositions = memory.categoryPositions,
            guideLayout = layout,
        )
    }.onEach { state ->
        warmTabStateStore?.saveLiveTvUiState(state)
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Lazily,
        initialValue = (warmTabStateStore?.getLiveTvUiState() ?: LiveTvUiState()).copy(
            selectedCategoryId = initialBrowseState.selectedCategoryId,
            lastFocusedChannelId = initialBrowseState.lastFocusedChannelId,
            categoryPositions = initialBrowseState.categoryPositions,
        ),
    )

    fun updateVisibleChannelRange(firstIndex: Int, lastIndex: Int) {
        val safeFirst = firstIndex.coerceAtLeast(0)
        val safeLast = lastIndex.coerceAtLeast(safeFirst)
        val current = visibleWindowRange.value
        val bucketFirst = (safeFirst / EPG_RANGE_BUCKET_SIZE) * EPG_RANGE_BUCKET_SIZE
        val bucketLast = ((safeLast / EPG_RANGE_BUCKET_SIZE) + 1) * EPG_RANGE_BUCKET_SIZE
        if (current.first == bucketFirst && current.second == bucketLast) return
        visibleWindowRange.value = bucketFirst to bucketLast
    }

    fun selectCategory(categoryId: Long) {
        hasExplicitCategorySelection = true
        val currentMemory = browseMemory.value
        val nextLastChannelId = currentMemory.categoryPositions[categoryId]?.lastFocusedChannelId
            ?: currentMemory.lastFocusedChannelId
        val updatedMemory = currentMemory.copy(
            selectedCategoryId = categoryId,
            lastFocusedChannelId = nextLastChannelId,
        )
        updateBrowseMemory(updatedMemory)
        activeLiveSessionStore?.updateActiveGroup(
            groupId = categoryId,
            customGroupId = latestMetaSnapshot.customGroupIdBySyntheticId[categoryId],
            source = LiveSessionUpdateSource.GUIDE,
        )
        visibleWindowRange.value = 0 to INITIAL_EPG_WINDOW_END_INDEX
        interactiveFilter.value = interactiveFilter.value.copy(
            categoryId = categoryId,
            alphaJumpLetter = null,
        )
    }

    fun selectAlphaJump(letter: String) {
        val clean = letter.trim().uppercase()
        if (clean.isEmpty()) return
        visibleWindowRange.value = 0 to INITIAL_EPG_WINDOW_END_INDEX
        interactiveFilter.value = interactiveFilter.value.copy(alphaJumpLetter = clean)
    }

    fun clearAlphaJump() {
        visibleWindowRange.value = 0 to INITIAL_EPG_WINDOW_END_INDEX
        interactiveFilter.value = interactiveFilter.value.copy(alphaJumpLetter = null)
    }

    fun setCategoryHidden(categoryId: Long, isHidden: Boolean) {
        if (categoryId <= 0L) return
        viewModelScope.launch {
            categoryDao.setHidden(categoryId = categoryId, isHidden = isHidden)
            if (isHidden && interactiveFilter.value.categoryId == categoryId) {
                val nextVisible = latestMetaSnapshot.visibleCategories
                    .firstOrNull { it.id > 0L && it.id != categoryId }
                    ?.id ?: LiveTvUiState.ALL_CATEGORY_ID
                selectCategory(nextVisible)
            }
        }
    }

    fun setCategoriesHidden(categoryIds: List<Long>, isHidden: Boolean) {
        val validIds = categoryIds.filter { it > 0L }.distinct()
        if (validIds.isEmpty()) return
        viewModelScope.launch {
            validIds.chunked(500).forEach { chunk ->
                categoryDao.setHiddenByIds(categoryIds = chunk, isHidden = isHidden)
            }
            if (isHidden && interactiveFilter.value.categoryId in validIds) {
                selectCategory(LiveTvUiState.ALL_CATEGORY_ID)
            }
        }
    }

    fun setAllCategoriesHidden(isHidden: Boolean) {
        val meta = latestMetaSnapshot
        val sourceIds = if (meta.sqlScope.useSourceFilter == 1 && !meta.sqlScope.isEmptyMatch) {
            meta.sqlScope.sourceIds
        } else {
            meta.rawCategories.map { it.sourceId }.distinct()
        }
        if (sourceIds.isEmpty()) return
        viewModelScope.launch {
            sourceIds.forEach { sourceId ->
                categoryDao.setAllHiddenForSource(sourceId = sourceId, isHidden = isHidden)
            }
            if (isHidden && interactiveFilter.value.categoryId > 0L) {
                selectCategory(LiveTvUiState.ALL_CATEGORY_ID)
            }
        }
    }

    /**
     * Whitelist bulk action: keeps (unhides) ONLY provider categories in [keepCategoryIds]
     * and hides every other manageable provider category in the active scope.
     */
    fun keepOnlyCategories(keepCategoryIds: List<Long>) {
        val meta = latestMetaSnapshot
        val allManageableIds = meta.manageableCategories.map { it.id }.filter { it > 0L }
        if (allManageableIds.isEmpty()) return
        val keepSet = keepCategoryIds.filter { it > 0L }.toHashSet()
        val toShow = allManageableIds.filter { it in keepSet }
        val toHide = allManageableIds.filter { it !in keepSet }
        viewModelScope.launch {
            toShow.chunked(500).forEach { chunk ->
                categoryDao.setHiddenByIds(categoryIds = chunk, isHidden = false)
            }
            toHide.chunked(500).forEach { chunk ->
                categoryDao.setHiddenByIds(categoryIds = chunk, isHidden = true)
            }
            val currentCatId = interactiveFilter.value.categoryId
            if (currentCatId > 0L && currentCatId !in keepSet) {
                val nextVisible = toShow.firstOrNull() ?: LiveTvUiState.ALL_CATEGORY_ID
                selectCategory(nextVisible)
            }
        }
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
        visibleWindowRange.value = 0 to INITIAL_EPG_WINDOW_END_INDEX
        interactiveFilter.value = interactiveFilter.value.copy(
            searchQuery = query,
            alphaJumpLetter = null,
        )
    }

    fun clearSearchQuery() {
        visibleWindowRange.value = 0 to INITIAL_EPG_WINDOW_END_INDEX
        interactiveFilter.value = interactiveFilter.value.copy(searchQuery = "")
    }

    fun applyFilter(filter: LiveTvFilterState) {
        hasExplicitCategorySelection = true
        hasLocalProfileOverride = true
        profileOverride.value = filter.profileId
        val updatedMemory = browseMemory.value.copy(selectedCategoryId = filter.categoryId)
        updateBrowseMemory(updatedMemory)
        visibleWindowRange.value = 0 to INITIAL_EPG_WINDOW_END_INDEX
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
        clearAlphaJump()
        applyFilter(LiveTvFilterState())
    }

    fun getCategoriesForProfile(profileId: String?): List<LiveTvCategoryItem> {
        val meta = latestMetaSnapshot
        if (profileId == meta.activeProfileId) return meta.visibleCategories
        val allowed = meta.sources
            .filter { it.isEnabled && (profileId == null || it.profileId == profileId) }
            .mapTo(HashSet()) { it.id }
        val pinnedLower = meta.pinnedCategories.mapTo(HashSet()) { it.trim().lowercase() }
        val scopedCats = meta.rawCategories
            .filter { it.sourceId in allowed && !it.isHidden }
            .map { cat ->
                LiveTvCategoryItem(
                    id = cat.id,
                    name = cat.name,
                    channelCount = meta.categoryChannelCounts[cat.id] ?: 0,
                    isPinned = cat.name.trim().lowercase() in pinnedLower,
                    sourceId = cat.sourceId,
                )
            }
        return listOf(
            LiveTvCategoryItem(LiveTvUiState.ALL_CATEGORY_ID, "All Channels", meta.allEnabledChannelCount),
            LiveTvCategoryItem(LiveTvUiState.FAVORITES_CATEGORY_ID, "Favorites", meta.favoriteCount),
        ) + scopedCats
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
        val meta = latestMetaSnapshot
        return when {
            draft.favoritesOnly || draft.categoryId == LiveTvUiState.FAVORITES_CATEGORY_ID -> meta.favoriteCount
            draft.categoryId > 0L -> meta.categoryChannelCounts[draft.categoryId] ?: 0
            else -> meta.profileChannelCount
        }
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
            recentLiveChannelsStore?.let { store ->
                withContext(Dispatchers.IO) {
                    store.removeChannel(channelId)
                }
            }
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

    suspend fun findBackupChannels(channel: ChannelEntity): List<ChannelBackupCandidate> =
        withContext(Dispatchers.IO) {
            val meta = latestMetaSnapshot
            val categoryNamesById = meta.rawCategories.associate { it.id to it.name }
            val hiddenCategoryIds = meta.rawCategories.filter { it.isHidden }.mapTo(HashSet()) { it.id }
            ChannelBackupFinder.findBackups(
                targetChannel = channel,
                channelDao = channelDao,
                categoryNamesById = categoryNamesById,
                hiddenCategoryIds = hiddenCategoryIds,
                useSourceFilter = meta.sqlScope.useSourceFilter,
                sourceIds = meta.sqlScope.sourceIds,
            )
        }

    suspend fun loadGroupPreviewChannels(
        categoryId: Long,
        limit: Int = MANAGE_GROUP_PREVIEW_LIMIT,
    ): ManageGroupPreviewState = withContext(Dispatchers.IO) {
        if (categoryId <= 0L) return@withContext ManageGroupPreviewState()
        val safeLimit = limit.coerceIn(1, MANAGE_GROUP_PREVIEW_LIMIT)
        val raw = channelDao.getPreviewChannelsForCategory(
            categoryId = categoryId,
            limit = safeLimit,
        )
        val totalCount = channelDao.countPreviewChannelsForCategory(categoryId = categoryId)
        val groupName = latestMetaSnapshot.manageableCategories
            .firstOrNull { it.id == categoryId }
            ?.name
            .orEmpty()
        val numbered = assignDisplayNumbers(raw)
        val items = numbered.map { item ->
            val formatted = ChannelDisplayFormatter.format(item.channel.effectiveName)
            ManageGroupPreviewChannelUi(
                channelId = item.channel.id,
                displayNumber = item.displayNumber,
                displayName = formatted.displayName,
                qualityBadges = formatted.qualityBadges,
            )
        }
        ManageGroupPreviewState(
            categoryId = categoryId,
            groupName = groupName,
            totalCount = maxOf(totalCount, items.size),
            channels = items,
            isLoading = false,
        )
    }

    private fun sortChannels(
        channels: List<ChannelEntity>,
        sortOption: LiveTvSortOption,
    ): List<ChannelEntity> = when (sortOption) {
        LiveTvSortOption.CHANNEL_NUMBER -> channels
        LiveTvSortOption.NAME_ASC -> channels.sortedBy { it.effectiveName.lowercase() }
        LiveTvSortOption.NAME_DESC -> channels.sortedByDescending { it.effectiveName.lowercase() }
        LiveTvSortOption.FAVORITES_FIRST -> channels.sortedWith(
            compareByDescending<ChannelEntity> { it.isFavorite }
                .thenBy { it.sortOrder }
                .thenBy { it.effectiveName.lowercase() },
        )
    }

    private fun assignDisplayNumbers(channels: List<ChannelEntity>): List<NumberedChannelItem> {
        if (channels.isEmpty()) return emptyList()
        val rawPositive = channels.mapNotNull { it.channelNumber?.takeIf { n -> n > 0 } }
        val collapsed = channels.size > 1 && rawPositive.isNotEmpty() && rawPositive.distinct().size == 1
        return channels.mapIndexed { index, channel ->
            val explicitCustom = channel.customNumber?.takeIf { it > 0 }
            val safeRaw = if (collapsed) null else channel.channelNumber?.takeIf { it > 0 }
            NumberedChannelItem(
                channel = channel,
                displayNumber = explicitCustom ?: safeRaw ?: (index + 1),
            )
        }
    }

    companion object {
        const val INLINE_TIMELINE_LOOKAHEAD_MS: Long = 3L * 60L * 60L * 1_000L
        const val INLINE_TIMELINE_DP_PER_MINUTE: Float = 4.2f
        const val MAX_ALL_CHANNELS_DISPLAY: Int = 500
        const val MAX_FAVORITES_DISPLAY: Int = 500
        const val MAX_CATEGORY_CHANNELS_DISPLAY: Int = 1_000
        const val MAX_SEARCH_RESULTS: Int = 300
        const val MAX_ZAP_WINDOW_IDS: Int = 120
        const val MANAGE_GROUP_PREVIEW_LIMIT: Int = 50
        private const val ACTIVE_LOOKBACK_PAD_MS: Long = 60L * 60L * 1_000L
        private const val INITIAL_EPG_WINDOW_END_INDEX: Int = 60
        private const val EPG_WINDOW_OVERSCAN: Int = 15
        private const val EPG_RANGE_BUCKET_SIZE: Int = 10
        private const val MAX_HYDRATED_EPG_CACHE_ENTRIES: Int = 250
        private const val MAX_INLINE_TIMELINE_CELLS: Int = 6
    }
}
