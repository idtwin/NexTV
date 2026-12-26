package com.nextv.feature.vod

import androidx.activity.compose.BackHandler
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.ui.graphics.Brush
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.BookmarkAdded
import androidx.compose.material.icons.rounded.FilterList
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.layout.ContentScale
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
import coil3.compose.AsyncImage
import com.nextv.data.metadata.SeasonalCollection
import com.nextv.data.metadata.TmdbGenreCatalog
import com.nextv.data.metadata.WatchTrackingKeys
import com.nextv.player.PlaybackRequest
import com.nextv.player.ui.NexTVCinemaCurtain
import com.nextv.ui.components.HairlineFilterItem
import com.nextv.ui.components.HairlineFilterStrip
import com.nextv.ui.components.MinimalFilterMenuDialog
import com.nextv.ui.components.MinimalFilterMenuOption
import com.nextv.ui.components.MinimalUnderlineSearchBar
import com.nextv.ui.components.rememberHdBackdropImageRequest
import com.nextv.ui.theme.CinematicGlass
import com.nextv.ui.theme.CinematicGlassPillButton
import com.nextv.ui.theme.CinematicMicroBadge
import com.nextv.ui.theme.CinematicPosterCard
import com.nextv.ui.theme.CinematicPrimaryPillButton
import com.nextv.ui.theme.NexTVLiveRed
import java.text.NumberFormat
import java.util.Locale

