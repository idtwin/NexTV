package com.nextv.data.cache

import com.nextv.core.crypto.VaultRepository
import com.nextv.core.crypto.VodBrowseRowsConfig
import com.nextv.data.db.dao.CategoryDao
import com.nextv.data.db.dao.ChannelDao
import com.nextv.data.db.dao.EpgProgramDao
import com.nextv.data.db.dao.IptvSourceDao
import com.nextv.data.db.dao.VodFavoriteDao
import com.nextv.data.db.dao.WatchProgressDao
import com.nextv.data.db.entity.normalizeVodMediaType
import com.nextv.data.iptv.ActiveIptvFilter
import com.nextv.data.iptv.EpgQueryHelper
import com.nextv.data.iptv.IptvSyncManager
import com.nextv.data.metadata.TmdbApiClient
import com.nextv.data.metadata.WatchTrackingKeys
import com.nextv.feature.epg.EpgChannelRow
import com.nextv.feature.epg.EpgGridBuilder
import com.nextv.feature.epg.EpgUiState
import com.nextv.feature.home.deriveSpotlightItems
import com.nextv.feature.home.deriveTopTenItems
import com.nextv.feature.favorites.ContinueWatchingCardUi
import com.nextv.feature.favorites.FavoriteChannelCardUi
import com.nextv.feature.favorites.FavoritesUiState
import com.nextv.feature.livetv.LiveTvChannelRowUi
import com.nextv.feature.livetv.LiveTvFilterEngine
import com.nextv.feature.livetv.LiveTvFilterState
import com.nextv.feature.livetv.LiveTvUiState
import com.nextv.feature.vod.VodCatalogKind
import com.nextv.feature.vod.VodPaginationState
import com.nextv.feature.vod.VodShelfState
import com.nextv.feature.vod.VodSubcategory
import com.nextv.feature.vod.toVodPosterItem
import com.nextv.player.PlaybackRequest
import com.nextv.player.formatDurationMs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.yield
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Low-priority startup warmup coordinator:
 * 1. [preloadDiskSnapshotsAsync] reads `filesDir/startup_snapshots/` into [WarmTabStateStore]
 *    on `Dispatchers.IO` during app creation so frame 1 paints cached Home/Movies/Series immediately.
 * 2. [warmPostFirstFrameAsync] runs quietly after frame 1 to pre-warm Live TV, EPG, and Watchlist
 *    from Room, run TTL-gated [IptvSyncManager.syncIfStale], and seed missing Movies/Series
 *    disk snapshots on first-ever launch without delaying startup or competing for UI thread time.
 */
