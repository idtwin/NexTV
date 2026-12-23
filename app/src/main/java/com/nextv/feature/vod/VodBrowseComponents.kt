package com.nextv.feature.vod

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import com.nextv.ui.components.CinematicFilterSortDrawer
import com.nextv.ui.components.GlassDropdownField
import com.nextv.ui.components.GlassDropdownOption
import com.nextv.ui.components.GlassFilterTagPill
import com.nextv.ui.components.TvInlineSearchBar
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
    viewModel: VodBrowseViewModel = hiltViewModel(),
) {
    LaunchedEffect(kind) {
        viewModel.initialize(kind)
    }

    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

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

    var isFilterDrawerOpen by remember { mutableStateOf(false) }
    var wasFilterDrawerOpen by remember { mutableStateOf(false) }
    var draftFilter by remember { mutableStateOf(uiState.filterState) }

    val searchFocusRequester = remember { FocusRequester() }
    val filterButtonRequester = remember { FocusRequester() }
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
    val entryOnFilterButton = uiState.items.isEmpty() && uiState.isLoading && uiState.errorMessage == null

    LaunchedEffect(isFilterDrawerOpen) {
        if (isFilterDrawerOpen) {
            draftFilter = uiState.filterState
            viewModel.previewDraftFilter(draftFilter)
        } else if (wasFilterDrawerOpen) {
            viewModel.dismissDraftPreview()
            withFrameNanos { }
            runCatching { filterButtonRequester.requestFocus() }
        }
        wasFilterDrawerOpen = isFilterDrawerOpen
    }

    val activeBackdropUrl = uiState.focusedItem?.let { item ->
        item.backdropUrl ?: item.posterUrl
    }
    val filterCount = uiState.filterState.activeFilterCount(includeMediaFilter = false)
    val filterButtonLabel = if (filterCount > 0) "Filter & Sort ($filterCount)" else "Filter & Sort"
    val headerSubtitle = remember(uiState.totalResults, uiState.items.size, uiState.filterState, uiState.searchQuery) {
        buildVodHeaderSubtitle(
            kind = kind,
            filter = uiState.filterState,
            searchQuery = uiState.searchQuery,
            totalResults = uiState.totalResults,
            loadedCount = uiState.items.size,
        )
    }

    val numberFormat = remember { NumberFormat.getIntegerInstance(Locale.US) }
    val applyButtonLabel = when {
        uiState.isDraftPreviewLoading -> "APPLY FILTERS (...)"
        uiState.draftPreviewCount != null -> {
            val formatted = numberFormat.format(uiState.draftPreviewCount)
            "APPLY FILTERS ($formatted RESULTS)"
        }
        else -> "APPLY FILTERS"
    }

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
                if (!url.isNullOrBlank()) {
                    AsyncImage(
                        model = url,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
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

        Column(
            modifier = Modifier
                .fillMaxSize()
                .focusProperties { canFocus = !isFilterDrawerOpen }
                .padding(start = 84.dp, end = 24.dp, top = 58.dp, bottom = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            // Top Browse Header: Title + live count/filter subtitle + Inline Search + Filter & Sort
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 12.dp),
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

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TvInlineSearchBar(
                        query = uiState.searchQuery,
                        onQueryChange = viewModel::updateSearchQuery,
                        onClear = viewModel::clearSearchQuery,
                        placeholder = if (kind == VodCatalogKind.MOVIES) {
                            "Search movies..."
                        } else {
                            "Search TV series..."
                        },
                        collapsedLabel = "Search",
                        expandedWidth = 228.dp,
                        height = 34.dp,
                        searchFocusRequester = searchFocusRequester,
                        leftFocusRequester = railFocusRequester,
                        rightFocusRequester = filterButtonRequester,
                        downFocusRequester = if (uiState.focusedItem != null) heroPlayRequester else gridRequester,
                    )

                    CinematicGlassPillButton(
                        label = filterButtonLabel,
                        leadingIcon = Icons.Rounded.FilterList,
                        isSelected = filterCount > 0,
                        onClick = { isFilterDrawerOpen = true },
                        height = 34.dp,
                        modifier = Modifier
                            .focusRequester(filterButtonRequester)
                            .then(
                                if (entryOnFilterButton) {
                                    Modifier.focusRequester(contentFocusRequester)
                                } else {
                                    Modifier
                                },
                            )
                            .focusProperties {
                                left = searchFocusRequester
                                if (uiState.focusedItem != null) {
                                    down = heroPlayRequester
                                } else if (uiState.items.isNotEmpty()) {
                                    down = gridRequester
                                }
                            },
                    )
                }
            }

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
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(7.dp),
                        ) {
                            if (metadataParts.isNotEmpty()) {
                                Text(
                                    text = metadataParts.joinToString(" • "),
                                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
                                    color = Color.White.copy(alpha = 0.82f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            CinematicMicroBadge(text = focused.typeBadgeLabel)
                            CinematicMicroBadge(
                                text = if (focused.tmdbId > 0L) "TMDB" else "STREMIO",
                            )
                            if (uiState.hasRealDebridToken) {
                                CinematicMicroBadge(text = "RD")
                            }
                        }
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        CinematicPrimaryPillButton(
                            label = if (uiState.isResolvingDetail) "Opening..." else "Play",
                            icon = Icons.Rounded.PlayArrow,
                            onClick = { viewModel.onPosterClicked(focused) },
                            height = 34.dp,
                            modifier = Modifier
                                .focusRequester(heroPlayRequester)
                                .focusProperties {
                                    left = railFocusRequester
                                    up = searchFocusRequester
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
                                    up = filterButtonRequester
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
                                up = filterButtonRequester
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
                        upFocusRequester = filterButtonRequester,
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
                                        up = filterButtonRequester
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
                            VodGridPosterCard(
                                item = item,
                                showDebridBadge = uiState.hasRealDebridToken,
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

        // Right-side Slide-Out FILTER & SORT Drawer
        CinematicFilterSortDrawer(
            isOpen = isFilterDrawerOpen,
            applyButtonLabel = applyButtonLabel,
            onResetAll = {
                val reset = VodFilterState(
                    catalogSource = if (uiState.hasTmdbKey) {
                        VodCatalogSource.TmdbDiscover
                    } else {
                        uiState.stremioCatalogs.firstOrNull()?.let(VodCatalogSource::StremioCatalog)
                            ?: VodCatalogSource.TmdbDiscover
                    },
                )
                draftFilter = reset
                viewModel.previewDraftFilter(reset)
            },
            onClearAll = {
                val reset = VodFilterState(
                    catalogSource = if (uiState.hasTmdbKey) {
                        VodCatalogSource.TmdbDiscover
                    } else {
                        uiState.stremioCatalogs.firstOrNull()?.let(VodCatalogSource::StremioCatalog)
                            ?: VodCatalogSource.TmdbDiscover
                    },
                )
                draftFilter = reset
                viewModel.applyFilter(reset)
                isFilterDrawerOpen = false
            },
            onApply = {
                viewModel.applyFilter(draftFilter)
                isFilterDrawerOpen = false
            },
            onDismiss = { isFilterDrawerOpen = false },
        ) { firstItemRequester ->
            val seasonalOptions = remember {
                SeasonalCollection.entries.map { collection ->
                    GlassDropdownOption(value = collection, label = collection.label)
                }
            }
            val sortOptions = remember {
                VodSortOption.entries.map { option ->
                    GlassDropdownOption(value = option, label = option.dropdownLabel)
                }
            }
            val catalogOptions = remember(uiState.stremioCatalogs, uiState.hasTmdbKey) {
                buildList {
                    if (uiState.hasTmdbKey || uiState.stremioCatalogs.isEmpty()) {
                        add(
                            GlassDropdownOption<VodCatalogSource>(
                                value = VodCatalogSource.TmdbDiscover,
                                label = VodCatalogSource.TmdbDiscover.label,
                            ),
                        )
                    }
                    uiState.stremioCatalogs.forEach { option ->
                        add(
                            GlassDropdownOption<VodCatalogSource>(
                                value = VodCatalogSource.StremioCatalog(option),
                                label = option.displayLabel,
                                subtitle = if (option.supportsSearch) "Supports search" else null,
                            ),
                        )
                    }
                }
            }
            val activeStremioSource = draftFilter.catalogSource as? VodCatalogSource.StremioCatalog
            val genreOptions = remember(activeStremioSource) {
                val sourceGenres = activeStremioSource?.option?.genres?.takeIf { it.isNotEmpty() }
                if (sourceGenres != null) {
                    listOf(GlassDropdownOption(value = "All", label = "All Genres")) +
                        sourceGenres.map { g -> GlassDropdownOption(value = g, label = g) }
                } else {
                    TmdbGenreCatalog.browseGenres.map { option ->
                        GlassDropdownOption(
                            value = option.label,
                            label = if (option.label.equals("All", ignoreCase = true)) "All Genres" else option.label,
                        )
                    }
                }
            }
            val selectedGenreLabel = draftFilter.effectiveGenres.firstOrNull() ?: "All Genres"

            // 1. SEASONAL HOLIDAY
            GlassDropdownField(
                sectionLabel = "SEASONAL HOLIDAY",
                selectedLabel = draftFilter.seasonalCollection.label,
                options = seasonalOptions,
                selectedValue = draftFilter.seasonalCollection,
                triggerFocusRequester = firstItemRequester,
                onSelect = { collection ->
                    val next = draftFilter.copy(
                        seasonalCollection = collection,
                        catalogSource = if (collection != SeasonalCollection.NONE && uiState.hasTmdbKey) {
                            VodCatalogSource.TmdbDiscover
                        } else {
                            draftFilter.catalogSource
                        },
                    )
                    draftFilter = next
                    viewModel.previewDraftFilter(next)
                },
            )

            // 2. GENRE dropdown + quick toggleable genre tag pills
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                GlassDropdownField(
                    sectionLabel = "GENRE",
                    selectedLabel = if (draftFilter.effectiveGenres.size > 1) {
                        draftFilter.effectiveGenres.joinToString(", ")
                    } else {
                        selectedGenreLabel
                    },
                    options = genreOptions,
                    selectedValue = draftFilter.effectiveGenres.firstOrNull() ?: "All",
                    onSelect = { chosen ->
                        val next = draftFilter.withPrimaryGenre(chosen)
                        draftFilter = next
                        viewModel.previewDraftFilter(next)
                    },
                )

                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    VodBrowseViewModel.QUICK_GENRE_PILLS.forEach { genre ->
                        val isSelected = draftFilter.effectiveGenres.any { it.equals(genre, ignoreCase = true) }
                        GlassFilterTagPill(
                            label = genre,
                            isSelected = isSelected,
                            onClick = {
                                val next = draftFilter.withToggledGenre(genre)
                                draftFilter = next
                                viewModel.previewDraftFilter(next)
                            },
                            modifier = Modifier.focusProperties {
                                left = FocusRequester.Cancel
                            },
                        )
                    }
                }
            }

            // 3. SORT BY
            GlassDropdownField(
                sectionLabel = "SORT BY",
                selectedLabel = draftFilter.sort.dropdownLabel,
                options = sortOptions,
                selectedValue = draftFilter.sort,
                onSelect = { sortOption ->
                    val next = draftFilter.copy(sort = sortOption)
                    draftFilter = next
                    viewModel.previewDraftFilter(next)
                },
            )

            // 4. STREMIO CATALOGS
            GlassDropdownField(
                sectionLabel = "STREMIO CATALOGS",
                selectedLabel = draftFilter.catalogSource.label,
                options = catalogOptions,
                selectedValue = draftFilter.catalogSource,
                helperText = if (uiState.stremioCatalogs.isEmpty()) {
                    "Add Stremio add-ons in Settings or Web Companion to unlock more catalogs."
                } else {
                    "${uiState.stremioCatalogs.size} add-on catalog(s) available"
                },
                onSelect = { source ->
                    val next = draftFilter.copy(
                        catalogSource = source,
                        seasonalCollection = if (source is VodCatalogSource.StremioCatalog) {
                            SeasonalCollection.NONE
                        } else {
                            draftFilter.seasonalCollection
                        },
                        genreLabel = "All",
                        selectedGenres = emptySet(),
                    )
                    draftFilter = next
                    viewModel.previewDraftFilter(next)
                },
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
