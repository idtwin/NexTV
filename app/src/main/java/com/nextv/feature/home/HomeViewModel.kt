package com.nextv.feature.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nextv.core.crypto.VaultRepository
import com.nextv.core.network.SafeNetworkError
import com.nextv.data.cache.HomeCatalogSnapshot
import com.nextv.data.cache.MAX_SNAPSHOT_HOME_ITEMS
import com.nextv.data.cache.StartupConfigFingerprint
import com.nextv.data.cache.StartupSnapshotCache
import com.nextv.data.cache.WarmHomeCatalog
import com.nextv.data.cache.WarmTabStateStore
import com.nextv.data.cache.toCachedBecauseYouWatchedRow
import com.nextv.data.cache.toCachedVodCard
import com.nextv.data.db.dao.AddonDao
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
import com.nextv.data.db.entity.vodEpisodeWatchlistKey
import com.nextv.data.db.entity.vodMediaKey
import com.nextv.data.iptv.ActiveIptvFilter
import com.nextv.data.iptv.EpgQueryHelper
import com.nextv.data.metadata.TmdbApiClient
import com.nextv.data.metadata.TmdbGenreCatalog
import com.nextv.data.metadata.TmdbMediaSummaryDto
import com.nextv.data.metadata.WatchTrackingKeys
import com.nextv.data.metadata.WatchTrackingRepository
import com.nextv.feature.vod.extractReleaseYear
import com.nextv.feature.vod.formatTmdbRating
import com.nextv.player.PlaybackRequest
import com.nextv.player.SmartPlayCurtainUi
import com.nextv.player.SmartResolveOutcome
import com.nextv.player.SmartVodPlaybackResolver
import com.nextv.player.ui.CurtainLoadStage
import com.nextv.ui.components.VodQuickActionTarget
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.withContext
import javax.inject.Inject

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
    val mediaType: String = "movie",
    val backdropUrl: String? = null,
    val clearLogoUrl: String? = null,
    val seasonNumber: Int? = null,
    val episodeNumber: Int? = null,
    val positionMs: Long = 0L,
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

enum class HomeRowType {
    CONTINUE_WATCHING,
    QUICK_JUMP_LIVE,
    TOP_TEN,
    NEW_EPISODES,
    BECAUSE_YOU_WATCHED,
}

data class HomeUiState(
    val isIptvConfigured: Boolean = false,
    val hasTmdbKey: Boolean = false,
    val hasRealDebridToken: Boolean = false,
    val spotlightItems: List<HomeOnDemandItem> = emptyList(),
    val spotlightItem: HomeOnDemandItem? = null,
    val heroClearLogos: Map<String, String?> = emptyMap(),
    val favoriteVodKeys: Set<String> = emptySet(),
    val watchedKeys: Set<String> = emptySet(),
    val unwatchedEpisodeCounts: Map<Int, Int> = emptyMap(),
    val rowOrder: List<HomeRowType> = emptyList(),
    val shelfRows: List<HomeShelfRow> = emptyList(),
    val continueWatchingItems: List<HomeContinueWatchingItem> = emptyList(),
    val quickJumpLiveChannels: List<HomeLiveChannelCard> = emptyList(),
    val nowOnAirChannels: List<HomeLiveChannelCard> = emptyList(),
    val topTenItems: List<HomeOnDemandItem> = emptyList(),
    val newEpisodeItems: List<HomeOnDemandItem> = emptyList(),
    val becauseYouWatchedRows: List<HomeBecauseYouWatchedRow> = emptyList(),
    val onDemandItems: List<HomeOnDemandItem> = emptyList(),
    val isTmdbLoading: Boolean = false,
    val tmdbError: String? = null,
    val smartPlayCurtain: SmartPlayCurtainUi? = null,
    val pendingPlaybackRequest: PlaybackRequest.VodStream? = null,
    val pendingDetailFallback: Pair<Long, String>? = null,
    val pendingPickerDetail: Pair<Long, String>? = null,
)

private data class ContinueWatchingArtwork(
    val clearLogoUrl: String? = null,
    val backdropUrl: String? = null,
)

private data class HomeTmdbCacheState(
    val keyFingerprint: String = "",
    val configFingerprint: String = "",
    val cachedAtEpochMs: Long = 0L,
    val isLoading: Boolean = false,
    val errorMessage: String? = null,
    val items: List<HomeOnDemandItem> = emptyList(),
    val spotlightItems: List<HomeOnDemandItem> = emptyList(),
    val topTenItems: List<HomeOnDemandItem> = emptyList(),
    val topMovieBackdropUrl: String? = null,
    val topMovieOverview: String? = null,
)

private data class HomeConfigKey(
    val tmdbApiKey: String,
    val configFingerprint: String,
)

private data class WatchAndArtworkSignals(
    val watchedKeys: Set<String> = emptySet(),
    val unwatchedEpisodeCounts: Map<Int, Int> = emptyMap(),
    val continueWatchingArtwork: Map<String, ContinueWatchingArtwork> = emptyMap(),
    val heroClearLogos: Map<String, String?> = emptyMap(),
    val becauseYouWatchedBySeed: Map<String, HomeBecauseYouWatchedRow> = emptyMap(),
)

private data class HomeInteractiveOverlay(
    val tmdbState: HomeTmdbCacheState,
    val favorites: List<VodFavoriteEntity>,
    val selectedSpotlightKey: String?,
    val recentLiveChannelIds: List<Long>,
    val signals: WatchAndArtworkSignals,
)

private data class SmartPlayOverlayState(
    val curtain: SmartPlayCurtainUi? = null,
    val pendingPlaybackRequest: PlaybackRequest.VodStream? = null,
    val pendingDetailFallback: Pair<Long, String>? = null,
    val pendingPickerDetail: Pair<Long, String>? = null,
)

private data class HomeIptvSnapshot(
    val channels: List<ChannelEntity>,
    val sources: List<com.nextv.data.db.entity.IptvSourceEntity>,
    val categories: List<com.nextv.data.db.entity.CategoryEntity>,
    val epgCount: Int,
)

