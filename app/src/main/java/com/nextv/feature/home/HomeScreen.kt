package com.nextv.feature.home

import androidx.activity.compose.BackHandler
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.BookmarkAdded
import androidx.compose.material.icons.rounded.CalendarViewWeek
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.FilterList
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.LiveTv
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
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
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.vector.ImageVector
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
import com.nextv.feature.vod.CinematicFilterBrowseDrawer
import com.nextv.player.PlaybackRequest
import com.nextv.player.ui.NexTVCinemaCurtain
import com.nextv.ui.components.NewEpisodesCornerBadge
import com.nextv.ui.components.NexTVAsyncImage
import com.nextv.ui.components.rememberHdBackdropImageRequest
import com.nextv.ui.navigation.NexTVRoute
import com.nextv.ui.theme.CinematicGlass
import com.nextv.ui.theme.CinematicGlassPillButton
import com.nextv.ui.theme.CinematicMicroBadge
import com.nextv.ui.theme.CinematicPosterCard
import com.nextv.ui.theme.CinematicPrimaryPillButton
import com.nextv.ui.theme.NexTVLiveRed

@OptIn(ExperimentalFoundationApi::class)
private val HomeZeroPivotBringIntoViewSpec = object : BringIntoViewSpec {
    override fun calculateScrollDistance(
        offset: Float,
        size: Float,
        containerSize: Float,
    ): Float {
        val trailingEdge = offset + size
        return when {
            offset >= 0f && trailingEdge <= containerSize -> 0f
            offset < 0f -> offset
            else -> trailingEdge - containerSize
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun HomeScreen(
    contentFocusRequester: FocusRequester,
    railFocusRequester: FocusRequester,
    onNavigateToRoute: (NexTVRoute) -> Unit,
    onOpenVodDetail: (tmdbId: Long, mediaType: String) -> Unit,
    onLaunchPlayback: (PlaybackRequest) -> Unit,
    viewModel: HomeViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val listState = rememberLazyListState()
    val isScrolledBelowFold by remember {
        derivedStateOf { listState.firstVisibleItemIndex > 0 }
    }
    val scrolledScrimAlpha by animateFloatAsState(
        targetValue = if (isScrolledBelowFold) 0.78f else 0f,
        animationSpec = tween(durationMillis = 260),
        label = "homeScrolledDim",
    )

    var isFilterDrawerOpen by remember { mutableStateOf(false) }
    var wasFilterDrawerOpen by remember { mutableStateOf(false) }
    val filterButtonRequester = remember { FocusRequester() }
    val firstShelfFocusRequester = remember { FocusRequester() }
    val epgNowCellFocusRequester = remember { FocusRequester() }

    LaunchedEffect(isFilterDrawerOpen) {
        if (wasFilterDrawerOpen && !isFilterDrawerOpen) {
            withFrameNanos { }
            runCatching { filterButtonRequester.requestFocus() }
        }
        wasFilterDrawerOpen = isFilterDrawerOpen
    }

    LaunchedEffect(uiState.pendingPlaybackRequest) {
        val req = uiState.pendingPlaybackRequest ?: return@LaunchedEffect
        onLaunchPlayback(req)
        viewModel.consumePendingPlaybackRequest()
    }

    LaunchedEffect(uiState.pendingDetailFallback) {
        val (tmdbId, mediaType) = uiState.pendingDetailFallback ?: return@LaunchedEffect
        onOpenVodDetail(tmdbId, mediaType)
        viewModel.consumePendingDetailFallback()
    }

    BackHandler(enabled = uiState.smartPlayCurtain != null) {
        viewModel.cancelSmartPlay()
    }

    val activeBackdropUrl = uiState.spotlightItem?.backdropUrl

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(CinematicGlass.ObsidianGround),
    ) {
        // Full-bleed crossfading Hero Backdrop behind status bar & floating rail
        HomeBackdropLayer(
            backdropUrl = activeBackdropUrl,
            scrolledDimAlpha = scrolledScrimAlpha,
        )

        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = 56.dp)
                .focusProperties { canFocus = !isFilterDrawerOpen && uiState.smartPlayCurtain == null },
        ) {
            CompositionLocalProvider(LocalBringIntoViewSpec provides HomeZeroPivotBringIntoViewSpec) {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(
                        start = 84.dp,
                        end = 24.dp,
                        top = 14.dp,
                        bottom = 28.dp,
                    ),
                    verticalArrangement = Arrangement.spacedBy(24.dp),
                ) {
                item(key = "cinematic_hero_stage") {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        HomeHeroSpotlightBlock(
                            uiState = uiState,
                            contentFocusRequester = contentFocusRequester,
                            railFocusRequester = railFocusRequester,
                            filterButtonRequester = filterButtonRequester,
                            downShelfRequester = firstShelfFocusRequester,
                            onOpenVodDetail = onOpenVodDetail,
                            onSmartPlaySpotlight = viewModel::smartPlaySpotlight,
                            onLaunchPlayback = onLaunchPlayback,
                            onOpenFilterDrawer = { isFilterDrawerOpen = true },
                            onToggleWatchlist = viewModel::toggleWatchlist,
                            onResetFilter = viewModel::resetFilter,
                            onRetryTmdb = viewModel::retryTmdbFetch,
                            onNavigateToRoute = onNavigateToRoute,
                        )

                        Spacer(modifier = Modifier.height(16.dp))

                        if (uiState.continueWatchingItems.isNotEmpty()) {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                CinematicSectionHeader(
                                    title = "CONTINUE WATCHING",
                                    trailingLabel = "${uiState.continueWatchingItems.size} saved",
                                )
                                LazyRow(
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 4.dp),
                                ) {
                                    itemsIndexed(
                                        items = uiState.continueWatchingItems,
                                        key = { _, item -> item.mediaKey },
                                    ) { index, item ->
                                        ContinueWatchingGlassCard(
                                            item = item,
                                            modifier = if (index == 0) {
                                                Modifier
                                                    .focusRequester(firstShelfFocusRequester)
                                                    .focusProperties {
                                                        left = railFocusRequester
                                                        up = contentFocusRequester
                                                    }
                                            } else {
                                                Modifier.focusProperties {
                                                    up = contentFocusRequester
                                                }
                                            },
                                            onClick = { onLaunchPlayback(item.playbackRequest) },
                                        )
                                    }
                                }
                            }
                        } else {
                            HomePrimaryShelfSection(
                                uiState = uiState,
                                railFocusRequester = railFocusRequester,
                                heroFocusRequester = contentFocusRequester,
                                firstShelfFocusRequester = firstShelfFocusRequester,
                                onSpotlightFocused = viewModel::selectSpotlight,
                                onOpenVodDetail = onOpenVodDetail,
                                onNavigateToRoute = onNavigateToRoute,
                                onRetryTmdb = viewModel::retryTmdbFetch,
                                onResetFilter = viewModel::resetFilter,
                            )
                        }
                    }
                }

                if (uiState.continueWatchingItems.isNotEmpty()) {
                    item(key = "primary_trending_section") {
                        HomePrimaryShelfSection(
                            uiState = uiState,
                            railFocusRequester = railFocusRequester,
                            heroFocusRequester = firstShelfFocusRequester,
                            firstShelfFocusRequester = remember { FocusRequester() },
                            onSpotlightFocused = viewModel::selectSpotlight,
                            onOpenVodDetail = onOpenVodDetail,
                            onNavigateToRoute = onNavigateToRoute,
                            onRetryTmdb = viewModel::retryTmdbFetch,
                            onResetFilter = viewModel::resetFilter,
                        )
                    }
                }

                item(key = "now_on_air_section") {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        CinematicSectionHeader(
                            title = "LIVE IPTV CHANNELS • NOW ON AIR",
                            trailingLabel = if (uiState.nowOnAirChannels.isNotEmpty()) {
                                "${uiState.nowOnAirChannels.size} channels"
                            } else {
                                null
                            },
                        )

                        if (uiState.nowOnAirChannels.isEmpty()) {
                            GlassCtaRowCard(
                                title = "No Live IPTV Channels Synced",
                                description = "Add an Xtream Codes portal or M3U playlist in Settings to populate live channels.",
                                actionLabel = "Open Settings",
                                icon = Icons.Rounded.LiveTv,
                                accentColor = NexTVLiveRed,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .focusProperties { left = railFocusRequester },
                                onClick = { onNavigateToRoute(NexTVRoute.Settings) },
                            )
                        } else {
                            LazyRow(
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                contentPadding = PaddingValues(vertical = 4.dp),
                            ) {
                                itemsIndexed(
                                    items = uiState.nowOnAirChannels,
                                    key = { _, item -> item.channel.id },
                                ) { index, card ->
                                    LiveChannelGlassCard(
                                        item = card,
                                        modifier = if (index == 0) {
                                            Modifier.focusProperties { left = railFocusRequester }
                                        } else {
                                            Modifier
                                        },
                                        onClick = { onLaunchPlayback(card.playbackRequest) },
                                    )
                                }
                            }
                        }
                    }
                }

                item(key = "epg_preview_section") {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        CinematicSectionHeader(
                            title = "EPG PROGRAM GUIDE",
                            trailingLabel = if (uiState.epgPreview.rows.isNotEmpty()) {
                                "Select any slot for full guide"
                            } else {
                                null
                            },
                        )

                        GlassEpgPreviewPanel(
                            preview = uiState.epgPreview,
                            railFocusRequester = railFocusRequester,
                            firstNowCellFocusRequester = epgNowCellFocusRequester,
                            onOpenGuide = { onNavigateToRoute(NexTVRoute.Epg) },
                            onOpenSettings = { onNavigateToRoute(NexTVRoute.Settings) },
                        )
                    }
                }
                }
            }
        }

        CinematicFilterBrowseDrawer(
            isOpen = isFilterDrawerOpen,
            currentFilter = uiState.filterState,
            showMediaTypeFilter = true,
            onApply = viewModel::applyFilter,
            onReset = viewModel::resetFilter,
            onDismiss = { isFilterDrawerOpen = false },
        )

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

