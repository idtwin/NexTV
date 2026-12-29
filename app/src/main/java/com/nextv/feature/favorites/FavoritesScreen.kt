package com.nextv.feature.favorites

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed as gridItemsIndexed
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.LiveTv
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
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
import com.nextv.data.db.entity.vodMediaKey
import com.nextv.data.metadata.WatchTrackingKeys
import com.nextv.feature.vod.VodGridPosterCard
import com.nextv.player.PlaybackRequest
import com.nextv.player.ui.NexTVCinemaCurtain
import com.nextv.ui.components.EditorialUnderlineTabs
import com.nextv.ui.components.NewEpisodesCornerBadge
import com.nextv.ui.components.NexTVAsyncImage
import com.nextv.ui.components.VodQuickActionTarget
import com.nextv.ui.components.VodQuickActionsSheet
import com.nextv.ui.components.tvLongPressAndMenu
import com.nextv.ui.theme.CinematicGlass
import com.nextv.ui.theme.CinematicMicroBadge
import com.nextv.ui.theme.NexTVAmber
import com.nextv.ui.theme.NexTVLiveRed
import com.nextv.ui.theme.NexTVTextPrimary
import com.nextv.ui.theme.NexTVTextSecondary
import com.nextv.ui.theme.appleTvFocusBloom

