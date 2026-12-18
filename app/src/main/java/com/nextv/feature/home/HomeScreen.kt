package com.nextv.feature.home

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
import androidx.compose.material.icons.rounded.CalendarViewWeek
import androidx.compose.material.icons.rounded.LiveTv
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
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
import com.nextv.player.PlaybackRequest
import com.nextv.ui.components.NexTVAsyncImage
import com.nextv.ui.navigation.NexTVRoute
import com.nextv.ui.theme.NexTVAmber
import com.nextv.ui.theme.NexTVBackground
import com.nextv.ui.theme.NexTVBorder
import com.nextv.ui.theme.NexTVFocusRing
import com.nextv.ui.theme.NexTVLiveRed
import com.nextv.ui.theme.NexTVSurface
import com.nextv.ui.theme.NexTVSurfaceElevated
import com.nextv.ui.theme.NexTVTextMuted
import com.nextv.ui.theme.NexTVTextPrimary
import com.nextv.ui.theme.NexTVTextSecondary

@OptIn(ExperimentalTvMaterial3Api::class)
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
    val epgNowCellFocusRequester = remember { FocusRequester() }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(NexTVBackground),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item(key = "hero_row") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(172.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                LiveHeroCard(
                    hero = uiState.liveHero,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .focusRequester(contentFocusRequester)
                        .focusProperties { left = railFocusRequester },
                    onPlay = onLaunchPlayback,
                    onConfigure = { onNavigateToRoute(NexTVRoute.Settings) },
                )

                StreamingHeroCard(
                    hero = uiState.streamingHero,
                    hasTmdbKey = uiState.hasTmdbKey,
                    isTmdbLoading = uiState.isTmdbLoading,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                    onPlay = onLaunchPlayback,
                    onOpenDetail = onOpenVodDetail,
                    onConfigure = { onNavigateToRoute(NexTVRoute.Settings) },
                )
            }
        }

        item(key = "now_on_air_section") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SectionHeaderRow(
                    title = "LIVE IPTV CHANNELS (NOW ON AIR)",
                    accentColor = NexTVLiveRed,
                    trailingLabel = if (uiState.nowOnAirChannels.isNotEmpty()) {
                        "${uiState.nowOnAirChannels.size} channels"
                    } else {
                        null
                    },
                )

                if (uiState.nowOnAirChannels.isEmpty()) {
                    CompactSectionCtaCard(
                        title = "No Live IPTV Channels Synced",
                        description = "Add an Xtream Codes portal or M3U playlist in Settings to populate your live channel strip.",
                        actionLabel = "Set Up Live IPTV",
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
                    ) {
                        itemsIndexed(
                            items = uiState.nowOnAirChannels,
                            key = { _, item -> item.channel.id },
                        ) { index, card ->
                            LiveChannelHomeCard(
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

        item(key = "on_demand_section") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SectionHeaderRow(
                    title = "STREAM ON-DEMAND",
                    accentColor = NexTVAmber,
                    trailingLabel = when {
                        uiState.isTmdbLoading -> "Loading TMDB..."
                        uiState.onDemandItems.isNotEmpty() -> "TMDB Trending"
                        else -> null
                    },
                )

                when {
                    uiState.onDemandItems.isNotEmpty() -> {
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            itemsIndexed(
                                items = uiState.onDemandItems,
                                key = { _, item -> item.key },
                            ) { index, item ->
                                OnDemandPosterCard(
                                    item = item,
                                    modifier = if (index == 0) {
                                        Modifier.focusProperties { left = railFocusRequester }
                                    } else {
                                        Modifier
                                    },
                                    onClick = { onOpenVodDetail(item.tmdbId, item.mediaType) },
                                )
                            }
                        }
                    }

                    uiState.tmdbError != null -> {
                        CompactSectionCtaCard(
                            title = "TMDB Feed Unavailable",
                            description = uiState.tmdbError.orEmpty(),
                            actionLabel = "Retry TMDB",
                            icon = Icons.Rounded.Movie,
                            accentColor = NexTVAmber,
                            modifier = Modifier
                                .fillMaxWidth()
                                .focusProperties {
                                    left = railFocusRequester
                                    if (uiState.epgPreview.rows.isNotEmpty()) {
                                        down = epgNowCellFocusRequester
                                    }
                                },
                            onClick = viewModel::retryTmdbFetch,
                        )
                    }

                    else -> {
                        CompactSectionCtaCard(
                            title = if (uiState.isTmdbLoading) "Loading On-Demand Posters..." else "Configure TMDB & Real-Debrid",
                            description = "Add your personal TMDB API key in Settings to browse trending movies and series artwork.",
                            actionLabel = "Open Settings",
                            icon = Icons.Rounded.Movie,
                            accentColor = NexTVAmber,
                            modifier = Modifier
                                .fillMaxWidth()
                                .focusProperties {
                                    left = railFocusRequester
                                    if (uiState.epgPreview.rows.isNotEmpty()) {
                                        down = epgNowCellFocusRequester
                                    }
                                },
                            onClick = { onNavigateToRoute(NexTVRoute.Settings) },
                        )
                    }
                }
            }
        }

        item(key = "epg_preview_section") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SectionHeaderRow(
                    title = "EPG PROGRAM GUIDE",
                    accentColor = NexTVAmber,
                    trailingLabel = if (uiState.epgPreview.rows.isNotEmpty()) "Click any cell for full guide" else null,
                )

                EpgPreviewStrip(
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

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun LiveHeroCard(
    hero: HomeLiveHero?,
    modifier: Modifier = Modifier,
    onPlay: (PlaybackRequest) -> Unit,
    onConfigure: () -> Unit,
) {
    val shape = RoundedCornerShape(14.dp)
    Surface(
        onClick = {
            if (hero != null) {
                onPlay(hero.playbackRequest)
            } else {
                onConfigure()
            }
        },
        modifier = modifier,
        shape = ClickableSurfaceDefaults.shape(shape = shape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = NexTVSurface,
            contentColor = NexTVTextPrimary,
            focusedContainerColor = NexTVSurfaceElevated,
            focusedContentColor = NexTVTextPrimary,
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.02f),
        border = ClickableSurfaceDefaults.border(
            border = Border(border = BorderStroke(1.dp, NexTVBorder), shape = shape),
            focusedBorder = Border(border = BorderStroke(2.dp, NexTVFocusRing), shape = shape),
        ),
    ) {
        if (hero == null) {
            HeroEmptyContent(
                badgeText = "LIVE NOW",
                badgeColor = NexTVLiveRed,
                title = "Set Up Live IPTV in Settings",
                subtitle = "Connect an Xtream Codes account or M3U/XMLTV playlist to watch live channels.",
                ctaLabel = "Open Settings",
                icon = Icons.Rounded.Settings,
            )
        } else {
            Box(modifier = Modifier.fillMaxSize()) {
                NexTVAsyncImage(
                    url = hero.channel.logoUrl,
                    contentDescription = hero.channel.name,
                    fallbackIcon = Icons.Rounded.LiveTv,
                    fallbackLabel = hero.channel.name,
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .padding(end = 16.dp)
                        .size(width = 96.dp, height = 96.dp)
                        .clip(RoundedCornerShape(12.dp)),
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.horizontalGradient(
                                colors = listOf(
                                    NexTVSurface.copy(alpha = 0.96f),
                                    NexTVSurface.copy(alpha = 0.78f),
                                    Color.Transparent,
                                ),
                            ),
                        ),
                )
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        StatusTagPill(text = "LIVE NOW", color = NexTVLiveRed)
                        Text(
                            text = hero.channel.name,
                            style = MaterialTheme.typography.labelMedium,
                            color = NexTVTextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }

                    Column(
                        modifier = Modifier.padding(end = 104.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = hero.programTitle,
                            style = MaterialTheme.typography.titleLarge,
                            color = NexTVTextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        val detail = hero.programDescription ?: hero.timeRangeLabel ?: "Live IPTV stream ready"
                        Text(
                            text = detail,
                            style = MaterialTheme.typography.bodyMedium,
                            color = NexTVTextSecondary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        LinearElapsedBar(
                            fraction = hero.progressFraction,
                            fillColor = NexTVLiveRed,
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.PlayArrow,
                                contentDescription = null,
                                tint = NexTVLiveRed,
                                modifier = Modifier.size(16.dp),
                            )
                            Text(
                                text = "Watch Live",
                                style = MaterialTheme.typography.labelMedium,
                                color = NexTVTextPrimary,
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
private fun StreamingHeroCard(
    hero: HomeStreamingHero?,
    hasTmdbKey: Boolean,
    isTmdbLoading: Boolean,
    modifier: Modifier = Modifier,
    onPlay: (PlaybackRequest) -> Unit,
    onOpenDetail: (Long, String) -> Unit,
    onConfigure: () -> Unit,
) {
    val shape = RoundedCornerShape(14.dp)
    Surface(
        onClick = {
            when (hero) {
                is HomeStreamingHero.ContinueWatching -> onPlay(hero.playbackRequest)
                is HomeStreamingHero.TrendingSpotlight -> onOpenDetail(hero.tmdbId, hero.mediaType)
                null -> onConfigure()
            }
        },
        modifier = modifier,
        shape = ClickableSurfaceDefaults.shape(shape = shape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = NexTVSurface,
            contentColor = NexTVTextPrimary,
            focusedContainerColor = NexTVSurfaceElevated,
            focusedContentColor = NexTVTextPrimary,
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.02f),
        border = ClickableSurfaceDefaults.border(
            border = Border(border = BorderStroke(1.dp, NexTVBorder), shape = shape),
            focusedBorder = Border(border = BorderStroke(2.dp, NexTVFocusRing), shape = shape),
        ),
    ) {
        when (hero) {
            null -> HeroEmptyContent(
                badgeText = "STREAMING NOW",
                badgeColor = NexTVAmber,
                title = if (hasTmdbKey && isTmdbLoading) "Fetching Trending Spotlight..." else "Configure TMDB & Real-Debrid",
                subtitle = "Link your personal TMDB API key and Real-Debrid token in Settings to resume or browse VOD.",
                ctaLabel = "Open Settings",
                icon = Icons.Rounded.Movie,
            )

            is HomeStreamingHero.ContinueWatching -> {
                Box(modifier = Modifier.fillMaxSize()) {
                    NexTVAsyncImage(
                        url = hero.imageUrl,
                        contentDescription = hero.title,
                        fallbackIcon = Icons.Rounded.Movie,
                        fallbackLabel = hero.title,
                        modifier = Modifier.fillMaxSize(),
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.horizontalGradient(
                                    colors = listOf(
                                        NexTVBackground.copy(alpha = 0.94f),
                                        NexTVBackground.copy(alpha = 0.72f),
                                        NexTVBackground.copy(alpha = 0.32f),
                                    ),
                                ),
                            ),
                    )
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            StatusTagPill(text = "STREAMING NOW", color = NexTVAmber)
                            Text(
                                text = hero.mediaTypeLabel,
                                style = MaterialTheme.typography.labelMedium,
                                color = NexTVTextSecondary,
                            )
                        }

                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = hero.title,
                                style = MaterialTheme.typography.titleLarge,
                                color = NexTVTextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = hero.subtitle,
                                style = MaterialTheme.typography.bodyMedium,
                                color = NexTVTextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }

                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            LinearElapsedBar(
                                fraction = hero.progressFraction,
                                fillColor = NexTVAmber,
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.PlayArrow,
                                    contentDescription = null,
                                    tint = NexTVAmber,
                                    modifier = Modifier.size(16.dp),
                                )
                                Text(
                                    text = hero.resumeLabel,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = NexTVAmber,
                                )
                            }
                        }
                    }
                }
            }

            is HomeStreamingHero.TrendingSpotlight -> {
                Box(modifier = Modifier.fillMaxSize()) {
                    NexTVAsyncImage(
                        url = hero.imageUrl,
                        contentDescription = hero.title,
                        fallbackIcon = Icons.Rounded.Movie,
                        fallbackLabel = hero.title,
                        modifier = Modifier.fillMaxSize(),
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.horizontalGradient(
                                    colors = listOf(
                                        NexTVBackground.copy(alpha = 0.94f),
                                        NexTVBackground.copy(alpha = 0.74f),
                                        NexTVBackground.copy(alpha = 0.30f),
                                    ),
                                ),
                            ),
                    )
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            StatusTagPill(text = "STREAMING NOW", color = NexTVAmber)
                            Text(
                                text = listOfNotNull(hero.mediaTypeLabel, hero.yearLabel, hero.ratingLabel).joinToString(" • "),
                                style = MaterialTheme.typography.labelMedium,
                                color = NexTVTextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }

                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = hero.title,
                                style = MaterialTheme.typography.titleLarge,
                                color = NexTVTextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = hero.overview,
                                style = MaterialTheme.typography.bodyMedium,
                                color = NexTVTextSecondary,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }

                        Text(
                            text = "Trending Spotlight",
                            style = MaterialTheme.typography.labelMedium,
                            color = NexTVAmber,
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun HeroEmptyContent(
    badgeText: String,
    badgeColor: Color,
    title: String,
    subtitle: String,
    ctaLabel: String,
    icon: ImageVector,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        StatusTagPill(text = badgeText, color = badgeColor)

        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                color = NexTVTextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = NexTVTextSecondary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = badgeColor,
                modifier = Modifier.size(16.dp),
            )
            Text(
                text = ctaLabel,
                style = MaterialTheme.typography.labelMedium,
                color = badgeColor,
            )
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun LiveChannelHomeCard(
    item: HomeLiveChannelCard,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(12.dp)
    Surface(
        onClick = onClick,
        modifier = modifier.size(width = 206.dp, height = 114.dp),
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
                    contentDescription = item.channel.name,
                    fallbackIcon = Icons.Rounded.LiveTv,
                    fallbackLabel = item.channel.name,
                    modifier = Modifier
                        .size(32.dp)
                        .clip(RoundedCornerShape(6.dp)),
                )
                Text(
                    text = item.channel.name,
                    style = MaterialTheme.typography.titleSmall,
                    color = NexTVTextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                StatusTagPill(text = "LIVE", color = NexTVLiveRed)
            }

            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = item.programTitle,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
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

            LinearElapsedBar(
                fraction = if (item.hasGuideData) item.progressFraction else 0f,
                fillColor = NexTVLiveRed,
            )
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun OnDemandPosterCard(
    item: HomeOnDemandItem,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(12.dp)
    Surface(
        onClick = onClick,
        modifier = modifier.size(width = 122.dp, height = 200.dp),
        shape = ClickableSurfaceDefaults.shape(shape = shape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = NexTVSurface,
            contentColor = NexTVTextPrimary,
            focusedContainerColor = NexTVSurfaceElevated,
            focusedContentColor = NexTVTextPrimary,
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.04f),
        border = ClickableSurfaceDefaults.border(
            border = Border(border = BorderStroke(1.dp, NexTVBorder), shape = shape),
            focusedBorder = Border(border = BorderStroke(2.dp, NexTVFocusRing), shape = shape),
        ),
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            NexTVAsyncImage(
                url = item.posterUrl,
                contentDescription = item.title,
                fallbackIcon = Icons.Rounded.Movie,
                fallbackLabel = item.title,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(142.dp)
                    .clip(RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp)),
            )

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = item.title,
                    style = MaterialTheme.typography.labelMedium,
                    color = NexTVTextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val chipsText = listOfNotNull(item.mediaTypeLabel, item.yearLabel, item.ratingLabel).joinToString(" • ")
                Text(
                    text = chipsText,
                    style = MaterialTheme.typography.labelSmall,
                    color = NexTVAmber,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun EpgPreviewStrip(
    preview: HomeEpgPreview,
    railFocusRequester: FocusRequester,
    firstNowCellFocusRequester: FocusRequester,
    onOpenGuide: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    if (preview.rows.isEmpty()) {
        CompactSectionCtaCard(
            title = "TV Guide Ready Once Channels Sync",
            description = "Sync an IPTV playlist and XMLTV feed in Settings to view live half-hour time slots here.",
            actionLabel = "Configure EPG",
            icon = Icons.Rounded.CalendarViewWeek,
            accentColor = NexTVAmber,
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
            .clip(RoundedCornerShape(12.dp))
            .background(NexTVSurface)
            .border(1.dp, NexTVBorder, RoundedCornerShape(12.dp))
            .padding(12.dp),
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
                color = NexTVTextMuted,
                modifier = Modifier.width(136.dp),
            )
            preview.slotLabels.forEachIndexed { idx, slotLabel ->
                Text(
                    text = if (idx == 0) "$slotLabel • NOW" else slotLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (idx == 0) NexTVAmber else NexTVTextSecondary,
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
                        contentDescription = row.channel.name,
                        fallbackLabel = row.channel.name,
                        modifier = Modifier
                            .size(28.dp)
                            .clip(RoundedCornerShape(6.dp)),
                    )
                    Text(
                        text = row.channel.name,
                        style = MaterialTheme.typography.titleSmall,
                        color = NexTVTextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                row.cells.forEach { cell ->
                    val cellShape = RoundedCornerShape(8.dp)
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
                                NexTVLiveRed.copy(alpha = 0.14f)
                            } else {
                                NexTVBackground
                            },
                            contentColor = if (cell.hasGuideData) NexTVTextPrimary else NexTVTextMuted,
                            focusedContainerColor = NexTVSurfaceElevated,
                            focusedContentColor = NexTVTextPrimary,
                        ),
                        border = ClickableSurfaceDefaults.border(
                            border = Border(
                                border = BorderStroke(
                                    width = 1.dp,
                                    color = if (cell.isLiveSlot && cell.hasGuideData) {
                                        NexTVLiveRed.copy(alpha = 0.55f)
                                    } else {
                                        NexTVBorder
                                    },
                                ),
                                shape = cellShape,
                            ),
                            focusedBorder = Border(border = BorderStroke(2.dp, NexTVFocusRing), shape = cellShape),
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
private fun CompactSectionCtaCard(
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
        modifier = modifier.heightIn(min = 82.dp),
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
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = accentColor,
                modifier = Modifier.size(26.dp),
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = NexTVTextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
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
                color = accentColor,
            )
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun SectionHeaderRow(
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

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun StatusTagPill(
    text: String,
    color: Color,
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(5.dp))
            .background(color.copy(alpha = 0.2f))
            .border(1.dp, color.copy(alpha = 0.7f), RoundedCornerShape(5.dp))
            .padding(horizontal = 7.dp, vertical = 2.dp),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = color,
        )
    }
}

@Composable
private fun LinearElapsedBar(
    fraction: Float,
    fillColor: Color,
) {
    val clamped = fraction.coerceIn(0f, 1f)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(3.dp)
            .clip(RoundedCornerShape(2.dp))
            .background(NexTVBorder),
    ) {
        if (clamped > 0f) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(clamped)
                    .fillMaxHeight()
                    .background(fillColor),
            )
        }
    }
}