@Composable
private fun HomeBackdropLayer(
    backdropUrl: String?,
    scrolledDimAlpha: Float,
) {
    Box(modifier = Modifier.fillMaxSize()) {
        Crossfade(
            targetState = backdropUrl,
            animationSpec = tween(durationMillis = 320),
            label = "homeHeroBackdrop",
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
                } else {
                    // Atmospheric cinema sheen when no TMDB artwork is configured yet
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.radialGradient(
                                    colors = listOf(
                                        Color(0x14FFFFFF),
                                        Color.Transparent,
                                    ),
                                ),
                            ),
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
        if (scrolledDimAlpha > 0f) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(CinematicGlass.ObsidianGround.copy(alpha = scrolledDimAlpha)),
            )
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun HomeHeroSpotlightBlock(
    uiState: HomeUiState,
    contentFocusRequester: FocusRequester,
    railFocusRequester: FocusRequester,
    filterButtonRequester: FocusRequester,
    downShelfRequester: FocusRequester,
    onOpenVodDetail: (Long, String) -> Unit,
    onSmartPlaySpotlight: (HomeOnDemandItem) -> Unit,
    onLaunchPlayback: (PlaybackRequest) -> Unit,
    onOpenFilterDrawer: () -> Unit,
    onToggleWatchlist: (HomeOnDemandItem) -> Unit,
    onResetFilter: () -> Unit,
    onRetryTmdb: () -> Unit,
    onNavigateToRoute: (NexTVRoute) -> Unit,
) {
    val spotlight = uiState.spotlightItem
    val filterCount = uiState.filterState.activeFilterCount(includeMediaFilter = true)
    val filterBadge = filterCount.takeIf { it > 0 }?.toString()
    val hasShelfTarget = uiState.onDemandItems.isNotEmpty() || !uiState.hasTmdbKey || uiState.tmdbError != null

    Column(
        modifier = Modifier
            .widthIn(max = 580.dp)
            .height(196.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        when {
            spotlight != null -> {
                val isInWatchlist = spotlight.favoriteKey in uiState.favoriteVodKeys
                val metadataParts = buildList {
                    spotlight.yearLabel?.let(::add)
                    spotlight.ratingLabel?.let(::add)
                    if (spotlight.genreNames.isNotEmpty()) {
                        add(spotlight.genreNames.joinToString(" • "))
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = spotlight.title.uppercase(),
                        style = MaterialTheme.typography.displayMedium.copy(
                            fontSize = 34.sp,
                            lineHeight = 38.sp,
                        ),
                        color = Color.White,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )

                    if (metadataParts.isNotEmpty()) {
                        Text(
                            text = metadataParts.joinToString(" • "),
                            style = MaterialTheme.typography.bodyMedium,
                            color = Color(0xFFB8BDC7),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }

                    Text(
                        text = spotlight.overview.ifBlank {
                            "Featured from your TMDB catalog. Select Play or More Info to inspect cached Real-Debrid and add-on streams."
                        },
                        style = MaterialTheme.typography.bodyLarge.copy(
                            fontSize = 13.5.sp,
                            lineHeight = 18.5.sp,
                        ),
                        color = Color.White.copy(alpha = 0.82f),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CinematicPrimaryPillButton(
                        label = "Play",
                        icon = Icons.Rounded.PlayArrow,
                        onClick = { onSmartPlaySpotlight(spotlight) },
                        modifier = Modifier
                            .focusRequester(contentFocusRequester)
                            .focusProperties {
                                left = railFocusRequester
                                if (hasShelfTarget) down = downShelfRequester
                            },
                    )

                    CinematicGlassPillButton(
                        label = "Filter & Browse",
                        leadingIcon = Icons.Rounded.FilterList,
                        trailingIcon = Icons.Rounded.KeyboardArrowDown,
                        badgeText = filterBadge,
                        isSelected = filterCount > 0,
                        onClick = onOpenFilterDrawer,
                        modifier = Modifier
                            .focusRequester(filterButtonRequester)
                            .focusProperties {
                                if (hasShelfTarget) down = downShelfRequester
                            },
                    )

                    CinematicGlassPillButton(
                        label = if (isInWatchlist) "In Watchlist" else "Watchlist",
                        leadingIcon = if (isInWatchlist) Icons.Rounded.BookmarkAdded else Icons.Rounded.Add,
                        isSelected = isInWatchlist,
                        onClick = { onToggleWatchlist(spotlight) },
                        modifier = Modifier.focusProperties {
                            if (hasShelfTarget) down = downShelfRequester
                        },
                    )

                    CinematicGlassPillButton(
                        label = "More Info",
                        leadingIcon = Icons.Rounded.Info,
                        onClick = { onOpenVodDetail(spotlight.tmdbId, spotlight.mediaType) },
                        modifier = Modifier.focusProperties {
                            if (hasShelfTarget) down = downShelfRequester
                        },
                    )
                }
            }

            uiState.hasTmdbKey && !uiState.isTmdbLoading && uiState.tmdbError == null && !uiState.filterState.isDefault -> {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "NO MATCHING TITLES",
                        style = MaterialTheme.typography.displayMedium.copy(
                            fontSize = 34.sp,
                            lineHeight = 38.sp,
                        ),
                        color = Color.White,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "Active filter (${uiState.filterState.summaryLabel(includeMediaFilter = true)}) returned no TMDB results.",
                        style = MaterialTheme.typography.bodyLarge.copy(fontSize = 14.sp, lineHeight = 20.sp),
                        color = Color.White.copy(alpha = 0.78f),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CinematicPrimaryPillButton(
                        label = "Reset Filters",
                        icon = Icons.Rounded.RestartAlt,
                        onClick = onResetFilter,
                        modifier = Modifier
                            .focusRequester(contentFocusRequester)
                            .focusProperties { left = railFocusRequester },
                    )
                    CinematicGlassPillButton(
                        label = "Filter & Browse",
                        leadingIcon = Icons.Rounded.FilterList,
                        trailingIcon = Icons.Rounded.KeyboardArrowDown,
                        badgeText = filterBadge,
                        isSelected = true,
                        onClick = onOpenFilterDrawer,
                        modifier = Modifier.focusRequester(filterButtonRequester),
                    )
                }
            }

            uiState.liveHero != null -> {
                val liveHero = uiState.liveHero
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = liveHero.programTitle.uppercase(),
                        style = MaterialTheme.typography.displayMedium.copy(
                            fontSize = 34.sp,
                            lineHeight = 38.sp,
                        ),
                        color = Color.White,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Row(
                        modifier = Modifier.height(22.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        CinematicMicroBadge(
                            text = "LIVE NOW",
                            fillColor = NexTVLiveRed.copy(alpha = 0.28f),
                            borderColor = NexTVLiveRed.copy(alpha = 0.78f),
                            textColor = Color.White,
                        )
                        Text(
                            text = listOfNotNull(liveHero.channel.effectiveName, liveHero.timeRangeLabel).joinToString(" • "),
                            style = MaterialTheme.typography.bodyMedium,
                            color = Color.White.copy(alpha = 0.86f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Text(
                        text = liveHero.programDescription
                            ?: "Live IPTV channel ready for immediate playback. Connect TMDB in Settings for on-demand cinema backdrops.",
                        style = MaterialTheme.typography.bodyLarge.copy(fontSize = 13.5.sp, lineHeight = 18.5.sp),
                        color = Color.White.copy(alpha = 0.78f),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CinematicPrimaryPillButton(
                        label = "Watch Live",
                        icon = Icons.Rounded.PlayArrow,
                        onClick = { onLaunchPlayback(liveHero.playbackRequest) },
                        modifier = Modifier
                            .focusRequester(contentFocusRequester)
                            .focusProperties { left = railFocusRequester },
                    )
                    CinematicGlassPillButton(
                        label = "Live TV",
                        leadingIcon = Icons.Rounded.LiveTv,
                        onClick = { onNavigateToRoute(NexTVRoute.LiveTv) },
                    )
                    if (uiState.tmdbError != null) {
                        CinematicGlassPillButton(
                            label = "Retry TMDB",
                            leadingIcon = Icons.Rounded.Refresh,
                            onClick = onRetryTmdb,
                        )
                    } else {
                        CinematicGlassPillButton(
                            label = "Configure TMDB",
                            leadingIcon = Icons.Rounded.Settings,
                            onClick = { onNavigateToRoute(NexTVRoute.Settings) },
                        )
                    }
                }
            }

            else -> {
                val heading = when {
                    uiState.tmdbError != null -> "TMDB FEED UNAVAILABLE"
                    uiState.hasTmdbKey && uiState.isTmdbLoading -> "LOADING TMDB CATALOG"
                    else -> "VIGIL CINEMA"
                }
                val description = when {
                    uiState.tmdbError != null -> uiState.tmdbError
                    uiState.hasTmdbKey && uiState.isTmdbLoading -> "Fetching trending movies and series artwork from TMDB..."
                    else -> "Bring your own IPTV playlists, XMLTV guide, TMDB metadata key, Real-Debrid token, and Stremio add-ons in Settings."
                }
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = heading,
                        style = MaterialTheme.typography.displayMedium.copy(
                            fontSize = 34.sp,
                            lineHeight = 38.sp,
                        ),
                        color = Color.White,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Row(
                        modifier = Modifier.height(22.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        CinematicMicroBadge(text = "BYO SOURCES")
                        CinematicMicroBadge(text = "IPTV + EPG")
                        CinematicMicroBadge(text = "TMDB + DEBRID")
                    }
                    Text(
                        text = description,
                        style = MaterialTheme.typography.bodyLarge.copy(fontSize = 13.5.sp, lineHeight = 18.5.sp),
                        color = Color.White.copy(alpha = 0.78f),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (uiState.tmdbError != null) {
                        CinematicPrimaryPillButton(
                            label = "Retry TMDB",
                            icon = Icons.Rounded.Refresh,
                            onClick = onRetryTmdb,
                            modifier = Modifier
                                .focusRequester(contentFocusRequester)
                                .focusProperties {
                                    left = railFocusRequester
                                    down = downShelfRequester
                                },
                        )
                    } else {
                        CinematicPrimaryPillButton(
                            label = "Set Up Sources",
                            icon = Icons.Rounded.Settings,
                            onClick = { onNavigateToRoute(NexTVRoute.Settings) },
                            modifier = Modifier
                                .focusRequester(contentFocusRequester)
                                .focusProperties {
                                    left = railFocusRequester
                                    if (!uiState.hasTmdbKey) down = downShelfRequester
                                },
                        )
                    }
                    CinematicGlassPillButton(
                        label = "Live TV",
                        leadingIcon = Icons.Rounded.LiveTv,
                        onClick = { onNavigateToRoute(NexTVRoute.LiveTv) },
                    )
                    CinematicGlassPillButton(
                        label = "TV Guide",
                        leadingIcon = Icons.Rounded.CalendarViewWeek,
                        onClick = { onNavigateToRoute(NexTVRoute.Epg) },
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun HomePrimaryShelfSection(
    uiState: HomeUiState,
    railFocusRequester: FocusRequester,
    heroFocusRequester: FocusRequester,
    firstShelfFocusRequester: FocusRequester,
    onSpotlightFocused: (String) -> Unit,
    onOpenVodDetail: (Long, String) -> Unit,
    onNavigateToRoute: (NexTVRoute) -> Unit,
    onRetryTmdb: () -> Unit,
    onResetFilter: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        val headerTitle = if (uiState.onDemandItems.isNotEmpty() || uiState.hasTmdbKey) {
            "TRENDING & RECOMMENDED"
        } else {
            "GET STARTED • BRING YOUR OWN SOURCES"
        }
        val trailing = when {
            uiState.isTmdbLoading -> "Loading TMDB..."
            !uiState.filterState.isDefault -> uiState.filterState.summaryLabel(includeMediaFilter = true)
            uiState.onDemandItems.isNotEmpty() -> "TMDB"
            else -> "Open Settings or Pair by Phone QR"
        }
        CinematicSectionHeader(
            title = headerTitle,
            trailingLabel = trailing,
        )

        when {
            uiState.onDemandItems.isNotEmpty() -> {
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    contentPadding = PaddingValues(vertical = 4.dp),
                ) {
                    itemsIndexed(
                        items = uiState.onDemandItems,
                        key = { _, item -> item.key },
                    ) { index, item ->
                        CinematicPosterCard(
                            title = item.title,
                            posterUrl = item.posterUrl,
                            fallbackIcon = if (item.mediaType == "tv") Icons.Rounded.Tv else Icons.Rounded.Movie,
                            typeBadge = item.mediaTypeLabel,
                            showDebridBadge = uiState.hasRealDebridToken,
                            isWatched = item.isWatched,
                            newEpisodeCount = item.newEpisodeCount,
                            progressFraction = item.progressFraction,
                            modifier = Modifier
                                .size(width = 118.dp, height = 176.dp)
                                .then(
                                    if (index == 0) {
                                        Modifier
                                            .focusRequester(firstShelfFocusRequester)
                                            .focusProperties {
                                                left = railFocusRequester
                                                up = heroFocusRequester
                                            }
                                    } else {
                                        Modifier.focusProperties {
                                            up = heroFocusRequester
                                        }
                                    },
                                )
                                .onFocusChanged { focusState ->
                                    if (focusState.isFocused) {
                                        onSpotlightFocused(item.key)
                                    }
                                },
                            onClick = { onOpenVodDetail(item.tmdbId, item.mediaType) },
                        )
                    }
                }
            }

            uiState.tmdbError != null -> {
                GlassCtaRowCard(
                    title = "TMDB Feed Unavailable",
                    description = uiState.tmdbError,
                    actionLabel = "Retry TMDB",
                    icon = Icons.Rounded.Refresh,
                    accentColor = Color.White,
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(firstShelfFocusRequester)
                        .focusProperties { left = railFocusRequester },
                    onClick = onRetryTmdb,
                )
            }

            uiState.hasTmdbKey && !uiState.isTmdbLoading -> {
                GlassCtaRowCard(
                    title = "No Titles Match Your Filter",
                    description = "Try clearing the active genre or rating threshold to browse full TMDB catalogs.",
                    actionLabel = "Reset Filters",
                    icon = Icons.Rounded.RestartAlt,
                    accentColor = Color.White,
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(firstShelfFocusRequester)
                        .focusProperties { left = railFocusRequester },
                    onClick = onResetFilter,
                )
            }

            uiState.isTmdbLoading -> {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(176.dp)
                        .clip(CinematicGlass.CardShape)
                        .background(CinematicGlass.GlassSurfaceCard)
                        .border(1.dp, CinematicGlass.GlassBorder, CinematicGlass.CardShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "Loading TMDB Trending & Recommended...",
                        style = MaterialTheme.typography.titleMedium,
                        color = Color.White.copy(alpha = 0.72f),
                    )
                }
            }

            else -> {
                val onboardingCards = listOf(
                    OnboardingSourceTile(
                        title = "TMDB Catalog",
                        subtitle = "Add your personal API key for 4K hero artwork & metadata",
                        icon = Icons.Rounded.Movie,
                        route = NexTVRoute.Settings,
                    ),
                    OnboardingSourceTile(
                        title = "Real-Debrid Cloud",
                        subtitle = "Connect your private RD token for cached stream resolution",
                        icon = Icons.Rounded.Key,
                        route = NexTVRoute.Settings,
                    ),
                    OnboardingSourceTile(
                        title = "Live IPTV & EPG",
                        subtitle = "Sync Xtream Codes or M3U + XMLTV channels",
                        icon = Icons.Rounded.LiveTv,
                        route = NexTVRoute.Settings,
                    ),
                    OnboardingSourceTile(
                        title = "Stremio Add-ons",
                        subtitle = "Attach BYO manifest URLs or pair instantly via Phone QR",
                        icon = Icons.Rounded.Extension,
                        route = NexTVRoute.Settings,
                    ),
                    OnboardingSourceTile(
                        title = "Debrid Search",
                        subtitle = "Search TMDB titles & inspect cached streams",
                        icon = Icons.Rounded.Search,
                        route = NexTVRoute.SearchTorrents,
                    ),
                )
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    contentPadding = PaddingValues(vertical = 4.dp),
                ) {
                    itemsIndexed(onboardingCards) { index, card ->
                        OnboardingGlassTileCard(
                            tile = card,
                            modifier = if (index == 0) {
                                Modifier
                                    .focusRequester(firstShelfFocusRequester)
                                    .focusProperties {
                                        left = railFocusRequester
                                        up = heroFocusRequester
                                    }
                            } else {
                                Modifier.focusProperties {
                                    up = heroFocusRequester
                                }
                            },
                            onClick = { onNavigateToRoute(card.route) },
                        )
                    }
                }
            }
        }
    }
}

private data class OnboardingSourceTile(
    val title: String,
    val subtitle: String,
    val icon: ImageVector,
    val route: NexTVRoute,
)

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun OnboardingGlassTileCard(
    tile: OnboardingSourceTile,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        modifier = modifier.size(width = 198.dp, height = 136.dp),
        shape = ClickableSurfaceDefaults.shape(shape = CinematicGlass.CardShape),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.04f),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = CinematicGlass.GlassSurfaceCard,
            contentColor = Color.White,
            focusedContainerColor = CinematicGlass.GlassSurfaceCardFocused,
            focusedContentColor = Color.White,
        ),
        border = ClickableSurfaceDefaults.border(
            border = Border(border = BorderStroke(1.dp, CinematicGlass.GlassBorder), shape = CinematicGlass.CardShape),
            focusedBorder = Border(border = BorderStroke(2.dp, Color.White), shape = CinematicGlass.CardShape),
        ),
        glow = ClickableSurfaceDefaults.glow(
            focusedGlow = Glow(elevationColor = CinematicGlass.GlassGlowSecondary, elevation = 12.dp),
        ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(14.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.14f))
                    .border(1.dp, Color.White.copy(alpha = 0.22f), CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = tile.icon,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(17.dp),
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    text = tile.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = tile.subtitle,
                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = 11.sp, lineHeight = 15.sp),
                    color = Color.White.copy(alpha = 0.70f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun ContinueWatchingGlassCard(
    item: HomeContinueWatchingItem,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        modifier = modifier.size(width = 228.dp, height = 108.dp),
        shape = ClickableSurfaceDefaults.shape(shape = CinematicGlass.CardShape),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.04f),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = CinematicGlass.GlassSurfaceCard,
            contentColor = Color.White,
            focusedContainerColor = CinematicGlass.GlassSurfaceCardFocused,
            focusedContentColor = Color.White,
        ),
        border = ClickableSurfaceDefaults.border(
            border = Border(border = BorderStroke(1.dp, CinematicGlass.GlassBorder), shape = CinematicGlass.CardShape),
            focusedBorder = Border(border = BorderStroke(2.5.dp, Color.White), shape = CinematicGlass.CardShape),
        ),
        glow = ClickableSurfaceDefaults.glow(
            focusedGlow = Glow(elevationColor = CinematicGlass.GlassGlowSecondary, elevation = 12.dp),
        ),
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            NexTVAsyncImage(
                url = item.imageUrl,
                contentDescription = item.title,
                fallbackIcon = Icons.Rounded.Movie,
                fallbackLabel = item.title,
                modifier = Modifier.fillMaxSize(),
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0.0f to Color.Black.copy(alpha = 0.25f),
                            0.45f to Color.Black.copy(alpha = 0.58f),
                            1.0f to Color.Black.copy(alpha = 0.92f),
                        ),
                    ),
            )
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(12.dp),
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    CinematicMicroBadge(text = item.mediaTypeLabel)
                    if (item.newEpisodeCount > 0) {
                        NewEpisodesCornerBadge(
                            count = item.newEpisodeCount,
                            expanded = false,
                        )
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = item.title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = item.subtitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White.copy(alpha = 0.74f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    GlassLinearProgressBar(
                        fraction = item.progressFraction,
                        fillColor = Color.White,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun LiveChannelGlassCard(
    item: HomeLiveChannelCard,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        modifier = modifier.size(width = 216.dp, height = 112.dp),
        shape = ClickableSurfaceDefaults.shape(shape = CinematicGlass.CardShape),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.04f),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = CinematicGlass.GlassSurfaceCard,
            contentColor = Color.White,
            focusedContainerColor = CinematicGlass.GlassSurfaceCardFocused,
            focusedContentColor = Color.White,
        ),
        border = ClickableSurfaceDefaults.border(
            border = Border(border = BorderStroke(1.dp, CinematicGlass.GlassBorder), shape = CinematicGlass.CardShape),
            focusedBorder = Border(border = BorderStroke(2.5.dp, Color.White), shape = CinematicGlass.CardShape),
        ),
        glow = ClickableSurfaceDefaults.glow(
            focusedGlow = Glow(elevationColor = CinematicGlass.GlassGlowSecondary, elevation = 12.dp),
        ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(12.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                NexTVAsyncImage(
                    url = item.channel.logoUrl,
                    contentDescription = item.channel.effectiveName,
                    fallbackIcon = Icons.Rounded.LiveTv,
                    fallbackLabel = item.channel.effectiveName,
                    modifier = Modifier
                        .size(30.dp)
                        .clip(RoundedCornerShape(7.dp)),
                )
                Text(
                    text = item.channel.effectiveName,
                    style = MaterialTheme.typography.titleSmall,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                CinematicMicroBadge(
                    text = "LIVE",
                    fillColor = NexTVLiveRed.copy(alpha = 0.25f),
                    borderColor = NexTVLiveRed.copy(alpha = 0.72f),
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = item.programTitle,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = item.programSubtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White.copy(alpha = 0.68f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            GlassLinearProgressBar(
                fraction = if (item.hasGuideData) item.progressFraction else 0f,
                fillColor = NexTVLiveRed,
            )
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun GlassEpgPreviewPanel(
    preview: HomeEpgPreview,
    railFocusRequester: FocusRequester,
    firstNowCellFocusRequester: FocusRequester,
    onOpenGuide: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    if (preview.rows.isEmpty()) {
        GlassCtaRowCard(
            title = "TV Guide Ready Once Channels Sync",
            description = "Sync an IPTV playlist and XMLTV feed in Settings to view live half-hour time slots here.",
            actionLabel = "Configure EPG",
            icon = Icons.Rounded.CalendarViewWeek,
            accentColor = Color.White,
            modifier = Modifier
                .fillMaxWidth()
                .focusProperties { left = railFocusRequester },
            onClick = onOpenSettings,
        )
        return
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(CinematicGlass.CardShape)
            .background(CinematicGlass.GlassSurfaceCard)
            .border(1.dp, CinematicGlass.GlassBorder, CinematicGlass.CardShape)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "CHANNEL",
                style = MaterialTheme.typography.labelSmall,
                color = Color.White.copy(alpha = 0.56f),
                modifier = Modifier.width(136.dp),
            )
            preview.slotLabels.forEachIndexed { idx, slotLabel ->
                Text(
                    text = if (idx == 0) "$slotLabel • NOW" else slotLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (idx == 0) Color.White else Color.White.copy(alpha = 0.68f),
                    fontWeight = if (idx == 0) FontWeight.Bold else FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
            }
        }

        preview.rows.forEachIndexed { rowIndex, row ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    modifier = Modifier.width(136.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    NexTVAsyncImage(
                        url = row.channel.logoUrl,
                        contentDescription = row.channel.effectiveName,
                        fallbackLabel = row.channel.effectiveName,
                        modifier = Modifier
                            .size(28.dp)
                            .clip(RoundedCornerShape(6.dp)),
                    )
                    Text(
                        text = row.channel.effectiveName,
                        style = MaterialTheme.typography.titleSmall,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                row.cells.forEach { cell ->
                    val cellShape = RoundedCornerShape(9.dp)
                    Surface(
                        onClick = onOpenGuide,
                        modifier = Modifier
                            .weight(1f)
                            .height(40.dp)
                            .then(
                                if (rowIndex == 0 && cell.slotIndex == 0) {
                                    Modifier.focusRequester(firstNowCellFocusRequester)
                                } else {
                                    Modifier
                                },
                            )
                            .then(
                                if (cell.slotIndex == 0) {
                                    Modifier.focusProperties { left = railFocusRequester }
                                } else {
                                    Modifier
                                },
                            ),
                        shape = ClickableSurfaceDefaults.shape(shape = cellShape),
                        colors = ClickableSurfaceDefaults.colors(
                            containerColor = if (cell.isLiveSlot && cell.hasGuideData) {
                                Color.White.copy(alpha = 0.16f)
                            } else {
                                Color.White.copy(alpha = 0.06f)
                            },
                            contentColor = if (cell.hasGuideData) Color.White else Color.White.copy(alpha = 0.54f),
                            focusedContainerColor = Color.White.copy(alpha = 0.28f),
                            focusedContentColor = Color.White,
                        ),
                        border = ClickableSurfaceDefaults.border(
                            border = Border(
                                border = BorderStroke(
                                    width = 1.dp,
                                    color = if (cell.isLiveSlot && cell.hasGuideData) {
                                        Color.White.copy(alpha = 0.36f)
                                    } else {
                                        Color.White.copy(alpha = 0.12f)
                                    },
                                ),
                                shape = cellShape,
                            ),
                            focusedBorder = Border(border = BorderStroke(2.dp, Color.White), shape = cellShape),
                        ),
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 10.dp),
                            contentAlignment = Alignment.CenterStart,
                        ) {
                            Text(
                                text = cell.programTitle,
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun GlassCtaRowCard(
    title: String,
    description: String,
    actionLabel: String,
    icon: ImageVector,
    accentColor: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        modifier = modifier.heightIn(min = 78.dp),
        shape = ClickableSurfaceDefaults.shape(shape = CinematicGlass.CardShape),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.015f),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = CinematicGlass.GlassSurfaceCard,
            contentColor = Color.White,
            focusedContainerColor = CinematicGlass.GlassSurfaceCardFocused,
            focusedContentColor = Color.White,
        ),
        border = ClickableSurfaceDefaults.border(
            border = Border(border = BorderStroke(1.dp, CinematicGlass.GlassBorder), shape = CinematicGlass.CardShape),
            focusedBorder = Border(border = BorderStroke(2.dp, Color.White), shape = CinematicGlass.CardShape),
        ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(accentColor.copy(alpha = 0.18f))
                    .border(1.dp, accentColor.copy(alpha = 0.36f), CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = accentColor,
                    modifier = Modifier.size(20.dp),
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.White.copy(alpha = 0.72f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(
                text = actionLabel,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = Color.White,
            )
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun CinematicSectionHeader(
    title: String,
    trailingLabel: String? = null,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = 11.sp,
                letterSpacing = 1.4.sp,
                fontWeight = FontWeight.SemiBold,
            ),
            color = Color.White.copy(alpha = 0.74f),
        )
        if (!trailingLabel.isNullOrBlank()) {
            Text(
                text = trailingLabel,
                style = MaterialTheme.typography.labelSmall,
                color = Color.White.copy(alpha = 0.58f),
            )
        }
    }
}

@Composable
private fun GlassLinearProgressBar(
    fraction: Float,
    fillColor: Color,
) {
    val clamped = fraction.coerceIn(0f, 1f)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(3.dp)
            .clip(CircleShape)
            .background(Color.White.copy(alpha = 0.22f)),
    ) {
        if (clamped > 0f) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(clamped)
                    .fillMaxHeight()
                    .clip(CircleShape)
                    .background(fillColor),
            )
        }
    }
}