@Singleton
class StartupWarmupCoordinator @Inject constructor(
    private val snapshotCache: StartupSnapshotCache,
    private val warmTabStateStore: WarmTabStateStore,
    private val fingerprintProvider: StartupConfigFingerprintProvider,
    private val vaultRepository: VaultRepository,
    private val iptvSourceDao: IptvSourceDao,
    private val categoryDao: CategoryDao,
    private val channelDao: ChannelDao,
    private val epgProgramDao: EpgProgramDao,
    private val watchProgressDao: WatchProgressDao,
    private val vodFavoriteDao: VodFavoriteDao,
    private val epgQueryHelper: EpgQueryHelper,
    private val tmdbApiClient: TmdbApiClient,
    private val iptvSyncManager: IptvSyncManager,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val diskPreloaded = AtomicBoolean(false)
    private val postFrameStarted = AtomicBoolean(false)

    fun preloadDiskSnapshotsAsync() {
        if (!diskPreloaded.compareAndSet(false, true)) return
        scope.launch {
            runCatching { preloadDiskSnapshotsBlocking() }
        }
    }

    fun warmPostFirstFrameAsync() {
        if (!postFrameStarted.compareAndSet(false, true)) return
        scope.launch {
            delay(1_500L)
            if (!diskPreloaded.get()) {
                diskPreloaded.set(true)
                runCatching { preloadDiskSnapshotsBlocking() }
            }
            yield()
            runCatching { prewarmRoomBackedTabs() }
            delay(4_500L)
            runCatching { iptvSyncManager.syncIfStale() }
            delay(2_000L)
            runCatching { prewarmMissingVodSnapshots() }
        }
    }

    private suspend fun preloadDiskSnapshotsBlocking() {
        snapshotCache.pruneUnusedAndStale()
        val fingerprint = fingerprintProvider.currentFingerprint()
        val secrets = vaultRepository.currentSecrets()
        val browseRows = vaultRepository.playbackPrefs.first().vodBrowseRows
        warmTabStateStore.invalidateIfFingerprintChanged(fingerprint)

        snapshotCache.readHomeCatalog(fingerprint)?.let { cached ->
            if (cached.payload.items.isNotEmpty() && warmTabStateStore.getHomeCatalog(fingerprint) == null) {
                val baseItems = cached.payload.items.map { it.toHomeOnDemandItem() }
                val spotlight = cached.payload.spotlightItems
                    .takeIf { it.isNotEmpty() }
                    ?.map { it.toHomeOnDemandItem() }
                    ?: deriveSpotlightItems(baseItems)
                val topTen = cached.payload.topTenItems
                    .takeIf { it.isNotEmpty() }
                    ?.map { it.toHomeOnDemandItem() }
                    ?: deriveTopTenItems(baseItems)
                val bywRows = cached.payload.becauseYouWatchedRows.map { it.toHomeBecauseYouWatchedRow() }
                warmTabStateStore.saveHomeCatalog(
                    WarmHomeCatalog(
                        configFingerprint = fingerprint,
                        items = baseItems,
                        topMovieBackdropUrl = cached.payload.topMovieBackdropUrl,
                        topMovieOverview = cached.payload.topMovieOverview,
                        cachedAtEpochMs = cached.cachedAtEpochMs,
                        spotlightItems = spotlight,
                        topTenItems = topTen,
                        becauseYouWatchedRows = bywRows,
                        clearLogosByKey = cached.payload.clearLogosByKey,
                    ),
                )
            }
        }

        preloadVodKind(
            kind = VodCatalogKind.MOVIES,
            fingerprint = fingerprint,
            hasTmdbKey = secrets.hasTmdbApiKey,
            browseRows = browseRows,
        )
        preloadVodKind(
            kind = VodCatalogKind.SERIES,
            fingerprint = fingerprint,
            hasTmdbKey = secrets.hasTmdbApiKey,
            browseRows = browseRows,
        )
    }

    private fun preloadVodKind(
        kind: VodCatalogKind,
        fingerprint: String,
        hasTmdbKey: Boolean,
        browseRows: VodBrowseRowsConfig,
    ) {
        if (warmTabStateStore.getVodHub(kind, fingerprint) != null) return
        val disk = snapshotCache.readVodHub(kind, fingerprint) ?: return
        if (disk.payload.sourceKey != "tmdb" || !hasTmdbKey) return
        val bySub = HashMap<VodSubcategory, CachedVodShelf>()
        disk.payload.shelves.forEach { shelf ->
            val sub = runCatching { VodSubcategory.valueOf(shelf.subcategoryName) }.getOrNull()
            if (sub != null && sub.kind == kind && shelf.items.isNotEmpty()) {
                bySub[sub] = shelf
            }
        }
        if (bySub.isEmpty()) return

        val fetchedAtMap = HashMap<VodSubcategory, Long>()
        val targetSubcategories = VodSubcategory.shelvesFor(kind, browseRows)
        if (targetSubcategories.isEmpty()) return
        val shelves = targetSubcategories.map { sub ->
            val cachedShelf = bySub[sub]
            if (cachedShelf != null) {
                val items = cachedShelf.items.map { it.toVodPosterItem() }
                fetchedAtMap[sub] = cachedShelf.cachedAtEpochMs.takeIf { it > 0L } ?: disk.cachedAtEpochMs
                VodShelfState(
                    subcategory = sub,
                    items = items,
                    isLoading = false,
                    hasLoadedOnce = true,
                    pagination = VodPaginationState(
                        currentPage = 1,
                        totalPages = cachedShelf.totalPages.coerceAtLeast(1),
                        supportsPaging = cachedShelf.supportsPaging,
                    ),
                )
            } else {
                VodShelfState(subcategory = sub)
            }
        }
        val defaultSub = VodSubcategory.defaultFor(kind)
        val firstShelf = shelves.firstOrNull { it.subcategory == defaultSub } ?: shelves.firstOrNull()
        warmTabStateStore.saveVodHub(
            WarmVodHubState(
                configFingerprint = fingerprint,
                kind = kind,
                hasTmdbKey = true,
                items = firstShelf?.items.orEmpty(),
                totalResults = firstShelf?.items?.size,
                currentPage = 1,
                totalPages = firstShelf?.pagination?.effectiveTotalPages ?: 1,
                canLoadMore = firstShelf?.pagination?.canLoadMore ?: false,
                shelves = shelves,
                shelfFetchedAtMs = fetchedAtMap,
                activeShelfSubcategory = defaultSub,
            ),
        )
    }

    private suspend fun prewarmRoomBackedTabs() {
        val nowMs = System.currentTimeMillis()
        val sources = iptvSourceDao.getAllOnce()
        val categories = categoryDao.getAll().first()
        val secrets = vaultRepository.currentSecrets()
        val prefs = vaultRepository.playbackPrefs.first()
        val activeProfileId = secrets.activeIptvProfileId
        val activeScope = ActiveIptvFilter.resolveSqlSourceScope(sources, activeProfileId)
        val allScope = ActiveIptvFilter.resolveSqlSourceScope(sources, null)
        val allEnabledCount = if (allScope.isEmptyMatch) {
            0
        } else {
            channelDao.observeVisibleChannelCount(allScope.useSourceFilter, allScope.sourceIds).first()
        }
        val activeVisibleCount = if (activeScope.isEmptyMatch) {
            0
        } else if (activeScope == allScope) {
            allEnabledCount
        } else {
            channelDao.observeVisibleChannelCount(activeScope.useSourceFilter, activeScope.sourceIds).first()
        }
        val needLive = warmTabStateStore.getLiveTvUiState() == null && activeVisibleCount > 0
        val needEpg = warmTabStateStore.getEpgUiState() == null && activeVisibleCount > 0 && activeVisibleCount <= MAX_EPG_PREWARM_CHANNEL_TOTAL
        val channels = if (needLive || needEpg) {
            channelDao.observeVisibleAllCapped(
                useSourceFilter = activeScope.useSourceFilter,
                sourceIds = activeScope.sourceIds,
                limit = MAX_ROOM_PREWARM_CHANNELS,
            ).first()
        } else {
            emptyList()
        }

        if (needLive && channels.isNotEmpty()) {
            yield()
            val epgIds = channels.mapNotNull { it.effectiveEpgChannelId }.distinct()
            val programsByEpgId = if (epgIds.isEmpty()) {
                emptyMap()
            } else {
                epgQueryHelper.loadProgramsInWindow(
                    epgChannelIds = epgIds,
                    windowStartEpoch = nowMs - 3_600_000L,
                    windowEndEpoch = nowMs + 3_600_000L,
                )
            }
            val liveState = withContext(Dispatchers.Default) {
                val activeTitles = HashMap<Long, String>(channels.size)
                val activePrograms = HashMap<Long, com.nextv.data.db.entity.EpgProgramEntity>(channels.size)
                channels.forEach { ch ->
                    val epgId = ch.effectiveEpgChannelId ?: return@forEach
                    val active = programsByEpgId[epgId].orEmpty().firstOrNull { nowMs in it.startEpoch until it.endEpoch }
                    if (active != null) {
                        activePrograms[ch.id] = active
                        activeTitles[ch.id] = active.title
                    }
                }
                val filterState = LiveTvFilterState(profileId = activeProfileId)
                val result = LiveTvFilterEngine.filterAndSort(
                    sources = sources,
                    categories = categories,
                    channels = channels,
                    activeProgramTitlesByChannelId = activeTitles,
                    filter = filterState,
                    searchQuery = "",
                    pinnedCategories = prefs.pinnedLiveCategories,
                )
                val orderedIds = result.matchingChannels.map { it.channel.id }
                val rows = result.matchingChannels.map { item ->
                    val ch = item.channel
                    val active = activePrograms[ch.id]
                    LiveTvChannelRowUi(
                        channel = ch,
                        displayNumber = item.displayNumber,
                        currentProgramTitle = active?.title ?: EpgGridBuilder.NO_GUIDE_TITLE,
                        currentProgramTimeRange = active?.let { EpgQueryHelper.formatClockRange(it.startEpoch, it.endEpoch) },
                        progressFraction = active?.let { EpgQueryHelper.computeElapsedProgress(it.startEpoch, it.endEpoch, nowMs) } ?: 0f,
                        hasGuideData = active != null,
                        playbackRequest = PlaybackRequest.LiveChannel(
                            channelId = ch.id,
                            streamUrl = ch.streamUrl,
                            channelName = ch.effectiveName,
                            logoUrl = ch.logoUrl,
                            currentProgramTitle = active?.title,
                            channelIdsOrder = orderedIds,
                        ),
                    )
                }
                LiveTvUiState(
                    totalChannelCount = activeVisibleCount,
                    totalUnfilteredChannelCount = allEnabledCount,
                    categories = result.categoryItems,
                    selectedCategoryId = result.resolvedCategoryId,
                    channels = rows,
                    filterState = filterState.copy(categoryId = result.resolvedCategoryId),
                    profileOptions = LiveTvFilterEngine.buildProfileOptions(sources),
                )
            }
            warmTabStateStore.saveLiveTvUiState(liveState)
        }

        if (needEpg && channels.isNotEmpty()) {
            yield()
            val timeline = EpgGridBuilder.buildTimelineWindow(nowMs = nowMs)
            val epgIds = channels.mapNotNull { it.effectiveEpgChannelId }.distinct()
            val programsByEpgId = if (epgIds.isEmpty()) {
                emptyMap()
            } else {
                epgQueryHelper.loadProgramsInWindow(
                    epgChannelIds = epgIds,
                    windowStartEpoch = timeline.windowStartMs,
                    windowEndEpoch = timeline.windowEndMs,
                )
            }
            val epgState = withContext(Dispatchers.Default) {
                val activeTitles = HashMap<Long, String>(channels.size)
                channels.forEach { ch ->
                    val epgId = ch.effectiveEpgChannelId ?: return@forEach
                    programsByEpgId[epgId].orEmpty().firstOrNull { nowMs in it.startEpoch until it.endEpoch }?.let {
                        activeTitles[ch.id] = it.title
                    }
                }
                val filterState = LiveTvFilterState(profileId = activeProfileId)
                val result = LiveTvFilterEngine.filterAndSort(
                    sources = sources,
                    categories = categories,
                    channels = channels,
                    activeProgramTitlesByChannelId = activeTitles,
                    filter = filterState,
                    searchQuery = "",
                    pinnedCategories = prefs.pinnedLiveCategories,
                )
                val rows = result.matchingChannels.take(MAX_EPG_WARM_ROWS).map { item ->
                    val ch = item.channel
                    val programs = ch.effectiveEpgChannelId?.let { programsByEpgId[it].orEmpty() }.orEmpty()
                    EpgChannelRow(
                        channel = ch,
                        cells = EpgGridBuilder.buildRowCells(
                            channelId = ch.id,
                            programs = programs,
                            window = timeline,
                        ),
                    )
                }
                val activeRow = rows.firstOrNull()
                val activeCell = activeRow?.cells?.getOrNull(EpgGridBuilder.findBestCellIndexForAnchor(activeRow.cells, nowMs))
                EpgUiState(
                    timeline = timeline,
                    rows = rows,
                    totalUnfilteredChannelCount = allEnabledCount,
                    focusedChannel = activeRow?.channel,
                    focusedCell = activeCell,
                    anchorEpochMs = nowMs,
                    filterState = filterState.copy(categoryId = result.resolvedCategoryId),
                    profileOptions = LiveTvFilterEngine.buildProfileOptions(sources),
                )
            }
            warmTabStateStore.saveEpgUiState(epgState)
        }

        if (warmTabStateStore.getFavoritesUiState() == null) {
            yield()
            val progressList = watchProgressDao.getRecent(20).first()
            val favChannels = channelDao.getFavorites().first()
            val vodFavorites = vodFavoriteDao.getAll().first()
            val favOrderIds = favChannels.map { it.id }
            val channelCards = favChannels.map { ch ->
                FavoriteChannelCardUi(
                    channel = ch,
                    programTitle = "Live Broadcast",
                    programSubtitle = "No guide data",
                    progressFraction = 0f,
                    hasGuideData = false,
                    playbackRequest = PlaybackRequest.LiveChannel(
                        channelId = ch.id,
                        streamUrl = ch.streamUrl,
                        channelName = ch.effectiveName,
                        logoUrl = ch.logoUrl,
                        channelIdsOrder = favOrderIds,
                    ),
                )
            }
            val continueCards = progressList.filterNot { it.isCompleted }.map { entity ->
                val fraction = if (entity.durationMs > 0L) {
                    (entity.positionMs.toFloat() / entity.durationMs.toFloat()).coerceIn(0f, 1f)
                } else {
                    0.1f
                }
                val remaining = if (entity.durationMs > entity.positionMs) {
                    "${((entity.durationMs - entity.positionMs) / 60_000L).coerceAtLeast(1L)}m left"
                } else {
                    "Resume ${formatDurationMs(entity.positionMs)}"
                }
                val epCoords = WatchTrackingKeys.parseEpisodeCoords(entity.mediaKey)
                val resolvedTmdbId = epCoords?.first
                    ?: WatchTrackingKeys.parseSeriesTmdbId(entity.mediaKey)
                    ?: WatchTrackingKeys.parseMovieTmdbId(entity.mediaKey)
                val isSeries = epCoords != null ||
                    entity.mediaType.equals("tv", ignoreCase = true) ||
                    entity.mediaType.equals("series", ignoreCase = true)
                val normalizedType = if (isSeries) "tv" else "movie"
                ContinueWatchingCardUi(
                    mediaKey = entity.mediaKey,
                    title = entity.title,
                    mediaTypeLabel = entity.mediaType.uppercase().ifBlank { "VOD" },
                    posterUrl = entity.posterUrl,
                    progressFraction = fraction,
                    remainingLabel = remaining,
                    playbackRequest = PlaybackRequest.VodStream(
                        mediaKey = entity.mediaKey,
                        title = entity.title,
                        streamUrl = "",
                        posterUrl = entity.posterUrl,
                        backdropUrl = entity.posterUrl,
                        tmdbId = resolvedTmdbId?.toLong(),
                        seasonNumber = epCoords?.second,
                        episodeNumber = epCoords?.third,
                        resumePositionMs = entity.positionMs,
                        mediaType = normalizedType,
                    ),
                    tmdbId = resolvedTmdbId,
                    mediaType = normalizedType,
                    seasonNumber = epCoords?.second,
                    episodeNumber = epCoords?.third,
                    positionMs = entity.positionMs,
                )
            }
            val watchlistCards = vodFavorites.map { it.toVodPosterItem() }
            if (continueCards.isNotEmpty() || channelCards.isNotEmpty() || watchlistCards.isNotEmpty()) {
                warmTabStateStore.saveFavoritesUiState(
                    FavoritesUiState(
                        continueWatching = continueCards,
                        favoriteChannels = channelCards,
                        watchlistItems = watchlistCards,
                    ),
                )
            }
        }
    }

    private suspend fun prewarmMissingVodSnapshots() {
        val secrets = vaultRepository.currentSecrets()
        val apiKey = secrets.tmdbApiKey.trim()
        if (apiKey.isEmpty()) return
        val fingerprint = fingerprintProvider.currentFingerprint()
        val nowMs = System.currentTimeMillis()

        if (snapshotCache.readVodHub(VodCatalogKind.MOVIES, fingerprint) == null &&
            warmTabStateStore.getVodHub(VodCatalogKind.MOVIES, fingerprint) == null
        ) {
            val response = runCatching { tmdbApiClient.getTrendingMovies(apiKey, page = 1) }.getOrNull()
            if (response != null && response.results.isNotEmpty()) {
                val items = response.results.take(MAX_SNAPSHOT_ITEMS_PER_SHELF).map {
                    it.toVodPosterItem(forcedMediaType = "movie")
                }
                val shelf = CachedVodShelf(
                    subcategoryName = VodSubcategory.MOVIE_TRENDING.name,
                    cachedAtEpochMs = nowMs,
                    items = items.map { it.toCachedVodCard() },
                    totalResults = response.totalResults.takeIf { it > 0 } ?: items.size,
                    totalPages = response.totalPages.coerceAtLeast(1),
                    supportsPaging = true,
                )
                snapshotCache.writeVodHub(
                    kind = VodCatalogKind.MOVIES,
                    snapshot = VodHubSnapshot(
                        kindName = VodCatalogKind.MOVIES.name,
                        sourceKey = "tmdb",
                        shelves = listOf(shelf),
                    ),
                    configFingerprint = fingerprint,
                    cachedAtEpochMs = nowMs,
                )
            }
        }

        if (snapshotCache.readVodHub(VodCatalogKind.SERIES, fingerprint) == null &&
            warmTabStateStore.getVodHub(VodCatalogKind.SERIES, fingerprint) == null
        ) {
            val response = runCatching { tmdbApiClient.getTrendingTv(apiKey, page = 1) }.getOrNull()
            if (response != null && response.results.isNotEmpty()) {
                val items = response.results.take(MAX_SNAPSHOT_ITEMS_PER_SHELF).map {
                    it.toVodPosterItem(forcedMediaType = "tv")
                }
                val shelf = CachedVodShelf(
                    subcategoryName = VodSubcategory.SERIES_TRENDING.name,
                    cachedAtEpochMs = nowMs,
                    items = items.map { it.toCachedVodCard() },
                    totalResults = response.totalResults.takeIf { it > 0 } ?: items.size,
                    totalPages = response.totalPages.coerceAtLeast(1),
                    supportsPaging = true,
                )
                snapshotCache.writeVodHub(
                    kind = VodCatalogKind.SERIES,
                    snapshot = VodHubSnapshot(
                        kindName = VodCatalogKind.SERIES.name,
                        sourceKey = "tmdb",
                        shelves = listOf(shelf),
                    ),
                    configFingerprint = fingerprint,
                    cachedAtEpochMs = nowMs,
                )
            }
        }
    }

    private companion object {
        const val MAX_EPG_WARM_ROWS = 40
        const val MAX_ROOM_PREWARM_CHANNELS = 60
        const val MAX_EPG_PREWARM_CHANNEL_TOTAL = 200
    }
}
