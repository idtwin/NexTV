package com.nextv.feature.search

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nextv.core.crypto.VaultRepository
import com.nextv.core.network.SafeNetworkError
import com.nextv.data.addons.AddonRepository
import com.nextv.data.addons.StremioCatalogOption
import com.nextv.data.cache.WarmTabStateStore
import com.nextv.data.db.dao.CategoryDao
import com.nextv.data.db.dao.ChannelDao
import com.nextv.data.db.dao.EpgProgramDao
import com.nextv.data.db.dao.IptvSourceDao
import com.nextv.data.db.entity.ChannelEntity
import com.nextv.data.debrid.RealDebridApiClient
import com.nextv.data.debrid.RealDebridTorrentSummaryDto
import com.nextv.data.iptv.EpgQueryHelper
import com.nextv.data.metadata.SeasonalCollection
import com.nextv.data.metadata.TmdbApiClient
import com.nextv.data.metadata.TmdbGenreCatalog
import com.nextv.data.metadata.WatchTrackingRepository
import com.nextv.feature.livetv.LiveTvCategoryItem
import com.nextv.feature.livetv.LiveTvFilterEngine
import com.nextv.feature.livetv.LiveTvFilterState
import com.nextv.feature.livetv.LiveTvProfileOption
import com.nextv.feature.livetv.LiveTvSortOption
import com.nextv.feature.livetv.LiveTvUiState
import com.nextv.feature.vod.VodCatalogKind
import com.nextv.feature.vod.VodCatalogSource
import com.nextv.feature.vod.VodFilterState
import com.nextv.feature.vod.VodPosterItem
import com.nextv.feature.vod.VodSortOption
import com.nextv.feature.vod.deriveTrendingSearchChips
import com.nextv.feature.vod.formatFileSizeBytes
import com.nextv.feature.vod.toVodPosterItem
import com.nextv.player.PlaybackRequest
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.supervisorScope
import java.time.LocalDate
import javax.inject.Inject

enum class SearchFilterTab(val label: String) {
    ALL("All"),
    MOVIES("Movies"),
    SERIES("Series"),
    LIVE_TV("Live TV"),
    TORRENTS("My RD Torrents"),
}

data class RdTorrentItemUi(
    val id: String,
    val filename: String,
    val sizeLabel: String,
    val status: String,
    val progressPercent: Int,
    val primaryLink: String?,
) {
    val isPlayable: Boolean
        get() = status.equals("downloaded", ignoreCase = true) && !primaryLink.isNullOrBlank()
}

data class SearchUiState(
    val query: String = "",
    val selectedFilter: SearchFilterTab = SearchFilterTab.ALL,
    val hasTmdbKey: Boolean = false,
    val hasRealDebridToken: Boolean = false,
    val channelMatches: List<ChannelEntity> = emptyList(),
    val filteredLiveChannels: List<ChannelEntity> = emptyList(),
    val liveFilter: LiveTvFilterState = LiveTvFilterState(),
    val liveProfileOptions: List<LiveTvProfileOption> = listOf(LiveTvProfileOption.ALL_ENABLED),
    val liveCategoryOptions: List<LiveTvCategoryItem> = emptyList(),
    val vodMatches: List<VodPosterItem> = emptyList(),
    val browseMovies: List<VodPosterItem> = emptyList(),
    val browseSeries: List<VodPosterItem> = emptyList(),
    val trendingSearchChips: List<String> = emptyList(),
    val vodFilter: VodFilterState = VodFilterState(),
    val stremioCatalogs: List<StremioCatalogOption> = emptyList(),
    val watchedKeys: Set<String> = emptySet(),
    val unwatchedEpisodeCounts: Map<Int, Int> = emptyMap(),
    val isSearchingVod: Boolean = false,
    val isBrowsingVod: Boolean = false,
    val vodSearchError: String? = null,
    val allTorrents: List<RdTorrentItemUi> = emptyList(),
    val filteredTorrents: List<RdTorrentItemUi> = emptyList(),
    val activeTorrentsNb: Int = 0,
    val activeTorrentsLimit: Int = 0,
    val isLoadingTorrents: Boolean = false,
    val torrentsError: String? = null,
    val actionTorrentId: String? = null,
    val torrentActionError: String? = null,
    val pendingPlaybackRequest: PlaybackRequest.VodStream? = null,
)

@OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
@HiltViewModel
class SearchViewModel internal constructor(
    private val channelDao: ChannelDao,
    private val tmdbApiClient: TmdbApiClient,
    private val realDebridApiClient: RealDebridApiClient,
    private val vaultRepository: VaultRepository,
    private val debounceMillis: Long,
    watchTrackingRepository: WatchTrackingRepository? = null,
    private val addonRepository: AddonRepository? = null,
    categoryDao: CategoryDao? = null,
    iptvSourceDao: IptvSourceDao? = null,
    private val epgProgramDao: EpgProgramDao? = null,
    private val epgQueryHelper: EpgQueryHelper? = null,
    private val warmTabStateStore: WarmTabStateStore? = null,
) : ViewModel() {

    @Inject
    constructor(
        channelDao: ChannelDao,
        categoryDao: CategoryDao,
        iptvSourceDao: IptvSourceDao,
        epgProgramDao: EpgProgramDao,
        epgQueryHelper: EpgQueryHelper,
        tmdbApiClient: TmdbApiClient,
        realDebridApiClient: RealDebridApiClient,
        addonRepository: AddonRepository,
        vaultRepository: VaultRepository,
        watchTrackingRepository: WatchTrackingRepository,
        warmTabStateStore: WarmTabStateStore,
    ) : this(
        channelDao = channelDao,
        tmdbApiClient = tmdbApiClient,
        realDebridApiClient = realDebridApiClient,
        vaultRepository = vaultRepository,
        debounceMillis = DEFAULT_DEBOUNCE_MILLIS,
        watchTrackingRepository = watchTrackingRepository,
        addonRepository = addonRepository,
        categoryDao = categoryDao,
        iptvSourceDao = iptvSourceDao,
        epgProgramDao = epgProgramDao,
        epgQueryHelper = epgQueryHelper,
        warmTabStateStore = warmTabStateStore,
    )

    private val _uiState = MutableStateFlow(SearchUiState())
    val uiState: StateFlow<SearchUiState> = _uiState.asStateFlow()

    private val queryFlow = MutableStateFlow("")
    private val liveFilterFlow = MutableStateFlow(LiveTvFilterState())
    private val vodFilterFlow = MutableStateFlow(VodFilterState())
    private var cachedTmdbKey: String = ""
    private var cachedRdToken: String = ""
    private var tmdbSearchJob: Job? = null
    private var vodBrowseJob: Job? = null
    private var torrentLoadJob: Job? = null
    private var trendingChipsJob: Job? = null

    init {
        refreshTrendingChipsFromCache()
        viewModelScope.launch {
            vaultRepository.secrets.collect { secrets ->
                val nextTmdb = secrets.tmdbApiKey.trim()
                val nextRd = secrets.realDebridToken.trim()
                val tmdbChanged = nextTmdb != cachedTmdbKey
                val rdChanged = nextRd != cachedRdToken
                cachedTmdbKey = nextTmdb
                cachedRdToken = nextRd

                _uiState.update {
                    it.copy(
                        hasTmdbKey = nextTmdb.isNotEmpty(),
                        hasRealDebridToken = nextRd.isNotEmpty(),
                    )
                }

                if (tmdbChanged && nextTmdb.isNotEmpty()) {
                    loadTrendingChipsIfNeeded(nextTmdb)
                    val tab = _uiState.value.selectedFilter
                    if (tab == SearchFilterTab.MOVIES || tab == SearchFilterTab.SERIES) {
                        loadBrowseCatalogForTab(tab)
                    }
                }

                if (rdChanged) {
                    if (nextRd.isEmpty()) {
                        torrentLoadJob?.cancel()
                        _uiState.update {
                            it.copy(
                                allTorrents = emptyList(),
                                filteredTorrents = emptyList(),
                                activeTorrentsNb = 0,
                                activeTorrentsLimit = 0,
                                isLoadingTorrents = false,
                                torrentsError = null,
                            )
                        }
                    } else {
                        loadTorrents(nextRd)
                    }
                }
            }
        }

        watchTrackingRepository?.let { repo ->
            viewModelScope.launch {
                combine(
                    repo.observeWatchedKeys(),
                    repo.observeUnwatchedEpisodeCounts(),
                ) { watched, unwatched -> watched to unwatched }
                    .collect { (watched, unwatched) ->
                        _uiState.update {
                            it.copy(
                                watchedKeys = watched,
                                unwatchedEpisodeCounts = unwatched,
                            )
                        }
                    }
            }
        }

        addonRepository?.let { repo ->
            viewModelScope.launch {
                combine(
                    repo.observeCatalogOptions("movie"),
                    repo.observeCatalogOptions("tv"),
                ) { movieCats, tvCats ->
                    (movieCats + tvCats).distinctBy { it.key }
                }.collect { catalogs ->
                    _uiState.update { it.copy(stremioCatalogs = catalogs) }
                    val tab = _uiState.value.selectedFilter
                    if ((tab == SearchFilterTab.MOVIES || tab == SearchFilterTab.SERIES) &&
                        cachedTmdbKey.isEmpty() &&
                        _uiState.value.vodFilter.catalogSource is VodCatalogSource.TmdbDiscover
                    ) {
                        val fallback = pickFallbackStremioCatalog(tab, catalogs)
                        if (fallback != null) {
                            val nextFilter = _uiState.value.vodFilter.copy(catalogSource = VodCatalogSource.StremioCatalog(fallback))
                            vodFilterFlow.value = nextFilter
                            _uiState.update { it.copy(vodFilter = nextFilter) }
                            loadBrowseCatalogForTab(tab)
                        }
                    }
                }
            }
        }

        if (iptvSourceDao != null && categoryDao != null) {
            viewModelScope.launch {
                val debouncedQuery = if (debounceMillis > 0L) queryFlow.debounce(debounceMillis) else queryFlow
                combine(
                    iptvSourceDao.getAll(),
                    categoryDao.getAll(),
                    channelDao.getAll(),
                    liveFilterFlow,
                    debouncedQuery.map { it.trim() }.distinctUntilChanged(),
                ) { sources, categories, channels, filter, cleanQuery ->
                    val activeTitles = HashMap<Long, String>()
                    if (cleanQuery.isNotEmpty() && epgQueryHelper != null && epgProgramDao != null) {
                        val nowMs = System.currentTimeMillis()
                        val epgIds = channels.mapNotNull { it.effectiveEpgChannelId }.distinct()
                        if (epgIds.isNotEmpty()) {
                            val byId = runCatching {
                                epgQueryHelper.loadProgramsInWindow(
                                    epgChannelIds = epgIds,
                                    windowStartEpoch = nowMs - 3_600_000L,
                                    windowEndEpoch = nowMs + 3_600_000L,
                                )
                            }.getOrDefault(emptyMap())
                            channels.forEach { ch ->
                                val epgId = ch.effectiveEpgChannelId ?: return@forEach
                                val active = byId[epgId].orEmpty().firstOrNull { nowMs in it.startEpoch until it.endEpoch }
                                if (active != null) activeTitles[ch.id] = active.title
                            }
                        }
                    }
                    val result = LiveTvFilterEngine.filterAndSort(
                        sources = sources,
                        categories = categories,
                        channels = channels,
                        activeProgramTitlesByChannelId = activeTitles,
                        filter = filter,
                        searchQuery = cleanQuery,
                    )
                    val simpleSearch = if (cleanQuery.isEmpty()) emptyList() else result.matchingChannels.map { it.channel }.take(MAX_CHANNEL_RESULTS)
                    Triple(
                        result.matchingChannels.map { it.channel }.take(MAX_LIVE_TAB_RESULTS),
                        simpleSearch,
                        LiveTvFilterEngine.buildProfileOptions(sources) to result.categoryItems,
                    )
                }.collect { (filteredLive, simpleSearch, optionsAndCats) ->
                    _uiState.update {
                        it.copy(
                            filteredLiveChannels = filteredLive,
                            channelMatches = simpleSearch,
                            liveProfileOptions = optionsAndCats.first,
                            liveCategoryOptions = optionsAndCats.second,
                        )
                    }
                }
            }
        } else {
            viewModelScope.launch {
                val debouncedQuery = if (debounceMillis > 0L) queryFlow.debounce(debounceMillis) else queryFlow
                debouncedQuery
                    .map { it.trim() }
                    .distinctUntilChanged()
                    .flatMapLatest { cleanQuery ->
                        if (cleanQuery.isEmpty()) flowOf(emptyList()) else channelDao.searchByName(cleanQuery)
                    }
                    .collect { channels ->
                        val limited = channels.take(MAX_CHANNEL_RESULTS)
                        _uiState.update {
                            it.copy(
                                channelMatches = limited,
                                filteredLiveChannels = limited,
                            )
                        }
                    }
            }
        }

        viewModelScope.launch {
            val debouncedQuery = if (debounceMillis > 0L) queryFlow.debounce(debounceMillis) else queryFlow
            debouncedQuery
                .map { it.trim() }
                .distinctUntilChanged()
                .collect { cleanQuery ->
                    runTmdbSearch(cleanQuery)
                }
        }
    }

    fun updateQuery(newQuery: String) {
        queryFlow.value = newQuery
        _uiState.update { current ->
            current.copy(
                query = newQuery,
                filteredTorrents = filterTorrentsList(current.allTorrents, newQuery),
                torrentActionError = null,
            )
        }
    }

    fun clearQuery() {
        updateQuery("")
    }

    fun selectFilter(tab: SearchFilterTab) {
        _uiState.update { it.copy(selectedFilter = tab) }
        if (tab == SearchFilterTab.MOVIES || tab == SearchFilterTab.SERIES) {
            if (cachedTmdbKey.isEmpty() && _uiState.value.vodFilter.catalogSource is VodCatalogSource.TmdbDiscover) {
                val fallback = pickFallbackStremioCatalog(tab, _uiState.value.stremioCatalogs)
                if (fallback != null) {
                    val nextFilter = _uiState.value.vodFilter.copy(catalogSource = VodCatalogSource.StremioCatalog(fallback))
                    vodFilterFlow.value = nextFilter
                    _uiState.update { it.copy(vodFilter = nextFilter) }
                }
            }
            if (_uiState.value.query.trim().length < MIN_TMDB_QUERY_LEN) {
                loadBrowseCatalogForTab(tab)
            }
        }
    }

    private fun pickFallbackStremioCatalog(
        tab: SearchFilterTab,
        catalogs: List<StremioCatalogOption>,
    ): StremioCatalogOption? {
        val wantSeries = tab == SearchFilterTab.SERIES
        return catalogs.firstOrNull { opt ->
            val t = opt.type.lowercase()
            if (wantSeries) (t == "tv" || t == "series") else t == "movie"
        } ?: catalogs.firstOrNull()
    }

    fun applyVodFilter(filter: VodFilterState) {
        vodFilterFlow.value = filter
        _uiState.update { it.copy(vodFilter = filter) }
        val tab = _uiState.value.selectedFilter
        if ((tab == SearchFilterTab.MOVIES || tab == SearchFilterTab.SERIES) &&
            _uiState.value.query.trim().length < MIN_TMDB_QUERY_LEN
        ) {
            loadBrowseCatalogForTab(tab)
        }
    }

    fun resetVodFilter() {
        applyVodFilter(VodFilterState())
    }

    fun applyLiveFilter(filter: LiveTvFilterState) {
        liveFilterFlow.value = filter
        _uiState.update { it.copy(liveFilter = filter) }
    }

    fun resetLiveFilter() {
        applyLiveFilter(LiveTvFilterState())
    }

    fun refreshTorrents() {
        val token = cachedRdToken
        if (token.isNotEmpty()) {
            loadTorrents(token)
        }
    }

    fun playTorrent(torrent: RdTorrentItemUi) {
        val token = cachedRdToken
        val link = torrent.primaryLink
        if (token.isEmpty() || link.isNullOrBlank()) return
        if (_uiState.value.actionTorrentId != null) return

        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    actionTorrentId = torrent.id,
                    torrentActionError = null,
                )
            }
            try {
                val unrestricted = realDebridApiClient.unrestrictLink(token = token, link = link)
                val streamUrl = unrestricted.download.trim()
                if (streamUrl.isEmpty()) {
                    _uiState.update {
                        it.copy(
                            actionTorrentId = null,
                            torrentActionError = "Real-Debrid returned an empty playback link.",
                        )
                    }
                } else {
                    _uiState.update {
                        it.copy(
                            actionTorrentId = null,
                            pendingPlaybackRequest = PlaybackRequest.VodStream(
                                mediaKey = "rd:${torrent.id}",
                                title = unrestricted.filename.ifBlank { torrent.filename },
                                streamUrl = streamUrl,
                                resumePositionMs = 0L,
                            ),
                        )
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                _uiState.update {
                    it.copy(
                        actionTorrentId = null,
                        torrentActionError = SafeNetworkError.summarize(t),
                    )
                }
            }
        }
    }

    fun deleteTorrent(torrentId: String) {
        val token = cachedRdToken
        if (token.isEmpty() || _uiState.value.actionTorrentId != null) return

        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    actionTorrentId = torrentId,
                    torrentActionError = null,
                )
            }
            try {
                realDebridApiClient.deleteTorrent(token = token, torrentId = torrentId)
                _uiState.update { current ->
                    val remaining = current.allTorrents.filterNot { it.id == torrentId }
                    current.copy(
                        actionTorrentId = null,
                        allTorrents = remaining,
                        filteredTorrents = filterTorrentsList(remaining, current.query),
                    )
                }
                runCatching {
                    val active = realDebridApiClient.getActiveCount(token = token, bypassCache = true)
                    _uiState.update {
                        it.copy(
                            activeTorrentsNb = active.nb,
                            activeTorrentsLimit = active.limit,
                        )
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                _uiState.update {
                    it.copy(
                        actionTorrentId = null,
                        torrentActionError = SafeNetworkError.summarize(t),
                    )
                }
            }
        }
    }

    fun consumePlaybackRequest() {
        _uiState.update { it.copy(pendingPlaybackRequest = null) }
    }

    private fun loadBrowseCatalogForTab(tab: SearchFilterTab) {
        val isSeries = tab == SearchFilterTab.SERIES
        val filter = vodFilterFlow.value
        val source = filter.catalogSource
        if (source is VodCatalogSource.StremioCatalog && addonRepository != null) {
            vodBrowseJob?.cancel()
            vodBrowseJob = viewModelScope.launch {
                _uiState.update { it.copy(isBrowsingVod = true, vodSearchError = null) }
                try {
                    val metas = addonRepository.fetchCatalogItems(
                        option = source.option,
                        genre = filter.effectiveGenres.firstOrNull(),
                    )
                    val items = metas.take(MAX_BROWSE_RESULTS).map { meta ->
                        meta.toVodPosterItem(
                            forcedMediaType = if (isSeries) "tv" else "movie",
                            addonId = source.option.addonId,
                        )
                    }
                    _uiState.update { current ->
                        if (isSeries) {
                            current.copy(isBrowsingVod = false, browseSeries = items)
                        } else {
                            current.copy(isBrowsingVod = false, browseMovies = items)
                        }
                    }
                } catch (ce: CancellationException) {
                    throw ce
                } catch (t: Throwable) {
                    _uiState.update {
                        it.copy(
                            isBrowsingVod = false,
                            vodSearchError = SafeNetworkError.summarize(t),
                        )
                    }
                }
            }
            return
        }

        val key = cachedTmdbKey
        if (key.isEmpty()) return
        vodBrowseJob?.cancel()
        vodBrowseJob = viewModelScope.launch {
            _uiState.update { it.copy(isBrowsingVod = true, vodSearchError = null) }
            try {
                val genreIds = filter.selectedGenreIds(isSeries = isSeries)
                val discoverQuery = filter.seasonalCollection.toDiscoverQuery(
                    isSeries = isSeries,
                    sortBy = if (isSeries) filter.sort.tvDiscoverSort else filter.sort.movieDiscoverSort,
                    userGenreIds = genreIds,
                    userMinRating = filter.minRating,
                    page = 1,
                    nowDateProvider = LocalDate::now,
                )
                val useDiscover = filter.seasonalCollection != SeasonalCollection.NONE ||
                    genreIds.isNotEmpty() ||
                    filter.sort == VodSortOption.NEWEST ||
                    filter.sort == VodSortOption.MOST_VOTED
                val response = if (isSeries) {
                    if (useDiscover) {
                        tmdbApiClient.discoverTv(
                            apiKeyOrToken = key,
                            query = discoverQuery,
                        )
                    } else {
                        when (filter.sort) {
                            VodSortOption.TRENDING -> tmdbApiClient.getTrendingTv(key, page = 1)
                            VodSortOption.POPULAR -> tmdbApiClient.getPopularTv(key, page = 1)
                            VodSortOption.TOP_RATED -> tmdbApiClient.getTopRatedTv(key, page = 1)
                            VodSortOption.NEWEST,
                            VodSortOption.MOST_VOTED,
                            -> tmdbApiClient.discoverTv(key, sortBy = filter.sort.tvDiscoverSort, page = 1)
                        }
                    }
                } else {
                    if (useDiscover) {
                        tmdbApiClient.discoverMovies(
                            apiKeyOrToken = key,
                            query = discoverQuery,
                        )
                    } else {
                        when (filter.sort) {
                            VodSortOption.TRENDING -> tmdbApiClient.getTrendingMovies(key, page = 1)
                            VodSortOption.POPULAR -> tmdbApiClient.getPopularMovies(key, page = 1)
                            VodSortOption.TOP_RATED -> tmdbApiClient.getTopRatedMovies(key, page = 1)
                            VodSortOption.NEWEST,
                            VodSortOption.MOST_VOTED,
                            -> tmdbApiClient.discoverMovies(key, sortBy = filter.sort.movieDiscoverSort, page = 1)
                        }
                    }
                }
                val items = response.results
                    .take(MAX_BROWSE_RESULTS)
                    .map { it.toVodPosterItem(forcedMediaType = if (isSeries) "tv" else "movie") }
                _uiState.update { current ->
                    val nextMovies = if (isSeries) current.browseMovies else items
                    val nextSeries = if (isSeries) items else current.browseSeries
                    val chips = current.trendingSearchChips.ifEmpty {
                        deriveTrendingSearchChips((nextSeries + nextMovies).map { it.title })
                    }
                    if (isSeries) {
                        current.copy(isBrowsingVod = false, browseSeries = items, trendingSearchChips = chips)
                    } else {
                        current.copy(isBrowsingVod = false, browseMovies = items, trendingSearchChips = chips)
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                _uiState.update {
                    it.copy(
                        isBrowsingVod = false,
                        vodSearchError = SafeNetworkError.summarize(t),
                    )
                }
            }
        }
    }

    private fun refreshTrendingChipsFromCache() {
        val store = warmTabStateStore ?: return
        val seriesTitles = store.getVodHub(VodCatalogKind.SERIES)?.shelves
            ?.firstOrNull { it.items.isNotEmpty() }?.items?.map { it.title }.orEmpty()
        val movieTitles = store.getVodHub(VodCatalogKind.MOVIES)?.shelves
            ?.firstOrNull { it.items.isNotEmpty() }?.items?.map { it.title }.orEmpty()
        val homeTitles = store.getHomeCatalog()?.items?.map { it.title }.orEmpty()
        val chips = deriveTrendingSearchChips(seriesTitles + movieTitles + homeTitles)
        if (chips.isNotEmpty()) {
            _uiState.update { it.copy(trendingSearchChips = chips) }
        }
    }

    private fun loadTrendingChipsIfNeeded(apiKey: String) {
        refreshTrendingChipsFromCache()
        if (_uiState.value.trendingSearchChips.isNotEmpty()) return
        if (trendingChipsJob?.isActive == true) return
        trendingChipsJob = viewModelScope.launch {
            try {
                val (tvTitles, movieTitles) = supervisorScope {
                    val tvDeferred = async { runCatching { tmdbApiClient.getTrendingTv(apiKey, page = 1) }.getOrNull() }
                    val movieDeferred = async { runCatching { tmdbApiClient.getTrendingMovies(apiKey, page = 1) }.getOrNull() }
                    val tv = tvDeferred.await()?.results?.map { it.displayTitle }.orEmpty()
                    val mv = movieDeferred.await()?.results?.map { it.displayTitle }.orEmpty()
                    tv to mv
                }
                val chips = deriveTrendingSearchChips(tvTitles.take(4) + movieTitles.take(4))
                if (chips.isNotEmpty()) {
                    _uiState.update { current ->
                        if (current.trendingSearchChips.isEmpty()) current.copy(trendingSearchChips = chips) else current
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Throwable) {
                // Offline fallback: leave chips empty quietly
            }
        }
    }

    private fun runTmdbSearch(cleanQuery: String) {
        tmdbSearchJob?.cancel()
        val key = cachedTmdbKey
        if (key.isEmpty() || cleanQuery.length < MIN_TMDB_QUERY_LEN) {
            _uiState.update {
                it.copy(
                    isSearchingVod = false,
                    vodSearchError = null,
                    vodMatches = emptyList(),
                )
            }
            return
        }

        tmdbSearchJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isSearchingVod = true,
                    vodSearchError = null,
                )
            }
            try {
                val response = tmdbApiClient.searchMulti(apiKeyOrToken = key, query = cleanQuery, page = 1)
                val items = response.results
                    .filter { dto ->
                        val type = dto.mediaType?.lowercase()
                        type == "movie" || type == "tv"
                    }
                    .take(MAX_VOD_RESULTS)
                    .map { it.toVodPosterItem() }
                _uiState.update {
                    it.copy(
                        isSearchingVod = false,
                        vodSearchError = null,
                        vodMatches = items,
                    )
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                _uiState.update {
                    it.copy(
                        isSearchingVod = false,
                        vodSearchError = SafeNetworkError.summarize(t),
                    )
                }
            }
        }
    }

    private fun loadTorrents(token: String) {
        torrentLoadJob?.cancel()
        torrentLoadJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isLoadingTorrents = true,
                    torrentsError = null,
                )
            }
            try {
                val (torrents, activeCount) = supervisorScope {
                    val listDeferred = async {
                        realDebridApiClient.getTorrents(token = token, limit = 50, bypassCache = true)
                    }
                    val activeDeferred = async {
                        runCatching {
                            realDebridApiClient.getActiveCount(token = token, bypassCache = true)
                        }.getOrNull()
                    }
                    listDeferred.await() to activeDeferred.await()
                }
                val mapped = torrents.map { it.toTorrentUi() }
                _uiState.update { current ->
                    current.copy(
                        isLoadingTorrents = false,
                        torrentsError = null,
                        allTorrents = mapped,
                        filteredTorrents = filterTorrentsList(mapped, current.query),
                        activeTorrentsNb = activeCount?.nb ?: current.activeTorrentsNb,
                        activeTorrentsLimit = activeCount?.limit ?: current.activeTorrentsLimit,
                    )
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                _uiState.update {
                    it.copy(
                        isLoadingTorrents = false,
                        torrentsError = SafeNetworkError.summarize(t),
                    )
                }
            }
        }
    }

    private fun RealDebridTorrentSummaryDto.toTorrentUi(): RdTorrentItemUi =
        RdTorrentItemUi(
            id = id,
            filename = filename.ifBlank { "Torrent $id" },
            sizeLabel = formatFileSizeBytes(bytes).ifEmpty { "Unknown size" },
            status = status.ifBlank { "unknown" },
            progressPercent = progress.toInt().coerceIn(0, 100),
            primaryLink = links.firstOrNull(),
        )

    private fun filterTorrentsList(
        source: List<RdTorrentItemUi>,
        rawQuery: String,
    ): List<RdTorrentItemUi> {
        val clean = rawQuery.trim()
        if (clean.isEmpty()) return source
        return source.filter { torrent ->
            torrent.filename.contains(clean, ignoreCase = true) ||
                torrent.status.contains(clean, ignoreCase = true)
        }
    }

    fun filterVodItemsForDisplay(
        items: List<VodPosterItem>,
        mediaTypeFilter: String?,
    ): List<VodPosterItem> {
        val filter = vodFilterFlow.value
        val selectedGenre = filter.effectiveGenres.firstOrNull()
        val filtered = items.filter { item ->
            val typeOk = mediaTypeFilter == null || item.mediaType == mediaTypeFilter
            val genreOk = selectedGenre == null || item.genreNames.any { it.equals(selectedGenre, ignoreCase = true) }
            typeOk && genreOk
        }
        return when (filter.sort) {
            VodSortOption.TOP_RATED -> filtered.sortedByDescending { it.rawRating ?: 0.0 }
            VodSortOption.NEWEST -> filtered.sortedByDescending { it.yearLabel?.toIntOrNull() ?: 0 }
            else -> filtered
        }
    }

    companion object {
        private const val DEFAULT_DEBOUNCE_MILLIS = 350L
        private const val MIN_TMDB_QUERY_LEN = 2
        private const val MAX_CHANNEL_RESULTS = 12
        private const val MAX_LIVE_TAB_RESULTS = 40
        private const val MAX_VOD_RESULTS = 25
        private const val MAX_BROWSE_RESULTS = 25
        val defaultGenreLabels: List<String> = TmdbGenreCatalog.browseGenres.map { it.label }
    }
}
