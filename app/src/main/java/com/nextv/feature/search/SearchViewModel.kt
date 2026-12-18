package com.nextv.feature.search

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nextv.core.crypto.VaultRepository
import com.nextv.core.network.SafeNetworkError
import com.nextv.data.db.dao.ChannelDao
import com.nextv.data.db.entity.ChannelEntity
import com.nextv.data.debrid.RealDebridApiClient
import com.nextv.data.debrid.RealDebridTorrentSummaryDto
import com.nextv.data.metadata.TmdbApiClient
import com.nextv.feature.vod.VodPosterItem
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
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.supervisorScope
import javax.inject.Inject

enum class SearchFilterTab(val label: String) {
    ALL("All"),
    LIVE_TV("Live TV"),
    VOD("Movies & Series"),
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
    val vodMatches: List<VodPosterItem> = emptyList(),
    val isSearchingVod: Boolean = false,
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
) : ViewModel() {

    @Inject
    constructor(
        channelDao: ChannelDao,
        tmdbApiClient: TmdbApiClient,
        realDebridApiClient: RealDebridApiClient,
        vaultRepository: VaultRepository,
    ) : this(
        channelDao = channelDao,
        tmdbApiClient = tmdbApiClient,
        realDebridApiClient = realDebridApiClient,
        vaultRepository = vaultRepository,
        debounceMillis = DEFAULT_DEBOUNCE_MILLIS,
    )

    private val _uiState = MutableStateFlow(SearchUiState())
    val uiState: StateFlow<SearchUiState> = _uiState.asStateFlow()

    private val queryFlow = MutableStateFlow("")
    private var cachedTmdbKey: String = ""
    private var cachedRdToken: String = ""
    private var tmdbSearchJob: Job? = null
    private var torrentLoadJob: Job? = null

    init {
        viewModelScope.launch {
            vaultRepository.secrets.collect { secrets ->
                val nextTmdb = secrets.tmdbApiKey.trim()
                val nextRd = secrets.realDebridToken.trim()
                val rdChanged = nextRd != cachedRdToken
                cachedTmdbKey = nextTmdb
                cachedRdToken = nextRd

                _uiState.update {
                    it.copy(
                        hasTmdbKey = nextTmdb.isNotEmpty(),
                        hasRealDebridToken = nextRd.isNotEmpty(),
                    )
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

        viewModelScope.launch {
            val debouncedQuery = if (debounceMillis > 0L) {
                queryFlow.debounce(debounceMillis)
            } else {
                queryFlow
            }
            debouncedQuery
                .map { it.trim() }
                .distinctUntilChanged()
                .flatMapLatest { cleanQuery ->
                    if (cleanQuery.isEmpty()) {
                        flowOf(emptyList())
                    } else {
                        channelDao.searchByName(cleanQuery)
                    }
                }
                .collect { channels ->
                    _uiState.update { it.copy(channelMatches = channels.take(MAX_CHANNEL_RESULTS)) }
                }
        }

        viewModelScope.launch {
            val debouncedQuery = if (debounceMillis > 0L) {
                queryFlow.debounce(debounceMillis)
            } else {
                queryFlow
            }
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

    companion object {
        private const val DEFAULT_DEBOUNCE_MILLIS = 350L
        private const val MIN_TMDB_QUERY_LEN = 2
        private const val MAX_CHANNEL_RESULTS = 12
        private const val MAX_VOD_RESULTS = 15
    }
}
