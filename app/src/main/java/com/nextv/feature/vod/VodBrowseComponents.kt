package com.nextv.feature.vod

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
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
import com.nextv.ui.components.NexTVAsyncImage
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

    val filterRequesters = remember {
        VodCatalogFilter.entries.associateWith { FocusRequester() }
    }
    val activeFilterRequester = filterRequesters.getValue(uiState.selectedFilter)
    val gridRequester = remember { FocusRequester() }
    val restorePosterRequester = remember { FocusRequester() }
    val restoreTmdbId = uiState.lastFocusedTmdbId ?: uiState.items.firstOrNull()?.tmdbId

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(NexTVBackground)
            .padding(horizontal = 20.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = kind.screenTitle,
                    style = MaterialTheme.typography.headlineMedium,
                    color = NexTVTextPrimary,
                )
                Text(
                    text = if (uiState.items.isNotEmpty()) {
                        "${uiState.items.size} TMDB titles • ${uiState.selectedFilter.label}"
                    } else {
                        "Powered by your personal TMDB API key & BYO Stremio add-ons"
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = NexTVTextSecondary,
                )
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                VodCatalogFilter.entries.forEachIndexed { index, filter ->
                    val isSelected = uiState.selectedFilter == filter
                    val chipRequester = filterRequesters.getValue(filter)
                    VodFilterChip(
                        label = filter.label,
                        isSelected = isSelected,
                        modifier = Modifier
                            .focusRequester(chipRequester)
                            .then(
                                if (uiState.items.isEmpty() && isSelected && uiState.errorMessage == null) {
                                    Modifier.focusRequester(contentFocusRequester)
                                } else {
                                    Modifier
                                },
                            )
                            .focusProperties {
                                if (index == 0) {
                                    left = railFocusRequester
                                }
                                if (uiState.items.isNotEmpty()) {
                                    down = gridRequester
                                }
                            },
                        onClick = { viewModel.selectFilter(filter) },
                    )
                }
            }
        }

        when {
            uiState.isLoading && uiState.items.isEmpty() -> {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(NexTVSurface)
                        .border(1.dp, NexTVBorder, RoundedCornerShape(14.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "Loading ${kind.screenTitle} from TMDB...",
                        style = MaterialTheme.typography.titleMedium,
                        color = NexTVTextSecondary,
                    )
                }
            }

            uiState.errorMessage != null && uiState.items.isEmpty() -> {
                VodErrorCard(
                    message = uiState.errorMessage.orEmpty(),
                    contentFocusRequester = contentFocusRequester,
                    railFocusRequester = railFocusRequester,
                    upFocusRequester = activeFilterRequester,
                    onRetry = viewModel::retry,
                )
            }

            uiState.items.isEmpty() -> {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(NexTVSurface)
                        .border(1.dp, NexTVBorder, RoundedCornerShape(14.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "No titles returned by TMDB for ${uiState.selectedFilter.label}.",
                        style = MaterialTheme.typography.titleMedium,
                        color = NexTVTextSecondary,
                    )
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
                    contentPadding = PaddingValues(top = 2.dp, bottom = 18.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    itemsIndexed(
                        items = uiState.items,
                        key = { _, item -> item.mediaKey },
                    ) { index, item ->
                        val isRestoreTarget = item.tmdbId == restoreTmdbId
                        VodGridPosterCard(
                            item = item,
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
                                        up = activeFilterRequester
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
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun VodGridPosterCard(
    item: VodPosterItem,
    modifier: Modifier = Modifier,
    cardWidthDp: Int = 0,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(12.dp)
    val fallbackIcon = if (item.mediaType == "tv") Icons.Rounded.Tv else Icons.Rounded.Movie
    val sizeModifier = if (cardWidthDp > 0) {
        modifier.size(width = cardWidthDp.dp, height = 196.dp)
    } else {
        modifier
            .fillMaxWidth()
            .height(190.dp)
    }

    Surface(
        onClick = onClick,
        modifier = sizeModifier,
        shape = ClickableSurfaceDefaults.shape(shape = shape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = NexTVSurface,
            contentColor = NexTVTextPrimary,
            focusedContainerColor = NexTVSurfaceElevated,
            focusedContentColor = NexTVTextPrimary,
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.035f),
        border = ClickableSurfaceDefaults.border(
            border = Border(border = BorderStroke(1.dp, NexTVBorder), shape = shape),
            focusedBorder = Border(border = BorderStroke(2.dp, NexTVFocusRing), shape = shape),
        ),
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            NexTVAsyncImage(
                url = item.posterUrl,
                contentDescription = item.title,
                fallbackIcon = fallbackIcon,
                fallbackLabel = item.title,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(138.dp)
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
                val metaText = listOfNotNull(item.yearLabel, item.ratingLabel)
                    .joinToString(" • ")
                    .ifBlank { item.typeBadgeLabel }
                Text(
                    text = metaText,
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
private fun VodFilterChip(
    label: String,
    isSelected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(10.dp)
    Surface(
        onClick = onClick,
        modifier = modifier.height(38.dp),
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
            modifier = Modifier.padding(horizontal = 16.dp),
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
private fun VodUnconfiguredState(
    kind: VodCatalogKind,
    contentFocusRequester: FocusRequester,
    railFocusRequester: FocusRequester,
    onOpenSettings: () -> Unit,
) {
    val cardShape = RoundedCornerShape(14.dp)
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(NexTVBackground)
            .padding(24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            onClick = onOpenSettings,
            modifier = Modifier
                .width(560.dp)
                .focusRequester(contentFocusRequester)
                .focusProperties { left = railFocusRequester },
            shape = ClickableSurfaceDefaults.shape(shape = cardShape),
            colors = ClickableSurfaceDefaults.colors(
                containerColor = NexTVSurface,
                contentColor = NexTVTextPrimary,
                focusedContainerColor = NexTVSurfaceElevated,
                focusedContentColor = NexTVTextPrimary,
            ),
            border = ClickableSurfaceDefaults.border(
                border = Border(border = BorderStroke(1.dp, NexTVBorder), shape = cardShape),
                focusedBorder = Border(border = BorderStroke(2.dp, NexTVFocusRing), shape = cardShape),
            ),
        ) {
            Column(
                modifier = Modifier.padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Key,
                        contentDescription = null,
                        tint = NexTVAmber,
                        modifier = Modifier.size(28.dp),
                    )
                    Text(
                        text = kind.screenTitle,
                        style = MaterialTheme.typography.headlineSmall,
                        color = NexTVTextPrimary,
                    )
                }
                Text(
                    text = "Add your personal TMDB API key in Settings to browse trending and popular catalogs, view episodes, and resolve streams via BYO Stremio add-ons.",
                    style = MaterialTheme.typography.bodyLarge,
                    color = NexTVTextSecondary,
                )
                Text(
                    text = "Add TMDB API Key in Settings",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = NexTVAmber,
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
    val cardShape = RoundedCornerShape(14.dp)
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
            shape = ClickableSurfaceDefaults.shape(shape = cardShape),
            colors = ClickableSurfaceDefaults.colors(
                containerColor = NexTVSurface,
                contentColor = NexTVTextPrimary,
                focusedContainerColor = NexTVSurfaceElevated,
                focusedContentColor = NexTVTextPrimary,
            ),
            border = ClickableSurfaceDefaults.border(
                border = Border(border = BorderStroke(1.dp, NexTVLiveRed.copy(alpha = 0.6f)), shape = cardShape),
                focusedBorder = Border(border = BorderStroke(2.dp, NexTVFocusRing), shape = cardShape),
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
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = null,
                        tint = NexTVLiveRed,
                        modifier = Modifier.size(22.dp),
                    )
                    Text(
                        text = "Unable to Load TMDB Catalog",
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
                    text = "Retry",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = NexTVAmber,
                )
            }
        }
    }
}

private const val GRID_COLUMNS = 5
