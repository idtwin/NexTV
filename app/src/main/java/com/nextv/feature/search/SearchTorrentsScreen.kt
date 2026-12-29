package com.nextv.feature.search

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudQueue
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.LiveTv
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Glow
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.nextv.data.db.entity.ChannelEntity
import com.nextv.data.metadata.SeasonalCollection
import com.nextv.data.metadata.WatchTrackingKeys
import com.nextv.feature.livetv.LiveTvSortOption
import com.nextv.feature.livetv.LiveTvUiState
import com.nextv.feature.vod.VodCatalogSource
import com.nextv.feature.vod.VodGridPosterCard
import com.nextv.feature.vod.VodPosterItem
import com.nextv.feature.vod.VodSortOption
import com.nextv.feature.vod.shouldShowTrendingSearchChips
import com.nextv.player.PlaybackRequest
import com.nextv.ui.components.EditorialUnderlineTabs
import com.nextv.ui.components.HairlineFilterItem
import com.nextv.ui.components.HairlineFilterStrip
import com.nextv.ui.components.MinimalFilterMenuDialog
import com.nextv.ui.components.MinimalFilterMenuOption
import com.nextv.ui.components.MinimalUnderlineSearchBar
import com.nextv.ui.components.NexTVAsyncImage
import com.nextv.ui.components.ObsidianConfirmDialog
import com.nextv.ui.theme.CinematicGlass
import com.nextv.ui.theme.NexTVAmber
import com.nextv.ui.theme.NexTVBackground
import com.nextv.ui.theme.NexTVBorder
import com.nextv.ui.theme.NexTVConnectedGreen
import com.nextv.ui.theme.NexTVFocusRing
import com.nextv.ui.theme.NexTVLiveRed
import com.nextv.ui.theme.NexTVSurface
import com.nextv.ui.theme.NexTVSurfaceElevated
import com.nextv.ui.theme.NexTVTextPrimary
import com.nextv.ui.theme.NexTVTextSecondary
import com.nextv.ui.theme.appleTvFocusBloom