@HiltViewModel
class HomeViewModel internal constructor(
    channelDao: ChannelDao,
    epgProgramDao: EpgProgramDao,
    private val watchProgressDao: WatchProgressDao,
    private val vaultRepository: VaultRepository,
    private val tmdbApiClient: TmdbApiClient,
    private val epgQueryHelper: EpgQueryHelper,
    private val nowProvider: () -> Long,
    private val vodFavoriteDao: VodFavoriteDao? = null,
    private val categoryDao: CategoryDao? = null,
    iptvSourceDao: IptvSourceDao? = null,
    private val watchTrackingRepository: WatchTrackingRepository? = null,
    private val smartVodPlaybackResolver: SmartVodPlaybackResolver? = null,
    private val startupSnapshotCache: StartupSnapshotCache? = null,
    private val warmTabStateStore: WarmTabStateStore? = null,
    private val addonDao: AddonDao? = null,
) : ViewModel() {

    private val iptvSourceDaoRef: IptvSourceDao? = iptvSourceDao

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
        startupSnapshotCache: StartupSnapshotCache,
        warmTabStateStore: WarmTabStateStore,
        addonDao: AddonDao,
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
        startupSnapshotCache = startupSnapshotCache,
        warmTabStateStore = warmTabStateStore,
        addonDao = addonDao,
    )

    private val initialWarmCatalog = warmTabStateStore?.getHomeCatalog()
    private val tmdbCacheState = MutableStateFlow(
        if (initialWarmCatalog != null && initialWarmCatalog.items.isNotEmpty()) {
            val spotlight = initialWarmCatalog.spotlightItems.ifEmpty {
                deriveSpotlightItems(initialWarmCatalog.items)
            }
            val topTen = initialWarmCatalog.topTenItems.ifEmpty {
                deriveTopTenItems(initialWarmCatalog.items)
            }
            HomeTmdbCacheState(
                configFingerprint = initialWarmCatalog.configFingerprint,
                cachedAtEpochMs = initialWarmCatalog.cachedAtEpochMs,
                isLoading = false,
                errorMessage = null,
                items = initialWarmCatalog.items,
                spotlightItems = spotlight,
                topTenItems = topTen,
                topMovieBackdropUrl = initialWarmCatalog.topMovieBackdropUrl,
                topMovieOverview = initialWarmCatalog.topMovieOverview,
            )
        } else {
            HomeTmdbCacheState()
        },
    )
    private val selectedSpotlightKey = MutableStateFlow<String?>(null)
    private val recentLiveChannelIdsFlow = MutableStateFlow<List<Long>>(emptyList())
    private val smartPlayCurtainFlow = MutableStateFlow<SmartPlayCurtainUi?>(null)
    private val pendingPlaybackFlow = MutableStateFlow<PlaybackRequest.VodStream?>(null)
    private val pendingDetailFallbackFlow = MutableStateFlow<Pair<Long, String>?>(null)
    private val pendingPickerDetailFlow = MutableStateFlow<Pair<Long, String>?>(null)
    private val continueWatchingArtworkFlow = MutableStateFlow(
        warmTabStateStore?.getContinueWatchingArtwork()?.mapValues { (_, pair) ->
            ContinueWatchingArtwork(clearLogoUrl = pair.first, backdropUrl = pair.second)
        } ?: emptyMap(),
    )
    private val heroClearLogosFlow = MutableStateFlow<Map<String, String?>>(
        initialWarmCatalog?.clearLogosByKey?.toMap() ?: emptyMap(),
    )
    private val becauseYouWatchedBySeedFlow = MutableStateFlow<Map<String, HomeBecauseYouWatchedRow>>(
        initialWarmCatalog?.becauseYouWatchedRows
            ?.associateBy { canonicalVodKey(it.seedMediaType, it.seedTmdbId) }
            ?: emptyMap(),
    )
    @Volatile
    private var currentConfigFingerprint: String = initialWarmCatalog?.configFingerprint.orEmpty()
    private var fetchJob: Job? = null
    private var bywFetchJob: Job? = null
    private var smartPlayJob: Job? = null
    private var artworkJob: Job? = null
    private var persistJob: Job? = null
    private val clearLogoInFlightKeys = HashSet<String>()

    init {
        viewModelScope.launch {
            combine(
                vaultRepository.secrets,
                vaultRepository.playbackPrefs.map { it.vodBrowseRows }.distinctUntilChanged(),
                addonDao?.getEnabled() ?: flowOf(emptyList()),
                iptvSourceDaoRef?.getAll() ?: flowOf(emptyList()),
            ) { secrets, browseRows, enabledAddons, sources ->
                val fingerprint = StartupConfigFingerprint.fromSecrets(
                    secrets = secrets,
                    enabledAddonManifestUrls = if (addonDao != null) {
                        enabledAddons.map { it.manifestUrl }
                    } else {
                        null
                    },
                    roomSourceKeys = if (iptvSourceDaoRef != null) {
                        sources.map { "${it.id}:${it.profileId.orEmpty()}:${it.type}:${it.isEnabled}" }
                    } else {
                        null
                    },
                    vodBrowseRows = browseRows,
                )
                HomeConfigKey(
                    tmdbApiKey = secrets.tmdbApiKey.trim(),
                    configFingerprint = fingerprint,
                )
            }
                .flowOn(Dispatchers.Default)
                .distinctUntilChanged()
                .collect { config ->
                    val key = config.tmdbApiKey
                    val fingerprint = config.configFingerprint
                    warmTabStateStore?.invalidateIfFingerprintChanged(fingerprint)
                    val prevFingerprint = currentConfigFingerprint
                    currentConfigFingerprint = fingerprint
                    if (key.isEmpty()) {
                        fetchJob?.cancel()
                        bywFetchJob?.cancel()
                        becauseYouWatchedBySeedFlow.value = emptyMap()
                        heroClearLogosFlow.value = emptyMap()
                        tmdbCacheState.value = HomeTmdbCacheState(configFingerprint = fingerprint)
                    } else {
                        hydrateDefaultAndRevalidate(
                            apiKey = key,
                            configFingerprint = fingerprint,
                            previousFingerprint = prevFingerprint,
                        )
                    }
                }
        }

        viewModelScope.launch {
            combine(
                vaultRepository.secrets.map { it.tmdbApiKey.trim() }.distinctUntilChanged(),
                watchProgressDao.getRecent(MAX_WATCH_HISTORY_LIMIT)
                    .map { selectBecauseYouWatchedSeeds(it) }
                    .distinctUntilChanged(),
            ) { apiKey, seeds -> apiKey to seeds }
                .flowOn(Dispatchers.Default)
                .distinctUntilChanged()
                .collect { (apiKey, seeds) ->
                    if (apiKey.isEmpty() || seeds.isEmpty()) {
                        bywFetchJob?.cancel()
                        if (apiKey.isEmpty() && becauseYouWatchedBySeedFlow.value.isNotEmpty()) {
                            becauseYouWatchedBySeedFlow.value = emptyMap()
                        }
                        return@collect
                    }
                    refreshBecauseYouWatched(apiKey = apiKey, seeds = seeds)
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
        continueWatchingArtworkFlow,
        heroClearLogosFlow,
        becauseYouWatchedBySeedFlow,
    ) { watchedKeys, unwatchedCounts, cwArtwork, heroLogos, bywBySeed ->
        WatchAndArtworkSignals(
            watchedKeys = watchedKeys,
            unwatchedEpisodeCounts = unwatchedCounts,
            continueWatchingArtwork = cwArtwork,
            heroClearLogos = heroLogos,
            becauseYouWatchedBySeed = bywBySeed,
        )
    }

    private val combinedRecentLiveChannelIdsFlow = combine(
        recentLiveChannelIdsFlow,
        warmTabStateStore?.liveTvBrowseStateFlow?.map { listOfNotNull(it.lastFocusedChannelId) }
            ?.distinctUntilChanged()
            ?: flowOf(emptyList()),
    ) { homeRecent, liveTvLast ->
        buildList {
            addAll(homeRecent)
            liveTvLast.forEach { id ->
                if (id > 0L && id !in this) add(id)
            }
        }
    }

    private val localOverlayFlow = combine(
        tmdbCacheState,
        vodFavoriteDao?.getAll() ?: flowOf(emptyList()),
        selectedSpotlightKey,
        combinedRecentLiveChannelIdsFlow,
        watchSignalsFlow,
    ) { tmdbState, favorites, focusedKey, recentChannelIds, signals ->
        HomeInteractiveOverlay(
            tmdbState = tmdbState,
            favorites = favorites,
            selectedSpotlightKey = focusedKey,
            recentLiveChannelIds = recentChannelIds,
            signals = signals,
        )
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private val iptvDataFlow = combine(
        iptvSourceDao?.getAll() ?: flowOf(emptyList()),
        categoryDao?.getAll() ?: flowOf(emptyList()),
        vaultRepository.secrets.map { it.activeIptvProfileId }.distinctUntilChanged(),
        combinedRecentLiveChannelIdsFlow.distinctUntilChanged(),
        epgProgramDao.observeCount(),
    ) { sources, categories, activeProfileId, recentIds, epgCount ->
        Triple(sources to categories, activeProfileId to recentIds, epgCount)
    }.flatMapLatest { (sourcesAndCats, profileAndRecent, epgCount) ->
        val (sources, categories) = sourcesAndCats
        val (activeProfileId, recentIds) = profileAndRecent
        val scope = ActiveIptvFilter.resolveSqlSourceScope(sources, activeProfileId)
        val channelsFlow = if (scope.isEmptyMatch) {
            flowOf(emptyList())
        } else {
            channelDao.observeTopQuickJumpChannels(
                useSourceFilter = scope.useSourceFilter,
                sourceIds = scope.sourceIds,
                limit = HOME_QUICK_JUMP_SQL_LIMIT,
            )
        }
        channelsFlow.map { topChannels ->
            val extraRecent = if (recentIds.isEmpty()) {
                emptyList()
            } else {
                val existingIds = topChannels.mapTo(HashSet(topChannels.size)) { it.id }
                val missing = recentIds.filter { it > 0L && it !in existingIds }.take(HOME_QUICK_JUMP_LIVE_MAX_ITEMS)
                if (missing.isEmpty()) emptyList() else channelDao.getByIds(missing)
            }
            val merged = if (extraRecent.isEmpty()) topChannels else (extraRecent + topChannels).distinctBy { it.id }
            HomeIptvSnapshot(
                channels = merged,
                sources = sources,
                categories = categories,
                epgCount = epgCount,
            )
        }
    }

    private val smartPlayOverlayFlow = combine(
        smartPlayCurtainFlow,
        pendingPlaybackFlow,
        pendingDetailFallbackFlow,
        pendingPickerDetailFlow,
    ) { curtain, pendingReq, fallback, pickerDetail ->
        SmartPlayOverlayState(curtain, pendingReq, fallback, pickerDetail)
    }

    val uiState: StateFlow<HomeUiState> = combine(
        iptvDataFlow,
        smartPlayOverlayFlow,
        watchProgressDao.getRecent(MAX_WATCH_HISTORY_LIMIT),
        vaultRepository.secrets,
        localOverlayFlow,
    ) { iptvData, smartOverlay, recentProgress, secrets, overlay ->
        val filteredChannels = ActiveIptvFilter.filter(
            sources = iptvData.sources,
            categories = iptvData.categories,
            channels = iptvData.channels,
            activeProfileId = secrets.activeIptvProfileId,
        ).channels

        val tmdbState = overlay.tmdbState
        val signals = overlay.signals
        val nowMs = nowProvider()

        val quickJumpEntities = selectQuickJumpLiveChannels(
            channels = filteredChannels,
            recentChannelIds = overlay.recentLiveChannelIds,
            maxItems = HOME_QUICK_JUMP_LIVE_MAX_ITEMS,
        )
        val quickJumpOrderIds = quickJumpEntities.map { it.id }
        val epgIds = quickJumpEntities.mapNotNull { it.effectiveEpgChannelId }
        val programsByEpgId = if (epgIds.isEmpty()) {
            emptyMap()
        } else {
            epgQueryHelper.loadProgramsInWindow(
                epgChannelIds = epgIds,
                windowStartEpoch = nowMs - LIVE_EPG_LOOKAROUND_MS,
                windowEndEpoch = nowMs + LIVE_EPG_LOOKAROUND_MS,
            )
        }

        val quickJumpCards = quickJumpEntities.map { channel ->
            val channelPrograms = channel.effectiveEpgChannelId?.let { programsByEpgId[it].orEmpty() }.orEmpty()
            val activeProgram = findProgramAt(channelPrograms, nowMs)
            val progress = activeProgram?.let {
                EpgQueryHelper.computeElapsedProgress(it.startEpoch, it.endEpoch, nowMs)
            } ?: 0f
            val subtitle = activeProgram?.description?.takeIf { it.isNotBlank() }
                ?: activeProgram?.let { EpgQueryHelper.formatClockRange(it.startEpoch, it.endEpoch) }
                ?: "Live Broadcast"

            HomeLiveChannelCard(
                channel = channel,
                programTitle = activeProgram?.title?.takeIf { it.isNotBlank() } ?: "Live Broadcast",
                programSubtitle = subtitle,
                progressFraction = progress,
                hasGuideData = activeProgram != null,
                playbackRequest = PlaybackRequest.LiveChannel(
                    channelId = channel.id,
                    streamUrl = channel.streamUrl,
                    channelName = channel.effectiveName,
                    logoUrl = channel.logoUrl,
                    currentProgramTitle = activeProgram?.title,
                    channelIdsOrder = quickJumpOrderIds,
                ),
            )
        }

        val progressByCanonicalKey = buildProgressMap(recentProgress)
        val watchedKeys = signals.watchedKeys
        val unwatchedCounts = signals.unwatchedEpisodeCounts

        fun enrichItem(item: HomeOnDemandItem): HomeOnDemandItem {
            val progress = progressByCanonicalKey[item.key]
                ?: progressByCanonicalKey[item.favoriteKey]
                ?: 0f
            val isWatched = item.mediaType == "movie" && WatchTrackingKeys.movieKey(item.tmdbId) in watchedKeys
            val newEpCount = if (item.mediaType == "tv") unwatchedCounts[item.tmdbId.toInt()] ?: 0 else 0
            return item.copy(
                progressFraction = progress,
                isWatched = isWatched,
                newEpisodeCount = newEpCount,
            )
        }

        val enrichedOnDemand = tmdbState.items.map(::enrichItem)
        val spotlightItems = (tmdbState.spotlightItems.ifEmpty { deriveSpotlightItems(tmdbState.items) })
            .map(::enrichItem)
        val topTenItems = (tmdbState.topTenItems.ifEmpty { deriveTopTenItems(tmdbState.items) })
            .map(::enrichItem)

        val watchlistItems = overlay.favorites.map { fav ->
            val normalizedType = normalizeVodMediaType(fav.mediaType)
            val progress = progressByCanonicalKey[fav.mediaKey]
                ?: progressByCanonicalKey["tmdb:${fav.mediaKey}"]
                ?: 0f
            val isWatched = normalizedType == "movie" && WatchTrackingKeys.movieKey(fav.tmdbId) in watchedKeys
            val newEpCount = if (normalizedType == "tv") unwatchedCounts[fav.tmdbId.toInt()] ?: 0 else 0
            HomeOnDemandItem(
                key = fav.mediaKey,
                tmdbId = fav.tmdbId,
                mediaType = normalizedType,
                title = fav.title,
                mediaTypeLabel = if (normalizedType == "tv") "SERIES" else "MOVIE",
                yearLabel = fav.releaseYear,
                ratingLabel = fav.rating?.let(::formatTmdbRating),
                posterUrl = fav.posterUrl,
                backdropUrl = fav.backdropUrl ?: fav.posterUrl,
                playbackRequest = PlaybackRequest.VodStream(
                    mediaKey = fav.mediaKey,
                    title = fav.title,
                    streamUrl = "",
                    posterUrl = fav.posterUrl,
                    backdropUrl = fav.backdropUrl ?: fav.posterUrl,
                    tmdbId = fav.tmdbId.takeIf { it > 0L },
                    resumePositionMs = 0L,
                    mediaType = normalizedType,
                ),
                rawRating = fav.rating,
                progressFraction = progress,
                isWatched = isWatched,
                newEpisodeCount = newEpCount,
            )
        }

        val newEpisodeItems = filterWatchlistNewEpisodes(watchlistItems)

        val continueWatchingItems = recentProgress
            .filterNot { it.isCompleted }
            .map { entity ->
                toContinueWatchingItem(
                    entity = entity,
                    unwatchedCounts = unwatchedCounts,
                    artworkByKey = signals.continueWatchingArtwork,
                    onDemandItems = enrichedOnDemand,
                )
            }

        val seeds = selectBecauseYouWatchedSeeds(recentProgress, HOME_BYW_MAX_SEED_ROWS)
        val excludedKeys = HashSet<String>().apply {
            continueWatchingItems.forEach { cw ->
                cw.tmdbId?.takeIf { it > 0 }?.let { id ->
                    add(canonicalVodKey(cw.mediaType, id.toLong()))
                }
            }
            topTenItems.forEach { item ->
                if (item.tmdbId > 0L) {
                    add(canonicalVodKey(item.mediaType, item.tmdbId))
                }
            }
        }
        val becauseYouWatchedRows = buildList {
            for (seed in seeds) {
                val seedKey = canonicalVodKey(seed.mediaType, seed.tmdbId)
                val cachedRow = signals.becauseYouWatchedBySeed[seedKey] ?: continue
                val deduped = deduplicateBecauseYouWatchedItems(
                    candidates = cachedRow.items,
                    seedTmdbId = seed.tmdbId,
                    seedMediaType = seed.mediaType,
                    excludedCanonicalKeys = excludedKeys,
                    maxItems = HOME_BYW_MAX_ITEMS_PER_ROW,
                ).map(::enrichItem)
                if (deduped.isNotEmpty()) {
                    deduped.forEach { excludedKeys.add(canonicalVodKey(it.mediaType, it.tmdbId)) }
                    add(
                        HomeBecauseYouWatchedRow(
                            seedTmdbId = seed.tmdbId,
                            seedMediaType = seed.mediaType,
                            seedTitle = seed.title,
                            items = deduped,
                        ),
                    )
                }
            }
        }

        val spotlightItem = spotlightItems.firstOrNull { it.key == overlay.selectedSpotlightKey }
            ?: topTenItems.firstOrNull { it.key == overlay.selectedSpotlightKey }
            ?: spotlightItems.firstOrNull()

        val shelfRows = buildHomeCuratedShelfRows(
            continueWatching = continueWatchingItems,
            quickJumpLive = quickJumpCards,
            topTen = topTenItems,
            newEpisodes = newEpisodeItems,
            becauseYouWatched = becauseYouWatchedRows,
        )
        val rowOrder = shelfRows.map { row ->
            when (row) {
                is HomeShelfRow.ContinueWatching -> HomeRowType.CONTINUE_WATCHING
                is HomeShelfRow.QuickJumpLive -> HomeRowType.QUICK_JUMP_LIVE
                is HomeShelfRow.TopTen -> HomeRowType.TOP_TEN
                is HomeShelfRow.NewEpisodes -> HomeRowType.NEW_EPISODES
                is HomeShelfRow.BecauseYouWatched -> HomeRowType.BECAUSE_YOU_WATCHED
            }
        }

        HomeUiState(
            isIptvConfigured = secrets.isIptvConfigured,
            hasTmdbKey = secrets.hasTmdbApiKey,
            hasRealDebridToken = secrets.hasRealDebridToken,
            spotlightItems = spotlightItems,
            spotlightItem = spotlightItem,
            heroClearLogos = signals.heroClearLogos,
            favoriteVodKeys = overlay.favorites.mapTo(HashSet(overlay.favorites.size)) { it.mediaKey },
            watchedKeys = watchedKeys,
            unwatchedEpisodeCounts = unwatchedCounts,
            rowOrder = rowOrder,
            shelfRows = shelfRows,
            continueWatchingItems = continueWatchingItems,
            quickJumpLiveChannels = quickJumpCards,
            nowOnAirChannels = quickJumpCards,
            topTenItems = topTenItems,
            newEpisodeItems = newEpisodeItems,
            becauseYouWatchedRows = becauseYouWatchedRows,
            onDemandItems = enrichedOnDemand,
            isTmdbLoading = tmdbState.isLoading,
            tmdbError = tmdbState.errorMessage,
            smartPlayCurtain = smartOverlay.curtain,
            pendingPlaybackRequest = smartOverlay.pendingPlaybackRequest,
            pendingDetailFallback = smartOverlay.pendingDetailFallback,
            pendingPickerDetail = smartOverlay.pendingPickerDetail,
        )
    }
        .flowOn(Dispatchers.Default)
        .onEach { state ->
            val fp = currentConfigFingerprint
            if (fp.isNotBlank()) {
                warmTabStateStore?.saveHomeUiState(fp, state)
            }
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = warmTabStateStore?.getHomeUiState() ?: HomeUiState(),
        )

    fun selectSpotlight(itemKey: String) {
        if (selectedSpotlightKey.value != itemKey) {
            selectedSpotlightKey.value = itemKey
        }
    }

    fun recordLiveChannelLaunched(channelId: Long) {
        if (channelId <= 0L) return
        val updated = buildList {
            add(channelId)
            recentLiveChannelIdsFlow.value.forEach { existing ->
                if (existing != channelId) add(existing)
            }
        }.take(HOME_QUICK_JUMP_LIVE_MAX_ITEMS)
        recentLiveChannelIdsFlow.value = updated
    }

    fun loadHeroClearLogo(item: HomeOnDemandItem?) {
        if (item == null || item.tmdbId <= 0L) return
        if (heroClearLogosFlow.value.containsKey(item.key)) return
        if (!clearLogoInFlightKeys.add(item.key)) return
        viewModelScope.launch {
            try {
                val apiKey = vaultRepository.currentSecrets().tmdbApiKey.trim()
                if (apiKey.isEmpty()) return@launch
                val logoUrl = withContext(Dispatchers.IO) {
                    runCatching {
                        tmdbApiClient.getClearLogoUrl(apiKey, item.mediaType, item.tmdbId)
                    }.getOrNull()
                }
                heroClearLogosFlow.value = heroClearLogosFlow.value + (item.key to logoUrl)
                if (!logoUrl.isNullOrBlank()) {
                    persistHomeSnapshotQuietly()
                }
            } finally {
                clearLogoInFlightKeys.remove(item.key)
            }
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
                backdropUrl = item.backdropUrl,
                clearLogoUrl = heroClearLogosFlow.value[item.key],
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

    fun consumePendingPickerDetail() {
        pendingPickerDetailFlow.value = null
    }

    fun removeFromContinueWatching(mediaKey: String) {
        viewModelScope.launch {
            watchProgressDao.deleteByItem(mediaKey)
        }
    }

    fun smartPlayContinueWatching(item: HomeContinueWatchingItem) {
        val resolver = smartVodPlaybackResolver
        val tmdbIdLong = item.tmdbId?.toLong()
        if (resolver == null) {
            if (tmdbIdLong != null && tmdbIdLong > 0L) {
                pendingDetailFallbackFlow.value = tmdbIdLong to item.mediaType
            } else if (item.playbackRequest.streamUrl.isNotBlank()) {
                pendingPlaybackFlow.value = item.playbackRequest
            }
            return
        }
        smartPlayJob?.cancel()
        smartPlayJob = viewModelScope.launch {
            if (!resolver.isSmartPlayEnabled()) {
                if (tmdbIdLong != null && tmdbIdLong > 0L) {
                    pendingDetailFallbackFlow.value = tmdbIdLong to item.mediaType
                } else if (item.playbackRequest.streamUrl.isNotBlank()) {
                    pendingPlaybackFlow.value = item.playbackRequest
                }
                return@launch
            }
            if (tmdbIdLong == null || tmdbIdLong <= 0L) {
                if (item.playbackRequest.streamUrl.isNotBlank()) {
                    pendingPlaybackFlow.value = item.playbackRequest
                }
                return@launch
            }
            smartPlayCurtainFlow.value = SmartPlayCurtainUi(
                title = item.title,
                subtitle = item.subtitle,
                backdropUrl = item.backdropUrl ?: item.imageUrl,
                clearLogoUrl = item.clearLogoUrl,
                stage = CurtainLoadStage.FINDING_BEST_SOURCE,
            )
            val outcome = resolver.resolveForSpotlight(
                tmdbId = tmdbIdLong,
                mediaType = item.mediaType,
                title = item.title,
                posterUrl = item.imageUrl,
                backdropUrl = item.backdropUrl ?: item.imageUrl,
                preferredSeason = item.seasonNumber,
                preferredEpisode = item.episodeNumber,
                preferredResumeMs = item.positionMs,
                onStage = { stage ->
                    smartPlayCurtainFlow.value = smartPlayCurtainFlow.value?.copy(stage = stage)
                },
            )
            smartPlayCurtainFlow.value = null
            when (outcome) {
                is SmartResolveOutcome.Ready -> pendingPlaybackFlow.value = outcome.request
                is SmartResolveOutcome.FallbackNeeded -> {
                    pendingDetailFallbackFlow.value = tmdbIdLong to item.mediaType
                }
            }
        }
    }

    fun smartPlayQuickAction(target: VodQuickActionTarget) {
        val cwKey = target.continueWatchingMediaKey
        if (cwKey != null) {
            val matchingCw = uiState.value.continueWatchingItems.firstOrNull { it.mediaKey == cwKey }
            if (matchingCw != null) {
                smartPlayContinueWatching(matchingCw)
                return
            }
        }
        val normalizedType = normalizeVodMediaType(target.mediaType)
        val snapshot = uiState.value
        val matchingOnDemand = sequence {
            yieldAll(snapshot.spotlightItems)
            yieldAll(snapshot.topTenItems)
            yieldAll(snapshot.newEpisodeItems)
            snapshot.becauseYouWatchedRows.forEach { yieldAll(it.items) }
            yieldAll(snapshot.onDemandItems)
        }.firstOrNull {
            it.tmdbId == target.tmdbId && normalizeVodMediaType(it.mediaType) == normalizedType
        }
        if (matchingOnDemand != null) {
            smartPlaySpotlight(matchingOnDemand)
            return
        }
        if (target.tmdbId > 0L) {
            smartPlaySpotlight(
                HomeOnDemandItem(
                    key = vodMediaKey(target.mediaType, target.tmdbId),
                    tmdbId = target.tmdbId,
                    mediaType = normalizedType,
                    title = target.title,
                    mediaTypeLabel = if (normalizedType == "tv") "SERIES" else "MOVIE",
                    yearLabel = target.releaseYear,
                    ratingLabel = target.rawRating?.let(::formatTmdbRating),
                    posterUrl = target.posterUrl,
                    backdropUrl = target.backdropUrl,
                    playbackRequest = PlaybackRequest.VodStream(
                        mediaKey = vodMediaKey(target.mediaType, target.tmdbId),
                        title = target.title,
                        streamUrl = "",
                        posterUrl = target.posterUrl,
                        backdropUrl = target.backdropUrl,
                        mediaType = normalizedType,
                    ),
                    rawRating = target.rawRating,
                ),
            )
        }
    }

    fun openPickerDetail(tmdbId: Long, mediaType: String) {
        if (tmdbId > 0L) {
            pendingPickerDetailFlow.value = tmdbId to normalizeVodMediaType(mediaType)
        }
    }

    fun toggleWatched(
        tmdbId: Long,
        mediaType: String,
        continueWatchingMediaKey: String? = null,
    ) {
        val repo = watchTrackingRepository ?: return
        viewModelScope.launch {
            if (continueWatchingMediaKey != null) {
                val epCoords = WatchTrackingKeys.parseEpisodeCoords(continueWatchingMediaKey)
                if (epCoords != null) {
                    val markedWatched = repo.toggleEpisodeWatched(epCoords.first, epCoords.second, epCoords.third)
                    if (markedWatched) {
                        watchProgressDao.deleteByItem(continueWatchingMediaKey)
                    }
                    return@launch
                }
            }
            if (tmdbId <= 0L) return@launch
            if (normalizeVodMediaType(mediaType) == "movie") {
                val markedWatched = repo.toggleMovieWatched(tmdbId.toInt())
                if (markedWatched && continueWatchingMediaKey != null) {
                    watchProgressDao.deleteByItem(continueWatchingMediaKey)
                }
            } else {
                repo.toggleSeriesWatched(tmdbId.toInt())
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

    fun toggleWatchlistByTarget(target: VodQuickActionTarget) {
        val dao = vodFavoriteDao ?: return
        if (target.tmdbId <= 0L) return
        val normalizedType = normalizeVodMediaType(target.mediaType)
        val favKey = vodMediaKey(normalizedType, target.tmdbId)
        viewModelScope.launch {
            val existing = dao.getByMediaKey(favKey)
            if (existing != null) {
                dao.deleteByMediaKey(favKey)
            } else {
                dao.upsert(
                    VodFavoriteEntity(
                        mediaKey = favKey,
                        tmdbId = target.tmdbId,
                        mediaType = normalizedType,
                        title = target.title,
                        posterUrl = target.posterUrl,
                        backdropUrl = target.backdropUrl,
                        releaseYear = target.releaseYear,
                        rating = target.rawRating,
                        addedAtEpoch = nowProvider(),
                    ),
                )
            }
        }
    }

    fun toggleEpisodeWatchlistByTarget(target: VodQuickActionTarget) {
        val dao = vodFavoriteDao ?: return
        val season = target.seasonNumber ?: return
        val episode = target.episodeNumber ?: return
        if (target.tmdbId <= 0L || normalizeVodMediaType(target.mediaType) != "tv") return
        val epKey = vodEpisodeWatchlistKey(target.tmdbId, season, episode)
        viewModelScope.launch {
            val existing = dao.getByMediaKey(epKey)
            if (existing != null) {
                dao.deleteByMediaKey(epKey)
            } else {
                dao.upsert(
                    VodFavoriteEntity(
                        mediaKey = epKey,
                        tmdbId = target.tmdbId,
                        mediaType = "tv",
                        title = "${target.title} • S$season E$episode",
                        posterUrl = target.posterUrl,
                        backdropUrl = target.backdropUrl,
                        releaseYear = target.releaseYear,
                        rating = target.rawRating,
                        addedAtEpoch = nowProvider(),
                    ),
                )
            }
        }
    }

    fun loadContinueWatchingArtwork(items: List<HomeContinueWatchingItem>) {
        if (items.isEmpty()) return
        val pending = items.filter { item ->
            item.tmdbId != null && item.tmdbId > 0 && !continueWatchingArtworkFlow.value.containsKey(item.mediaKey)
        }
        if (pending.isEmpty()) return
        artworkJob?.cancel()
        artworkJob = viewModelScope.launch {
            val apiKey = vaultRepository.currentSecrets().tmdbApiKey.trim()
            if (apiKey.isEmpty()) return@launch
            val updates = HashMap<String, ContinueWatchingArtwork>()
            withContext(Dispatchers.IO) {
                supervisorScope {
                    pending.map { item ->
                        async {
                            val id = item.tmdbId?.toLong() ?: return@async null
                            val logo = runCatching {
                                tmdbApiClient.getClearLogoUrl(apiKey, item.mediaType, id)
                            }.getOrNull()
                            val needsBackdrop = item.backdropUrl.isNullOrBlank() ||
                                item.backdropUrl.contains("/w500/")
                            val fetchedBackdrop = if (needsBackdrop) {
                                runCatching {
                                    tmdbApiClient.getBackdropUrl(apiKey, item.mediaType, id)
                                }.getOrNull()
                            } else {
                                item.backdropUrl
                            }
                            item.mediaKey to ContinueWatchingArtwork(
                                clearLogoUrl = logo,
                                backdropUrl = fetchedBackdrop ?: item.backdropUrl,
                            )
                        }
                    }.forEach { deferred ->
                        deferred.await()?.let { (k, v) -> updates[k] = v }
                    }
                }
            }
            if (updates.isNotEmpty()) {
                continueWatchingArtworkFlow.value = continueWatchingArtworkFlow.value + updates
                warmTabStateStore?.putContinueWatchingArtwork(
                    updates.mapValues { (_, art) -> art.clearLogoUrl to art.backdropUrl },
                )
            }
        }
    }

    fun retryTmdbFetch() {
        viewModelScope.launch {
            val key = vaultRepository.currentSecrets().tmdbApiKey.trim()
            if (key.isNotEmpty()) {
                val fp = currentConfigFingerprint.ifBlank { computeCurrentConfigFingerprint() }
                val hasItems = tmdbCacheState.value.items.isNotEmpty()
                launchFetch(
                    apiKey = key,
                    configFingerprint = fp,
                    isQuietBackgroundRefresh = hasItems,
                )
            }
        }
    }

    private suspend fun computeCurrentConfigFingerprint(): String = withContext(Dispatchers.IO) {
        val secrets = vaultRepository.currentSecrets()
        val browseRows = vaultRepository.playbackPrefs.first().vodBrowseRows
        StartupConfigFingerprint.fromSecrets(
            secrets = secrets,
            enabledAddonManifestUrls = addonDao?.getEnabledOnce()?.map { it.manifestUrl },
            roomSourceKeys = iptvSourceDaoRef?.getAllOnce()?.map {
                "${it.id}:${it.profileId.orEmpty()}:${it.type}:${it.isEnabled}"
            },
            vodBrowseRows = browseRows,
        )
    }

    private suspend fun hydrateDefaultAndRevalidate(
        apiKey: String,
        configFingerprint: String,
        previousFingerprint: String,
    ) {
        val existingState = tmdbCacheState.value
        val existingMatches = existingState.configFingerprint == configFingerprint &&
            existingState.items.isNotEmpty()

        val hydrated = if (existingMatches) {
            WarmHomeCatalog(
                configFingerprint = configFingerprint,
                items = existingState.items,
                topMovieBackdropUrl = existingState.topMovieBackdropUrl,
                topMovieOverview = existingState.topMovieOverview,
                cachedAtEpochMs = existingState.cachedAtEpochMs,
                spotlightItems = existingState.spotlightItems,
                topTenItems = existingState.topTenItems,
                becauseYouWatchedRows = becauseYouWatchedBySeedFlow.value.values.toList(),
                clearLogosByKey = heroClearLogosFlow.value.entries
                    .mapNotNull { (k, v) -> v?.takeIf { it.isNotBlank() }?.let { k to it } }
                    .toMap(),
            )
        } else {
            val fromWarm = warmTabStateStore?.getHomeCatalog(configFingerprint)
            if (fromWarm != null && fromWarm.items.isNotEmpty()) {
                fromWarm
            } else {
                val disk = withContext(Dispatchers.IO) {
                    startupSnapshotCache?.readHomeCatalog(configFingerprint)
                }
                if (disk != null && disk.payload.items.isNotEmpty()) {
                    val baseItems = disk.payload.items.map { it.toHomeOnDemandItem() }
                    val spotlight = disk.payload.spotlightItems
                        .takeIf { it.isNotEmpty() }
                        ?.map { it.toHomeOnDemandItem() }
                        ?: deriveSpotlightItems(baseItems)
                    val topTen = disk.payload.topTenItems
                        .takeIf { it.isNotEmpty() }
                        ?.map { it.toHomeOnDemandItem() }
                        ?: deriveTopTenItems(baseItems)
                    val bywRows = disk.payload.becauseYouWatchedRows.map { it.toHomeBecauseYouWatchedRow() }
                    val mapped = WarmHomeCatalog(
                        configFingerprint = configFingerprint,
                        items = baseItems,
                        topMovieBackdropUrl = disk.payload.topMovieBackdropUrl,
                        topMovieOverview = disk.payload.topMovieOverview,
                        cachedAtEpochMs = disk.cachedAtEpochMs,
                        spotlightItems = spotlight,
                        topTenItems = topTen,
                        becauseYouWatchedRows = bywRows,
                        clearLogosByKey = disk.payload.clearLogosByKey,
                    )
                    warmTabStateStore?.saveHomeCatalog(mapped)
                    mapped
                } else {
                    null
                }
            }
        }

        if (hydrated != null && hydrated.items.isNotEmpty()) {
            val resolvedSpotlight = hydrated.spotlightItems.ifEmpty { deriveSpotlightItems(hydrated.items) }
            val resolvedTopTen = hydrated.topTenItems.ifEmpty { deriveTopTenItems(hydrated.items) }
            val updatedState = HomeTmdbCacheState(
                keyFingerprint = apiKey,
                configFingerprint = configFingerprint,
                cachedAtEpochMs = hydrated.cachedAtEpochMs,
                isLoading = false,
                errorMessage = null,
                items = hydrated.items,
                spotlightItems = resolvedSpotlight,
                topTenItems = resolvedTopTen,
                topMovieBackdropUrl = hydrated.topMovieBackdropUrl,
                topMovieOverview = hydrated.topMovieOverview,
            )
            if (!existingMatches || existingState.keyFingerprint != apiKey || existingState.isLoading) {
                tmdbCacheState.value = updatedState
            }
            if (hydrated.clearLogosByKey.isNotEmpty()) {
                heroClearLogosFlow.value = hydrated.clearLogosByKey + heroClearLogosFlow.value
            }
            if (hydrated.becauseYouWatchedRows.isNotEmpty() && becauseYouWatchedBySeedFlow.value.isEmpty()) {
                becauseYouWatchedBySeedFlow.value = hydrated.becauseYouWatchedRows.associateBy {
                    canonicalVodKey(it.seedMediaType, it.seedTmdbId)
                }
            }
            val isFresh = (nowProvider() - hydrated.cachedAtEpochMs) in 0L until HOME_REFRESH_TTL_MS
            if (!isFresh) {
                launchFetch(
                    apiKey = apiKey,
                    configFingerprint = configFingerprint,
                    isQuietBackgroundRefresh = true,
                )
            }
            return
        }

        if (previousFingerprint != configFingerprint && existingState.items.isNotEmpty()) {
            becauseYouWatchedBySeedFlow.value = emptyMap()
            heroClearLogosFlow.value = emptyMap()
            tmdbCacheState.value = HomeTmdbCacheState(
                keyFingerprint = apiKey,
                configFingerprint = configFingerprint,
            )
        }
        launchFetch(
            apiKey = apiKey,
            configFingerprint = configFingerprint,
            isQuietBackgroundRefresh = false,
        )
    }

    private fun refreshBecauseYouWatched(
        apiKey: String,
        seeds: List<HomeBecauseYouWatchedSeed>,
    ) {
        val currentMap = becauseYouWatchedBySeedFlow.value
        val activeSeedKeys = seeds.mapTo(HashSet(seeds.size)) { canonicalVodKey(it.mediaType, it.tmdbId) }
        val pruned = currentMap.filterKeys { it in activeSeedKeys }
        if (pruned.size != currentMap.size) {
            becauseYouWatchedBySeedFlow.value = pruned
        }
        val missingSeeds = seeds.filter { canonicalVodKey(it.mediaType, it.tmdbId) !in pruned }
        if (missingSeeds.isEmpty()) return

        bywFetchJob?.cancel()
        bywFetchJob = viewModelScope.launch {
            val fetched = withContext(Dispatchers.IO) {
                supervisorScope {
                    missingSeeds.map { seed ->
                        async {
                            val dtos = tmdbApiClient.getRecommendationsCached(
                                apiKeyOrToken = apiKey,
                                mediaType = seed.mediaType,
                                tmdbId = seed.tmdbId,
                                page = 1,
                            )
                            val items = dtos
                                .filter { it.id > 0L && it.displayTitle.isNotBlank() }
                                .map { dto ->
                                    val isSeries = dto.mediaType?.equals("tv", ignoreCase = true) == true ||
                                        dto.mediaType?.equals("series", ignoreCase = true) == true ||
                                        (dto.mediaType.isNullOrBlank() && seed.mediaType == "tv")
                                    toOnDemandItem(dto, isSeries = isSeries)
                                }
                            canonicalVodKey(seed.mediaType, seed.tmdbId) to HomeBecauseYouWatchedRow(
                                seedTmdbId = seed.tmdbId,
                                seedMediaType = seed.mediaType,
                                seedTitle = seed.title,
                                items = items,
                            )
                        }
                    }.mapNotNull { runCatching { it.await() }.getOrNull() }
                }
            }
            if (fetched.isEmpty()) return@launch
            val merged = becauseYouWatchedBySeedFlow.value.toMutableMap()
            var anyNonEmpty = false
            for ((k, row) in fetched) {
                if (row.items.isNotEmpty()) {
                    merged[k] = row
                    anyNonEmpty = true
                }
            }
            if (anyNonEmpty) {
                becauseYouWatchedBySeedFlow.value = merged
                persistHomeSnapshotQuietly()
            }
        }
    }

    private fun launchFetch(
        apiKey: String,
        configFingerprint: String,
        isQuietBackgroundRefresh: Boolean,
    ) {
        fetchJob?.cancel()
        fetchJob = viewModelScope.launch {
            fetchCatalog(
                apiKey = apiKey,
                configFingerprint = configFingerprint,
                isQuietBackgroundRefresh = isQuietBackgroundRefresh,
            )
        }
    }

    private suspend fun fetchCatalog(
        apiKey: String,
        configFingerprint: String,
        isQuietBackgroundRefresh: Boolean,
    ) {
        if (!isQuietBackgroundRefresh) {
            tmdbCacheState.value = HomeTmdbCacheState(
                keyFingerprint = apiKey,
                configFingerprint = configFingerprint,
                isLoading = true,
            )
        }
        try {
            val (movieDtos, tvDtos) = withContext(Dispatchers.IO) {
                supervisorScope {
                    val moviesDeferred = async {
                        tmdbApiClient.getTrendingMovies(apiKey, page = 1).results
                    }
                    val tvDeferred = async {
                        tmdbApiClient.getTrendingTv(apiKey, page = 1).results
                    }
                    moviesDeferred.await() to tvDeferred.await()
                }
            }

            val mappedMovies = movieDtos.map { toOnDemandItem(it, isSeries = false) }
            val mappedTv = tvDtos.map { toOnDemandItem(it, isSeries = true) }
            val blendedItems = buildBlendedTrendingItems(
                movies = mappedMovies,
                tvSeries = mappedTv,
                maxItems = MAX_ONDEMAND_CARDS,
            )
            val spotlightItems = deriveSpotlightItems(blendedItems, HOME_SPOTLIGHT_MAX_ITEMS)
            val topTenItems = deriveTopTenItems(blendedItems, HOME_TOP_TEN_MAX_ITEMS)
            val firstHero = spotlightItems.firstOrNull()

            if (currentConfigFingerprint == configFingerprint) {
                val existing = tmdbCacheState.value
                val finalItems = if (isQuietBackgroundRefresh && blendedItems.isEmpty() && existing.items.isNotEmpty()) {
                    existing.items
                } else {
                    blendedItems
                }
                val finalSpotlight = if (isQuietBackgroundRefresh && spotlightItems.isEmpty() && existing.spotlightItems.isNotEmpty()) {
                    existing.spotlightItems
                } else {
                    spotlightItems
                }
                val finalTopTen = if (isQuietBackgroundRefresh && topTenItems.isEmpty() && existing.topTenItems.isNotEmpty()) {
                    existing.topTenItems
                } else {
                    topTenItems
                }
                val fetchedAt = nowProvider()
                val nextBackdrop = firstHero?.backdropUrl ?: existing.topMovieBackdropUrl
                val nextOverview = firstHero?.overview ?: existing.topMovieOverview
                tmdbCacheState.value = HomeTmdbCacheState(
                    keyFingerprint = apiKey,
                    configFingerprint = configFingerprint,
                    cachedAtEpochMs = fetchedAt,
                    isLoading = false,
                    errorMessage = null,
                    items = finalItems,
                    spotlightItems = finalSpotlight,
                    topTenItems = finalTopTen,
                    topMovieBackdropUrl = nextBackdrop,
                    topMovieOverview = nextOverview,
                )
                if (finalItems.isNotEmpty()) {
                    writeHomeCache(
                        configFingerprint = configFingerprint,
                        items = finalItems,
                        spotlightItems = finalSpotlight,
                        topTenItems = finalTopTen,
                        topMovieBackdropUrl = nextBackdrop,
                        topMovieOverview = nextOverview,
                        cachedAtEpochMs = fetchedAt,
                    )
                }
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            if (currentConfigFingerprint == configFingerprint) {
                val existing = tmdbCacheState.value
                if (isQuietBackgroundRefresh && existing.items.isNotEmpty()) {
                    tmdbCacheState.value = existing.copy(
                        isLoading = false,
                        errorMessage = null,
                    )
                } else {
                    tmdbCacheState.value = HomeTmdbCacheState(
                        keyFingerprint = apiKey,
                        configFingerprint = configFingerprint,
                        isLoading = false,
                        errorMessage = SafeNetworkError.summarize(t),
                        items = emptyList(),
                    )
                }
            }
        }
    }

    private fun persistHomeSnapshotQuietly() {
        val state = tmdbCacheState.value
        val fp = state.configFingerprint.ifBlank { currentConfigFingerprint }
        if (fp.isBlank() || state.items.isEmpty()) return
        persistJob?.cancel()
        persistJob = viewModelScope.launch {
            writeHomeCache(
                configFingerprint = fp,
                items = state.items,
                spotlightItems = state.spotlightItems.ifEmpty { deriveSpotlightItems(state.items) },
                topTenItems = state.topTenItems.ifEmpty { deriveTopTenItems(state.items) },
                topMovieBackdropUrl = state.topMovieBackdropUrl,
                topMovieOverview = state.topMovieOverview,
                cachedAtEpochMs = state.cachedAtEpochMs.takeIf { it > 0L } ?: nowProvider(),
            )
        }
    }

    private suspend fun writeHomeCache(
        configFingerprint: String,
        items: List<HomeOnDemandItem>,
        spotlightItems: List<HomeOnDemandItem>,
        topTenItems: List<HomeOnDemandItem>,
        topMovieBackdropUrl: String?,
        topMovieOverview: String?,
        cachedAtEpochMs: Long,
    ) {
        val bywRows = becauseYouWatchedBySeedFlow.value.values
            .filter { it.items.isNotEmpty() }
            .take(HOME_BYW_MAX_SEED_ROWS)
        val logos = heroClearLogosFlow.value.entries
            .mapNotNull { (k, v) -> v?.takeIf { it.isNotBlank() }?.let { k to it } }
            .toMap()

        warmTabStateStore?.saveHomeCatalog(
            WarmHomeCatalog(
                configFingerprint = configFingerprint,
                items = items,
                topMovieBackdropUrl = topMovieBackdropUrl,
                topMovieOverview = topMovieOverview,
                cachedAtEpochMs = cachedAtEpochMs,
                spotlightItems = spotlightItems,
                topTenItems = topTenItems,
                becauseYouWatchedRows = bywRows,
                clearLogosByKey = logos,
            ),
        )
        if (startupSnapshotCache != null) {
            val snapshotPayload = HomeCatalogSnapshot(
                items = items.take(MAX_SNAPSHOT_HOME_ITEMS).map { it.toCachedVodCard() },
                topMovieBackdropUrl = topMovieBackdropUrl,
                topMovieOverview = topMovieOverview,
                spotlightItems = spotlightItems.take(HOME_SPOTLIGHT_MAX_ITEMS).map { it.toCachedVodCard() },
                topTenItems = topTenItems.take(HOME_TOP_TEN_MAX_ITEMS).map { it.toCachedVodCard() },
                becauseYouWatchedRows = bywRows.map { it.toCachedBecauseYouWatchedRow() },
                clearLogosByKey = logos,
            )
            withContext(Dispatchers.IO) {
                startupSnapshotCache.writeHomeCatalog(
                    snapshot = snapshotPayload,
                    configFingerprint = configFingerprint,
                    cachedAtEpochMs = cachedAtEpochMs,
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
        artworkByKey: Map<String, ContinueWatchingArtwork>,
        onDemandItems: List<HomeOnDemandItem>,
    ): HomeContinueWatchingItem {
        val progressFraction = if (entity.durationMs > 0L) {
            (entity.positionMs.toFloat() / entity.durationMs.toFloat()).coerceIn(0f, 1f)
        } else {
            0.15f
        }
        val episodeCoords = WatchTrackingKeys.parseEpisodeCoords(entity.mediaKey)
        val resolvedTmdbId = episodeCoords?.first
            ?: WatchTrackingKeys.parseSeriesTmdbId(entity.mediaKey)
            ?: WatchTrackingKeys.parseMovieTmdbId(entity.mediaKey)
        val isSeries = episodeCoords != null ||
            entity.mediaType.equals("tv", ignoreCase = true) ||
            entity.mediaType.equals("series", ignoreCase = true)
        val normalizedMediaType = if (isSeries) "tv" else "movie"
        val subtitle = formatContinueWatchingCaption(
            mediaKey = entity.mediaKey,
            mediaType = normalizedMediaType,
            positionMs = entity.positionMs,
            durationMs = entity.durationMs,
        )
        val newEpisodeCount = if (isSeries && resolvedTmdbId != null) {
            unwatchedCounts[resolvedTmdbId] ?: 0
        } else {
            0
        }
        val artwork = artworkByKey[entity.mediaKey]
        val matchingCatalogItem = resolvedTmdbId?.let { id ->
            onDemandItems.firstOrNull { it.tmdbId == id.toLong() && it.mediaType == normalizedMediaType }
        }
        val landscapeBackdrop = artwork?.backdropUrl?.takeIf { it.isNotBlank() }
            ?: matchingCatalogItem?.backdropUrl?.takeIf { it.isNotBlank() }
            ?: entity.posterUrl?.takeUnless { it.contains("/w500/") }
            ?: entity.posterUrl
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
                backdropUrl = landscapeBackdrop,
                clearLogoUrl = artwork?.clearLogoUrl,
                tmdbId = resolvedTmdbId?.toLong(),
                seasonNumber = episodeCoords?.second,
                episodeNumber = episodeCoords?.third,
                resumePositionMs = entity.positionMs,
                mediaType = normalizedMediaType,
            ),
            tmdbId = resolvedTmdbId,
            newEpisodeCount = newEpisodeCount,
            mediaType = normalizedMediaType,
            backdropUrl = landscapeBackdrop,
            clearLogoUrl = artwork?.clearLogoUrl,
            seasonNumber = episodeCoords?.second,
            episodeNumber = episodeCoords?.third,
            positionMs = entity.positionMs,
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

    companion object {
        const val HOME_REFRESH_TTL_MS = 20L * 60L * 1_000L
        private const val MAX_ONDEMAND_CARDS = 16
        private const val MAX_WATCH_HISTORY_LIMIT = 12
        private const val LIVE_EPG_LOOKAROUND_MS = 60_000L
        private const val HOME_QUICK_JUMP_SQL_LIMIT = 30

        /**
         * Formats the muted caption directly beneath a 16:9 Continue Watching card:
         * - Movies: `Resume • 42m left` (or `Resume` when duration is unknown)
         * - Series episodes: `S1 E4 • 18m left` (or `S1 E4` when duration is unknown)
         */
        fun formatContinueWatchingCaption(
            mediaKey: String,
            mediaType: String,
            positionMs: Long,
            durationMs: Long,
        ): String {
            val remainingPart = if (durationMs > 0L && durationMs > positionMs) {
                val leftMin = ((durationMs - positionMs) / 60_000L).coerceAtLeast(1L)
                "${leftMin}m left"
            } else {
                null
            }
            val epCoords = WatchTrackingKeys.parseEpisodeCoords(mediaKey)
            val prefix = if (epCoords != null) {
                "S${epCoords.second} E${epCoords.third}"
            } else {
                "Resume"
            }
            return if (remainingPart != null) "$prefix • $remainingPart" else prefix
        }
    }
}