enum class WatchlistTab(val label: String) {
    MOVIES_AND_SERIES("Movies & Series"),
    LIVE_CHANNELS("Live Channels"),
    CONTINUE_WATCHING("Continue Watching"),
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun FavoritesScreen(
    contentFocusRequester: FocusRequester,
    railFocusRequester: FocusRequester,
    onOpenLiveTv: () -> Unit,
    onOpenMovies: () -> Unit,
    onOpenVodDetail: (tmdbId: Long, mediaType: String) -> Unit,
    onOpenVodDetailWithPicker: (tmdbId: Long, mediaType: String) -> Unit = onOpenVodDetail,
    onLaunchPlayback: (PlaybackRequest) -> Unit,
    viewModel: FavoritesViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    var selectedTabName by rememberSaveable { mutableStateOf(WatchlistTab.MOVIES_AND_SERIES.name) }
    val selectedTab = WatchlistTab.entries.firstOrNull { it.name == selectedTabName } ?: WatchlistTab.MOVIES_AND_SERIES

    val tabRequesters = remember {
        WatchlistTab.entries.associateWith { FocusRequester() }
    }
    val activeTabRequester = tabRequesters.getValue(selectedTab)
    val firstContentRequester = remember { FocusRequester() }
    val cardRequesters = remember { mutableMapOf<String, FocusRequester>() }
    var quickActionTarget by remember { mutableStateOf<VodQuickActionTarget?>(null) }
    var lastQuickActionRequester by remember { mutableStateOf<FocusRequester?>(null) }
    var wasQuickActionOpen by remember { mutableStateOf(false) }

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

    LaunchedEffect(quickActionTarget) {
        val isOpen = quickActionTarget != null
        if (wasQuickActionOpen && !isOpen && uiState.smartPlayCurtain == null) {
            withFrameNanos { }
            val restored = runCatching { (lastQuickActionRequester ?: firstContentRequester).requestFocus() }.getOrElse { false }
            if (!restored) {
                runCatching { activeTabRequester.requestFocus() }
            }
        }
        wasQuickActionOpen = isOpen
    }

    val isPlayerOverlayActive = com.nextv.ui.components.LocalIsPlayerOverlayActive.current
    BackHandler(enabled = !isPlayerOverlayActive && uiState.smartPlayCurtain != null) {
        viewModel.cancelSmartPlay()
    }

    val isOverlayOpen = quickActionTarget != null || uiState.smartPlayCurtain != null

    val effectiveTabRequesters = remember(selectedTab, contentFocusRequester, tabRequesters) {
        tabRequesters.mapValues { (tab, req) ->
            if (tab == selectedTab) contentFocusRequester else req
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(CinematicGlass.ObsidianGround),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .focusProperties { canFocus = !isOverlayOpen }
                .padding(horizontal = 24.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "Watchlist",
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = NexTVTextPrimary,
                )
                Text(
                    text = "Saved movies and series, favorite live channels, and in-progress playback.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = CinematicGlass.MutedMeta,
                )
            }

            EditorialUnderlineTabs(
                tabs = WatchlistTab.entries,
                selectedTab = selectedTab,
                labelProvider = { tab ->
                    val count = when (tab) {
                        WatchlistTab.MOVIES_AND_SERIES -> uiState.watchlistItems.size
                        WatchlistTab.LIVE_CHANNELS -> uiState.favoriteChannels.size
                        WatchlistTab.CONTINUE_WATCHING -> uiState.continueWatching.size
                    }
                    if (count > 0) "${tab.label} ($count)" else tab.label
                },
                onSelect = { tab -> selectedTabName = tab.name },
                tabRequesters = effectiveTabRequesters,
                leftFocusRequester = railFocusRequester,
                downFocusRequester = firstContentRequester,
                trailingHint = when (selectedTab) {
                    WatchlistTab.MOVIES_AND_SERIES -> if (uiState.watchlistItems.isNotEmpty()) "Hold OK or Menu for Options" else null
                    WatchlistTab.CONTINUE_WATCHING -> if (uiState.continueWatching.isNotEmpty()) "Hold OK or Menu for Options" else null
                    WatchlistTab.LIVE_CHANNELS -> null
                },
            )

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
            ) {
                when (selectedTab) {
                    WatchlistTab.MOVIES_AND_SERIES -> {
                        if (uiState.watchlistItems.isEmpty()) {
                            FavoritesEmptyCtaCard(
                                title = "Your Watchlist Is Empty",
                                description = "Open any Movie or TV Series detail screen and select Watchlist to bookmark it here.",
                                actionLabel = "Browse Movies",
                                icon = Icons.Rounded.BookmarkBorder,
                                accentColor = Color.White,
                                modifier = Modifier
                                    .focusRequester(firstContentRequester)
                                    .focusProperties {
                                        left = railFocusRequester
                                        up = contentFocusRequester
                                    },
                                onClick = onOpenMovies,
                            )
                        } else {
                            LazyVerticalGrid(
                                columns = GridCells.Adaptive(minSize = 128.dp),
                                modifier = Modifier
                                    .fillMaxSize()
                                    .focusRestorer(firstContentRequester),
                                horizontalArrangement = Arrangement.spacedBy(14.dp),
                                verticalArrangement = Arrangement.spacedBy(16.dp),
                                contentPadding = PaddingValues(top = 6.dp, bottom = 24.dp, start = 4.dp, end = 4.dp),
                            ) {
                                gridItemsIndexed(
                                    items = uiState.watchlistItems,
                                    key = { _, item -> item.mediaKey },
                                ) { index, item ->
                                    val isWatched = item.mediaType == "movie" &&
                                        item.tmdbId > 0L &&
                                        WatchTrackingKeys.movieKey(item.tmdbId) in uiState.watchedKeys
                                    val newEpCount = if (item.mediaType == "tv" && item.tmdbId > 0L) {
                                        uiState.unwatchedEpisodeCounts[item.tmdbId.toInt()] ?: 0
                                    } else {
                                        0
                                    }
                                    val itemRequester = cardRequesters.getOrPut("wl:${item.mediaKey}") { FocusRequester() }
                                    VodGridPosterCard(
                                        item = item,
                                        cardWidthDp = 126,
                                        isWatched = isWatched,
                                        newEpisodeCount = newEpCount,
                                        modifier = Modifier
                                            .focusRequester(itemRequester)
                                            .then(
                                                if (index == 0) {
                                                    Modifier
                                                        .focusRequester(firstContentRequester)
                                                        .focusProperties {
                                                            left = railFocusRequester
                                                            up = contentFocusRequester
                                                        }
                                                } else if (index < 6) {
                                                    Modifier.focusProperties { up = contentFocusRequester }
                                                } else {
                                                    Modifier
                                                },
                                            ),
                                        onClick = { onOpenVodDetail(item.tmdbId, item.mediaType) },
                                        onQuickActions = {
                                            lastQuickActionRequester = itemRequester
                                            quickActionTarget = VodQuickActionTarget(
                                                tmdbId = item.tmdbId,
                                                mediaType = item.mediaType,
                                                title = item.title,
                                                subtitle = listOfNotNull(item.yearLabel, item.ratingLabel)
                                                    .joinToString(" • ")
                                                    .ifBlank { null },
                                                posterUrl = item.posterUrl,
                                                backdropUrl = item.backdropUrl,
                                                releaseYear = item.yearLabel,
                                                rawRating = item.rawRating,
                                                isResume = item.progressFraction > 0.01f,
                                            )
                                        },
                                    )
                                }
                            }
                        }
                    }

                    WatchlistTab.LIVE_CHANNELS -> {
                        if (uiState.favoriteChannels.isEmpty()) {
                            FavoritesEmptyCtaCard(
                                title = "No Favorite Live Channels",
                                description = "Press the star icon on any channel in Live TV to pin it here for instant access.",
                                actionLabel = "Browse Live TV",
                                icon = Icons.Rounded.LiveTv,
                                accentColor = NexTVLiveRed,
                                modifier = Modifier
                                    .focusRequester(firstContentRequester)
                                    .focusProperties {
                                        left = railFocusRequester
                                        up = contentFocusRequester
                                    },
                                onClick = onOpenLiveTv,
                            )
                        } else {
                            LazyVerticalGrid(
                                columns = GridCells.Adaptive(minSize = 224.dp),
                                modifier = Modifier
                                    .fillMaxSize()
                                    .focusRestorer(firstContentRequester),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                                contentPadding = PaddingValues(top = 6.dp, bottom = 24.dp, start = 4.dp, end = 4.dp),
                            ) {
                                gridItemsIndexed(
                                    items = uiState.favoriteChannels,
                                    key = { _, card -> card.channel.id },
                                ) { index, card ->
                                    FavoriteChannelCard(
                                        item = card,
                                        modifier = if (index == 0) {
                                            Modifier
                                                .focusRequester(firstContentRequester)
                                                .focusProperties {
                                                    left = railFocusRequester
                                                    up = contentFocusRequester
                                                }
                                        } else if (index < 3) {
                                            Modifier.focusProperties { up = contentFocusRequester }
                                        } else {
                                            Modifier
                                        },
                                        onClick = { onLaunchPlayback(card.playbackRequest) },
                                    )
                                }
                            }
                        }
                    }

                    WatchlistTab.CONTINUE_WATCHING -> {
                        if (uiState.continueWatching.isEmpty()) {
                            FavoritesEmptyCtaCard(
                                title = "No In-Progress Playback Yet",
                                description = "Start watching a movie or episode to resume right where you left off.",
                                actionLabel = "Browse Movies",
                                icon = Icons.Rounded.Movie,
                                accentColor = NexTVAmber,
                                modifier = Modifier
                                    .focusRequester(firstContentRequester)
                                    .focusProperties {
                                        left = railFocusRequester
                                        up = contentFocusRequester
                                    },
                                onClick = onOpenMovies,
                            )
                        } else {
                            LazyRow(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .focusRestorer(firstContentRequester),
                                horizontalArrangement = Arrangement.spacedBy(14.dp),
                                contentPadding = PaddingValues(top = 8.dp, start = 4.dp, end = 4.dp),
                            ) {
                                itemsIndexed(
                                    items = uiState.continueWatching,
                                    key = { _, item -> item.mediaKey },
                                ) { index, item ->
                                    val itemRequester = cardRequesters.getOrPut("cw:${item.mediaKey}") { FocusRequester() }
                                    ContinueWatchingCard(
                                        item = item,
                                        playModifier = Modifier
                                            .focusRequester(itemRequester)
                                            .then(
                                                if (index == 0) {
                                                    Modifier
                                                        .focusRequester(firstContentRequester)
                                                        .focusProperties {
                                                            left = railFocusRequester
                                                            up = contentFocusRequester
                                                        }
                                                } else {
                                                    Modifier.focusProperties { up = contentFocusRequester }
                                                },
                                            )
                                            .tvLongPressAndMenu(
                                                onTrigger = {
                                                    lastQuickActionRequester = itemRequester
                                                    quickActionTarget = VodQuickActionTarget(
                                                        tmdbId = item.tmdbId?.toLong() ?: 0L,
                                                        mediaType = item.mediaType,
                                                        title = item.title,
                                                        subtitle = item.remainingLabel,
                                                        posterUrl = item.posterUrl,
                                                        backdropUrl = item.posterUrl,
                                                        continueWatchingMediaKey = item.mediaKey,
                                                        isResume = true,
                                                        seasonNumber = item.seasonNumber,
                                                        episodeNumber = item.episodeNumber,
                                                    )
                                                },
                                            ),
                                        clearModifier = Modifier.focusProperties { up = contentFocusRequester },
                                        onPlay = { onLaunchPlayback(item.playbackRequest) },
                                        onRemove = { viewModel.removeWatchProgress(item.mediaKey) },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        quickActionTarget?.let { target ->
            val watchedKey = when {
                target.continueWatchingMediaKey != null -> {
                    val coords = WatchTrackingKeys.parseEpisodeCoords(target.continueWatchingMediaKey)
                    if (coords != null) {
                        WatchTrackingKeys.episodeKey(coords.first, coords.second, coords.third)
                    } else {
                        WatchTrackingKeys.movieKey(target.tmdbId)
                    }
                }
                target.mediaType == "tv" -> WatchTrackingKeys.seriesKey(target.tmdbId)
                else -> WatchTrackingKeys.movieKey(target.tmdbId)
            }
            val isWatched = target.tmdbId > 0L && watchedKey in uiState.watchedKeys
            val isInWatchlist = target.tmdbId > 0L && uiState.watchlistItems.any {
                it.mediaKey == vodMediaKey(target.mediaType, target.tmdbId)
            }
            VodQuickActionsSheet(
                target = target,
                isWatched = isWatched,
                isInWatchlist = isInWatchlist,
                onPlayBestSource = { viewModel.smartPlayQuickAction(target) },
                onChooseSource = {
                    if (target.tmdbId > 0L) {
                        onOpenVodDetailWithPicker(target.tmdbId, target.mediaType)
                    }
                },
                onOpenDetails = {
                    if (target.tmdbId > 0L) {
                        onOpenVodDetail(target.tmdbId, target.mediaType)
                    }
                },
                onToggleWatched = { viewModel.toggleWatched(target) },
                onToggleWatchlist = { viewModel.toggleWatchlist(target) },
                onRemoveFromContinueWatching = target.continueWatchingMediaKey?.let { key ->
                    { viewModel.removeWatchProgress(key) }
                },
                onDismiss = { quickActionTarget = null },
            )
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

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun ContinueWatchingCard(
    item: ContinueWatchingCardUi,
    playModifier: Modifier,
    clearModifier: Modifier,
    onPlay: () -> Unit,
    onRemove: () -> Unit,
) {
    val cardShape = RoundedCornerShape(10.dp)
    val btnShape = RoundedCornerShape(10.dp)
    var isPlayFocused by remember { mutableStateOf(false) }
    var isClearFocused by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .width(268.dp)
            .clip(cardShape)
            .background(Color(0xFF101216))
            .border(
                CinematicGlass.TopLitGlassStrokeWidth,
                CinematicGlass.TopLitGlassBorderBrush,
                cardShape,
            ),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(112.dp),
        ) {
            NexTVAsyncImage(
                url = item.posterUrl,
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
                            colors = listOf(
                                Color.Transparent,
                                Color(0xE008090C),
                            ),
                        ),
                    ),
            )
            if (item.newEpisodeCount > 0) {
                NewEpisodesCornerBadge(
                    count = item.newEpisodeCount,
                    expanded = true,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(8.dp),
                )
            }
            Column(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = item.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Medium,
                    color = NexTVTextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = item.mediaTypeLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = NexTVAmber,
                    )
                    Text(
                        text = item.remainingLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = CinematicGlass.MutedMeta,
                    )
                }
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(3.dp)
                .background(Color(0x1FFFFFFF)),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(item.progressFraction.coerceIn(0f, 1f))
                    .fillMaxHeight()
                    .background(NexTVAmber),
            )
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Surface(
                onClick = onPlay,
                modifier = playModifier
                    .weight(1f)
                    .height(36.dp)
                    .appleTvFocusBloom(
                        isFocused = isPlayFocused,
                        cornerRadius = 10.dp,
                        focusedScale = 1.03f,
                        maxAlpha = 0.24f,
                        spread = 7.dp,
                    )
                    .onFocusChanged { isPlayFocused = it.isFocused },
                shape = ClickableSurfaceDefaults.shape(shape = btnShape),
                scale = ClickableSurfaceDefaults.scale(focusedScale = 1.0f),
                colors = ClickableSurfaceDefaults.colors(
                    containerColor = Color(0xFFF5F7FA),
                    contentColor = CinematicGlass.ObsidianGround,
                    focusedContainerColor = Color.White,
                    focusedContentColor = CinematicGlass.ObsidianGround,
                ),
                border = ClickableSurfaceDefaults.border(
                    border = Border(
                        border = BorderStroke(
                            CinematicGlass.TopLitGlassStrokeWidth,
                            Color.White.copy(alpha = 0.65f),
                        ),
                        shape = btnShape,
                    ),
                    focusedBorder = Border(
                        border = BorderStroke(CinematicGlass.FocusRimWidth, Color.White),
                        shape = btnShape,
                    ),
                ),
                glow = ClickableSurfaceDefaults.glow(focusedGlow = Glow.None),
            ) {
                Row(
                    modifier = Modifier.fillMaxSize(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PlayArrow,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Text(
                        text = "Resume",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }

            Surface(
                onClick = onRemove,
                modifier = clearModifier
                    .size(width = 76.dp, height = 36.dp)
                    .appleTvFocusBloom(
                        isFocused = isClearFocused,
                        cornerRadius = 10.dp,
                        focusedScale = 1.03f,
                        maxAlpha = 0.20f,
                        spread = 7.dp,
                    )
                    .onFocusChanged { isClearFocused = it.isFocused },
                shape = ClickableSurfaceDefaults.shape(shape = btnShape),
                scale = ClickableSurfaceDefaults.scale(focusedScale = 1.0f),
                colors = ClickableSurfaceDefaults.colors(
                    containerColor = Color(0x14FFFFFF),
                    contentColor = NexTVTextSecondary,
                    focusedContainerColor = Color(0x28FFFFFF),
                    focusedContentColor = Color.White,
                ),
                border = ClickableSurfaceDefaults.border(
                    border = Border(
                        border = BorderStroke(
                            CinematicGlass.TopLitGlassStrokeWidth,
                            CinematicGlass.TopLitGlassBorderBrush,
                        ),
                        shape = btnShape,
                    ),
                    focusedBorder = Border(
                        border = BorderStroke(CinematicGlass.FocusRimWidth, Color.White),
                        shape = btnShape,
                    ),
                ),
                glow = ClickableSurfaceDefaults.glow(focusedGlow = Glow.None),
            ) {
                Row(
                    modifier = Modifier.fillMaxSize(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteOutline,
                        contentDescription = "Remove from Continue Watching",
                        modifier = Modifier.size(15.dp),
                    )
                    Text(
                        text = "Clear",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Medium,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun FavoriteChannelCard(
    item: FavoriteChannelCardUi,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(10.dp)
    var isFocused by remember { mutableStateOf(false) }

    Surface(
        onClick = onClick,
        modifier = modifier
            .height(112.dp)
            .appleTvFocusBloom(
                isFocused = isFocused,
                cornerRadius = 10.dp,
                focusedScale = 1.025f,
                maxAlpha = 0.22f,
                spread = 8.dp,
            )
            .onFocusChanged { isFocused = it.isFocused },
        shape = ClickableSurfaceDefaults.shape(shape = shape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = Color(0xFF101216),
            contentColor = NexTVTextPrimary,
            focusedContainerColor = Color(0xFF1B1E24),
            focusedContentColor = Color.White,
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
                        .size(32.dp)
                        .clip(RoundedCornerShape(7.dp)),
                )
                Text(
                    text = item.channel.effectiveName,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Medium,
                    color = NexTVTextPrimary,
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
                    color = NexTVTextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = item.programSubtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = CinematicGlass.MutedMeta,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(3.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(Color(0x1FFFFFFF)),
            ) {
                if (item.hasGuideData && item.progressFraction > 0f) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(item.progressFraction.coerceIn(0f, 1f))
                            .fillMaxHeight()
                            .background(NexTVLiveRed),
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun FavoritesEmptyCtaCard(
    title: String,
    description: String,
    actionLabel: String,
    icon: ImageVector,
    accentColor: Color,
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
                spread = 7.dp,
            )
            .onFocusChanged { isFocused = it.isFocused },
        shape = ClickableSurfaceDefaults.shape(shape = shape),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.0f),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = Color(0xFF101216),
            contentColor = NexTVTextPrimary,
            focusedContainerColor = Color(0xFF1B1E24),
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
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = accentColor,
                modifier = Modifier.size(22.dp),
            )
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
                    text = description,
                    style = MaterialTheme.typography.bodyMedium,
                    color = CinematicGlass.MutedMeta,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(
                text = actionLabel,
                style = MaterialTheme.typography.labelLarge.copy(fontSize = 13.5.sp),
                fontWeight = FontWeight.Medium,
                color = Color.White,
            )
        }
    }
}
