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
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarOutline
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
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
import androidx.tv.material3.Glow
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.nextv.data.db.entity.ChannelEntity
import com.nextv.data.iptv.XmltvChannelEntry
import com.nextv.player.PlaybackRequest
import com.nextv.ui.components.AssignEpgGuideDialog
import com.nextv.ui.components.ChannelQuickActionTarget
import com.nextv.ui.components.ChannelQuickActionsSheet
import com.nextv.ui.components.MinimalFilterMenuOption
import com.nextv.ui.components.NexTVAsyncImage
import com.nextv.ui.components.ObsidianActionSheetDialog
import com.nextv.ui.components.ObsidianActionSheetOption
import com.nextv.ui.components.ObsidianBrowseHeaderBar
import com.nextv.ui.components.ObsidianCenterToast
import com.nextv.ui.components.ObsidianFilterDrawer
import com.nextv.ui.components.ObsidianInlineSearchOverlay
import com.nextv.ui.components.SettingsHairlineActionRow
import com.nextv.ui.components.SettingsHairlineSelectRow
import com.nextv.ui.components.SettingsHairlineToggleRow
import com.nextv.ui.components.tvLongPressAndMenu
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import com.nextv.ui.theme.CinematicGlass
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
import com.nextv.ui.theme.appleTvFocusBloom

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

    val coroutineScope = rememberCoroutineScope()
    var isFilterDrawerOpen by remember { mutableStateOf(false) }
    var wasFilterDrawerOpen by remember { mutableStateOf(false) }
    var isSearchOverlayOpen by remember { mutableStateOf(false) }
    var wasSearchOverlayOpen by remember { mutableStateOf(false) }
    var drawerRestoreTarget by remember { mutableStateOf<FocusRequester?>(null) }
    var categoryPinTarget by remember { mutableStateOf<LiveTvCategoryItem?>(null) }
    var focusedCategoryItem by remember { mutableStateOf<LiveTvCategoryItem?>(null) }
    var lastCategoryPinRequester by remember { mutableStateOf<FocusRequester?>(null) }
    var wasCategoryPinOpen by remember { mutableStateOf(false) }
    var focusedChannelRow by remember { mutableStateOf<LiveTvChannelRowUi?>(null) }
    var channelQuickActionTarget by remember { mutableStateOf<ChannelQuickActionTarget?>(null) }
    var lastChannelActionRequester by remember { mutableStateOf<FocusRequester?>(null) }
    var wasChannelActionOpen by remember { mutableStateOf(false) }
    var assignEpgTarget by remember { mutableStateOf<ChannelEntity?>(null) }
    var assignEpgEntries by remember { mutableStateOf<List<XmltvChannelEntry>>(emptyList()) }
    var wasAssignEpgOpen by remember { mutableStateOf(false) }
    var toastMessage by remember { mutableStateOf<String?>(null) }
    var pendingRemovalFocus by remember { mutableStateOf<Triple<Long, Long?, Boolean>?>(null) }

    val filterButtonRequester = remember { FocusRequester() }
    val searchButtonRequester = remember { FocusRequester() }
    val clearFiltersRequester = remember { FocusRequester() }

    LaunchedEffect(toastMessage) {
        if (!toastMessage.isNullOrBlank()) {
            delay(2_400L)
            toastMessage = null
        }
    }

    LaunchedEffect(isFilterDrawerOpen) {
        if (wasFilterDrawerOpen && !isFilterDrawerOpen) {
            val target = drawerRestoreTarget ?: filterButtonRequester
            for (attempt in 0 until 4) {
                withFrameNanos { }
                if (runCatching { target.requestFocus() }.getOrElse { false }) break
            }
        }
        wasFilterDrawerOpen = isFilterDrawerOpen
    }

    LaunchedEffect(isSearchOverlayOpen) {
        if (wasSearchOverlayOpen && !isSearchOverlayOpen) {
            for (attempt in 0 until 4) {
                withFrameNanos { }
                if (runCatching { searchButtonRequester.requestFocus() }.getOrElse { false }) break
            }
        }
        wasSearchOverlayOpen = isSearchOverlayOpen
    }

    LaunchedEffect(categoryPinTarget) {
        val isOpen = categoryPinTarget != null
        if (wasCategoryPinOpen && !isOpen) {
            val target = lastCategoryPinRequester ?: contentFocusRequester
            for (attempt in 0 until 4) {
                withFrameNanos { }
                if (runCatching { target.requestFocus() }.getOrElse { false }) break
            }
        }
        wasCategoryPinOpen = isOpen
    }

    val hasActiveFilter = !uiState.filterState.isDefault
    val hasActiveSearch = uiState.searchQuery.isNotBlank()
    val hasAnyFilterOrSearch = hasActiveFilter || hasActiveSearch
    val activeProfileName = remember(uiState.profileOptions, uiState.filterState.profileId) {
        uiState.profileOptions.firstOrNull { it.id == uiState.filterState.profileId }?.name
    }
    val activeCategoryName = remember(uiState.categories, uiState.selectedCategoryId) {
        uiState.categories.firstOrNull { it.id == uiState.selectedCategoryId }?.name ?: "All Channels"
    }
    val activeFilterChips = remember(uiState.filterState, activeProfileName, activeCategoryName, uiState.searchQuery) {
        buildList {
            if (uiState.filterState.profileId != null && !activeProfileName.isNullOrBlank()) {
                add(activeProfileName)
            }
            if (uiState.selectedCategoryId != LiveTvUiState.ALL_CATEGORY_ID) {
                add(activeCategoryName)
            }
            if (uiState.filterState.favoritesOnly) add("Favorites")
            if (uiState.filterState.hasLiveEpgOnly) add("Live EPG")
            if (uiState.filterState.sortOption != LiveTvSortOption.CHANNEL_NUMBER) {
                add(uiState.filterState.sortOption.label)
            }
            val cleanQuery = uiState.searchQuery.trim()
            if (cleanQuery.isNotEmpty()) add("\"$cleanQuery\"")
        }
    }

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
    val entryOnHeader = !hasSearchMatches && (uiState.searchQuery.isNotBlank() || entryCategoryId == null)
    val isInWindowOverlayOpen = isFilterDrawerOpen || isSearchOverlayOpen
    val isAnyOverlayOpen = isInWindowOverlayOpen ||
        categoryPinTarget != null ||
        channelQuickActionTarget != null ||
        assignEpgTarget != null

    LaunchedEffect(channelQuickActionTarget, assignEpgTarget, pendingRemovalFocus) {
        val quickOpen = channelQuickActionTarget != null
        val assignOpen = assignEpgTarget != null
        if ((wasChannelActionOpen || wasAssignEpgOpen) && !quickOpen && !assignOpen && pendingRemovalFocus == null) {
            delay(60L)
            withFrameNanos { }
            val candidates = listOfNotNull(
                lastChannelActionRequester,
                targetChannelRequester,
                activeCategoryRequester,
            )
            for (target in candidates) {
                if (runCatching { target.requestFocus() }.getOrElse { false }) break
            }
        }
        wasChannelActionOpen = quickOpen
        wasAssignEpgOpen = assignOpen
    }

    val latestChannels by rememberUpdatedState(uiState.channels)
    val latestFocusedRow by rememberUpdatedState(focusedChannelRow)
    val latestFocusedCategory by rememberUpdatedState(focusedCategoryItem)
    val latestTargetChannelRequester by rememberUpdatedState(targetChannelRequester)
    val pendingRemovedStillPresent = pendingRemovalFocus?.first?.let { removedId ->
        uiState.channels.any { it.channel.id == removedId }
    } ?: false

    LaunchedEffect(pendingRemovalFocus, isAnyOverlayOpen, pendingRemovedStillPresent) {
        val pending = pendingRemovalFocus ?: return@LaunchedEffect
        if (isAnyOverlayOpen || pendingRemovedStillPresent) return@LaunchedEffect
        val (_, survivingId, fallbackToCategory) = pending
        for (attempt in 0 until 6) {
            withFrameNanos { }
            val target = when {
                !fallbackToCategory && survivingId != null ->
                    channelRowRequesters[survivingId] ?: latestTargetChannelRequester ?: activeCategoryRequester
                else -> activeCategoryRequester
            }
            val requested = runCatching { target.requestFocus() }.getOrElse { false }
            val focusLanded = if (!fallbackToCategory && survivingId != null) {
                latestFocusedRow?.channel?.id == survivingId
            } else {
                latestFocusedCategory?.id == uiState.selectedCategoryId
            }
            if (requested && focusLanded) break
        }
        val landedAfterFrames = if (!fallbackToCategory && survivingId != null) {
            latestFocusedRow?.channel?.id == survivingId
        } else {
            latestFocusedCategory?.id == uiState.selectedCategoryId
        }
        if (!landedAfterFrames) {
            delay(60L)
            withFrameNanos { }
            val retryTarget = when {
                !fallbackToCategory && survivingId != null && latestChannels.any { it.channel.id == survivingId } ->
                    channelRowRequesters[survivingId] ?: latestTargetChannelRequester ?: activeCategoryRequester
                else -> activeCategoryRequester
            }
            runCatching { retryTarget.requestFocus() }
        }
        pendingRemovalFocus = null
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(NexTVBackground)
            .onPreviewKeyEvent { keyEvent ->
                if (!isAnyOverlayOpen &&
                    keyEvent.type == KeyEventType.KeyDown &&
                    keyEvent.key == Key.Menu
                ) {
                    val activeRow = focusedChannelRow
                    val focusedRealCat = focusedCategoryItem?.takeIf { it.id > 0L }
                    when {
                        activeRow != null -> {
                            lastChannelActionRequester = channelRowRequesters[activeRow.channel.id]
                            channelQuickActionTarget = ChannelQuickActionTarget(
                                channel = activeRow.channel,
                                playbackRequest = activeRow.playbackRequest,
                            )
                        }
                        focusedRealCat != null -> {
                            lastCategoryPinRequester = categoryRequesters[focusedRealCat.id]
                            categoryPinTarget = focusedRealCat
                        }
                        else -> {
                            drawerRestoreTarget = filterButtonRequester
                            isFilterDrawerOpen = true
                        }
                    }
                    true
                } else {
                    false
                }
            },
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .focusProperties { canFocus = !isInWindowOverlayOpen }
                .padding(horizontal = 20.dp, vertical = 2.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            ObsidianBrowseHeaderBar(
                title = "Live TV",
                activeFilterChips = activeFilterChips,
                hasActiveFilter = hasActiveFilter,
                hasActiveSearch = hasActiveSearch,
                filterFocusRequester = if (entryOnHeader) contentFocusRequester else filterButtonRequester,
                searchFocusRequester = searchButtonRequester,
                leftFocusRequester = railFocusRequester,
                downFocusRequester = if (uiState.channels.isEmpty()) {
                    clearFiltersRequester
                } else {
                    targetChannelRequester ?: activeCategoryRequester
                },
                onOpenFilter = {
                    drawerRestoreTarget = filterButtonRequester
                    isFilterDrawerOpen = true
                },
                onOpenSearch = { isSearchOverlayOpen = true },
                modifier = Modifier.padding(end = 88.dp),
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
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                ) {
                    itemsIndexed(
                        items = uiState.categories,
                        key = { _, category -> category.id },
                    ) { index, category ->
                        val requester = categoryRequesters.getOrPut(category.id) { FocusRequester() }
                        val isSelected = category.id == uiState.selectedCategoryId
                        val isEntryCategory = !hasSearchMatches && !entryOnHeader && category.id == entryCategoryId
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
                                        up = filterButtonRequester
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
                                    if (focusState.isFocused) {
                                        focusedCategoryItem = category
                                        if (!isSelected) {
                                            viewModel.selectCategory(category.id)
                                        }
                                    } else if (focusedCategoryItem?.id == category.id) {
                                        focusedCategoryItem = null
                                    }
                                }
                                .tvLongPressAndMenu(
                                    enabled = category.id > 0L,
                                    onTrigger = {
                                        lastCategoryPinRequester = requester
                                        categoryPinTarget = category
                                    },
                                ),
                            onClick = { viewModel.selectCategory(category.id) },
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                ) {
                    if (uiState.channels.isEmpty()) {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterVertically),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Text(
                                text = when {
                                    hasAnyFilterOrSearch -> "No matching channels"
                                    uiState.selectedCategoryId == LiveTvUiState.FAVORITES_CATEGORY_ID ->
                                        "No favorite channels yet"
                                    else -> "No channels in this category"
                                },
                                style = MaterialTheme.typography.titleMedium,
                                color = NexTVTextPrimary,
                            )
                            Text(
                                text = if (hasAnyFilterOrSearch) {
                                    "Try adjusting your search query, profile, or category filters."
                                } else {
                                    "Select the star icon on any channel row to pin it to Favorites."
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = NexTVTextSecondary,
                            )
                            if (hasAnyFilterOrSearch) {
                                CinematicPrimaryPillButton(
                                    label = "Clear Filters",
                                    icon = Icons.Rounded.RestartAlt,
                                    onClick = viewModel::resetFilters,
                                    height = 38.dp,
                                    modifier = Modifier
                                        .focusRequester(clearFiltersRequester)
                                        .focusProperties {
                                            left = activeCategoryRequester
                                            up = filterButtonRequester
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
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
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
                                                Modifier.focusProperties { up = filterButtonRequester }
                                            } else {
                                                Modifier
                                            },
                                        )
                                        .onFocusChanged { focusState ->
                                            if (focusState.isFocused) {
                                                lastFocusedChannelId = row.channel.id
                                                focusedChannelRow = row
                                            } else if (focusedChannelRow?.channel?.id == row.channel.id) {
                                                focusedChannelRow = null
                                            }
                                        }
                                        .tvLongPressAndMenu(
                                            enabled = true,
                                            onTrigger = {
                                                lastChannelActionRequester = rowRequester
                                                channelQuickActionTarget = ChannelQuickActionTarget(
                                                    channel = row.channel,
                                                    playbackRequest = row.playbackRequest,
                                                )
                                            },
                                        ),
                                    onPlay = { onLaunchPlayback(row.playbackRequest) },
                                    onToggleFavorite = {
                                        viewModel.toggleFavorite(
                                            channelId = row.channel.id,
                                            isCurrentlyFavorite = row.channel.isFavorite,
                                        )
                                    },
                                    onQuickActions = {
                                        lastChannelActionRequester = rowRequester
                                        channelQuickActionTarget = ChannelQuickActionTarget(
                                            channel = row.channel,
                                            playbackRequest = row.playbackRequest,
                                        )
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }

        val profileOptions = remember(uiState.profileOptions) {
            uiState.profileOptions.map { option ->
                MinimalFilterMenuOption(value = option.id, label = option.name)
            }
        }
        val categoriesForProfile = remember(uiState.filterState.profileId, uiState.categories) {
            viewModel.getCategoriesForProfile(uiState.filterState.profileId)
        }
        val categoryOptions = remember(categoriesForProfile) {
            categoriesForProfile.map { cat ->
                MinimalFilterMenuOption(
                    value = cat.id,
                    label = cat.name,
                    subtitle = "${cat.channelCount} channels",
                )
            }
        }
        val sortOptions = remember {
            LiveTvSortOption.entries.map { sort ->
                MinimalFilterMenuOption(value = sort, label = sort.label)
            }
        }

        ObsidianFilterDrawer(
            isOpen = isFilterDrawerOpen,
            subtitle = "Live TV",
            onDismiss = { isFilterDrawerOpen = false },
        ) { firstItemRequester ->
            item(key = "live_filter_profile") {
                SettingsHairlineSelectRow(
                    title = "Profile",
                    valueLabel = activeProfileName ?: "All",
                    options = profileOptions,
                    selectedValue = uiState.filterState.profileId,
                    onSelect = { profileId ->
                        viewModel.applyFilter(
                            uiState.filterState.copy(
                                profileId = profileId,
                                categoryId = LiveTvUiState.ALL_CATEGORY_ID,
                            ),
                        )
                    },
                    focusRequester = firstItemRequester,
                    leftFocusRequester = FocusRequester.Cancel,
                )
            }
            item(key = "live_filter_category") {
                SettingsHairlineSelectRow(
                    title = "Category",
                    valueLabel = activeCategoryName,
                    options = categoryOptions,
                    selectedValue = uiState.selectedCategoryId,
                    onSelect = { categoryId ->
                        viewModel.applyFilter(uiState.filterState.copy(categoryId = categoryId))
                    },
                    leftFocusRequester = FocusRequester.Cancel,
                )
            }
            val selectedRealCategory = uiState.categories.firstOrNull {
                it.id == uiState.selectedCategoryId && it.id > 0L
            }
            if (selectedRealCategory != null) {
                item(key = "live_filter_pin_category") {
                    SettingsHairlineActionRow(
                        title = if (selectedRealCategory.isPinned) {
                            "Unpin \"${selectedRealCategory.name}\""
                        } else {
                            "Pin \"${selectedRealCategory.name}\""
                        },
                        statusText = if (selectedRealCategory.isPinned) "Pinned" else null,
                        showChevron = false,
                        leftFocusRequester = FocusRequester.Cancel,
                        onClick = {
                            viewModel.togglePinCategory(selectedRealCategory.name)
                        },
                    )
                }
            }
            item(key = "live_filter_favorites") {
                SettingsHairlineToggleRow(
                    title = "Favorites Only",
                    checked = uiState.filterState.favoritesOnly,
                    onCheckedChange = { checked ->
                        viewModel.applyFilter(uiState.filterState.copy(favoritesOnly = checked))
                    },
                    leftFocusRequester = FocusRequester.Cancel,
                )
            }
            item(key = "live_filter_epg") {
                SettingsHairlineToggleRow(
                    title = "With Live EPG Only",
                    checked = uiState.filterState.hasLiveEpgOnly,
                    onCheckedChange = { checked ->
                        viewModel.applyFilter(uiState.filterState.copy(hasLiveEpgOnly = checked))
                    },
                    leftFocusRequester = FocusRequester.Cancel,
                )
            }
            item(key = "live_filter_sort") {
                SettingsHairlineSelectRow(
                    title = "Sort",
                    valueLabel = uiState.filterState.sortOption.label,
                    options = sortOptions,
                    selectedValue = uiState.filterState.sortOption,
                    onSelect = { sortOption ->
                        viewModel.applyFilter(uiState.filterState.copy(sortOption = sortOption))
                    },
                    leftFocusRequester = FocusRequester.Cancel,
                    showBottomDivider = hasAnyFilterOrSearch,
                )
            }
            if (hasAnyFilterOrSearch) {
                item(key = "live_filter_reset") {
                    SettingsHairlineActionRow(
                        title = "Reset All Filters",
                        showChevron = false,
                        leftFocusRequester = FocusRequester.Cancel,
                        showBottomDivider = false,
                        onClick = {
                            viewModel.resetFilters()
                            isFilterDrawerOpen = false
                        },
                    )
                }
            }
        }

        ObsidianInlineSearchOverlay(
            isOpen = isSearchOverlayOpen,
            query = uiState.searchQuery,
            placeholder = "Search channels, #, or airing shows...",
            onQueryChange = viewModel::updateSearchQuery,
            onClear = viewModel::clearSearchQuery,
            onDismiss = { isSearchOverlayOpen = false },
        )

        categoryPinTarget?.let { target ->
            ObsidianActionSheetDialog(
                title = target.name,
                subtitle = "${target.channelCount} channels",
                options = listOf(
                    ObsidianActionSheetOption(
                        label = if (target.isPinned) "Unpin Category" else "Pin Category",
                        subtitle = if (target.isPinned) {
                            "Return this category to alphabetical order"
                        } else {
                            "Keep this category directly below Favorites"
                        },
                        onClick = { viewModel.togglePinCategory(target.name) },
                    ),
                ),
                onDismiss = { categoryPinTarget = null },
            )
        }

        channelQuickActionTarget?.let { target ->
            ChannelQuickActionsSheet(
                target = target,
                onPlay = { onLaunchPlayback(target.playbackRequest) },
                onToggleFavorite = {
                    viewModel.toggleFavorite(
                        channelId = target.channel.id,
                        isCurrentlyFavorite = target.channel.isFavorite,
                    )
                },
                onAssignEpg = {
                    val ch = target.channel
                    assignEpgTarget = ch
                    coroutineScope.launch {
                        assignEpgEntries = viewModel.loadAssignableEpgChannels(ch.effectiveName)
                    }
                },
                onRemoveFromPlaylist = {
                    val ch = target.channel
                    val currentList = uiState.channels
                    val idx = currentList.indexOfFirst { it.channel.id == ch.id }
                    val survivingId = if (idx >= 0) {
                        currentList.getOrNull(idx + 1)?.channel?.id
                            ?: currentList.getOrNull(idx - 1)?.channel?.id
                    } else {
                        null
                    }
                    lastFocusedChannelId = survivingId
                    pendingRemovalFocus = Triple(ch.id, survivingId, survivingId == null)
                    focusedChannelRow = null
                    viewModel.hideChannel(ch.id)
                    toastMessage = "Removed \"${ch.effectiveName}\""
                },
                onDismiss = { channelQuickActionTarget = null },
            )
        }

        assignEpgTarget?.let { targetChannel ->
            AssignEpgGuideDialog(
                channel = targetChannel,
                entries = assignEpgEntries,
                onAssign = { xmltvId ->
                    viewModel.assignCustomEpgChannelId(targetChannel.id, xmltvId)
                    toastMessage = "Assigned EPG \"$xmltvId\""
                },
                onClearOverride = {
                    viewModel.assignCustomEpgChannelId(targetChannel.id, null)
                    toastMessage = "Cleared manual EPG override"
                },
                onDismiss = {
                    assignEpgTarget = null
                    assignEpgEntries = emptyList()
                },
            )
        }

        ObsidianCenterToast(
            message = toastMessage,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 14.dp),
        )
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
    var isFocused by remember { mutableStateOf(false) }

    Surface(
        onClick = onClick,
        modifier = modifier
            .appleTvFocusBloom(
                isFocused = isFocused,
                cornerRadius = 10.dp,
                focusedScale = 1.02f,
                maxAlpha = 0.20f,
                spread = 7.dp,
            )
            .onFocusChanged { isFocused = it.isFocused },
        shape = ClickableSurfaceDefaults.shape(shape = shape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (isSelected) NexTVSurface else Color.Transparent,
            contentColor = if (isSelected) NexTVTextPrimary else NexTVTextSecondary,
            focusedContainerColor = NexTVSurfaceElevated,
            focusedContentColor = NexTVTextPrimary,
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.0f),
        border = ClickableSurfaceDefaults.border(
            border = Border(
                border = if (isSelected) {
                    BorderStroke(
                        CinematicGlass.TopLitGlassStrokeWidth,
                        CinematicGlass.TopLitGlassBorderBrush,
                    )
                } else {
                    BorderStroke(0.dp, Color.Transparent)
                },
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
                .fillMaxSize()
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (category.isPinned) {
                Icon(
                    imageVector = Icons.Rounded.PushPin,
                    contentDescription = "Pinned category",
                    tint = NexTVAmber,
                    modifier = Modifier.size(13.dp),
                )
            }
            Text(
                text = category.name,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = category.channelCount.toString(),
                style = MaterialTheme.typography.labelSmall,
                color = if (isSelected) NexTVAmber else CinematicGlass.MutedMeta,
                modifier = Modifier.padding(start = 2.dp),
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
    onQuickActions: () -> Unit = {},
) {
    val rowShape = RoundedCornerShape(10.dp)
    var isRowFocused by remember { mutableStateOf(false) }
    var isFavFocused by remember { mutableStateOf(false) }

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Surface(
            onClick = onPlay,
            modifier = rowModifier
                .weight(1f)
                .appleTvFocusBloom(
                    isFocused = isRowFocused,
                    cornerRadius = 10.dp,
                    focusedScale = 1.015f,
                    maxAlpha = 0.20f,
                    spread = 7.dp,
                )
                .height(68.dp)
                .focusProperties { left = categoryFocusRequester }
                .onFocusChanged { isRowFocused = it.isFocused },
            shape = ClickableSurfaceDefaults.shape(shape = rowShape),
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
                    shape = rowShape,
                ),
                focusedBorder = Border(
                    border = BorderStroke(CinematicGlass.FocusRimWidth, Color.White),
                    shape = rowShape,
                ),
            ),
            glow = ClickableSurfaceDefaults.glow(focusedGlow = Glow.None),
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
                        fontWeight = FontWeight.Medium,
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
                            color = CinematicGlass.MutedMeta,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        if (!row.currentProgramTimeRange.isNullOrBlank()) {
                            Text(
                                text = row.currentProgramTimeRange,
                                style = MaterialTheme.typography.labelSmall,
                                color = CinematicGlass.MutedMeta,
                                modifier = Modifier.padding(start = 8.dp),
                            )
                        }
                    }

                    if (row.hasGuideData && row.progressFraction > 0f) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(2.5.dp)
                                .clip(RoundedCornerShape(2.dp))
                                .background(Color(0x1FFFFFFF)),
                        ) {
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
            modifier = Modifier
                .size(width = 52.dp, height = 68.dp)
                .appleTvFocusBloom(
                    isFocused = isFavFocused,
                    cornerRadius = 10.dp,
                    focusedScale = 1.03f,
                    maxAlpha = 0.22f,
                    spread = 7.dp,
                )
                .onFocusChanged { isFavFocused = it.isFocused }
                .tvLongPressAndMenu(enabled = true, onTrigger = onQuickActions),
            shape = ClickableSurfaceDefaults.shape(shape = favShape),
            colors = ClickableSurfaceDefaults.colors(
                containerColor = Color(0xFF101216),
                contentColor = if (row.channel.isFavorite) NexTVAmber else NexTVTextSecondary,
                focusedContainerColor = Color(0xFF1B1E24),
                focusedContentColor = NexTVAmber,
            ),
            scale = ClickableSurfaceDefaults.scale(focusedScale = 1.0f),
            border = ClickableSurfaceDefaults.border(
                border = Border(
                    border = BorderStroke(
                        CinematicGlass.TopLitGlassStrokeWidth,
                        CinematicGlass.TopLitGlassBorderBrush,
                    ),
                    shape = favShape,
                ),
                focusedBorder = Border(
                    border = BorderStroke(CinematicGlass.FocusRimWidth, Color.White),
                    shape = favShape,
                ),
            ),
            glow = ClickableSurfaceDefaults.glow(focusedGlow = Glow.None),
        ) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = if (row.channel.isFavorite) Icons.Rounded.Star else Icons.Rounded.StarOutline,
                    contentDescription = if (row.channel.isFavorite) "Remove favorite" else "Add favorite",
                    modifier = Modifier.size(20.dp),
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
    val cardShape = CinematicGlass.DialogShape
    var isFocused by remember { mutableStateOf(false) }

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
                .appleTvFocusBloom(
                    isFocused = isFocused,
                    cornerRadius = 14.dp,
                    focusedScale = 1.02f,
                    maxAlpha = 0.22f,
                    spread = 10.dp,
                )
                .focusRequester(contentFocusRequester)
                .focusProperties { left = railFocusRequester }
                .onFocusChanged { isFocused = it.isFocused },
            shape = ClickableSurfaceDefaults.shape(shape = cardShape),
            scale = ClickableSurfaceDefaults.scale(focusedScale = 1.0f),
            colors = ClickableSurfaceDefaults.colors(
                containerColor = NexTVSurface,
                contentColor = NexTVTextPrimary,
                focusedContainerColor = NexTVSurfaceElevated,
                focusedContentColor = NexTVTextPrimary,
            ),
            border = ClickableSurfaceDefaults.border(
                border = Border(
                    border = BorderStroke(
                        CinematicGlass.TopLitGlassStrokeWidth,
                        CinematicGlass.TopLitGlassBorderBrush,
                    ),
                    shape = cardShape,
                ),
                focusedBorder = Border(
                    border = BorderStroke(CinematicGlass.FocusRimWidth, Color.White),
                    shape = cardShape,
                ),
            ),
            glow = ClickableSurfaceDefaults.glow(focusedGlow = Glow.None),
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
