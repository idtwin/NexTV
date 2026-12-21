package com.nextv.feature.vod

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nextv.core.crypto.VaultRepository
import com.nextv.core.network.SafeNetworkError
import com.nextv.data.db.dao.VodFavoriteDao
import com.nextv.data.db.dao.WatchProgressDao
import com.nextv.data.db.entity.VodFavoriteEntity
import com.nextv.data.db.entity.WatchProgressEntity
import com.nextv.data.db.entity.normalizeVodMediaType
import com.nextv.data.db.entity.vodMediaKey
import com.nextv.data.metadata.TmdbApiClient
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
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
import javax.inject.Inject

data class VodBrowseUiState(
    val kind: VodCatalogKind = VodCatalogKind.MOVIES,
    val filterState: VodFilterState = VodFilterState(),
    val hasTmdbKey: Boolean = false,
    val hasRealDebridToken: Boolean = false,
    val isLoading: Boolean = false,
    val errorMessage: String? = null,
    val items: List<VodPosterItem> = emptyList(),
    val focusedItem: VodPosterItem? = null,
    val lastFocusedTmdbId: Long? = null,
    val favoriteKeys: Set<String> = emptySet(),
)

private data class VodCatalogRawState(
    val kind: VodCatalogKind = VodCatalogKind.MOVIES,
    val filterState: VodFilterState = VodFilterState(),
    val hasTmdbKey: Boolean = false,
    val isLoading: Boolean = false,
    val errorMessage: String? = null,
    val items: List<VodPosterItem> = emptyList(),
    val lastFocusedTmdbId: Long? = null,
)

