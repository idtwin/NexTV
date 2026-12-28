package com.nextv.feature.vod

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nextv.core.crypto.VaultRepository
import com.nextv.core.network.SafeNetworkError
import com.nextv.data.addons.AddonRepository
import com.nextv.data.addons.StremioCatalogOption
import com.nextv.data.db.dao.VodFavoriteDao
import com.nextv.data.db.dao.WatchProgressDao
import com.nextv.data.db.entity.VodFavoriteEntity
import com.nextv.data.db.entity.WatchProgressEntity
import com.nextv.data.db.entity.normalizeVodMediaType
import com.nextv.data.db.entity.vodMediaKey
import com.nextv.data.metadata.SeasonalCollection
import com.nextv.data.metadata.TmdbApiClient
import com.nextv.data.metadata.TmdbGenreCatalog
import com.nextv.data.metadata.WatchTrackingRepository
import com.nextv.player.PlaybackRequest
import com.nextv.player.SmartPlayCurtainUi
import com.nextv.player.SmartResolveOutcome
import com.nextv.player.SmartVodPlaybackResolver
import com.nextv.player.ui.CurtainLoadStage
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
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
    val stremioCatalogs: List<StremioCatalogOption> = emptyList(),
    val draftPreviewCount: Int? = null,
    val isDraftPreviewLoading: Boolean = false,
    val focusedItem: VodPosterItem? = null,
    val lastFocusedMediaKey: String? = null,
    val lastFocusedTmdbId: Long? = null,
    val focusedClearLogoUrl: String? = null,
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
)

