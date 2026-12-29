package com.nextv.feature.vod

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nextv.core.crypto.VaultRepository
import com.nextv.core.crypto.VodBrowseRowsConfig
import com.nextv.core.network.SafeNetworkError
import com.nextv.data.addons.AddonRepository
import com.nextv.data.addons.StremioCatalogOption
import com.nextv.data.cache.CachedVodShelf
import com.nextv.data.cache.MAX_SNAPSHOT_ITEMS_PER_SHELF
import com.nextv.data.cache.MAX_SNAPSHOT_SHELVES
import com.nextv.data.cache.StartupConfigFingerprint
import com.nextv.data.cache.StartupSnapshotCache
import com.nextv.data.cache.VodHubSnapshot
import com.nextv.data.cache.WarmTabStateStore
import com.nextv.data.cache.WarmVodHubState
import com.nextv.data.cache.WarmVodPageEntry
import com.nextv.data.cache.toCachedVodCard
import com.nextv.data.db.dao.AddonDao
import com.nextv.data.db.dao.IptvSourceDao
import com.nextv.data.db.dao.VodFavoriteDao
import com.nextv.data.db.dao.WatchProgressDao
import com.nextv.data.db.entity.VodFavoriteEntity
import com.nextv.data.db.entity.WatchProgressEntity
import com.nextv.data.db.entity.normalizeVodMediaType
import com.nextv.data.db.entity.vodMediaKey
import com.nextv.data.metadata.SeasonalCollection
import com.nextv.data.metadata.TmdbApiClient
import com.nextv.data.metadata.TmdbGenreCatalog
import com.nextv.data.metadata.WatchTrackingKeys
import com.nextv.data.metadata.WatchTrackingRepository
import com.nextv.player.PlaybackRequest
import com.nextv.player.SmartPlayCurtainUi
import com.nextv.player.SmartResolveOutcome
import com.nextv.player.SmartVodPlaybackResolver
import com.nextv.player.formatDurationMs
import com.nextv.player.ui.CurtainLoadStage
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import javax.inject.Inject

data class PendingVodDetailNav(
    val tmdbId: Long,
    val mediaType: String,
    val stremioId: String? = null,
    val stremioAddonId: String? = null,
    val autoOpenStreamPicker: Boolean = false,
)

data class VodBrowseUiState(
    val kind: VodCatalogKind = VodCatalogKind.MOVIES,
    val filterState: VodFilterState = VodFilterState(),
    val searchQuery: String = "",
    val hasTmdbKey: Boolean = false,
    val hasRealDebridToken: Boolean = false,
    val isLoading: Boolean = false,
    val isResolvingDetail: Boolean = false,
    val errorMessage: String? = null,
    val items: List<VodPosterItem> = emptyList(),
    val totalResults: Int? = null,
    val currentPage: Int = 1,
    val totalPages: Int = 1,
    val isLoadingMore: Boolean = false,
    val canLoadMore: Boolean = false,
    val loadMoreError: String? = null,
    val browseMode: VodBrowseMode = VodBrowseMode.SHELF_HUB,
    val browseRowsConfig: VodBrowseRowsConfig = VodBrowseRowsConfig(),
    val shelves: List<VodShelfState> = emptyList(),
    val heroTrendingItems: List<VodPosterItem> = emptyList(),
    val heroClearLogos: Map<String, String?> = emptyMap(),
    val continueWatchingItems: List<VodContinueWatchingItem> = emptyList(),
    val trendingSearchChips: List<String> = emptyList(),
    val activeShelfSubcategory: VodSubcategory? = null,
    val seeAllSubcategory: VodSubcategory? = null,
    val returnToShelfAfterGrid: Pair<VodSubcategory, String?>? = null,
    val stremioCatalogs: List<StremioCatalogOption> = emptyList(),
    val draftPreviewCount: Int? = null,
    val isDraftPreviewLoading: Boolean = false,
    val focusedItem: VodPosterItem? = null,
    val lastFocusedMediaKey: String? = null,
    val lastFocusedTmdbId: Long? = null,
    val focusedClearLogoUrl: String? = null,
    val focusedClearLogoMediaKey: String? = null,
    val favoriteKeys: Set<String> = emptySet(),
    val watchedKeys: Set<String> = emptySet(),
    val unwatchedEpisodeCounts: Map<Int, Int> = emptyMap(),
    val pendingDetailNav: PendingVodDetailNav? = null,
    val smartPlayCurtain: SmartPlayCurtainUi? = null,
    val pendingPlaybackRequest: PlaybackRequest.VodStream? = null,
) {
    val canBrowse: Boolean
        get() = hasTmdbKey || stremioCatalogs.isNotEmpty()
}

private data class VodQueryCacheKey(
    val kind: VodCatalogKind,
    val filter: VodFilterState,
    val normalizedSearch: String,
) {
    fun storageKey(): String =
        "${kind.name}|${filter.catalogSource.key}|${filter.subcategory?.name.orEmpty()}|" +
            "${filter.sort.name}|${filter.effectiveGenres.sorted().joinToString(",")}|" +
            "${filter.minRating ?: ""}|${filter.seasonalCollection.name}|" +
            "${filter.network.name}|${filter.decade.name}|$normalizedSearch"
}

private data class VodConfigKey(
    val tmdbApiKey: String,
    val browseRowsConfig: VodBrowseRowsConfig,
    val configFingerprint: String,
)

private data class CachedCatalogPage(
    val items: List<VodPosterItem>,
    val totalResults: Int,
    val currentPage: Int = 1,
    val totalPages: Int = 1,
    val supportsPaging: Boolean = false,
    val fetchedAtEpochMs: Long = 0L,
)

private data class VodCatalogRawState(
    val kind: VodCatalogKind = VodCatalogKind.MOVIES,
    val filterState: VodFilterState = VodFilterState(),
    val searchQuery: String = "",
    val hasTmdbKey: Boolean = false,
    val isLoading: Boolean = false,
    val isResolvingDetail: Boolean = false,
    val errorMessage: String? = null,
    val items: List<VodPosterItem> = emptyList(),
    val totalResults: Int? = null,
    val currentPage: Int = 1,
    val totalPages: Int = 1,
    val isLoadingMore: Boolean = false,
    val canLoadMore: Boolean = false,
    val loadMoreError: String? = null,
    val shelves: List<VodShelfState> = emptyList(),
    val browseRowsConfig: VodBrowseRowsConfig = VodBrowseRowsConfig(),
    val heroTrendingFallbackItems: List<VodPosterItem> = emptyList(),
    val heroClearLogos: Map<String, String?> = emptyMap(),
    val activeShelfSubcategory: VodSubcategory? = null,
    val seeAllSubcategory: VodSubcategory? = null,
    val returnToShelfAfterGrid: Pair<VodSubcategory, String?>? = null,
    val draftPreviewCount: Int? = null,
    val isDraftPreviewLoading: Boolean = false,
    val lastFocusedMediaKey: String? = null,
    val lastFocusedTmdbId: Long? = null,
    val focusedClearLogoUrl: String? = null,
    val focusedClearLogoMediaKey: String? = null,
    val pendingDetailNav: PendingVodDetailNav? = null,
    val smartPlayCurtain: SmartPlayCurtainUi? = null,
    val pendingPlaybackRequest: PlaybackRequest.VodStream? = null,
)

