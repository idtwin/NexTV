package com.nextv.data.cache

import com.nextv.data.addons.StremioCatalogOption
import com.nextv.feature.epg.EpgUiState
import com.nextv.feature.favorites.FavoritesUiState
import com.nextv.feature.home.HomeBecauseYouWatchedRow
import com.nextv.feature.home.HomeOnDemandItem
import com.nextv.feature.home.HomeUiState
import com.nextv.feature.livetv.LiveTvPersistedBrowseState
import com.nextv.feature.livetv.LiveTvUiState
import com.nextv.feature.vod.VodCatalogKind
import com.nextv.feature.vod.VodFilterState
import com.nextv.feature.vod.VodPosterItem
import com.nextv.feature.vod.VodShelfState
import com.nextv.feature.vod.VodSubcategory
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

data class WarmHomeCatalog(
    val configFingerprint: String,
    val items: List<HomeOnDemandItem>,
    val topMovieBackdropUrl: String?,
    val topMovieOverview: String?,
    val cachedAtEpochMs: Long,
    val spotlightItems: List<HomeOnDemandItem> = emptyList(),
    val topTenItems: List<HomeOnDemandItem> = emptyList(),
    val becauseYouWatchedRows: List<HomeBecauseYouWatchedRow> = emptyList(),
    val clearLogosByKey: Map<String, String> = emptyMap(),
)

data class WarmVodPageEntry(
    val items: List<VodPosterItem>,
    val totalResults: Int,
    val currentPage: Int,
    val totalPages: Int,
    val supportsPaging: Boolean,
    val fetchedAtEpochMs: Long,
)

data class WarmVodHubState(
    val configFingerprint: String,
    val kind: VodCatalogKind,
    val hasTmdbKey: Boolean,
    val stremioCatalogs: List<StremioCatalogOption> = emptyList(),
    val filterState: VodFilterState = VodFilterState(),
    val searchQuery: String = "",
    val items: List<VodPosterItem> = emptyList(),
    val totalResults: Int? = null,
    val currentPage: Int = 1,
    val totalPages: Int = 1,
    val canLoadMore: Boolean = false,
    val shelves: List<VodShelfState> = emptyList(),
    val shelfFetchedAtMs: Map<VodSubcategory, Long> = emptyMap(),
    val activeShelfSubcategory: VodSubcategory? = null,
    val seeAllSubcategory: VodSubcategory? = null,
    val lastFocusedMediaKey: String? = null,
    val lastFocusedTmdbId: Long? = null,
    val focusedClearLogoUrl: String? = null,
    val focusedClearLogoMediaKey: String? = null,
    val clearLogoCache: Map<String, String?> = emptyMap(),
    val pageCache: Map<String, WarmVodPageEntry> = emptyMap(),
)

/**
 * App-scoped in-memory holder preserving hydrated tab state across Navigation tab hops
 * so revisiting Home, Movies, Series, Live TV, TV Guide, or Watchlist renders populated
 * content on frame 1 with zero blank flash or blocking spinner.
 */
@Singleton
class WarmTabStateStore @Inject constructor() {

    private val lock = Any()

    @Volatile
    private var lastKnownFingerprint: String? = null

    @Volatile
    private var homeCatalog: WarmHomeCatalog? = null

    @Volatile
    private var homeUiState: Pair<String, HomeUiState>? = null

    private val continueWatchingArtwork = ConcurrentHashMap<String, Pair<String?, String?>>()
    private val vodHubStates = ConcurrentHashMap<VodCatalogKind, WarmVodHubState>()

    @Volatile
    private var liveTvUiState: LiveTvUiState? = null

    private val _liveTvBrowseState = MutableStateFlow(LiveTvPersistedBrowseState())
    val liveTvBrowseStateFlow: StateFlow<LiveTvPersistedBrowseState> = _liveTvBrowseState.asStateFlow()

    @Volatile
    private var epgUiState: EpgUiState? = null

    @Volatile
    private var favoritesUiState: FavoritesUiState? = null

    fun currentFingerprint(): String? = lastKnownFingerprint

    fun invalidateIfFingerprintChanged(newFingerprint: String) {
        if (newFingerprint.isBlank()) return
        synchronized(lock) {
            val previous = lastKnownFingerprint
            if (previous == newFingerprint) return
            lastKnownFingerprint = newFingerprint
            if (homeCatalog?.configFingerprint != newFingerprint) {
                homeCatalog = null
            }
            if (homeUiState?.first != newFingerprint) {
                homeUiState = null
            }
            vodHubStates.entries.removeIf { it.value.configFingerprint != newFingerprint }
        }
    }

    fun getHomeCatalog(expectedFingerprint: String? = null): WarmHomeCatalog? {
        val snap = homeCatalog ?: return null
        if (expectedFingerprint != null && snap.configFingerprint != expectedFingerprint) {
            return null
        }
        return snap
    }