private data class CachedCatalogPage(
    val items: List<VodPosterItem>,
    val totalResults: Int,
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
    val draftPreviewCount: Int? = null,
    val isDraftPreviewLoading: Boolean = false,
    val lastFocusedMediaKey: String? = null,
    val lastFocusedTmdbId: Long? = null,
    val focusedClearLogoUrl: String? = null,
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
    )

    private val rawState = MutableStateFlow(VodCatalogRawState())
    private val stremioCatalogsFlow = MutableStateFlow<List<StremioCatalogOption>>(emptyList())
    private val pageCache = mutableMapOf<VodQueryCacheKey, CachedCatalogPage>()
    private var initializedKind: VodCatalogKind? = null
    private var observeJob: Job? = null
    private var catalogsJob: Job? = null
    private var fetchJob: Job? = null
    private var searchDebounceJob: Job? = null
    private var previewJob: Job? = null
    private var resolveDetailJob: Job? = null
    private var smartPlayJob: Job? = null
    private var clearLogoJob: Job? = null
    private val clearLogoCache = mutableMapOf<String, String?>()
    private var cachedApiKey: String = ""

    private val trackingSignalsFlow = combine(
        watchTrackingRepository?.observeWatchedKeys() ?: flowOf(emptySet()),
        watchTrackingRepository?.observeUnwatchedEpisodeCounts() ?: flowOf(emptyMap()),
    ) { watchedKeys, unwatchedCounts ->
        watchedKeys to unwatchedCounts
    }

    val uiState: StateFlow<VodBrowseUiState> = combine(
        rawState,
        vaultRepository.secrets,
        vodFavoriteDao?.getAll() ?: flowOf(emptyList()),
        watchProgressDao?.getRecent(20) ?: flowOf(emptyList()),
        combine(stremioCatalogsFlow, trackingSignalsFlow) { catalogs, tracking ->
            catalogs to tracking
        },
    ) { raw, secrets, favorites, progressList, (catalogs, tracking) ->
        val (watchedKeys, unwatchedCounts) = tracking
        val progressMap = buildProgressMap(progressList)
        val enrichedItems = raw.items.map { item ->
            val progress = progressMap[item.mediaKey] ?: 0f
            if (progress != item.progressFraction) item.copy(progressFraction = progress) else item
        }
        val focusedItem = raw.lastFocusedMediaKey?.let { key ->
            enrichedItems.firstOrNull { it.mediaKey == key }
        } ?: raw.lastFocusedTmdbId?.takeIf { it > 0L }?.let { id ->
            enrichedItems.firstOrNull { it.tmdbId == id }
        } ?: enrichedItems.firstOrNull()

        VodBrowseUiState(
            kind = raw.kind,
            filterState = raw.filterState,
            searchQuery = raw.searchQuery,
            hasTmdbKey = raw.hasTmdbKey,
            hasRealDebridToken = secrets.hasRealDebridToken,
            isLoading = raw.isLoading,
            isResolvingDetail = raw.isResolvingDetail,
            errorMessage = raw.errorMessage,
            items = enrichedItems,
            totalResults = raw.totalResults,
            stremioCatalogs = catalogs,
            draftPreviewCount = raw.draftPreviewCount,
            isDraftPreviewLoading = raw.isDraftPreviewLoading,
            focusedItem = focusedItem,
            lastFocusedMediaKey = raw.lastFocusedMediaKey,
            lastFocusedTmdbId = raw.lastFocusedTmdbId,
            focusedClearLogoUrl = raw.focusedClearLogoUrl,
            favoriteKeys = favorites.mapTo(HashSet(favorites.size)) { it.mediaKey },
            watchedKeys = watchedKeys,
            unwatchedEpisodeCounts = unwatchedCounts,
            pendingDetailNav = raw.pendingDetailNav,
            smartPlayCurtain = raw.smartPlayCurtain,
            pendingPlaybackRequest = raw.pendingPlaybackRequest,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = VodBrowseUiState(),
    )

    fun initialize(kind: VodCatalogKind) {
        if (initializedKind == kind) return
        initializedKind = kind
        pageCache.clear()
        rawState.update {
            VodCatalogRawState(kind = kind)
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
            vaultRepository.secrets
                .map { it.tmdbApiKey.trim() }
                .distinctUntilChanged()
                .collect { key ->
                    if (key != cachedApiKey) {
                        pageCache.clear()
                        cachedApiKey = key
                    }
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
                                rawState.update {
                                    it.copy(
                                        hasTmdbKey = false,
                                        isLoading = false,
                                        errorMessage = null,
                                        items = emptyList(),
                                        totalResults = null,
                                    )
                                }
                            }
                        }
                    } else {
                        rawState.update { it.copy(hasTmdbKey = true) }
                        loadCatalog(
                            kind = kind,
                            filter = rawState.value.filterState,
                            searchQuery = rawState.value.searchQuery,
                            apiKey = key,
                        )
                    }
                }
        }
    }

    fun applyFilter(filter: VodFilterState) {
        val state = rawState.value
        val normalized = normalizeFilter(filter)
        previewJob?.cancel()
        rawState.update {
            it.copy(
                filterState = normalized,
                errorMessage = null,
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

    fun resetFilter() {
        val fallbackSource = if (cachedApiKey.isNotEmpty()) {
            VodCatalogSource.TmdbDiscover
        } else {
            stremioCatalogsFlow.value.firstOrNull()?.let(VodCatalogSource::StremioCatalog)
                ?: VodCatalogSource.TmdbDiscover
        }
        applyFilter(VodFilterState(catalogSource = fallbackSource))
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
    }

    fun rememberFocusedItem(tmdbId: Long) {
        rawState.update { current ->
            if (current.lastFocusedTmdbId == tmdbId) current else current.copy(lastFocusedTmdbId = tmdbId)
        }
    }

    /**
     * Lazily fetches and caches the TMDB clearlogo PNG for the currently focused spotlight item.
     * Triggered strictly from Compose LaunchedEffect so catalog loading stays single-request.
     */
    fun loadFocusedClearLogo(item: VodPosterItem) {
        clearLogoJob?.cancel()
        val apiKey = cachedApiKey
        if (item.tmdbId <= 0L || apiKey.isEmpty()) {
            if (rawState.value.focusedClearLogoUrl != null) {
                rawState.update { it.copy(focusedClearLogoUrl = null) }
            }
            return
        }
        val mediaKey = item.mediaKey
        if (clearLogoCache.containsKey(mediaKey)) {
            val cached = clearLogoCache[mediaKey]
            if (rawState.value.focusedClearLogoUrl != cached) {
                rawState.update { it.copy(focusedClearLogoUrl = cached) }
            }
            return
        }
        if (rawState.value.focusedClearLogoUrl != null) {
            rawState.update { it.copy(focusedClearLogoUrl = null) }
        }
        clearLogoJob = viewModelScope.launch {
            delay(180L)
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
                    current.copy(focusedClearLogoUrl = logoUrl)
                } else {
                    current
                }
            }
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
    ) {
        if (filter.catalogSource is VodCatalogSource.TmdbDiscover && apiKey.isEmpty()) {
            return
        }
        val normalizedSearch = normalizedSearchToken(searchQuery)
        val cacheKey = VodQueryCacheKey(
            kind = kind,
            filter = filter,
            normalizedSearch = normalizedSearch,
        )
        val cached = pageCache[cacheKey]
        if (cached != null) {
            rawState.update { current ->
                val keepFocus = current.lastFocusedMediaKey != null &&
                    cached.items.any { it.mediaKey == current.lastFocusedMediaKey }
                current.copy(
                    isLoading = false,
                    errorMessage = null,
                    items = cached.items,
                    totalResults = cached.totalResults,
                    lastFocusedMediaKey = if (keepFocus) current.lastFocusedMediaKey else null,
                    lastFocusedTmdbId = if (keepFocus) current.lastFocusedTmdbId else null,
                )
            }
            return
        }

        fetchJob?.cancel()
        fetchJob = viewModelScope.launch {
            rawState.update {
                it.copy(
                    isLoading = true,
                    errorMessage = null,
                )
            }
            try {
                val page = executeCatalogQuery(
                    kind = kind,
                    filter = filter,
                    searchQuery = searchQuery,
                    apiKey = apiKey,
                )
                pageCache[cacheKey] = page
                rawState.update { current ->
                    val currentKey = VodQueryCacheKey(
                        kind = current.kind,
                        filter = current.filterState,
                        normalizedSearch = normalizedSearchToken(current.searchQuery),
                    )
                    if (currentKey == cacheKey && cachedApiKey == apiKey) {
                        val keepFocus = current.lastFocusedMediaKey != null &&
                            page.items.any { it.mediaKey == current.lastFocusedMediaKey }
                        current.copy(
                            isLoading = false,
                            errorMessage = null,
                            items = page.items,
                            totalResults = page.totalResults,
                            lastFocusedMediaKey = if (keepFocus) current.lastFocusedMediaKey else null,
                            lastFocusedTmdbId = if (keepFocus) current.lastFocusedTmdbId else null,
                        )
                    } else {
                        current
                    }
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
                            isLoading = false,
                            errorMessage = SafeNetworkError.summarize(t),
                        )
                    } else {
                        current
                    }
                }
            }
        }
    }

    private suspend fun executeCatalogQuery(
        kind: VodCatalogKind,
        filter: VodFilterState,
        searchQuery: String,
        apiKey: String,
    ): CachedCatalogPage {
        val cleanSearch = searchQuery.trim().takeIf { it.length >= 2 }
        val catalogSource = filter.catalogSource
        if (catalogSource is VodCatalogSource.StremioCatalog) {
            val repo = addonRepository
                ?: throw IllegalStateException("Stremio add-on catalogs are unavailable.")
            val selectedGenre = filter.effectiveGenres.firstOrNull()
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
            if (cleanSearch != null && selectedGenre != null) {
                // Keep search results intact; Stremio search rarely supports simultaneous genre filtering
            }
            items = when (filter.sort) {
                VodSortOption.TOP_RATED -> items.sortedByDescending { it.rawRating ?: 0.0 }
                VodSortOption.NEWEST -> items.sortedByDescending { it.yearLabel.orEmpty() }
                else -> items
            }
            return CachedCatalogPage(items = items, totalResults = items.size)
        }

        if (cleanSearch != null) {
            val response = when (kind) {
                VodCatalogKind.MOVIES -> tmdbApiClient.searchMovies(
                    apiKeyOrToken = apiKey,
                    query = cleanSearch,
                    page = 1,
                )
                VodCatalogKind.SERIES -> tmdbApiClient.searchTv(
                    apiKeyOrToken = apiKey,
                    query = cleanSearch,
                    page = 1,
                )
            }
            val mapped = response.results.map { dto ->
                dto.toVodPosterItem(forcedMediaType = kind.mediaType)
            }
            val total = response.totalResults.takeIf { it > 0 } ?: mapped.size
            return CachedCatalogPage(items = mapped, totalResults = total)
        }

        val isSeries = kind == VodCatalogKind.SERIES
        val userGenres = filter.effectiveGenres
        val useDiscover = filter.seasonalCollection != SeasonalCollection.NONE ||
            userGenres.isNotEmpty() ||
            filter.minRating != null ||
            filter.sort == VodSortOption.NEWEST ||
            filter.sort == VodSortOption.MOST_VOTED

        val response = if (useDiscover) {
            val genreIds = filter.selectedGenreIds(isSeries = isSeries)
            val discoverQuery = filter.seasonalCollection.toDiscoverQuery(
                isSeries = isSeries,
                sortBy = if (isSeries) filter.sort.tvDiscoverSort else filter.sort.movieDiscoverSort,
                userGenreIds = genreIds,
                userMinRating = filter.minRating,
                page = 1,
                nowDateProvider = nowDateProvider,
            )
            val useLegacySingleGenre = filter.seasonalCollection == SeasonalCollection.NONE &&
                discoverQuery.genreIds.size <= 1 &&
                discoverQuery.orGenreIds.isEmpty() &&
                discoverQuery.keywordIds.isEmpty() &&
                discoverQuery.releaseDateGte == null &&
                filter.sort != VodSortOption.MOST_VOTED &&
                filter.sort != VodSortOption.TOP_RATED
            when (kind) {
                VodCatalogKind.MOVIES -> if (useLegacySingleGenre) {
                    tmdbApiClient.discoverMovies(
                        apiKeyOrToken = apiKey,
                        sortBy = discoverQuery.sortBy,
                        genreId = discoverQuery.genreIds.firstOrNull(),
                        minRating = discoverQuery.minRating,
                        page = 1,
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
                        page = 1,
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
                    VodSortOption.TRENDING -> tmdbApiClient.getTrendingMovies(apiKey, page = 1)
                    VodSortOption.POPULAR -> tmdbApiClient.getPopularMovies(apiKey, page = 1)
                    VodSortOption.TOP_RATED -> tmdbApiClient.getTopRatedMovies(apiKey, page = 1)
                    VodSortOption.NEWEST,
                    VodSortOption.MOST_VOTED,
                    -> tmdbApiClient.discoverMovies(
                        apiKeyOrToken = apiKey,
                        sortBy = filter.sort.movieDiscoverSort,
                        page = 1,
                    )
                }

                VodCatalogKind.SERIES -> when (filter.sort) {
                    VodSortOption.TRENDING -> tmdbApiClient.getTrendingTv(apiKey, page = 1)
                    VodSortOption.POPULAR -> tmdbApiClient.getPopularTv(apiKey, page = 1)
                    VodSortOption.TOP_RATED -> tmdbApiClient.getTopRatedTv(apiKey, page = 1)
                    VodSortOption.NEWEST,
                    VodSortOption.MOST_VOTED,
                    -> tmdbApiClient.discoverTv(
                        apiKeyOrToken = apiKey,
                        sortBy = filter.sort.tvDiscoverSort,
                        page = 1,
                    )
                }
            }
        }

        val mapped = response.results.map { dto ->
            dto.toVodPosterItem(forcedMediaType = kind.mediaType)
        }
        val total = response.totalResults.takeIf { it > 0 } ?: mapped.size
        return CachedCatalogPage(items = mapped, totalResults = total)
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
