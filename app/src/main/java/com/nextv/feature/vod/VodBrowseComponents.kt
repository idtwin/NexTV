package com.nextv.feature.vod

import androidx.activity.compose.BackHandler
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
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
import com.nextv.data.metadata.SeasonalCollection
import com.nextv.data.metadata.TmdbGenreCatalog
import com.nextv.data.metadata.WatchTrackingKeys
import com.nextv.player.PlaybackRequest
import com.nextv.player.ui.NexTVCinemaCurtain
import com.nextv.ui.components.LocalIsRailFocused
import com.nextv.ui.components.LocalPlaybackReturnTick
import com.nextv.ui.components.MinimalFilterMenuOption
import com.nextv.ui.components.ObsidianBrowseHeaderBar
import com.nextv.ui.components.ObsidianFilterDrawer
import com.nextv.ui.components.ObsidianInlineSearchOverlay
import com.nextv.ui.components.SettingsHairlineActionRow
import com.nextv.ui.components.SettingsHairlineSelectRow
import com.nextv.ui.components.VodQuickActionTarget
import com.nextv.ui.components.VodQuickActionsSheet
import com.nextv.ui.components.rememberHdBackdropImageRequest
import com.nextv.ui.components.tvLongPressAndMenu
import com.nextv.ui.theme.CinematicGlass
import com.nextv.ui.theme.CinematicGlassPillButton
import com.nextv.ui.theme.CinematicPosterCard
import com.nextv.ui.theme.CinematicPrimaryPillButton
import com.nextv.ui.theme.NexTVLiveRed
import com.nextv.ui.theme.appleTvFocusBloom
import kotlinx.coroutines.delay