private const val SEARCH_GRID_COLUMNS = 5

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun SearchTorrentsScreen(
    contentFocusRequester: FocusRequester,
    railFocusRequester: FocusRequester,
    onOpenSettings: () -> Unit,
    onOpenVodDetail: (tmdbId: Long, mediaType: String) -> Unit,
    onLaunchPlayback: (PlaybackRequest) -> Unit,
    viewModel: SearchViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val listState = rememberLazyListState()
    val coroutineScope = rememberCoroutineScope()
    var torrentPendingDelete by remember { mutableStateOf<RdTorrentItemUi?>(null) }
    var activeFilterMenuId by remember { mutableStateOf<String?>(null) }
    var lastFilterMenuTriggerId by remember { mutableStateOf<String?>(null) }
    var wasFilterMenuOpen by remember { mutableStateOf(false) }
    var wasDeleteDialogOpen by remember { mutableStateOf(false) }

    val tabRequesters = remember { SearchFilterTab.entries.associateWith { FocusRequester() } }
    val activeTabRequester = tabRequesters.getValue(uiState.selectedFilter)
    val torrentRefreshRequester = remember { FocusRequester() }
    val torrentFirstRowRequester = remember { FocusRequester() }
    val torrentSetupRequester = remember { FocusRequester() }
    var isTorrentRefreshAttached by remember { mutableStateOf(false) }
    var isTorrentFirstRowAttached by remember { mutableStateOf(false) }
    var isTorrentSetupAttached by remember { mutableStateOf(false) }
    val filterItemRequesters = remember {
        mapOf(
            "collection" to FocusRequester(),
            "genre" to FocusRequester(),
            "catalog" to FocusRequester(),
            "sort" to FocusRequester(),
            "profile" to FocusRequester(),
            "category" to FocusRequester(),
            "liveSort" to FocusRequester(),
        )
    }

    LaunchedEffect(uiState.selectedFilter) {
        listState.scrollToItem(0)
    }

    LaunchedEffect(torrentPendingDelete) {
        val isOpen = torrentPendingDelete != null
        if (wasDeleteDialogOpen && !isOpen) {
            withFrameNanos { }
            val target = when {
                uiState.filteredTorrents.isNotEmpty() && isTorrentFirstRowAttached -> torrentFirstRowRequester
                uiState.hasRealDebridToken && isTorrentRefreshAttached -> torrentRefreshRequester
                else -> activeTabRequester
            }
            runCatching { target.requestFocus() }
        }
        wasDeleteDialogOpen = isOpen
    }

    LaunchedEffect(uiState.pendingPlaybackRequest) {
        val req = uiState.pendingPlaybackRequest ?: return@LaunchedEffect
        onLaunchPlayback(req)
        viewModel.consumePlaybackRequest()
    }

    LaunchedEffect(activeFilterMenuId) {
        val isOpen = activeFilterMenuId != null
        if (wasFilterMenuOpen && !isOpen) {
            withFrameNanos { }
            val fallback = when (uiState.selectedFilter) {
                SearchFilterTab.LIVE_TV -> filterItemRequesters.getValue("profile")
                else -> filterItemRequesters.getValue("collection")
            }
            val target = lastFilterMenuTriggerId?.let { filterItemRequesters[it] } ?: fallback
            runCatching { target.requestFocus() }
        }
        wasFilterMenuOpen = isOpen
    }

    val isSearchingVod = uiState.query.trim().length >= 2
    val movieItems = remember(uiState.vodMatches, uiState.browseMovies, uiState.vodFilter, isSearchingVod) {
        if (isSearchingVod) {
            viewModel.filterVodItemsForDisplay(uiState.vodMatches, mediaTypeFilter = "movie")
        } else {
            uiState.browseMovies
        }
    }
    val seriesItems = remember(uiState.vodMatches, uiState.browseSeries, uiState.vodFilter, isSearchingVod) {
        if (isSearchingVod) {
            viewModel.filterVodItemsForDisplay(uiState.vodMatches, mediaTypeFilter = "tv")
        } else {
            uiState.browseSeries
        }
    }

    val showVodFilterStrip = uiState.selectedFilter == SearchFilterTab.MOVIES || uiState.selectedFilter == SearchFilterTab.SERIES
    val showLiveFilterStrip = uiState.selectedFilter == SearchFilterTab.LIVE_TV
    val showTrendingChips = (uiState.selectedFilter == SearchFilterTab.ALL ||
        uiState.selectedFilter == SearchFilterTab.MOVIES ||
        uiState.selectedFilter == SearchFilterTab.SERIES) &&
        shouldShowTrendingSearchChips(uiState.query, uiState.trendingSearchChips)
    val trendingChipRequester = remember { FocusRequester() }
    val torrentsSectionDirectlyBelowTabs = uiState.selectedFilter == SearchFilterTab.TORRENTS ||
        (uiState.selectedFilter == SearchFilterTab.ALL && uiState.query.isBlank()) ||
        (
            uiState.selectedFilter == SearchFilterTab.ALL &&
                uiState.query.isNotBlank() &&
                uiState.channelMatches.isEmpty() &&
                (!isSearchingVod || uiState.vodMatches.isEmpty()) &&
                uiState.hasTmdbKey
            )
    val torrentsEntryRequester: FocusRequester? = when {
        uiState.filteredTorrents.isNotEmpty() && isTorrentFirstRowAttached -> torrentFirstRowRequester
        uiState.hasRealDebridToken && isTorrentRefreshAttached -> torrentRefreshRequester
        !uiState.hasRealDebridToken && isTorrentSetupAttached -> torrentSetupRequester
        else -> null
    }
    val tabsDownFocusRequester: FocusRequester? = when {
        showVodFilterStrip -> filterItemRequesters.getValue("collection")
        showLiveFilterStrip -> filterItemRequesters.getValue("profile")
        showTrendingChips -> trendingChipRequester
        torrentsSectionDirectlyBelowTabs -> torrentsEntryRequester
        else -> null
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(CinematicGlass.ObsidianGround)
            .focusProperties { canFocus = activeFilterMenuId == null && torrentPendingDelete == null }
            .padding(horizontal = 20.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        // 1. Borderless underline search bar
        MinimalUnderlineSearchBar(
            query = uiState.query,
            onQueryChange = viewModel::updateQuery,
            onClear = viewModel::clearQuery,
            placeholder = "Search movies, series, Live TV channels, or Real-Debrid torrents...",
            searchFocusRequester = contentFocusRequester,
            leftFocusRequester = railFocusRequester,
            downFocusRequester = activeTabRequester,
            height = 40.dp,
            modifier = Modifier.fillMaxWidth(),
        )

        // 2. Clean text-only underlined tabs
        EditorialUnderlineTabs(
            tabs = SearchFilterTab.entries,
            selectedTab = uiState.selectedFilter,
            labelProvider = { it.label },
            onSelect = viewModel::selectFilter,
            tabRequesters = tabRequesters,
            leftFocusRequester = railFocusRequester,
            upFocusRequester = contentFocusRequester,
            downFocusRequester = tabsDownFocusRequester,
            modifier = Modifier.onFocusChanged { focusState ->
                if (focusState.hasFocus && torrentsSectionDirectlyBelowTabs && listState.firstVisibleItemIndex > 0) {
                    coroutineScope.launch { listState.scrollToItem(0) }
                }
            },
        )

        // 3. Contextual flat hairline filter strip
        if (showVodFilterStrip) {
            val activeGenreLabel = when {
                uiState.vodFilter.effectiveGenres.isEmpty() -> "Genre: All"
                else -> "Genre: ${uiState.vodFilter.effectiveGenres.first()}"
            }
            val vodStripItems = listOf(
                HairlineFilterItem(
                    id = "collection",
                    label = if (uiState.vodFilter.seasonalCollection == SeasonalCollection.NONE) {
                        "Collection: All"
                    } else {
                        uiState.vodFilter.seasonalCollection.label
                    },
                    isActive = uiState.vodFilter.seasonalCollection != SeasonalCollection.NONE,
                    onClick = {
                        lastFilterMenuTriggerId = "collection"
                        activeFilterMenuId = "collection"
                    },
                ),
                HairlineFilterItem(
                    id = "genre",
                    label = activeGenreLabel,
                    isActive = uiState.vodFilter.effectiveGenres.isNotEmpty(),
                    onClick = {
                        lastFilterMenuTriggerId = "genre"
                        activeFilterMenuId = "genre"
                    },
                ),
                HairlineFilterItem(
                    id = "catalog",
                    label = uiState.vodFilter.catalogSource.label,
                    isActive = uiState.vodFilter.catalogSource is VodCatalogSource.StremioCatalog,
                    onClick = {
                        lastFilterMenuTriggerId = "catalog"
                        activeFilterMenuId = "catalog"
                    },
                ),
                HairlineFilterItem(
                    id = "sort",
                    label = "Sort: ${uiState.vodFilter.sort.label}",
                    isActive = uiState.vodFilter.sort != VodSortOption.TRENDING,
                    onClick = {
                        lastFilterMenuTriggerId = "sort"
                        activeFilterMenuId = "sort"
                    },
                ),
            )
            HairlineFilterStrip(
                items = vodStripItems,
                itemRequesters = filterItemRequesters,
                leftFocusRequester = railFocusRequester,
                showReset = !uiState.vodFilter.isDefault,
                onReset = viewModel::resetVodFilter,
                upFocusRequester = activeTabRequester,
                height = 28.dp,
            )
        } else if (showLiveFilterStrip) {
            val activeProfileName = uiState.liveProfileOptions.firstOrNull { it.id == uiState.liveFilter.profileId }?.name ?: "All"
            val activeCategoryName = uiState.liveCategoryOptions.firstOrNull { it.id == uiState.liveFilter.categoryId }?.name ?: "All"
            val liveStripItems = listOf(
                HairlineFilterItem(
                    id = "profile",
                    label = "Profile: $activeProfileName",
                    isActive = uiState.liveFilter.profileId != null,
                    onClick = {
                        lastFilterMenuTriggerId = "profile"
                        activeFilterMenuId = "profile"
                    },
                ),
                HairlineFilterItem(
                    id = "category",
                    label = "Category: $activeCategoryName",
                    isActive = uiState.liveFilter.categoryId != LiveTvUiState.ALL_CATEGORY_ID,
                    onClick = {
                        lastFilterMenuTriggerId = "category"
                        activeFilterMenuId = "category"
                    },
                ),
                HairlineFilterItem(
                    id = "liveSort",
                    label = "Sort: ${uiState.liveFilter.sortOption.label}",
                    isActive = uiState.liveFilter.sortOption != LiveTvSortOption.CHANNEL_NUMBER,
                    onClick = {
                        lastFilterMenuTriggerId = "liveSort"
                        activeFilterMenuId = "liveSort"
                    },
                ),
            )
            HairlineFilterStrip(
                items = liveStripItems,
                itemRequesters = filterItemRequesters,
                leftFocusRequester = railFocusRequester,
                showReset = !uiState.liveFilter.isDefault,
                onReset = viewModel::resetLiveFilter,
                upFocusRequester = activeTabRequester,
                height = 28.dp,
            )
        }

        // 4. Main Results Area
        LazyColumn(
            state = listState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            when (uiState.selectedFilter) {
                SearchFilterTab.MOVIES -> {
                    if (showTrendingChips) {
                        item(key = "movies_trending_chips") {
                            TrendingSearchChipsRow(
                                label = "TRENDING SEARCHES",
                                chips = uiState.trendingSearchChips,
                                firstChipRequester = trendingChipRequester,
                                railFocusRequester = railFocusRequester,
                                upFocusRequester = filterItemRequesters.getValue("collection"),
                                onSelect = viewModel::updateQuery,
                            )
                        }
                    }
                    item(key = "movies_grid_header") {
                        SearchSectionHeader(
                            title = if (isSearchingVod) "MOVIE RESULTS" else "MOVIES",
                            accentColor = NexTVAmber,
                            trailingLabel = when {
                                uiState.isSearchingVod || uiState.isBrowsingVod -> "Loading..."
                                movieItems.isNotEmpty() -> "${movieItems.size} titles"
                                else -> null
                            },
                        )
                    }
                    when {
                        !uiState.hasTmdbKey && uiState.vodFilter.catalogSource is VodCatalogSource.TmdbDiscover -> {
                            item(key = "movies_no_tmdb") {
                                ClickableSetupBanner(
                                    title = "TMDB Key Required",
                                    subtitle = "Add your personal TMDB API key in Settings to browse and search movies.",
                                    actionLabel = "Open Settings",
                                    modifier = Modifier.focusProperties { left = railFocusRequester },
                                    onClick = onOpenSettings,
                                )
                            }
                        }
                        movieItems.isEmpty() && !uiState.isSearchingVod && !uiState.isBrowsingVod -> {
                            item(key = "movies_empty") {
                                SearchInfoBanner(text = uiState.vodSearchError ?: "No movies match your search or filters.")
                            }
                        }
                        else -> {
                            val rows = movieItems.chunked(SEARCH_GRID_COLUMNS)
                            itemsIndexed(rows, key = { idx, _ -> "movie_row_$idx" }) { _, rowItems ->
                                SearchPosterGridRow(
                                    rowItems = rowItems,
                                    uiState = uiState,
                                    railFocusRequester = railFocusRequester,
                                    onOpenVodDetail = onOpenVodDetail,
                                )
                            }
                        }
                    }
                }

                SearchFilterTab.SERIES -> {
                    if (showTrendingChips) {
                        item(key = "series_trending_chips") {
                            TrendingSearchChipsRow(
                                label = "TRENDING SEARCHES",
                                chips = uiState.trendingSearchChips,
                                firstChipRequester = trendingChipRequester,
                                railFocusRequester = railFocusRequester,
                                upFocusRequester = filterItemRequesters.getValue("collection"),
                                onSelect = viewModel::updateQuery,
                            )
                        }
                    }
                    item(key = "series_grid_header") {
                        SearchSectionHeader(
                            title = if (isSearchingVod) "SERIES RESULTS" else "SERIES",
                            accentColor = NexTVAmber,
                            trailingLabel = when {
                                uiState.isSearchingVod || uiState.isBrowsingVod -> "Loading..."
                                seriesItems.isNotEmpty() -> "${seriesItems.size} titles"
                                else -> null
                            },
                        )
                    }
                    when {
                        !uiState.hasTmdbKey && uiState.vodFilter.catalogSource is VodCatalogSource.TmdbDiscover -> {
                            item(key = "series_no_tmdb") {
                                ClickableSetupBanner(
                                    title = "TMDB Key Required",
                                    subtitle = "Add your personal TMDB API key in Settings to browse and search TV series.",
                                    actionLabel = "Open Settings",
                                    modifier = Modifier.focusProperties { left = railFocusRequester },
                                    onClick = onOpenSettings,
                                )
                            }
                        }
                        seriesItems.isEmpty() && !uiState.isSearchingVod && !uiState.isBrowsingVod -> {
                            item(key = "series_empty") {
                                SearchInfoBanner(text = uiState.vodSearchError ?: "No TV series match your search or filters.")
                            }
                        }
                        else -> {
                            val rows = seriesItems.chunked(SEARCH_GRID_COLUMNS)
                            itemsIndexed(rows, key = { idx, _ -> "series_row_$idx" }) { _, rowItems ->
                                SearchPosterGridRow(
                                    rowItems = rowItems,
                                    uiState = uiState,
                                    railFocusRequester = railFocusRequester,
                                    onOpenVodDetail = onOpenVodDetail,
                                )
                            }
                        }
                    }
                }

                SearchFilterTab.LIVE_TV -> {
                    item(key = "live_tab_header") {
                        SearchSectionHeader(
                            title = "LIVE TV CHANNELS",
                            accentColor = NexTVLiveRed,
                            trailingLabel = "${uiState.filteredLiveChannels.size} channels",
                        )
                    }
                    if (uiState.filteredLiveChannels.isEmpty()) {
                        item(key = "live_tab_empty") {
                            SearchInfoBanner(text = "No Live TV channels match your search or filters.")
                        }
                    } else {
                        val rows = uiState.filteredLiveChannels.chunked(3)
                        itemsIndexed(rows, key = { idx, _ -> "live_row_$idx" }) { _, rowChannels ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                rowChannels.forEachIndexed { colIdx, channel ->
                                    SearchLiveChannelCard(
                                        channel = channel,
                                        modifier = Modifier
                                            .weight(1f)
                                            .then(
                                                if (colIdx == 0) Modifier.focusProperties { left = railFocusRequester } else Modifier,
                                            ),
                                        onClick = {
                                            onLaunchPlayback(
                                                PlaybackRequest.LiveChannel(
                                                    channelId = channel.id,
                                                    streamUrl = channel.streamUrl,
                                                    channelName = channel.effectiveName,
                                                    logoUrl = channel.logoUrl,
                                                ),
                                            )
                                        },
                                    )
                                }
                                repeat((3 - rowChannels.size).coerceAtLeast(0)) {
                                    Spacer(modifier = Modifier.weight(1f))
                                }
                            }
                        }
                    }
                }

                SearchFilterTab.TORRENTS -> {
                    renderTorrentsSection(
                        uiState = uiState,
                        railFocusRequester = railFocusRequester,
                        refreshFocusRequester = torrentRefreshRequester,
                        firstRowFocusRequester = torrentFirstRowRequester,
                        setupFocusRequester = torrentSetupRequester,
                        upFromTopFocusRequester = activeTabRequester,
                        isFirstRowAttached = isTorrentFirstRowAttached,
                        isRefreshAttached = isTorrentRefreshAttached,
                        onRefreshAttachedChange = { isTorrentRefreshAttached = it },
                        onFirstRowAttachedChange = { isTorrentFirstRowAttached = it },
                        onSetupAttachedChange = { isTorrentSetupAttached = it },
                        onOpenSettings = onOpenSettings,
                        onRefresh = viewModel::refreshTorrents,
                        onPlay = viewModel::playTorrent,
                        onRequestDelete = { torrentPendingDelete = it },
                    )
                }

                SearchFilterTab.ALL -> {
                    if (uiState.query.isBlank()) {
                        if (showTrendingChips) {
                            item(key = "all_trending_chips") {
                                TrendingSearchChipsRow(
                                    label = "TRENDING SEARCHES",
                                    chips = uiState.trendingSearchChips,
                                    firstChipRequester = trendingChipRequester,
                                    railFocusRequester = railFocusRequester,
                                    upFocusRequester = activeTabRequester,
                                    onSelect = viewModel::updateQuery,
                                )
                            }
                        } else {
                            item(key = "all_empty_quiet_hint") {
                                Text(
                                    text = "Search Live TV channels, movies, or TV series above — or browse your Real-Debrid torrents below.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = Color(0xFF727782),
                                    modifier = Modifier.padding(vertical = 4.dp),
                                )
                            }
                        }
                    } else {
                        // Live TV horizontal strip
                        item(key = "all_live_section") {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                SearchSectionHeader(
                                    title = "LIVE TV CHANNELS",
                                    accentColor = NexTVLiveRed,
                                    trailingLabel = "${uiState.channelMatches.size} matches",
                                )
                                if (uiState.channelMatches.isEmpty()) {
                                    Text(
                                        text = "No Live TV channels match \"${uiState.query.trim()}\".",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = Color(0xFF727782),
                                    )
                                } else {
                                    LazyRow(
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                                    ) {
                                        itemsIndexed(
                                            items = uiState.channelMatches,
                                            key = { _, channel -> channel.id },
                                        ) { index, channel ->
                                            SearchLiveChannelCard(
                                                channel = channel,
                                                modifier = if (index == 0) Modifier.focusProperties { left = railFocusRequester } else Modifier,
                                                onClick = {
                                                    onLaunchPlayback(
                                                        PlaybackRequest.LiveChannel(
                                                            channelId = channel.id,
                                                            streamUrl = channel.streamUrl,
                                                            channelName = channel.effectiveName,
                                                            logoUrl = channel.logoUrl,
                                                        ),
                                                    )
                                                },
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        // 5-column TMDB Movies & Series poster grid
                        item(key = "all_vod_header") {
                            SearchSectionHeader(
                                title = "MOVIES & SERIES (TMDB)",
                                accentColor = NexTVAmber,
                                trailingLabel = when {
                                    uiState.isSearchingVod -> "Searching..."
                                    uiState.vodMatches.isNotEmpty() -> "${uiState.vodMatches.size} results"
                                    else -> null
                                },
                            )
                        }
                        when {
                            !uiState.hasTmdbKey -> {
                                item(key = "all_no_tmdb") {
                                    ClickableSetupBanner(
                                        title = "TMDB Search Unavailable",
                                        subtitle = "Add your personal TMDB API key in Settings to search movies and series.",
                                        actionLabel = "Open Settings",
                                        modifier = Modifier.focusProperties { left = railFocusRequester },
                                        onClick = onOpenSettings,
                                    )
                                }
                            }
                            !isSearchingVod -> {
                                item(key = "all_vod_hint") {
                                    Text(
                                        text = "Type at least 2 characters to search TMDB movies and TV series.",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = Color(0xFF727782),
                                    )
                                }
                            }
                            uiState.vodSearchError != null -> {
                                item(key = "all_vod_error") {
                                    SearchInfoBanner(text = uiState.vodSearchError.orEmpty(), isError = true)
                                }
                            }
                            uiState.vodMatches.isEmpty() && !uiState.isSearchingVod -> {
                                item(key = "all_vod_empty") {
                                    Text(
                                        text = "No TMDB movies or series found for \"${uiState.query.trim()}\".",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = Color(0xFF727782),
                                    )
                                }
                            }
                            else -> {
                                val rows = uiState.vodMatches.chunked(SEARCH_GRID_COLUMNS)
                                itemsIndexed(rows, key = { idx, _ -> "all_vod_row_$idx" }) { _, rowItems ->
                                    SearchPosterGridRow(
                                        rowItems = rowItems,
                                        uiState = uiState,
                                        railFocusRequester = railFocusRequester,
                                        onOpenVodDetail = onOpenVodDetail,
                                    )
                                }
                            }
                        }
                    }

                    renderTorrentsSection(
                        uiState = uiState,
                        railFocusRequester = railFocusRequester,
                        refreshFocusRequester = torrentRefreshRequester,
                        firstRowFocusRequester = torrentFirstRowRequester,
                        setupFocusRequester = torrentSetupRequester,
                        upFromTopFocusRequester = if (torrentsSectionDirectlyBelowTabs) activeTabRequester else null,
                        isFirstRowAttached = isTorrentFirstRowAttached,
                        isRefreshAttached = isTorrentRefreshAttached,
                        onRefreshAttachedChange = { isTorrentRefreshAttached = it },
                        onFirstRowAttachedChange = { isTorrentFirstRowAttached = it },
                        onSetupAttachedChange = { isTorrentSetupAttached = it },
                        onOpenSettings = onOpenSettings,
                        onRefresh = viewModel::refreshTorrents,
                        onPlay = viewModel::playTorrent,
                        onRequestDelete = { torrentPendingDelete = it },
                    )
                }
            }
        }
    }

    // Minimal filter menu dialogs (apply immediately)
    when (activeFilterMenuId) {
        "collection" -> {
            val options = remember {
                SeasonalCollection.entries.map { MinimalFilterMenuOption(value = it, label = it.label) }
            }
            MinimalFilterMenuDialog(
                title = "Collection",
                options = options,
                selectedValue = uiState.vodFilter.seasonalCollection,
                onSelect = { collection ->
                    viewModel.applyVodFilter(
                        uiState.vodFilter.copy(
                            seasonalCollection = collection,
                            catalogSource = if (collection != SeasonalCollection.NONE) {
                                VodCatalogSource.TmdbDiscover
                            } else {
                                uiState.vodFilter.catalogSource
                            },
                        ),
                    )
                },
                onDismiss = { activeFilterMenuId = null },
            )
        }
        "genre" -> {
            val options = remember(uiState.vodFilter.catalogSource) {
                val src = uiState.vodFilter.catalogSource
                val base = if (src is VodCatalogSource.StremioCatalog && src.option.genres.isNotEmpty()) {
                    src.option.genres
                } else {
                    SearchViewModel.defaultGenreLabels
                }
                listOf(MinimalFilterMenuOption(value = "All", label = "All Genres")) +
                    base.filterNot { it.equals("All", ignoreCase = true) }
                        .map { MinimalFilterMenuOption(value = it, label = it) }
            }
            MinimalFilterMenuDialog(
                title = "Genre",
                options = options,
                selectedValue = uiState.vodFilter.effectiveGenres.firstOrNull() ?: "All",
                onSelect = { genre ->
                    viewModel.applyVodFilter(
                        uiState.vodFilter.copy(
                            genreLabel = genre,
                            selectedGenres = if (genre == "All") emptySet() else setOf(genre),
                        ),
                    )
                },
                onDismiss = { activeFilterMenuId = null },
            )
        }
        "catalog" -> {
            val options = remember(uiState.stremioCatalogs, uiState.hasTmdbKey) {
                buildList {
                    if (uiState.hasTmdbKey) {
                        add(MinimalFilterMenuOption<VodCatalogSource>(value = VodCatalogSource.TmdbDiscover, label = "TMDB Discover"))
                    }
                    uiState.stremioCatalogs.forEach { cat ->
                        add(MinimalFilterMenuOption<VodCatalogSource>(value = VodCatalogSource.StremioCatalog(cat), label = cat.displayLabel))
                    }
                }
            }
            MinimalFilterMenuDialog(
                title = "Catalog Source",
                options = options,
                selectedValue = uiState.vodFilter.catalogSource,
                onSelect = { source ->
                    viewModel.applyVodFilter(
                        uiState.vodFilter.copy(
                            catalogSource = source,
                            seasonalCollection = if (source is VodCatalogSource.StremioCatalog) SeasonalCollection.NONE else uiState.vodFilter.seasonalCollection,
                            genreLabel = "All",
                            selectedGenres = emptySet(),
                        ),
                    )
                },
                onDismiss = { activeFilterMenuId = null },
            )
        }
        "sort" -> {
            val options = remember {
                VodSortOption.entries.map { MinimalFilterMenuOption(value = it, label = it.dropdownLabel) }
            }
            MinimalFilterMenuDialog(
                title = "Sort By",
                options = options,
                selectedValue = uiState.vodFilter.sort,
                onSelect = { sort -> viewModel.applyVodFilter(uiState.vodFilter.copy(sort = sort)) },
                onDismiss = { activeFilterMenuId = null },
            )
        }
        "profile" -> {
            val options = remember(uiState.liveProfileOptions) {
                uiState.liveProfileOptions.map { MinimalFilterMenuOption(value = it.id, label = it.name) }
            }
            MinimalFilterMenuDialog(
                title = "IPTV Profile",
                options = options,
                selectedValue = uiState.liveFilter.profileId,
                onSelect = { profileId ->
                    viewModel.applyLiveFilter(
                        uiState.liveFilter.copy(profileId = profileId, categoryId = LiveTvUiState.ALL_CATEGORY_ID),
                    )
                },
                onDismiss = { activeFilterMenuId = null },
            )
        }
        "category" -> {
            val options = remember(uiState.liveCategoryOptions) {
                uiState.liveCategoryOptions.map { MinimalFilterMenuOption(value = it.id, label = it.name, subtitle = "${it.channelCount} channels") }
            }
            MinimalFilterMenuDialog(
                title = "Category",
                options = options,
                selectedValue = uiState.liveFilter.categoryId,
                onSelect = { catId -> viewModel.applyLiveFilter(uiState.liveFilter.copy(categoryId = catId)) },
                onDismiss = { activeFilterMenuId = null },
            )
        }
        "liveSort" -> {
            val options = remember {
                LiveTvSortOption.entries.map { MinimalFilterMenuOption(value = it, label = it.label) }
            }
            MinimalFilterMenuDialog(
                title = "Sort Channels",
                options = options,
                selectedValue = uiState.liveFilter.sortOption,
                onSelect = { sort -> viewModel.applyLiveFilter(uiState.liveFilter.copy(sortOption = sort)) },
                onDismiss = { activeFilterMenuId = null },
            )
        }
    }

    torrentPendingDelete?.let { target ->
        ObsidianConfirmDialog(
            title = "Delete Torrent from Real-Debrid?",
            message = target.filename,
            confirmLabel = "Delete",
            cancelLabel = "Cancel",
            isDestructive = true,
            onConfirm = {
                viewModel.deleteTorrent(target.id)
                torrentPendingDelete = null
            },
            onDismiss = { torrentPendingDelete = null },
        )
    }
}

@Composable
private fun SearchPosterGridRow(
    rowItems: List<VodPosterItem>,
    uiState: SearchUiState,
    railFocusRequester: FocusRequester,
    onOpenVodDetail: (tmdbId: Long, mediaType: String) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        rowItems.forEachIndexed { colIndex, item ->
            val isWatched = item.mediaType == "movie" &&
                item.tmdbId > 0L &&
                WatchTrackingKeys.movieKey(item.tmdbId) in uiState.watchedKeys
            val newEpCount = if (item.mediaType == "tv" && item.tmdbId > 0L) {
                uiState.unwatchedEpisodeCounts[item.tmdbId.toInt()] ?: 0
            } else {
                0
            }
            VodGridPosterCard(
                item = item,
                showDebridBadge = uiState.hasRealDebridToken,
                isWatched = isWatched,
                newEpisodeCount = newEpCount,
                modifier = Modifier
                    .weight(1f)
                    .then(
                        if (colIndex == 0) Modifier.focusProperties { left = railFocusRequester } else Modifier,
                    ),
                onClick = { onOpenVodDetail(item.tmdbId, item.mediaType) },
            )
        }
        repeat((SEARCH_GRID_COLUMNS - rowItems.size).coerceAtLeast(0)) {
            Spacer(modifier = Modifier.weight(1f))
        }
    }
}

private fun androidx.compose.foundation.lazy.LazyListScope.renderTorrentsSection(
    uiState: SearchUiState,
    railFocusRequester: FocusRequester,
    refreshFocusRequester: FocusRequester,
    firstRowFocusRequester: FocusRequester,
    setupFocusRequester: FocusRequester,
    upFromTopFocusRequester: FocusRequester?,
    isFirstRowAttached: Boolean,
    isRefreshAttached: Boolean,
    onRefreshAttachedChange: (Boolean) -> Unit,
    onFirstRowAttachedChange: (Boolean) -> Unit,
    onSetupAttachedChange: (Boolean) -> Unit,
    onOpenSettings: () -> Unit,
    onRefresh: () -> Unit,
    onPlay: (RdTorrentItemUi) -> Unit,
    onRequestDelete: (RdTorrentItemUi) -> Unit,
) {
    item(key = "rd_torrents_header") {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val activeLabel = if (uiState.hasRealDebridToken && uiState.activeTorrentsLimit > 0) {
                "Active: ${uiState.activeTorrentsNb} / ${uiState.activeTorrentsLimit}"
            } else if (uiState.hasRealDebridToken) {
                "${uiState.filteredTorrents.size} torrent(s)"
            } else {
                null
            }
            SearchSectionHeader(
                title = "MY REAL-DEBRID TORRENTS",
                accentColor = NexTVConnectedGreen,
                trailingLabel = activeLabel,
                modifier = Modifier.weight(1f),
            )

            if (uiState.hasRealDebridToken) {
                DisposableEffect(Unit) {
                    onRefreshAttachedChange(true)
                    onDispose { onRefreshAttachedChange(false) }
                }
                CompactSearchActionButton(
                    label = if (uiState.isLoadingTorrents) "Refreshing..." else "Refresh",
                    icon = Icons.Rounded.Refresh,
                    accentColor = NexTVAmber,
                    modifier = Modifier
                        .focusRequester(refreshFocusRequester)
                        .focusProperties {
                            left = railFocusRequester
                            if (upFromTopFocusRequester != null) up = upFromTopFocusRequester
                            if (uiState.filteredTorrents.isNotEmpty() && isFirstRowAttached) {
                                down = firstRowFocusRequester
                            }
                        },
                    onClick = onRefresh,
                )
            }
        }
    }

    when {
        !uiState.hasRealDebridToken -> {
            item(key = "rd_unconfigured") {
                DisposableEffect(Unit) {
                    onSetupAttachedChange(true)
                    onDispose { onSetupAttachedChange(false) }
                }
                ClickableSetupBanner(
                    title = "Real-Debrid Cloud Disconnected",
                    subtitle = "Link your Real-Debrid API token in Settings to list, unrestrict, and manage your cloud torrents.",
                    actionLabel = "Open Settings",
                    modifier = Modifier
                        .focusRequester(setupFocusRequester)
                        .focusProperties {
                            left = railFocusRequester
                            if (upFromTopFocusRequester != null) up = upFromTopFocusRequester
                        },
                    onClick = onOpenSettings,
                )
            }
        }
        uiState.torrentsError != null && uiState.filteredTorrents.isEmpty() -> {
            item(key = "rd_error") {
                SearchInfoBanner(text = uiState.torrentsError.orEmpty(), isError = true)
            }
        }
        uiState.filteredTorrents.isEmpty() && !uiState.isLoadingTorrents -> {
            item(key = "rd_empty") {
                SearchInfoBanner(
                    text = if (uiState.query.isBlank()) {
                        "Your Real-Debrid torrent list is empty."
                    } else {
                        "No Real-Debrid torrents match \"${uiState.query.trim()}\"."
                    },
                )
            }
        }
        else -> {
            if (!uiState.torrentActionError.isNullOrBlank()) {
                item(key = "rd_action_error") {
                    SearchInfoBanner(text = uiState.torrentActionError.orEmpty(), isError = true)
                }
            }
            itemsIndexed(
                items = uiState.filteredTorrents,
                key = { _, torrent -> torrent.id },
            ) { index, torrent ->
                if (index == 0) {
                    DisposableEffect(Unit) {
                        onFirstRowAttachedChange(true)
                        onDispose { onFirstRowAttachedChange(false) }
                    }
                }
                val rowUpRequester = if (index == 0 && uiState.hasRealDebridToken && isRefreshAttached) {
                    refreshFocusRequester
                } else if (index == 0) {
                    upFromTopFocusRequester
                } else {
                    null
                }
                RdTorrentRow(
                    torrent = torrent,
                    isBusy = uiState.actionTorrentId == torrent.id,
                    railFocusRequester = railFocusRequester,
                    primaryFocusRequester = if (index == 0) firstRowFocusRequester else null,
                    upFocusRequester = rowUpRequester,
                    onPlay = { onPlay(torrent) },
                    onRequestDelete = { onRequestDelete(torrent) },
                )
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun SearchLiveChannelCard(
    channel: ChannelEntity,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(10.dp)
    var isFocused by remember { mutableStateOf(false) }

    Surface(
        onClick = onClick,
        modifier = modifier
            .size(width = 198.dp, height = 74.dp)
            .appleTvFocusBloom(
                isFocused = isFocused,
                cornerRadius = 10.dp,
                focusedScale = 1.03f,
                maxAlpha = 0.22f,
                spread = 8.dp,
            )
            .onFocusChanged { isFocused = it.isFocused },
        shape = ClickableSurfaceDefaults.shape(shape = shape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = NexTVSurface,
            contentColor = NexTVTextPrimary,
            focusedContainerColor = NexTVSurfaceElevated,
            focusedContentColor = NexTVTextPrimary,
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.0f),
        border = ClickableSurfaceDefaults.border(
            border = Border(
                border = BorderStroke(
                    CinematicGlass.TopLitGlassStrokeWidth,
                    CinematicGlass.TopLitGlassBorderBrush,
                ),
                shape = shape,
            ),
            focusedBorder = Border(
                border = BorderStroke(CinematicGlass.FocusRimWidth, Color.White),
                shape = shape,
            ),
        ),
        glow = ClickableSurfaceDefaults.glow(focusedGlow = Glow.None),
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            NexTVAsyncImage(
                url = channel.logoUrl,
                contentDescription = channel.effectiveName,
                fallbackIcon = Icons.Rounded.LiveTv,
                fallbackLabel = channel.effectiveName,
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(8.dp)),
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = channel.effectiveName,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Medium,
                    color = NexTVTextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "Watch Live",
                    style = MaterialTheme.typography.labelSmall,
                    color = NexTVLiveRed,
                )
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun RdTorrentRow(
    torrent: RdTorrentItemUi,
    isBusy: Boolean,
    railFocusRequester: FocusRequester,
    primaryFocusRequester: FocusRequester? = null,
    upFocusRequester: FocusRequester? = null,
    onPlay: () -> Unit,
    onRequestDelete: () -> Unit,
) {
    val statusLower = torrent.status.lowercase()
    val statusColor = when {
        statusLower == "downloaded" -> NexTVConnectedGreen
        statusLower in setOf("magnet_error", "error", "virus", "dead") -> NexTVLiveRed
        else -> NexTVAmber
    }
    val playButtonShape = RoundedCornerShape(10.dp)
    var isPlayFocused by remember { mutableStateOf(false) }
    var isDeleteFocused by remember { mutableStateOf(false) }
    val isRowActive = isPlayFocused || isDeleteFocused

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(if (isRowActive) Color(0xFF161920) else Color(0xFF111318))
            .then(
                if (isRowActive) {
                    Modifier.border(
                        CinematicGlass.TopLitGlassStrokeWidth,
                        Color.White.copy(alpha = 0.24f),
                        RoundedCornerShape(10.dp),
                    )
                } else {
                    Modifier.border(
                        CinematicGlass.TopLitGlassStrokeWidth,
                        CinematicGlass.TopLitGlassBorderBrush,
                        RoundedCornerShape(10.dp),
                    )
                },
            )
            .padding(horizontal = 14.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = Icons.Rounded.CloudQueue,
            contentDescription = null,
            tint = statusColor,
            modifier = Modifier.size(24.dp),
        )

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = torrent.filename,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Medium,
                color = NexTVTextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = torrent.sizeLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = CinematicGlass.MutedMeta,
                )
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .background(statusColor.copy(alpha = 0.18f))
                        .border(1.dp, statusColor.copy(alpha = 0.6f), RoundedCornerShape(4.dp))
                        .padding(horizontal = 6.dp, vertical = 1.dp),
                ) {
                    val statusText = if (!torrent.isPlayable && torrent.progressPercent in 1..99) {
                        "${torrent.status} (${torrent.progressPercent}%)"
                    } else {
                        torrent.status
                    }
                    Text(
                        text = statusText,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = statusColor,
                    )
                }
            }
        }

        if (torrent.isPlayable) {
            Surface(
                onClick = onPlay,
                modifier = Modifier
                    .appleTvFocusBloom(
                        isFocused = isPlayFocused,
                        cornerRadius = 10.dp,
                        focusedScale = 1.03f,
                        maxAlpha = 0.24f,
                        spread = 8.dp,
                    )
                    .height(38.dp)
                    .then(
                        if (primaryFocusRequester != null) {
                            Modifier.focusRequester(primaryFocusRequester)
                        } else {
                            Modifier
                        },
                    )
                    .focusProperties {
                        left = railFocusRequester
                        if (upFocusRequester != null) up = upFocusRequester
                    }
                    .onFocusChanged { isPlayFocused = it.isFocused },
                shape = ClickableSurfaceDefaults.shape(shape = playButtonShape),
                scale = ClickableSurfaceDefaults.scale(focusedScale = 1.0f),
                colors = ClickableSurfaceDefaults.colors(
                    containerColor = CinematicGlass.GlassButtonFill,
                    contentColor = Color(0xFFF2F4F7),
                    focusedContainerColor = CinematicGlass.PrimaryCtaFill,
                    focusedContentColor = CinematicGlass.ObsidianGround,
                ),
                border = ClickableSurfaceDefaults.border(
                    border = Border(
                        border = BorderStroke(
                            CinematicGlass.TopLitGlassStrokeWidth,
                            CinematicGlass.TopLitGlassBorderBrush,
                        ),
                        shape = playButtonShape,
                    ),
                    focusedBorder = Border(
                        border = BorderStroke(CinematicGlass.FocusRimWidth, Color.White),
                        shape = playButtonShape,
                    ),
                ),
                glow = ClickableSurfaceDefaults.glow(focusedGlow = Glow.None),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxHeight()
                        .padding(horizontal = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PlayArrow,
                        contentDescription = null,
                        modifier = Modifier.size(15.dp),
                    )
                    Text(
                        text = if (isBusy) "Opening..." else "Play",
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontSize = 13.sp,
                            letterSpacing = 0.1.sp,
                        ),
                        fontWeight = FontWeight.Medium,
                    )
                }
            }
        }

        Surface(
            onClick = onRequestDelete,
            modifier = Modifier
                .appleTvFocusBloom(
                    isFocused = isDeleteFocused,
                    cornerRadius = 10.dp,
                    focusedScale = 1.03f,
                    glowColor = NexTVLiveRed,
                    maxAlpha = 0.24f,
                    spread = 8.dp,
                )
                .height(38.dp)
                .then(
                    if (!torrent.isPlayable && primaryFocusRequester != null) {
                        Modifier.focusRequester(primaryFocusRequester)
                    } else {
                        Modifier
                    },
                )
                .focusProperties {
                    if (!torrent.isPlayable) left = railFocusRequester
                    if (upFocusRequester != null) up = upFocusRequester
                }
                .onFocusChanged { isDeleteFocused = it.isFocused },
            shape = ClickableSurfaceDefaults.shape(shape = playButtonShape),
            scale = ClickableSurfaceDefaults.scale(focusedScale = 1.0f),
            colors = ClickableSurfaceDefaults.colors(
                containerColor = CinematicGlass.GlassButtonFill,
                contentColor = Color(0xFFF2F4F7),
                focusedContainerColor = NexTVLiveRed,
                focusedContentColor = Color.White,
            ),
            border = ClickableSurfaceDefaults.border(
                border = Border(
                    border = BorderStroke(
                        CinematicGlass.TopLitGlassStrokeWidth,
                        CinematicGlass.TopLitGlassBorderBrush,
                    ),
                    shape = playButtonShape,
                ),
                focusedBorder = Border(
                    border = BorderStroke(CinematicGlass.FocusRimWidth, Color.White),
                    shape = playButtonShape,
                ),
            ),
            glow = ClickableSurfaceDefaults.glow(focusedGlow = Glow.None),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxHeight()
                    .padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.DeleteOutline,
                    contentDescription = null,
                    modifier = Modifier.size(15.dp),
                )
                Text(
                    text = "Delete",
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontSize = 13.sp,
                        letterSpacing = 0.1.sp,
                    ),
                    fontWeight = FontWeight.Medium,
                )
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun CompactSearchActionButton(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    accentColor: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(10.dp)
    var isFocused by remember { mutableStateOf(false) }

    Surface(
        onClick = onClick,
        modifier = modifier
            .appleTvFocusBloom(
                isFocused = isFocused,
                cornerRadius = 10.dp,
                focusedScale = 1.03f,
                glowColor = if (accentColor == NexTVLiveRed) NexTVLiveRed else Color.White,
                maxAlpha = 0.22f,
                spread = 8.dp,
            )
            .height(38.dp)
            .onFocusChanged { isFocused = it.isFocused },
        shape = ClickableSurfaceDefaults.shape(shape = shape),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.0f),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = CinematicGlass.GlassButtonFill,
            contentColor = Color(0xFFF2F4F7),
            focusedContainerColor = if (accentColor == NexTVLiveRed) NexTVLiveRed else CinematicGlass.GlassButtonFocusedFill,
            focusedContentColor = Color.White,
        ),
        border = ClickableSurfaceDefaults.border(
            border = Border(
                border = BorderStroke(
                    CinematicGlass.TopLitGlassStrokeWidth,
                    CinematicGlass.TopLitGlassBorderBrush,
                ),
                shape = shape,
            ),
            focusedBorder = Border(
                border = BorderStroke(CinematicGlass.FocusRimWidth, Color.White),
                shape = shape,
            ),
        ),
        glow = ClickableSurfaceDefaults.glow(focusedGlow = Glow.None),
    ) {
        Row(
            modifier = Modifier
                .fillMaxHeight()
                .padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(15.dp),
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium.copy(
                    fontSize = 13.sp,
                    letterSpacing = 0.1.sp,
                ),
                fontWeight = FontWeight.Medium,
            )
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun ClickableSetupBanner(
    title: String,
    subtitle: String,
    actionLabel: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(10.dp)
    var isFocused by remember { mutableStateOf(false) }

    Surface(
        onClick = onClick,
        modifier = modifier
            .fillMaxWidth()
            .appleTvFocusBloom(
                isFocused = isFocused,
                cornerRadius = 10.dp,
                focusedScale = 1.015f,
                maxAlpha = 0.20f,
                spread = 8.dp,
            )
            .onFocusChanged { isFocused = it.isFocused },
        shape = ClickableSurfaceDefaults.shape(shape = shape),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.0f),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = NexTVSurface,
            contentColor = NexTVTextPrimary,
            focusedContainerColor = NexTVSurfaceElevated,
            focusedContentColor = NexTVTextPrimary,
        ),
        border = ClickableSurfaceDefaults.border(
            border = Border(
                border = BorderStroke(
                    CinematicGlass.TopLitGlassStrokeWidth,
                    CinematicGlass.TopLitGlassBorderBrush,
                ),
                shape = shape,
            ),
            focusedBorder = Border(
                border = BorderStroke(CinematicGlass.FocusRimWidth, Color.White),
                shape = shape,
            ),
        ),
        glow = ClickableSurfaceDefaults.glow(focusedGlow = Glow.None),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Medium,
                    color = NexTVTextPrimary,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = CinematicGlass.MutedMeta,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(
                text = actionLabel,
                style = MaterialTheme.typography.labelMedium.copy(fontSize = 13.sp),
                fontWeight = FontWeight.Medium,
                color = NexTVAmber,
                modifier = Modifier.padding(start = 12.dp),
            )
        }
    }
}

