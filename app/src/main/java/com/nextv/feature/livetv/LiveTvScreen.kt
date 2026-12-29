package com.nextv.feature.livetv

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddCircleOutline
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.LiveTv
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarOutline
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.util.UnstableApi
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
import com.nextv.ui.components.LocalIsRailFocused
import com.nextv.ui.components.LocalIsTabActive
import com.nextv.ui.components.LocalPlaybackReturnTick
import com.nextv.ui.components.LocalTopStatusBarEndClearance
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
import com.nextv.ui.components.TopStatusBarLayout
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

@androidx.annotation.OptIn(UnstableApi::class)
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun LiveTvScreen(
    contentFocusRequester: FocusRequester,
    railFocusRequester: FocusRequester,
    onOpenSettings: () -> Unit,
    onOpenEpgGrid: () -> Unit = {},
    onLaunchPlayback: (PlaybackRequest) -> Unit,
    viewModel: LiveTvViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val livePiPState by viewModel.livePiPState.collectAsStateWithLifecycle()
    val livePiPPlayer by viewModel.livePiPPlayer.collectAsStateWithLifecycle()
    val statusBarEndClearance = LocalTopStatusBarEndClearance.current
    val headerEndPadding = TopStatusBarLayout.headerEndPaddingDp(
        clearanceDp = statusBarEndClearance,
        parentEndPaddingDp = 20.dp,
    )
    val launchLiveFullscreen: (com.nextv.player.PlaybackRequest.LiveChannel) -> Unit = { request ->
        val prepared = viewModel.prepareFullscreenExpansion(request)
        onLaunchPlayback(prepared)
    }

    val isPipVisible = livePiPState.isEpgPipActive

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
    var isCategoriesOverlayOpen by remember { mutableStateOf(LiveTvCategoriesPolicy.DEFAULT_CATEGORIES_OPEN) }
    var wasCategoriesOverlayOpen by remember { mutableStateOf(false) }
    var pendingCategorySelectionId by remember { mutableStateOf<Long?>(null) }
    var isFilterDrawerOpen by remember { mutableStateOf(false) }
    var wasFilterDrawerOpen by remember { mutableStateOf(false) }
    var isSearchOverlayOpen by remember { mutableStateOf(false) }
    var wasSearchOverlayOpen by remember { mutableStateOf(false) }
    var drawerRestoreTarget by remember { mutableStateOf<FocusRequester?>(null) }
    var categoryPinTarget by remember { mutableStateOf<LiveTvCategoryItem?>(null) }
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

    val categoriesButtonRequester = remember { FocusRequester() }
    val gridButtonRequester = remember { FocusRequester() }
    val filterButtonRequester = remember { FocusRequester() }
    val searchButtonRequester = remember { FocusRequester() }
    val clearFiltersRequester = remember { FocusRequester() }
    val pipPreviewRequester = remember { FocusRequester() }
    val alphaRailEntryRequester = remember { FocusRequester() }
    val alphaRailTopJumpRequester = remember { FocusRequester() }
    var pendingAlphaJumpChannelId by remember { mutableStateOf<Long?>(null) }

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
    val categoriesPillLabel = remember(uiState.selectedCategoryId, activeCategoryName) {
        LiveTvCategoriesPolicy.formatCategoriesPillLabel(
            selectedCategoryId = uiState.selectedCategoryId,
            selectedCategoryName = activeCategoryName,
        )
    }
    val activeFilterChips = remember(uiState.filterState, activeProfileName, uiState.searchQuery) {
        buildList {
            if (uiState.filterState.profileId != null && !activeProfileName.isNullOrBlank()) {
                add(activeProfileName)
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

    val initialCategoryPos = remember { uiState.categoryPositions[uiState.selectedCategoryId] }
    val channelListState = rememberLazyListState(
        initialFirstVisibleItemIndex = initialCategoryPos?.firstVisibleItemIndex ?: 0,
        initialFirstVisibleItemScrollOffset = initialCategoryPos?.firstVisibleItemScrollOffset ?: 0,
    )
    val channelNames = remember(uiState.channels) { uiState.channels.map { it.channel.effectiveName } }
    val alphaIndex = remember(channelNames) { ChannelAlphaIndexer.buildIndex(channelNames) }
    val hasAlphaRail = alphaIndex.enabledBuckets.isNotEmpty()
    val activeAlphaBucket by remember(channelListState, channelNames) {
        derivedStateOf {
            ChannelAlphaIndexer.activeBucketForIndex(
                channelNames = channelNames,
                index = channelListState.firstVisibleItemIndex,
            )
        }
    }
    val showTopJumpHint by remember(channelListState) {
        derivedStateOf { channelListState.firstVisibleItemIndex >= 4 }
    }
    val channelRowRequesters = remember(uiState.selectedCategoryId, uiState.filterState, uiState.searchQuery) {
        mutableMapOf<Long, FocusRequester>()
    }
    var lastFocusedChannelId by remember(uiState.selectedCategoryId) {
        mutableStateOf(
            uiState.categoryPositions[uiState.selectedCategoryId]?.lastFocusedChannelId
                ?: uiState.lastFocusedChannelId,
        )
    }
    val lifecycleOwner = LocalLifecycleOwner.current
    val playbackReturnTick = LocalPlaybackReturnTick.current
    val isRailFocused = LocalIsRailFocused.current
    val isTabActive = LocalIsTabActive.current
    var returnRestoreTrigger by remember { mutableIntStateOf(0) }
    var lastRestoredCategoryId by remember { mutableStateOf(uiState.selectedCategoryId) }
    var wasTabActive by remember { mutableStateOf(isTabActive) }
    LaunchedEffect(isTabActive) {
        if (!wasTabActive && isTabActive) {
            returnRestoreTrigger++
        }
        wasTabActive = isTabActive
    }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                returnRestoreTrigger++
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(pendingAlphaJumpChannelId, uiState.channels) {
        val targetId = pendingAlphaJumpChannelId ?: return@LaunchedEffect
        val targetIdx = uiState.channels.indexOfFirst { it.channel.id == targetId }
        if (targetIdx < 0) {
            pendingAlphaJumpChannelId = null
            return@LaunchedEffect
        }
        val req = channelRowRequesters.getOrPut(targetId) { FocusRequester() }
        runCatching { channelListState.scrollToItem(targetIdx) }
        for (attempt in 0 until 6) {
            withFrameNanos { }
            if (runCatching { req.requestFocus() }.getOrElse { false }) break
        }
        pendingAlphaJumpChannelId = null
    }
    val preferredChannelId = remember(
        uiState.channels,
        isPipVisible,
        livePiPState.channelId,
        uiState.selectedCategoryId,
        uiState.categoryPositions,
        uiState.lastFocusedChannelId,
        lastFocusedChannelId,
    ) {
        LiveTvReturnFocusPolicy.resolveChannelId(
            visibleChannels = uiState.channels,
            activePipChannelId = if (isPipVisible) livePiPState.channelId else null,
            categoryLastChannelId = lastFocusedChannelId
                ?: uiState.categoryPositions[uiState.selectedCategoryId]?.lastFocusedChannelId,
            globalLastChannelId = uiState.lastFocusedChannelId,
        )
    }
    val targetChannelId by remember(channelListState, uiState.channels, preferredChannelId) {
        derivedStateOf {
            val visibleKeys = channelListState.layoutInfo.visibleItemsInfo.mapNotNull { it.key as? Long }
            when {
                preferredChannelId != null &&
                    uiState.channels.any { it.channel.id == preferredChannelId } &&
                    (visibleKeys.isEmpty() || preferredChannelId in visibleKeys) -> preferredChannelId
                visibleKeys.isNotEmpty() -> visibleKeys.first()
                else -> uiState.channels.firstOrNull()?.channel?.id
            }
        }
    }
    val targetChannelRequester = targetChannelId?.let { id ->
        channelRowRequesters.getOrPut(id) { FocusRequester() }
    }

    val hasChannelEntry = uiState.channels.isNotEmpty() && targetChannelId != null
    val entryOnHeader = !hasChannelEntry
    val isInWindowOverlayOpen = isCategoriesOverlayOpen || isFilterDrawerOpen || isSearchOverlayOpen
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
                categoriesButtonRequester,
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
    val latestTargetChannelRequester by rememberUpdatedState(targetChannelRequester)
    val latestIsRailFocused by rememberUpdatedState(isRailFocused)

    LaunchedEffect(
        isCategoriesOverlayOpen,
        pendingCategorySelectionId,
        uiState.selectedCategoryId,
        uiState.channels,
        isTabActive,
    ) {
        if (wasCategoriesOverlayOpen && !isCategoriesOverlayOpen && isTabActive) {
            val pendingCat = pendingCategorySelectionId
            if (pendingCat != null && uiState.selectedCategoryId != pendingCat) {
                return@LaunchedEffect
            }
            pendingCategorySelectionId = null
            wasCategoriesOverlayOpen = false
            val savedPos = uiState.categoryPositions[uiState.selectedCategoryId]
            val targetId = LiveTvReturnFocusPolicy.resolveChannelId(
                visibleChannels = uiState.channels,
                activePipChannelId = if (isPipVisible) livePiPState.channelId else null,
                categoryLastChannelId = savedPos?.lastFocusedChannelId,
                globalLastChannelId = uiState.lastFocusedChannelId,
            )
            if (uiState.channels.isNotEmpty() && targetId != null) {
                val targetIdx = uiState.channels.indexOfFirst { it.channel.id == targetId }.coerceAtLeast(0)
                if (savedPos != null) {
                    runCatching {
                        channelListState.scrollToItem(
                            savedPos.firstVisibleItemIndex.coerceIn(0, uiState.channels.lastIndex),
                            savedPos.firstVisibleItemScrollOffset,
                        )
                    }
                } else {
                    runCatching { channelListState.scrollToItem(targetIdx) }
                }
                val req = channelRowRequesters.getOrPut(targetId) { FocusRequester() }
                for (attempt in 0 until 6) {
                    withFrameNanos { }
                    if (isCategoriesOverlayOpen || latestIsRailFocused) return@LaunchedEffect
                    val focused = runCatching { req.requestFocus() }.getOrElse { false }
                    if (focused && latestFocusedRow?.channel?.id == targetId) break
                }
            } else {
                for (attempt in 0 until 4) {
                    withFrameNanos { }
                    if (runCatching { categoriesButtonRequester.requestFocus() }.getOrElse { false }) break
                }
            }
        } else if (isCategoriesOverlayOpen) {
            wasCategoriesOverlayOpen = true
        }
    }

    LaunchedEffect(uiState.selectedCategoryId, uiState.channels.isNotEmpty()) {
        if (lastRestoredCategoryId != uiState.selectedCategoryId && uiState.channels.isNotEmpty()) {
            lastRestoredCategoryId = uiState.selectedCategoryId
            val savedPos = uiState.categoryPositions[uiState.selectedCategoryId]
            if (savedPos != null) {
                val safeIndex = savedPos.firstVisibleItemIndex.coerceIn(0, uiState.channels.lastIndex)
                runCatching {
                    channelListState.scrollToItem(safeIndex, savedPos.firstVisibleItemScrollOffset)
                }
            } else if (preferredChannelId != null) {
                val idx = uiState.channels.indexOfFirst { it.channel.id == preferredChannelId }
                if (idx >= 0) {
                    runCatching { channelListState.scrollToItem(idx) }
                }
            } else {
                runCatching { channelListState.scrollToItem(0) }
            }
        }
    }

    LaunchedEffect(playbackReturnTick, returnRestoreTrigger, uiState.channels.isNotEmpty(), isTabActive) {
        if (!isTabActive || isAnyOverlayOpen || latestIsRailFocused || uiState.channels.isEmpty()) return@LaunchedEffect
        val targetId = preferredChannelId ?: return@LaunchedEffect
        val targetIdx = uiState.channels.indexOfFirst { it.channel.id == targetId }
        if (targetIdx < 0) return@LaunchedEffect
        val isVisible = channelListState.layoutInfo.visibleItemsInfo.any { it.key == targetId }
        if (!isVisible) {
            val savedPos = uiState.categoryPositions[uiState.selectedCategoryId]
            if (savedPos != null && savedPos.lastFocusedChannelId == targetId) {
                runCatching {
                    channelListState.scrollToItem(
                        savedPos.firstVisibleItemIndex.coerceIn(0, uiState.channels.lastIndex),
                        savedPos.firstVisibleItemScrollOffset,
                    )
                }
            } else {
                runCatching { channelListState.scrollToItem(targetIdx) }
            }
        }
        val req = channelRowRequesters.getOrPut(targetId) { FocusRequester() }
        for (attempt in 0 until 6) {
            withFrameNanos { }
            if (latestIsRailFocused || isAnyOverlayOpen) return@LaunchedEffect
            val focused = runCatching { req.requestFocus() }.getOrElse { false }
            if (focused && latestFocusedRow?.channel?.id == targetId) break
        }
    }
    val pendingRemovedStillPresent = pendingRemovalFocus?.first?.let { removedId ->
        uiState.channels.any { it.channel.id == removedId }
    } ?: false

    LaunchedEffect(pendingRemovalFocus, isAnyOverlayOpen, pendingRemovedStillPresent) {
        val pending = pendingRemovalFocus ?: return@LaunchedEffect
        if (isAnyOverlayOpen || pendingRemovedStillPresent) return@LaunchedEffect
        val (_, survivingId, fallbackToHeader) = pending
        for (attempt in 0 until 6) {
            withFrameNanos { }
            val target = when {
                !fallbackToHeader && survivingId != null ->
                    channelRowRequesters[survivingId] ?: latestTargetChannelRequester ?: categoriesButtonRequester
                else -> categoriesButtonRequester
            }
            val requested = runCatching { target.requestFocus() }.getOrElse { false }
            val focusLanded = if (!fallbackToHeader && survivingId != null) {
                latestFocusedRow?.channel?.id == survivingId
            } else {
                requested
            }
            if (requested && focusLanded) break
        }
        val landedAfterFrames = if (!fallbackToHeader && survivingId != null) {
            latestFocusedRow?.channel?.id == survivingId
        } else {
            true
        }
        if (!landedAfterFrames) {
            delay(60L)
            withFrameNanos { }
            val retryTarget = when {
                !fallbackToHeader && survivingId != null && latestChannels.any { it.channel.id == survivingId } ->
                    channelRowRequesters[survivingId] ?: latestTargetChannelRequester ?: categoriesButtonRequester
                else -> categoriesButtonRequester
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
                if (!isAnyOverlayOpen && keyEvent.type == KeyEventType.KeyDown) {
                    when (keyEvent.key) {
                        Key.Search -> {
                            isSearchOverlayOpen = true
                            true
                        }
                        Key.Menu -> {
                            val activeRow = focusedChannelRow
                            when {
                                activeRow != null -> {
                                    lastChannelActionRequester = channelRowRequesters[activeRow.channel.id]
                                    channelQuickActionTarget = ChannelQuickActionTarget(
                                        channel = activeRow.channel,
                                        playbackRequest = activeRow.playbackRequest,
                                    )
                                }
                                else -> {
                                    drawerRestoreTarget = filterButtonRequester
                                    isFilterDrawerOpen = true
                                }
                            }
                            true
                        }
                        else -> false
                    }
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
                categoriesFocusRequester = categoriesButtonRequester,
                extraCategoriesFocusRequester = if (entryOnHeader) contentFocusRequester else null,
                categoriesLabel = categoriesPillLabel,
                hasActiveCategory = uiState.selectedCategoryId != LiveTvUiState.ALL_CATEGORY_ID,
                filterFocusRequester = filterButtonRequester,
                searchFocusRequester = searchButtonRequester,
                leftFocusRequester = railFocusRequester,
                gridFocusRequester = gridButtonRequester,
                rightFocusRequester = if (hasAlphaRail) alphaRailTopJumpRequester else null,
                downFocusRequester = when {
                    isPipVisible -> pipPreviewRequester
                    uiState.channels.isEmpty() -> clearFiltersRequester
                    else -> targetChannelRequester
                },
                onOpenCategories = {
                    pendingCategorySelectionId = null
                    isCategoriesOverlayOpen = true
                },
                onOpenGrid = {
                    viewModel.rememberCategoryScroll(
                        categoryId = uiState.selectedCategoryId,
                        firstVisibleItemIndex = channelListState.firstVisibleItemIndex,
                        firstVisibleItemScrollOffset = channelListState.firstVisibleItemScrollOffset,
                    )
                    onOpenEpgGrid()
                },
                onOpenFilter = {
                    drawerRestoreTarget = filterButtonRequester
                    isFilterDrawerOpen = true
                },
                onOpenSearch = { isSearchOverlayOpen = true },
                modifier = Modifier.padding(end = headerEndPadding),
            )

            if (isPipVisible) {
                val activePipDisplayNumber = remember(uiState.channels, livePiPState.channelId) {
                    uiState.channels.firstOrNull { it.channel.id == livePiPState.channelId }?.displayNumber
                }
                LiveMiniPipStrip(
                    pipState = livePiPState,
                    player = livePiPPlayer,
                    previewRequester = pipPreviewRequester,
                    leftRequester = railFocusRequester,
                    upRequester = categoriesButtonRequester,
                    downRequester = targetChannelRequester ?: clearFiltersRequester,
                    channelNumber = activePipDisplayNumber,
                    onExpandFullscreen = {
                        livePiPState.activeRequest?.let(launchLiveFullscreen)
                    },
                )
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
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
                                        left = railFocusRequester
                                        up = categoriesButtonRequester
                                    },
                            )
                        }
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxSize(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight(),
                        ) {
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
                                    val isEntryChannelRow = hasChannelEntry && row.channel.id == targetChannelId
                                    val isPlayingInPip = isPipVisible && livePiPState.channelId == row.channel.id
                                    ChannelBrowserRow(
                                        row = row,
                                        isPlayingInPip = isPlayingInPip,
                                        leftFocusRequester = railFocusRequester,
                                        alphaRailFocusRequester = if (hasAlphaRail) alphaRailEntryRequester else null,
                                        rowModifier = Modifier
                                            .focusRequester(rowRequester)
                                            .then(
                                                if (isEntryChannelRow) {
                                                    Modifier.focusRequester(contentFocusRequester)
                                                } else {
                                                    Modifier
                                                },
                                            )
                                            .then(
                                                if (index == 0) {
                                                    Modifier.focusProperties {
                                                        up = if (isPipVisible) pipPreviewRequester else categoriesButtonRequester
                                                    }
                                                } else {
                                                    Modifier
                                                },
                                            )
                                            .onFocusChanged { focusState ->
                                                if (focusState.isFocused) {
                                                    lastFocusedChannelId = row.channel.id
                                                    focusedChannelRow = row
                                                    viewModel.rememberFocusedChannel(
                                                        categoryId = uiState.selectedCategoryId,
                                                        channelId = row.channel.id,
                                                        firstVisibleItemIndex = channelListState.firstVisibleItemIndex,
                                                        firstVisibleItemScrollOffset = channelListState.firstVisibleItemScrollOffset,
                                                    )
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
                                        onPlay = {
                                            lastFocusedChannelId = row.channel.id
                                            viewModel.rememberFocusedChannel(
                                                categoryId = uiState.selectedCategoryId,
                                                channelId = row.channel.id,
                                                firstVisibleItemIndex = channelListState.firstVisibleItemIndex,
                                                firstVisibleItemScrollOffset = channelListState.firstVisibleItemScrollOffset,
                                            )
                                            val targetReq = if (isPlayingInPip) {
                                                livePiPState.activeRequest ?: row.playbackRequest
                                            } else {
                                                row.playbackRequest
                                            }
                                            launchLiveFullscreen(targetReq)
                                        },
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

                            if (showTopJumpHint) {
                                Row(
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .padding(top = 6.dp, end = 12.dp)
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(Color(0xE0101216))
                                        .border(0.75.dp, Color(0x28FFFFFF), RoundedCornerShape(999.dp))
                                        .padding(horizontal = 9.dp, vertical = 3.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.KeyboardArrowUp,
                                        contentDescription = null,
                                        tint = NexTVAmber,
                                        modifier = Modifier.size(13.dp),
                                    )
                                    Text(
                                        text = "Right → Filter & A–Z",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Color(0xFFD5DAE2),
                                        maxLines = 1,
                                    )
                                }
                            }
                        }

                        if (hasAlphaRail) {
                            ChannelFastJumpRail(
                                alphaIndex = alphaIndex,
                                activeBucket = activeAlphaBucket,
                                entryRequester = alphaRailEntryRequester,
                                topJumpRequester = alphaRailTopJumpRequester,
                                upFocusRequester = if (isPipVisible) pipPreviewRequester else searchButtonRequester,
                                onJumpToTopAndFilter = {
                                    coroutineScope.launch {
                                        runCatching { channelListState.animateScrollToItem(0) }
                                        withFrameNanos { }
                                        runCatching { categoriesButtonRequester.requestFocus() }
                                    }
                                },
                                onJumpToBucket = { bucketIndex ->
                                    uiState.channels.getOrNull(bucketIndex)?.channel?.id?.let { id ->
                                        pendingAlphaJumpChannelId = id
                                    }
                                },
                                onExitToChannelList = { bucketFirstIndex ->
                                    val fallbackId = bucketFirstIndex
                                        ?.let { uiState.channels.getOrNull(it)?.channel?.id }
                                        ?: targetChannelId
                                        ?: uiState.channels.firstOrNull()?.channel?.id
                                    if (fallbackId != null) {
                                        pendingAlphaJumpChannelId = fallbackId
                                    } else {
                                        runCatching { categoriesButtonRequester.requestFocus() }
                                    }
                                },
                            )
                        }
                    }
                }
            }
        }

        if (isCategoriesOverlayOpen) {
            LiveTvCategoriesOverlayDialog(
                categories = uiState.categories,
                selectedCategoryId = uiState.selectedCategoryId,
                onSelectCategory = { category ->
                    viewModel.rememberCategoryScroll(
                        categoryId = uiState.selectedCategoryId,
                        firstVisibleItemIndex = channelListState.firstVisibleItemIndex,
                        firstVisibleItemScrollOffset = channelListState.firstVisibleItemScrollOffset,
                    )
                    if (category.id != uiState.selectedCategoryId) {
                        pendingCategorySelectionId = category.id
                        viewModel.selectCategory(category.id)
                    } else {
                        pendingCategorySelectionId = null
                    }
                    isCategoriesOverlayOpen = false
                },
                onRequestPinCategory = { category, requester ->
                    lastCategoryPinRequester = requester
                    categoryPinTarget = category
                },
                onDismiss = {
                    pendingCategorySelectionId = null
                    isCategoriesOverlayOpen = false
                },
            )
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
                onPlay = { launchLiveFullscreen(target.playbackRequest) },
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
                    viewModel.hideChannel(ch.id, preferredNextChannelId = survivingId)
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
private fun LiveTvCategoriesOverlayDialog(
    categories: List<LiveTvCategoryItem>,
    selectedCategoryId: Long,
    onSelectCategory: (LiveTvCategoryItem) -> Unit,
    onRequestPinCategory: (LiveTvCategoryItem, FocusRequester) -> Unit,
    onDismiss: () -> Unit,
) {
    val listState = rememberLazyListState()
    val rowRequesters = remember { mutableMapOf<Long, FocusRequester>() }
    var slideEntered by remember { mutableStateOf(false) }
    val offsetX by animateDpAsState(
        targetValue = if (slideEntered) 0.dp else (-300).dp,
        animationSpec = tween(durationMillis = 160, easing = CinematicGlass.SmoothDecelEasing),
        label = "categoriesOverlaySlide",
    )

    LaunchedEffect(Unit) {
        slideEntered = true
        val selectedIndex = categories.indexOfFirst { it.id == selectedCategoryId }.coerceAtLeast(0)
        if (categories.isNotEmpty()) {
            runCatching { listState.scrollToItem(selectedIndex) }
        }
        val initialId = categories.getOrNull(selectedIndex)?.id ?: return@LaunchedEffect
        val targetRequester = rowRequesters.getOrPut(initialId) { FocusRequester() }
        for (attempt in 0 until 6) {
            withFrameNanos { }
            if (runCatching { targetRequester.requestFocus() }.getOrElse { false }) break
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        BackHandler(enabled = true) { onDismiss() }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.54f))
                .onPreviewKeyEvent { keyEvent ->
                    if (keyEvent.type == KeyEventType.KeyDown &&
                        (keyEvent.key == Key.Back || keyEvent.key == Key.Escape || keyEvent.key == Key.DirectionRight)
                    ) {
                        onDismiss()
                        true
                    } else {
                        false
                    }
                }
                .focusProperties { canFocus = false }
                .pointerInput(Unit) {
                    detectTapGestures { onDismiss() }
                },
        ) {
            Row(
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .offset(x = offsetX)
                    .width(292.dp)
                    .fillMaxHeight()
                    .background(Color(0xF5101216))
                    .focusProperties { canFocus = false }
                    .pointerInput(Unit) {
                        detectTapGestures { }
                    },
            ) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 18.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            text = "Categories",
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontSize = 17.sp,
                                fontWeight = FontWeight.SemiBold,
                            ),
                            color = Color(0xFFF2F4F7),
                            maxLines = 1,
                        )
                        Text(
                            text = "${categories.size} groups · OK to select",
                            style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
                            color = CinematicGlass.MutedMeta,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(1.dp)
                            .background(Color(0x1FFFFFFF)),
                    )

                    LazyColumn(
                        state = listState,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp),
                    ) {
                        itemsIndexed(
                            items = categories,
                            key = { _, category -> category.id },
                        ) { index, category ->
                            val requester = rowRequesters.getOrPut(category.id) { FocusRequester() }
                            val isSelected = category.id == selectedCategoryId
                            val isFirst = index == 0
                            val isLast = index == categories.lastIndex

                            CategoryFilterCard(
                                category = category,
                                isSelected = isSelected,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(46.dp)
                                    .focusRequester(requester)
                                    .focusProperties {
                                        left = FocusRequester.Cancel
                                        right = FocusRequester.Cancel
                                        if (isFirst) up = FocusRequester.Cancel
                                        if (isLast) down = FocusRequester.Cancel
                                    }
                                    .tvLongPressAndMenu(
                                        enabled = category.id > 0L,
                                        onTrigger = { onRequestPinCategory(category, requester) },
                                    ),
                                onClick = { onSelectCategory(category) },
                            )
                        }
                    }
                }

                Box(
                    modifier = Modifier
                        .width(1.dp)
                        .fillMaxHeight()
                        .background(Color(0x1FFFFFFF)),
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
    var isFocused by remember { mutableStateOf(false) }

    Surface(
        onClick = onClick,
        modifier = modifier
            .appleTvFocusBloom(
                isFocused = isFocused,
                cornerRadius = 10.dp,
                focusedScale = 1.0f,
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
                .padding(start = if (isSelected) 0.dp else 12.dp, end = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (isSelected) {
                Box(
                    modifier = Modifier
                        .padding(start = 2.dp, end = 3.dp)
                        .width(2.5.dp)
                        .height(18.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(NexTVAmber),
                )
            }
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
    isPlayingInPip: Boolean = false,
    leftFocusRequester: FocusRequester,
    alphaRailFocusRequester: FocusRequester? = null,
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
                .focusProperties { left = leftFocusRequester }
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
                        if (isPlayingInPip) {
                            androidx.compose.ui.graphics.SolidColor(NexTVLiveRed.copy(alpha = 0.85f))
                        } else {
                            CinematicGlass.TopLitGlassBorderBrush
                        },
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
                .focusProperties {
                    if (alphaRailFocusRequester != null) right = alphaRailFocusRequester
                }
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
