package com.nextv.feature.vod

import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.BookmarkAdded
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CheckCircleOutline
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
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
import com.nextv.data.metadata.WatchTrackingKeys
import com.nextv.player.PlaybackRequest
import com.nextv.ui.components.NexTVAsyncImage
import com.nextv.ui.components.WatchedCornerBadge
import com.nextv.ui.theme.NexTVAmber
import com.nextv.ui.theme.NexTVBackground
import com.nextv.ui.theme.NexTVBorder
import com.nextv.ui.theme.NexTVConnectedGreen
import com.nextv.ui.theme.NexTVFocusRing
import com.nextv.ui.theme.NexTVLiveRed
import com.nextv.ui.theme.NexTVSurface
import com.nextv.ui.theme.NexTVSurfaceElevated
import com.nextv.ui.theme.NexTVTextMuted
import com.nextv.ui.theme.NexTVTextPrimary
import com.nextv.ui.theme.NexTVTextSecondary

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun VodDetailScreen(
    contentFocusRequester: FocusRequester,
    railFocusRequester: FocusRequester,
    onNavigateBack: () -> Unit,
    onOpenSettings: () -> Unit,
    onLaunchPlayback: (PlaybackRequest) -> Unit,
    viewModel: VodDetailViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val backButtonRequester = remember { FocusRequester() }
    val findStreamsRequester = remember { FocusRequester() }
    val episodeRequesters = remember { mutableMapOf<Long, FocusRequester>() }
    var lastPickerTriggerRequester by remember { mutableStateOf(findStreamsRequester) }
    var wasPickerOpen by remember { mutableStateOf(false) }

    LaunchedEffect(uiState.pendingPlaybackRequest) {
        val request = uiState.pendingPlaybackRequest ?: return@LaunchedEffect
        onLaunchPlayback(request)
        viewModel.consumePlaybackRequest()
    }

    LaunchedEffect(uiState.streamPicker.isOpen) {
        val isOpen = uiState.streamPicker.isOpen
        if (wasPickerOpen && !isOpen) {
            withFrameNanos { }
            runCatching { lastPickerTriggerRequester.requestFocus() }
        }
        wasPickerOpen = isOpen
    }

    BackHandler(enabled = !uiState.streamPicker.isOpen) {
        onNavigateBack()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(NexTVBackground)
            .onPreviewKeyEvent { keyEvent ->
                if (!uiState.streamPicker.isOpen &&
                    keyEvent.type == KeyEventType.KeyDown &&
                    keyEvent.key == Key.Escape
                ) {
                    onNavigateBack()
                    true
                } else {
                    false
                }
            },
    ) {
        when {
            uiState.isLoadingDetail -> {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        Text(
                            text = "Loading title details from TMDB...",
                            style = MaterialTheme.typography.titleMedium,
                            color = NexTVTextSecondary,
                        )
                        DetailActionButton(
                            label = "Back",
                            icon = Icons.AutoMirrored.Rounded.ArrowBack,
                            isPrimary = false,
                            modifier = Modifier
                                .focusRequester(contentFocusRequester)
                                .focusProperties { left = railFocusRequester },
                            onClick = onNavigateBack,
                        )
                    }
                }
            }

            uiState.errorMessage != null && uiState.detail == null -> {
                VodDetailErrorPane(
                    message = uiState.errorMessage.orEmpty(),
                    needsTmdbSetup = uiState.needsTmdbSetup,
                    contentFocusRequester = contentFocusRequester,
                    railFocusRequester = railFocusRequester,
                    onAction = if (uiState.needsTmdbSetup) onOpenSettings else viewModel::retryLoad,
                    onNavigateBack = onNavigateBack,
                )
            }

            uiState.detail != null -> {
                val detail = uiState.detail!!
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    item(key = "detail_hero") {
                        VodDetailHeroBanner(
                            detail = detail,
                            isInWatchlist = uiState.isInWatchlist,
                            isWatched = uiState.isWatched,
                            contentFocusRequester = contentFocusRequester,
                            backButtonRequester = backButtonRequester,
                            findStreamsRequester = findStreamsRequester,
                            railFocusRequester = railFocusRequester,
                            onNavigateBack = onNavigateBack,
                            onFindStreams = {
                                lastPickerTriggerRequester = findStreamsRequester
                                viewModel.findStreamsPrimary()
                            },
                            onToggleWatchlist = viewModel::toggleWatchlist,
                            onToggleMovieWatched = viewModel::toggleMovieWatched,
                        )
                    }

                    if (detail.mediaType == "movie") {
                        item(key = "movie_sources_status") {
                            DetailSourcesSummaryCard(
                                imdbId = detail.imdbId,
                                enabledAddonCount = uiState.enabledAddonCount,
                                hasRealDebridToken = uiState.hasRealDebridToken,
                                railFocusRequester = railFocusRequester,
                                onOpenSettings = onOpenSettings,
                            )
                        }
                    } else {
                        item(key = "seasons_strip") {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(
                                    text = "SEASONS & EPISODES",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = NexTVAmber,
                                )
                                LazyRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    itemsIndexed(
                                        items = detail.seasons,
                                        key = { _, season -> season.seasonNumber },
                                    ) { index, season ->
                                        val selected = season.seasonNumber == uiState.selectedSeasonNumber
                                        SeasonChip(
                                            label = if (season.episodeCount > 0) {
                                                "${season.label} (${season.episodeCount})"
                                            } else {
                                                season.label
                                            },
                                            isSelected = selected,
                                            modifier = if (index == 0) {
                                                Modifier.focusProperties { left = railFocusRequester }
                                            } else {
                                                Modifier
                                            },
                                            onClick = { viewModel.selectSeason(season.seasonNumber) },
                                        )
                                    }
                                }
                            }
                        }

                        when {
                            uiState.isLoadingEpisodes -> {
                                item(key = "episodes_loading") {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(92.dp)
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(NexTVSurface)
                                            .border(1.dp, NexTVBorder, RoundedCornerShape(12.dp)),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Text(
                                            text = "Loading Season ${uiState.selectedSeasonNumber} episodes...",
                                            style = MaterialTheme.typography.bodyLarge,
                                            color = NexTVTextSecondary,
                                        )
                                    }
                                }
                            }

                            uiState.episodesError != null -> {
                                item(key = "episodes_error") {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(NexTVSurface)
                                            .border(1.dp, NexTVLiveRed.copy(alpha = 0.5f), RoundedCornerShape(12.dp))
                                            .padding(16.dp),
                                    ) {
                                        Text(
                                            text = uiState.episodesError.orEmpty(),
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = NexTVLiveRed,
                                        )
                                    }
                                }
                            }

                            else -> {
                                itemsIndexed(
                                    items = uiState.episodes,
                                    key = { _, ep -> "${ep.seasonNumber}:${ep.episodeNumber}:${ep.id}" },
                                ) { _, episode ->
                                    val epRequester = episodeRequesters.getOrPut(episode.id) { FocusRequester() }
                                    val epKey = WatchTrackingKeys.episodeKey(
                                        tmdbId = detail.tmdbId,
                                        season = episode.seasonNumber,
                                        episode = episode.episodeNumber,
                                    )
                                    val isEpisodeWatched = epKey in uiState.watchedEpisodeKeys
                                    EpisodeRowCard(
                                        episode = episode,
                                        isWatched = isEpisodeWatched,
                                        showWatchedToggle = detail.tmdbId > 0L,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .focusRequester(epRequester)
                                            .focusProperties { left = railFocusRequester },
                                        onClick = {
                                            lastPickerTriggerRequester = epRequester
                                            viewModel.findStreamsForEpisode(episode)
                                        },
                                        onToggleWatched = { viewModel.toggleEpisodeWatched(episode) },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        if (uiState.streamPicker.isOpen) {
            StreamPickerOverlay(
                state = uiState.streamPicker,
                onSelectStream = viewModel::selectStreamOption,
                onOpenSettings = {
                    viewModel.closeStreamPicker()
                    onOpenSettings()
                },
                onClose = viewModel::closeStreamPicker,
            )
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun VodDetailHeroBanner(
    detail: VodDetailContent,
    isInWatchlist: Boolean,
    isWatched: Boolean,
    contentFocusRequester: FocusRequester,
    backButtonRequester: FocusRequester,
    findStreamsRequester: FocusRequester,
    railFocusRequester: FocusRequester,
    onNavigateBack: () -> Unit,
    onFindStreams: () -> Unit,
    onToggleWatchlist: () -> Unit,
    onToggleMovieWatched: () -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(238.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(NexTVSurface)
            .border(1.dp, NexTVBorder, RoundedCornerShape(14.dp)),
    ) {
        NexTVAsyncImage(
            url = detail.backdropUrl,
            contentDescription = detail.title,
            fallbackIcon = if (detail.mediaType == "tv") Icons.Rounded.Tv else Icons.Rounded.Movie,
            fallbackLabel = detail.title,
            modifier = Modifier.fillMaxSize(),
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.horizontalGradient(
                        colors = listOf(
                            NexTVBackground.copy(alpha = 0.96f),
                            NexTVBackground.copy(alpha = 0.86f),
                            NexTVBackground.copy(alpha = 0.45f),
                        ),
                    ),
                ),
        )

        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(18.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = detail.title,
                        style = MaterialTheme.typography.headlineMedium,
                        color = NexTVTextPrimary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        val metaParts = listOfNotNull(
                            detail.releaseYear,
                            detail.ratingLabel,
                            detail.durationOrSeasonsLabel,
                        )
                        if (metaParts.isNotEmpty()) {
                            Text(
                                text = metaParts.joinToString(" • "),
                                style = MaterialTheme.typography.labelMedium,
                                color = NexTVAmber,
                            )
                        }
                        if (detail.mediaType == "movie" && isWatched) {
                            WatchedCornerBadge()
                        }
                        if (!detail.imdbId.isNullOrBlank()) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(NexTVSurfaceElevated)
                                    .border(1.dp, NexTVBorder, RoundedCornerShape(4.dp))
                                    .padding(horizontal = 6.dp, vertical = 2.dp),
                            ) {
                                Text(
                                    text = detail.imdbId,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = NexTVTextSecondary,
                                )
                            }
                        }
                    }

                    if (detail.genres.isNotEmpty()) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            detail.genres.forEach { genre ->
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(NexTVSurface.copy(alpha = 0.85f))
                                        .border(1.dp, NexTVBorder, RoundedCornerShape(6.dp))
                                        .padding(horizontal = 8.dp, vertical = 2.dp),
                                ) {
                                    Text(
                                        text = genre,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = NexTVTextSecondary,
                                        maxLines = 1,
                                    )
                                }
                            }
                        }
                    }

                    Text(
                        text = detail.overview,
                        style = MaterialTheme.typography.bodyMedium,
                        color = NexTVTextSecondary,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    DetailActionButton(
                        label = "Back",
                        icon = Icons.AutoMirrored.Rounded.ArrowBack,
                        isPrimary = false,
                        modifier = Modifier
                            .focusRequester(backButtonRequester)
                            .focusProperties {
                                left = railFocusRequester
                                right = findStreamsRequester
                            },
                        onClick = onNavigateBack,
                    )

                    DetailActionButton(
                        label = if (detail.mediaType == "tv") "Find Episode Streams" else "Find Streams",
                        icon = Icons.Rounded.Search,
                        isPrimary = true,
                        modifier = Modifier
                            .focusRequester(contentFocusRequester)
                            .focusRequester(findStreamsRequester)
                            .focusProperties { left = backButtonRequester },
                        onClick = onFindStreams,
                    )

                    DetailActionButton(
                        label = if (isInWatchlist) "In Watchlist" else "Add Watchlist",
                        icon = if (isInWatchlist) Icons.Rounded.BookmarkAdded else Icons.Rounded.BookmarkAdd,
                        isPrimary = false,
                        onClick = onToggleWatchlist,
                    )

                    if (detail.mediaType == "movie" && detail.tmdbId > 0L) {
                        DetailActionButton(
                            label = if (isWatched) "Watched ✓" else "Mark Watched",
                            icon = if (isWatched) Icons.Rounded.CheckCircle else Icons.Rounded.CheckCircleOutline,
                            isPrimary = false,
                            onClick = onToggleMovieWatched,
                        )
                    }
                }
            }

            Box(
                modifier = Modifier.size(width = 114.dp, height = 172.dp),
            ) {
                NexTVAsyncImage(
                    url = detail.posterUrl,
                    contentDescription = detail.title,
                    fallbackIcon = if (detail.mediaType == "tv") Icons.Rounded.Tv else Icons.Rounded.Movie,
                    fallbackLabel = detail.title,
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(RoundedCornerShape(10.dp))
                        .border(1.dp, NexTVBorder, RoundedCornerShape(10.dp)),
                )
                if (detail.mediaType == "movie" && isWatched) {
                    WatchedCornerBadge(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(6.dp),
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun DetailSourcesSummaryCard(
    imdbId: String?,
    enabledAddonCount: Int,
    hasRealDebridToken: Boolean,
    railFocusRequester: FocusRequester,
    onOpenSettings: () -> Unit,
) {
    val shape = RoundedCornerShape(12.dp)
    Surface(
        onClick = onOpenSettings,
        modifier = Modifier
            .fillMaxWidth()
            .focusProperties { left = railFocusRequester },
        shape = ClickableSurfaceDefaults.shape(shape = shape),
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
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Text(
                    text = "BYO Stream Sources",
                    style = MaterialTheme.typography.titleMedium,
                    color = NexTVTextPrimary,
                )
                val rdSummary = if (hasRealDebridToken) "Real-Debrid Key Saved" else "Real-Debrid Offline"
                val imdbSummary = if (!imdbId.isNullOrBlank()) "IMDb: $imdbId" else "No IMDb ID"
                Text(
                    text = "$enabledAddonCount enabled add-on(s) • $rdSummary • $imdbSummary",
                    style = MaterialTheme.typography.bodyMedium,
                    color = NexTVTextSecondary,
                )
            }
            Text(
                text = "Manage in Settings",
                style = MaterialTheme.typography.labelMedium,
                color = NexTVAmber,
            )
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun SeasonChip(
    label: String,
    isSelected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(10.dp)
    Surface(
        onClick = onClick,
        modifier = modifier.height(36.dp),
        shape = ClickableSurfaceDefaults.shape(shape = shape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (isSelected) NexTVAmber.copy(alpha = 0.2f) else NexTVSurface,
            contentColor = if (isSelected) NexTVAmber else NexTVTextSecondary,
            focusedContainerColor = NexTVAmber,
            focusedContentColor = NexTVBackground,
        ),
        border = ClickableSurfaceDefaults.border(
            border = Border(
                border = BorderStroke(1.dp, if (isSelected) NexTVAmber else NexTVBorder),
                shape = shape,
            ),
            focusedBorder = Border(border = BorderStroke(2.dp, NexTVFocusRing), shape = shape),
        ),
    ) {
        Box(
            modifier = Modifier.padding(horizontal = 14.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
            )
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun EpisodeRowCard(
    episode: VodEpisodeUi,
    isWatched: Boolean = false,
    showWatchedToggle: Boolean = false,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
    onToggleWatched: () -> Unit = {},
) {
    val shape = RoundedCornerShape(12.dp)
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Surface(
            onClick = onClick,
            modifier = modifier
                .weight(1f)
                .height(78.dp),
            shape = ClickableSurfaceDefaults.shape(shape = shape),
            colors = ClickableSurfaceDefaults.colors(
                containerColor = NexTVSurface,
                contentColor = NexTVTextPrimary,
                focusedContainerColor = NexTVSurfaceElevated,
                focusedContentColor = NexTVTextPrimary,
            ),
            scale = ClickableSurfaceDefaults.scale(focusedScale = 1.015f),
            border = ClickableSurfaceDefaults.border(
                border = Border(border = BorderStroke(1.dp, NexTVBorder), shape = shape),
                focusedBorder = Border(border = BorderStroke(2.dp, NexTVFocusRing), shape = shape),
            ),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(modifier = Modifier.size(width = 104.dp, height = 58.dp)) {
                    NexTVAsyncImage(
                        url = episode.stillUrl,
                        contentDescription = episode.name,
                        fallbackIcon = Icons.Rounded.Tv,
                        fallbackLabel = "E${episode.episodeNumber}",
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(RoundedCornerShape(8.dp)),
                    )
                    if (isWatched) {
                        WatchedCornerBadge(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(4.dp),
                        )
                    }
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "E%02d • ${episode.name}".format(episode.episodeNumber),
                            style = MaterialTheme.typography.titleSmall,
                            color = NexTVTextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        val meta = listOfNotNull(
                            episode.runtimeMinutes?.let { "${it}m" },
                            episode.airDate,
                        ).joinToString(" • ")
                        if (meta.isNotEmpty()) {
                            Text(
                                text = meta,
                                style = MaterialTheme.typography.labelSmall,
                                color = NexTVTextMuted,
                            )
                        }
                    }

                    Text(
                        text = episode.overview,
                        style = MaterialTheme.typography.bodyMedium,
                        color = NexTVTextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                Text(
                    text = "Find Streams",
                    style = MaterialTheme.typography.labelMedium,
                    color = NexTVAmber,
                )
            }
        }

        if (showWatchedToggle) {
            Surface(
                onClick = onToggleWatched,
                modifier = Modifier.size(width = 52.dp, height = 78.dp),
                shape = ClickableSurfaceDefaults.shape(shape = shape),
                colors = ClickableSurfaceDefaults.colors(
                    containerColor = if (isWatched) NexTVConnectedGreen.copy(alpha = 0.16f) else NexTVSurface,
                    contentColor = if (isWatched) NexTVConnectedGreen else NexTVTextSecondary,
                    focusedContainerColor = NexTVSurfaceElevated,
                    focusedContentColor = if (isWatched) NexTVConnectedGreen else Color.White,
                ),
                scale = ClickableSurfaceDefaults.scale(focusedScale = 1.03f),
                border = ClickableSurfaceDefaults.border(
                    border = Border(
                        border = BorderStroke(
                            1.dp,
                            if (isWatched) NexTVConnectedGreen.copy(alpha = 0.55f) else NexTVBorder,
                        ),
                        shape = shape,
                    ),
                    focusedBorder = Border(border = BorderStroke(2.dp, NexTVFocusRing), shape = shape),
                ),
            ) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = if (isWatched) Icons.Rounded.CheckCircle else Icons.Rounded.CheckCircleOutline,
                        contentDescription = if (isWatched) "Mark episode unwatched" else "Mark episode watched",
                        modifier = Modifier.size(22.dp),
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun StreamPickerOverlay(
    state: StreamPickerState,
    onSelectStream: (Int) -> Unit,
    onOpenSettings: () -> Unit,
    onClose: () -> Unit,
) {
    BackHandler(enabled = true) {
        onClose()
    }

    val closeFocusRequester = remember { FocusRequester() }
    val firstOptionRequester = remember { FocusRequester() }
    val settingsFocusRequester = remember { FocusRequester() }

    LaunchedEffect(state.isOpen, state.isLoadingStreams, state.options.size, state.needsAddonsSetup, state.needsRealDebridSetup) {
        withFrameNanos { }
        when {
            !state.isLoadingStreams && state.options.isNotEmpty() && state.resolvingOptionId == null ->
                runCatching { firstOptionRequester.requestFocus() }
            state.needsAddonsSetup || state.needsRealDebridSetup ->
                runCatching { settingsFocusRequester.requestFocus() }
            else ->
                runCatching { closeFocusRequester.requestFocus() }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(NexTVBackground.copy(alpha = 0.84f))
            .padding(20.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .width(630.dp)
                .heightIn(min = 240.dp, max = 456.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(NexTVSurface)
                .border(1.5.dp, NexTVBorder, RoundedCornerShape(16.dp))
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = "BYO Stremio Stream Picker",
                        style = MaterialTheme.typography.titleLarge,
                        color = NexTVTextPrimary,
                    )
                    Text(
                        text = state.queryTitle,
                        style = MaterialTheme.typography.bodyMedium,
                        color = NexTVAmber,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                DetailActionButton(
                    label = "Close",
                    icon = Icons.Rounded.Close,
                    isPrimary = false,
                    modifier = Modifier
                        .focusRequester(closeFocusRequester)
                        .focusProperties { left = FocusRequester.Cancel },
                    onClick = onClose,
                )
            }

            if (state.isLoadingStreams || state.resolvingOptionId != null) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(NexTVBackground)
                        .border(1.dp, NexTVBorder, RoundedCornerShape(10.dp))
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = if (state.resolvingOptionId != null) {
                            "Resolving via Real-Debrid (with automatic failover)..."
                        } else {
                            "Querying enabled BYO Stremio add-ons concurrently..."
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = NexTVAmber,
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(4.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(NexTVBorder),
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(if (state.resolvingOptionId != null) 0.72f else 0.45f)
                                .fillMaxHeight()
                                .background(NexTVAmber),
                        )
                    }
                }
            }

            if (!state.errorMessage.isNullOrBlank()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(NexTVLiveRed.copy(alpha = 0.14f))
                        .border(1.dp, NexTVLiveRed.copy(alpha = 0.5f), RoundedCornerShape(10.dp))
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = state.errorMessage,
                        style = MaterialTheme.typography.bodyMedium,
                        color = NexTVTextPrimary,
                    )
                    if (state.needsAddonsSetup || state.needsRealDebridSetup) {
                        DetailActionButton(
                            label = "Open Settings",
                            icon = Icons.Rounded.Settings,
                            isPrimary = true,
                            modifier = Modifier
                                .focusRequester(settingsFocusRequester)
                                .focusProperties { left = FocusRequester.Cancel },
                            onClick = onOpenSettings,
                        )
                    }
                }
            }

            if (state.options.isNotEmpty()) {
                LazyColumn(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    itemsIndexed(
                        items = state.options,
                        key = { _, option -> option.id },
                    ) { index, option ->
                        StreamOptionCard(
                            option = option,
                            isResolvingThis = state.resolvingOptionId == option.id,
                            modifier = Modifier
                                .fillMaxWidth()
                                .then(
                                    if (index == 0) {
                                        Modifier.focusRequester(firstOptionRequester)
                                    } else {
                                        Modifier
                                    },
                                )
                                .focusProperties { left = FocusRequester.Cancel },
                            onClick = { onSelectStream(index) },
                        )
                    }
                }
            }

            if (state.nonFatalWarnings.isNotEmpty()) {
                Text(
                    text = state.nonFatalWarnings.joinToString(" • "),
                    style = MaterialTheme.typography.labelSmall,
                    color = NexTVTextMuted,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun StreamOptionCard(
    option: VodStreamOption,
    isResolvingThis: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(10.dp)
    val sourceBadgeColor = if (option.sourceKind == StreamSourceKind.DIRECT_HTTPS) {
        NexTVConnectedGreen
    } else {
        NexTVAmber
    }

    Surface(
        onClick = onClick,
        modifier = modifier,
        shape = ClickableSurfaceDefaults.shape(shape = shape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = NexTVBackground,
            contentColor = NexTVTextPrimary,
            focusedContainerColor = NexTVSurfaceElevated,
            focusedContentColor = NexTVTextPrimary,
        ),
        border = ClickableSurfaceDefaults.border(
            border = Border(
                border = BorderStroke(
                    width = 1.dp,
                    color = if (isResolvingThis) NexTVAmber else NexTVBorder,
                ),
                shape = shape,
            ),
            focusedBorder = Border(border = BorderStroke(2.dp, NexTVFocusRing), shape = shape),
        ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    StreamPill(
                        label = option.addonName,
                        color = NexTVTextPrimary,
                        bgAlpha = 0.12f,
                    )
                    Text(
                        text = option.displayTitle,
                        style = MaterialTheme.typography.titleSmall,
                        color = NexTVTextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                Spacer(modifier = Modifier.width(8.dp))

                StreamPill(
                    label = if (isResolvingThis) "Resolving..." else option.sourceKind.label,
                    color = sourceBadgeColor,
                    bgAlpha = 0.18f,
                )
            }

            if (option.displaySubtitle.isNotBlank()) {
                Text(
                    text = option.displaySubtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = NexTVTextSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            if (option.badges.isNotEmpty() || option.sizeLabel != null) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    option.badges.forEach { badge ->
                        StreamPill(
                            label = badge,
                            color = NexTVAmber,
                            bgAlpha = 0.16f,
                        )
                    }
                    if (!option.sizeLabel.isNullOrBlank()) {
                        StreamPill(
                            label = option.sizeLabel,
                            color = NexTVTextSecondary,
                            bgAlpha = 0.12f,
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun StreamPill(
    label: String,
    color: Color,
    bgAlpha: Float,
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(5.dp))
            .background(color.copy(alpha = bgAlpha))
            .border(1.dp, color.copy(alpha = 0.6f), RoundedCornerShape(5.dp))
            .padding(horizontal = 7.dp, vertical = 2.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = color,
            maxLines = 1,
        )
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun DetailActionButton(
    label: String,
    icon: ImageVector,
    isPrimary: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(10.dp)
    Surface(
        onClick = onClick,
        modifier = modifier.height(38.dp),
        shape = ClickableSurfaceDefaults.shape(shape = shape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (isPrimary) NexTVAmber else NexTVSurfaceElevated,
            contentColor = if (isPrimary) NexTVBackground else NexTVTextPrimary,
            focusedContainerColor = if (isPrimary) NexTVAmber else NexTVAmber,
            focusedContentColor = NexTVBackground,
        ),
        border = ClickableSurfaceDefaults.border(
            border = Border(
                border = BorderStroke(1.dp, if (isPrimary) NexTVAmber else NexTVBorder),
                shape = shape,
            ),
            focusedBorder = Border(border = BorderStroke(2.dp, NexTVFocusRing), shape = shape),
        ),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(16.dp),
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
            )
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun VodDetailErrorPane(
    message: String,
    needsTmdbSetup: Boolean,
    contentFocusRequester: FocusRequester,
    railFocusRequester: FocusRequester,
    onAction: () -> Unit,
    onNavigateBack: () -> Unit,
) {
    val shape = RoundedCornerShape(14.dp)
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Surface(
                onClick = onAction,
                modifier = Modifier
                    .width(540.dp)
                    .focusRequester(contentFocusRequester)
                    .focusProperties { left = railFocusRequester },
                shape = ClickableSurfaceDefaults.shape(shape = shape),
                colors = ClickableSurfaceDefaults.colors(
                    containerColor = NexTVSurface,
                    contentColor = NexTVTextPrimary,
                    focusedContainerColor = NexTVSurfaceElevated,
                    focusedContentColor = NexTVTextPrimary,
                ),
                border = ClickableSurfaceDefaults.border(
                    border = Border(border = BorderStroke(1.dp, NexTVLiveRed.copy(alpha = 0.6f)), shape = shape),
                    focusedBorder = Border(border = BorderStroke(2.dp, NexTVFocusRing), shape = shape),
                ),
            ) {
                Column(
                    modifier = Modifier.padding(22.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = if (needsTmdbSetup) Icons.Rounded.Settings else Icons.Rounded.Refresh,
                            contentDescription = null,
                            tint = NexTVLiveRed,
                            modifier = Modifier.size(22.dp),
                        )
                        Text(
                            text = if (needsTmdbSetup) "TMDB API Key Required" else "Unable to Load Details",
                            style = MaterialTheme.typography.titleLarge,
                            color = NexTVTextPrimary,
                        )
                    }
                    Text(
                        text = message,
                        style = MaterialTheme.typography.bodyMedium,
                        color = NexTVTextSecondary,
                    )
                    Text(
                        text = if (needsTmdbSetup) "Open Settings" else "Retry",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = NexTVAmber,
                    )
                }
            }
            DetailActionButton(
                label = "Back",
                icon = Icons.AutoMirrored.Rounded.ArrowBack,
                isPrimary = false,
                modifier = Modifier.focusProperties { left = railFocusRequester },
                onClick = onNavigateBack,
            )
        }
    }
}
