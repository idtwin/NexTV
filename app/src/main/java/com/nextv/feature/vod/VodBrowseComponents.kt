package com.nextv.feature.vod

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.BookmarkAdded
import androidx.compose.material.icons.rounded.FilterList
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import com.nextv.ui.theme.CinematicGlass
import com.nextv.ui.theme.CinematicGlassPillButton
import com.nextv.ui.theme.CinematicMicroBadge
import com.nextv.ui.theme.CinematicPosterCard
import com.nextv.ui.theme.CinematicPrimaryPillButton
import com.nextv.ui.theme.NexTVLiveRed

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun VodBrowseScreen(
    kind: VodCatalogKind,
    contentFocusRequester: FocusRequester,
    railFocusRequester: FocusRequester,
    onOpenSettings: () -> Unit,
    onOpenVodDetail: (tmdbId: Long, mediaType: String) -> Unit,
    viewModel: VodBrowseViewModel = hiltViewModel(),
) {
    LaunchedEffect(kind) {
        viewModel.initialize(kind)
    }

    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    if (!uiState.hasTmdbKey) {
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
    val heroPlayRequester = remember { FocusRequester() }
    val filterButtonRequester = remember { FocusRequester() }
    val gridRequester = remember { FocusRequester() }
    val restorePosterRequester = remember { FocusRequester() }
    val restoreTmdbId = uiState.lastFocusedTmdbId ?: uiState.items.firstOrNull()?.tmdbId

    LaunchedEffect(isFilterDrawerOpen) {
        if (wasFilterDrawerOpen && !isFilterDrawerOpen) {
            withFrameNanos { }
            runCatching { filterButtonRequester.requestFocus() }
        }
        wasFilterDrawerOpen = isFilterDrawerOpen
    }

    val activeBackdropUrl = uiState.focusedItem?.let { item ->
        item.backdropUrl ?: item.posterUrl
    }
    val filterCount = uiState.filterState.activeFilterCount(includeMediaFilter = false)
    val filterBadge = filterCount.takeIf { it > 0 }?.toString()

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
                .background(CinematicGlass.ObsidianGround.copy(alpha = 0.24f)),
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .focusProperties { canFocus = !isFilterDrawerOpen }
                .padding(start = 84.dp, end = 24.dp, top = 62.dp, bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Compact Hero Spotlight Header
            val focused = uiState.focusedItem
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (focused != null) {
                    val isInWatchlist = focused.mediaKey in uiState.favoriteKeys
                    val metadataParts = buildList {
                        focused.yearLabel?.let(::add)
                        focused.ratingLabel?.let(::add)
                        if (focused.genreNames.isNotEmpty()) {
                            add(focused.genreNames.joinToString(" • "))
                        }
                    }

                    Text(
                        text = focused.title.uppercase(),
                        style = MaterialTheme.typography.headlineMedium.copy(
                            fontSize = 28.sp,
                            lineHeight = 32.sp,
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = 1.0.sp,
                        ),
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.widthIn(max = 680.dp),
                    )

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        if (metadataParts.isNotEmpty()) {
                            Text(
                                text = metadataParts.joinToString(" • "),
                                style = MaterialTheme.typography.bodyMedium,
                                color = Color.White.copy(alpha = 0.86f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        CinematicMicroBadge(text = focused.typeBadgeLabel)
                        CinematicMicroBadge(text = "TMDB")
                        if (uiState.hasRealDebridToken) {
                            CinematicMicroBadge(text = "DEBRID RD")
                        }
                    }

                    if (focused.overview.isNotBlank()) {
                        Text(
                            text = focused.overview,
                            style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 18.sp),
                            color = Color.White.copy(alpha = 0.76f),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.widthIn(max = 620.dp),
                        )
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            CinematicPrimaryPillButton(
                                label = "Play",
                                icon = Icons.Rounded.PlayArrow,
                                onClick = { onOpenVodDetail(focused.tmdbId, focused.mediaType) },
                                height = 36.dp,
                                modifier = Modifier
                                    .focusRequester(heroPlayRequester)
                                    .then(
                                        if (uiState.items.isEmpty()) {
                                            Modifier.focusRequester(contentFocusRequester)
                                        } else {
                                            Modifier
                                        },
                                    )
                                    .focusProperties {
                                        left = railFocusRequester
                                        if (uiState.items.isNotEmpty()) down = gridRequester
                                    },
                            )

                            CinematicGlassPillButton(
                                label = "Filter & Browse",
                                leadingIcon = Icons.Rounded.FilterList,
                                trailingIcon = Icons.Rounded.KeyboardArrowDown,
                                badgeText = filterBadge,
                                isSelected = filterCount > 0,
                                onClick = { isFilterDrawerOpen = true },
                                height = 36.dp,
                                modifier = Modifier
                                    .focusRequester(filterButtonRequester)
                                    .focusProperties {
                                        if (uiState.items.isNotEmpty()) down = gridRequester
                                    },
                            )

                            CinematicGlassPillButton(
                                label = if (isInWatchlist) "In Watchlist" else "Watchlist",
                                leadingIcon = if (isInWatchlist) Icons.Rounded.BookmarkAdded else Icons.Rounded.Add,
                                isSelected = isInWatchlist,
                                onClick = { viewModel.toggleWatchlist(focused) },
                                height = 36.dp,
                                modifier = Modifier.focusProperties {
                                    if (uiState.items.isNotEmpty()) down = gridRequester
                                },
                            )

                            CinematicGlassPillButton(
                                label = "More Info",
                                leadingIcon = Icons.Rounded.Info,
                                onClick = { onOpenVodDetail(focused.tmdbId, focused.mediaType) },
                                height = 36.dp,
                                modifier = Modifier.focusProperties {
                                    if (uiState.items.isNotEmpty()) down = gridRequester
                                },
                            )
                        }

                        Text(
                            text = "${uiState.items.size} titles • ${uiState.filterState.summaryLabel(includeMediaFilter = false)}",
                            style = MaterialTheme.typography.labelMedium,
                            color = Color.White.copy(alpha = 0.68f),
                            maxLines = 1,
                        )
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = kind.screenTitle.uppercase(),
                                style = MaterialTheme.typography.headlineMedium,
                                color = Color.White,
                            )
                            Text(
                                text = uiState.filterState.summaryLabel(includeMediaFilter = false),
                                style = MaterialTheme.typography.bodyMedium,
                                color = Color.White.copy(alpha = 0.72f),
                            )
                        }

                        CinematicGlassPillButton(
                            label = "Filter & Browse",
                            leadingIcon = Icons.Rounded.FilterList,
                            trailingIcon = Icons.Rounded.KeyboardArrowDown,
                            badgeText = filterBadge,
                            isSelected = filterCount > 0,
                            onClick = { isFilterDrawerOpen = true },
                            height = 36.dp,
                            modifier = Modifier
                                .focusRequester(filterButtonRequester)
                                .then(
                                    if (uiState.errorMessage == null && !uiState.isLoading) {
                                        Modifier.focusRequester(contentFocusRequester)
                                    } else {
                                        Modifier
                                    },
                                )
                                .focusProperties { left = railFocusRequester },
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
                            text = "Loading ${kind.screenTitle} from TMDB...",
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
                            Text(
                                text = "No ${kind.screenTitle} matched ${uiState.filterState.summaryLabel(includeMediaFilter = false)}.",
                                style = MaterialTheme.typography.titleMedium,
                                color = Color.White.copy(alpha = 0.82f),
                            )
                            CinematicPrimaryPillButton(
                                label = "Reset Filters",
                                icon = Icons.Rounded.RestartAlt,
                                onClick = viewModel::resetFilter,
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
                            val isRestoreTarget = item.tmdbId == restoreTmdbId
                            VodGridPosterCard(
                                item = item,
                                showDebridBadge = uiState.hasRealDebridToken,
                                modifier = Modifier
                                    .then(
                                        if (isRestoreTarget) {
                                            Modifier
                                                .focusRequester(restorePosterRequester)
                                                .focusRequester(contentFocusRequester)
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
                                            viewModel.rememberFocusedItem(item.tmdbId)
                                        }
                                    },
                                onClick = {
                                    viewModel.rememberFocusedItem(item.tmdbId)
                                    onOpenVodDetail(item.tmdbId, item.mediaType)
                                },
                            )
                        }
                    }
                }
            }
        }

        CinematicFilterBrowseDrawer(
            isOpen = isFilterDrawerOpen,
            currentFilter = uiState.filterState,
            showMediaTypeFilter = false,
            onApply = viewModel::applyFilter,
            onReset = viewModel::resetFilter,
            onDismiss = { isFilterDrawerOpen = false },
        )
    }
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
                            text = "Personal TMDB Metadata Required",
                            style = MaterialTheme.typography.labelMedium,
                            color = Color.White.copy(alpha = 0.68f),
                        )
                    }
                }

                Text(
                    text = "Add your personal TMDB API key in Settings to browse trending, popular, and top-rated ${kind.screenTitle.lowercase()} with 4K backdrops, genre filtering, and BYO Stremio add-on stream resolution.",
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
                        text = "Unable to Load TMDB Catalog",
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