@HiltViewModel
class VodBrowseViewModel internal constructor(
    private val tmdbApiClient: TmdbApiClient,
    private val vaultRepository: VaultRepository,
    private val vodFavoriteDao: VodFavoriteDao? = null,
    watchProgressDao: WatchProgressDao? = null,
    private val nowProvider: () -> Long = System::currentTimeMillis,
) : ViewModel() {

    @Inject
    constructor(
        tmdbApiClient: TmdbApiClient,
        vaultRepository: VaultRepository,
        vodFavoriteDao: VodFavoriteDao,
        watchProgressDao: WatchProgressDao,
    ) : this(
        tmdbApiClient = tmdbApiClient,
        vaultRepository = vaultRepository,
        vodFavoriteDao = vodFavoriteDao,
        watchProgressDao = watchProgressDao,
        nowProvider = System::currentTimeMillis,
    )

    private val rawState = MutableStateFlow(VodCatalogRawState())
    private val pageCache = mutableMapOf<VodFilterState, List<VodPosterItem>>()
    private var initializedKind: VodCatalogKind? = null
    private var observeJob: Job? = null
    private var fetchJob: Job? = null
    private var cachedApiKey: String = ""

    val uiState: StateFlow<VodBrowseUiState> = combine(
        rawState,
        vaultRepository.secrets,
        vodFavoriteDao?.getAll() ?: flowOf(emptyList()),
        watchProgressDao?.getRecent(20) ?: flowOf(emptyList()),
    ) { raw, secrets, favorites, progressList ->
        val progressMap = buildProgressMap(progressList)
        val enrichedItems = raw.items.map { item ->
            val progress = progressMap[item.mediaKey] ?: 0f
            if (progress != item.progressFraction) item.copy(progressFraction = progress) else item
        }
        val focusedItem = enrichedItems.firstOrNull { it.tmdbId == raw.lastFocusedTmdbId }
            ?: enrichedItems.firstOrNull()

        VodBrowseUiState(
            kind = raw.kind,
            filterState = raw.filterState,
            hasTmdbKey = raw.hasTmdbKey,
            hasRealDebridToken = secrets.hasRealDebridToken,
            isLoading = raw.isLoading,
            errorMessage = raw.errorMessage,
            items = enrichedItems,
            focusedItem = focusedItem,
            lastFocusedTmdbId = raw.lastFocusedTmdbId,
            favoriteKeys = favorites.mapTo(HashSet(favorites.size)) { it.mediaKey },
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
                    if (key.isEmpty()) {
                        fetchJob?.cancel()
                        rawState.update {
                            it.copy(
                                hasTmdbKey = false,
                                isLoading = false,
                                errorMessage = null,
                                items = emptyList(),
                            )
                        }
                    } else {
                        rawState.update { it.copy(hasTmdbKey = true) }
                        loadFilter(
                            kind = kind,
                            filter = rawState.value.filterState,
                            apiKey = key,
                        )
                    }
                }
        }
    }

    fun applyFilter(filter: VodFilterState) {
        val state = rawState.value
        val normalized = filter.copy(mediaFilter = HomeMediaFilter.ALL)
        if (state.filterState == normalized && state.items.isNotEmpty() && state.errorMessage == null) {
            return
        }
        rawState.update {
            it.copy(
                filterState = normalized,
                errorMessage = null,
                lastFocusedTmdbId = null,
            )
        }
        val key = cachedApiKey
        if (key.isNotEmpty()) {
            loadFilter(kind = state.kind, filter = normalized, apiKey = key)
        }
    }

    fun resetFilter() {
        applyFilter(VodFilterState())
    }

    fun retry() {
        val state = rawState.value
        val key = cachedApiKey
        if (key.isNotEmpty()) {
            pageCache.remove(state.filterState)
            loadFilter(kind = state.kind, filter = state.filterState, apiKey = key)
        }
    }

    fun rememberFocusedItem(tmdbId: Long) {
        rawState.update { current ->
            if (current.lastFocusedTmdbId == tmdbId) current else current.copy(lastFocusedTmdbId = tmdbId)
        }
    }

    fun toggleWatchlist(item: VodPosterItem) {
        val dao = vodFavoriteDao ?: return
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

    private fun loadFilter(
        kind: VodCatalogKind,
        filter: VodFilterState,
        apiKey: String,
    ) {
        val cached = pageCache[filter]
        if (cached != null) {
            rawState.update {
                it.copy(
                    hasTmdbKey = true,
                    isLoading = false,
                    errorMessage = null,
                    items = cached,
                )
            }
            return
        }

        fetchJob?.cancel()
        fetchJob = viewModelScope.launch {
            rawState.update {
                it.copy(
                    hasTmdbKey = true,
                    isLoading = true,
                    errorMessage = null,
                )
            }
            try {
                val genreOption = filter.selectedGenreOption()
                val useDiscover = !filter.genreLabel.equals("All", ignoreCase = true) ||
                    filter.minRating != null ||
                    filter.sort == VodSortOption.NEWEST

                val response = when (kind) {
                    VodCatalogKind.MOVIES -> if (useDiscover) {
                        tmdbApiClient.discoverMovies(
                            apiKeyOrToken = apiKey,
                            sortBy = filter.sort.movieDiscoverSort,
                            genreId = genreOption.movieGenreId,
                            minRating = filter.minRating,
                            page = 1,
                        )
                    } else {
                        when (filter.sort) {
                            VodSortOption.TRENDING -> tmdbApiClient.getTrendingMovies(apiKey, page = 1)
                            VodSortOption.POPULAR -> tmdbApiClient.getPopularMovies(apiKey, page = 1)
                            VodSortOption.TOP_RATED -> tmdbApiClient.getTopRatedMovies(apiKey, page = 1)
                            VodSortOption.NEWEST -> tmdbApiClient.discoverMovies(
                                apiKeyOrToken = apiKey,
                                sortBy = filter.sort.movieDiscoverSort,
                                page = 1,
                            )
                        }
                    }

                    VodCatalogKind.SERIES -> if (useDiscover) {
                        tmdbApiClient.discoverTv(
                            apiKeyOrToken = apiKey,
                            sortBy = filter.sort.tvDiscoverSort,
                            genreId = genreOption.tvGenreId,
                            minRating = filter.minRating,
                            page = 1,
                        )
                    } else {
                        when (filter.sort) {
                            VodSortOption.TRENDING -> tmdbApiClient.getTrendingTv(apiKey, page = 1)
                            VodSortOption.POPULAR -> tmdbApiClient.getPopularTv(apiKey, page = 1)
                            VodSortOption.TOP_RATED -> tmdbApiClient.getTopRatedTv(apiKey, page = 1)
                            VodSortOption.NEWEST -> tmdbApiClient.discoverTv(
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
                pageCache[filter] = mapped
                rawState.update { current ->
                    if (current.filterState == filter && cachedApiKey == apiKey) {
                        current.copy(
                            isLoading = false,
                            errorMessage = null,
                            items = mapped,
                        )
                    } else {
                        current
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                rawState.update { current ->
                    if (current.filterState == filter) {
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
}
