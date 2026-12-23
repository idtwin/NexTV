package com.nextv.feature.livetv

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusGroup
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddCircleOutline
import androidx.compose.material.icons.rounded.LiveTv
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarOutline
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
import com.nextv.ui.components.HairlineFilterItem
import com.nextv.ui.components.HairlineFilterStrip
import com.nextv.ui.components.MinimalFilterMenuDialog
import com.nextv.ui.components.MinimalFilterMenuOption
import com.nextv.ui.components.MinimalUnderlineSearchBar
import com.nextv.ui.components.NexTVAsyncImage
import com.nextv.ui.theme.CinematicPrimaryPillButton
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
fun LiveTvScreen(
    contentFocusRequester: FocusRequester,
    railFocusRequester: FocusRequester,
    onOpenSettings: () -> Unit,
    onLaunchPlayback: (PlaybackRequest) -> Unit,
    viewModel: LiveTvViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    if (uiState.totalUnfilteredChannelCount == 0) {
        LiveTvEmptyState(
            title = "Live TV (IPTV)",
            message = "No IPTV channels are synced yet. Configure Xtream Codes or M3U/XMLTV in Settings and run Sync Now.",
            actionLabel = "Go to Settings",
            contentFocusRequester = contentFocusRequester,
            railFocusRequester = railFocusRequester,
            onAction = onOpenSettings,
        )
        return
    }

    var activeFilterMenuId by remember { mutableStateOf<String?>(null) }
    var lastFilterMenuTriggerId by remember { mutableStateOf<String?>(null) }
    var wasFilterMenuOpen by remember { mutableStateOf(false) }
    val searchFocusRequester = remember { FocusRequester() }
    val filterItemRequesters = remember {
        mapOf(
            "profile" to FocusRequester(),
            "category" to FocusRequester(),
            "favorites" to FocusRequester(),
            "liveEpg" to FocusRequester(),
            "sort" to FocusRequester(),
        )
    }
    val profileFilterRequester = filterItemRequesters.getValue("profile")
    val clearFiltersRequester = remember { FocusRequester() }

    LaunchedEffect(activeFilterMenuId) {
        val isOpen = activeFilterMenuId != null
        if (wasFilterMenuOpen && !isOpen) {
            withFrameNanos { }
            val target = lastFilterMenuTriggerId?.let { filterItemRequesters[it] } ?: profileFilterRequester
            runCatching { target.requestFocus() }
        }
        wasFilterMenuOpen = isOpen
    }

    val hasActiveFilterOrSearch = !uiState.filterState.isDefault || uiState.searchQuery.isNotBlank()
    val activeProfileName = remember(uiState.profileOptions, uiState.filterState.profileId) {
        uiState.profileOptions.firstOrNull { it.id == uiState.filterState.profileId }?.name
    }
    val activeCategoryName = remember(uiState.categories, uiState.selectedCategoryId) {
        uiState.categories.firstOrNull { it.id == uiState.selectedCategoryId }?.name ?: "All Channels"
    }
    val hairlineItems = listOf(
        HairlineFilterItem(
            id = "profile",
            label = "Profile: ${activeProfileName ?: "All"}",
            isActive = uiState.filterState.profileId != null,
            onClick = {
                lastFilterMenuTriggerId = "profile"
                activeFilterMenuId = "profile"
            },
        ),
        HairlineFilterItem(
            id = "category",
            label = "Category: $activeCategoryName",
            isActive = uiState.selectedCategoryId != LiveTvUiState.ALL_CATEGORY_ID,
            onClick = {
                lastFilterMenuTriggerId = "category"
                activeFilterMenuId = "category"
            },
        ),
        HairlineFilterItem(
            id = "favorites",
            label = if (uiState.filterState.favoritesOnly) "Favorites: On" else "Favorites: Off",
            isActive = uiState.filterState.favoritesOnly,
            showCaret = false,
            onClick = {
                viewModel.applyFilter(
                    uiState.filterState.copy(favoritesOnly = !uiState.filterState.favoritesOnly),
                )
            },
        ),
        HairlineFilterItem(
            id = "liveEpg",
            label = if (uiState.filterState.hasLiveEpgOnly) "Live EPG: Only" else "Live EPG: All",
            isActive = uiState.filterState.hasLiveEpgOnly,
            showCaret = false,
            onClick = {
                viewModel.applyFilter(
                    uiState.filterState.copy(hasLiveEpgOnly = !uiState.filterState.hasLiveEpgOnly),
                )
            },
        ),
        HairlineFilterItem(
            id = "sort",
            label = "Sort: ${uiState.filterState.sortOption.label}",
            isActive = uiState.filterState.sortOption != LiveTvSortOption.CHANNEL_NUMBER,
            onClick = {
                lastFilterMenuTriggerId = "sort"
                activeFilterMenuId = "sort"
            },
        ),
    )

    val categoryListState = rememberLazyListState()
    val categoryRequesters = remember { mutableMapOf<Long, FocusRequester>() }
    val activeCategoryRequester = categoryRequesters.getOrPut(uiState.selectedCategoryId) { FocusRequester() }
    val channelListState = rememberLazyListState()
    val channelRowRequesters = remember(uiState.selectedCategoryId, uiState.filterState, uiState.searchQuery) {
        mutableMapOf<Long, FocusRequester>()
    }
    var lastFocusedChannelId by remember(uiState.selectedCategoryId) {
        mutableStateOf<Long?>(null)
    }
    val targetChannelId by remember(channelListState, uiState.channels) {
        derivedStateOf {
            val visibleKeys = channelListState.layoutInfo.visibleItemsInfo.mapNotNull { it.key as? Long }
            when {
                lastFocusedChannelId != null &&
                    uiState.channels.any { it.channel.id == lastFocusedChannelId } &&
                    (visibleKeys.isEmpty() || lastFocusedChannelId in visibleKeys) -> lastFocusedChannelId
                visibleKeys.isNotEmpty() -> visibleKeys.first()
                else -> uiState.channels.firstOrNull()?.channel?.id
            }
        }
    }
    val targetChannelRequester = targetChannelId?.let { id ->
        channelRowRequesters.getOrPut(id) { FocusRequester() }
    }

    val hasSearchMatches = uiState.searchQuery.isNotBlank() && uiState.channels.isNotEmpty() && targetChannelId != null
    val entryCategoryId by remember(categoryListState, uiState.categories, uiState.selectedCategoryId) {
        derivedStateOf {
            val visibleKeys = categoryListState.layoutInfo.visibleItemsInfo.mapNotNull { it.key as? Long }
            when {
                uiState.categories.any { it.id == uiState.selectedCategoryId } &&
                    (visibleKeys.isEmpty() || uiState.selectedCategoryId in visibleKeys) -> uiState.selectedCategoryId
                visibleKeys.isNotEmpty() -> visibleKeys.first()
                else -> uiState.categories.firstOrNull()?.id
            }
        }
    }
    val entryIsSearchBar = !hasSearchMatches && (uiState.searchQuery.isNotBlank() || entryCategoryId == null)
    val activeSearchRequester = if (entryIsSearchBar) contentFocusRequester else searchFocusRequester

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(NexTVBackground),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .focusProperties { canFocus = activeFilterMenuId == null }
                .padding(horizontal = 20.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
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
                        text = "Live TV Channels",
                        style = MaterialTheme.typography.headlineSmall,
                        color = NexTVTextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val subtitle = buildList {
                        add("${uiState.channels.size} showing • ${uiState.totalChannelCount} total")
                        if (uiState.filterState.profileId != null && !activeProfileName.isNullOrBlank()) {
                            add(activeProfileName)
                        }
                        if (uiState.searchQuery.isNotBlank()) {
                            add("Search: \"${uiState.searchQuery.trim()}\"")
                        }
                    }.joinToString(" • ")
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = NexTVTextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                MinimalUnderlineSearchBar(
                    query = uiState.searchQuery,
                    onQueryChange = viewModel::updateSearchQuery,
                    onClear = viewModel::clearSearchQuery,
                    placeholder = "Channel, #, or show...",
                    searchFocusRequester = activeSearchRequester,
                    leftFocusRequester = railFocusRequester,
                    downFocusRequester = profileFilterRequester,
                    height = 34.dp,
                    modifier = Modifier.width(280.dp),
                )
            }

            HairlineFilterStrip(
                items = hairlineItems,
                itemRequesters = filterItemRequesters,
                leftFocusRequester = railFocusRequester,
                showReset = hasActiveFilterOrSearch,
                onReset = viewModel::resetFilters,
                upFocusRequester = activeSearchRequester,
                downFocusRequester = if (uiState.channels.isEmpty()) {
                    clearFiltersRequester
                } else {
                    targetChannelRequester ?: activeCategoryRequester
                },
                height = 28.dp,
            )

            Row(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                LazyColumn(
                    state = categoryListState,
                    modifier = Modifier
                        .width(204.dp)
                        .fillMaxHeight(),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(vertical = 2.dp),
                ) {
                    itemsIndexed(
                        items = uiState.categories,
                        key = { _, category -> category.id },
                    ) { index, category ->
                        val requester = categoryRequesters.getOrPut(category.id) { FocusRequester() }
                        val isSelected = category.id == uiState.selectedCategoryId
                        val isEntryCategory = !hasSearchMatches && !entryIsSearchBar && category.id == entryCategoryId
                        val isLast = index == uiState.categories.lastIndex

                        CategoryFilterCard(
                            category = category,
                            isSelected = isSelected,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(46.dp)
                                .focusRequester(requester)
                                .then(
                                    if (isEntryCategory) {
                                        Modifier.focusRequester(contentFocusRequester)
                                    } else {
                                        Modifier
                                    },
                                )
                                .focusProperties {
                                    left = railFocusRequester
                                    if (index == 0) {
                                        up = profileFilterRequester
                                    }
                                    right = when {
                                        uiState.channels.isNotEmpty() && targetChannelRequester != null ->
                                            targetChannelRequester
                                        else -> clearFiltersRequester
                                    }
                                    if (isLast) {
                                        down = FocusRequester.Cancel
                                    }
                                }
                                .onFocusChanged { focusState ->
                                    if (focusState.isFocused && !isSelected) {
                                        viewModel.selectCategory(category.id)
                                    }
                                },
                            onClick = { viewModel.selectCategory(category.id) },
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(14.dp))
                        .background(NexTVSurface)
                        .border(1.dp, NexTVBorder, RoundedCornerShape(14.dp))
                        .padding(14.dp),
                ) {
                    if (uiState.channels.isEmpty()) {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterVertically),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            val hasActiveFilterOrSearch = uiState.searchQuery.isNotBlank() || !uiState.filterState.isDefault
                            Text(
                                text = when {
                                    hasActiveFilterOrSearch -> "No matching channels"
                                    uiState.selectedCategoryId == LiveTvUiState.FAVORITES_CATEGORY_ID ->
                                        "No favorite channels yet"
                                    else -> "No channels in this category"
                                },
                                style = MaterialTheme.typography.titleMedium,
                                color = NexTVTextPrimary,
                            )
                            Text(
                                text = if (hasActiveFilterOrSearch) {
                                    "Try adjusting your search query, profile, or category filters."
                                } else {
                                    "Select the star icon on any channel row to pin it to Favorites."
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = NexTVTextSecondary,
                            )
                            if (hasActiveFilterOrSearch) {
                                CinematicPrimaryPillButton(
                                    label = "Clear Filters",
                                    icon = Icons.Rounded.RestartAlt,
                                    onClick = viewModel::resetFilters,
                                    height = 36.dp,
                                    modifier = Modifier
                                        .focusRequester(clearFiltersRequester)
                                        .focusProperties {
                                            left = activeCategoryRequester
                                            up = profileFilterRequester
                                        },
                                )
                            }
                        }
                    } else {
                        LazyColumn(
                            state = channelListState,
                            modifier = Modifier
                                .fillMaxSize()
                                .focusGroup()
                                .then(
                                    if (targetChannelRequester != null) {
                                        Modifier.focusRestorer(targetChannelRequester)
                                    } else {
                                        Modifier
                                    },
                                ),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            itemsIndexed(
                                items = uiState.channels,
                                key = { _, row -> row.channel.id },
                            ) { index, row ->
                                val rowRequester = channelRowRequesters.getOrPut(row.channel.id) { FocusRequester() }
                                val isSearchEntryRow = hasSearchMatches && row.channel.id == targetChannelId
                                ChannelBrowserRow(
                                    row = row,
                                    categoryFocusRequester = activeCategoryRequester,
                                    rowModifier = Modifier
                                        .focusRequester(rowRequester)
                                        .then(
                                            if (isSearchEntryRow) {
                                                Modifier.focusRequester(contentFocusRequester)
                                            } else {
                                                Modifier
                                            },
                                        )
                                        .then(
                                            if (index == 0) {
                                                Modifier.focusProperties { up = profileFilterRequester }
                                            } else {
                                                Modifier
                                            },
                                        )
                                        .onFocusChanged { focusState ->
                                            if (focusState.isFocused) {
                                                lastFocusedChannelId = row.channel.id
                                            }
                                        },
                                    onPlay = { onLaunchPlayback(row.playbackRequest) },
                                    onToggleFavorite = {
                                        viewModel.toggleFavorite(
                                            channelId = row.channel.id,
                                            isCurrentlyFavorite = row.channel.isFavorite,
                                        )
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }

        when (activeFilterMenuId) {
            "profile" -> {
                val options = remember(uiState.profileOptions) {
                    uiState.profileOptions.map { option ->
                        MinimalFilterMenuOption(value = option.id, label = option.name)
                    }
                }
                MinimalFilterMenuDialog(
                    title = "IPTV Profile",
                    options = options,
                    selectedValue = uiState.filterState.profileId,
                    onSelect = { profileId ->
                        viewModel.applyFilter(
                            uiState.filterState.copy(
                                profileId = profileId,
                                categoryId = LiveTvUiState.ALL_CATEGORY_ID,
                            ),
                        )
                    },
                    onDismiss = { activeFilterMenuId = null },
                )
            }
            "category" -> {
                val categories = remember(uiState.filterState.profileId, uiState.categories) {
                    viewModel.getCategoriesForProfile(uiState.filterState.profileId)
                }
                val options = remember(categories) {
                    categories.map { cat ->
                        MinimalFilterMenuOption(
                            value = cat.id,
                            label = cat.name,
                            subtitle = "${cat.channelCount} channels",
                        )
                    }
                }
                MinimalFilterMenuDialog(
                    title = "Category",
                    options = options,
                    selectedValue = uiState.selectedCategoryId,
                    onSelect = { categoryId ->
                        viewModel.applyFilter(uiState.filterState.copy(categoryId = categoryId))
                    },
                    onDismiss = { activeFilterMenuId = null },
                )
            }
            "sort" -> {
                val options = remember {
                    LiveTvSortOption.entries.map { sort ->
                        MinimalFilterMenuOption(value = sort, label = sort.label)
                    }
                }
                MinimalFilterMenuDialog(
                    title = "Sort Channels",
                    options = options,
                    selectedValue = uiState.filterState.sortOption,
                    onSelect = { sortOption ->
                        viewModel.applyFilter(uiState.filterState.copy(sortOption = sortOption))
                    },
                    onDismiss = { activeFilterMenuId = null },
                )
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun CategoryFilterCard(
    category: LiveTvCategoryItem,
    isSelected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(10.dp)
    Surface(
        onClick = onClick,
        modifier = modifier,
        shape = ClickableSurfaceDefaults.shape(shape = shape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (isSelected) NexTVSurface else Color.Transparent,
            contentColor = if (isSelected) NexTVTextPrimary else NexTVTextSecondary,
            focusedContainerColor = NexTVSurfaceElevated,
            focusedContentColor = NexTVTextPrimary,
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.02f),
        border = ClickableSurfaceDefaults.border(
            border = Border(
                border = BorderStroke(1.dp, if (isSelected) NexTVBorder else Color.Transparent),
                shape = shape,
            ),
            focusedBorder = Border(border = BorderStroke(2.dp, NexTVFocusRing), shape = shape),
        ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = category.name,
                style = MaterialTheme.typography.titleSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = category.channelCount.toString(),
                style = MaterialTheme.typography.labelSmall,
                color = if (isSelected) NexTVAmber else NexTVTextMuted,
                modifier = Modifier.padding(start = 8.dp),
            )
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun ChannelBrowserRow(
    row: LiveTvChannelRowUi,
    categoryFocusRequester: FocusRequester,
    rowModifier: Modifier = Modifier,
    onPlay: () -> Unit,
    onToggleFavorite: () -> Unit,
) {
    val rowShape = RoundedCornerShape(10.dp)
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Surface(
            onClick = onPlay,
            modifier = rowModifier
                .weight(1f)
                .height(70.dp)
                .focusProperties { left = categoryFocusRequester },
            shape = ClickableSurfaceDefaults.shape(shape = rowShape),
            colors = ClickableSurfaceDefaults.colors(
                containerColor = NexTVBackground,
                contentColor = NexTVTextPrimary,
                focusedContainerColor = NexTVSurfaceElevated,
                focusedContentColor = NexTVTextPrimary,
            ),
            scale = ClickableSurfaceDefaults.scale(focusedScale = 1.015f),
            border = ClickableSurfaceDefaults.border(
                border = Border(border = BorderStroke(1.dp, NexTVBorder), shape = rowShape),
                focusedBorder = Border(border = BorderStroke(2.dp, NexTVFocusRing), shape = rowShape),
            ),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = "%03d".format(row.displayNumber),
                    style = MaterialTheme.typography.labelMedium,
                    color = NexTVAmber,
                    modifier = Modifier.width(36.dp),
                )

                NexTVAsyncImage(
                    url = row.channel.logoUrl,
                    contentDescription = row.channel.effectiveName,
                    fallbackIcon = Icons.Rounded.LiveTv,
                    fallbackLabel = row.channel.effectiveName,
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(8.dp)),
                )

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    Text(
                        text = row.channel.effectiveName,
                        style = MaterialTheme.typography.titleMedium,
                        color = NexTVTextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.fillMaxWidth(),
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = row.currentProgramTitle,
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (row.hasGuideData) NexTVTextSecondary else NexTVTextMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        if (!row.currentProgramTimeRange.isNullOrBlank()) {
                            Text(
                                text = row.currentProgramTimeRange,
                                style = MaterialTheme.typography.labelSmall,
                                color = NexTVTextSecondary,
                                modifier = Modifier.padding(start = 8.dp),
                            )
                        }
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(3.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(NexTVBorder),
                    ) {
                        if (row.hasGuideData && row.progressFraction > 0f) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(row.progressFraction.coerceIn(0f, 1f))
                                    .fillMaxHeight()
                                    .background(NexTVLiveRed),
                            )
                        }
                    }
                }
            }
        }

        val favShape = RoundedCornerShape(10.dp)
        Surface(
            onClick = onToggleFavorite,
            modifier = Modifier.size(width = 52.dp, height = 70.dp),
            shape = ClickableSurfaceDefaults.shape(shape = favShape),
            colors = ClickableSurfaceDefaults.colors(
                containerColor = NexTVBackground,
                contentColor = if (row.channel.isFavorite) NexTVAmber else NexTVTextSecondary,
                focusedContainerColor = NexTVSurfaceElevated,
                focusedContentColor = NexTVAmber,
            ),
            scale = ClickableSurfaceDefaults.scale(focusedScale = 1.04f),
            border = ClickableSurfaceDefaults.border(
                border = Border(border = BorderStroke(1.dp, NexTVBorder), shape = favShape),
                focusedBorder = Border(border = BorderStroke(2.dp, NexTVFocusRing), shape = favShape),
            ),
        ) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = if (row.channel.isFavorite) Icons.Rounded.Star else Icons.Rounded.StarOutline,
                    contentDescription = if (row.channel.isFavorite) "Remove favorite" else "Add favorite",
                    modifier = Modifier.size(22.dp),
                )
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun LiveTvEmptyState(
    title: String,
    message: String,
    actionLabel: String,
    contentFocusRequester: FocusRequester,
    railFocusRequester: FocusRequester,
    onAction: () -> Unit,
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
            onClick = onAction,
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
                        imageVector = Icons.Rounded.AddCircleOutline,
                        contentDescription = null,
                        tint = NexTVLiveRed,
                        modifier = Modifier.size(28.dp),
                    )
                    Text(
                        text = title,
                        style = MaterialTheme.typography.headlineSmall,
                        color = NexTVTextPrimary,
                    )
                }
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodyLarge,
                    color = NexTVTextSecondary,
                )
                Text(
                    text = actionLabel,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = NexTVLiveRed,
                )
            }
        }
    }
}