@OptIn(ExperimentalTvMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun VodBrowseScreen(
    kind: VodCatalogKind,
    contentFocusRequester: FocusRequester,
    railFocusRequester: FocusRequester,
    onOpenSettings: () -> Unit,
    onOpenVodDetail: (tmdbId: Long, mediaType: String) -> Unit,
    onOpenStremioVodDetail: (stremioId: String, mediaType: String, addonId: String?) -> Unit = { _, _, _ -> },
    onLaunchPlayback: (PlaybackRequest) -> Unit = {},
    viewModel: VodBrowseViewModel = hiltViewModel(),
) {
    LaunchedEffect(kind) {
        viewModel.initialize(kind)
    }

    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    LaunchedEffect(uiState.pendingPlaybackRequest) {
        val req = uiState.pendingPlaybackRequest ?: return@LaunchedEffect
        onLaunchPlayback(req)
        viewModel.consumePendingPlaybackRequest()
    }

    BackHandler(enabled = uiState.smartPlayCurtain != null) {
        viewModel.cancelSmartPlay()
    }

    LaunchedEffect(uiState.pendingDetailNav) {
        val nav = uiState.pendingDetailNav ?: return@LaunchedEffect
        if (nav.tmdbId > 0L) {
            onOpenVodDetail(nav.tmdbId, nav.mediaType)
        } else if (!nav.stremioId.isNullOrBlank()) {
            onOpenStremioVodDetail(nav.stremioId, nav.mediaType, nav.stremioAddonId)
        }
        viewModel.consumePendingDetailNav()
    }

    if (!uiState.canBrowse) {
        VodUnconfiguredState(
            kind = kind,
            contentFocusRequester = contentFocusRequester,
            railFocusRequester = railFocusRequester,
            onOpenSettings = onOpenSettings,
        )
        return
    }

    var activeFilterMenuId by remember { mutableStateOf<String?>(null) }
    var lastFilterMenuTriggerId by remember { mutableStateOf<String?>(null) }
    var wasFilterMenuOpen by remember { mutableStateOf(false) }

    val searchFocusRequester = remember { FocusRequester() }
    val filterItemRequesters = remember {
        mapOf(
            "collection" to FocusRequester(),
            "genre" to FocusRequester(),
            "catalog" to FocusRequester(),
            "sort" to FocusRequester(),
        )
    }
    val collectionFilterRequester = filterItemRequesters.getValue("collection")
    val filterResetRequester = remember { FocusRequester() }
    val heroPlayRequester = remember { FocusRequester() }
    val gridRequester = remember { FocusRequester() }
    val gridState = rememberLazyGridState()
    val restorePosterRequester = remember { FocusRequester() }
    val restoreMediaKey = uiState.lastFocusedMediaKey ?: uiState.items.firstOrNull()?.mediaKey
    val visibleEntryMediaKey by remember(gridState, uiState.items, restoreMediaKey) {
        derivedStateOf {
            val visibleKeys = gridState.layoutInfo.visibleItemsInfo.mapNotNull { it.key as? String }
            when {
                restoreMediaKey != null &&
                    uiState.items.any { it.mediaKey == restoreMediaKey } &&
                    (visibleKeys.isEmpty() || restoreMediaKey in visibleKeys) -> restoreMediaKey
                visibleKeys.isNotEmpty() -> visibleKeys.first()
                else -> uiState.items.firstOrNull()?.mediaKey
            }
        }
    }
    val entryOnFilterStrip = uiState.items.isEmpty() && uiState.isLoading && uiState.errorMessage == null

    LaunchedEffect(activeFilterMenuId) {
        val isOpen = activeFilterMenuId != null
        if (wasFilterMenuOpen && !isOpen) {
            withFrameNanos { }
            val trigger = lastFilterMenuTriggerId?.let { filterItemRequesters[it] } ?: collectionFilterRequester
            runCatching { trigger.requestFocus() }
        }
        wasFilterMenuOpen = isOpen
    }

    val activeBackdropUrl = uiState.focusedItem?.backdropUrl
    val hasActiveFilterOrSearch = !uiState.filterState.isDefault || uiState.searchQuery.isNotBlank()
    val headerSubtitle = remember(uiState.totalResults, uiState.items.size, uiState.filterState, uiState.searchQuery) {
        buildVodHeaderSubtitle(
            kind = kind,
            filter = uiState.filterState,
            searchQuery = uiState.searchQuery,
            totalResults = uiState.totalResults,
            loadedCount = uiState.items.size,
        )
    }

    val activeGenreLabel = remember(uiState.filterState) {
        when {
            uiState.filterState.effectiveGenres.isEmpty() -> "Genre: All"
            uiState.filterState.effectiveGenres.size == 1 -> "Genre: ${uiState.filterState.effectiveGenres.first()}"
            else -> "Genre: ${uiState.filterState.effectiveGenres.size} selected"
        }
    }
    val collectionLabel = if (uiState.filterState.seasonalCollection == SeasonalCollection.NONE) {
        "Collection: All"
    } else {
        uiState.filterState.seasonalCollection.label
    }
    val catalogLabel = uiState.filterState.catalogSource.label
    val sortLabel = "Sort: ${uiState.filterState.sort.label}"
    val hairlineItems = listOf(
        HairlineFilterItem(
            id = "collection",
            label = collectionLabel,
            isActive = uiState.filterState.seasonalCollection != SeasonalCollection.NONE,
            onClick = {
                lastFilterMenuTriggerId = "collection"
                activeFilterMenuId = "collection"
            },
        ),
        HairlineFilterItem(
            id = "genre",
            label = activeGenreLabel,
            isActive = uiState.filterState.effectiveGenres.isNotEmpty(),
            onClick = {
                lastFilterMenuTriggerId = "genre"
                activeFilterMenuId = "genre"
            },
        ),
        HairlineFilterItem(
            id = "catalog",
            label = catalogLabel,
            isActive = uiState.filterState.catalogSource is VodCatalogSource.StremioCatalog,
            onClick = {
                lastFilterMenuTriggerId = "catalog"
                activeFilterMenuId = "catalog"
            },
        ),
        HairlineFilterItem(
            id = "sort",
            label = sortLabel,
            isActive = uiState.filterState.sort != VodSortOption.TRENDING,
            onClick = {
                lastFilterMenuTriggerId = "sort"
                activeFilterMenuId = "sort"
            },
        ),
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(CinematicGlass.ObsidianGround),
    ) {
        // Full-bleed crossfading backdrop
        Crossfade(
            targetState = activeBackdropUrl,
            animationSpec = tween(durationMillis = 300),
            label = "vodBrowseBackdrop",
        ) { url ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(CinematicGlass.AmbientObsidianBackdrop),
            ) {
                val backdropRequest = rememberHdBackdropImageRequest(url)
                if (backdropRequest != null) {
                    AsyncImage(
                        model = backdropRequest,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        filterQuality = FilterQuality.High,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(CinematicGlass.HeroScrimHorizontal),
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(CinematicGlass.HeroScrimVertical),
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(CinematicGlass.ObsidianGround.copy(alpha = 0.28f)),
        )
        // Soft top dark gradient scrim so white header and search bar stay 100% legible over bright backdrops
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(128.dp)
                .align(Alignment.TopCenter)
                .background(
                    Brush.verticalGradient(
                        0.0f to Color(0xE608090C),
                        0.60f to Color(0x8808090C),
                        1.0f to Color.Transparent,
                    ),
                ),
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .focusProperties { canFocus = activeFilterMenuId == null && uiState.smartPlayCurtain == null }
                .padding(start = 84.dp, end = 24.dp, top = 52.dp, bottom = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            // Top Browse Header: Title + count subtitle + borderless underline search
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(1.dp),
                ) {
                    Text(
                        text = kind.screenTitle,
                        style = MaterialTheme.typography.titleLarge.copy(
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold,
                        ),
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = headerSubtitle,
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                        color = Color.White.copy(alpha = 0.68f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                MinimalUnderlineSearchBar(
                    query = uiState.searchQuery,
                    onQueryChange = viewModel::updateSearchQuery,
                    onClear = viewModel::clearSearchQuery,
                    placeholder = if (kind == VodCatalogKind.MOVIES) {
                        "Search movies..."
                    } else {
                        "Search TV series..."
                    },
                    searchFocusRequester = searchFocusRequester,
                    leftFocusRequester = railFocusRequester,
                    downFocusRequester = collectionFilterRequester,
                    height = 34.dp,
                    modifier = Modifier.width(300.dp),
                )
            }

            // Option 2 Flat Hairline Filter Strip
            HairlineFilterStrip(
                items = hairlineItems,
                itemRequesters = filterItemRequesters,
                leftFocusRequester = railFocusRequester,
                showReset = hasActiveFilterOrSearch,
                onReset = {
                    viewModel.clearSearchQuery()
                    viewModel.resetFilter()
                },
                resetFocusRequester = filterResetRequester,
                upFocusRequester = searchFocusRequester,
                downFocusRequester = when {
                    uiState.focusedItem != null -> heroPlayRequester
                    uiState.items.isNotEmpty() -> gridRequester
                    else -> contentFocusRequester
                },
                modifier = Modifier.then(
                    if (entryOnFilterStrip) {
                        Modifier.focusRequester(contentFocusRequester)
                    } else {
                        Modifier
                    },
                ),
            )

            // Compact Hero Spotlight Strip for the focused poster
            val focused = uiState.focusedItem
            if (focused != null) {
                val isInWatchlist = focused.mediaKey in uiState.favoriteKeys
                val metadataParts = buildList {
                    focused.yearLabel?.let(::add)
                    focused.ratingLabel?.let(::add)
                    if (focused.genreNames.isNotEmpty()) {
                        add(focused.genreNames.joinToString(" • "))
                    }
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(56.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        Text(
                            text = focused.title.uppercase(),
                            style = MaterialTheme.typography.titleLarge.copy(
                                fontSize = 22.sp,
                                lineHeight = 25.sp,
                                fontWeight = FontWeight.SemiBold,
                                letterSpacing = 0.8.sp,
                            ),
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.widthIn(max = 520.dp),
                        )
                        if (metadataParts.isNotEmpty()) {
                            Text(
                                text = metadataParts.joinToString(" • "),
                                style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.5.sp),
                                color = Color(0xFFB8BDC7),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        CinematicPrimaryPillButton(
                            label = if (uiState.isResolvingDetail) "Opening..." else "Play",
                            icon = Icons.Rounded.PlayArrow,
                            onClick = { viewModel.onSpotlightPlayClicked(focused) },
                            height = 34.dp,
                            modifier = Modifier
                                .focusRequester(heroPlayRequester)
                                .focusProperties {
                                    left = railFocusRequester
                                    up = collectionFilterRequester
                                    if (uiState.items.isNotEmpty()) down = gridRequester
                                },
                        )

                        if (focused.tmdbId > 0L) {
                            CinematicGlassPillButton(
                                label = if (isInWatchlist) "Saved" else "Watchlist",
                                leadingIcon = if (isInWatchlist) Icons.Rounded.BookmarkAdded else Icons.Rounded.Add,
                                isSelected = isInWatchlist,
                                onClick = { viewModel.toggleWatchlist(focused) },
                                height = 34.dp,
                                modifier = Modifier.focusProperties {
                                    up = collectionFilterRequester
                                    if (uiState.items.isNotEmpty()) down = gridRequester
                                },
                            )
                        }

                        CinematicGlassPillButton(
                            label = "Info",
                            leadingIcon = Icons.Rounded.Info,
                            onClick = { viewModel.onPosterClicked(focused) },
                            height = 34.dp,
                            modifier = Modifier.focusProperties {
                                up = collectionFilterRequester
                                if (uiState.items.isNotEmpty()) down = gridRequester
                            },
                        )
                    }
                }
            }

            // Grid or state panel
            when {
                uiState.isLoading && uiState.items.isEmpty() -> {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .clip(CinematicGlass.CardShape)
                            .background(CinematicGlass.GlassSurfaceCard)
                            .border(1.dp, CinematicGlass.GlassBorder, CinematicGlass.CardShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = if (uiState.searchQuery.trim().length >= 2) {
                                "Searching ${kind.screenTitle.lowercase()} for \"${uiState.searchQuery.trim()}\"..."
                            } else {
                                "Loading ${kind.screenTitle}..."
                            },
                            style = MaterialTheme.typography.titleMedium,
                            color = Color.White.copy(alpha = 0.76f),
                        )
                    }
                }

                uiState.errorMessage != null && uiState.items.isEmpty() -> {
                    VodErrorCard(
                        message = uiState.errorMessage.orEmpty(),
                        contentFocusRequester = contentFocusRequester,
                        railFocusRequester = railFocusRequester,
                        upFocusRequester = collectionFilterRequester,
                        onRetry = viewModel::retry,
                    )
                }

                uiState.items.isEmpty() -> {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .clip(CinematicGlass.CardShape)
                            .background(CinematicGlass.GlassSurfaceCard)
                            .border(1.dp, CinematicGlass.GlassBorder, CinematicGlass.CardShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.padding(24.dp),
                        ) {
                            val emptyMessage = if (uiState.searchQuery.trim().length >= 2) {
                                "No ${kind.screenTitle.lowercase()} match \"${uiState.searchQuery.trim()}\"."
                            } else {
                                "No ${kind.screenTitle} matched ${uiState.filterState.summaryLabel(includeMediaFilter = false)}."
                            }
                            Text(
                                text = emptyMessage,
                                style = MaterialTheme.typography.titleMedium,
                                color = Color.White.copy(alpha = 0.82f),
                            )
                            CinematicPrimaryPillButton(
                                label = "Clear Filters",
                                icon = Icons.Rounded.RestartAlt,
                                onClick = {
                                    viewModel.clearSearchQuery()
                                    viewModel.resetFilter()
                                },
                                modifier = Modifier
                                    .focusRequester(contentFocusRequester)
                                    .focusProperties {
                                        left = railFocusRequester
                                        up = collectionFilterRequester
                                    },
                            )
                        }
                    }
                }

                else -> {
                    LazyVerticalGrid(
                        state = gridState,
                        columns = GridCells.Fixed(GRID_COLUMNS),
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .focusRequester(gridRequester)
                            .focusRestorer(restorePosterRequester),
                        contentPadding = PaddingValues(top = 4.dp, bottom = 14.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        itemsIndexed(
                            items = uiState.items,
                            key = { _, item -> item.mediaKey },
                        ) { index, item ->
                            val isRestoreTarget = item.mediaKey == restoreMediaKey
                            val isEntryTarget = item.mediaKey == visibleEntryMediaKey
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
                                    .then(
                                        if (isRestoreTarget) {
                                            Modifier.focusRequester(restorePosterRequester)
                                        } else {
                                            Modifier
                                        },
                                    )
                                    .then(
                                        if (isEntryTarget) {
                                            Modifier.focusRequester(contentFocusRequester)
                                        } else {
                                            Modifier
                                        },
                                    )
                                    .focusProperties {
                                        if (index % GRID_COLUMNS == 0) {
                                            left = railFocusRequester
                                        }
                                        if (index < GRID_COLUMNS) {
                                            up = heroPlayRequester
                                        }
                                    }
                                    .onFocusChanged { focusState ->
                                        if (focusState.isFocused) {
                                            viewModel.rememberFocusedItem(item)
                                        }
                                    },
                                onClick = { viewModel.onPosterClicked(item) },
                            )
                        }
                    }
                }
            }
        }

        when (activeFilterMenuId) {
            "collection" -> {
                val options = remember {
                    SeasonalCollection.entries.map { collection ->
                        MinimalFilterMenuOption(value = collection, label = collection.label)
                    }
                }
                MinimalFilterMenuDialog(
                    title = "Collection",
                    options = options,
                    selectedValue = uiState.filterState.seasonalCollection,
                    onSelect = { collection ->
                        viewModel.applyFilter(
                            uiState.filterState.copy(
                                seasonalCollection = collection,
                                catalogSource = if (collection != SeasonalCollection.NONE) {
                                    VodCatalogSource.TmdbDiscover
                                } else {
                                    uiState.filterState.catalogSource
                                },
                            ),
                        )
                    },
                    onDismiss = { activeFilterMenuId = null },
                )
            }
            "genre" -> {
                val currentSource = uiState.filterState.catalogSource
                val options = remember(kind, currentSource) {
                    val base = if (currentSource is VodCatalogSource.StremioCatalog && currentSource.option.genres.isNotEmpty()) {
                        currentSource.option.genres
                    } else {
                        TmdbGenreCatalog.browseGenres.map { it.label }
                    }
                    listOf(MinimalFilterMenuOption(value = "All", label = "All Genres")) +
                        base.filterNot { it.equals("All", ignoreCase = true) }
                            .map { MinimalFilterMenuOption(value = it, label = it) }
                }
                val selectedGenre = uiState.filterState.effectiveGenres.firstOrNull() ?: "All"
                MinimalFilterMenuDialog(
                    title = "Genre",
                    options = options,
                    selectedValue = selectedGenre,
                    onSelect = { genre ->
                        val nextSet = if (genre == "All") emptySet() else setOf(genre)
                        viewModel.applyFilter(
                            uiState.filterState.copy(
                                genreLabel = genre,
                                selectedGenres = nextSet,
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
                            add(
                                MinimalFilterMenuOption<VodCatalogSource>(
                                    value = VodCatalogSource.TmdbDiscover,
                                    label = "TMDB Discover",
                                ),
                            )
                        }
                        uiState.stremioCatalogs.forEach { catalog ->
                            add(
                                MinimalFilterMenuOption<VodCatalogSource>(
                                    value = VodCatalogSource.StremioCatalog(catalog),
                                    label = catalog.displayLabel,
                                ),
                            )
                        }
                    }
                }
                MinimalFilterMenuDialog(
                    title = "Catalog Source",
                    options = options,
                    selectedValue = uiState.filterState.catalogSource,
                    subtitle = if (uiState.stremioCatalogs.isEmpty()) {
                        "Add Stremio add-ons in Settings for more catalogs"
                    } else {
                        "${uiState.stremioCatalogs.size} add-on catalog(s) available"
                    },
                    onSelect = { source ->
                        viewModel.applyFilter(
                            uiState.filterState.copy(
                                catalogSource = source,
                                seasonalCollection = if (source is VodCatalogSource.StremioCatalog) {
                                    SeasonalCollection.NONE
                                } else {
                                    uiState.filterState.seasonalCollection
                                },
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
                    VodSortOption.entries.map { option ->
                        MinimalFilterMenuOption(value = option, label = option.dropdownLabel)
                    }
                }
                MinimalFilterMenuDialog(
                    title = "Sort By",
                    options = options,
                    selectedValue = uiState.filterState.sort,
                    onSelect = { sortOption ->
                        viewModel.applyFilter(uiState.filterState.copy(sort = sortOption))
                    },
                    onDismiss = { activeFilterMenuId = null },
                )
            }
        }

        uiState.smartPlayCurtain?.let { curtain ->
            NexTVCinemaCurtain(
                visible = true,
                title = curtain.title,
                subtitle = curtain.subtitle,
                backdropUrl = curtain.backdropUrl,
                clearLogoUrl = curtain.clearLogoUrl,
                stage = curtain.stage,
            )
        }
    }
}

private fun buildVodHeaderSubtitle(
    kind: VodCatalogKind,
    filter: VodFilterState,
    searchQuery: String,
    totalResults: Int?,
    loadedCount: Int,
): String {
    val nf = NumberFormat.getIntegerInstance(Locale.US)
    val countLabel = when {
        totalResults != null && totalResults > 0 -> "${nf.format(totalResults)} Titles"
        loadedCount > 0 -> "${nf.format(loadedCount)} Titles"
        else -> null
    }
    val parts = buildList {
        val cleanSearch = searchQuery.trim()
        if (cleanSearch.length >= 2) {
            add("Search: \"$cleanSearch\"")
        } else if (filter.seasonalCollection != SeasonalCollection.NONE) {
            add(filter.seasonalCollection.label)
        } else if (filter.catalogSource is VodCatalogSource.StremioCatalog) {
            add(filter.catalogSource.label)
        }
        if (countLabel != null) {
            add(countLabel)
        } else {
            add(filter.summaryLabel(includeMediaFilter = false))
        }
        if (cleanSearch.length < 2 && filter.effectiveGenres.isNotEmpty()) {
            add(filter.effectiveGenres.joinToString(" + "))
        }
    }
    return parts.joinToString(" • ").ifBlank { kind.screenTitle }
}

@Composable
fun VodGridPosterCard(
    item: VodPosterItem,
    modifier: Modifier = Modifier,
    cardWidthDp: Int = 0,
    showDebridBadge: Boolean = false,
    isWatched: Boolean = false,
    newEpisodeCount: Int = 0,
    progressFraction: Float = item.progressFraction,
    onClick: () -> Unit,
) {
    val fallbackIcon = if (item.mediaType == "tv") Icons.Rounded.Tv else Icons.Rounded.Movie
    val sizedModifier = if (cardWidthDp > 0) {
        modifier.size(width = cardWidthDp.dp, height = 186.dp)
    } else {
        modifier
            .fillMaxWidth()
            .height(186.dp)
    }

    CinematicPosterCard(
        title = item.title,
        posterUrl = item.posterUrl,
        fallbackIcon = fallbackIcon,
        typeBadge = item.typeBadgeLabel,
        showDebridBadge = showDebridBadge,
        isWatched = isWatched,
        newEpisodeCount = newEpisodeCount,
        progressFraction = progressFraction,
        modifier = sizedModifier,
        onClick = onClick,
    )
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun VodUnconfiguredState(
    kind: VodCatalogKind,
    contentFocusRequester: FocusRequester,
    railFocusRequester: FocusRequester,
    onOpenSettings: () -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(CinematicGlass.AmbientObsidianBackdrop)
            .padding(start = 84.dp, end = 24.dp, top = 66.dp, bottom = 24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .width(560.dp)
                .clip(CinematicGlass.DrawerShape)
                .background(CinematicGlass.GlassDrawerFill)
                .background(CinematicGlass.RailSheen)
                .border(1.dp, CinematicGlass.GlassBorder, CinematicGlass.DrawerShape)
                .padding(28.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.14f))
                            .border(1.dp, Color.White.copy(alpha = 0.24f), CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Key,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    Column {
                        Text(
                            text = kind.screenTitle,
                            style = MaterialTheme.typography.headlineSmall,
                            color = Color.White,
                        )
                        Text(
                            text = "Personal TMDB Metadata or Stremio Catalog Required",
                            style = MaterialTheme.typography.labelMedium,
                            color = Color.White.copy(alpha = 0.68f),
                        )
                    }
                }

                Text(
                    text = "Add your personal TMDB API key or a BYO Stremio add-on with catalogs in Settings to browse ${kind.screenTitle.lowercase()} with seasonal collections, genre filtering, and stream resolution.",
                    style = MaterialTheme.typography.bodyLarge.copy(lineHeight = 21.sp),
                    color = Color.White.copy(alpha = 0.78f),
                )

                CinematicPrimaryPillButton(
                    label = "Open Settings",
                    icon = Icons.Rounded.Settings,
                    onClick = onOpenSettings,
                    modifier = Modifier
                        .focusRequester(contentFocusRequester)
                        .focusProperties { left = railFocusRequester },
                )
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun VodErrorCard(
    message: String,
    contentFocusRequester: FocusRequester,
    railFocusRequester: FocusRequester,
    upFocusRequester: FocusRequester,
    onRetry: () -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            onClick = onRetry,
            modifier = Modifier
                .width(520.dp)
                .focusRequester(contentFocusRequester)
                .focusProperties {
                    left = railFocusRequester
                    up = upFocusRequester
                },
            shape = ClickableSurfaceDefaults.shape(shape = CinematicGlass.DrawerShape),
            scale = ClickableSurfaceDefaults.scale(focusedScale = 1.03f),
            colors = ClickableSurfaceDefaults.colors(
                containerColor = CinematicGlass.GlassDrawerFill,
                contentColor = Color.White,
                focusedContainerColor = CinematicGlass.GlassSurfaceCardFocused,
                focusedContentColor = Color.White,
            ),
            border = ClickableSurfaceDefaults.border(
                border = Border(
                    border = BorderStroke(1.dp, NexTVLiveRed.copy(alpha = 0.65f)),
                    shape = CinematicGlass.DrawerShape,
                ),
                focusedBorder = Border(
                    border = BorderStroke(2.dp, Color.White),
                    shape = CinematicGlass.DrawerShape,
                ),
            ),
            glow = ClickableSurfaceDefaults.glow(
                focusedGlow = Glow(elevationColor = CinematicGlass.GlassGlowSecondary, elevation = 14.dp),
            ),
        ) {
            Column(
                modifier = Modifier.padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = null,
                        tint = NexTVLiveRed,
                        modifier = Modifier.size(22.dp),
                    )
                    Text(
                        text = "Unable to Load Catalog",
                        style = MaterialTheme.typography.titleLarge,
                        color = Color.White,
                    )
                }
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.White.copy(alpha = 0.76f),
                )
                Text(
                    text = "Select to Retry",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White,
                )
            }
        }
    }
}

private const val GRID_COLUMNS = 6