    fun saveHomeCatalog(catalog: WarmHomeCatalog) {
        synchronized(lock) {
            lastKnownFingerprint = catalog.configFingerprint
            homeCatalog = catalog
        }
    }

    fun getHomeUiState(expectedFingerprint: String? = null): HomeUiState? {
        val pair = homeUiState ?: return null
        if (expectedFingerprint != null && pair.first != expectedFingerprint) {
            return null
        }
        return pair.second
    }

    fun saveHomeUiState(configFingerprint: String, state: HomeUiState) {
        if (configFingerprint.isBlank()) return
        val sanitized = state.copy(
            isTmdbLoading = false,
            smartPlayCurtain = null,
            pendingPlaybackRequest = null,
            pendingDetailFallback = null,
            pendingPickerDetail = null,
        )
        synchronized(lock) {
            if (lastKnownFingerprint == null || lastKnownFingerprint == configFingerprint) {
                lastKnownFingerprint = configFingerprint
                homeUiState = configFingerprint to sanitized
            }
        }
    }

    fun getContinueWatchingArtwork(): Map<String, Pair<String?, String?>> =
        HashMap(continueWatchingArtwork)

    fun putContinueWatchingArtwork(updates: Map<String, Pair<String?, String?>>) {
        continueWatchingArtwork.putAll(updates)
    }

    fun getVodHub(kind: VodCatalogKind, expectedFingerprint: String? = null): WarmVodHubState? {
        val state = vodHubStates[kind] ?: return null
        if (expectedFingerprint != null && state.configFingerprint != expectedFingerprint) {
            return null
        }
        return state
    }

    fun saveVodHub(state: WarmVodHubState) {
        if (state.configFingerprint.isBlank()) return
        synchronized(lock) {
            lastKnownFingerprint = state.configFingerprint
            vodHubStates[state.kind] = state
        }
    }

    /**
     * Lock-free O(1) focus update for VOD shelves so D-pad poster stepping never copies
     * `pageCache`, `clearLogoCache`, or contends on the store write lock.
     */
    fun updateVodHubFocus(
        kind: VodCatalogKind,
        activeShelfSubcategory: VodSubcategory? = null,
        lastFocusedMediaKey: String?,
        lastFocusedTmdbId: Long?,
        updatedShelves: List<VodShelfState>? = null,
    ) {
        vodHubStates.computeIfPresent(kind) { _, existing ->
            existing.copy(
                activeShelfSubcategory = activeShelfSubcategory ?: existing.activeShelfSubcategory,
                lastFocusedMediaKey = lastFocusedMediaKey,
                lastFocusedTmdbId = lastFocusedTmdbId,
                shelves = updatedShelves ?: existing.shelves,
            )
        }
    }

    fun clearVodHub(kind: VodCatalogKind) {
        vodHubStates.remove(kind)
    }

    fun getLiveTvUiState(): LiveTvUiState? = liveTvUiState

    fun saveLiveTvUiState(state: LiveTvUiState) {
        liveTvUiState = state
    }

    fun getLiveTvBrowseState(): LiveTvPersistedBrowseState = _liveTvBrowseState.value

    fun saveLiveTvBrowseState(state: LiveTvPersistedBrowseState) {
        _liveTvBrowseState.value = state
    }

    /**
     * Updates persisted Live TV focus memory when a channel is hidden (e.g. from the player error
     * overlay) so returning to Live TV lands cleanly on [nextChannelId] rather than a removed row.
     */
    fun updateLiveTvFocusAfterChannelHidden(
        hiddenChannelId: Long,
        nextChannelId: Long?,
    ) {
        _liveTvBrowseState.update { current ->
            val cleanedPositions = current.categoryPositions.mapValues { (_, pos) ->
                if (pos.lastFocusedChannelId == hiddenChannelId) {
                    pos.copy(lastFocusedChannelId = nextChannelId)
                } else {
                    pos
                }
            }
            val updatedLast = if (current.lastFocusedChannelId == hiddenChannelId) {
                nextChannelId
            } else {
                current.lastFocusedChannelId
            }
            current.copy(
                lastFocusedChannelId = updatedLast,
                categoryPositions = cleanedPositions,
            )
        }
    }

    fun getEpgUiState(): EpgUiState? = epgUiState

    fun saveEpgUiState(state: EpgUiState) {
        epgUiState = state.copy(futureNotice = null)
    }

    fun getFavoritesUiState(): FavoritesUiState? = favoritesUiState

    fun saveFavoritesUiState(state: FavoritesUiState) {
        favoritesUiState = state.copy(
            smartPlayCurtain = null,
            pendingPlaybackRequest = null,
            pendingDetailFallback = null,
        )
    }
}
