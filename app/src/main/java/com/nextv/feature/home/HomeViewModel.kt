package com.nextv.feature.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nextv.core.crypto.VaultRepository
import com.nextv.core.network.SafeNetworkError
import com.nextv.data.db.dao.CategoryDao
import com.nextv.data.db.dao.ChannelDao
import com.nextv.data.db.dao.EpgProgramDao
import com.nextv.data.db.dao.IptvSourceDao
import com.nextv.data.db.dao.VodFavoriteDao
import com.nextv.data.db.dao.WatchProgressDao
import com.nextv.data.db.entity.ChannelEntity
import com.nextv.data.db.entity.EpgProgramEntity
import com.nextv.data.db.entity.VodFavoriteEntity
import com.nextv.data.db.entity.WatchProgressEntity
import com.nextv.data.db.entity.normalizeVodMediaType
import com.nextv.data.db.entity.vodMediaKey
import com.nextv.data.iptv.ActiveIptvFilter
import com.nextv.data.iptv.EpgQueryHelper
import com.nextv.data.metadata.TmdbApiClient
import com.nextv.data.metadata.TmdbGenreCatalog
import com.nextv.data.metadata.TmdbMediaSummaryDto
import com.nextv.data.metadata.WatchTrackingKeys
import com.nextv.data.metadata.WatchTrackingRepository
import com.nextv.feature.epg.EpgGridBuilder
import com.nextv.feature.vod.HomeMediaFilter
import com.nextv.feature.vod.VodFilterState
import com.nextv.feature.vod.VodSortOption
import com.nextv.feature.vod.extractReleaseYear
import com.nextv.feature.vod.formatTmdbRating
import com.nextv.player.PlaybackRequest
import com.nextv.player.SmartPlayCurtainUi
import com.nextv.player.SmartResolveOutcome
import com.nextv.player.SmartVodPlaybackResolver
import com.nextv.player.formatDurationMs
import com.nextv.player.ui.CurtainLoadStage
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.supervisorScope
import javax.inject.Inject

data class HomeLiveHero(
    val channel: ChannelEntity,
    val programTitle: String,
    val programDescription: String?,
    val timeRangeLabel: String?,
    val progressFraction: Float,
    val playbackRequest: PlaybackRequest.LiveChannel,
)

sealed interface HomeStreamingHero {
    data class ContinueWatching(
        val title: String,
        val subtitle: String,
        val mediaTypeLabel: String,
        val imageUrl: String?,
        val progressFraction: Float,
        val resumeLabel: String,
        val playbackRequest: PlaybackRequest.VodStream,
    ) : HomeStreamingHero

    data class TrendingSpotlight(
        val tmdbId: Long,
        val mediaType: String,
        val title: String,
        val overview: String,
        val mediaTypeLabel: String,
        val yearLabel: String?,
        val ratingLabel: String?,
        val imageUrl: String?,
        val playbackRequest: PlaybackRequest.VodStream,
    ) : HomeStreamingHero
}

data class HomeContinueWatchingItem(
    val mediaKey: String,
    val title: String,
    val subtitle: String,
    val mediaTypeLabel: String,
    val imageUrl: String?,
    val progressFraction: Float,
    val playbackRequest: PlaybackRequest.VodStream,
    val tmdbId: Int? = null,
    val newEpisodeCount: Int = 0,
)

data class HomeLiveChannelCard(
    val channel: ChannelEntity,
    val programTitle: String,
    val programSubtitle: String,
    val progressFraction: Float,
    val hasGuideData: Boolean,
    val playbackRequest: PlaybackRequest.LiveChannel,
)

data class HomeOnDemandItem(
    val key: String,
    val tmdbId: Long,
    val mediaType: String,
    val title: String,
    val mediaTypeLabel: String,
    val yearLabel: String?,
    val ratingLabel: String?,
    val posterUrl: String?,
    val backdropUrl: String?,
    val playbackRequest: PlaybackRequest.VodStream,
    val overview: String = "",
    val genreNames: List<String> = emptyList(),
    val rawRating: Double? = null,
    val progressFraction: Float = 0f,
    val isWatched: Boolean = false,
    val newEpisodeCount: Int = 0,
) {
    val favoriteKey: String
        get() = vodMediaKey(mediaType, tmdbId)
}

data class HomeEpgPreviewCell(
    val slotIndex: Int,
    val programTitle: String,
    val isLiveSlot: Boolean,
    val hasGuideData: Boolean,
)

data class HomeEpgPreviewRow(
    val channel: ChannelEntity,
    val cells: List<HomeEpgPreviewCell>,
)

data class HomeEpgPreview(
    val slotLabels: List<String> = emptyList(),
    val rows: List<HomeEpgPreviewRow> = emptyList(),
)

