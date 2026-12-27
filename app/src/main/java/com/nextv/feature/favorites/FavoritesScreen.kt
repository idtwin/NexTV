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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.LiveTv
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.PlayArrow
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.nextv.data.db.entity.vodMediaKey
import com.nextv.data.metadata.WatchTrackingKeys
import com.nextv.feature.vod.VodGridPosterCard
import com.nextv.player.PlaybackRequest
import com.nextv.player.ui.NexTVCinemaCurtain
import com.nextv.ui.components.NewEpisodesCornerBadge
import com.nextv.ui.components.NexTVAsyncImage
import com.nextv.ui.components.VodQuickActionTarget
import com.nextv.ui.components.VodQuickActionsSheet
import com.nextv.ui.components.tvLongPressAndMenu
import com.nextv.ui.theme.NexTVAmber
import com.nextv.ui.theme.NexTVBackground
import com.nextv.ui.theme.NexTVBorder
import com.nextv.ui.theme.NexTVFocusRing
import com.nextv.ui.theme.NexTVLiveRed
import com.nextv.ui.theme.NexTVSurface
import com.nextv.ui.theme.NexTVSurfaceElevated
import com.nextv.ui.theme.NexTVTextPrimary
import com.nextv.ui.theme.NexTVTextSecondary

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

    val continueFirstPlayRequester = remember { FocusRequester() }
    val favChannelsFirstRequester = remember { FocusRequester() }
    val watchlistFirstRequester = remember { FocusRequester() }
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
            runCatching { (lastQuickActionRequester ?: contentFocusRequester).requestFocus() }
        }
        wasQuickActionOpen = isOpen
    }

    BackHandler(enabled = uiState.smartPlayCurtain != null) {
        viewModel.cancelSmartPlay()
    }

    val isOverlayOpen = quickActionTarget != null || uiState.smartPlayCurtain != null

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(NexTVBackground),
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .focusProperties { canFocus = !isOverlayOpen },
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
        item(key = "favorites_header") {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "Favorites & Watchlist",
                    style = MaterialTheme.typography.headlineMedium,
                    color = NexTVTextPrimary,
                )
                Text(
                    text = "Resume VOD playback, jump into pinned Live TV channels, or open saved movies and series.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = NexTVTextSecondary,
                )
            }
        }

        item(key = "continue_watching_section") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FavoritesSectionHeader(
                    title = "CONTINUE WATCHING",
                    accentColor = NexTVAmber,
                    trailingLabel = uiState.continueWatching.takeIf { it.isNotEmpty() }?.let { "${it.size} item(s)" },
                )

                if (uiState.continueWatching.isEmpty()) {
                    FavoritesEmptyCtaCard(
                        title = "No In-Progress Playback Yet",
                        description = "Start watching a movie or episode to resume right where you left off.",
                        actionLabel = "Browse Movies",
                        icon = Icons.Rounded.Movie,
                        accentColor = NexTVAmber,
                        modifier = Modifier
                            .focusRequester(contentFocusRequester)
                            .focusProperties { left = railFocusRequester },
                        onClick = onOpenMovies,
                    )
                } else {
                    LazyRow(
                        modifier = Modifier.focusRestorer(continueFirstPlayRequester),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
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
                                                .focusRequester(continueFirstPlayRequester)
                                                .focusRequester(contentFocusRequester)
                                                .focusProperties { left = railFocusRequester }
                                        } else {
                                            Modifier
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
                                onPlay = { onLaunchPlayback(item.playbackRequest) },
                                onRemove = { viewModel.removeWatchProgress(item.mediaKey) },
                            )
                        }
                    }
                }
            }
        }

        item(key = "favorite_channels_section") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FavoritesSectionHeader(
                    title = "FAVORITE LIVE CHANNELS",
                    accentColor = NexTVLiveRed,
                    trailingLabel = uiState.favoriteChannels.takeIf { it.isNotEmpty() }?.let { "${it.size} pinned" },
                )

                if (uiState.favoriteChannels.isEmpty()) {
                    FavoritesEmptyCtaCard(
                        title = "No Favorite Live Channels",
                        description = "Press the star icon on any channel in Live TV to pin it here for instant access.",
                        actionLabel = "Browse Live TV",
                        icon = Icons.Rounded.LiveTv,
                        accentColor = NexTVLiveRed,
                        modifier = Modifier.focusProperties { left = railFocusRequester },
                        onClick = onOpenLiveTv,
                    )
                } else {
                    LazyRow(
                        modifier = Modifier.focusRestorer(favChannelsFirstRequester),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        itemsIndexed(
                            items = uiState.favoriteChannels,
                            key = { _, card -> card.channel.id },
                        ) { index, card ->
                            FavoriteChannelCard(
                                item = card,
                                modifier = if (index == 0) {
                                    Modifier
                                        .focusRequester(favChannelsFirstRequester)
                                        .focusProperties { left = railFocusRequester }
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

        item(key = "vod_watchlist_section") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FavoritesSectionHeader(
                    title = "SAVED MOVIES & SERIES (WATCHLIST)",
                    accentColor = NexTVAmber,
                    trailingLabel = uiState.watchlistItems.takeIf { it.isNotEmpty() }?.let { "${it.size} saved" },
                )

                if (uiState.watchlistItems.isEmpty()) {
                    FavoritesEmptyCtaCard(
                        title = "Your Watchlist Is Empty",
                        description = "Open any Movie or TV Series detail screen and select Add Watchlist to bookmark it here.",
                        actionLabel = "Explore Movies",
                        icon = Icons.Rounded.Bookmark,
                        accentColor = NexTVAmber,
                        modifier = Modifier.focusProperties { left = railFocusRequester },
                        onClick = onOpenMovies,
                    )
                } else {
                    LazyRow(
                        modifier = Modifier.focusRestorer(watchlistFirstRequester),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        itemsIndexed(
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
                                cardWidthDp = 122,
                                isWatched = isWatched,
                                newEpisodeCount = newEpCount,
                                modifier = Modifier
                                    .focusRequester(itemRequester)
                                    .then(
                                        if (index == 0) {
                                            Modifier
                                                .focusRequester(watchlistFirstRequester)
                                                .focusProperties { left = railFocusRequester }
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
                                        subtitle = listOfNotNull(item.yearLabel, item.ratingLabel).joinToString(" • ").ifBlank { null },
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
    onPlay: () -> Unit,
    onRemove: () -> Unit,
) {
    val cardShape = RoundedCornerShape(12.dp)
    val btnShape = RoundedCornerShape(8.dp)

    Column(
        modifier = Modifier
            .width(256.dp)
            .clip(cardShape)
            .background(NexTVSurface)
            .border(1.dp, NexTVBorder, cardShape),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(92.dp),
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
                                NexTVBackground.copy(alpha = 0.88f),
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
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Text(
                    text = item.title,
                    style = MaterialTheme.typography.titleSmall,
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
                        color = NexTVTextSecondary,
                    )
                }
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(3.dp)
                .background(NexTVBorder),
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
                .padding(horizontal = 10.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Surface(
                onClick = onPlay,
                modifier = playModifier
                    .weight(1f)
                    .height(34.dp),
                shape = ClickableSurfaceDefaults.shape(shape = btnShape),
                colors = ClickableSurfaceDefaults.colors(
                    containerColor = NexTVAmber.copy(alpha = 0.2f),
                    contentColor = NexTVAmber,
                    focusedContainerColor = NexTVAmber,
                    focusedContentColor = NexTVBackground,
                ),
                border = ClickableSurfaceDefaults.border(
                    border = Border(border = BorderStroke(1.dp, NexTVAmber), shape = btnShape),
                    focusedBorder = Border(border = BorderStroke(2.dp, NexTVFocusRing), shape = btnShape),
                ),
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
                        text = "Play",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }

            Surface(
                onClick = onRemove,
                modifier = Modifier.size(width = 76.dp, height = 34.dp),
                shape = ClickableSurfaceDefaults.shape(shape = btnShape),
                colors = ClickableSurfaceDefaults.colors(
                    containerColor = NexTVBackground,
                    contentColor = NexTVTextSecondary,
                    focusedContainerColor = NexTVLiveRed,
                    focusedContentColor = NexTVTextPrimary,
                ),
                border = ClickableSurfaceDefaults.border(
                    border = Border(border = BorderStroke(1.dp, NexTVBorder), shape = btnShape),
                    focusedBorder = Border(border = BorderStroke(2.dp, NexTVFocusRing), shape = btnShape),
                ),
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
                        fontWeight = FontWeight.Bold,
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
    val shape = RoundedCornerShape(12.dp)
    Surface(
        onClick = onClick,
        modifier = modifier.size(width = 216.dp, height = 108.dp),
        shape = ClickableSurfaceDefaults.shape(shape = shape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = NexTVSurface,
            contentColor = NexTVTextPrimary,
            focusedContainerColor = NexTVSurfaceElevated,
            focusedContentColor = NexTVTextPrimary,
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.03f),
        border = ClickableSurfaceDefaults.border(
            border = Border(border = BorderStroke(1.dp, NexTVBorder), shape = shape),
            focusedBorder = Border(border = BorderStroke(2.dp, NexTVFocusRing), shape = shape),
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
                        .size(32.dp)
                        .clip(RoundedCornerShape(6.dp)),
                )
                Text(
                    text = item.channel.effectiveName,
                    style = MaterialTheme.typography.titleSmall,
                    color = NexTVTextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(5.dp))
                        .background(NexTVLiveRed.copy(alpha = 0.2f))
                        .border(1.dp, NexTVLiveRed.copy(alpha = 0.7f), RoundedCornerShape(5.dp))
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                ) {
                    Text(
                        text = "LIVE",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = NexTVLiveRed,
                    )
                }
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
                    color = NexTVTextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(3.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(NexTVBorder),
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
    val shape = RoundedCornerShape(12.dp)
    Surface(
        onClick = onClick,
        modifier = modifier.fillMaxWidth(),
        shape = ClickableSurfaceDefaults.shape(shape = shape),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.01f),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = NexTVSurface,
            contentColor = NexTVTextPrimary,
            focusedContainerColor = NexTVSurfaceElevated,
            focusedContentColor = NexTVTextPrimary,
        ),
        border = ClickableSurfaceDefaults.border(
            border = Border(border = BorderStroke(1.dp, NexTVBorder), shape = shape),
            focusedBorder = Border(border = BorderStroke(2.dp, NexTVFocusRing), shape = shape),
        ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = accentColor,
                modifier = Modifier.size(24.dp),
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = NexTVTextPrimary,
                )
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodyMedium,
                    color = NexTVTextSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(
                text = actionLabel,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = accentColor,
            )
        }
    }
}

@Composable
private fun FavoritesSectionHeader(
    title: String,
    accentColor: Color,
    trailingLabel: String? = null,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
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
