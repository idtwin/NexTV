package com.nextv.feature.vod

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nextv.core.crypto.VaultRepository
import com.nextv.core.network.SafeNetworkError
import com.nextv.data.metadata.TmdbApiClient
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class VodBrowseUiState(
    val kind: VodCatalogKind = VodCatalogKind.MOVIES,
    val selectedFilter: VodCatalogFilter = VodCatalogFilter.TRENDING,
    val hasTmdbKey: Boolean = false,
    val isLoading: Boolean = false,
    val errorMessage: String? = null,
    val items: List<VodPosterItem> = emptyList(),
    val lastFocusedTmdbId: Long? = null,
)

@HiltViewModel
class VodBrowseViewModel @Inject constructor(
    private val tmdbApiClient: TmdbApiClient,
    private val vaultRepository: VaultRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(VodBrowseUiState())
    val uiState: StateFlow<VodBrowseUiState> = _uiState.asStateFlow()

    private val pageCache = mutableMapOf<VodCatalogFilter, List<VodPosterItem>>()
    private var initializedKind: VodCatalogKind? = null
    private var observeJob: Job? = null
    private var fetchJob: Job? = null
    private var cachedApiKey: String = ""

    fun initialize(kind: VodCatalogKind) {
        if (initializedKind == kind) return
        initializedKind = kind
        pageCache.clear()
        _uiState.update {
            VodBrowseUiState(kind = kind)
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
                        _uiState.update {
                            it.copy(
                                hasTmdbKey = false,
                                isLoading = false,
                                errorMessage = null,
                                items = emptyList(),
                            )
                        }
                    } else {
                        _uiState.update { it.copy(hasTmdbKey = true) }
                        loadFilter(
                            kind = kind,
                            filter = _uiState.value.selectedFilter,
                            apiKey = key,
                        )
                    }
                }
        }
    }

    fun selectFilter(filter: VodCatalogFilter) {
        val state = _uiState.value
        if (state.selectedFilter == filter && state.items.isNotEmpty()) return
        _uiState.update {
            it.copy(
                selectedFilter = filter,
                errorMessage = null,
                lastFocusedTmdbId = null,
            )
        }
        val key = cachedApiKey
        if (key.isNotEmpty()) {
            loadFilter(kind = state.kind, filter = filter, apiKey = key)
        }
    }

    fun retry() {
        val state = _uiState.value
        val key = cachedApiKey
        if (key.isNotEmpty()) {
            pageCache.remove(state.selectedFilter)
            loadFilter(kind = state.kind, filter = state.selectedFilter, apiKey = key)
        }
    }

    fun rememberFocusedItem(tmdbId: Long) {
        _uiState.update { current ->
            if (current.lastFocusedTmdbId == tmdbId) current else current.copy(lastFocusedTmdbId = tmdbId)
        }
    }

    private fun loadFilter(
        kind: VodCatalogKind,
        filter: VodCatalogFilter,
        apiKey: String,
    ) {
        val cached = pageCache[filter]
        if (cached != null) {
            _uiState.update {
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
            _uiState.update {
                it.copy(
                    hasTmdbKey = true,
                    isLoading = true,
                    errorMessage = null,
                )
            }
            try {
                val response = when (kind) {
                    VodCatalogKind.MOVIES -> when (filter) {
                        VodCatalogFilter.TRENDING -> tmdbApiClient.getTrendingMovies(apiKey, page = 1)
                        VodCatalogFilter.POPULAR -> tmdbApiClient.getPopularMovies(apiKey, page = 1)
                    }

                    VodCatalogKind.SERIES -> when (filter) {
                        VodCatalogFilter.TRENDING -> tmdbApiClient.getTrendingTv(apiKey, page = 1)
                        VodCatalogFilter.POPULAR -> tmdbApiClient.getPopularTv(apiKey, page = 1)
                    }
                }
                val mapped = response.results.map { dto ->
                    dto.toVodPosterItem(forcedMediaType = kind.mediaType)
                }
                pageCache[filter] = mapped
                _uiState.update { current ->
                    if (current.selectedFilter == filter && cachedApiKey == apiKey) {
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
                _uiState.update { current ->
                    if (current.selectedFilter == filter) {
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
}