enum class HomeRowType {
    CONTINUE_WATCHING,
    TRENDING_RECOMMENDED,
    LIVE_IPTV,
    EPG_PREVIEW,
}

data class HomeUiState(
    val isIptvConfigured: Boolean = false,
    val hasTmdbKey: Boolean = false,
    val hasRealDebridToken: Boolean = false,
    val liveHero: HomeLiveHero? = null,
    val streamingHero: HomeStreamingHero? = null,
    val spotlightItem: HomeOnDemandItem? = null,
    val favoriteVodKeys: Set<String> = emptySet(),
    val watchedKeys: Set<String> = emptySet(),
    val unwatchedEpisodeCounts: Map<Int, Int> = emptyMap(),
    val rowOrder: List<HomeRowType> = listOf(
        HomeRowType.TRENDING_RECOMMENDED,
        HomeRowType.LIVE_IPTV,
        HomeRowType.EPG_PREVIEW,
    ),
    val continueWatchingItems: List<HomeContinueWatchingItem> = emptyList(),
    val nowOnAirChannels: List<HomeLiveChannelCard> = emptyList(),
    val onDemandItems: List<HomeOnDemandItem> = emptyList(),
    val filterState: VodFilterState = VodFilterState(),
    val isTmdbLoading: Boolean = false,
    val tmdbError: String? = null,
    val epgPreview: HomeEpgPreview = HomeEpgPreview(),
    val smartPlayCurtain: SmartPlayCurtainUi? = null,
    val pendingPlaybackRequest: PlaybackRequest.VodStream? = null,
    val pendingDetailFallback: Pair<Long, String>? = null,
)

private data class HomeTmdbCacheState(
    val keyFingerprint: String = "",
    val filterState: VodFilterState = VodFilterState(),
    val isLoading: Boolean = false,
    val errorMessage: String? = null,
    val items: List<HomeOnDemandItem> = emptyList(),
    val topMovieBackdropUrl: String? = null,
    val topMovieOverview: String? = null,
)

private data class HomeInteractiveOverlay(
    val tmdbState: HomeTmdbCacheState,
    val favorites: List<VodFavoriteEntity>,
    val selectedSpotlightKey: String?,
    val filterState: VodFilterState,
    val watchedKeys: Set<String> = emptySet(),
    val unwatchedEpisodeCounts: Map<Int, Int> = emptyMap(),
)

