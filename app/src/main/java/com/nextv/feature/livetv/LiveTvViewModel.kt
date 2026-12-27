package com.nextv.feature.livetv

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nextv.core.crypto.VaultRepository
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
import com.nextv.player.PlaybackRequest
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

data class LiveTvUiState(
    val totalChannelCount: Int = 0,
    val totalUnfilteredChannelCount: Int = 0,
    val categories: List<LiveTvCategoryItem> = emptyList(),
    val selectedCategoryId: Long = ALL_CATEGORY_ID,
    val channels: List<LiveTvChannelRowUi> = emptyList(),
    val searchQuery: String = "",
    val filterState: LiveTvFilterState = LiveTvFilterState(),
    val profileOptions: List<LiveTvProfileOption> = listOf(LiveTvProfileOption.ALL_ENABLED),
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
    )

    private val interactiveFilter = MutableStateFlow(LiveTvInteractiveFilter())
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

    val uiState: StateFlow<LiveTvUiState> = combine(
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
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = LiveTvUiState(),
    )

    fun selectCategory(categoryId: Long) {
        interactiveFilter.value = interactiveFilter.value.copy(categoryId = categoryId)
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

    fun hideChannel(channelId: Long) {
        viewModelScope.launch {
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