@HiltViewModel
class VodBrowseViewModel internal constructor(
    private val tmdbApiClient: TmdbApiClient,
    private val vaultRepository: VaultRepository,
    private val vodFavoriteDao: VodFavoriteDao? = null,
    watchProgressDao: WatchProgressDao? = null,
    private val nowProvider: () -> Long = System::currentTimeMillis,
    private val addonRepository: AddonRepository? = null,
    private val nowDateProvider: () -> LocalDate = LocalDate::now,
    private val previewDebounceMs: Long = PREVIEW_DEBOUNCE_MS,
    private val watchTrackingRepository: WatchTrackingRepository? = null,
    private val smartVodPlaybackResolver: SmartVodPlaybackResolver? = null,
    private val startupSnapshotCache: StartupSnapshotCache? = null,
    private val warmTabStateStore: WarmTabStateStore? = null,
    private val addonDao: AddonDao? = null,
    private val iptvSourceDao: IptvSourceDao? = null,
) : ViewModel() {

    @Inject
    constructor(
        tmdbApiClient: TmdbApiClient,
        vaultRepository: VaultRepository,
        vodFavoriteDao: VodFavoriteDao,
        watchProgressDao: WatchProgressDao,
        addonRepository: AddonRepository,
        watchTrackingRepository: WatchTrackingRepository,
        smartVodPlaybackResolver: SmartVodPlaybackResolver,
        startupSnapshotCache: StartupSnapshotCache,
        warmTabStateStore: WarmTabStateStore,
        addonDao: AddonDao,
        iptvSourceDao: IptvSourceDao,
    ) : this(
        tmdbApiClient = tmdbApiClient,
        vaultRepository = vaultRepository,
        vodFavoriteDao = vodFavoriteDao,
        watchProgressDao = watchProgressDao,
        nowProvider = System::currentTimeMillis,
        addonRepository = addonRepository,
        nowDateProvider = LocalDate::now,
        watchTrackingRepository = watchTrackingRepository,
        smartVodPlaybackResolver = smartVodPlaybackResolver,
        startupSnapshotCache = startupSnapshotCache,
        warmTabStateStore = warmTabStateStore,
        addonDao = addonDao,
        iptvSourceDao = iptvSourceDao,
    )

    private val watchProgressDaoRef: WatchProgressDao? = watchProgressDao
    private val rawState = MutableStateFlow(VodCatalogRawState())
    private val stremioCatalogsFlow = MutableStateFlow<List<StremioCatalogOption>>(emptyList())
    private val continueWatchingArtworkFlow = MutableStateFlow(
        warmTabStateStore?.getContinueWatchingArtwork().orEmpty(),
    )
    private val _uiState = MutableStateFlow(VodBrowseUiState())
    val uiState: StateFlow<VodBrowseUiState> = _uiState.asStateFlow()
    private val pageCache = mutableMapOf<VodQueryCacheKey, CachedCatalogPage>()
    private val pageOneSnapshotCache = mutableMapOf<VodSubcategory, List<VodPosterItem>>()
    private val shelfFetchedAtMs = mutableMapOf<VodSubcategory, Long>()
    private var initializedKind: VodCatalogKind? = null
    private var activeConfigFingerprint: String = ""
    private var hydratedFingerprint: String? = null
    private var observeJob: Job? = null
    private var catalogsJob: Job? = null
    private var fetchJob: Job? = null
    private var loadMoreJob: Job? = null
    private val shelfFetchJobs = mutableMapOf<VodSubcategory, Job>()
    private val shelfLoadMoreJobs = mutableMapOf<VodSubcategory, Job>()
    private var heroTrendingJob: Job? = null
    private var heroLogoJob: Job? = null
    private var continueArtworkJob: Job? = null
    private var searchDebounceJob: Job? = null
    private var previewJob: Job? = null
    private var resolveDetailJob: Job? = null
    private var smartPlayJob: Job? = null
    private var clearLogoJob: Job? = null
    private var diskSaveJob: Job? = null
    private var warmCacheHydrateJob: Job? = null
    private val clearLogoCache = mutableMapOf<String, String?>()
    private var cachedApiKey: String = ""
    private var latestBrowseRowsConfig: VodBrowseRowsConfig = VodBrowseRowsConfig()
    private var latestHasRealDebridToken: Boolean = false
    private var latestFavorites: List<VodFavoriteEntity> = emptyList()
    private var latestProgressList: List<WatchProgressEntity> = emptyList()
    private var latestWatchedKeys: Set<String> = emptySet()
    private var latestUnwatchedCounts: Map<Int, Int> = emptyMap()

    private val trackingSignalsFlow = combine(
        watchTrackingRepository?.observeWatchedKeys() ?: flowOf(emptySet()),
        watchTrackingRepository?.observeUnwatchedEpisodeCounts() ?: flowOf(emptyMap()),
        continueWatchingArtworkFlow,
    ) { watchedKeys, unwatchedCounts, artwork ->
        Triple(watchedKeys, unwatchedCounts, artwork)
    }

    init {
        viewModelScope.launch {
            combine(
                rawState,
                vaultRepository.secrets,
                vodFavoriteDao?.getAll() ?: flowOf(emptyList()),
                watchProgressDao?.getRecent(20) ?: flowOf(emptyList()),
                combine(stremioCatalogsFlow, trackingSignalsFlow) { catalogs, tracking ->
                    catalogs to tracking
                },
            ) { raw, secrets, favorites, progressList, (catalogs, tracking) ->
                val (watchedKeys, unwatchedCounts, artworkMap) = tracking
                latestHasRealDebridToken = secrets.hasRealDebridToken
                latestFavorites = favorites
                latestProgressList = progressList
                latestWatchedKeys = watchedKeys
                latestUnwatchedCounts = unwatchedCounts
                buildUiState(
                    raw = raw,
                    hasRealDebridToken = secrets.hasRealDebridToken,
                    favorites = favorites,
                    progressList = progressList,
                    catalogs = catalogs,
                    watchedKeys = watchedKeys,
                    unwatchedCounts = unwatchedCounts,
                    artworkMap = artworkMap,
                )
            }
                .flowOn(Dispatchers.Default)
                .collect { next ->
                    _uiState.value = next
                }
        }
    }

    private fun buildUiState(
        raw: VodCatalogRawState,
        hasRealDebridToken: Boolean,
        favorites: List<VodFavoriteEntity>,
        progressList: List<WatchProgressEntity>,
        catalogs: List<StremioCatalogOption>,
        watchedKeys: Set<String>,
        unwatchedCounts: Map<Int, Int>,
        artworkMap: Map<String, Pair<String?, String?>> = continueWatchingArtworkFlow.value,
    ): VodBrowseUiState {
        val progressMap = buildProgressMap(progressList)
        val enrichedItems = enrichItemsWithProgress(raw.items, progressMap)
        val enrichedShelves = enrichShelvesWithProgress(raw.shelves, progressMap)
        val browseMode = resolveVodBrowseMode(
            filterState = raw.filterState,
            searchQuery = raw.searchQuery,
            seeAllSubcategory = raw.seeAllSubcategory,
            hasTmdbKey = raw.hasTmdbKey,
            defaultStremioCatalogKey = catalogs.firstOrNull()?.key,
        )
        val trendingSub = VodSubcategory.defaultFor(raw.kind)
        val trendingShelfItems = enrichedShelves
            .firstOrNull { it.subcategory == trendingSub }
            ?.items
            .orEmpty()
        val firstPopulatedShelfItems = enrichedShelves
            .firstOrNull { it.items.isNotEmpty() }
            ?.items
            .orEmpty()
        val heroSourceItems = when {
            trendingShelfItems.isNotEmpty() -> trendingShelfItems
            raw.heroTrendingFallbackItems.isNotEmpty() -> raw.heroTrendingFallbackItems
            firstPopulatedShelfItems.isNotEmpty() -> firstPopulatedShelfItems
            else -> enrichedItems
        }
        val heroTrendingItems = heroSourceItems
            .filter { !it.backdropUrl.isNullOrBlank() || !it.posterUrl.isNullOrBlank() }
            .ifEmpty { heroSourceItems }
            .take(VOD_HERO_CAROUSEL_MAX_ITEMS)
        val trendingSearchChips = deriveTrendingSearchChips(
            titles = (trendingShelfItems + raw.heroTrendingFallbackItems + firstPopulatedShelfItems)
                .map { it.title },
            maxCount = VOD_TRENDING_SEARCH_CHIPS_MAX,
        )
        val continueWatchingItems = buildContinueWatchingItemsForKind(
            kind = raw.kind,
            progressList = progressList,
            shelves = enrichedShelves,
            artworkMap = artworkMap,
        )
        val focusedItem = if (browseMode == VodBrowseMode.SHELF_HUB) {
            val activeShelf = raw.activeShelfSubcategory?.let { sub ->
                enrichedShelves.firstOrNull { it.subcategory == sub }
            }
            raw.lastFocusedMediaKey?.let { key ->
                activeShelf?.items?.firstOrNull { it.mediaKey == key }
                    ?: enrichedShelves.firstNotNullOfOrNull { shelf ->
                        shelf.items.firstOrNull { it.mediaKey == key }
                    }
            } ?: raw.lastFocusedTmdbId?.takeIf { it > 0L }?.let { id ->
                activeShelf?.items?.firstOrNull { it.tmdbId == id }
                    ?: enrichedShelves.firstNotNullOfOrNull { shelf ->
                        shelf.items.firstOrNull { it.tmdbId == id }
                    }
            } ?: enrichedShelves.firstOrNull { it.items.isNotEmpty() }?.items?.firstOrNull()
                ?: enrichedItems.firstOrNull()
        } else {
            raw.lastFocusedMediaKey?.let { key ->
                enrichedItems.firstOrNull { it.mediaKey == key }
            } ?: raw.lastFocusedTmdbId?.takeIf { it > 0L }?.let { id ->
                enrichedItems.firstOrNull { it.tmdbId == id }
            } ?: enrichedItems.firstOrNull()
        }

        return VodBrowseUiState(
            kind = raw.kind,
            filterState = raw.filterState,
            searchQuery = raw.searchQuery,
            hasTmdbKey = raw.hasTmdbKey,
            hasRealDebridToken = hasRealDebridToken,
            isLoading = raw.isLoading,
            isResolvingDetail = raw.isResolvingDetail,
            errorMessage = raw.errorMessage,
            items = enrichedItems,
            totalResults = raw.totalResults,
            currentPage = raw.currentPage,
            totalPages = raw.totalPages,
            isLoadingMore = raw.isLoadingMore,
            canLoadMore = raw.canLoadMore,
            loadMoreError = raw.loadMoreError,
            browseMode = browseMode,
            browseRowsConfig = raw.browseRowsConfig,
            shelves = enrichedShelves,
            heroTrendingItems = heroTrendingItems,
            heroClearLogos = raw.heroClearLogos,
            continueWatchingItems = continueWatchingItems,
            trendingSearchChips = trendingSearchChips,
            activeShelfSubcategory = raw.activeShelfSubcategory,
            seeAllSubcategory = raw.seeAllSubcategory,
            returnToShelfAfterGrid = raw.returnToShelfAfterGrid,
            stremioCatalogs = catalogs,
            draftPreviewCount = raw.draftPreviewCount,
            isDraftPreviewLoading = raw.isDraftPreviewLoading,
            focusedItem = focusedItem,
            lastFocusedMediaKey = raw.lastFocusedMediaKey,
            lastFocusedTmdbId = raw.lastFocusedTmdbId,
            focusedClearLogoUrl = raw.focusedClearLogoUrl,
            focusedClearLogoMediaKey = raw.focusedClearLogoMediaKey,
            favoriteKeys = favorites.mapTo(HashSet(favorites.size)) { it.mediaKey },
            watchedKeys = watchedKeys,
            unwatchedEpisodeCounts = unwatchedCounts,
            pendingDetailNav = raw.pendingDetailNav,
            smartPlayCurtain = raw.smartPlayCurtain,
            pendingPlaybackRequest = raw.pendingPlaybackRequest,
        )
    }

    fun initialize(kind: VodCatalogKind) {
        if (initializedKind == kind) return
        initializedKind = kind
        pageCache.clear()
        pageOneSnapshotCache.clear()
        shelfFetchedAtMs.clear()
        cancelAllShelfJobs()

        val warm = warmTabStateStore?.getVodHub(kind)
        if (warm != null && warm.shelves.isNotEmpty()) {
            hydratedFingerprint = warm.configFingerprint
            activeConfigFingerprint = warm.configFingerprint
            shelfFetchedAtMs.putAll(warm.shelfFetchedAtMs)
            stremioCatalogsFlow.value = warm.stremioCatalogs
            val seededRaw = VodCatalogRawState(
                kind = kind,
                filterState = warm.filterState,
                searchQuery = warm.searchQuery,
                hasTmdbKey = warm.hasTmdbKey,
                isLoading = false,
                items = warm.items,
                totalResults = warm.totalResults,
                currentPage = warm.currentPage,
                totalPages = warm.totalPages,
                canLoadMore = warm.canLoadMore,
                shelves = warm.shelves,
                activeShelfSubcategory = warm.activeShelfSubcategory ?: VodSubcategory.defaultFor(kind),
                seeAllSubcategory = warm.seeAllSubcategory,
                lastFocusedMediaKey = warm.lastFocusedMediaKey,
                lastFocusedTmdbId = warm.lastFocusedTmdbId,
                focusedClearLogoUrl = warm.focusedClearLogoUrl,
                focusedClearLogoMediaKey = warm.focusedClearLogoMediaKey,
            )
            rawState.value = seededRaw
            _uiState.value = buildUiState(
                raw = seededRaw,
                hasRealDebridToken = latestHasRealDebridToken,
                favorites = latestFavorites,
                progressList = latestProgressList,
                catalogs = warm.stremioCatalogs,
                watchedKeys = latestWatchedKeys,
                unwatchedCounts = latestUnwatchedCounts,
            )
            warmCacheHydrateJob?.cancel()
            warmCacheHydrateJob = viewModelScope.launch {
                val (rebuiltPages, rebuiltSnapshots) = withContext(Dispatchers.Default) {
                    val pages = HashMap<VodQueryCacheKey, CachedCatalogPage>()
                    val snapshots = HashMap<VodSubcategory, List<VodPosterItem>>()
                    val shelfSource = if (warm.hasTmdbKey) {
                        VodCatalogSource.TmdbDiscover
                    } else {
                        warm.stremioCatalogs.firstOrNull()?.let(VodCatalogSource::StremioCatalog)
                            ?: VodCatalogSource.TmdbDiscover
                    }
                    warm.shelves.forEach { shelf ->
                        if (shelf.items.isNotEmpty()) {
                            snapshots[shelf.subcategory] = shelf.items.take(MAX_SNAPSHOT_ITEMS_PER_SHELF)
                            val shelfFilter = VodFilterState(
                                catalogSource = shelfSource,
                                subcategory = shelf.subcategory,
                                sort = shelf.subcategory.defaultSort,
                            )
                            val shelfKey = VodQueryCacheKey(
                                kind = kind,
                                filter = shelfFilter,
                                normalizedSearch = "",
                            )
                            pages[shelfKey] = CachedCatalogPage(
                                items = shelf.items,
                                totalResults = shelf.items.size,
                                currentPage = shelf.pagination.currentPage,
                                totalPages = shelf.pagination.effectiveTotalPages,
                                supportsPaging = shelf.pagination.supportsPaging,
                                fetchedAtEpochMs = warm.shelfFetchedAtMs[shelf.subcategory] ?: 0L,
                            )
                        }
                    }
                    pages to snapshots
                }
                if (initializedKind == kind) {
                    clearLogoCache.clear()
                    clearLogoCache.putAll(warm.clearLogoCache)
                    pageOneSnapshotCache.putAll(rebuiltSnapshots)
                    rebuiltPages.forEach { (key, value) ->
                        pageCache.putIfAbsent(key, value)
                    }
                }
            }
        } else {
            val initialSubs = VodSubcategory.shelvesFor(kind, latestBrowseRowsConfig)
            val initialShelves = initialSubs.map { VodShelfState(subcategory = it) }
            val initialRaw = VodCatalogRawState(
                kind = kind,
                browseRowsConfig = latestBrowseRowsConfig,
                shelves = initialShelves,
                activeShelfSubcategory = initialSubs.firstOrNull() ?: VodSubcategory.defaultFor(kind),
            )
            rawState.value = initialRaw
            _uiState.value = buildUiState(
                raw = initialRaw,
                hasRealDebridToken = latestHasRealDebridToken,
                favorites = latestFavorites,
                progressList = latestProgressList,
                catalogs = stremioCatalogsFlow.value,
                watchedKeys = latestWatchedKeys,
                unwatchedCounts = latestUnwatchedCounts,
            )
        }

        catalogsJob?.cancel()
        catalogsJob = addonRepository?.let { repo ->
            viewModelScope.launch {
                repo.observeCatalogOptions(kind.mediaType).collect { options ->
                    stremioCatalogsFlow.value = options
                    val current = rawState.value
                    val currentSource = current.filterState.catalogSource
                    if (currentSource is VodCatalogSource.StremioCatalog &&
                        options.none { it.key == currentSource.key }
                    ) {
                        val fallbackSource = if (cachedApiKey.isNotEmpty()) {
                            VodCatalogSource.TmdbDiscover
                        } else {
                            options.firstOrNull()?.let(VodCatalogSource::StremioCatalog)
                                ?: VodCatalogSource.TmdbDiscover
                        }
                        applyFilter(current.filterState.copy(catalogSource = fallbackSource))
                    } else if (cachedApiKey.isEmpty() &&
                        currentSource is VodCatalogSource.TmdbDiscover &&
                        options.isNotEmpty()
                    ) {
                        val autoFilter = current.filterState.copy(
                            catalogSource = VodCatalogSource.StremioCatalog(options.first()),
                        )
                        rawState.update { it.copy(filterState = autoFilter) }
                        loadCatalog(
                            kind = kind,
                            filter = autoFilter,
                            searchQuery = current.searchQuery,
                            apiKey = cachedApiKey,
                        )
                    }
                }
            }
        }
        observeJob?.cancel()
        observeJob = viewModelScope.launch {
            combine(
                vaultRepository.secrets,
                vaultRepository.playbackPrefs.map { it.vodBrowseRows }.distinctUntilChanged(),
                addonDao?.getEnabled() ?: flowOf(emptyList()),
                iptvSourceDao?.getAll() ?: flowOf(emptyList()),
            ) { secrets, browseRows, enabledAddons, sources ->
                val fingerprint = StartupConfigFingerprint.fromSecrets(
                    secrets = secrets,
                    enabledAddonManifestUrls = if (addonDao != null) {
                        enabledAddons.map { it.manifestUrl }
                    } else {
                        null
                    },
                    roomSourceKeys = if (iptvSourceDao != null) {
                        sources.map { "${it.id}:${it.profileId.orEmpty()}:${it.type}:${it.isEnabled}" }
                    } else {
                        null
                    },
                    vodBrowseRows = browseRows,
                )
                VodConfigKey(
                    tmdbApiKey = secrets.tmdbApiKey.trim(),
                    browseRowsConfig = browseRows,
                    configFingerprint = fingerprint,
                )
            }
                .flowOn(Dispatchers.Default)
                .distinctUntilChanged()
                .collect { config ->
                    val key = config.tmdbApiKey
                    val browseRows = config.browseRowsConfig
                    val fingerprint = config.configFingerprint
                    warmTabStateStore?.invalidateIfFingerprintChanged(fingerprint)
                    activeConfigFingerprint = fingerprint

                    val keyChanged = key != cachedApiKey
                    val rowsChanged = browseRows != latestBrowseRowsConfig
                    val fingerprintChangedAfterHydrate = hydratedFingerprint != null && hydratedFingerprint != fingerprint
                    val isFirstKeyObservation = cachedApiKey.isEmpty() && hydratedFingerprint == fingerprint
                    latestBrowseRowsConfig = browseRows
                    if ((keyChanged && !isFirstKeyObservation) || rowsChanged || fingerprintChangedAfterHydrate) {
                        pageCache.clear()
                        pageOneSnapshotCache.clear()
                        shelfFetchedAtMs.clear()
                        cancelAllShelfJobs()
                        hydratedFingerprint = null
                        val nextSubs = VodSubcategory.shelvesFor(kind, browseRows)
                        rawState.update { current ->
                            current.copy(
                                browseRowsConfig = browseRows,
                                shelves = nextSubs.map { VodShelfState(subcategory = it) },
                                activeShelfSubcategory = nextSubs.firstOrNull() ?: VodSubcategory.defaultFor(kind),
                            )
                        }
                    } else {
                        rawState.update { current ->
                            if (current.browseRowsConfig == browseRows) current else current.copy(browseRowsConfig = browseRows)
                        }
                    }
                    cachedApiKey = key

                    val current = rawState.value
                    if (key.isEmpty()) {
                        rawState.update { it.copy(hasTmdbKey = false) }
                        if (current.filterState.catalogSource is VodCatalogSource.TmdbDiscover) {
                            val firstCatalog = stremioCatalogsFlow.value.firstOrNull()
                            if (firstCatalog != null) {
                                val stremioFilter = current.filterState.copy(
                                    catalogSource = VodCatalogSource.StremioCatalog(firstCatalog),
                                )
                                rawState.update { it.copy(filterState = stremioFilter) }
                                loadCatalog(
                                    kind = kind,
                                    filter = stremioFilter,
                                    searchQuery = current.searchQuery,
                                    apiKey = key,
                                )
                            } else {
                                fetchJob?.cancel()
                                loadMoreJob?.cancel()
                                rawState.update {
                                    it.copy(
                                        hasTmdbKey = false,
                                        isLoading = false,
                                        isLoadingMore = false,
                                        canLoadMore = false,
                                        loadMoreError = null,
                                        currentPage = 1,
                                        totalPages = 1,
                                        errorMessage = null,
                                        items = emptyList(),
                                        totalResults = null,
                                    )
                                }
                            }
                        }
                    } else {
                        rawState.update { it.copy(hasTmdbKey = true) }
                        hydrateDefaultHubAndRevalidate(
                            kind = kind,
                            apiKey = key,
                            configFingerprint = fingerprint,
                        )
                        if (!browseRows.showTrendingToday && browseRows.hasAnyEnabled) {
                            ensureHeroTrendingFallbackLoaded(kind = kind, apiKey = key)
                        }
                    }
                }
        }
    }

    fun applyFilter(filter: VodFilterState) {
        val state = rawState.value
        val normalized = normalizeFilter(filter)
        previewJob?.cancel()
        loadMoreJob?.cancel()
        rawState.update {
            it.copy(
                filterState = normalized,
                seeAllSubcategory = null,
                returnToShelfAfterGrid = null,
                errorMessage = null,
                currentPage = 1,
                totalPages = 1,
                isLoadingMore = false,
                canLoadMore = false,
                loadMoreError = null,
                lastFocusedMediaKey = null,
                lastFocusedTmdbId = null,
                draftPreviewCount = null,
                isDraftPreviewLoading = false,
            )
        }
        loadCatalog(
            kind = state.kind,
            filter = normalized,
            searchQuery = state.searchQuery,
            apiKey = cachedApiKey,
        )
    }

    fun selectSubcategory(subcategory: VodSubcategory) {
        val state = rawState.value
        if (subcategory.kind != state.kind) return
        val nextFilter = state.filterState.copy(
            subcategory = subcategory,
            genreLabel = "All",
            selectedGenres = emptySet(),
            sort = if (subcategory.defaultSort != VodSortOption.TRENDING) {
                subcategory.defaultSort
            } else {
                VodSortOption.TRENDING
            },
        )
        applyFilter(nextFilter)
    }

    fun ensureShelvesLoadedAround(visibleShelfIndex: Int) {
        val state = rawState.value
        val defaultCatalogKey = stremioCatalogsFlow.value.firstOrNull()?.key
        val mode = resolveVodBrowseMode(
            filterState = state.filterState,
            searchQuery = state.searchQuery,
            seeAllSubcategory = state.seeAllSubcategory,
            hasTmdbKey = state.hasTmdbKey,
            defaultStremioCatalogKey = defaultCatalogKey,
        )
        if (mode != VodBrowseMode.SHELF_HUB) return
        val baseSource = resolveBaseHubSource(state) ?: return
        val shelves = state.shelves
        if (shelves.isEmpty()) return

        val nowMs = nowProvider()
        val indices = resolveShelfIndicesToLoad(
            visibleShelfIndex = visibleShelfIndex,
            totalShelfCount = shelves.size,
        )
        for (idx in indices) {
            val shelf = shelves.getOrNull(idx) ?: continue
            if (shelf.isLoading) continue
            if (shelfFetchJobs[shelf.subcategory]?.isActive == true) continue
            if (shelfLoadMoreJobs[shelf.subcategory]?.isActive == true) continue
            // Shelf #0 shares the primary fetchJob launched by loadCatalog().
            if (idx == 0 && fetchJob?.isActive == true) continue

            if (shelf.hasLoadedOnce && shelf.items.isNotEmpty()) {
                val fetchedAt = shelfFetchedAtMs[shelf.subcategory]
                val ttlMs = vodShelfRefreshTtlMs(shelf.subcategory)
                val isFresh = fetchedAt != null && (nowMs - fetchedAt) in 0L until ttlMs
                if (isFresh) continue
                fetchShelfPageOne(
                    kind = state.kind,
                    subcategory = shelf.subcategory,
                    baseSource = baseSource,
                    apiKey = cachedApiKey,
                    isQuietBackgroundRefresh = true,
                )
            } else if (!shelf.hasLoadedOnce) {
                fetchShelfPageOne(
                    kind = state.kind,
                    subcategory = shelf.subcategory,
                    baseSource = baseSource,
                    apiKey = cachedApiKey,
                    isQuietBackgroundRefresh = false,
                )
            }
        }
    }

    fun loadNextPageForShelf(subcategory: VodSubcategory) {
        val state = rawState.value
        if (!state.hasTmdbKey) return
        val apiKey = cachedApiKey
        if (apiKey.isEmpty()) return
        val shelf = state.shelves.firstOrNull { it.subcategory == subcategory } ?: return
        if (shelf.isLoading || !shelf.pagination.canLoadMore) return
        if (shelfLoadMoreJobs[subcategory]?.isActive == true) return
        val nextPage = shelf.pagination.currentPage + 1
        if (nextPage > VOD_MAX_TMDB_PAGES) {
            updateShelf(subcategory) { it.copy(pagination = it.pagination.copy(supportsPaging = false)) }
            return
        }

        val shelfFilter = VodFilterState(
            catalogSource = VodCatalogSource.TmdbDiscover,
            subcategory = subcategory,
            sort = subcategory.defaultSort,
            network = subcategory.networkFacet,
        )
        val cacheKey = VodQueryCacheKey(
            kind = state.kind,
            filter = shelfFilter,
            normalizedSearch = "",
        )
        updateShelf(subcategory) {
            it.copy(pagination = it.pagination.copy(isLoadingMore = true, loadMoreError = null))
        }
        shelfLoadMoreJobs[subcategory]?.cancel()
        shelfLoadMoreJobs[subcategory] = viewModelScope.launch {
            try {
                val pageResult = executeCatalogQuery(
                    kind = state.kind,
                    filter = shelfFilter,
                    searchQuery = "",
                    apiKey = apiKey,
                    page = nextPage,
                )
                rawState.update { current ->
                    if (current.kind != state.kind || cachedApiKey != apiKey) {
                        return@update current
                    }
                    val nextShelves = current.shelves.map { existing ->
                        if (existing.subcategory != subcategory) {
                            existing
                        } else {
                            val merged = mergePaginatedVodItems(existing.items, pageResult.items)
                            val cappedTotal = minOf(maxOf(pageResult.totalPages, nextPage), VOD_MAX_TMDB_PAGES)
                            pageCache[cacheKey] = CachedCatalogPage(
                                items = merged,
                                totalResults = maxOf(pageResult.totalResults, merged.size),
                                currentPage = nextPage,
                                totalPages = cappedTotal,
                                supportsPaging = pageResult.supportsPaging,
                                fetchedAtEpochMs = shelfFetchedAtMs[subcategory] ?: nowProvider(),
                            )
                            existing.copy(
                                items = merged,
                                isLoading = false,
                                hasLoadedOnce = true,
                                pagination = VodPaginationState(
                                    currentPage = nextPage,
                                    totalPages = cappedTotal,
                                    isLoadingMore = false,
                                    loadMoreError = null,
                                    supportsPaging = pageResult.supportsPaging && pageResult.items.isNotEmpty(),
                                ),
                            )
                        }
                    }
                    current.copy(shelves = nextShelves)
                }
                persistWarmHubState()
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                updateShelf(subcategory) {
                    it.copy(
                        pagination = it.pagination.copy(
                            isLoadingMore = false,
                            loadMoreError = SafeNetworkError.summarize(t),
                        ),
                    )
                }
            }
        }
    }

    fun rememberFocusedShelfItem(
        subcategory: VodSubcategory,
        item: VodPosterItem,
    ) {
        var nextShelves: List<VodShelfState>? = null
        rawState.update { current ->
            val updatedShelves = current.shelves.map { shelf ->
                if (shelf.subcategory == subcategory && shelf.lastFocusedMediaKey != item.mediaKey) {
                    shelf.copy(lastFocusedMediaKey = item.mediaKey)
                } else {
                    shelf
                }
            }
            nextShelves = updatedShelves
            current.copy(
                activeShelfSubcategory = subcategory,
                lastFocusedMediaKey = item.mediaKey,
                lastFocusedTmdbId = item.tmdbId.takeIf { it > 0L },
                shelves = updatedShelves,
            )
        }
        val current = rawState.value
        warmTabStateStore?.updateVodHubFocus(
            kind = current.kind,
            activeShelfSubcategory = subcategory,
            lastFocusedMediaKey = item.mediaKey,
            lastFocusedTmdbId = item.tmdbId.takeIf { it > 0L },
            updatedShelves = nextShelves,
        )
    }

    fun openSeeAll(subcategory: VodSubcategory) {
        val state = rawState.value
        if (subcategory.kind != state.kind) return
        val shelf = state.shelves.firstOrNull { it.subcategory == subcategory }
        val baseSource = resolveBaseHubSource(state) ?: VodCatalogSource.TmdbDiscover
        val nextFilter = normalizeFilter(
            VodFilterState(
                catalogSource = baseSource,
                subcategory = subcategory,
                sort = subcategory.defaultSort,
                network = subcategory.networkFacet,
            ),
        )
        previewJob?.cancel()
        loadMoreJob?.cancel()

        val hasSeededItems = shelf != null && shelf.hasLoadedOnce && shelf.items.isNotEmpty()
        rawState.update { current ->
            current.copy(
                filterState = nextFilter,
                activeShelfSubcategory = subcategory,
                seeAllSubcategory = subcategory,
                returnToShelfAfterGrid = subcategory to shelf?.lastFocusedMediaKey,
                errorMessage = null,
                items = if (hasSeededItems) shelf.items else emptyList(),
                totalResults = if (hasSeededItems) shelf.items.size else null,
                currentPage = if (hasSeededItems) shelf.pagination.currentPage else 1,
                totalPages = if (hasSeededItems) shelf.pagination.effectiveTotalPages else 1,
                isLoading = !hasSeededItems,
                isLoadingMore = false,
                canLoadMore = if (hasSeededItems) shelf.pagination.canLoadMore else false,
                loadMoreError = null,
                lastFocusedMediaKey = shelf?.lastFocusedMediaKey,
            )
        }
        if (!hasSeededItems) {
            loadCatalog(
                kind = state.kind,
                filter = nextFilter,
                searchQuery = "",
                apiKey = cachedApiKey,
            )
        }
    }

    fun exitSeeAll() {
        val state = rawState.value
        val fallbackSource = resolveBaseHubSource(state) ?: VodCatalogSource.TmdbDiscover
        val defaultFilter = VodFilterState(catalogSource = fallbackSource)
        val returnSub = state.returnToShelfAfterGrid?.first ?: VodSubcategory.defaultFor(state.kind)
        val defaultShelf = state.shelves.firstOrNull { it.subcategory == returnSub } ?: state.shelves.firstOrNull()
        loadMoreJob?.cancel()
        previewJob?.cancel()
        rawState.update { current ->
            current.copy(
                filterState = defaultFilter,
                activeShelfSubcategory = returnSub,
                seeAllSubcategory = null,
                searchQuery = "",
                errorMessage = null,
                items = defaultShelf?.items ?: current.items,
                currentPage = defaultShelf?.pagination?.currentPage ?: 1,
                totalPages = defaultShelf?.pagination?.effectiveTotalPages ?: 1,
                canLoadMore = defaultShelf?.pagination?.canLoadMore ?: false,
                isLoading = false,
                isLoadingMore = false,
                loadMoreError = null,
            )
        }
    }

    fun consumeReturnToShelfAfterGrid() {
        rawState.update { it.copy(returnToShelfAfterGrid = null) }
        persistWarmHubState()
    }

    fun loadNextPage() {
        val state = rawState.value
        if (state.isLoading || state.isLoadingMore || !state.canLoadMore || state.loadMoreError != null) {
            return
        }
        if (!state.hasTmdbKey || state.filterState.catalogSource is VodCatalogSource.StremioCatalog) {
            return
        }
        val nextPage = state.currentPage + 1
        if (nextPage > VOD_MAX_TMDB_PAGES) {
            rawState.update { it.copy(canLoadMore = false) }
            return
        }
        val apiKey = cachedApiKey
        if (apiKey.isEmpty()) return

        val cacheKey = VodQueryCacheKey(
            kind = state.kind,
            filter = state.filterState,
            normalizedSearch = normalizedSearchToken(state.searchQuery),
        )
        loadMoreJob?.cancel()
        loadMoreJob = viewModelScope.launch {
            rawState.update { it.copy(isLoadingMore = true, loadMoreError = null) }
            try {
                val pageResult = executeCatalogQuery(
                    kind = state.kind,
                    filter = state.filterState,
                    searchQuery = state.searchQuery,
                    apiKey = apiKey,
                    page = nextPage,
                )
                rawState.update { current ->
                    val currentKey = VodQueryCacheKey(
                        kind = current.kind,
                        filter = current.filterState,
                        normalizedSearch = normalizedSearchToken(current.searchQuery),
                    )
                    if (currentKey != cacheKey || cachedApiKey != apiKey) {
                        return@update current
                    }
                    val merged = mergePaginatedVodItems(current.items, pageResult.items)
                    val cappedTotalPages = minOf(maxOf(pageResult.totalPages, nextPage), VOD_MAX_TMDB_PAGES)
                    val hasMore = nextPage < cappedTotalPages && pageResult.items.isNotEmpty()
                    pageCache[cacheKey] = CachedCatalogPage(
                        items = merged,
                        totalResults = maxOf(current.totalResults ?: 0, pageResult.totalResults, merged.size),
                        currentPage = nextPage,
                        totalPages = cappedTotalPages,
                        supportsPaging = pageResult.supportsPaging,
                    )
                    current.copy(
                        items = merged,
                        totalResults = maxOf(current.totalResults ?: 0, pageResult.totalResults, merged.size),
                        currentPage = nextPage,
                        totalPages = cappedTotalPages,
                        isLoadingMore = false,
                        canLoadMore = hasMore,
                        loadMoreError = null,
                    )
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                rawState.update { current ->
                    val currentKey = VodQueryCacheKey(
                        kind = current.kind,
                        filter = current.filterState,
                        normalizedSearch = normalizedSearchToken(current.searchQuery),
                    )
                    if (currentKey == cacheKey) {
                        current.copy(
                            isLoadingMore = false,
                            canLoadMore = false,
                            loadMoreError = SafeNetworkError.summarize(t),
                        )
                    } else {
                        current
                    }
                }
            }
        }
    }

    fun resetFilter() {
        val fallbackSource = if (cachedApiKey.isNotEmpty()) {
            VodCatalogSource.TmdbDiscover
        } else {
            stremioCatalogsFlow.value.firstOrNull()?.let(VodCatalogSource::StremioCatalog)
                ?: VodCatalogSource.TmdbDiscover
        }
        applyFilter(VodFilterState(catalogSource = fallbackSource))
    }

    private fun resolveBaseHubSource(state: VodCatalogRawState): VodCatalogSource? = when {
        cachedApiKey.isNotEmpty() -> VodCatalogSource.TmdbDiscover
        stremioCatalogsFlow.value.isNotEmpty() ->
            VodCatalogSource.StremioCatalog(stremioCatalogsFlow.value.first())
        state.filterState.catalogSource is VodCatalogSource.StremioCatalog ->
            state.filterState.catalogSource
        else -> null
    }

    private fun cancelAllShelfJobs() {
        warmCacheHydrateJob?.cancel()
        warmCacheHydrateJob = null
        heroTrendingJob?.cancel()
        heroTrendingJob = null
        shelfFetchJobs.values.forEach { it.cancel() }
        shelfFetchJobs.clear()
        shelfLoadMoreJobs.values.forEach { it.cancel() }
        shelfLoadMoreJobs.clear()
    }

    private fun updateShelf(
        subcategory: VodSubcategory,
        transform: (VodShelfState) -> VodShelfState,
    ) {
        rawState.update { current ->
            current.copy(
                shelves = current.shelves.map { shelf ->
                    if (shelf.subcategory == subcategory) transform(shelf) else shelf
                },
            )
        }
    }

    private fun fetchShelfPageOne(
        kind: VodCatalogKind,
        subcategory: VodSubcategory,
        baseSource: VodCatalogSource,
        apiKey: String,
        isQuietBackgroundRefresh: Boolean = false,
    ) {
        val shelfFilter = VodFilterState(
            catalogSource = baseSource,
            subcategory = subcategory,
            sort = subcategory.defaultSort,
            network = subcategory.networkFacet,
        )
        val cacheKey = VodQueryCacheKey(
            kind = kind,
            filter = shelfFilter,
            normalizedSearch = "",
        )
        if (!isQuietBackgroundRefresh) {
            val cached = pageCache[cacheKey]
            if (cached != null) {
                val fetchedAt = shelfFetchedAtMs[subcategory] ?: cached.fetchedAtEpochMs
                val ttlMs = vodShelfRefreshTtlMs(subcategory)
                val isFresh = fetchedAt > 0L && (nowProvider() - fetchedAt) in 0L until ttlMs
                val cappedTotal = cached.totalPages.coerceIn(1, VOD_MAX_TMDB_PAGES)
                updateShelf(subcategory) {
                    it.copy(
                        items = cached.items,
                        isLoading = false,
                        hasLoadedOnce = true,
                        errorMessage = null,
                        pagination = VodPaginationState(
                            currentPage = cached.currentPage,
                            totalPages = cappedTotal,
                            supportsPaging = cached.supportsPaging,
                        ),
                    )
                }
                if (isFresh) return
                fetchShelfPageOne(
                    kind = kind,
                    subcategory = subcategory,
                    baseSource = baseSource,
                    apiKey = apiKey,
                    isQuietBackgroundRefresh = true,
                )
                return
            }
            updateShelf(subcategory) { it.copy(isLoading = true, errorMessage = null) }
        }
        shelfFetchJobs[subcategory] = viewModelScope.launch {
            try {
                val page = executeCatalogQuery(
                    kind = kind,
                    filter = shelfFilter,
                    searchQuery = "",
                    apiKey = apiKey,
                    page = 1,
                )
                val fetchedAt = nowProvider()
                val stampedPage = page.copy(fetchedAtEpochMs = fetchedAt)
                if (page.items.isNotEmpty()) {
                    pageOneSnapshotCache[subcategory] = page.items.take(MAX_SNAPSHOT_ITEMS_PER_SHELF)
                }
                shelfFetchedAtMs[subcategory] = fetchedAt
                val cappedTotal = page.totalPages.coerceIn(1, VOD_MAX_TMDB_PAGES)
                rawState.update { current ->
                    if (current.kind != kind || cachedApiKey != apiKey) return@update current
                    current.copy(
                        shelves = current.shelves.map { shelf ->
                            if (shelf.subcategory != subcategory) {
                                shelf
                            } else {
                                val mergedItems = mergeRefreshedShelfPageOne(
                                    freshPageOne = page.items,
                                    existingItems = shelf.items,
                                    currentPage = shelf.pagination.currentPage,
                                )
                                val preservedPage = maxOf(shelf.pagination.currentPage, page.currentPage)
                                val preservedTotal = maxOf(cappedTotal, shelf.pagination.totalPages, preservedPage)
                                pageCache[cacheKey] = stampedPage.copy(
                                    items = mergedItems,
                                    totalResults = maxOf(page.totalResults, mergedItems.size),
                                    currentPage = preservedPage,
                                    totalPages = preservedTotal,
                                )
                                shelf.copy(
                                    items = mergedItems,
                                    isLoading = false,
                                    hasLoadedOnce = true,
                                    errorMessage = null,
                                    pagination = shelf.pagination.copy(
                                        currentPage = preservedPage,
                                        totalPages = preservedTotal,
                                        supportsPaging = page.supportsPaging || shelf.pagination.supportsPaging,
                                    ),
                                )
                            }
                        },
                    )
                }
                persistWarmHubState()
                persistDiskHubSnapshotAsync()
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                rawState.update { current ->
                    current.copy(
                        shelves = current.shelves.map { shelf ->
                            if (shelf.subcategory != subcategory) {
                                shelf
                            } else if (isQuietBackgroundRefresh && shelf.items.isNotEmpty()) {
                                shelf.copy(
                                    isLoading = false,
                                    hasLoadedOnce = true,
                                    errorMessage = null,
                                )
                            } else {
                                shelf.copy(
                                    isLoading = false,
                                    hasLoadedOnce = true,
                                    errorMessage = SafeNetworkError.summarize(t),
                                )
                            }
                        },
                    )
                }
            }
        }
    }

    private suspend fun hydrateDefaultHubAndRevalidate(
        kind: VodCatalogKind,
        apiKey: String,
        configFingerprint: String,
    ) {
        val current = rawState.value
        val activeSubs = VodSubcategory.shelvesFor(kind, current.browseRowsConfig)
        val defaultSub = activeSubs.firstOrNull() ?: VodSubcategory.defaultFor(kind)
        val isHubFilter = current.searchQuery.trim().length < 2 &&
            current.seeAllSubcategory == null &&
            current.filterState.isDefault

        if (!isHubFilter) {
            loadCatalog(
                kind = kind,
                filter = current.filterState,
                searchQuery = current.searchQuery,
                apiKey = apiKey,
            )
            return
        }
        if (activeSubs.isEmpty()) {
            fetchJob?.cancel()
            loadMoreJob?.cancel()
            cancelAllShelfJobs()
            hydratedFingerprint = configFingerprint
            rawState.update { state ->
                state.copy(
                    hasTmdbKey = true,
                    isLoading = false,
                    errorMessage = null,
                    shelves = emptyList(),
                    items = emptyList(),
                    totalResults = 0,
                )
            }
            return
        }

        val currentDefaultShelf = current.shelves.firstOrNull { it.subcategory == defaultSub }
        if (hydratedFingerprint != configFingerprint || currentDefaultShelf?.items.isNullOrEmpty()) {
            val fromWarm = warmTabStateStore?.getVodHub(kind, configFingerprint)
            if (fromWarm != null && fromWarm.shelves.any { it.items.isNotEmpty() }) {
                hydratedFingerprint = configFingerprint
                shelfFetchedAtMs.clear()
                shelfFetchedAtMs.putAll(fromWarm.shelfFetchedAtMs)
                fromWarm.shelves.forEach { shelf ->
                    if (shelf.items.isNotEmpty()) {
                        pageOneSnapshotCache[shelf.subcategory] = shelf.items.take(MAX_SNAPSHOT_ITEMS_PER_SHELF)
                    }
                }
                rawState.update { state ->
                    state.copy(
                        hasTmdbKey = true,
                        isLoading = false,
                        errorMessage = null,
                        items = fromWarm.items,
                        totalResults = fromWarm.totalResults,
                        currentPage = fromWarm.currentPage,
                        totalPages = fromWarm.totalPages,
                        canLoadMore = fromWarm.canLoadMore,
                        shelves = fromWarm.shelves,
                        activeShelfSubcategory = fromWarm.activeShelfSubcategory ?: defaultSub,
                        lastFocusedMediaKey = fromWarm.lastFocusedMediaKey,
                        lastFocusedTmdbId = fromWarm.lastFocusedTmdbId,
                        focusedClearLogoUrl = fromWarm.focusedClearLogoUrl,
                        focusedClearLogoMediaKey = fromWarm.focusedClearLogoMediaKey,
                    )
                }
            } else {
                val disk = withContext(Dispatchers.IO) {
                    startupSnapshotCache?.readVodHub(kind, configFingerprint)
                }
                if (disk != null && disk.payload.sourceKey == "tmdb" && disk.payload.shelves.isNotEmpty()) {
                    hydratedFingerprint = configFingerprint
                    val restoredBySub = HashMap<VodSubcategory, CachedVodShelf>()
                    disk.payload.shelves.forEach { cachedShelf ->
                        val sub = runCatching { VodSubcategory.valueOf(cachedShelf.subcategoryName) }.getOrNull()
                        if (sub != null && sub.kind == kind && cachedShelf.items.isNotEmpty()) {
                            restoredBySub[sub] = cachedShelf
                        }
                    }
                    if (restoredBySub.isNotEmpty()) {
                        val restoredShelves = activeSubs.map { sub ->
                            val cachedShelf = restoredBySub[sub]
                            if (cachedShelf != null) {
                                val mappedItems = cachedShelf.items.map { it.toVodPosterItem() }
                                val shelfFetchedAt = cachedShelf.cachedAtEpochMs.takeIf { it > 0L } ?: disk.cachedAtEpochMs
                                shelfFetchedAtMs[sub] = shelfFetchedAt
                                pageOneSnapshotCache[sub] = mappedItems.take(MAX_SNAPSHOT_ITEMS_PER_SHELF)
                                val shelfCacheKey = VodQueryCacheKey(
                                    kind = kind,
                                    filter = VodFilterState(
                                        catalogSource = VodCatalogSource.TmdbDiscover,
                                        subcategory = sub,
                                        sort = sub.defaultSort,
                                        network = sub.networkFacet,
                                    ),
                                    normalizedSearch = "",
                                )
                                pageCache[shelfCacheKey] = CachedCatalogPage(
                                    items = mappedItems,
                                    totalResults = maxOf(cachedShelf.totalResults, mappedItems.size),
                                    currentPage = 1,
                                    totalPages = cachedShelf.totalPages.coerceIn(1, VOD_MAX_TMDB_PAGES),
                                    supportsPaging = cachedShelf.supportsPaging,
                                    fetchedAtEpochMs = shelfFetchedAt,
                                )
                                VodShelfState(
                                    subcategory = sub,
                                    items = mappedItems,
                                    isLoading = false,
                                    hasLoadedOnce = true,
                                    errorMessage = null,
                                    pagination = VodPaginationState(
                                        currentPage = 1,
                                        totalPages = cachedShelf.totalPages.coerceIn(1, VOD_MAX_TMDB_PAGES),
                                        supportsPaging = cachedShelf.supportsPaging,
                                    ),
                                )
                            } else {
                                VodShelfState(subcategory = sub)
                            }
                        }
                        val firstShelf = restoredShelves.firstOrNull { it.subcategory == defaultSub }
                            ?: restoredShelves.firstOrNull()
                        rawState.update { state ->
                            state.copy(
                                hasTmdbKey = true,
                                isLoading = false,
                                errorMessage = null,
                                items = firstShelf?.items.orEmpty(),
                                totalResults = firstShelf?.items?.size,
                                currentPage = 1,
                                totalPages = firstShelf?.pagination?.effectiveTotalPages ?: 1,
                                canLoadMore = firstShelf?.pagination?.canLoadMore ?: false,
                                shelves = restoredShelves,
                                activeShelfSubcategory = state.activeShelfSubcategory ?: defaultSub,
                            )
                        }
                        persistWarmHubState()
                    }
                }
            }
        }

        val updatedDefaultShelf = rawState.value.shelves.firstOrNull { it.subcategory == defaultSub }
        val baseSource = resolveBaseHubSource(rawState.value) ?: VodCatalogSource.TmdbDiscover
        if (updatedDefaultShelf != null && updatedDefaultShelf.items.isNotEmpty()) {
            val fetchedAt = shelfFetchedAtMs[defaultSub]
            val ttlMs = vodShelfRefreshTtlMs(defaultSub)
            val isFresh = fetchedAt != null && (nowProvider() - fetchedAt) in 0L until ttlMs
            if (!isFresh) {
                if (defaultSub.isDefaultForKind(kind)) {
                    loadCatalog(
                        kind = kind,
                        filter = rawState.value.filterState,
                        searchQuery = rawState.value.searchQuery,
                        apiKey = apiKey,
                        isQuietBackgroundRefresh = true,
                        forceRefresh = true,
                    )
                } else {
                    fetchShelfPageOne(
                        kind = kind,
                        subcategory = defaultSub,
                        baseSource = baseSource,
                        apiKey = apiKey,
                        isQuietBackgroundRefresh = true,
                    )
                }
            }
        } else if (defaultSub.isDefaultForKind(kind)) {
            loadCatalog(
                kind = kind,
                filter = rawState.value.filterState,
                searchQuery = rawState.value.searchQuery,
                apiKey = apiKey,
                isQuietBackgroundRefresh = false,
                forceRefresh = false,
            )
        } else {
            fetchShelfPageOne(
                kind = kind,
                subcategory = defaultSub,
                baseSource = baseSource,
                apiKey = apiKey,
                isQuietBackgroundRefresh = false,
            )
        }
    }

    fun updateSearchQuery(query: String) {
        val state = rawState.value
        rawState.update { it.copy(searchQuery = query, errorMessage = null) }
        searchDebounceJob?.cancel()
        val trimmed = query.trim()
        if (trimmed.isEmpty()) {
            loadCatalog(
                kind = state.kind,
                filter = state.filterState,
                searchQuery = "",
                apiKey = cachedApiKey,
            )
            return
        }
        if (trimmed.length < 2) {
            return
        }
        searchDebounceJob = viewModelScope.launch {
            delay(SEARCH_DEBOUNCE_MS)
            val latest = rawState.value
            loadCatalog(
                kind = latest.kind,
                filter = latest.filterState,
                searchQuery = trimmed,
                apiKey = cachedApiKey,
            )
        }
    }

    fun clearSearchQuery() {
        updateSearchQuery("")
    }

    fun submitSearchQueryImmediate(query: String) {
        val state = rawState.value
        searchDebounceJob?.cancel()
        val trimmed = query.trim()
        rawState.update { it.copy(searchQuery = trimmed, errorMessage = null) }
        loadCatalog(
            kind = state.kind,
            filter = state.filterState,
            searchQuery = trimmed,
            apiKey = cachedApiKey,
        )
    }

    fun resetBrowseRowsToDefault() {
        viewModelScope.launch {
            vaultRepository.updatePlaybackPrefs { it.copy(vodBrowseRows = VodBrowseRowsConfig()) }
        }
    }

    fun removeContinueWatching(mediaKey: String) {
        val dao = watchProgressDaoRef ?: return
        viewModelScope.launch {
            dao.deleteByMediaKey(mediaKey)
        }
    }

    fun onContinueWatchingClicked(item: VodContinueWatchingItem) {
        val poster = item.toPosterItem()
        if (item.tmdbId > 0L) {
            rawState.update {
                it.copy(
                    pendingDetailNav = PendingVodDetailNav(
                        tmdbId = item.tmdbId,
                        mediaType = item.mediaType,
                    ),
                )
            }
        } else {
            onPosterClicked(poster)
        }
    }

    fun loadHeroClearLogo(item: VodPosterItem) {
        val apiKey = cachedApiKey
        if (item.tmdbId <= 0L || apiKey.isEmpty()) return
        val mediaKey = item.mediaKey
        if (clearLogoCache.containsKey(mediaKey)) {
            val cached = clearLogoCache[mediaKey]
            rawState.update { current ->
                if (current.heroClearLogos.containsKey(mediaKey) && current.heroClearLogos[mediaKey] == cached) {
                    current
                } else {
                    current.copy(heroClearLogos = current.heroClearLogos + (mediaKey to cached))
                }
            }
            return
        }
        heroLogoJob?.cancel()
        heroLogoJob = viewModelScope.launch {
            val logoUrl = try {
                tmdbApiClient.getClearLogoUrl(
                    apiKeyOrToken = apiKey,
                    mediaType = item.mediaType,
                    tmdbId = item.tmdbId,
                )
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Throwable) {
                null
            }
            clearLogoCache[mediaKey] = logoUrl
            rawState.update { current ->
                current.copy(heroClearLogos = current.heroClearLogos + (mediaKey to logoUrl))
            }
        }
    }

    private fun ensureHeroTrendingFallbackLoaded(
        kind: VodCatalogKind,
        apiKey: String,
    ) {
        if (apiKey.isEmpty() || rawState.value.heroTrendingFallbackItems.isNotEmpty()) return
        if (heroTrendingJob?.isActive == true) return
        heroTrendingJob = viewModelScope.launch {
            try {
                val response = when (kind) {
                    VodCatalogKind.MOVIES -> tmdbApiClient.getTrendingMovies(apiKey, page = 1)
                    VodCatalogKind.SERIES -> tmdbApiClient.getTrendingTv(apiKey, page = 1)
                }
                val mapped = response.results.map { it.toVodPosterItem(forcedMediaType = kind.mediaType) }
                rawState.update { current ->
                    if (current.kind == kind && cachedApiKey == apiKey) {
                        current.copy(heroTrendingFallbackItems = mapped)
                    } else {
                        current
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Throwable) {
                // Fallback quietly to populated shelf items if offline
            }
        }
    }

    fun previewDraftFilter(draft: VodFilterState) {
        val state = rawState.value
        val normalized = normalizeFilter(draft)
        val cacheKey = VodQueryCacheKey(
            kind = state.kind,
            filter = normalized,
            normalizedSearch = normalizedSearchToken(state.searchQuery),
        )
        pageCache[cacheKey]?.let { cached ->
            previewJob?.cancel()
            rawState.update {
                it.copy(
                    draftPreviewCount = cached.totalResults,
                    isDraftPreviewLoading = false,
                )
            }
            return
        }

        if (normalized.catalogSource is VodCatalogSource.TmdbDiscover && cachedApiKey.isEmpty()) {
            previewJob?.cancel()
            rawState.update {
                it.copy(draftPreviewCount = 0, isDraftPreviewLoading = false)
            }
            return
        }

        previewJob?.cancel()
        rawState.update { it.copy(isDraftPreviewLoading = true) }
        previewJob = viewModelScope.launch {
            if (previewDebounceMs > 0L) {
                delay(previewDebounceMs)
            }
            try {
                val page = executeCatalogQuery(
                    kind = state.kind,
                    filter = normalized,
                    searchQuery = state.searchQuery,
                    apiKey = cachedApiKey,
                )
                pageCache[cacheKey] = page
                rawState.update {
                    it.copy(
                        draftPreviewCount = page.totalResults,
                        isDraftPreviewLoading = false,
                    )
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Throwable) {
                rawState.update { it.copy(isDraftPreviewLoading = false) }
            }
        }
    }

    fun dismissDraftPreview() {
        previewJob?.cancel()
        rawState.update { it.copy(draftPreviewCount = null, isDraftPreviewLoading = false) }
    }

    fun retry() {
        val state = rawState.value
        val cacheKey = VodQueryCacheKey(
            kind = state.kind,
            filter = state.filterState,
            normalizedSearch = normalizedSearchToken(state.searchQuery),
        )
        pageCache.remove(cacheKey)
        loadCatalog(
            kind = state.kind,
            filter = state.filterState,
            searchQuery = state.searchQuery,
            apiKey = cachedApiKey,
            isQuietBackgroundRefresh = state.items.isNotEmpty(),
            forceRefresh = true,
        )
    }

    fun rememberFocusedItem(item: VodPosterItem) {
        rawState.update { current ->
            if (current.lastFocusedMediaKey == item.mediaKey) {
                current
            } else {
                current.copy(
                    lastFocusedMediaKey = item.mediaKey,
                    lastFocusedTmdbId = item.tmdbId.takeIf { it > 0L },
                )
            }
        }
        warmTabStateStore?.updateVodHubFocus(
            kind = rawState.value.kind,
            lastFocusedMediaKey = item.mediaKey,
            lastFocusedTmdbId = item.tmdbId.takeIf { it > 0L },
        )
    }

    fun rememberFocusedItem(tmdbId: Long) {
        rawState.update { current ->
            if (current.lastFocusedTmdbId == tmdbId) current else current.copy(lastFocusedTmdbId = tmdbId)
        }
    }

    /**
     * Lazily fetches and caches the TMDB clearlogo PNG for the currently settled spotlight item.
     * Caller debounces rapid D-pad navigation before invoking so focus changes never spam requests.
     */
    fun loadFocusedClearLogo(item: VodPosterItem) {
        clearLogoJob?.cancel()
        val apiKey = cachedApiKey
        if (item.tmdbId <= 0L || apiKey.isEmpty()) {
            if (rawState.value.focusedClearLogoUrl != null || rawState.value.focusedClearLogoMediaKey != null) {
                rawState.update { it.copy(focusedClearLogoUrl = null, focusedClearLogoMediaKey = null) }
            }
            return
        }
        val mediaKey = item.mediaKey
        if (clearLogoCache.containsKey(mediaKey)) {
            val cached = clearLogoCache[mediaKey]
            if (rawState.value.focusedClearLogoUrl != cached || rawState.value.focusedClearLogoMediaKey != mediaKey) {
                rawState.update { it.copy(focusedClearLogoUrl = cached, focusedClearLogoMediaKey = mediaKey) }
            }
            return
        }
        if (rawState.value.focusedClearLogoUrl != null || rawState.value.focusedClearLogoMediaKey != null) {
            rawState.update { it.copy(focusedClearLogoUrl = null, focusedClearLogoMediaKey = null) }
        }
        clearLogoJob = viewModelScope.launch {
            val logoUrl = try {
                tmdbApiClient.getClearLogoUrl(
                    apiKeyOrToken = apiKey,
                    mediaType = item.mediaType,
                    tmdbId = item.tmdbId,
                )
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Throwable) {
                null
            }
            clearLogoCache[mediaKey] = logoUrl
            rawState.update { current ->
                val activeKey = current.lastFocusedMediaKey ?: current.items.firstOrNull()?.mediaKey
                if (activeKey == mediaKey) {
                    current.copy(focusedClearLogoUrl = logoUrl, focusedClearLogoMediaKey = mediaKey)
                } else {
                    current
                }
            }
            persistWarmHubState()
        }
    }

    fun onPosterClicked(
        item: VodPosterItem,
        autoOpenStreamPicker: Boolean = false,
    ) {
        rememberFocusedItem(item)
        if (item.tmdbId > 0L) {
            rawState.update {
                it.copy(
                    pendingDetailNav = PendingVodDetailNav(
                        tmdbId = item.tmdbId,
                        mediaType = item.mediaType,
                        autoOpenStreamPicker = autoOpenStreamPicker,
                    ),
                )
            }
            return
        }

        val stremioId = item.stremioId?.trim()?.takeIf { it.isNotEmpty() } ?: return
        val apiKey = cachedApiKey
        resolveDetailJob?.cancel()
        if (apiKey.isNotEmpty() && stremioId.startsWith("tt", ignoreCase = true)) {
            resolveDetailJob = viewModelScope.launch {
                rawState.update { it.copy(isResolvingDetail = true) }
                val resolvedTmdbId = try {
                    val found = tmdbApiClient.findByImdbId(apiKeyOrToken = apiKey, imdbId = stremioId)
                    if (normalizeVodMediaType(item.mediaType) == "tv") {
                        found.tvResults.firstOrNull()?.id ?: found.movieResults.firstOrNull()?.id
                    } else {
                        found.movieResults.firstOrNull()?.id ?: found.tvResults.firstOrNull()?.id
                    }
                } catch (ce: CancellationException) {
                    throw ce
                } catch (_: Throwable) {
                    null
                }
                rawState.update {
                    it.copy(
                        isResolvingDetail = false,
                        pendingDetailNav = if (resolvedTmdbId != null && resolvedTmdbId > 0L) {
                            PendingVodDetailNav(
                                tmdbId = resolvedTmdbId,
                                mediaType = item.mediaType,
                                autoOpenStreamPicker = autoOpenStreamPicker,
                            )
                        } else {
                            PendingVodDetailNav(
                                tmdbId = 0L,
                                mediaType = item.mediaType,
                                stremioId = stremioId,
                                stremioAddonId = item.stremioAddonId,
                                autoOpenStreamPicker = autoOpenStreamPicker,
                            )
                        },
                    )
                }
            }
        } else {
            rawState.update {
                it.copy(
                    pendingDetailNav = PendingVodDetailNav(
                        tmdbId = 0L,
                        mediaType = item.mediaType,
                        stremioId = stremioId,
                        stremioAddonId = item.stremioAddonId,
                        autoOpenStreamPicker = autoOpenStreamPicker,
                    ),
                )
            }
        }
    }

    fun onChooseSourceClicked(item: VodPosterItem) {
        onPosterClicked(item, autoOpenStreamPicker = true)
    }

    fun toggleWatched(item: VodPosterItem) {
        val repo = watchTrackingRepository ?: return
        if (item.tmdbId <= 0L) return
        viewModelScope.launch {
            if (normalizeVodMediaType(item.mediaType) == "movie") {
                repo.toggleMovieWatched(item.tmdbId.toInt())
            } else {
                repo.toggleSeriesWatched(item.tmdbId.toInt())
            }
        }
    }

    fun consumePendingDetailNav() {
        rawState.update { it.copy(pendingDetailNav = null) }
    }

    fun consumePendingPlaybackRequest() {
        rawState.update { it.copy(pendingPlaybackRequest = null, smartPlayCurtain = null) }
    }

    fun cancelSmartPlay() {
        smartPlayJob?.cancel()
        smartPlayJob = null
        rawState.update { it.copy(smartPlayCurtain = null) }
    }

    fun onSpotlightPlayClicked(item: VodPosterItem) {
        rememberFocusedItem(item)
        val resolver = smartVodPlaybackResolver
        if (resolver == null) {
            onPosterClicked(item)
            return
        }
        smartPlayJob?.cancel()
        smartPlayJob = viewModelScope.launch {
            if (!resolver.isSmartPlayEnabled()) {
                onPosterClicked(item)
                return@launch
            }
            rawState.update {
                it.copy(
                    smartPlayCurtain = SmartPlayCurtainUi(
                        title = item.title,
                        backdropUrl = item.backdropUrl,
                        stage = CurtainLoadStage.FINDING_BEST_SOURCE,
                    ),
                )
            }
            val outcome = resolver.resolveForSpotlight(
                tmdbId = item.tmdbId,
                mediaType = item.mediaType,
                title = item.title,
                posterUrl = item.posterUrl,
                backdropUrl = item.backdropUrl,
                stremioId = item.stremioId,
                onStage = { stage ->
                    rawState.update { current ->
                        current.copy(smartPlayCurtain = current.smartPlayCurtain?.copy(stage = stage))
                    }
                },
            )
            when (outcome) {
                is SmartResolveOutcome.Ready -> {
                    rawState.update { current ->
                        current.copy(
                            smartPlayCurtain = current.smartPlayCurtain?.copy(stage = CurtainLoadStage.CONNECTING),
                            pendingPlaybackRequest = outcome.request,
                        )
                    }
                }
                is SmartResolveOutcome.FallbackNeeded -> {
                    rawState.update { it.copy(smartPlayCurtain = null) }
                    onPosterClicked(item)
                }
            }
        }
    }

    fun toggleWatchlist(item: VodPosterItem) {
        val dao = vodFavoriteDao ?: return
        if (item.tmdbId <= 0L) return
        val favKey = item.mediaKey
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

    private fun normalizeFilter(filter: VodFilterState): VodFilterState {
        val genres = filter.effectiveGenres
        return filter.copy(
            mediaFilter = HomeMediaFilter.ALL,
            genreLabel = genres.firstOrNull() ?: "All",
            selectedGenres = genres,
        )
    }

    private fun normalizedSearchToken(raw: String): String {
        val trimmed = raw.trim()
        return if (trimmed.length >= 2) trimmed.lowercase() else ""
    }

    private fun loadCatalog(
        kind: VodCatalogKind,
        filter: VodFilterState,
        searchQuery: String,
        apiKey: String,
        isQuietBackgroundRefresh: Boolean = false,
        forceRefresh: Boolean = false,
    ) {
        if (filter.catalogSource is VodCatalogSource.TmdbDiscover && apiKey.isEmpty()) {
            return
        }
        loadMoreJob?.cancel()
        val normalizedSearch = normalizedSearchToken(searchQuery)
        val isDefaultShelfZero = normalizedSearch.isEmpty() &&
            filter.sort == VodSortOption.TRENDING &&
            filter.effectiveGenres.isEmpty() &&
            filter.minRating == null &&
            filter.seasonalCollection == SeasonalCollection.NONE &&
            filter.network == VodNetworkFacet.ALL &&
            filter.decade == VodDecadeFacet.ALL &&
            (filter.subcategory == null || filter.subcategory.isDefaultForKind(kind))
        val defaultSub = VodSubcategory.defaultFor(kind)
        val cacheKey = VodQueryCacheKey(
            kind = kind,
            filter = filter,
            normalizedSearch = normalizedSearch,
        )
        val cached = if (!forceRefresh) pageCache[cacheKey] else null
        if (cached != null) {
            fetchJob?.cancel()
            val cappedTotal = cached.totalPages.coerceIn(1, VOD_MAX_TMDB_PAGES)
            val hasMore = cached.supportsPaging &&
                cached.currentPage < cappedTotal &&
                cached.items.isNotEmpty()
            rawState.update { current ->
                val keepFocus = current.lastFocusedMediaKey != null &&
                    cached.items.any { it.mediaKey == current.lastFocusedMediaKey }
                current.copy(
                    isLoading = false,
                    isLoadingMore = false,
                    loadMoreError = null,
                    canLoadMore = hasMore,
                    currentPage = cached.currentPage,
                    totalPages = cappedTotal,
                    errorMessage = null,
                    items = cached.items,
                    totalResults = cached.totalResults,
                    shelves = if (isDefaultShelfZero) {
                        current.shelves.map { shelf ->
                            if (shelf.subcategory == defaultSub) {
                                shelf.copy(
                                    items = cached.items,
                                    isLoading = false,
                                    hasLoadedOnce = true,
                                    errorMessage = null,
                                    pagination = VodPaginationState(
                                        currentPage = cached.currentPage,
                                        totalPages = cappedTotal,
                                        supportsPaging = cached.supportsPaging,
                                    ),
                                )
                            } else {
                                shelf
                            }
                        }
                    } else {
                        current.shelves
                    },
                    lastFocusedMediaKey = if (keepFocus) current.lastFocusedMediaKey else null,
                    lastFocusedTmdbId = if (keepFocus) current.lastFocusedTmdbId else null,
                )
            }
            if (isDefaultShelfZero) {
                val fetchedAt = shelfFetchedAtMs[defaultSub] ?: cached.fetchedAtEpochMs
                val ttlMs = vodShelfRefreshTtlMs(defaultSub)
                if (fetchedAt > 0L && (nowProvider() - fetchedAt) !in 0L until ttlMs) {
                    loadCatalog(
                        kind = kind,
                        filter = filter,
                        searchQuery = searchQuery,
                        apiKey = apiKey,
                        isQuietBackgroundRefresh = true,
                        forceRefresh = true,
                    )
                }
            }
            return
        }

        fetchJob?.cancel()
        fetchJob = viewModelScope.launch {
            if (!isQuietBackgroundRefresh) {
                rawState.update {
                    it.copy(
                        isLoading = true,
                        isLoadingMore = false,
                        canLoadMore = false,
                        loadMoreError = null,
                        currentPage = 1,
                        totalPages = 1,
                        errorMessage = null,
                    )
                }
            }
            try {
                val page = executeCatalogQuery(
                    kind = kind,
                    filter = filter,
                    searchQuery = searchQuery,
                    apiKey = apiKey,
                    page = 1,
                )
                val fetchedAt = nowProvider()
                val stampedPage = page.copy(fetchedAtEpochMs = fetchedAt)
                if (isDefaultShelfZero) {
                    if (page.items.isNotEmpty()) {
                        pageOneSnapshotCache[defaultSub] = page.items.take(MAX_SNAPSHOT_ITEMS_PER_SHELF)
                    }
                    shelfFetchedAtMs[defaultSub] = fetchedAt
                }
                pageCache[cacheKey] = stampedPage
                rawState.update { current ->
                    val currentKey = VodQueryCacheKey(
                        kind = current.kind,
                        filter = current.filterState,
                        normalizedSearch = normalizedSearchToken(current.searchQuery),
                    )
                    if (currentKey == cacheKey && cachedApiKey == apiKey) {
                        val mergedItems = if (isQuietBackgroundRefresh) {
                            mergeRefreshedShelfPageOne(
                                freshPageOne = page.items,
                                existingItems = current.items,
                                currentPage = current.currentPage,
                            )
                        } else {
                            page.items
                        }
                        val keepFocus = isQuietBackgroundRefresh ||
                            (current.lastFocusedMediaKey != null &&
                                mergedItems.any { it.mediaKey == current.lastFocusedMediaKey })
                        val preservedPage = if (isQuietBackgroundRefresh) {
                            maxOf(current.currentPage, page.currentPage)
                        } else {
                            page.currentPage
                        }
                        val cappedTotal = maxOf(
                            page.totalPages.coerceIn(1, VOD_MAX_TMDB_PAGES),
                            if (isQuietBackgroundRefresh) current.totalPages else 1,
                            preservedPage,
                        )
                        val hasMore = (page.supportsPaging || (isQuietBackgroundRefresh && current.canLoadMore)) &&
                            preservedPage < cappedTotal &&
                            mergedItems.isNotEmpty()
                        pageCache[cacheKey] = stampedPage.copy(
                            items = mergedItems,
                            totalResults = maxOf(page.totalResults, mergedItems.size),
                            currentPage = preservedPage,
                            totalPages = cappedTotal,
                        )
                        current.copy(
                            isLoading = false,
                            isLoadingMore = false,
                            loadMoreError = null,
                            canLoadMore = hasMore,
                            currentPage = preservedPage,
                            totalPages = cappedTotal,
                            errorMessage = null,
                            items = mergedItems,
                            totalResults = maxOf(page.totalResults, mergedItems.size),
                            shelves = if (isDefaultShelfZero) {
                                current.shelves.map { shelf ->
                                    if (shelf.subcategory == defaultSub) {
                                        val shelfMerged = mergeRefreshedShelfPageOne(
                                            freshPageOne = page.items,
                                            existingItems = shelf.items,
                                            currentPage = shelf.pagination.currentPage,
                                        )
                                        val shelfPage = maxOf(shelf.pagination.currentPage, page.currentPage)
                                        val shelfTotal = maxOf(cappedTotal, shelf.pagination.totalPages, shelfPage)
                                        shelf.copy(
                                            items = shelfMerged,
                                            isLoading = false,
                                            hasLoadedOnce = true,
                                            errorMessage = null,
                                            pagination = shelf.pagination.copy(
                                                currentPage = shelfPage,
                                                totalPages = shelfTotal,
                                                supportsPaging = page.supportsPaging || shelf.pagination.supportsPaging,
                                            ),
                                        )
                                    } else {
                                        shelf
                                    }
                                }
                            } else {
                                current.shelves
                            },
                            lastFocusedMediaKey = if (keepFocus) current.lastFocusedMediaKey else null,
                            lastFocusedTmdbId = if (keepFocus) current.lastFocusedTmdbId else null,
                        )
                    } else {
                        current
                    }
                }
                if (isDefaultShelfZero) {
                    hydratedFingerprint = activeConfigFingerprint.ifBlank { null }
                    persistWarmHubState()
                    persistDiskHubSnapshotAsync()
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                rawState.update { current ->
                    val currentKey = VodQueryCacheKey(
                        kind = current.kind,
                        filter = current.filterState,
                        normalizedSearch = normalizedSearchToken(current.searchQuery),
                    )
                    if (currentKey == cacheKey) {
                        if (isQuietBackgroundRefresh && current.items.isNotEmpty()) {
                            current.copy(
                                isLoading = false,
                                isLoadingMore = false,
                                errorMessage = null,
                            )
                        } else {
                            current.copy(
                                isLoading = false,
                                isLoadingMore = false,
                                canLoadMore = false,
                                errorMessage = SafeNetworkError.summarize(t),
                            )
                        }
                    } else {
                        current
                    }
                }
            }
        }
    }

    private fun persistWarmHubState() {
        val store = warmTabStateStore ?: return
        val fp = activeConfigFingerprint.ifBlank { hydratedFingerprint.orEmpty() }
        if (fp.isBlank()) return
        val current = rawState.value
        val serializedPages = pageCache.entries.associate { (key, page) ->
            key.storageKey() to WarmVodPageEntry(
                items = page.items,
                totalResults = page.totalResults,
                currentPage = page.currentPage,
                totalPages = page.totalPages,
                supportsPaging = page.supportsPaging,
                fetchedAtEpochMs = page.fetchedAtEpochMs,
            )
        }
        store.saveVodHub(
            WarmVodHubState(
                configFingerprint = fp,
                kind = current.kind,
                hasTmdbKey = current.hasTmdbKey,
                stremioCatalogs = stremioCatalogsFlow.value,
                filterState = current.filterState,
                searchQuery = current.searchQuery,
                items = current.items,
                totalResults = current.totalResults,
                currentPage = current.currentPage,
                totalPages = current.totalPages,
                canLoadMore = current.canLoadMore,
                shelves = current.shelves,
                shelfFetchedAtMs = HashMap(shelfFetchedAtMs),
                activeShelfSubcategory = current.activeShelfSubcategory,
                seeAllSubcategory = current.seeAllSubcategory,
                lastFocusedMediaKey = current.lastFocusedMediaKey,
                lastFocusedTmdbId = current.lastFocusedTmdbId,
                focusedClearLogoUrl = current.focusedClearLogoUrl,
                focusedClearLogoMediaKey = current.focusedClearLogoMediaKey,
                clearLogoCache = HashMap(clearLogoCache),
                pageCache = serializedPages,
            ),
        )
    }

    private fun persistDiskHubSnapshotAsync() {
        val cache = startupSnapshotCache ?: return
        val fp = activeConfigFingerprint
        if (fp.isBlank()) return
        val current = rawState.value
        val sourceKey = if (cachedApiKey.isNotEmpty()) {
            "tmdb"
        } else {
            stremioCatalogsFlow.value.firstOrNull()?.key ?: return
        }
        val cachedShelves = current.shelves
            .take(MAX_SNAPSHOT_SHELVES)
            .mapNotNull { shelf ->
                val pageOne = pageOneSnapshotCache[shelf.subcategory]
                    ?: shelf.items.take(MAX_SNAPSHOT_ITEMS_PER_SHELF)
                if (pageOne.isEmpty()) return@mapNotNull null
                CachedVodShelf(
                    subcategoryName = shelf.subcategory.name,
                    cachedAtEpochMs = shelfFetchedAtMs[shelf.subcategory] ?: nowProvider(),
                    items = pageOne.take(MAX_SNAPSHOT_ITEMS_PER_SHELF).map { it.toCachedVodCard() },
                    totalResults = maxOf(shelf.items.size, pageOne.size),
                    totalPages = shelf.pagination.effectiveTotalPages,
                    supportsPaging = shelf.pagination.supportsPaging,
                )
            }
        if (cachedShelves.isEmpty()) return
        val snapshot = VodHubSnapshot(
            kindName = current.kind.name,
            sourceKey = sourceKey,
            shelves = cachedShelves,
        )
        diskSaveJob?.cancel()
        diskSaveJob = viewModelScope.launch(Dispatchers.IO) {
            cache.writeVodHub(
                kind = current.kind,
                snapshot = snapshot,
                configFingerprint = fp,
                cachedAtEpochMs = nowProvider(),
            )
        }
    }

    private suspend fun executeCatalogQuery(
        kind: VodCatalogKind,
        filter: VodFilterState,
        searchQuery: String,
        apiKey: String,
        page: Int = 1,
    ): CachedCatalogPage {
        val safePage = page.coerceAtLeast(1)
        val cleanSearch = searchQuery.trim().takeIf { it.length >= 2 }
        val effectiveSubcategory = filter.subcategory?.takeIf { it.kind == kind }
            ?: VodSubcategory.defaultFor(kind)
        val catalogSource = filter.catalogSource
        if (catalogSource is VodCatalogSource.StremioCatalog) {
            val repo = addonRepository
                ?: throw IllegalStateException("Stremio add-on catalogs are unavailable.")
            val hintGenre = effectiveSubcategory.stremioGenreHint?.let { hint ->
                catalogSource.option.genres.firstOrNull { it.equals(hint, ignoreCase = true) }
            }
            val selectedGenre = filter.effectiveGenres.firstOrNull() ?: hintGenre
            val metas = repo.fetchCatalogItems(
                option = catalogSource.option,
                genre = if (cleanSearch == null) selectedGenre else null,
                search = cleanSearch,
            )
            var items = metas.map { meta ->
                meta.toVodPosterItem(
                    forcedMediaType = kind.mediaType,
                    addonId = catalogSource.option.addonId,
                )
            }
            if (filter.decade != VodDecadeFacet.ALL) {
                items = items.filter { filter.decade.matchesYear(it.yearLabel) }
            }
            items = when {
                filter.sort == VodSortOption.TOP_RATED ||
                    (filter.sort == VodSortOption.TRENDING && effectiveSubcategory == VodSubcategory.MOVIE_TOP_RATED) ->
                    items.sortedByDescending { it.rawRating ?: 0.0 }
                filter.sort == VodSortOption.NEWEST ||
                    (filter.sort == VodSortOption.TRENDING &&
                        (effectiveSubcategory == VodSubcategory.MOVIE_NEW_RELEASES ||
                            effectiveSubcategory == VodSubcategory.SERIES_AIRING_TODAY)) ->
                    items.sortedByDescending { it.yearLabel.orEmpty() }
                else -> items
            }
            return CachedCatalogPage(
                items = items,
                totalResults = items.size,
                currentPage = 1,
                totalPages = 1,
                supportsPaging = false,
            )
        }

        if (cleanSearch != null) {
            val response = when (kind) {
                VodCatalogKind.MOVIES -> tmdbApiClient.searchMovies(
                    apiKeyOrToken = apiKey,
                    query = cleanSearch,
                    page = safePage,
                )
                VodCatalogKind.SERIES -> tmdbApiClient.searchTv(
                    apiKeyOrToken = apiKey,
                    query = cleanSearch,
                    page = safePage,
                )
            }
            val mapped = response.results.map { dto ->
                dto.toVodPosterItem(forcedMediaType = kind.mediaType)
            }
            val total = response.totalResults.takeIf { it > 0 } ?: mapped.size
            val totalPages = response.totalPages.takeIf { it > 0 } ?: 1
            return CachedCatalogPage(
                items = mapped,
                totalResults = total,
                currentPage = safePage,
                totalPages = totalPages.coerceIn(1, VOD_MAX_TMDB_PAGES),
                supportsPaging = true,
            )
        }

        val isSeries = kind == VodCatalogKind.SERIES
        val userGenres = filter.effectiveGenres
        val effectiveNetwork = if (filter.network != VodNetworkFacet.ALL) {
            filter.network
        } else {
            effectiveSubcategory.networkFacet
        }
        val hasExtraFacets = effectiveNetwork != VodNetworkFacet.ALL ||
            filter.decade != VodDecadeFacet.ALL
        val hasNonDefaultSubcategory = !effectiveSubcategory.isDefaultForKind(kind)
        val useSimpleSubcategoryEndpoint = !hasExtraFacets &&
            filter.seasonalCollection == SeasonalCollection.NONE &&
            userGenres.isEmpty() &&
            filter.minRating == null &&
            (filter.sort == VodSortOption.TRENDING ||
                (effectiveSubcategory == VodSubcategory.MOVIE_TOP_RATED && filter.sort == VodSortOption.TOP_RATED))

        val simpleEndpointResponse = if (useSimpleSubcategoryEndpoint) {
            when (effectiveSubcategory) {
                VodSubcategory.MOVIE_TRENDING -> tmdbApiClient.getTrendingMovies(apiKey, page = safePage)
                VodSubcategory.MOVIE_NEW_RELEASES -> tmdbApiClient.getNowPlayingMovies(apiKey, page = safePage)
                VodSubcategory.MOVIE_TOP_RATED -> tmdbApiClient.getTopRatedMovies(apiKey, page = safePage)
                VodSubcategory.SERIES_TRENDING -> tmdbApiClient.getTrendingTv(apiKey, page = safePage)
                VodSubcategory.SERIES_AIRING_TODAY -> tmdbApiClient.getAiringTodayTv(apiKey, page = safePage)
                VodSubcategory.MOVIE_NETFLIX,
                VodSubcategory.MOVIE_MAX,
                VodSubcategory.MOVIE_DISNEY_PLUS,
                VodSubcategory.MOVIE_PRIME_VIDEO,
                VodSubcategory.MOVIE_APPLE_TV_PLUS,
                VodSubcategory.MOVIE_HULU,
                VodSubcategory.MOVIE_ACTION_ADVENTURE,
                VodSubcategory.MOVIE_COMEDY,
                VodSubcategory.MOVIE_SCIFI_FANTASY,
                VodSubcategory.MOVIE_THRILLER_CRIME,
                VodSubcategory.MOVIE_HORROR,
                VodSubcategory.MOVIE_DOCUMENTARY,
                VodSubcategory.MOVIE_ANIMATION,
                VodSubcategory.SERIES_NETFLIX,
                VodSubcategory.SERIES_MAX,
                VodSubcategory.SERIES_DISNEY_PLUS,
                VodSubcategory.SERIES_PRIME_VIDEO,
                VodSubcategory.SERIES_APPLE_TV_PLUS,
                VodSubcategory.SERIES_HULU,
                VodSubcategory.SERIES_DRAMA,
                VodSubcategory.SERIES_SCIFI_FANTASY,
                VodSubcategory.SERIES_CRIME_MYSTERY,
                VodSubcategory.SERIES_COMEDY,
                VodSubcategory.SERIES_DOCUSERIES,
                VodSubcategory.SERIES_ANIMATION,
                VodSubcategory.SERIES_LIMITED,
                -> null
            }
        } else {
            null
        }

        val response = simpleEndpointResponse ?: run {
            val useDiscover = filter.seasonalCollection != SeasonalCollection.NONE ||
                userGenres.isNotEmpty() ||
                filter.minRating != null ||
                hasExtraFacets ||
                hasNonDefaultSubcategory ||
                filter.sort == VodSortOption.NEWEST ||
                filter.sort == VodSortOption.MOST_VOTED

            if (useDiscover) {
                val userGenreIds = filter.selectedGenreIds(isSeries = isSeries)
                val baseDiscover = filter.seasonalCollection.toDiscoverQuery(
                    isSeries = isSeries,
                    sortBy = if (isSeries) filter.sort.tvDiscoverSort else filter.sort.movieDiscoverSort,
                    userGenreIds = userGenreIds,
                    userMinRating = filter.minRating,
                    page = safePage,
                    nowDateProvider = nowDateProvider,
                )
                val combinedGenreIds = (baseDiscover.genreIds + effectiveSubcategory.genreIds).distinct()
                val combinedOrGenres = if (combinedGenreIds.isEmpty()) {
                    (baseDiscover.orGenreIds + effectiveSubcategory.orGenreIds).distinct()
                } else {
                    emptyList()
                }
                val today = nowDateProvider()
                val releaseDateGte = when {
                    filter.decade.startDate != null -> filter.decade.startDate
                    effectiveSubcategory == VodSubcategory.MOVIE_NEW_RELEASES && baseDiscover.releaseDateGte == null ->
                        today.minusDays(90).toString()
                    else -> baseDiscover.releaseDateGte
                }
                val releaseDateLte = when {
                    filter.decade.endDate != null -> filter.decade.endDate
                    effectiveSubcategory == VodSubcategory.MOVIE_NEW_RELEASES -> today.toString()
                    else -> null
                }
                val airDateGte = if (isSeries && effectiveSubcategory == VodSubcategory.SERIES_AIRING_TODAY) {
                    today.toString()
                } else {
                    null
                }
                val airDateLte = if (isSeries && effectiveSubcategory == VodSubcategory.SERIES_AIRING_TODAY) {
                    today.toString()
                } else {
                    null
                }
                val effectiveSort = if (filter.sort == VodSortOption.TRENDING &&
                    effectiveSubcategory.defaultSort != VodSortOption.TRENDING
                ) {
                    if (isSeries) effectiveSubcategory.defaultSort.tvDiscoverSort else effectiveSubcategory.defaultSort.movieDiscoverSort
                } else {
                    baseDiscover.sortBy
                }
                val effectiveMinVotes = baseDiscover.minVoteCount ?: effectiveSubcategory.minVoteCount
                val discoverQuery = baseDiscover.copy(
                    sortBy = effectiveSort,
                    genreIds = combinedGenreIds,
                    orGenreIds = combinedOrGenres,
                    minVoteCount = effectiveMinVotes,
                    releaseDateGte = releaseDateGte,
                    releaseDateLte = releaseDateLte,
                    airDateGte = airDateGte,
                    airDateLte = airDateLte,
                    networkIds = if (isSeries) effectiveNetwork.tvNetworkIds else emptyList(),
                    watchProviderIds = if (!isSeries) effectiveNetwork.watchProviderIds else emptyList(),
                    tvType = if (isSeries) effectiveSubcategory.tvType else null,
                    page = safePage,
                )
                val useLegacySingleGenre = filter.seasonalCollection == SeasonalCollection.NONE &&
                    discoverQuery.genreIds.size <= 1 &&
                    discoverQuery.orGenreIds.isEmpty() &&
                    discoverQuery.keywordIds.isEmpty() &&
                    discoverQuery.releaseDateGte == null &&
                    discoverQuery.releaseDateLte == null &&
                    discoverQuery.airDateGte == null &&
                    discoverQuery.airDateLte == null &&
                    discoverQuery.networkIds.isEmpty() &&
                    discoverQuery.watchProviderIds.isEmpty() &&
                    discoverQuery.tvType == null &&
                    filter.sort != VodSortOption.MOST_VOTED &&
                    filter.sort != VodSortOption.TOP_RATED &&
                    discoverQuery.minVoteCount == null
                when (kind) {
                    VodCatalogKind.MOVIES -> if (useLegacySingleGenre) {
                        tmdbApiClient.discoverMovies(
                            apiKeyOrToken = apiKey,
                            sortBy = discoverQuery.sortBy,
                            genreId = discoverQuery.genreIds.firstOrNull(),
                            minRating = discoverQuery.minRating,
                            page = safePage,
                        )
                    } else {
                        tmdbApiClient.discoverMovies(
                            apiKeyOrToken = apiKey,
                            query = discoverQuery,
                        )
                    }

                    VodCatalogKind.SERIES -> if (useLegacySingleGenre) {
                        tmdbApiClient.discoverTv(
                            apiKeyOrToken = apiKey,
                            sortBy = discoverQuery.sortBy,
                            genreId = discoverQuery.genreIds.firstOrNull(),
                            minRating = discoverQuery.minRating,
                            page = safePage,
                        )
                    } else {
                        tmdbApiClient.discoverTv(
                            apiKeyOrToken = apiKey,
                            query = discoverQuery,
                        )
                    }
                }
            } else {
                when (kind) {
                    VodCatalogKind.MOVIES -> when (filter.sort) {
                        VodSortOption.TRENDING -> tmdbApiClient.getTrendingMovies(apiKey, page = safePage)
                        VodSortOption.POPULAR -> tmdbApiClient.getPopularMovies(apiKey, page = safePage)
                        VodSortOption.TOP_RATED -> tmdbApiClient.getTopRatedMovies(apiKey, page = safePage)
                        VodSortOption.NEWEST,
                        VodSortOption.MOST_VOTED,
                        -> tmdbApiClient.discoverMovies(
                            apiKeyOrToken = apiKey,
                            sortBy = filter.sort.movieDiscoverSort,
                            page = safePage,
                        )
                    }

                    VodCatalogKind.SERIES -> when (filter.sort) {
                        VodSortOption.TRENDING -> tmdbApiClient.getTrendingTv(apiKey, page = safePage)
                        VodSortOption.POPULAR -> tmdbApiClient.getPopularTv(apiKey, page = safePage)
                        VodSortOption.TOP_RATED -> tmdbApiClient.getTopRatedTv(apiKey, page = safePage)
                        VodSortOption.NEWEST,
                        VodSortOption.MOST_VOTED,
                        -> tmdbApiClient.discoverTv(
                            apiKeyOrToken = apiKey,
                            sortBy = filter.sort.tvDiscoverSort,
                            page = safePage,
                        )
                    }
                }
            }
        }

        val mapped = response.results.map { dto ->
            dto.toVodPosterItem(forcedMediaType = kind.mediaType)
        }
        val total = response.totalResults.takeIf { it > 0 } ?: mapped.size
        val totalPages = response.totalPages.takeIf { it > 0 } ?: 1
        return CachedCatalogPage(
            items = mapped,
            totalResults = total,
            currentPage = safePage,
            totalPages = totalPages.coerceIn(1, VOD_MAX_TMDB_PAGES),
            supportsPaging = true,
        )
    }

    private fun enrichItemsWithProgress(
        items: List<VodPosterItem>,
        progressMap: Map<String, Float>,
    ): List<VodPosterItem> {
        var changed = false
        for (i in items.indices) {
            val item = items[i]
            val progress = progressMap[item.mediaKey] ?: 0f
            if (progress != item.progressFraction) {
                changed = true
                break
            }
        }
        if (!changed) return items
        return items.map { item ->
            val progress = progressMap[item.mediaKey] ?: 0f
            if (progress != item.progressFraction) item.copy(progressFraction = progress) else item
        }
    }

    private fun enrichShelvesWithProgress(
        shelves: List<VodShelfState>,
        progressMap: Map<String, Float>,
    ): List<VodShelfState> {
        var anyShelfChanged = false
        val updated = shelves.map { shelf ->
            val mappedItems = enrichItemsWithProgress(shelf.items, progressMap)
            if (mappedItems !== shelf.items) {
                anyShelfChanged = true
                shelf.copy(items = mappedItems)
            } else {
                shelf
            }
        }
        return if (anyShelfChanged) updated else shelves
    }

    private fun buildContinueWatchingItemsForKind(
        kind: VodCatalogKind,
        progressList: List<WatchProgressEntity>,
        shelves: List<VodShelfState>,
        artworkMap: Map<String, Pair<String?, String?>>,
    ): List<VodContinueWatchingItem> {
        val wantSeries = kind == VodCatalogKind.SERIES
        val lookupByTmdbId = HashMap<Long, VodPosterItem>()
        shelves.forEach { shelf ->
            shelf.items.forEach { item ->
                if (item.tmdbId > 0L) lookupByTmdbId.putIfAbsent(item.tmdbId, item)
            }
        }
        val items = progressList
            .asSequence()
            .filterNot { it.isCompleted || it.positionMs <= 0L }
            .mapNotNull { entity ->
                val epCoords = WatchTrackingKeys.parseEpisodeCoords(entity.mediaKey)
                val isSeriesEntity = epCoords != null ||
                    entity.mediaType.equals("tv", ignoreCase = true) ||
                    entity.mediaType.equals("series", ignoreCase = true)
                if (isSeriesEntity != wantSeries) return@mapNotNull null
                val resolvedTmdbId = epCoords?.first?.toLong()
                    ?: WatchTrackingKeys.parseSeriesTmdbId(entity.mediaKey)?.toLong()
                    ?: WatchTrackingKeys.parseMovieTmdbId(entity.mediaKey)?.toLong()
                    ?: 0L
                val fraction = if (entity.durationMs > 0L) {
                    (entity.positionMs.toFloat() / entity.durationMs.toFloat()).coerceIn(0.02f, 1f)
                } else {
                    0.1f
                }
                val timeLabel = if (entity.durationMs > entity.positionMs) {
                    val minsLeft = ((entity.durationMs - entity.positionMs) / 60_000L).coerceAtLeast(1L)
                    "${minsLeft}m left"
                } else {
                    "Resume ${formatDurationMs(entity.positionMs)}"
                }
                val caption = if (epCoords != null) {
                    "S${epCoords.second} E${epCoords.third} • $timeLabel"
                } else {
                    timeLabel
                }
                val shelfMatch = resolvedTmdbId.takeIf { it > 0L }?.let { lookupByTmdbId[it] }
                val artwork = artworkMap[entity.mediaKey]
                val cleanTitle = entity.title.substringBefore(" • ").ifBlank { entity.title }
                val backdrop = artwork?.second
                    ?: shelfMatch?.backdropUrl
                    ?: entity.posterUrl
                val clearLogo = artwork?.first ?: shelfMatch?.mediaKey?.let { clearLogoCache[it] }
                VodContinueWatchingItem(
                    mediaKey = entity.mediaKey,
                    tmdbId = resolvedTmdbId,
                    mediaType = if (wantSeries) "tv" else "movie",
                    title = cleanTitle,
                    caption = caption,
                    posterUrl = shelfMatch?.posterUrl ?: entity.posterUrl,
                    backdropUrl = backdrop,
                    clearLogoUrl = clearLogo,
                    progressFraction = fraction,
                    seasonNumber = epCoords?.second,
                    episodeNumber = epCoords?.third,
                    positionMs = entity.positionMs,
                )
            }
            .toList()
        scheduleContinueWatchingArtworkLookup(items)
        return items
    }

    private fun scheduleContinueWatchingArtworkLookup(items: List<VodContinueWatchingItem>) {
        val apiKey = cachedApiKey
        if (apiKey.isEmpty() || items.isEmpty()) return
        val existing = continueWatchingArtworkFlow.value
        val missing = items.filter { it.tmdbId > 0L && it.mediaKey !in existing }
        if (missing.isEmpty() || continueArtworkJob?.isActive == true) return
        continueArtworkJob = viewModelScope.launch {
            val updates = HashMap<String, Pair<String?, String?>>()
            for (item in missing.take(6)) {
                val logo = runCatching {
                    tmdbApiClient.getClearLogoUrl(
                        apiKeyOrToken = apiKey,
                        mediaType = item.mediaType,
                        tmdbId = item.tmdbId,
                    )
                }.getOrNull()
                updates[item.mediaKey] = logo to item.backdropUrl
            }
            if (updates.isNotEmpty()) {
                warmTabStateStore?.putContinueWatchingArtwork(updates)
                continueWatchingArtworkFlow.update { it + updates }
            }
        }
    }

    private fun buildProgressMap(progressList: List<WatchProgressEntity>): Map<String, Float> {
        val map = HashMap<String, Float>(progressList.size * 2)
        progressList.forEach { entity ->
            if (entity.durationMs > 0L) {
                val fraction = (entity.positionMs.toFloat() / entity.durationMs.toFloat()).coerceIn(0f, 1f)
                map[entity.mediaKey] = fraction
                val parts = entity.mediaKey.trim().split(':').filter { it.isNotEmpty() }
                val canonical = when {
                    parts.size >= 3 && parts[0].equals("tmdb", ignoreCase = true) ->
                        parts[2].toLongOrNull()?.let { vodMediaKey(parts[1], it) }
                    parts.size >= 2 ->
                        parts[1].toLongOrNull()?.let { vodMediaKey(parts[0], it) }
                    else -> null
                }
                if (canonical != null) {
                    map.putIfAbsent(canonical, fraction)
                }
            }
        }
        return map
    }

    companion object {
        private const val SEARCH_DEBOUNCE_MS = 260L
        private const val PREVIEW_DEBOUNCE_MS = 180L
        val QUICK_GENRE_PILLS: List<String> = listOf(
            "Sci-Fi",
            "Adventure",
            "Drama",
            "Action",
            "Comedy",
            "Thriller",
        )
    }
}