@OptIn(ExperimentalTvMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun VodBrowseScreen(
    kind: VodCatalogKind,
    contentFocusRequester: FocusRequester,
    railFocusRequester: FocusRequester,
    onOpenSettings: () -> Unit,
    onOpenVodDetail: (tmdbId: Long, mediaType: String) -> Unit,
    onOpenVodDetailWithPicker: (tmdbId: Long, mediaType: String) -> Unit = onOpenVodDetail,
    onOpenStremioVodDetail: (stremioId: String, mediaType: String, addonId: String?) -> Unit = { _, _, _ -> },
    onOpenStremioVodDetailWithPicker: (stremioId: String, mediaType: String, addonId: String?) -> Unit = onOpenStremioVodDetail,
    onLaunchPlayback: (PlaybackRequest) -> Unit = {},
    viewModel: VodBrowseViewModel = hiltViewModel(),
) {
    LaunchedEffect(kind) {
        viewModel.initialize(kind)
    }

    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    LaunchedEffect(uiState.pendingPlaybackRequest) {
        val req = uiState.pendingPlaybackRequest ?: return@LaunchedEffect
        onLaunchPlayback(req)
        viewModel.consumePendingPlaybackRequest()
    }

    BackHandler(enabled = uiState.smartPlayCurtain != null) {
        viewModel.cancelSmartPlay()
    }

    LaunchedEffect(uiState.pendingDetailNav) {
        val nav = uiState.pendingDetailNav ?: return@LaunchedEffect
        if (nav.tmdbId > 0L) {
            if (nav.autoOpenStreamPicker) {
                onOpenVodDetailWithPicker(nav.tmdbId, nav.mediaType)
            } else {
                onOpenVodDetail(nav.tmdbId, nav.mediaType)
            }
        } else if (!nav.stremioId.isNullOrBlank()) {
            if (nav.autoOpenStreamPicker) {
                onOpenStremioVodDetailWithPicker(nav.stremioId, nav.mediaType, nav.stremioAddonId)
            } else {
                onOpenStremioVodDetail(nav.stremioId, nav.mediaType, nav.stremioAddonId)
            }
        }
        viewModel.consumePendingDetailNav()
    }

    if (!uiState.canBrowse) {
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
    var filterSnapshotOnDrawerOpen by remember { mutableStateOf<Pair<VodFilterState, String>?>(null) }
    var isSearchOverlayOpen by remember { mutableStateOf(false) }
    var wasSearchOverlayOpen by remember { mutableStateOf(false) }
    var searchSnapshotOnOverlayOpen by remember { mutableStateOf<String?>(null) }
    var drawerRestoreTarget by remember { mutableStateOf<FocusRequester?>(null) }
    var quickActionItem by remember { mutableStateOf<VodPosterItem?>(null) }
    var lastQuickActionRequester by remember { mutableStateOf<FocusRequester?>(null) }
    var wasQuickActionOpen by remember { mutableStateOf(false) }
    val posterRequesters = remember { mutableMapOf<String, FocusRequester>() }

    val filterButtonRequester = remember { FocusRequester() }
    val searchButtonRequester = remember { FocusRequester() }
    val clearFiltersRequester = remember { FocusRequester() }
    val errorRetryRequester = remember { FocusRequester() }
    val heroPlayRequester = remember { FocusRequester() }
    val gridRequester = remember { FocusRequester() }
    val gridState = rememberLazyGridState()
    val restorePosterRequester = remember { FocusRequester() }
    var hasStageFocus by remember { mutableStateOf(false) }
    var lastStageFocusedMediaKey by remember { mutableStateOf<String?>(null) }
    var pendingRestoreAfterLoad by remember { mutableStateOf(false) }
    var lastFilterSnapshot by remember {
        mutableStateOf(uiState.filterState to uiState.searchQuery.trim())
    }
    val itemKeysSignature = remember(uiState.items) { uiState.items.map { it.mediaKey } }
    var previousItemKeys by remember { mutableStateOf(itemKeysSignature) }
    var resumeRestoreTrigger by remember { mutableIntStateOf(0) }
    val lifecycleOwner = LocalLifecycleOwner.current
    val playbackReturnTick = LocalPlaybackReturnTick.current
    val isRailFocused = LocalIsRailFocused.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                resumeRestoreTrigger++
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val validRestoreMediaKey = uiState.lastFocusedMediaKey?.takeIf { key ->
        uiState.items.any { it.mediaKey == key }
    }
    val visibleEntryMediaKey by remember(gridState, uiState.items, validRestoreMediaKey) {
        derivedStateOf {
            val visibleKeys = gridState.layoutInfo.visibleItemsInfo.mapNotNull { it.key as? String }
            when {
                validRestoreMediaKey != null &&
                    (visibleKeys.isEmpty() || validRestoreMediaKey in visibleKeys) -> validRestoreMediaKey
                visibleKeys.isNotEmpty() -> visibleKeys.first()
                else -> uiState.items.firstOrNull()?.mediaKey
            }
        }
    }
    val entryOnHeader = uiState.items.isEmpty() && uiState.isLoading && uiState.errorMessage == null
    val isGridScrolled by remember(gridState) {
        derivedStateOf {
            gridState.firstVisibleItemIndex > 0 || gridState.firstVisibleItemScrollOffset > 6
        }
    }
    val topFadeAlpha by animateFloatAsState(
        targetValue = if (isGridScrolled) 1f else 0f,
        animationSpec = tween(durationMillis = 180),
        label = "vodGridTopFadeAlpha",
    )

    LaunchedEffect(uiState.items) {
        val liveKeys = uiState.items.mapTo(HashSet(uiState.items.size)) { it.mediaKey }
        posterRequesters.keys.retainAll(liveKeys)
    }

    val isOverlayOpen = isFilterDrawerOpen ||
        isSearchOverlayOpen ||
        uiState.smartPlayCurtain != null ||
        quickActionItem != null

    val latestItems by rememberUpdatedState(uiState.items)
    val latestValidRestoreKey by rememberUpdatedState(validRestoreMediaKey)
    val latestIsLoading by rememberUpdatedState(uiState.isLoading)
    val latestErrorMessage by rememberUpdatedState(uiState.errorMessage)
    val latestHasStageFocus by rememberUpdatedState(hasStageFocus)
    val latestIsOverlayOpen by rememberUpdatedState(isOverlayOpen)
    val latestIsRailFocused by rememberUpdatedState(isRailFocused)

    suspend fun restoreVodFocus(
        preferGrid: Boolean = true,
        fallbackRequester: FocusRequester = filterButtonRequester,
    ) {
        if (latestIsOverlayOpen || latestIsRailFocused) return
        withFrameNanos { }
        withFrameNanos { }
        if (latestIsOverlayOpen || latestIsRailFocused) return

        suspend fun attemptFocusOnce(): Boolean {
            if (latestIsOverlayOpen || latestIsRailFocused) return false
            val items = latestItems
            val candidates = buildList {
                if (preferGrid && items.isNotEmpty()) {
                    val visibleKeys = gridState.layoutInfo.visibleItemsInfo.mapNotNull { it.key as? String }
                    val restoreKey = latestValidRestoreKey
                    if (restoreKey != null && (visibleKeys.isEmpty() || restoreKey in visibleKeys)) {
                        posterRequesters[restoreKey]?.let(::add)
                    }
                    visibleKeys.firstOrNull()?.let { firstVisKey ->
                        posterRequesters[firstVisKey]?.let(::add)
                    }
                    items.firstOrNull()?.mediaKey?.let { firstKey ->
                        posterRequesters[firstKey]?.let(::add)
                    }
                    add(restorePosterRequester)
                    add(gridRequester)
                }
                if (items.isEmpty() && latestErrorMessage != null) {
                    add(errorRetryRequester)
                } else if (items.isEmpty() && !latestIsLoading) {
                    add(clearFiltersRequester)
                }
                add(fallbackRequester)
                if (fallbackRequester !== filterButtonRequester) {
                    add(filterButtonRequester)
                }
            }
            for (target in candidates) {
                if (runCatching { target.requestFocus() }.getOrElse { false }) {
                    return true
                }
            }
            return false
        }

        for (attempt in 0 until 6) {
            if (latestIsOverlayOpen || latestIsRailFocused) return
            val requested = attemptFocusOnce()
            withFrameNanos { }
            if (requested && latestHasStageFocus) return
        }
        if (!latestIsOverlayOpen && !latestIsRailFocused && !latestHasStageFocus) {
            delay(60L)
            withFrameNanos { }
            if (!latestIsOverlayOpen && !latestIsRailFocused && !latestHasStageFocus) {
                attemptFocusOnce()
            }
        }
    }

    LaunchedEffect(isFilterDrawerOpen) {
        if (!wasFilterDrawerOpen && isFilterDrawerOpen) {
            filterSnapshotOnDrawerOpen = uiState.filterState to uiState.searchQuery.trim()
        } else if (wasFilterDrawerOpen && !isFilterDrawerOpen) {
            val currentSnapshot = uiState.filterState to uiState.searchQuery.trim()
            val filterChanged = filterSnapshotOnDrawerOpen != null && filterSnapshotOnDrawerOpen != currentSnapshot
            filterSnapshotOnDrawerOpen = null
            if (filterChanged && uiState.items.isNotEmpty()) {
                runCatching { gridState.scrollToItem(0) }
            }
            if (filterChanged && uiState.isLoading) {
                pendingRestoreAfterLoad = true
                restoreVodFocus(
                    preferGrid = false,
                    fallbackRequester = drawerRestoreTarget ?: filterButtonRequester,
                )
            } else {
                pendingRestoreAfterLoad = false
                restoreVodFocus(
                    preferGrid = filterChanged || uiState.items.isNotEmpty(),
                    fallbackRequester = drawerRestoreTarget ?: filterButtonRequester,
                )
            }
        }
        wasFilterDrawerOpen = isFilterDrawerOpen
    }

    LaunchedEffect(isSearchOverlayOpen) {
        if (!wasSearchOverlayOpen && isSearchOverlayOpen) {
            searchSnapshotOnOverlayOpen = uiState.searchQuery.trim()
        } else if (wasSearchOverlayOpen && !isSearchOverlayOpen) {
            val currentQuery = uiState.searchQuery.trim()
            val queryChanged = searchSnapshotOnOverlayOpen != null && searchSnapshotOnOverlayOpen != currentQuery
            searchSnapshotOnOverlayOpen = null
            if (queryChanged && uiState.items.isNotEmpty()) {
                runCatching { gridState.scrollToItem(0) }
            }
            if (queryChanged && uiState.isLoading) {
                pendingRestoreAfterLoad = true
                restoreVodFocus(
                    preferGrid = false,
                    fallbackRequester = searchButtonRequester,
                )
            } else {
                pendingRestoreAfterLoad = false
                restoreVodFocus(
                    preferGrid = queryChanged || uiState.items.isNotEmpty(),
                    fallbackRequester = searchButtonRequester,
                )
            }
        }
        wasSearchOverlayOpen = isSearchOverlayOpen
    }

    LaunchedEffect(quickActionItem) {
        val isOpen = quickActionItem != null
        if (wasQuickActionOpen && !isOpen && uiState.smartPlayCurtain == null) {
            restoreVodFocus(
                preferGrid = true,
                fallbackRequester = lastQuickActionRequester ?: restorePosterRequester,
            )
        }
        wasQuickActionOpen = isOpen
    }

    LaunchedEffect(uiState.isLoading, itemKeysSignature, uiState.errorMessage, isOverlayOpen) {
        val currentSnapshot = uiState.filterState to uiState.searchQuery.trim()
        val snapshotChanged = currentSnapshot != lastFilterSnapshot
        if (snapshotChanged) {
            lastFilterSnapshot = currentSnapshot
            if (uiState.items.isNotEmpty()) {
                runCatching { gridState.scrollToItem(0) }
            }
        }
        val listChanged = itemKeysSignature != previousItemKeys
        val focusedCardRemoved = listChanged &&
            lastStageFocusedMediaKey != null &&
            lastStageFocusedMediaKey in previousItemKeys &&
            lastStageFocusedMediaKey !in itemKeysSignature
        val transitionedEmptyNonEmpty = listChanged &&
            (previousItemKeys.isEmpty() != itemKeysSignature.isEmpty())
        previousItemKeys = itemKeysSignature

        if (isOverlayOpen || isRailFocused) return@LaunchedEffect

        val shouldRestoreAfterLoad = pendingRestoreAfterLoad && !uiState.isLoading
        val shouldRecoverDisposedCard = !hasStageFocus && (focusedCardRemoved || transitionedEmptyNonEmpty)
        if (shouldRestoreAfterLoad || shouldRecoverDisposedCard) {
            if (!uiState.isLoading) {
                pendingRestoreAfterLoad = false
            }
            restoreVodFocus(
                preferGrid = true,
                fallbackRequester = filterButtonRequester,
            )
        }
    }

    LaunchedEffect(resumeRestoreTrigger, playbackReturnTick) {
        if ((resumeRestoreTrigger > 0 || playbackReturnTick > 0) &&
            !isOverlayOpen &&
            !isRailFocused &&
            !hasStageFocus
        ) {
            restoreVodFocus(
                preferGrid = true,
                fallbackRequester = filterButtonRequester,
            )
        }
    }

    LaunchedEffect(uiState.focusedItem?.mediaKey) {
        uiState.focusedItem?.let(viewModel::loadFocusedClearLogo)
    }

    val activeFilterChips = remember(uiState.filterState, uiState.searchQuery) {
        buildList {
            if (uiState.filterState.seasonalCollection != SeasonalCollection.NONE) {
                add(uiState.filterState.seasonalCollection.label)
            }
            if (uiState.filterState.effectiveGenres.isNotEmpty()) {
                add(uiState.filterState.effectiveGenres.joinToString(", "))
            }
            if (uiState.filterState.catalogSource is VodCatalogSource.StremioCatalog) {
                add(uiState.filterState.catalogSource.label)
            }
            if (uiState.filterState.sort != VodSortOption.TRENDING) {
                add(uiState.filterState.sort.label)
            }
            val cleanQuery = uiState.searchQuery.trim()
            if (cleanQuery.isNotEmpty()) {
                add("\"$cleanQuery\"")
            }
        }
    }
    val hasActiveFilter = !uiState.filterState.isDefault
    val hasActiveSearch = uiState.searchQuery.isNotBlank()
    val hasAnyFilterOrSearch = hasActiveFilter || hasActiveSearch
    val activeBackdropUrl = uiState.focusedItem?.backdropUrl
    val focused = uiState.focusedItem

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(CinematicGlass.ObsidianGround)
            .onPreviewKeyEvent { keyEvent ->
                if (uiState.smartPlayCurtain != null &&
                    keyEvent.type == KeyEventType.KeyDown &&
                    (keyEvent.key == Key.Back || keyEvent.key == Key.Escape)
                ) {
                    viewModel.cancelSmartPlay()
                    true
                } else {
                    false
                }
            },
    ) {
        // Zone 1 Backdrop: strictly confined to upper cinema stage above the poster grid
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(268.dp)
                .align(Alignment.TopCenter),
        ) {
            Crossfade(
                targetState = activeBackdropUrl,
                animationSpec = tween(durationMillis = 300),
                label = "vodBrowseBackdrop",
            ) { url ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(CinematicGlass.ObsidianGround),
                ) {
                    val backdropRequest = rememberHdBackdropImageRequest(url)
                    if (backdropRequest != null) {
                        AsyncImage(
                            model = backdropRequest,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            filterQuality = FilterQuality.High,
                            alignment = Alignment.TopEnd,
                            modifier = Modifier
                                .fillMaxWidth(0.74f)
                                .fillMaxHeight()
                                .align(Alignment.TopEnd),
                        )
                    }
                }
            }
            // Horizontal fade into solid #08090C behind left spotlight text
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.horizontalGradient(
                            0.0f to CinematicGlass.ObsidianGround,
                            0.30f to CinematicGlass.ObsidianGround,
                            0.48f to CinematicGlass.ObsidianGround.copy(alpha = 0.86f),
                            0.66f to CinematicGlass.ObsidianGround.copy(alpha = 0.24f),
                            1.0f to Color.Transparent,
                        ),
                    ),
            )
            // Vertical fade into pure solid #08090C strictly above the poster grid
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0.0f to CinematicGlass.ObsidianGround.copy(alpha = 0.42f),
                            0.24f to Color.Transparent,
                            0.68f to CinematicGlass.ObsidianGround.copy(alpha = 0.58f),
                            0.88f to CinematicGlass.ObsidianGround.copy(alpha = 0.97f),
                            1.0f to CinematicGlass.ObsidianGround,
                        ),
                    ),
            )
        }

        // Two-Zone Vertical Stage
        Column(
            modifier = Modifier
                .fillMaxSize()
                .focusProperties { canFocus = !isOverlayOpen }
                .onFocusChanged { focusState ->
                    hasStageFocus = focusState.hasFocus
                },
        ) {
            // Zone 1: Quiet single-row header + unobstructed left spotlight
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(248.dp)
                    .padding(start = 88.dp, top = 12.dp, end = 24.dp),
            ) {
                val heroDownTarget: FocusRequester? = if (uiState.items.isNotEmpty()) {
                    visibleEntryMediaKey?.let { posterRequesters[it] } ?: restorePosterRequester
                } else {
                    null
                }
                ObsidianBrowseHeaderBar(
                    title = kind.screenTitle,
                    activeFilterChips = activeFilterChips,
                    hasActiveFilter = hasActiveFilter,
                    hasActiveSearch = hasActiveSearch,
                    filterFocusRequester = filterButtonRequester,
                    extraFilterFocusRequester = if (entryOnHeader) contentFocusRequester else null,
                    searchFocusRequester = searchButtonRequester,
                    leftFocusRequester = railFocusRequester,
                    downFocusRequester = when {
                        focused != null -> heroPlayRequester
                        heroDownTarget != null -> heroDownTarget
                        else -> contentFocusRequester
                    },
                    onOpenFilter = {
                        drawerRestoreTarget = filterButtonRequester
                        isFilterDrawerOpen = true
                    },
                    onOpenSearch = { isSearchOverlayOpen = true },
                    modifier = Modifier.padding(end = 84.dp),
                )

                Spacer(modifier = Modifier.height(10.dp))

                if (focused != null) {
                    val isInWatchlist = focused.mediaKey in uiState.favoriteKeys
                    val metadataParts = buildList {
                        focused.yearLabel?.let(::add)
                        focused.ratingLabel?.let(::add)
                        if (focused.genreNames.isNotEmpty()) {
                            add(focused.genreNames.take(3).joinToString(", "))
                        }
                    }

                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .widthIn(max = 460.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.Bottom),
                    ) {
                        SpotlightTitleOrClearLogo(
                            title = focused.title,
                            clearLogoUrl = uiState.focusedClearLogoUrl,
                        )

                        if (metadataParts.isNotEmpty()) {
                            Text(
                                text = metadataParts.joinToString("  •  "),
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    fontSize = 13.sp,
                                    letterSpacing = 0.2.sp,
                                ),
                                color = Color(0xFF9AA0AC),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }

                        if (focused.overview.isNotBlank()) {
                            Text(
                                text = focused.overview,
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    fontSize = 13.sp,
                                    lineHeight = 18.sp,
                                ),
                                color = Color(0xD8F2F4F7),
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.widthIn(max = 440.dp),
                            )
                        }

                        Spacer(modifier = Modifier.height(2.dp))

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(bottom = 12.dp),
                        ) {
                            CinematicPrimaryPillButton(
                                label = if (uiState.isResolvingDetail) "Opening..." else "Play",
                                icon = Icons.Rounded.PlayArrow,
                                onClick = { viewModel.onSpotlightPlayClicked(focused) },
                                height = 38.dp,
                                modifier = Modifier
                                    .focusRequester(heroPlayRequester)
                                    .focusProperties {
                                        left = railFocusRequester
                                        up = filterButtonRequester
                                        if (heroDownTarget != null) down = heroDownTarget
                                    },
                            )

                            if (focused.tmdbId > 0L) {
                                CinematicGlassPillButton(
                                    label = "Watchlist",
                                    leadingIcon = if (isInWatchlist) Icons.Rounded.Check else Icons.Rounded.Add,
                                    isSelected = isInWatchlist,
                                    onClick = { viewModel.toggleWatchlist(focused) },
                                    height = 38.dp,
                                    modifier = Modifier.focusProperties {
                                        up = filterButtonRequester
                                        if (heroDownTarget != null) down = heroDownTarget
                                    },
                                )
                            }

                            CinematicGlassPillButton(
                                label = "Info",
                                leadingIcon = Icons.Rounded.Info,
                                onClick = { viewModel.onPosterClicked(focused) },
                                height = 38.dp,
                                modifier = Modifier.focusProperties {
                                    up = filterButtonRequester
                                    if (heroDownTarget != null) down = heroDownTarget
                                },
                            )
                        }
                    }
                }
            }

            // Zone 2: Pure solid #08090C poster grid with soft scrolled top alpha fade
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .background(CinematicGlass.ObsidianGround)
                    .padding(start = 80.dp, end = 24.dp),
            ) {
                when {
                    uiState.isLoading && uiState.items.isEmpty() -> {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 8.dp, vertical = 12.dp)
                                .clip(CinematicGlass.DialogShape)
                                .background(CinematicGlass.GlassSurfaceCard)
                                .border(
                                    CinematicGlass.TopLitGlassStrokeWidth,
                                    CinematicGlass.TopLitGlassBorderBrush,
                                    CinematicGlass.DialogShape,
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = if (uiState.searchQuery.trim().length >= 2) {
                                    "Searching ${kind.screenTitle.lowercase()} for \"${uiState.searchQuery.trim()}\"..."
                                } else {
                                    "Loading ${kind.screenTitle}..."
                                },
                                style = MaterialTheme.typography.titleMedium,
                                color = Color.White.copy(alpha = 0.76f),
                            )
                        }
                    }

                    uiState.errorMessage != null && uiState.items.isEmpty() -> {
                        VodErrorCard(
                            message = uiState.errorMessage.orEmpty(),
                            contentFocusRequester = contentFocusRequester,
                            extraFocusRequester = errorRetryRequester,
                            railFocusRequester = railFocusRequester,
                            upFocusRequester = filterButtonRequester,
                            onRetry = {
                                pendingRestoreAfterLoad = true
                                viewModel.retry()
                            },
                        )
                    }

                    uiState.items.isEmpty() -> {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 8.dp, vertical = 12.dp)
                                .clip(CinematicGlass.DialogShape)
                                .background(CinematicGlass.GlassSurfaceCard)
                                .border(
                                    CinematicGlass.TopLitGlassStrokeWidth,
                                    CinematicGlass.TopLitGlassBorderBrush,
                                    CinematicGlass.DialogShape,
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                                modifier = Modifier.padding(24.dp),
                            ) {
                                val emptyMessage = if (uiState.searchQuery.trim().length >= 2) {
                                    "No ${kind.screenTitle.lowercase()} match \"${uiState.searchQuery.trim()}\"."
                                } else {
                                    "No ${kind.screenTitle} matched your current filters."
                                }
                                Text(
                                    text = emptyMessage,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = Color.White.copy(alpha = 0.82f),
                                )
                                CinematicPrimaryPillButton(
                                    label = "Clear Filters",
                                    icon = Icons.Rounded.RestartAlt,
                                    onClick = {
                                        pendingRestoreAfterLoad = true
                                        viewModel.clearSearchQuery()
                                        viewModel.resetFilter()
                                    },
                                    height = 38.dp,
                                    modifier = Modifier
                                        .focusRequester(contentFocusRequester)
                                        .focusRequester(clearFiltersRequester)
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
                            state = gridState,
                            columns = GridCells.Fixed(GRID_COLUMNS),
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
                                .drawWithContent {
                                    drawContent()
                                    if (topFadeAlpha > 0.01f) {
                                        val fadeHeightPx = 24.dp.toPx()
                                        drawRect(
                                            brush = Brush.verticalGradient(
                                                0f to Color.White.copy(alpha = 1f - topFadeAlpha),
                                                1f to Color.White,
                                                startY = 0f,
                                                endY = fadeHeightPx,
                                            ),
                                            size = androidx.compose.ui.geometry.Size(size.width, fadeHeightPx),
                                            blendMode = BlendMode.DstIn,
                                        )
                                    }
                                }
                                .focusRequester(gridRequester)
                                .focusRestorer(restorePosterRequester),
                            contentPadding = PaddingValues(start = 8.dp, end = 8.dp, top = 12.dp, bottom = 20.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            itemsIndexed(
                                items = uiState.items,
                                key = { _, item -> item.mediaKey },
                            ) { index, item ->
                                val isEntryTarget = item.mediaKey == visibleEntryMediaKey
                                val isRestoreTarget = isEntryTarget
                                val isWatched = item.mediaType == "movie" &&
                                    item.tmdbId > 0L &&
                                    WatchTrackingKeys.movieKey(item.tmdbId) in uiState.watchedKeys
                                val newEpCount = if (item.mediaType == "tv" && item.tmdbId > 0L) {
                                    uiState.unwatchedEpisodeCounts[item.tmdbId.toInt()] ?: 0
                                } else {
                                    0
                                }
                                val posterRequester = posterRequesters.getOrPut(item.mediaKey) { FocusRequester() }
                                VodGridPosterCard(
                                    item = item,
                                    showDebridBadge = uiState.hasRealDebridToken,
                                    isWatched = isWatched,
                                    newEpisodeCount = newEpCount,
                                    showCaptionBelow = true,
                                    modifier = Modifier
                                        .focusRequester(posterRequester)
                                        .then(
                                            if (isRestoreTarget) {
                                                Modifier.focusRequester(restorePosterRequester)
                                            } else {
                                                Modifier
                                            },
                                        )
                                        .then(
                                            if (isEntryTarget) {
                                                Modifier.focusRequester(contentFocusRequester)
                                            } else {
                                                Modifier
                                            },
                                        )
                                        .focusProperties {
                                            if (index % GRID_COLUMNS == 0) {
                                                left = railFocusRequester
                                            }
                                            if (index < GRID_COLUMNS) {
                                                up = if (focused != null) heroPlayRequester else filterButtonRequester
                                            }
                                        }
                                        .onFocusChanged { focusState ->
                                            if (focusState.isFocused) {
                                                lastStageFocusedMediaKey = item.mediaKey
                                                viewModel.rememberFocusedItem(item)
                                            }
                                        },
                                    onClick = { viewModel.onPosterClicked(item) },
                                    onQuickActions = {
                                        lastQuickActionRequester = posterRequester
                                        viewModel.rememberFocusedItem(item)
                                        quickActionItem = item
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }

        // Slide-over Obsidian Filter Drawer (reuses Phase 16 Settings hairline controls)
        val collectionOptions = remember {
            SeasonalCollection.entries.map { MinimalFilterMenuOption(value = it, label = it.label) }
        }
        val currentSource = uiState.filterState.catalogSource
        val genreOptions = remember(kind, currentSource) {
            val base = if (currentSource is VodCatalogSource.StremioCatalog && currentSource.option.genres.isNotEmpty()) {
                currentSource.option.genres
            } else {
                TmdbGenreCatalog.browseGenres.map { it.label }
            }
            listOf(MinimalFilterMenuOption(value = "All", label = "All Genres")) +
                base.filterNot { it.equals("All", ignoreCase = true) }
                    .map { MinimalFilterMenuOption(value = it, label = it) }
        }
        val catalogOptions = remember(uiState.stremioCatalogs, uiState.hasTmdbKey) {
            buildList {
                if (uiState.hasTmdbKey) {
                    add(
                        MinimalFilterMenuOption<VodCatalogSource>(
                            value = VodCatalogSource.TmdbDiscover,
                            label = "TMDB Discover",
                        ),
                    )
                }
                uiState.stremioCatalogs.forEach { catalog ->
                    add(
                        MinimalFilterMenuOption<VodCatalogSource>(
                            value = VodCatalogSource.StremioCatalog(catalog),
                            label = catalog.displayLabel,
                        ),
                    )
                }
            }
        }
        val sortOptions = remember {
            VodSortOption.entries.map { MinimalFilterMenuOption(value = it, label = it.dropdownLabel) }
        }
        val selectedGenre = uiState.filterState.effectiveGenres.firstOrNull() ?: "All"

        ObsidianFilterDrawer(
            isOpen = isFilterDrawerOpen,
            subtitle = kind.screenTitle,
            onDismiss = { isFilterDrawerOpen = false },
        ) { firstItemRequester ->
            item(key = "filter_collection") {
                SettingsHairlineSelectRow(
                    title = "Collection",
                    valueLabel = if (uiState.filterState.seasonalCollection == SeasonalCollection.NONE) {
                        "All"
                    } else {
                        uiState.filterState.seasonalCollection.label
                    },
                    options = collectionOptions,
                    selectedValue = uiState.filterState.seasonalCollection,
                    onSelect = { collection ->
                        viewModel.applyFilter(
                            uiState.filterState.copy(
                                seasonalCollection = collection,
                                catalogSource = if (collection != SeasonalCollection.NONE) {
                                    VodCatalogSource.TmdbDiscover
                                } else {
                                    uiState.filterState.catalogSource
                                },
                            ),
                        )
                    },
                    focusRequester = firstItemRequester,
                    leftFocusRequester = FocusRequester.Cancel,
                )
            }
            item(key = "filter_genre") {
                SettingsHairlineSelectRow(
                    title = "Genre",
                    valueLabel = selectedGenre,
                    options = genreOptions,
                    selectedValue = selectedGenre,
                    onSelect = { genre ->
                        viewModel.applyFilter(
                            uiState.filterState.copy(
                                genreLabel = genre,
                                selectedGenres = if (genre == "All") emptySet() else setOf(genre),
                            ),
                        )
                    },
                    leftFocusRequester = FocusRequester.Cancel,
                )
            }
            if (catalogOptions.isNotEmpty()) {
                item(key = "filter_catalog") {
                    SettingsHairlineSelectRow(
                        title = "Catalog",
                        valueLabel = uiState.filterState.catalogSource.label,
                        options = catalogOptions,
                        selectedValue = uiState.filterState.catalogSource,
                        dialogSubtitle = if (uiState.stremioCatalogs.isEmpty()) {
                            "Add Stremio add-ons in Settings for more catalogs"
                        } else {
                            "${uiState.stremioCatalogs.size} add-on catalog(s) available"
                        },
                        onSelect = { source ->
                            viewModel.applyFilter(
                                uiState.filterState.copy(
                                    catalogSource = source,
                                    seasonalCollection = if (source is VodCatalogSource.StremioCatalog) {
                                        SeasonalCollection.NONE
                                    } else {
                                        uiState.filterState.seasonalCollection
                                    },
                                    genreLabel = "All",
                                    selectedGenres = emptySet(),
                                ),
                            )
                        },
                        leftFocusRequester = FocusRequester.Cancel,
                    )
                }
            }
            item(key = "filter_sort") {
                SettingsHairlineSelectRow(
                    title = "Sort",
                    valueLabel = uiState.filterState.sort.label,
                    options = sortOptions,
                    selectedValue = uiState.filterState.sort,
                    onSelect = { sortOption ->
                        viewModel.applyFilter(uiState.filterState.copy(sort = sortOption))
                    },
                    leftFocusRequester = FocusRequester.Cancel,
                    showBottomDivider = hasAnyFilterOrSearch,
                )
            }
            if (hasAnyFilterOrSearch) {
                item(key = "filter_reset") {
                    SettingsHairlineActionRow(
                        title = "Reset All Filters",
                        showChevron = false,
                        leftFocusRequester = FocusRequester.Cancel,
                        showBottomDivider = false,
                        onClick = {
                            viewModel.clearSearchQuery()
                            viewModel.resetFilter()
                            isFilterDrawerOpen = false
                        },
                    )
                }
            }
        }

        ObsidianInlineSearchOverlay(
            isOpen = isSearchOverlayOpen,
            query = uiState.searchQuery,
            placeholder = if (kind == VodCatalogKind.MOVIES) {
                "Search movies..."
            } else {
                "Search TV series..."
            },
            onQueryChange = viewModel::updateSearchQuery,
            onClear = viewModel::clearSearchQuery,
            onDismiss = { isSearchOverlayOpen = false },
        )

        quickActionItem?.let { item ->
            val watchedKey = if (item.mediaType == "tv") {
                WatchTrackingKeys.seriesKey(item.tmdbId)
            } else {
                WatchTrackingKeys.movieKey(item.tmdbId)
            }
            val isWatched = item.tmdbId > 0L && watchedKey in uiState.watchedKeys
            val isInWatchlist = item.mediaKey in uiState.favoriteKeys
            VodQuickActionsSheet(
                target = VodQuickActionTarget(
                    tmdbId = item.tmdbId,
                    mediaType = item.mediaType,
                    title = item.title,
                    subtitle = listOfNotNull(item.yearLabel, item.ratingLabel).joinToString(" • ").ifBlank { null },
                    posterUrl = item.posterUrl,
                    backdropUrl = item.backdropUrl,
                    releaseYear = item.yearLabel,
                    rawRating = item.rawRating,
                    stremioId = item.stremioId,
                    stremioAddonId = item.stremioAddonId,
                    isResume = item.progressFraction > 0.01f,
                ),
                isWatched = isWatched,
                isInWatchlist = isInWatchlist,
                onPlayBestSource = { viewModel.onSpotlightPlayClicked(item) },
                onChooseSource = { viewModel.onChooseSourceClicked(item) },
                onOpenDetails = { viewModel.onPosterClicked(item) },
                onToggleWatched = { viewModel.toggleWatched(item) },
                onToggleWatchlist = { viewModel.toggleWatchlist(item) },
                onDismiss = { quickActionItem = null },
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
private fun SpotlightTitleOrClearLogo(
    title: String,
    clearLogoUrl: String?,
) {
    var logoFailed by remember(clearLogoUrl) { mutableStateOf(false) }
    if (!clearLogoUrl.isNullOrBlank() && !logoFailed) {
        AsyncImage(
            model = clearLogoUrl,
            contentDescription = title,
            contentScale = ContentScale.Fit,
            filterQuality = FilterQuality.High,
            alignment = Alignment.CenterStart,
            onError = { logoFailed = true },
            modifier = Modifier
                .heightIn(max = 46.dp)
                .widthIn(max = 360.dp),
        )
    } else {
        Text(
            text = title.uppercase(),
            style = MaterialTheme.typography.displayMedium.copy(
                fontSize = 28.sp,
                lineHeight = 31.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = 1.0.sp,
            ),
            color = Color(0xFFF2F4F7),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.widthIn(max = 420.dp),
        )
    }
}

@Composable
fun VodGridPosterCard(
    item: VodPosterItem,
    modifier: Modifier = Modifier,
    cardWidthDp: Int = 0,
    showDebridBadge: Boolean = false,
    isWatched: Boolean = false,
    newEpisodeCount: Int = 0,
    progressFraction: Float = item.progressFraction,
    showCaptionBelow: Boolean = false,
    onClick: () -> Unit,
    onQuickActions: (() -> Unit)? = null,
) {
    val fallbackIcon = if (item.mediaType == "tv") Icons.Rounded.Tv else Icons.Rounded.Movie
    val posterHeight = if (showCaptionBelow) 172.dp else 186.dp
    val cardModifier = (if (cardWidthDp > 0) {
        Modifier.size(width = cardWidthDp.dp, height = posterHeight)
    } else {
        Modifier
            .fillMaxWidth()
            .height(posterHeight)
    }).tvLongPressAndMenu(
        enabled = onQuickActions != null,
        onTrigger = { onQuickActions?.invoke() },
    )

    if (showCaptionBelow) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            CinematicPosterCard(
                title = item.title,
                posterUrl = item.posterUrl,
                fallbackIcon = fallbackIcon,
                typeBadge = item.typeBadgeLabel,
                showDebridBadge = showDebridBadge,
                isWatched = isWatched,
                newEpisodeCount = newEpisodeCount,
                progressFraction = progressFraction,
                modifier = modifier.then(cardModifier),
                onClick = onClick,
            )
            Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                Text(
                    text = item.title,
                    style = MaterialTheme.typography.bodySmall.copy(
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Medium,
                    ),
                    color = Color(0xFFF2F4F7),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!item.yearLabel.isNullOrBlank()) {
                    Text(
                        text = item.yearLabel,
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                        color = CinematicGlass.MutedMeta,
                        maxLines = 1,
                    )
                }
            }
        }
    } else {
        CinematicPosterCard(
            title = item.title,
            posterUrl = item.posterUrl,
            fallbackIcon = fallbackIcon,
            typeBadge = item.typeBadgeLabel,
            showDebridBadge = showDebridBadge,
            isWatched = isWatched,
            newEpisodeCount = newEpisodeCount,
            progressFraction = progressFraction,
            modifier = modifier.then(cardModifier),
            onClick = onClick,
        )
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
                .border(
                    CinematicGlass.TopLitGlassStrokeWidth,
                    CinematicGlass.TopLitGlassBorderBrush,
                    CinematicGlass.DrawerShape,
                )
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
                            text = "Personal TMDB Metadata or Stremio Catalog Required",
                            style = MaterialTheme.typography.labelMedium,
                            color = Color.White.copy(alpha = 0.68f),
                        )
                    }
                }

                Text(
                    text = "Add your personal TMDB API key or a BYO Stremio add-on with catalogs in Settings to browse ${kind.screenTitle.lowercase()} with seasonal collections, genre filtering, and stream resolution.",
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
    extraFocusRequester: FocusRequester? = null,
    railFocusRequester: FocusRequester,
    upFocusRequester: FocusRequester,
    onRetry: () -> Unit,
) {
    var isFocused by remember { mutableStateOf(false) }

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
                .appleTvFocusBloom(
                    isFocused = isFocused,
                    cornerRadius = 22.dp,
                    focusedScale = 1.02f,
                    maxAlpha = 0.22f,
                    spread = 10.dp,
                )
                .focusRequester(contentFocusRequester)
                .then(
                    if (extraFocusRequester != null) {
                        Modifier.focusRequester(extraFocusRequester)
                    } else {
                        Modifier
                    },
                )
                .focusProperties {
                    left = railFocusRequester
                    up = upFocusRequester
                }
                .onFocusChanged { isFocused = it.isFocused },
            shape = ClickableSurfaceDefaults.shape(shape = CinematicGlass.DrawerShape),
            scale = ClickableSurfaceDefaults.scale(focusedScale = 1.0f),
            colors = ClickableSurfaceDefaults.colors(
                containerColor = CinematicGlass.GlassDrawerFill,
                contentColor = Color.White,
                focusedContainerColor = CinematicGlass.GlassSurfaceCardFocused,
                focusedContentColor = Color.White,
            ),
            border = ClickableSurfaceDefaults.border(
                border = Border(
                    border = BorderStroke(
                        CinematicGlass.TopLitGlassStrokeWidth,
                        NexTVLiveRed.copy(alpha = 0.65f),
                    ),
                    shape = CinematicGlass.DrawerShape,
                ),
                focusedBorder = Border(
                    border = BorderStroke(CinematicGlass.FocusRimWidth, Color.White),
                    shape = CinematicGlass.DrawerShape,
                ),
            ),
            glow = ClickableSurfaceDefaults.glow(focusedGlow = Glow.None),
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
                        text = "Unable to Load Catalog",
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