@Composable
private fun SearchInfoBanner(
    text: String,
    isError: Boolean = false,
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(if (isError) NexTVLiveRed.copy(alpha = 0.14f) else NexTVSurface)
            .border(
                width = 1.dp,
                color = if (isError) NexTVLiveRed.copy(alpha = 0.55f) else NexTVBorder,
                shape = RoundedCornerShape(10.dp),
            )
            .padding(horizontal = 14.dp, vertical = 12.dp),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = if (isError) NexTVTextPrimary else NexTVTextSecondary,
        )
    }
}

@Composable
private fun SearchSectionHeader(
    title: String,
    accentColor: Color,
    trailingLabel: String? = null,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(width = 4.dp, height = 14.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(accentColor),
            )
            Text(
                text = title,
                style = MaterialTheme.typography.labelMedium,
                color = NexTVTextPrimary,
            )
        }
        if (!trailingLabel.isNullOrBlank()) {
            Text(
                text = trailingLabel,
                style = MaterialTheme.typography.labelSmall,
                color = NexTVTextSecondary,
            )
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun TrendingSearchChipsRow(
    label: String,
    chips: List<String>,
    firstChipRequester: FocusRequester,
    railFocusRequester: FocusRequester,
    upFocusRequester: FocusRequester?,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (chips.isEmpty()) return
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = 10.sp,
                letterSpacing = 1.0.sp,
            ),
            color = CinematicGlass.MutedMeta,
            fontWeight = FontWeight.Medium,
        )
        LazyRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(end = 24.dp),
        ) {
            itemsIndexed(
                items = chips,
                key = { _, chip -> "trending_chip:$chip" },
            ) { index, chip ->
                val shape = RoundedCornerShape(10.dp)
                Surface(
                    onClick = { onSelect(chip) },
                    modifier = Modifier
                        .height(32.dp)
                        .then(
                            if (index == 0) {
                                Modifier.focusRequester(firstChipRequester)
                            } else {
                                Modifier
                            },
                        )
                        .focusProperties {
                            if (index == 0) {
                                left = railFocusRequester
                            }
                            if (upFocusRequester != null) {
                                up = upFocusRequester
                            }
                        },
                    shape = ClickableSurfaceDefaults.shape(shape = shape),
                    scale = ClickableSurfaceDefaults.scale(focusedScale = 1.0f),
                    colors = ClickableSurfaceDefaults.colors(
                        containerColor = Color(0xCC0D1015),
                        contentColor = Color(0xFFE6E9EE),
                        focusedContainerColor = Color.White,
                        focusedContentColor = CinematicGlass.ObsidianGround,
                    ),
                    border = ClickableSurfaceDefaults.border(
                        border = Border(
                            border = BorderStroke(1.dp, Color(0x2EFFFFFF)),
                            shape = shape,
                        ),
                        focusedBorder = Border(
                            border = BorderStroke(CinematicGlass.FocusRimWidth, Color.White),
                            shape = shape,
                        ),
                    ),
                    glow = ClickableSurfaceDefaults.glow(focusedGlow = Glow.None),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .padding(horizontal = 13.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = chip,
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontSize = 12.sp,
                                letterSpacing = 0.1.sp,
                            ),
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}