@HiltViewModel
class HomeViewModel internal constructor(
    channelDao: ChannelDao,
    epgProgramDao: EpgProgramDao,
    watchProgressDao: WatchProgressDao,
    private val vaultRepository: VaultRepository,
    private val tmdbApiClient: TmdbApiClient,
    private val epgQueryHelper: EpgQueryHelper,
    private val nowProvider: () -> Long,
    private val vodFavoriteDao: VodFavoriteDao? = null,
    private val categoryDao: CategoryDao? = null,
    iptvSourceDao: IptvSourceDao? = null,
    private val watchTrackingRepository: WatchTrackingRepository? = null,
    private val smartVodPlaybackResolver: SmartVodPlaybackResolver? = null,
) : ViewModel() {

    @Inject
    constructor(
        channelDao: ChannelDao,
        categoryDao: CategoryDao,
        iptvSourceDao: IptvSourceDao,
        epgProgramDao: EpgProgramDao,
        watchProgressDao: WatchProgressDao,
        vodFavoriteDao: VodFavoriteDao,
        vaultRepository: VaultRepository,
        tmdbApiClient: TmdbApiClient,
        epgQueryHelper: EpgQueryHelper,
        watchTrackingRepository: WatchTrackingRepository,
        smartVodPlaybackResolver: SmartVodPlaybackResolver,
    ) : this(
        channelDao = channelDao,
        epgProgramDao = epgProgramDao,
        watchProgressDao = watchProgressDao,
        vaultRepository = vaultRepository,
        tmdbApiClient = tmdbApiClient,
        epgQueryHelper = epgQueryHelper,
        nowProvider = System::currentTimeMillis,
        vodFavoriteDao = vodFavoriteDao,
        categoryDao = categoryDao,
        iptvSourceDao = iptvSourceDao,
        watchTrackingRepository = watchTrackingRepository,
        smartVodPlaybackResolver = smartVodPlaybackResolver,
    )

    private val tmdbCacheState = MutableStateFlow(HomeTmdbCacheState())
    private val selectedSpotlightKey = MutableStateFlow<String?>(null)
    private val activeFilterState = MutableStateFlow(VodFilterState())
    private val smartPlayCurtainFlow = MutableStateFlow<SmartPlayCurtainUi?>(null)
    private val pendingPlaybackFlow = MutableStateFlow<PlaybackRequest.VodStream?>(null)
    private val pendingDetailFallbackFlow = MutableStateFlow<Pair<Long, String>?>(null)
    private var fetchJob: Job? = null
    private var smartPlayJob: Job? = null

    init {
        viewModelScope.launch {
            vaultRepository.secrets
                .map { it.tmdbApiKey.trim() }
                .distinctUntilChanged()
                .collect { key ->
                    if (key.isEmpty()) {
                        fetchJob?.cancel()
                        tmdbCacheState.value = HomeTmdbCacheState(filterState = activeFilterState.value)
                    } else {
                        val filter = activeFilterState.value
                        val current = tmdbCacheState.value
                        if (current.keyFingerprint != key ||
                            current.filterState != filter ||
                            (current.items.isEmpty() && current.errorMessage != null)
                        ) {
                            launchFetch(apiKey = key, filter = filter)
                        }
                    }
                }
        }
        watchTrackingRepository?.let { repo ->
            viewModelScope.launch {
                combine(
                    vodFavoriteDao?.getAll() ?: flowOf(emptyList()),
                    watchProgressDao.getRecent(20),
                ) { favorites, progress ->
                    buildSet {
                        favorites.forEach { fav ->
                            if (fav.mediaType.equals("tv", ignoreCase = true) && fav.tmdbId > 0L) {
                                add(fav.tmdbId.toInt())
                            }
                        }
                        progress.forEach { prog ->
                            if (!prog.isCompleted &&
                                (prog.mediaType.equals("tv", ignoreCase = true) || prog.mediaType.equals("series", ignoreCase = true))
                            ) {
                                WatchTrackingKeys.parseSeriesTmdbId(prog.mediaKey)?.let { add(it) }
                            }
                        }
                    }
                }
                    .distinctUntilChanged()
                    .collect { seriesIds ->
                        if (seriesIds.isNotEmpty()) {
                            repo.refreshSeriesEpisodeCounts(seriesIds)
                        }
                    }
            }
        }
    }

    private val watchSignalsFlow = combine(
        watchTrackingRepository?.observeWatchedKeys() ?: flowOf(emptySet()),
        watchTrackingRepository?.observeUnwatchedEpisodeCounts() ?: flowOf(emptyMap()),
    ) { watchedKeys, unwatchedCounts ->
        watchedKeys to unwatchedCounts
    }

    private val localOverlayFlow = combine(
        tmdbCacheState,
        vodFavoriteDao?.getAll() ?: flowOf(emptyList()),
        selectedSpotlightKey,
        activeFilterState,
        watchSignalsFlow,
    ) { tmdbState, favorites, focusedKey, filterState, (watchedKeys, unwatchedCounts) ->
        HomeInteractiveOverlay(
            tmdbState = tmdbState,
            favorites = favorites,
            selectedSpotlightKey = focusedKey,
            filterState = filterState,
            watchedKeys = watchedKeys,
            unwatchedEpisodeCounts = unwatchedCounts,
        )
    }

    private val iptvScopeFlow = combine(
        iptvSourceDao?.getAll() ?: flowOf(emptyList()),
        categoryDao?.getAll() ?: flowOf(emptyList()),
    ) { sources, categories ->
        sources to categories
    }

    private val smartPlayOverlayFlow = combine(
        smartPlayCurtainFlow,
        pendingPlaybackFlow,
        pendingDetailFallbackFlow,
    ) { curtain, pendingReq, fallback ->
        Triple(curtain, pendingReq, fallback)
    }

    val uiState: StateFlow<HomeUiState> = combine(
        combine(
            combine(channelDao.getAll(), iptvScopeFlow) { rawChannels, (sources, categories) ->
                Triple(rawChannels, sources, categories)
            },
            smartPlayOverlayFlow,
        ) { iptvData, smartOverlay -> iptvData to smartOverlay },
        epgProgramDao.observeCount(),
        watchProgressDao.getRecent(5),
        vaultRepository.secrets,
        localOverlayFlow,
    ) { (iptvData, smartOverlay), _, recentProgress, secrets, overlay ->
        val (rawChannels, sources, categories) = iptvData
        val (smartCurtain, pendingReq, detailFallback) = smartOverlay
        val channels = ActiveIptvFilter.filter(
            sources = sources,
            categories = categories,
            channels = rawChannels,
            activeProfileId = secrets.activeIptvProfileId,
        ).channels
        val tmdbState = overlay.tmdbState
        val nowMs = nowProvider()
        val halfHourAnchor = EpgGridBuilder.floorToHalfHour(nowMs)
        val slotStarts = (0 until PREVIEW_SLOT_COUNT).map { index ->
            halfHourAnchor + (index * EpgGridBuilder.HALF_HOUR_MS)
        }
        val windowStart = slotStarts.first()
        val windowEnd = slotStarts.last() + EpgGridBuilder.HALF_HOUR_MS

        val prioritizedChannels = channels.sortedByDescending { it.isFavorite }
        val previewChannels = prioritizedChannels.take(MAX_CHANNEL_CARDS)
        val epgIds = previewChannels.mapNotNull { it.effectiveEpgChannelId }
        val programsByEpgId = if (epgIds.isEmpty()) {
            emptyMap()
        } else {
            epgQueryHelper.loadProgramsInWindow(
                epgChannelIds = epgIds,
                windowStartEpoch = windowStart,
                windowEndEpoch = windowEnd,
            )
        }

        val liveHero = previewChannels.firstOrNull()?.let { heroChannel ->
            val channelPrograms = heroChannel.effectiveEpgChannelId?.let { programsByEpgId[it].orEmpty() }.orEmpty()
            val activeProgram = findProgramAt(channelPrograms, nowMs)
            HomeLiveHero(
                channel = heroChannel,
                programTitle = activeProgram?.title ?: "Live Broadcast",
                programDescription = activeProgram?.description?.takeIf { it.isNotBlank() },
                timeRangeLabel = activeProgram?.let { EpgQueryHelper.formatClockRange(it.startEpoch, it.endEpoch) },
                progressFraction = activeProgram?.let {
                    EpgQueryHelper.computeElapsedProgress(it.startEpoch, it.endEpoch, nowMs)
                } ?: 0f,
                playbackRequest = PlaybackRequest.LiveChannel(
                    channelId = heroChannel.id,
                    streamUrl = heroChannel.streamUrl,
                    channelName = heroChannel.effectiveName,
                    logoUrl = heroChannel.logoUrl,
                    currentProgramTitle = activeProgram?.title,
                ),
            )
        }

        val progressByCanonicalKey = buildProgressMap(recentProgress)
        val watchedKeys = overlay.watchedKeys
        val unwatchedCounts = overlay.unwatchedEpisodeCounts
        val enrichedItems = tmdbState.items.map { item ->
            val progress = progressByCanonicalKey[item.key]
                ?: progressByCanonicalKey[item.favoriteKey]
                ?: 0f
            val isWatched = item.mediaType == "movie" && WatchTrackingKeys.movieKey(item.tmdbId) in watchedKeys
            val newEpCount = if (item.mediaType == "tv") unwatchedCounts[item.tmdbId.toInt()] ?: 0 else 0
            item.copy(
                progressFraction = progress,
                isWatched = isWatched,
                newEpisodeCount = newEpCount,
            )
        }

        val spotlightItem = enrichedItems.firstOrNull { it.key == overlay.selectedSpotlightKey }
            ?: enrichedItems.firstOrNull()

        val streamingHero = buildStreamingHero(
            recentProgress = recentProgress.firstOrNull(),
            tmdbState = tmdbState,
            items = enrichedItems,
        )

        val continueWatchingItems = recentProgress
            .filterNot { it.isCompleted }
            .map { entity -> toContinueWatchingItem(entity, unwatchedCounts) }

        val rowOrder = buildList {
            if (continueWatchingItems.isNotEmpty()) {
                add(HomeRowType.CONTINUE_WATCHING)
            }
            add(HomeRowType.TRENDING_RECOMMENDED)
            add(HomeRowType.LIVE_IPTV)
            add(HomeRowType.EPG_PREVIEW)
        }

        val nowOnAir = previewChannels.map { channel ->
            val channelPrograms = channel.effectiveEpgChannelId?.let { programsByEpgId[it].orEmpty() }.orEmpty()
            val activeProgram = findProgramAt(channelPrograms, nowMs)
            val progress = activeProgram?.let {
                EpgQueryHelper.computeElapsedProgress(it.startEpoch, it.endEpoch, nowMs)
            } ?: 0f
            val subtitle = activeProgram?.description?.takeIf { it.isNotBlank() }
                ?: activeProgram?.let { EpgQueryHelper.formatClockRange(it.startEpoch, it.endEpoch) }
                ?: "No guide data"

            HomeLiveChannelCard(
                channel = channel,
                programTitle = activeProgram?.title ?: "Live Stream",
                programSubtitle = subtitle,
                progressFraction = progress,
                hasGuideData = activeProgram != null,
                playbackRequest = PlaybackRequest.LiveChannel(
                    channelId = channel.id,
                    streamUrl = channel.streamUrl,
                    channelName = channel.effectiveName,
                    logoUrl = channel.logoUrl,
                    currentProgramTitle = activeProgram?.title,
                ),
            )
        }

        val epgPreviewRows = prioritizedChannels.take(PREVIEW_CHANNEL_COUNT).map { channel ->
            val channelPrograms = channel.effectiveEpgChannelId?.let { programsByEpgId[it].orEmpty() }.orEmpty()
            val cells = slotStarts.mapIndexed { idx, slotStart ->
                val slotEnd = slotStart + EpgGridBuilder.HALF_HOUR_MS
                val overlapping = channelPrograms.firstOrNull { prog ->
                    prog.endEpoch > slotStart && prog.startEpoch < slotEnd
                }
                HomeEpgPreviewCell(
                    slotIndex = idx,
                    programTitle = overlapping?.title?.ifBlank { EpgGridBuilder.NO_GUIDE_TITLE }
                        ?: EpgGridBuilder.NO_GUIDE_TITLE,
                    isLiveSlot = nowMs in slotStart until slotEnd,
                    hasGuideData = overlapping != null,
                )
            }
            HomeEpgPreviewRow(channel = channel, cells = cells)
        }

        HomeUiState(
            isIptvConfigured = secrets.isIptvConfigured,
            hasTmdbKey = secrets.hasTmdbApiKey,
            hasRealDebridToken = secrets.hasRealDebridToken,
            liveHero = liveHero,
            streamingHero = streamingHero,
            spotlightItem = spotlightItem,
            favoriteVodKeys = overlay.favorites.mapTo(HashSet(overlay.favorites.size)) { it.mediaKey },
            watchedKeys = watchedKeys,
            unwatchedEpisodeCounts = unwatchedCounts,
            rowOrder = rowOrder,
            continueWatchingItems = continueWatchingItems,
            nowOnAirChannels = nowOnAir,
            onDemandItems = enrichedItems,
            filterState = overlay.filterState,
            isTmdbLoading = tmdbState.isLoading,
            tmdbError = tmdbState.errorMessage,
            epgPreview = HomeEpgPreview(
                slotLabels = slotStarts.map { EpgQueryHelper.formatClock(it) },
                rows = epgPreviewRows,
            ),
            smartPlayCurtain = smartCurtain,
            pendingPlaybackRequest = pendingReq,
            pendingDetailFallback = detailFallback,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = HomeUiState(),
    )

    fun selectSpotlight(itemKey: String) {
        if (selectedSpotlightKey.value != itemKey) {
            selectedSpotlightKey.value = itemKey
        }
    }

    fun smartPlaySpotlight(item: HomeOnDemandItem) {
        val resolver = smartVodPlaybackResolver
        if (resolver == null) {
            pendingDetailFallbackFlow.value = item.tmdbId to item.mediaType
            return
        }
        smartPlayJob?.cancel()
        smartPlayJob = viewModelScope.launch {
            if (!resolver.isSmartPlayEnabled()) {
                pendingDetailFallbackFlow.value = item.tmdbId to item.mediaType
                return@launch
            }
            smartPlayCurtainFlow.value = SmartPlayCurtainUi(
                title = item.title,
                backdropUrl = item.backdropUrl ?: item.posterUrl,
                stage = CurtainLoadStage.FINDING_BEST_SOURCE,
            )
            val outcome = resolver.resolveForSpotlight(
                tmdbId = item.tmdbId,
                mediaType = item.mediaType,
                title = item.title,
                posterUrl = item.posterUrl,
                backdropUrl = item.backdropUrl,
                onStage = { stage ->
                    smartPlayCurtainFlow.value = smartPlayCurtainFlow.value?.copy(stage = stage)
                },
            )
            smartPlayCurtainFlow.value = null
            when (outcome) {
                is SmartResolveOutcome.Ready -> pendingPlaybackFlow.value = outcome.request
                is SmartResolveOutcome.FallbackNeeded -> pendingDetailFallbackFlow.value = item.tmdbId to item.mediaType
            }
        }
    }

    fun cancelSmartPlay() {
        smartPlayJob?.cancel()
        smartPlayJob = null
        smartPlayCurtainFlow.value = null
    }

    fun consumePendingPlaybackRequest() {
        pendingPlaybackFlow.value = null
    }

    fun consumePendingDetailFallback() {
        pendingDetailFallbackFlow.value = null
    }

    fun applyFilter(filter: VodFilterState) {
        val current = activeFilterState.value
        val tmdbCurrent = tmdbCacheState.value
        if (current == filter && tmdbCurrent.items.isNotEmpty() && tmdbCurrent.errorMessage == null) {
            return
        }
        activeFilterState.value = filter
        selectedSpotlightKey.value = null
        viewModelScope.launch {
            val key = vaultRepository.currentSecrets().tmdbApiKey.trim()
            if (key.isNotEmpty()) {
                launchFetch(apiKey = key, filter = filter)
            }
        }
    }

    fun resetFilter() {
        applyFilter(VodFilterState())
    }

    fun retryTmdbFetch() {
        viewModelScope.launch {
            val key = vaultRepository.currentSecrets().tmdbApiKey.trim()
            if (key.isNotEmpty()) {
                launchFetch(apiKey = key, filter = activeFilterState.value)
            }
        }
    }

    fun toggleWatchlist(item: HomeOnDemandItem) {
        val dao = vodFavoriteDao ?: return
        val favKey = item.favoriteKey
        viewModelScope.launch {
            val existing = dao.getByMediaKey(favKey)
            if (existing != null) {
                dao.deleteByMediaKey(favKey)
            } else {
                dao.upsert(
                    VodFavoriteEntity(
                        mediaKey = favKey,
                        tmdbId = item.tmdbId,
                        mediaType = normalizeVodMediaType(item.mediaType),
                        title = item.title,
                        posterUrl = item.posterUrl,
                        backdropUrl = item.backdropUrl,
                        releaseYear = item.yearLabel,
                        rating = item.rawRating,
                        addedAtEpoch = nowProvider(),
                    ),
                )
            }
        }
    }

    private fun launchFetch(
        apiKey: String,
        filter: VodFilterState,
    ) {
        fetchJob?.cancel()
        fetchJob = viewModelScope.launch {
            fetchCatalog(apiKey = apiKey, filter = filter)
        }
    }

    private suspend fun fetchCatalog(
        apiKey: String,
        filter: VodFilterState,
    ) {
        tmdbCacheState.value = HomeTmdbCacheState(
            keyFingerprint = apiKey,
            filterState = filter,
            isLoading = true,
        )
        try {
            val needMovies = filter.mediaFilter != HomeMediaFilter.SERIES
            val needTv = filter.mediaFilter != HomeMediaFilter.MOVIES
            val genreOption = filter.selectedGenreOption()
            val useDiscover = !filter.genreLabel.equals("All", ignoreCase = true) ||
                filter.minRating != null ||
                filter.sort == VodSortOption.NEWEST ||
                filter.sort == VodSortOption.MOST_VOTED

            val (movieDtos, tvDtos) = supervisorScope {
                val moviesDeferred = if (needMovies) {
                    async {
                        if (useDiscover) {
                            tmdbApiClient.discoverMovies(
                                apiKeyOrToken = apiKey,
                                sortBy = filter.sort.movieDiscoverSort,
                                genreId = genreOption.movieGenreId,
                                minRating = filter.minRating,
                                page = 1,
                            ).results
                        } else {
                            when (filter.sort) {
                                VodSortOption.TRENDING -> tmdbApiClient.getTrendingMovies(apiKey, page = 1).results
                                VodSortOption.POPULAR -> tmdbApiClient.getPopularMovies(apiKey, page = 1).results
                                VodSortOption.TOP_RATED -> tmdbApiClient.getTopRatedMovies(apiKey, page = 1).results
                                VodSortOption.NEWEST,
                                VodSortOption.MOST_VOTED,
                                -> tmdbApiClient.discoverMovies(
                                    apiKeyOrToken = apiKey,
                                    sortBy = filter.sort.movieDiscoverSort,
                                    page = 1,
                                ).results
                            }
                        }
                    }
                } else {
                    null
                }

                val tvDeferred = if (needTv) {
                    async {
                        if (useDiscover) {
                            tmdbApiClient.discoverTv(
                                apiKeyOrToken = apiKey,
                                sortBy = filter.sort.tvDiscoverSort,
                                genreId = genreOption.tvGenreId,
                                minRating = filter.minRating,
                                page = 1,
                            ).results
                        } else {
                            when (filter.sort) {
                                VodSortOption.TRENDING -> tmdbApiClient.getTrendingTv(apiKey, page = 1).results
                                VodSortOption.POPULAR -> tmdbApiClient.getPopularTv(apiKey, page = 1).results
                                VodSortOption.TOP_RATED -> tmdbApiClient.getTopRatedTv(apiKey, page = 1).results
                                VodSortOption.NEWEST,
                                VodSortOption.MOST_VOTED,
                                -> tmdbApiClient.discoverTv(
                                    apiKeyOrToken = apiKey,
                                    sortBy = filter.sort.tvDiscoverSort,
                                    page = 1,
                                ).results
                            }
                        }
                    }
                } else {
                    null
                }

                val resolvedMovies = moviesDeferred?.await().orEmpty()
                val resolvedTv = tvDeferred?.await().orEmpty()
                resolvedMovies to resolvedTv
            }

            val mergedItems = when {
                needMovies && needTv -> {
                    val mappedMovies = movieDtos.map { toOnDemandItem(it, isSeries = false) }
                    val mappedTv = tvDtos.map { toOnDemandItem(it, isSeries = true) }
                    interleave(mappedMovies, mappedTv).take(MAX_ONDEMAND_CARDS)
                }

                needMovies -> movieDtos.take(MAX_ONDEMAND_CARDS).map { toOnDemandItem(it, isSeries = false) }
                else -> tvDtos.take(MAX_ONDEMAND_CARDS).map { toOnDemandItem(it, isSeries = true) }
            }

            val spotlightMovie = movieDtos.firstOrNull() ?: tvDtos.firstOrNull()

            if (activeFilterState.value == filter) {
                tmdbCacheState.value = HomeTmdbCacheState(
                    keyFingerprint = apiKey,
                    filterState = filter,
                    isLoading = false,
                    errorMessage = null,
                    items = mergedItems,
                    topMovieBackdropUrl = spotlightMovie?.backdropUrl ?: spotlightMovie?.posterUrl,
                    topMovieOverview = spotlightMovie?.overview,
                )
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            if (activeFilterState.value == filter) {
                tmdbCacheState.value = HomeTmdbCacheState(
                    keyFingerprint = apiKey,
                    filterState = filter,
                    isLoading = false,
                    errorMessage = SafeNetworkError.summarize(t),
                    items = emptyList(),
                )
            }
        }
    }

    private fun buildProgressMap(recentProgress: List<WatchProgressEntity>): Map<String, Float> {
        val result = HashMap<String, Float>(recentProgress.size * 2)
        recentProgress.forEach { entity ->
            if (entity.durationMs > 0L) {
                val fraction = (entity.positionMs.toFloat() / entity.durationMs.toFloat()).coerceIn(0f, 1f)
                result[entity.mediaKey] = fraction
                canonicalKeyForProgress(entity.mediaKey)?.let { canonical ->
                    result.putIfAbsent(canonical, fraction)
                    result.putIfAbsent("tmdb:$canonical", fraction)
                }
            }
        }
        return result
    }

    private fun canonicalKeyForProgress(rawKey: String): String? {
        val parts = rawKey.trim().split(':').filter { it.isNotEmpty() }
        val (typePart, idPart) = when {
            parts.size >= 3 && parts[0].equals("tmdb", ignoreCase = true) -> parts[1] to parts[2]
            parts.size >= 2 -> parts[0] to parts[1]
            else -> return null
        }
        val id = idPart.toLongOrNull() ?: return null
        return vodMediaKey(typePart, id)
    }

    private fun toContinueWatchingItem(
        entity: WatchProgressEntity,
        unwatchedCounts: Map<Int, Int>,
    ): HomeContinueWatchingItem {
        val progressFraction = if (entity.durationMs > 0L) {
            (entity.positionMs.toFloat() / entity.durationMs.toFloat()).coerceIn(0f, 1f)
        } else {
            0.15f
        }
        val remainingLabel = if (entity.durationMs > entity.positionMs) {
            val leftMin = ((entity.durationMs - entity.positionMs) / 60_000L).coerceAtLeast(1L)
            "${leftMin}m left"
        } else {
            "Resume ${formatDurationMs(entity.positionMs)}"
        }
        val episodeCoords = WatchTrackingKeys.parseEpisodeCoords(entity.mediaKey)
        val seriesTmdbId = episodeCoords?.first ?: WatchTrackingKeys.parseSeriesTmdbId(entity.mediaKey)
        val isSeries = episodeCoords != null ||
            entity.mediaType.equals("tv", ignoreCase = true) ||
            entity.mediaType.equals("series", ignoreCase = true)
        val subtitle = if (episodeCoords != null) {
            "S%02d E%02d • %s".format(episodeCoords.second, episodeCoords.third, remainingLabel)
        } else {
            remainingLabel
        }
        val newEpisodeCount = if (isSeries && seriesTmdbId != null) {
            unwatchedCounts[seriesTmdbId] ?: 0
        } else {
            0
        }
        return HomeContinueWatchingItem(
            mediaKey = entity.mediaKey,
            title = entity.title,
            subtitle = subtitle,
            mediaTypeLabel = entity.mediaType.uppercase().ifBlank { "VOD" },
            imageUrl = entity.posterUrl,
            progressFraction = progressFraction,
            playbackRequest = PlaybackRequest.VodStream(
                mediaKey = entity.mediaKey,
                title = entity.title,
                streamUrl = "",
                posterUrl = entity.posterUrl,
                backdropUrl = entity.posterUrl,
                resumePositionMs = entity.positionMs,
                mediaType = entity.mediaType,
            ),
            tmdbId = seriesTmdbId,
            newEpisodeCount = newEpisodeCount,
        )
    }

    private fun buildStreamingHero(
        recentProgress: WatchProgressEntity?,
        tmdbState: HomeTmdbCacheState,
        items: List<HomeOnDemandItem>,
    ): HomeStreamingHero? {
        if (recentProgress != null) {
            val progressFraction = if (recentProgress.durationMs > 0L) {
                (recentProgress.positionMs.toFloat() / recentProgress.durationMs.toFloat()).coerceIn(0f, 1f)
            } else {
                0.15f
            }
            val resumeFormatted = formatDurationMs(recentProgress.positionMs)
            val durationFormatted = if (recentProgress.durationMs > 0L) {
                " / ${formatDurationMs(recentProgress.durationMs)}"
            } else {
                ""
            }
            return HomeStreamingHero.ContinueWatching(
                title = recentProgress.title,
                subtitle = "Resume $resumeFormatted$durationFormatted",
                mediaTypeLabel = recentProgress.mediaType.uppercase().ifBlank { "VOD" },
                imageUrl = recentProgress.posterUrl,
                progressFraction = progressFraction,
                resumeLabel = "Continue Watching",
                playbackRequest = PlaybackRequest.VodStream(
                    mediaKey = recentProgress.mediaKey,
                    title = recentProgress.title,
                    streamUrl = "",
                    posterUrl = recentProgress.posterUrl,
                    backdropUrl = recentProgress.posterUrl,
                    resumePositionMs = recentProgress.positionMs,
                ),
            )
        }

        val spotlight = items.firstOrNull() ?: return null
        return HomeStreamingHero.TrendingSpotlight(
            tmdbId = spotlight.tmdbId,
            mediaType = spotlight.mediaType,
            title = spotlight.title,
            overview = tmdbState.topMovieOverview?.takeIf { it.isNotBlank() }
                ?: spotlight.overview.takeIf { it.isNotBlank() }
                ?: "Trending on TMDB this week. Select to view details and resolve Debrid streams.",
            mediaTypeLabel = spotlight.mediaTypeLabel,
            yearLabel = spotlight.yearLabel,
            ratingLabel = spotlight.ratingLabel,
            imageUrl = tmdbState.topMovieBackdropUrl ?: spotlight.backdropUrl ?: spotlight.posterUrl,
            playbackRequest = spotlight.playbackRequest,
        )
    }

    private fun toOnDemandItem(
        dto: TmdbMediaSummaryDto,
        isSeries: Boolean,
    ): HomeOnDemandItem {
        val typeTag = if (isSeries) "SERIES" else "MOVIE"
        val normalizedType = if (isSeries) "tv" else "movie"
        val cleanTitle = dto.displayTitle.ifBlank { "Untitled" }
        val year = extractReleaseYear(dto.releaseDate ?: dto.firstAirDate)
        val rating = formatTmdbRating(dto.voteAverage)
        val mediaKey = if (isSeries) "tmdb:tv:${dto.id}" else "tmdb:movie:${dto.id}"
        return HomeOnDemandItem(
            key = mediaKey,
            tmdbId = dto.id,
            mediaType = normalizedType,
            title = cleanTitle,
            mediaTypeLabel = typeTag,
            yearLabel = year,
            ratingLabel = rating,
            posterUrl = dto.posterUrl,
            backdropUrl = dto.backdropUrl,
            playbackRequest = PlaybackRequest.VodStream(
                mediaKey = mediaKey,
                title = cleanTitle,
                streamUrl = "",
                posterUrl = dto.posterUrl,
                backdropUrl = dto.backdropUrl,
                resumePositionMs = 0L,
                mediaType = normalizedType,
            ),
            overview = dto.overview?.trim().orEmpty(),
            genreNames = TmdbGenreCatalog.resolveGenreNames(dto.genreIds),
            rawRating = dto.voteAverage.takeIf { it > 0.0 },
        )
    }

    private fun findProgramAt(
        programs: List<EpgProgramEntity>,
        nowMs: Long,
    ): EpgProgramEntity? = programs.firstOrNull { nowMs in it.startEpoch until it.endEpoch }

    private fun <T> interleave(first: List<T>, second: List<T>): List<T> {
        val maxLen = maxOf(first.size, second.size)
        val merged = ArrayList<T>(first.size + second.size)
        for (i in 0 until maxLen) {
            if (i < first.size) merged.add(first[i])
            if (i < second.size) merged.add(second[i])
        }
        return merged
    }

    private companion object {
        const val MAX_CHANNEL_CARDS = 12
        const val MAX_ONDEMAND_CARDS = 16
        const val PREVIEW_SLOT_COUNT = 3
        const val PREVIEW_CHANNEL_COUNT = 4
    }
}
