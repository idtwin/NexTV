package com.nextv.feature.vod

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.BookmarkAdded
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircleOutline
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PlayCircleOutline
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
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
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Glow
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import coil3.compose.AsyncImagePainter
import com.nextv.data.db.entity.vodEpisodeWatchlistKey
import com.nextv.data.metadata.WatchTrackingKeys
import com.nextv.player.PlaybackRequest
import com.nextv.player.ui.NexTVCinemaCurtain
import com.nextv.ui.components.EditorialUnderlineTabs
import com.nextv.ui.components.MinimalFilterMenuOption
import com.nextv.ui.components.LocalPlaybackReturnTick
import com.nextv.ui.components.MinimalFilterMenuDialog
import com.nextv.ui.components.launchYouTubeTrailer
import com.nextv.ui.components.rememberHdBackdropImageRequest
import com.nextv.ui.components.NexTVAsyncImage
import com.nextv.ui.theme.CinematicGlass
import com.nextv.ui.theme.CinematicGlassPillButton
import com.nextv.ui.theme.CinematicPrimaryPillButton
import com.nextv.ui.theme.NexTVAmber
import com.nextv.ui.theme.NexTVLiveRed
import com.nextv.ui.theme.appleTvFocusBloom

private val ObsidianBg = Color(0xFF08090C)
private val NeutralSurface = Color(0xFF101216)
private val NeutralSurfaceElevated = Color(0xFF181B21)
private val NeutralGlassFill = Color(0x14FFFFFF)
private val NeutralGlassFillFocused = Color(0x2BFFFFFF)
private val NeutralHairline = Color(0x1FFFFFFF)
private val NeutralHairlineButton = Color(0x26FFFFFF)
private val TextCrispWhite = Color(0xFFF2F4F7)
private val TextMetaGrey = Color(0xFFB8BDC7)
private val TextMutedGrey = Color(0xFF7D8390)
private val SectionHairline = Color(0x16FFFFFF)
private val SectionLabelGrey = Color(0xFF8E94A0)

private enum class SeriesDetailTab(val label: String) {
    EPISODES("Episodes"),
    YOU_MAY_ALSO_LIKE("You May Also Like"),
    EXTRAS("Extras"),
}

private data class ReadingDialogPayload(
    val title: String,
    val subtitle: String?,
    val body: String,
)

internal enum class DetailFocusedAction {
    START_OVER,
    SOURCES,
    WATCHLIST,
    FAVORITE,
    TRAILER,
    WATCHED,
}

internal fun resolveDetailActionHint(
    focusedAction: DetailFocusedAction?,
    isSeries: Boolean,
    isInWatchlist: Boolean,
    isFavorited: Boolean,
    isWatched: Boolean = false,
): String? = when (focusedAction) {
    null -> null
    DetailFocusedAction.START_OVER -> "Start Over"
    DetailFocusedAction.SOURCES -> "Choose Source"
    DetailFocusedAction.WATCHLIST -> when {
        isSeries && isInWatchlist -> "Remove Series from Watchlist"
        isSeries -> "Add Series to Watchlist"
        isInWatchlist -> "Remove from Watchlist"
        else -> "Add to Watchlist"
    }
    DetailFocusedAction.FAVORITE -> if (isFavorited) "Favorited" else "Favorite"
    DetailFocusedAction.TRAILER -> "Watch Trailer"
    DetailFocusedAction.WATCHED -> if (isWatched) "Watched" else "Mark Watched"
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun VodDetailScreen(
    contentFocusRequester: FocusRequester,
    railFocusRequester: FocusRequester,
    onNavigateBack: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenVodDetail: (tmdbId: Long, mediaType: String) -> Unit = { _, _ -> },
    onLaunchPlayback: (PlaybackRequest) -> Unit,
    viewModel: VodDetailViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val detailListState = rememberLazyListState()
    val playButtonRequester = remember { FocusRequester() }
    val sourcesButtonRequester = remember { FocusRequester() }
    val errorActionRequester = remember { FocusRequester() }
    val episodeRequesters = remember { mutableMapOf<Long, FocusRequester>() }
    val seasonTabRequesters = remember { mutableMapOf<Int, FocusRequester>() }
    val castRequesters = remember { mutableMapOf<Long, FocusRequester>() }
    var lastPickerTriggerRequester by remember { mutableStateOf(sourcesButtonRequester) }
    var wasPickerOpen by remember { mutableStateOf(false) }
    var episodeMenuTarget by remember { mutableStateOf<VodEpisodeUi?>(null) }
    var readingDialogPayload by remember { mutableStateOf<ReadingDialogPayload?>(null) }
    var selectedSeriesTab by remember { mutableStateOf(SeriesDetailTab.EPISODES) }
    var lastMenuTriggerRequester by remember { mutableStateOf<FocusRequester?>(null) }
    var wasEpisodeMenuOpen by remember { mutableStateOf(false) }
    var wasReadingDialogOpen by remember { mutableStateOf(false) }
    var lastCastTriggerRequester by remember { mutableStateOf<FocusRequester?>(null) }
    var lastRestorableRequester by remember { mutableStateOf<FocusRequester?>(null) }
    var lastFocusedEpisodeId by remember { mutableStateOf<Long?>(null) }
    var wasFilmographyOpen by remember { mutableStateOf(false) }
    var showLoadingBackButton by remember { mutableStateOf(false) }
    val moreDescriptionRequester = remember { FocusRequester() }
    var isResumed by remember {
        mutableStateOf(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
    }
    var resumeFocusTrigger by remember { mutableIntStateOf(0) }
    val playbackReturnTick = LocalPlaybackReturnTick.current
    var playButtonAttached by remember { mutableStateOf(false) }
    var lastFocusedDetailKey by remember { mutableStateOf<String?>(null) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> {
                    isResumed = true
                    if (lastFocusedDetailKey != null) {
                        resumeFocusTrigger++
                    }
                }
                Lifecycle.Event.ON_PAUSE -> isResumed = false
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val isScrolledBelowFold by remember {
        derivedStateOf {
            detailListState.firstVisibleItemIndex > 0 || detailListState.firstVisibleItemScrollOffset > 120
        }
    }
    val scrolledBackdropDim by animateFloatAsState(
        targetValue = if (isScrolledBelowFold) 0.84f else 0f,
        animationSpec = tween(durationMillis = 240),
        label = "detailBackdropDim",
    )

    val isOverlayActive = uiState.streamPicker.isOpen ||
        episodeMenuTarget != null ||
        readingDialogPayload != null ||
        uiState.smartPlayCurtain != null ||
        uiState.actorFilmography.isOpen

    LaunchedEffect(uiState.pendingPlaybackRequest) {
        val request = uiState.pendingPlaybackRequest ?: return@LaunchedEffect
        onLaunchPlayback(request)
        viewModel.consumePlaybackRequest()
    }

    LaunchedEffect(
        uiState.detail?.tmdbId,
        uiState.detail?.mediaType,
        uiState.isLoadingDetail,
        playButtonAttached,
        isOverlayActive,
    ) {
        val detail = uiState.detail ?: return@LaunchedEffect
        if (uiState.isLoadingDetail || isOverlayActive || !playButtonAttached) return@LaunchedEffect
        val key = "${detail.mediaType}:${detail.tmdbId}"
        if (lastFocusedDetailKey == key) return@LaunchedEffect
        for (attempt in 0 until 8) {
            withFrameNanos { }
            if (runCatching { playButtonRequester.requestFocus() }.getOrElse { false }) {
                lastFocusedDetailKey = key
                break
            }
        }
    }

    LaunchedEffect(uiState.isLoadingDetail) {
        if (uiState.isLoadingDetail) {
            showLoadingBackButton = false
            kotlinx.coroutines.delay(3_000L)
            showLoadingBackButton = true
        } else {
            showLoadingBackButton = false
        }
    }

    LaunchedEffect(resumeFocusTrigger, playbackReturnTick, isOverlayActive) {
        if ((resumeFocusTrigger <= 0 && playbackReturnTick <= 0) ||
            isOverlayActive ||
            uiState.isLoadingDetail ||
            uiState.detail == null
        ) {
            return@LaunchedEffect
        }
        for (attempt in 0 until 6) {
            withFrameNanos { }
            val epTarget = lastFocusedEpisodeId?.let { episodeRequesters[it] }
            val focusedTarget = when {
                epTarget != null && runCatching { epTarget.requestFocus() }.getOrElse { false } -> true
                lastRestorableRequester != null &&
                    runCatching { lastRestorableRequester!!.requestFocus() }.getOrElse { false } -> true
                runCatching { playButtonRequester.requestFocus() }.getOrElse { false } -> true
                else -> false
            }
            if (focusedTarget) break
            if (attempt == 2 && lastFocusedEpisodeId == null) {
                runCatching { detailListState.scrollToItem(0) }
            }
        }
    }

    LaunchedEffect(uiState.errorMessage, uiState.detail, uiState.isLoadingDetail) {
        if (uiState.detail == null && !uiState.isLoadingDetail && uiState.errorMessage != null) {
            for (attempt in 0 until 4) {
                withFrameNanos { }
                if (runCatching { errorActionRequester.requestFocus() }.getOrElse { false }) break
            }
        }
    }

    LaunchedEffect(uiState.streamPicker.isOpen) {
        val isOpen = uiState.streamPicker.isOpen
        if (wasPickerOpen && !isOpen) {
            for (attempt in 0 until 6) {
                withFrameNanos { }
                if (runCatching { lastPickerTriggerRequester.requestFocus() }.getOrElse { false }) break
                if (runCatching { playButtonRequester.requestFocus() }.getOrElse { false }) break
            }
        }
        wasPickerOpen = isOpen
    }

    LaunchedEffect(episodeMenuTarget) {
        val isOpen = episodeMenuTarget != null
        if (wasEpisodeMenuOpen && !isOpen && !isOverlayActive) {
            for (attempt in 0 until 6) {
                withFrameNanos { }
                if (runCatching { (lastMenuTriggerRequester ?: playButtonRequester).requestFocus() }.getOrElse { false }) break
                if (runCatching { playButtonRequester.requestFocus() }.getOrElse { false }) break
            }
        }
        wasEpisodeMenuOpen = isOpen
    }

    LaunchedEffect(readingDialogPayload) {
        val isOpen = readingDialogPayload != null
        if (wasReadingDialogOpen && !isOpen && !isOverlayActive) {
            for (attempt in 0 until 6) {
                withFrameNanos { }
                if (runCatching { moreDescriptionRequester.requestFocus() }.getOrElse { false }) break
                if (runCatching { playButtonRequester.requestFocus() }.getOrElse { false }) break
            }
        }
        wasReadingDialogOpen = isOpen
    }

    LaunchedEffect(uiState.actorFilmography.isOpen) {
        val isOpen = uiState.actorFilmography.isOpen
        if (wasFilmographyOpen && !isOpen && !uiState.streamPicker.isOpen && uiState.smartPlayCurtain == null) {
            for (attempt in 0 until 6) {
                withFrameNanos { }
                if (runCatching { (lastCastTriggerRequester ?: playButtonRequester).requestFocus() }.getOrElse { false }) break
                if (runCatching { playButtonRequester.requestFocus() }.getOrElse { false }) break
            }
        }
        wasFilmographyOpen = isOpen
    }

    LaunchedEffect(uiState.statusMessage) {
        if (uiState.statusMessage != null) {
            kotlinx.coroutines.delay(3_200L)
            viewModel.clearStatusMessage()
        }
    }

    BackHandler(enabled = !isOverlayActive) {
        onNavigateBack()
    }
    BackHandler(enabled = uiState.smartPlayCurtain != null) {
        viewModel.cancelSmartPlay()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianBg)
            .onPreviewKeyEvent { keyEvent ->
                if (!isOverlayActive &&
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
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        Text(
                            text = "Loading title details...",
                            style = MaterialTheme.typography.titleMedium,
                            color = TextMetaGrey,
                        )
                        if (showLoadingBackButton) {
                            DetailGlassButton(
                                label = "Back",
                                icon = null,
                                modifier = Modifier
                                    .then(
                                        if (isResumed) Modifier.focusRequester(contentFocusRequester) else Modifier,
                                    )
                                    .focusProperties { left = FocusRequester.Cancel },
                                onClick = onNavigateBack,
                            )
                        }
                    }
                }
            }

            uiState.errorMessage != null && uiState.detail == null -> {
                VodDetailErrorPane(
                    message = uiState.errorMessage.orEmpty(),
                    needsTmdbSetup = uiState.needsTmdbSetup,
                    contentFocusRequester = errorActionRequester,
                    sharedFocusRequester = if (isResumed) contentFocusRequester else null,
                    onAction = if (uiState.needsTmdbSetup) onOpenSettings else viewModel::retryLoad,
                    onNavigateBack = onNavigateBack,
                )
            }

            uiState.detail != null -> {
                val detail = uiState.detail!!
                if (detail.mediaType == "tv") {
                    SeriesDetailPinnedStage(
                        uiState = uiState,
                        detail = detail,
                        selectedTab = selectedSeriesTab,
                        onSelectTab = { selectedSeriesTab = it },
                        isOverlayActive = isOverlayActive,
                        isResumed = isResumed,
                        contentFocusRequester = contentFocusRequester,
                        playButtonRequester = playButtonRequester,
                        sourcesButtonRequester = sourcesButtonRequester,
                        moreDescriptionRequester = moreDescriptionRequester,
                        seasonPillRequesters = seasonTabRequesters,
                        episodeRequesters = episodeRequesters,
                        lastFocusedEpisodeId = lastFocusedEpisodeId,
                        onPlayButtonAttached = { playButtonAttached = true },
                        onFocusTracked = { requester, epId ->
                            lastFocusedEpisodeId = epId
                            lastRestorableRequester = requester
                        },
                        onPlayPrimary = {
                            lastFocusedEpisodeId = null
                            lastPickerTriggerRequester = playButtonRequester
                            lastRestorableRequester = playButtonRequester
                            viewModel.smartPlayPrimary()
                        },
                        onStartOverPrimary = {
                            lastFocusedEpisodeId = null
                            lastPickerTriggerRequester = playButtonRequester
                            lastRestorableRequester = playButtonRequester
                            viewModel.startOverPrimary()
                        },
                        onOpenSources = {
                            lastFocusedEpisodeId = null
                            lastPickerTriggerRequester = sourcesButtonRequester
                            lastRestorableRequester = sourcesButtonRequester
                            viewModel.findStreamsPrimary()
                        },
                        onToggleWatchlist = viewModel::toggleWatchlist,
                        onToggleFavorite = viewModel::toggleFavorite,
                        onWatchTrailer = { key ->
                            launchYouTubeTrailer(
                                context = context,
                                youtubeKey = key,
                                onUnavailable = { message -> viewModel.showStatusMessage(message) },
                            )
                        },
                        onOpenMoreDescription = { payload -> readingDialogPayload = payload },
                        onSelectSeason = { seasonNumber -> viewModel.selectSeason(seasonNumber) },
                        onEpisodeFocused = { episode ->
                            viewModel.onEpisodeFocused(episode)
                        },
                        onEpisodeClick = { episode, requester ->
                            lastFocusedEpisodeId = episode.id
                            lastPickerTriggerRequester = requester
                            lastRestorableRequester = requester
                            viewModel.smartPlayEpisode(episode)
                        },
                        onEpisodeOptions = { episode, requester ->
                            lastFocusedEpisodeId = episode.id
                            lastMenuTriggerRequester = requester
                            lastPickerTriggerRequester = requester
                            lastRestorableRequester = requester
                            episodeMenuTarget = episode
                        },
                        onOpenVodDetail = onOpenVodDetail,
                    )
                } else {
                    // 1. Edge-to-edge Backdrop Layer (zero boxing, 100% full-bleed)
                    Box(modifier = Modifier.fillMaxSize()) {
                        val backdropRequest = rememberHdBackdropImageRequest(detail.backdropUrl)
                        if (backdropRequest != null) {
                            AsyncImage(
                                model = backdropRequest,
                                contentDescription = detail.title,
                                contentScale = ContentScale.Crop,
                                filterQuality = FilterQuality.High,
                                alignment = Alignment.TopEnd,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .fillMaxHeight(0.84f)
                                    .align(Alignment.TopEnd),
                            )
                        }

                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(
                                    Brush.horizontalGradient(
                                        0.0f to ObsidianBg,
                                        0.32f to ObsidianBg.copy(alpha = 0.96f),
                                        0.52f to ObsidianBg.copy(alpha = 0.72f),
                                        0.72f to ObsidianBg.copy(alpha = 0.18f),
                                        1.0f to Color.Transparent,
                                    ),
                                ),
                        )

                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(
                                    Brush.verticalGradient(
                                        0.0f to ObsidianBg.copy(alpha = 0.22f),
                                        0.42f to Color.Transparent,
                                        0.58f to ObsidianBg.copy(alpha = 0.68f),
                                        0.74f to ObsidianBg.copy(alpha = 0.96f),
                                        0.84f to ObsidianBg,
                                        1.0f to ObsidianBg,
                                    ),
                                ),
                        )

                        if (scrolledBackdropDim > 0f) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(ObsidianBg.copy(alpha = scrolledBackdropDim)),
                            )
                        }
                    }

                    // 2. Scrollable Movie Hero + Cast & Crew + Collection + More Like This
                    val collection = uiState.collection?.takeIf { it.parts.size >= 2 }

                    LazyColumn(
                        state = detailListState,
                        modifier = Modifier
                            .fillMaxSize()
                            .focusProperties { canFocus = !isOverlayActive },
                        contentPadding = PaddingValues(
                            start = 48.dp,
                            end = 48.dp,
                            top = 36.dp,
                            bottom = 44.dp,
                        ),
                        verticalArrangement = Arrangement.spacedBy(26.dp),
                    ) {
                        item(key = "detail_hero_stage") {
                            var overviewOverflows by remember(detail.overview) { mutableStateOf(false) }
                            val showMoreBtn = overviewOverflows || detail.overview.length > 180
                            var focusedMovieAction by remember { mutableStateOf<DetailFocusedAction?>(null) }

                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 4.dp, bottom = 8.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                if (!detail.networkLabel.isNullOrBlank()) {
                                    Text(
                                        text = detail.networkLabel.uppercase(),
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontSize = 11.sp,
                                            letterSpacing = 1.6.sp,
                                            fontWeight = FontWeight.SemiBold,
                                        ),
                                        color = Color(0xFFA8AEBA),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }

                                DetailTitleOrClearLogo(
                                    title = detail.title,
                                    clearLogoUrl = detail.clearLogoUrl,
                                )

                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    if (!detail.contentRating.isNullOrBlank()) {
                                        ContentRatingBadge(rating = detail.contentRating)
                                    }
                                    val metadataParts = buildList {
                                        detail.releaseYear?.takeIf { it.isNotBlank() }?.let(::add)
                                        detail.ratingLabel?.takeIf { it.isNotBlank() }?.let(::add)
                                        detail.durationOrSeasonsLabel?.takeIf { it.isNotBlank() }?.let(::add)
                                        detail.genres.take(3).joinToString(", ").takeIf { it.isNotBlank() }?.let(::add)
                                    }
                                    if (metadataParts.isNotEmpty()) {
                                        Text(
                                            text = metadataParts.joinToString("  •  "),
                                            style = MaterialTheme.typography.bodyMedium.copy(
                                                fontSize = 14.sp,
                                                letterSpacing = 0.2.sp,
                                            ),
                                            color = TextMetaGrey,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }

                                if (!detail.directorOrCreatorLabel.isNullOrBlank()) {
                                    Text(
                                        text = detail.directorOrCreatorLabel,
                                        style = MaterialTheme.typography.bodySmall.copy(
                                            fontSize = 13.sp,
                                            letterSpacing = 0.1.sp,
                                        ),
                                        color = SectionLabelGrey,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }

                                Column(
                                    modifier = Modifier.widthIn(max = 520.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Text(
                                        text = detail.overview,
                                        style = MaterialTheme.typography.bodyLarge.copy(
                                            fontSize = 14.5.sp,
                                            lineHeight = 21.sp,
                                        ),
                                        color = TextCrispWhite.copy(alpha = 0.92f),
                                        maxLines = 3,
                                        overflow = TextOverflow.Ellipsis,
                                        onTextLayout = { layout ->
                                            overviewOverflows = layout.hasVisualOverflow
                                        },
                                    )
                                    if (showMoreBtn) {
                                        InlineMoreChip(
                                            modifier = Modifier
                                                .focusRequester(moreDescriptionRequester)
                                                .focusProperties {
                                                    left = FocusRequester.Cancel
                                                    up = FocusRequester.Cancel
                                                    down = playButtonRequester
                                                },
                                            onClick = {
                                                readingDialogPayload = ReadingDialogPayload(
                                                    title = detail.title,
                                                    subtitle = listOfNotNull(
                                                        detail.releaseYear,
                                                        detail.contentRating,
                                                        detail.durationOrSeasonsLabel,
                                                    ).joinToString(" • ").ifBlank { null },
                                                    body = detail.overview,
                                                )
                                            },
                                        )
                                    }
                                }

                                Spacer(modifier = Modifier.height(4.dp))

                                Row(
                                    modifier = Modifier.focusGroup(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    DetailPrimaryPlayButton(
                                        label = uiState.primaryCtaLabel,
                                        modifier = Modifier
                                            .onGloballyPositioned { playButtonAttached = true }
                                            .then(
                                                if (isResumed && lastFocusedEpisodeId == null) {
                                                    Modifier.focusRequester(contentFocusRequester)
                                                } else {
                                                    Modifier
                                                },
                                            )
                                            .focusRequester(playButtonRequester)
                                            .focusProperties {
                                                left = FocusRequester.Cancel
                                                up = if (showMoreBtn) moreDescriptionRequester else FocusRequester.Cancel
                                            }
                                            .onFocusChanged { focusState ->
                                                if (focusState.isFocused) {
                                                    focusedMovieAction = null
                                                    lastFocusedEpisodeId = null
                                                    lastRestorableRequester = playButtonRequester
                                                }
                                            },
                                        onClick = {
                                            lastFocusedEpisodeId = null
                                            lastPickerTriggerRequester = playButtonRequester
                                            lastRestorableRequester = playButtonRequester
                                            viewModel.smartPlayPrimary()
                                        },
                                    )

                                    if (uiState.movieResumePositionMs > 0L) {
                                        DetailIconButton(
                                            icon = Icons.Rounded.RestartAlt,
                                            contentDescription = "Start Over",
                                            modifier = Modifier
                                                .focusProperties {
                                                    up = if (showMoreBtn) moreDescriptionRequester else FocusRequester.Cancel
                                                }
                                                .onFocusChanged { if (it.isFocused) focusedMovieAction = DetailFocusedAction.START_OVER },
                                            onClick = {
                                                lastFocusedEpisodeId = null
                                                lastPickerTriggerRequester = playButtonRequester
                                                viewModel.startOverPrimary()
                                            },
                                        )
                                    }

                                    DetailIconButton(
                                        icon = Icons.Rounded.Tune,
                                        contentDescription = "Sources",
                                        modifier = Modifier
                                            .focusRequester(sourcesButtonRequester)
                                            .focusProperties {
                                                up = if (showMoreBtn) moreDescriptionRequester else FocusRequester.Cancel
                                            }
                                            .onFocusChanged { focusState ->
                                                if (focusState.isFocused) {
                                                    focusedMovieAction = DetailFocusedAction.SOURCES
                                                    lastFocusedEpisodeId = null
                                                    lastRestorableRequester = sourcesButtonRequester
                                                }
                                            },
                                        onClick = {
                                            lastFocusedEpisodeId = null
                                            lastPickerTriggerRequester = sourcesButtonRequester
                                            lastRestorableRequester = sourcesButtonRequester
                                            viewModel.findStreamsPrimary()
                                        },
                                    )

                                    DetailIconButton(
                                        icon = if (uiState.isInWatchlist) Icons.Rounded.BookmarkAdded else Icons.Rounded.Add,
                                        contentDescription = if (uiState.isInWatchlist) "Remove from Watchlist" else "Add to Watchlist",
                                        isSelected = uiState.isInWatchlist,
                                        modifier = Modifier
                                            .focusProperties {
                                                up = if (showMoreBtn) moreDescriptionRequester else FocusRequester.Cancel
                                            }
                                            .onFocusChanged {
                                                if (it.isFocused) {
                                                    focusedMovieAction = DetailFocusedAction.WATCHLIST
                                                }
                                            },
                                        onClick = viewModel::toggleWatchlist,
                                    )

                                    DetailIconButton(
                                        icon = if (uiState.isFavorited) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                                        contentDescription = if (uiState.isFavorited) "Favorited" else "Favorite",
                                        isSelected = uiState.isFavorited,
                                        activeTint = NexTVAmber,
                                        modifier = Modifier
                                            .focusProperties {
                                                up = if (showMoreBtn) moreDescriptionRequester else FocusRequester.Cancel
                                            }
                                            .onFocusChanged {
                                                if (it.isFocused) {
                                                    focusedMovieAction = DetailFocusedAction.FAVORITE
                                                }
                                            },
                                        onClick = viewModel::toggleFavorite,
                                    )

                                    val trailerKey = detail.trailerKey
                                    if (!trailerKey.isNullOrBlank()) {
                                        DetailIconButton(
                                            icon = Icons.Rounded.PlayCircleOutline,
                                            contentDescription = "Trailer",
                                            modifier = Modifier
                                                .focusProperties {
                                                    up = if (showMoreBtn) moreDescriptionRequester else FocusRequester.Cancel
                                                }
                                                .onFocusChanged { if (it.isFocused) focusedMovieAction = DetailFocusedAction.TRAILER },
                                            onClick = {
                                                launchYouTubeTrailer(
                                                    context = context,
                                                    youtubeKey = trailerKey,
                                                    onUnavailable = { message -> viewModel.showStatusMessage(message) },
                                                )
                                            },
                                        )
                                    }

                                    if (detail.tmdbId > 0L) {
                                        DetailIconButton(
                                            icon = if (uiState.isWatched) Icons.Rounded.Check else Icons.Rounded.CheckCircleOutline,
                                            contentDescription = if (uiState.isWatched) "Watched" else "Mark Watched",
                                            isSelected = uiState.isWatched,
                                            modifier = Modifier
                                                .focusProperties {
                                                    up = if (showMoreBtn) moreDescriptionRequester else FocusRequester.Cancel
                                                }
                                                .onFocusChanged {
                                                    if (it.isFocused) {
                                                        focusedMovieAction = DetailFocusedAction.WATCHED
                                                    }
                                                },
                                            onClick = viewModel::toggleMovieWatched,
                                        )
                                    }

                                    val movieHintText = resolveDetailActionHint(
                                        focusedAction = focusedMovieAction,
                                        isSeries = false,
                                        isInWatchlist = uiState.isInWatchlist,
                                        isFavorited = uiState.isFavorited,
                                        isWatched = uiState.isWatched,
                                    )
                                    if (!movieHintText.isNullOrBlank()) {
                                        Text(
                                            text = movieHintText,
                                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.5.sp),
                                            color = TextMetaGrey,
                                            maxLines = 1,
                                            modifier = Modifier.padding(start = 6.dp),
                                        )
                                    }
                                }
                            }
                        }

                        // 1. CAST & CREW circular portrait shelf
                        if (detail.cast.isNotEmpty()) {
                            item(key = "detail_cast_crew") {
                                DetailBelowFoldSection(title = "CAST & CREW") {
                                    val castRowState = rememberLazyListState()
                                    LazyRow(
                                        state = castRowState,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .focusGroup(),
                                        horizontalArrangement = Arrangement.spacedBy(20.dp),
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
                                    ) {
                                        itemsIndexed(
                                            items = detail.cast,
                                            key = { _, member -> member.id },
                                        ) { index, member ->
                                            val memberRequester = castRequesters.getOrPut(member.id) { FocusRequester() }
                                            CastMemberPortraitCard(
                                                member = member,
                                                modifier = Modifier
                                                    .focusRequester(memberRequester)
                                                    .focusProperties {
                                                        if (index == 0) left = FocusRequester.Cancel
                                                    },
                                                onClick = {
                                                    lastCastTriggerRequester = memberRequester
                                                    lastRestorableRequester = memberRequester
                                                    viewModel.openActorFilmography(member)
                                                },
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        // 2. Franchise / Collection Shelf (Movies with 2+ parts sorted chronologically)
                        if (collection != null) {
                            item(key = "detail_collection_${collection.id}") {
                                DetailBelowFoldSection(title = collection.name.uppercase()) {
                                    LazyRow(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .focusGroup(),
                                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
                                    ) {
                                        itemsIndexed(
                                            items = collection.parts,
                                            key = { _, part -> "col:${part.tmdbId}" },
                                        ) { index, part ->
                                            val partRequester = remember(part.tmdbId) { FocusRequester() }
                                            val isPartWatched = WatchTrackingKeys.movieKey(part.tmdbId) in uiState.watchedKeys
                                            DetailShelfPosterCard(
                                                item = part,
                                                isWatched = isPartWatched,
                                                modifier = Modifier
                                                    .focusRequester(partRequester)
                                                    .focusProperties {
                                                        if (index == 0) left = FocusRequester.Cancel
                                                    },
                                                onClick = {
                                                    lastRestorableRequester = partRequester
                                                    onOpenVodDetail(part.tmdbId, "movie")
                                                },
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        // 3. MORE LIKE THIS Poster Shelf
                        if (detail.moreLikeThis.isNotEmpty()) {
                            item(key = "detail_more_like_this") {
                                DetailBelowFoldSection(title = "MORE LIKE THIS") {
                                    LazyRow(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .focusGroup(),
                                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
                                    ) {
                                        itemsIndexed(
                                            items = detail.moreLikeThis,
                                            key = { _, item -> "mlt:${item.mediaType}:${item.tmdbId}" },
                                        ) { index, item ->
                                            val itemRequester = remember(item.mediaType, item.tmdbId) { FocusRequester() }
                                            val watchedKey = if (item.mediaType == "tv") {
                                                WatchTrackingKeys.seriesKey(item.tmdbId)
                                            } else {
                                                WatchTrackingKeys.movieKey(item.tmdbId)
                                            }
                                            val isItemWatched = watchedKey in uiState.watchedKeys
                                            DetailShelfPosterCard(
                                                item = item,
                                                isWatched = isItemWatched,
                                                modifier = Modifier
                                                    .focusRequester(itemRequester)
                                                    .focusProperties {
                                                        if (index == 0) left = FocusRequester.Cancel
                                                    },
                                                onClick = {
                                                    lastRestorableRequester = itemRequester
                                                    onOpenVodDetail(item.tmdbId, item.mediaType)
                                                },
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Full Synopsis Reading Dialog (More)
        readingDialogPayload?.let { payload ->
            ObsidianReadingDialog(
                payload = payload,
                onDismiss = { readingDialogPayload = null },
            )
        }

        // Episode Long-Press / Menu Options Overlay
        episodeMenuTarget?.let { episode ->
            val detail = uiState.detail
            val isEpWatched = detail != null && WatchTrackingKeys.episodeKey(
                tmdbId = detail.tmdbId,
                season = episode.seasonNumber,
                episode = episode.episodeNumber,
            ) in uiState.watchedEpisodeKeys
            val epSuffix = ":s${episode.seasonNumber}:e${episode.episodeNumber}"
            val isEpInWatchlist = detail != null &&
                detail.mediaType == "tv" &&
                uiState.savedEpisodeWatchlistKeys.any { it.endsWith(epSuffix) }
            val epResumeMs = uiState.episodeProgressMs[episode.seasonNumber to episode.episodeNumber] ?: 0L
            EpisodeOptionsDialog(
                episode = episode,
                isWatched = isEpWatched,
                isEpisodeInWatchlist = isEpInWatchlist,
                hasResumeProgress = epResumeMs > 0L,
                showWatchedAction = detail != null && detail.tmdbId > 0L,
                showEpisodeWatchlistAction = detail != null && detail.mediaType == "tv",
                onPlayBestSource = {
                    episodeMenuTarget = null
                    viewModel.smartPlayEpisode(episode)
                },
                onStartOver = {
                    episodeMenuTarget = null
                    viewModel.smartPlayEpisode(episode, startFromBeginning = true)
                },
                onChooseSource = {
                    episodeMenuTarget = null
                    viewModel.findStreamsForEpisode(episode)
                },
                onReadDescription = {
                    episodeMenuTarget = null
                    readingDialogPayload = ReadingDialogPayload(
                        title = "S${episode.seasonNumber} E${episode.episodeNumber} • ${episode.name}",
                        subtitle = listOfNotNull(
                            episode.runtimeMinutes?.let { "${it}m" },
                            episode.airDate,
                        ).joinToString(" • ").ifBlank { null },
                        body = episode.overview,
                    )
                },
                onToggleWatched = {
                    viewModel.toggleEpisodeWatched(episode)
                    episodeMenuTarget = null
                },
                onToggleEpisodeWatchlist = {
                    viewModel.toggleEpisodeWatchlist(episode)
                    episodeMenuTarget = null
                },
                onDismiss = { episodeMenuTarget = null },
            )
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

        if (uiState.actorFilmography.isOpen) {
            ActorFilmographyOverlay(
                state = uiState.actorFilmography,
                watchedKeys = uiState.watchedKeys,
                onSelectFilter = viewModel::selectActorFilmographyFilter,
                onOpenVodDetail = { nextTmdbId, nextMediaType ->
                    viewModel.closeActorFilmography()
                    onOpenVodDetail(nextTmdbId, nextMediaType)
                },
                onClose = viewModel::closeActorFilmography,
            )
        }

        uiState.statusMessage?.let { message ->
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 26.dp)
                    .clip(CinematicGlass.ButtonShape)
                    .background(Color(0xEB121418))
                    .border(
                        CinematicGlass.TopLitGlassStrokeWidth,
                        CinematicGlass.TopLitGlassBorderStrongBrush,
                        CinematicGlass.ButtonShape,
                    )
                    .padding(horizontal = 18.dp, vertical = 10.dp),
            ) {
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextCrispWhite,
                    maxLines = 1,
                )
            }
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
private fun SeriesDetailPinnedStage(
    uiState: VodDetailUiState,
    detail: VodDetailContent,
    selectedTab: SeriesDetailTab,
    onSelectTab: (SeriesDetailTab) -> Unit,
    isOverlayActive: Boolean,
    isResumed: Boolean,
    contentFocusRequester: FocusRequester,
    playButtonRequester: FocusRequester,
    sourcesButtonRequester: FocusRequester,
    moreDescriptionRequester: FocusRequester,
    seasonPillRequesters: MutableMap<Int, FocusRequester>,
    episodeRequesters: MutableMap<Long, FocusRequester>,
    lastFocusedEpisodeId: Long?,
    onPlayButtonAttached: () -> Unit,
    onFocusTracked: (FocusRequester, Long?) -> Unit,
    onPlayPrimary: () -> Unit,
    onStartOverPrimary: () -> Unit,
    onOpenSources: () -> Unit,
    onToggleWatchlist: () -> Unit,
    onToggleFavorite: () -> Unit,
    onWatchTrailer: (String) -> Unit,
    onOpenMoreDescription: (ReadingDialogPayload) -> Unit,
    onSelectSeason: (Int) -> Unit,
    onEpisodeFocused: (VodEpisodeUi) -> Unit,
    onEpisodeClick: (VodEpisodeUi, FocusRequester) -> Unit,
    onEpisodeOptions: (VodEpisodeUi, FocusRequester) -> Unit,
    onOpenVodDetail: (Long, String) -> Unit,
) {
    val activeEpisode = uiState.activePreviewEpisode
    val tabRequesters = remember {
        SeriesDetailTab.entries.associateWith { FocusRequester() }
    }
    val activeTabRequester = tabRequesters[selectedTab] ?: remember { FocusRequester() }
    val firstShelfItemRequester = remember { FocusRequester() }
    val episodesRowState = rememberLazyListState()
    val seasonRowState = rememberLazyListState()
    val similarRowState = rememberLazyListState()
    val extrasRowState = rememberLazyListState()
    var focusedAction by remember { mutableStateOf<DetailFocusedAction?>(null) }

    val showInlineSeasonPills = selectedTab == SeriesDetailTab.EPISODES && detail.seasons.isNotEmpty()
    val activeSeasonPillRequester: FocusRequester? = if (showInlineSeasonPills) {
        val activeSeason = uiState.selectedSeasonNumber.takeIf { s -> detail.seasons.any { it.seasonNumber == s } }
            ?: detail.seasons.first().seasonNumber
        seasonPillRequesters.getOrPut(activeSeason) { FocusRequester() }
    } else {
        null
    }

    LaunchedEffect(uiState.selectedSeasonNumber, detail.seasons.size, selectedTab) {
        if (!showInlineSeasonPills) return@LaunchedEffect
        val activeIdx = detail.seasons.indexOfFirst { it.seasonNumber == uiState.selectedSeasonNumber }
        if (activeIdx >= 0) {
            runCatching { seasonRowState.animateScrollToItem(activeIdx) }
        }
    }

    val heroBackdropUrl = activeEpisode?.stillUrl?.takeIf { it.isNotBlank() }
        ?: detail.backdropUrl

    val descriptionText = activeEpisode?.overview?.takeIf { it.isNotBlank() }
        ?: detail.overview
    val hasVisualTextKey = "${activeEpisode?.id ?: -1}:$descriptionText"
    var descOverflows by remember(hasVisualTextKey) { mutableStateOf(false) }
    val showMoreButton = descOverflows || descriptionText.length > 155

    val hasLowerShelfItems = when (selectedTab) {
        SeriesDetailTab.EPISODES -> !uiState.isLoadingEpisodes && uiState.episodes.isNotEmpty()
        SeriesDetailTab.YOU_MAY_ALSO_LIKE -> detail.moreLikeThis.isNotEmpty()
        SeriesDetailTab.EXTRAS -> detail.extras.isNotEmpty()
    }

    fun resolveEpisodesShelfDownTarget(): FocusRequester {
        val visibleKeys = episodesRowState.layoutInfo.visibleItemsInfo.map { it.key as? String ?: "" }
        if (lastFocusedEpisodeId != null) {
            val match = uiState.episodes.firstOrNull { it.id == lastFocusedEpisodeId }
            if (match != null && "${match.seasonNumber}:${match.episodeNumber}:${match.id}" in visibleKeys) {
                episodeRequesters[match.id]?.let { return it }
            }
        }
        for (vk in visibleKeys) {
            val id = vk.substringAfterLast(':').toLongOrNull()
            if (id != null) {
                episodeRequesters[id]?.let { return it }
            }
        }
        return firstShelfItemRequester
    }

    Box(modifier = Modifier.fillMaxSize()) {
        // 1. Pinned Full-Bleed Backdrop anchored on the right behind a left-side obsidian gradient scrim
        val backdropRequest = rememberHdBackdropImageRequest(heroBackdropUrl ?: detail.backdropUrl)
        if (backdropRequest != null) {
            AsyncImage(
                model = backdropRequest,
                contentDescription = detail.title,
                contentScale = ContentScale.Crop,
                filterQuality = FilterQuality.High,
                alignment = Alignment.TopEnd,
                modifier = Modifier
                    .fillMaxWidth()
                    .fillMaxHeight()
                    .align(Alignment.TopEnd),
            )
        }

        // Smooth left-side dark gradient scrim keeping right backdrop rich while left hero column stays razor sharp
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.horizontalGradient(
                        0.0f to ObsidianBg,
                        0.32f to ObsidianBg.copy(alpha = 0.96f),
                        0.50f to ObsidianBg.copy(alpha = 0.78f),
                        0.70f to ObsidianBg.copy(alpha = 0.28f),
                        1.0f to ObsidianBg.copy(alpha = 0.06f),
                    ),
                ),
        )

        // Subtle vertical vignette anchoring bottom shelf cleanly in True Obsidian
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0.0f to ObsidianBg.copy(alpha = 0.22f),
                        0.38f to Color.Transparent,
                        0.60f to ObsidianBg.copy(alpha = 0.62f),
                        0.72f to ObsidianBg.copy(alpha = 0.90f),
                        1.0f to ObsidianBg.copy(alpha = 0.97f),
                    ),
                ),
        )

        // 2. Pinned Two-Band HBO-Style Layout (hero never scrolls off-screen)
        Column(
            modifier = Modifier
                .fillMaxSize()
                .focusProperties { canFocus = !isOverlayActive },
        ) {
            // Upper pinned hero stage + in-stage bottom pill tabs
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(start = 48.dp, end = 48.dp, top = 16.dp, bottom = 4.dp),
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                // Left Hero Column
                Column(
                    modifier = Modifier.widthIn(max = 520.dp),
                    verticalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    if (!detail.networkLabel.isNullOrBlank()) {
                        Text(
                            text = detail.networkLabel.uppercase(),
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 11.sp,
                                letterSpacing = 1.6.sp,
                                fontWeight = FontWeight.SemiBold,
                            ),
                            color = Color(0xFFA8AEBA),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }

                    DetailTitleOrClearLogo(
                        title = detail.title,
                        clearLogoUrl = detail.clearLogoUrl,
                        maxLogoHeight = 50.dp,
                        titleFontSize = 32.sp,
                        titleLineHeight = 36.sp,
                    )

                    uiState.seasonAvailabilityLabel?.let { availability ->
                        Text(
                            text = availability,
                            style = MaterialTheme.typography.bodySmall.copy(
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Medium,
                            ),
                            color = Color(0xFFD0D5DE),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }

                    // Single compact metadata badge row
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        if (!detail.contentRating.isNullOrBlank()) {
                            ContentRatingBadge(rating = detail.contentRating)
                        }
                        val epRuntime = activeEpisode?.runtimeMinutes ?: detail.episodeRuntimeMinutes
                        val metaItems = buildList {
                            epRuntime?.takeIf { it > 0 }?.let { add("${it}m") }
                            detail.releaseYear?.takeIf { it.isNotBlank() }?.let(::add)
                            detail.ratingLabel?.takeIf { it.isNotBlank() }?.let(::add)
                            detail.genres.take(2).joinToString(", ").takeIf { it.isNotBlank() }?.let(::add)
                        }
                        if (metaItems.isNotEmpty()) {
                            Text(
                                text = metaItems.joinToString("  •  "),
                                style = MaterialTheme.typography.bodySmall.copy(
                                    fontSize = 12.5.sp,
                                    letterSpacing = 0.2.sp,
                                ),
                                color = TextMetaGrey,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(2.dp))

                    // Active / focused episode headline
                    if (activeEpisode != null) {
                        val isActiveWatched = WatchTrackingKeys.episodeKey(
                            tmdbId = detail.tmdbId,
                            season = activeEpisode.seasonNumber,
                            episode = activeEpisode.episodeNumber,
                        ) in uiState.watchedEpisodeKeys
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = "S${activeEpisode.seasonNumber} E${activeEpisode.episodeNumber}  ${activeEpisode.name}",
                                style = MaterialTheme.typography.titleSmall.copy(
                                    fontSize = 13.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                ),
                                color = TextCrispWhite,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false),
                            )
                            if (isActiveWatched) {
                                Text(
                                    text = "✓ Watched",
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                                    color = SectionLabelGrey,
                                    maxLines = 1,
                                )
                            }
                        }
                    }

                    // 2-line individual episode description + expandable More trigger
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.Bottom,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = descriptionText,
                            style = MaterialTheme.typography.bodyMedium.copy(
                                fontSize = 12.5.sp,
                                lineHeight = 17.sp,
                            ),
                            color = TextCrispWhite.copy(alpha = 0.86f),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            onTextLayout = { layout ->
                                descOverflows = layout.hasVisualOverflow
                            },
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        if (showMoreButton) {
                            InlineMoreChip(
                                modifier = Modifier
                                    .focusRequester(moreDescriptionRequester)
                                    .focusProperties {
                                        left = FocusRequester.Cancel
                                        up = FocusRequester.Cancel
                                        down = playButtonRequester
                                    },
                                onClick = {
                                    onOpenMoreDescription(
                                        ReadingDialogPayload(
                                            title = if (activeEpisode != null) {
                                                "S${activeEpisode.seasonNumber} E${activeEpisode.episodeNumber} • ${activeEpisode.name}"
                                            } else {
                                                detail.title
                                            },
                                            subtitle = if (activeEpisode != null) {
                                                listOfNotNull(
                                                    detail.title,
                                                    activeEpisode.runtimeMinutes?.let { "${it}m" },
                                                    activeEpisode.airDate,
                                                ).joinToString(" • ")
                                            } else {
                                                listOfNotNull(detail.releaseYear, detail.contentRating).joinToString(" • ").ifBlank { null }
                                            },
                                            body = descriptionText,
                                        ),
                                    )
                                },
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(6.dp))

                    // Action row: solid white primary pill + compact icon-only secondary controls
                    Row(
                        modifier = Modifier.focusGroup(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        DetailPrimaryPlayButton(
                            label = uiState.primaryCtaLabel,
                            height = 38.dp,
                            modifier = Modifier
                                .onGloballyPositioned { onPlayButtonAttached() }
                                .then(
                                    if (isResumed && lastFocusedEpisodeId == null) {
                                        Modifier.focusRequester(contentFocusRequester)
                                    } else {
                                        Modifier
                                    },
                                )
                                .focusRequester(playButtonRequester)
                                .focusProperties {
                                    left = FocusRequester.Cancel
                                    up = if (showMoreButton) moreDescriptionRequester else FocusRequester.Cancel
                                    down = activeTabRequester
                                }
                                .onFocusChanged { focusState ->
                                    if (focusState.isFocused) {
                                        focusedAction = null
                                        onFocusTracked(playButtonRequester, null)
                                    }
                                },
                            onClick = onPlayPrimary,
                        )

                        if (uiState.primaryTargetResumePositionMs > 0L) {
                            DetailIconButton(
                                icon = Icons.Rounded.RestartAlt,
                                contentDescription = "Start Over",
                                modifier = Modifier
                                    .focusProperties {
                                        up = if (showMoreButton) moreDescriptionRequester else FocusRequester.Cancel
                                        down = activeTabRequester
                                    }
                                    .onFocusChanged { if (it.isFocused) focusedAction = DetailFocusedAction.START_OVER },
                                onClick = onStartOverPrimary,
                            )
                        }

                        DetailIconButton(
                            icon = Icons.Rounded.Tune,
                            contentDescription = "Sources",
                            modifier = Modifier
                                .focusRequester(sourcesButtonRequester)
                                .focusProperties {
                                    up = if (showMoreButton) moreDescriptionRequester else FocusRequester.Cancel
                                    down = activeTabRequester
                                }
                                .onFocusChanged { focusState ->
                                    if (focusState.isFocused) {
                                        focusedAction = DetailFocusedAction.SOURCES
                                        onFocusTracked(sourcesButtonRequester, null)
                                    }
                                },
                            onClick = onOpenSources,
                        )

                        DetailIconButton(
                            icon = if (uiState.isInWatchlist) Icons.Rounded.BookmarkAdded else Icons.Rounded.Add,
                            contentDescription = if (uiState.isInWatchlist) "Remove Series from Watchlist" else "Add Series to Watchlist",
                            isSelected = uiState.isInWatchlist,
                            modifier = Modifier
                                .focusProperties {
                                    up = if (showMoreButton) moreDescriptionRequester else FocusRequester.Cancel
                                    down = activeTabRequester
                                }
                                .onFocusChanged {
                                    if (it.isFocused) {
                                        focusedAction = DetailFocusedAction.WATCHLIST
                                    }
                                },
                            onClick = onToggleWatchlist,
                        )

                        DetailIconButton(
                            icon = if (uiState.isFavorited) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                            contentDescription = if (uiState.isFavorited) "Favorited" else "Favorite",
                            isSelected = uiState.isFavorited,
                            activeTint = NexTVAmber,
                            modifier = Modifier
                                .focusProperties {
                                    up = if (showMoreButton) moreDescriptionRequester else FocusRequester.Cancel
                                    down = activeTabRequester
                                }
                                .onFocusChanged {
                                    if (it.isFocused) {
                                        focusedAction = DetailFocusedAction.FAVORITE
                                    }
                                },
                            onClick = onToggleFavorite,
                        )

                        val trailerKey = detail.trailerKey
                        if (!trailerKey.isNullOrBlank()) {
                            DetailIconButton(
                                icon = Icons.Rounded.PlayCircleOutline,
                                contentDescription = "Watch Trailer",
                                modifier = Modifier
                                    .focusProperties {
                                        up = if (showMoreButton) moreDescriptionRequester else FocusRequester.Cancel
                                        down = activeTabRequester
                                    }
                                    .onFocusChanged { if (it.isFocused) focusedAction = DetailFocusedAction.TRAILER },
                                onClick = { onWatchTrailer(trailerKey) },
                            )
                        }

                        val seriesHintText = resolveDetailActionHint(
                            focusedAction = focusedAction,
                            isSeries = true,
                            isInWatchlist = uiState.isInWatchlist,
                            isFavorited = uiState.isFavorited,
                        )
                        if (!seriesHintText.isNullOrBlank()) {
                            Text(
                                text = seriesHintText,
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.5.sp),
                                color = TextMetaGrey,
                                maxLines = 1,
                                modifier = Modifier.padding(start = 4.dp),
                            )
                        }
                    }
                }

                // In-stage bottom pill tabs row
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        modifier = Modifier.focusGroup(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        SeriesDetailTab.entries.forEachIndexed { index, tab ->
                            val isSelected = selectedTab == tab
                            val req = tabRequesters[tab] ?: FocusRequester()
                            SeriesStagePillTab(
                                label = tab.label,
                                isSelected = isSelected,
                                modifier = Modifier
                                    .focusRequester(req)
                                    .focusProperties {
                                        if (index == 0) left = FocusRequester.Cancel
                                        up = playButtonRequester
                                        if (selectedTab == SeriesDetailTab.EPISODES && activeSeasonPillRequester != null) {
                                            down = activeSeasonPillRequester
                                        } else if (hasLowerShelfItems) {
                                            down = if (selectedTab == SeriesDetailTab.EPISODES) {
                                                resolveEpisodesShelfDownTarget()
                                            } else {
                                                firstShelfItemRequester
                                            }
                                        }
                                    },
                                onClick = { onSelectTab(tab) },
                            )
                        }
                    }

                    if (selectedTab == SeriesDetailTab.EPISODES) {
                        Text(
                            text = "Hold OK or Menu for Options",
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                            color = TextMutedGrey,
                            maxLines = 1,
                        )
                    }
                }
            }

            // Subtle hairline divider between pinned hero stage and lower swappable shelf
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 48.dp)
                    .height(0.75.dp)
                    .background(SectionHairline),
            )

            // Lower Swappable Scrollable Shelf (with inline horizontal Season Pills above Episodes)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(if (showInlineSeasonPills) 232.dp else 198.dp)
                    .background(ObsidianBg.copy(alpha = 0.56f))
                    .padding(top = 6.dp, bottom = 8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                if (showInlineSeasonPills) {
                    LazyRow(
                        state = seasonRowState,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(34.dp)
                            .focusGroup(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        contentPadding = PaddingValues(horizontal = 48.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        itemsIndexed(
                            items = detail.seasons,
                            key = { _, season -> "season_pill:${season.seasonNumber}" },
                        ) { index, season ->
                            val isSelected = season.seasonNumber == uiState.selectedSeasonNumber
                            val pillRequester = seasonPillRequesters.getOrPut(season.seasonNumber) { FocusRequester() }
                            SeriesSeasonPill(
                                label = "Season ${season.seasonNumber}",
                                isSelected = isSelected,
                                modifier = Modifier
                                    .focusRequester(pillRequester)
                                    .focusProperties {
                                        if (index == 0) left = FocusRequester.Cancel
                                        up = activeTabRequester
                                        if (hasLowerShelfItems) {
                                            down = resolveEpisodesShelfDownTarget()
                                        }
                                    },
                                onClick = { onSelectSeason(season.seasonNumber) },
                            )
                        }
                    }
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentAlignment = Alignment.TopStart,
                ) {
                when (selectedTab) {
                    SeriesDetailTab.EPISODES -> {
                        when {
                            uiState.isLoadingEpisodes -> {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(horizontal = 48.dp),
                                    contentAlignment = Alignment.CenterStart,
                                ) {
                                    Text(
                                        text = "Loading Season ${uiState.selectedSeasonNumber} episodes...",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = TextMetaGrey,
                                    )
                                }
                            }
                            uiState.episodesError != null -> {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(horizontal = 48.dp),
                                    contentAlignment = Alignment.CenterStart,
                                ) {
                                    Text(
                                        text = uiState.episodesError.orEmpty(),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = NexTVLiveRed,
                                    )
                                }
                            }
                            uiState.episodes.isEmpty() -> {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(horizontal = 48.dp),
                                    contentAlignment = Alignment.CenterStart,
                                ) {
                                    Text(
                                        text = "No episodes available for this season.",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = TextMetaGrey,
                                    )
                                }
                            }
                            else -> {
                                LazyRow(
                                    state = episodesRowState,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .focusGroup()
                                        .focusRestorer(firstShelfItemRequester),
                                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                                    contentPadding = PaddingValues(horizontal = 48.dp, vertical = 8.dp),
                                ) {
                                    itemsIndexed(
                                        items = uiState.episodes,
                                        key = { _, ep -> "${ep.seasonNumber}:${ep.episodeNumber}:${ep.id}" },
                                    ) { index, episode ->
                                        val epRequester = episodeRequesters.getOrPut(episode.id) { FocusRequester() }
                                        val epKey = WatchTrackingKeys.episodeKey(
                                            tmdbId = detail.tmdbId,
                                            season = episode.seasonNumber,
                                            episode = episode.episodeNumber,
                                        )
                                        val isEpisodeWatched = epKey in uiState.watchedEpisodeKeys
                                        val isEpSaved = uiState.savedEpisodeWatchlistKeys.any {
                                            it.endsWith(":s${episode.seasonNumber}:e${episode.episodeNumber}")
                                        }
                                        val epProgressMs = uiState.episodeProgressMs[episode.seasonNumber to episode.episodeNumber] ?: 0L
                                        SeriesPinnedEpisodeCard(
                                            episode = episode,
                                            isWatched = isEpisodeWatched,
                                            isSavedIndividually = isEpSaved,
                                            hasProgress = epProgressMs > 0L,
                                            modifier = Modifier
                                                .focusRequester(epRequester)
                                                .then(
                                                    if (index == 0) Modifier.focusRequester(firstShelfItemRequester)
                                                    else Modifier,
                                                )
                                                .then(
                                                    if (isResumed && lastFocusedEpisodeId == episode.id) {
                                                        Modifier.focusRequester(contentFocusRequester)
                                                    } else {
                                                        Modifier
                                                    },
                                                )
                                                .focusProperties {
                                                    up = activeSeasonPillRequester ?: activeTabRequester
                                                    if (index == 0) left = FocusRequester.Cancel
                                                }
                                                .onFocusChanged { focusState ->
                                                    if (focusState.isFocused) {
                                                        onFocusTracked(epRequester, episode.id)
                                                        onEpisodeFocused(episode)
                                                    }
                                                },
                                            onClick = { onEpisodeClick(episode, epRequester) },
                                            onOpenOptions = { onEpisodeOptions(episode, epRequester) },
                                        )
                                    }
                                }
                            }
                        }
                    }

                    SeriesDetailTab.YOU_MAY_ALSO_LIKE -> {
                        if (detail.moreLikeThis.isEmpty()) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(horizontal = 48.dp),
                                contentAlignment = Alignment.CenterStart,
                            ) {
                                Text(
                                    text = "No similar titles available yet.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = TextMetaGrey,
                                )
                            }
                        } else {
                            LazyRow(
                                state = similarRowState,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .focusGroup(),
                                horizontalArrangement = Arrangement.spacedBy(14.dp),
                                contentPadding = PaddingValues(horizontal = 48.dp, vertical = 8.dp),
                            ) {
                                itemsIndexed(
                                    items = detail.moreLikeThis,
                                    key = { _, item -> "mlt:${item.mediaType}:${item.tmdbId}" },
                                ) { index, item ->
                                    val itemRequester = remember(item.mediaType, item.tmdbId) { FocusRequester() }
                                    val watchedKey = if (item.mediaType == "tv") {
                                        WatchTrackingKeys.seriesKey(item.tmdbId)
                                    } else {
                                        WatchTrackingKeys.movieKey(item.tmdbId)
                                    }
                                    DetailShelfPosterCard(
                                        item = item,
                                        isWatched = watchedKey in uiState.watchedKeys,
                                        posterWidth = 100.dp,
                                        posterHeight = 144.dp,
                                        maxTitleLines = 1,
                                        showYear = false,
                                        modifier = Modifier
                                            .focusRequester(itemRequester)
                                            .then(
                                                if (index == 0) Modifier.focusRequester(firstShelfItemRequester)
                                                else Modifier,
                                            )
                                            .focusProperties {
                                                up = activeTabRequester
                                                if (index == 0) left = FocusRequester.Cancel
                                            },
                                        onClick = {
                                            onFocusTracked(itemRequester, null)
                                            onOpenVodDetail(item.tmdbId, item.mediaType)
                                        },
                                    )
                                }
                            }
                        }
                    }

                    SeriesDetailTab.EXTRAS -> {
                        if (detail.extras.isEmpty()) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(horizontal = 48.dp),
                                contentAlignment = Alignment.CenterStart,
                            ) {
                                Text(
                                    text = "No trailers or extras available for this series.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = TextMetaGrey,
                                )
                            }
                        } else {
                            LazyRow(
                                state = extrasRowState,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .focusGroup(),
                                horizontalArrangement = Arrangement.spacedBy(14.dp),
                                contentPadding = PaddingValues(horizontal = 48.dp, vertical = 8.dp),
                            ) {
                                itemsIndexed(
                                    items = detail.extras,
                                    key = { _, extra -> extra.id },
                                ) { index, extra ->
                                    ExtraVideoCard(
                                        video = extra,
                                        modifier = Modifier
                                            .then(
                                                if (index == 0) Modifier.focusRequester(firstShelfItemRequester)
                                                else Modifier,
                                            )
                                            .focusProperties {
                                                up = activeTabRequester
                                                if (index == 0) left = FocusRequester.Cancel
                                            },
                                        onClick = { onWatchTrailer(extra.youtubeKey) },
                                    )
                                }
                            }
                        }
                    }
                }
                }
            }
        }
    }
}

@Composable
private fun ContentRatingBadge(rating: String) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(4.dp))
            .background(Color(0x16FFFFFF))
            .border(0.75.dp, Color(0x36FFFFFF), RoundedCornerShape(4.dp))
            .padding(horizontal = 6.dp, vertical = 2.dp),
    ) {
        Text(
            text = rating,
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = 10.5.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 0.4.sp,
            ),
            color = TextCrispWhite,
            maxLines = 1,
        )
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun InlineMoreChip(
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    var isFocused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(5.dp)
    Surface(
        onClick = onClick,
        modifier = modifier
            .onFocusChanged { isFocused = it.isFocused },
        shape = ClickableSurfaceDefaults.shape(shape = shape),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.04f),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = Color.Transparent,
            contentColor = Color(0xFFB8BDC7),
            focusedContainerColor = Color.White,
            focusedContentColor = ObsidianBg,
        ),
        border = ClickableSurfaceDefaults.border(
            border = Border(
                border = BorderStroke(0.75.dp, Color(0x33FFFFFF)),
                shape = shape,
            ),
            focusedBorder = Border(
                border = BorderStroke(1.2.dp, Color.White),
                shape = shape,
            ),
        ),
        glow = ClickableSurfaceDefaults.glow(focusedGlow = Glow.None),
    ) {
        Text(
            text = "More",
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
            ),
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
            maxLines = 1,
        )
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun DetailIconButton(
    icon: ImageVector,
    contentDescription: String,
    modifier: Modifier = Modifier,
    isSelected: Boolean = false,
    activeTint: Color = Color.White,
    onClick: () -> Unit,
) {
    var isFocused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(10.dp)
    Surface(
        onClick = onClick,
        modifier = modifier
            .size(38.dp)
            .appleTvFocusBloom(
                isFocused = isFocused,
                cornerRadius = 10.dp,
                focusedScale = 1.05f,
                maxAlpha = 0.24f,
                spread = 7.dp,
            )
            .onFocusChanged { isFocused = it.isFocused },
        shape = ClickableSurfaceDefaults.shape(shape = shape),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.0f),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (isSelected) Color(0x28FFFFFF) else NeutralGlassFill,
            contentColor = if (isSelected) activeTint else TextCrispWhite,
            focusedContainerColor = Color.White,
            focusedContentColor = ObsidianBg,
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
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun SeriesStagePillTab(
    label: String,
    isSelected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    var isFocused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(20.dp)
    Surface(
        onClick = onClick,
        modifier = modifier
            .onFocusChanged { isFocused = it.isFocused },
        shape = ClickableSurfaceDefaults.shape(shape = shape),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.03f),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (isSelected) Color(0x18FFFFFF) else Color.Transparent,
            contentColor = if (isSelected) Color.White else Color(0xFF9AA0AC),
            focusedContainerColor = Color.White,
            focusedContentColor = ObsidianBg,
        ),
        border = ClickableSurfaceDefaults.border(
            border = Border(
                border = if (isSelected) {
                    BorderStroke(1.2.dp, Color(0xCCFFFFFF))
                } else {
                    BorderStroke(0.dp, Color.Transparent)
                },
                shape = shape,
            ),
            focusedBorder = Border(
                border = BorderStroke(1.5.dp, Color.White),
                shape = shape,
            ),
        ),
        glow = ClickableSurfaceDefaults.glow(focusedGlow = Glow.None),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium.copy(
                fontSize = 12.5.sp,
                fontWeight = if (isSelected || isFocused) FontWeight.SemiBold else FontWeight.Medium,
            ),
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
            maxLines = 1,
        )
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun SeriesSeasonPill(
    label: String,
    isSelected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    var isFocused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(10.dp)
    Surface(
        onClick = onClick,
        modifier = modifier
            .height(30.dp)
            .onFocusChanged { isFocused = it.isFocused },
        shape = ClickableSurfaceDefaults.shape(shape = shape),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.0f),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (isSelected) Color(0xCC181B22) else Color(0xCC0D1015),
            contentColor = if (isSelected) Color.White else Color(0xFFB5BBC7),
            focusedContainerColor = Color(0xFF1F242E),
            focusedContentColor = Color.White,
        ),
        border = ClickableSurfaceDefaults.border(
            border = Border(
                border = BorderStroke(
                    width = 1.dp,
                    color = if (isSelected) Color(0x99E5A93C) else Color(0x22FFFFFF),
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
                .fillMaxHeight()
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (isSelected) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(Color(0xFFE5A93C)),
                )
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium.copy(
                    fontSize = 12.sp,
                    fontWeight = if (isSelected || isFocused) FontWeight.SemiBold else FontWeight.Medium,
                ),
                maxLines = 1,
            )
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun SeriesPinnedEpisodeCard(
    episode: VodEpisodeUi,
    isWatched: Boolean,
    isSavedIndividually: Boolean,
    hasProgress: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
    onOpenOptions: () -> Unit,
) {
    val thumbShape = RoundedCornerShape(9.dp)
    var isFocused by remember { mutableStateOf(false) }

    Column(
        modifier = modifier.width(214.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Surface(
            onClick = onClick,
            onLongClick = onOpenOptions,
            modifier = Modifier
                .fillMaxWidth()
                .height(120.dp)
                .appleTvFocusBloom(
                    isFocused = isFocused,
                    cornerRadius = 9.dp,
                    focusedScale = 1.035f,
                    maxAlpha = 0.24f,
                    spread = 8.dp,
                )
                .onFocusChanged { isFocused = it.isFocused }
                .onPreviewKeyEvent { keyEvent ->
                    if (keyEvent.type == KeyEventType.KeyDown && keyEvent.key == Key.Menu) {
                        onOpenOptions()
                        true
                    } else {
                        false
                    }
                },
            shape = ClickableSurfaceDefaults.shape(shape = thumbShape),
            scale = ClickableSurfaceDefaults.scale(focusedScale = 1.0f),
            colors = ClickableSurfaceDefaults.colors(
                containerColor = NeutralSurface,
                contentColor = TextCrispWhite,
                focusedContainerColor = NeutralSurfaceElevated,
                focusedContentColor = Color.White,
            ),
            border = ClickableSurfaceDefaults.border(
                border = Border(
                    border = BorderStroke(
                        CinematicGlass.TopLitGlassStrokeWidth,
                        CinematicGlass.TopLitGlassBorderBrush,
                    ),
                    shape = thumbShape,
                ),
                focusedBorder = Border(
                    border = BorderStroke(CinematicGlass.FocusRimWidth, Color.White),
                    shape = thumbShape,
                ),
            ),
            glow = ClickableSurfaceDefaults.glow(focusedGlow = Glow.None),
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                NexTVAsyncImage(
                    url = episode.stillUrl,
                    contentDescription = episode.name,
                    fallbackIcon = Icons.Rounded.Tv,
                    fallbackLabel = "E%02d".format(episode.episodeNumber),
                    containerColor = NeutralSurface,
                    modifier = Modifier.fillMaxSize(),
                )
                if (isWatched || isSavedIndividually) {
                    Row(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(6.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        if (isSavedIndividually) {
                            Box(
                                modifier = Modifier
                                    .size(20.dp)
                                    .clip(RoundedCornerShape(5.dp))
                                    .background(Color(0xCC121418))
                                    .border(0.75.dp, Color(0x38FFFFFF), RoundedCornerShape(5.dp)),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.BookmarkAdded,
                                    contentDescription = "Episode Saved",
                                    tint = NexTVAmber,
                                    modifier = Modifier.size(12.dp),
                                )
                            }
                        }
                        if (isWatched) {
                            Box(
                                modifier = Modifier
                                    .size(20.dp)
                                    .clip(RoundedCornerShape(5.dp))
                                    .background(Color(0xCC121418))
                                    .border(0.75.dp, Color(0x38FFFFFF), RoundedCornerShape(5.dp)),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = "Watched",
                                    tint = Color.White,
                                    modifier = Modifier.size(12.dp),
                                )
                            }
                        }
                    }
                }
                if (hasProgress) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .fillMaxWidth()
                            .height(3.dp)
                            .background(Color(0x55000000)),
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxHeight()
                                .fillMaxWidth(0.45f)
                                .background(NexTVAmber),
                        )
                    }
                }
            }
        }

        Text(
            text = "E%02d • ${episode.name}".format(episode.episodeNumber),
            style = MaterialTheme.typography.titleSmall.copy(
                fontSize = 12.5.sp,
                fontWeight = FontWeight.SemiBold,
            ),
            color = if (isFocused) Color.White else TextCrispWhite,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = episode.overview,
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = 11.sp,
                lineHeight = 14.sp,
            ),
            color = if (isFocused) TextMetaGrey else SectionLabelGrey,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun ExtraVideoCard(
    video: VodExtraVideoUi,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val thumbShape = RoundedCornerShape(9.dp)
    var isFocused by remember { mutableStateOf(false) }
    val ytThumb = "https://img.youtube.com/vi/${video.youtubeKey}/hqdefault.jpg"

    Column(
        modifier = modifier.width(214.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Surface(
            onClick = onClick,
            modifier = Modifier
                .fillMaxWidth()
                .height(120.dp)
                .appleTvFocusBloom(
                    isFocused = isFocused,
                    cornerRadius = 9.dp,
                    focusedScale = 1.035f,
                    maxAlpha = 0.24f,
                    spread = 8.dp,
                )
                .onFocusChanged { isFocused = it.isFocused },
            shape = ClickableSurfaceDefaults.shape(shape = thumbShape),
            scale = ClickableSurfaceDefaults.scale(focusedScale = 1.0f),
            colors = ClickableSurfaceDefaults.colors(
                containerColor = NeutralSurface,
                contentColor = TextCrispWhite,
                focusedContainerColor = NeutralSurfaceElevated,
                focusedContentColor = Color.White,
            ),
            border = ClickableSurfaceDefaults.border(
                border = Border(
                    border = BorderStroke(
                        CinematicGlass.TopLitGlassStrokeWidth,
                        CinematicGlass.TopLitGlassBorderBrush,
                    ),
                    shape = thumbShape,
                ),
                focusedBorder = Border(
                    border = BorderStroke(CinematicGlass.FocusRimWidth, Color.White),
                    shape = thumbShape,
                ),
            ),
            glow = ClickableSurfaceDefaults.glow(focusedGlow = Glow.None),
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                NexTVAsyncImage(
                    url = ytThumb,
                    contentDescription = video.name,
                    fallbackIcon = Icons.Rounded.PlayCircleOutline,
                    fallbackLabel = video.typeLabel.uppercase(),
                    containerColor = NeutralSurface,
                    modifier = Modifier.fillMaxSize(),
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.24f)),
                )
                Box(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(Color(0xBB08090C))
                        .border(1.dp, Color(0x55FFFFFF), CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PlayArrow,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }

        Text(
            text = video.name,
            style = MaterialTheme.typography.titleSmall.copy(
                fontSize = 12.5.sp,
                fontWeight = FontWeight.SemiBold,
            ),
            color = if (isFocused) Color.White else TextCrispWhite,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = video.typeLabel.uppercase(),
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = 10.5.sp,
                letterSpacing = 0.8.sp,
            ),
            color = SectionLabelGrey,
            maxLines = 1,
        )
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun ObsidianReadingDialog(
    payload: ReadingDialogPayload,
    onDismiss: () -> Unit,
) {
    val closeFocus = remember { FocusRequester() }
    LaunchedEffect(payload) {
        withFrameNanos { }
        runCatching { closeFocus.requestFocus() }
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
                .background(Color.Black.copy(alpha = 0.68f))
                .pointerInput(Unit) { detectTapGestures { onDismiss() } }
                .onPreviewKeyEvent { keyEvent ->
                    if (keyEvent.type == KeyEventType.KeyDown &&
                        (keyEvent.key == Key.Back || keyEvent.key == Key.Escape)
                    ) {
                        onDismiss()
                        true
                    } else {
                        false
                    }
                },
            contentAlignment = Alignment.Center,
        ) {
            Column(
                modifier = Modifier
                    .width(560.dp)
                    .heightIn(max = 420.dp)
                    .clip(CinematicGlass.DialogShape)
                    .background(NeutralSurface)
                    .border(
                        CinematicGlass.TopLitGlassStrokeWidth,
                        CinematicGlass.TopLitGlassBorderBrush,
                        CinematicGlass.DialogShape,
                    )
                    .pointerInput(Unit) { detectTapGestures { } }
                    .padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = payload.title,
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = TextCrispWhite,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!payload.subtitle.isNullOrBlank()) {
                    Text(
                        text = payload.subtitle,
                        style = MaterialTheme.typography.labelMedium,
                        color = SectionLabelGrey,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(0.75.dp)
                        .background(NeutralHairline),
                )
                Text(
                    text = payload.body,
                    style = MaterialTheme.typography.bodyLarge.copy(
                        fontSize = 14.5.sp,
                        lineHeight = 22.sp,
                    ),
                    color = TextCrispWhite.copy(alpha = 0.92f),
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState()),
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                ) {
                    DetailGlassButton(
                        label = "Close",
                        icon = Icons.Rounded.Close,
                        modifier = Modifier
                            .focusRequester(closeFocus)
                            .focusProperties { left = FocusRequester.Cancel },
                        onClick = onDismiss,
                    )
                }
            }
        }
    }
}

@Composable
private fun DetailBelowFoldSection(
    title: String,
    content: @Composable () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(0.75.dp)
                .background(SectionHairline),
        )
        Text(
            text = title,
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = 11.5.sp,
                letterSpacing = 1.4.sp,
                fontWeight = FontWeight.SemiBold,
            ),
            color = SectionLabelGrey,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 4.dp),
        )
        content()
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun CastMemberPortraitCard(
    member: VodCastMemberUi,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    var isFocused by remember { mutableStateOf(false) }
    var imageLoaded by remember(member.profileUrl) { mutableStateOf(false) }

    Column(
        modifier = Modifier.width(104.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Surface(
            onClick = onClick,
            modifier = modifier
                .size(92.dp)
                .appleTvFocusBloom(
                    isFocused = isFocused,
                    cornerRadius = 46.dp,
                    focusedScale = 1.05f,
                    maxAlpha = 0.28f,
                    spread = 10.dp,
                )
                .onFocusChanged { isFocused = it.isFocused },
            shape = ClickableSurfaceDefaults.shape(shape = CircleShape),
            scale = ClickableSurfaceDefaults.scale(focusedScale = 1.0f),
            colors = ClickableSurfaceDefaults.colors(
                containerColor = Color(0xFF181B22),
                contentColor = TextCrispWhite,
                focusedContainerColor = Color(0xFF20242D),
                focusedContentColor = Color.White,
            ),
            border = ClickableSurfaceDefaults.border(
                border = Border(
                    border = BorderStroke(
                        CinematicGlass.TopLitGlassStrokeWidth,
                        CinematicGlass.TopLitGlassBorderBrush,
                    ),
                    shape = CircleShape,
                ),
                focusedBorder = Border(
                    border = BorderStroke(CinematicGlass.FocusRimWidth, Color.White),
                    shape = CircleShape,
                ),
            ),
            glow = ClickableSurfaceDefaults.glow(focusedGlow = Glow.None),
        ) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) {
                if (!member.profileUrl.isNullOrBlank()) {
                    AsyncImage(
                        model = member.profileUrl,
                        contentDescription = member.name,
                        contentScale = ContentScale.Crop,
                        filterQuality = FilterQuality.High,
                        modifier = Modifier.fillMaxSize(),
                        onState = { state ->
                            imageLoaded = state is AsyncImagePainter.State.Success
                        },
                    )
                }
                if (!imageLoaded) {
                    Text(
                        text = member.initials,
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontSize = 22.sp,
                            fontWeight = FontWeight.SemiBold,
                        ),
                        color = Color(0xFFD5DAE2),
                        maxLines = 1,
                    )
                }
            }
        }

        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = member.name,
                style = MaterialTheme.typography.bodySmall.copy(
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Medium,
                ),
                color = if (isFocused) Color.White else TextCrispWhite,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!member.character.isNullOrBlank()) {
                Text(
                    text = member.character,
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.5.sp),
                    color = SectionLabelGrey,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun DetailShelfPosterCard(
    item: VodPosterItem,
    isWatched: Boolean,
    modifier: Modifier = Modifier,
    posterWidth: androidx.compose.ui.unit.Dp = 128.dp,
    posterHeight: androidx.compose.ui.unit.Dp = 192.dp,
    maxTitleLines: Int = 2,
    showYear: Boolean = true,
    onClick: () -> Unit,
) {
    var isFocused by remember { mutableStateOf(false) }
    var imageLoaded by remember(item.posterUrl) { mutableStateOf(false) }
    val shape = RoundedCornerShape(10.dp)

    Column(
        modifier = Modifier.width(posterWidth),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Surface(
            onClick = onClick,
            modifier = modifier
                .size(width = posterWidth, height = posterHeight)
                .appleTvFocusBloom(
                    isFocused = isFocused,
                    cornerRadius = 10.dp,
                    focusedScale = 1.04f,
                    maxAlpha = 0.24f,
                    spread = 10.dp,
                )
                .onFocusChanged { isFocused = it.isFocused },
            shape = ClickableSurfaceDefaults.shape(shape = shape),
            scale = ClickableSurfaceDefaults.scale(focusedScale = 1.0f),
            colors = ClickableSurfaceDefaults.colors(
                containerColor = NeutralSurface,
                contentColor = TextCrispWhite,
                focusedContainerColor = NeutralSurfaceElevated,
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
            Box(modifier = Modifier.fillMaxSize()) {
                if (!item.posterUrl.isNullOrBlank()) {
                    AsyncImage(
                        model = item.posterUrl,
                        contentDescription = item.title,
                        contentScale = ContentScale.Crop,
                        filterQuality = FilterQuality.High,
                        modifier = Modifier.fillMaxSize(),
                        onState = { state ->
                            imageLoaded = state is AsyncImagePainter.State.Success
                        },
                    )
                }
                if (!imageLoaded) {
                    Text(
                        text = item.title,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Medium,
                        color = TextMetaGrey,
                        textAlign = TextAlign.Center,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .align(Alignment.Center)
                            .padding(horizontal = 12.dp),
                    )
                }
                if (isWatched) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(8.dp)
                            .size(22.dp)
                            .clip(CircleShape)
                            .background(Color(0xCC121418))
                            .border(0.85.dp, Color(0x38FFFFFF), CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = "Watched",
                            tint = Color.White,
                            modifier = Modifier.size(13.dp),
                        )
                    }
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = item.title,
                style = MaterialTheme.typography.bodySmall.copy(
                    fontSize = 12.sp,
                    lineHeight = 15.sp,
                    fontWeight = FontWeight.Medium,
                ),
                color = if (isFocused) Color.White else TextCrispWhite,
                maxLines = maxTitleLines,
                overflow = TextOverflow.Ellipsis,
            )
            if (showYear && !item.yearLabel.isNullOrBlank()) {
                Text(
                    text = item.yearLabel,
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.5.sp),
                    color = SectionLabelGrey,
                    maxLines = 1,
                )
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun DetailTitleOrClearLogo(
    title: String,
    clearLogoUrl: String?,
    maxLogoHeight: androidx.compose.ui.unit.Dp = 64.dp,
    titleFontSize: androidx.compose.ui.unit.TextUnit = 42.sp,
    titleLineHeight: androidx.compose.ui.unit.TextUnit = 46.sp,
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
                .heightIn(max = maxLogoHeight)
                .widthIn(max = 420.dp),
        )
    } else {
        Text(
            text = title.uppercase(),
            style = MaterialTheme.typography.displayMedium.copy(
                fontSize = titleFontSize,
                lineHeight = titleLineHeight,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = 1.4.sp,
            ),
            color = TextCrispWhite,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.widthIn(max = 520.dp),
        )
    }
}

@Composable
private fun DetailPrimaryPlayButton(
    label: String,
    modifier: Modifier = Modifier,
    height: androidx.compose.ui.unit.Dp = 39.dp,
    onClick: () -> Unit,
) {
    CinematicPrimaryPillButton(
        label = label,
        icon = Icons.Rounded.PlayArrow,
        onClick = onClick,
        modifier = modifier,
        height = height,
    )
}

@Composable
private fun DetailGlassButton(
    label: String,
    icon: ImageVector?,
    isSelected: Boolean = false,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    CinematicGlassPillButton(
        label = label,
        leadingIcon = icon,
        onClick = onClick,
        modifier = modifier,
        isSelected = isSelected,
        height = 39.dp,
    )
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun WidescreenEpisodeCard(
    episode: VodEpisodeUi,
    isWatched: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
    onOpenOptions: () -> Unit,
) {
    val thumbShape = RoundedCornerShape(10.dp)
    var isFocused by remember { mutableStateOf(false) }

    Column(
        modifier = modifier.width(232.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Surface(
            onClick = onClick,
            onLongClick = onOpenOptions,
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .appleTvFocusBloom(
                    isFocused = isFocused,
                    cornerRadius = 10.dp,
                    focusedScale = 1.04f,
                    maxAlpha = 0.22f,
                    spread = 9.dp,
                )
                .onFocusChanged { isFocused = it.isFocused }
                .onPreviewKeyEvent { keyEvent ->
                    if (keyEvent.type == KeyEventType.KeyDown && keyEvent.key == Key.Menu) {
                        onOpenOptions()
                        true
                    } else {
                        false
                    }
                },
            shape = ClickableSurfaceDefaults.shape(shape = thumbShape),
            scale = ClickableSurfaceDefaults.scale(focusedScale = 1.0f),
            colors = ClickableSurfaceDefaults.colors(
                containerColor = NeutralSurface,
                contentColor = TextCrispWhite,
                focusedContainerColor = NeutralSurfaceElevated,
                focusedContentColor = Color.White,
            ),
            border = ClickableSurfaceDefaults.border(
                border = Border(
                    border = BorderStroke(
                        CinematicGlass.TopLitGlassStrokeWidth,
                        CinematicGlass.TopLitGlassBorderBrush,
                    ),
                    shape = thumbShape,
                ),
                focusedBorder = Border(
                    border = BorderStroke(CinematicGlass.FocusRimWidth, Color.White),
                    shape = thumbShape,
                ),
            ),
            glow = ClickableSurfaceDefaults.glow(focusedGlow = Glow.None),
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                NexTVAsyncImage(
                    url = episode.stillUrl,
                    contentDescription = episode.name,
                    fallbackIcon = Icons.Rounded.Tv,
                    fallbackLabel = "E%02d".format(episode.episodeNumber),
                    containerColor = NeutralSurface,
                    modifier = Modifier.fillMaxSize(),
                )
                if (isWatched) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(8.dp)
                            .size(24.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(Color(0xCC121418))
                            .border(1.dp, Color(0x33FFFFFF), RoundedCornerShape(6.dp)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = "Watched",
                            tint = Color.White,
                            modifier = Modifier.size(14.dp),
                        )
                    }
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = "E%02d • ${episode.name}".format(episode.episodeNumber),
                style = MaterialTheme.typography.titleSmall.copy(
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.Medium,
                ),
                color = if (isFocused) Color.White else TextCrispWhite,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val meta = listOfNotNull(
                episode.runtimeMinutes?.let { "${it}m" },
                episode.airDate,
            ).joinToString(" • ")
            if (meta.isNotEmpty()) {
                Text(
                    text = meta,
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 12.sp),
                    color = CinematicGlass.MutedMeta,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun EpisodeOptionsDialog(
    episode: VodEpisodeUi,
    isWatched: Boolean,
    isEpisodeInWatchlist: Boolean,
    hasResumeProgress: Boolean,
    showWatchedAction: Boolean,
    showEpisodeWatchlistAction: Boolean,
    onPlayBestSource: () -> Unit,
    onStartOver: () -> Unit,
    onChooseSource: () -> Unit,
    onReadDescription: () -> Unit,
    onToggleWatched: () -> Unit,
    onToggleEpisodeWatchlist: () -> Unit,
    onDismiss: () -> Unit,
) {
    val firstFocus = remember { FocusRequester() }
    LaunchedEffect(episode.id) {
        withFrameNanos { }
        runCatching { firstFocus.requestFocus() }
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
                .background(Color.Black.copy(alpha = 0.62f))
                .pointerInput(Unit) { detectTapGestures { onDismiss() } }
                .onPreviewKeyEvent { keyEvent ->
                    if (keyEvent.type == KeyEventType.KeyDown &&
                        (keyEvent.key == Key.Back || keyEvent.key == Key.Escape)
                    ) {
                        onDismiss()
                        true
                    } else {
                        false
                    }
                },
            contentAlignment = Alignment.Center,
        ) {
            Column(
                modifier = Modifier
                    .width(380.dp)
                    .clip(CinematicGlass.DialogShape)
                    .background(NeutralSurface)
                    .border(
                        CinematicGlass.TopLitGlassStrokeWidth,
                        CinematicGlass.TopLitGlassBorderBrush,
                        CinematicGlass.DialogShape,
                    )
                    .pointerInput(Unit) { detectTapGestures { } }
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = "E%02d • ${episode.name}".format(episode.episodeNumber),
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = TextCrispWhite,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "S${episode.seasonNumber} E${episode.episodeNumber}",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextMutedGrey,
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp)
                        .height(1.dp)
                        .background(NeutralHairline),
                )
                EpisodeOptionRow(
                    label = if (hasResumeProgress) "Resume Best Source" else "Play Best Source",
                    icon = Icons.Rounded.PlayArrow,
                    modifier = Modifier.focusRequester(firstFocus),
                    onClick = onPlayBestSource,
                )
                if (hasResumeProgress) {
                    EpisodeOptionRow(
                        label = "Start Over",
                        icon = Icons.Rounded.RestartAlt,
                        onClick = onStartOver,
                    )
                }
                EpisodeOptionRow(
                    label = "Choose Source...",
                    icon = Icons.Rounded.Tune,
                    onClick = onChooseSource,
                )
                EpisodeOptionRow(
                    label = "Read Full Description",
                    icon = Icons.Rounded.Tv,
                    onClick = onReadDescription,
                )
                if (showWatchedAction) {
                    EpisodeOptionRow(
                        label = if (isWatched) "Mark Unwatched" else "Mark Watched",
                        icon = if (isWatched) Icons.Rounded.Close else Icons.Rounded.Check,
                        onClick = onToggleWatched,
                    )
                }
                if (showEpisodeWatchlistAction) {
                    EpisodeOptionRow(
                        label = if (isEpisodeInWatchlist) {
                            "Remove Episode from Watchlist"
                        } else {
                            "Save This Episode Only"
                        },
                        icon = if (isEpisodeInWatchlist) Icons.Rounded.BookmarkAdded else Icons.Rounded.Add,
                        onClick = onToggleEpisodeWatchlist,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun EpisodeOptionRow(
    label: String,
    icon: ImageVector,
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
                focusedScale = 1.02f,
                maxAlpha = 0.20f,
                spread = 7.dp,
            )
            .height(42.dp)
            .onFocusChanged { isFocused = it.isFocused },
        shape = ClickableSurfaceDefaults.shape(shape = shape),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.0f),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = CinematicGlass.GlassButtonFill,
            contentColor = TextCrispWhite,
            focusedContainerColor = CinematicGlass.GlassButtonFocusedFill,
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
                .fillMaxSize()
                .padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(16.dp),
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge.copy(
                    fontSize = 13.5.sp,
                    letterSpacing = 0.1.sp,
                    fontWeight = FontWeight.Medium,
                ),
                maxLines = 1,
            )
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
    BackHandler(enabled = true) { onClose() }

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
            .background(ObsidianBg.copy(alpha = 0.86f))
            .padding(24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .width(660.dp)
                .heightIn(min = 240.dp, max = 468.dp)
                .clip(CinematicGlass.DialogShape)
                .background(NeutralSurface)
                .border(
                    CinematicGlass.TopLitGlassStrokeWidth,
                    CinematicGlass.TopLitGlassBorderBrush,
                    CinematicGlass.DialogShape,
                )
                .padding(20.dp),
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
                        text = "Sources",
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold),
                        color = TextCrispWhite,
                    )
                    Text(
                        text = state.queryTitle,
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextMetaGrey,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                DetailGlassButton(
                    label = "Close",
                    icon = Icons.Rounded.Close,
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
                        .background(ObsidianBg)
                        .border(1.dp, NeutralHairline, RoundedCornerShape(10.dp))
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = if (state.resolvingOptionId != null) {
                            "Resolving via Real-Debrid (with automatic failover)..."
                        } else {
                            "Querying enabled BYO Stremio add-ons..."
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = TextCrispWhite,
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(3.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(Color(0x1FFFFFFF)),
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(if (state.resolvingOptionId != null) 0.72f else 0.45f)
                                .fillMaxHeight()
                                .background(Color.White),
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
                        .border(1.dp, NexTVLiveRed.copy(alpha = 0.45f), RoundedCornerShape(10.dp))
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = state.errorMessage,
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextCrispWhite,
                    )
                    if (state.needsAddonsSetup || state.needsRealDebridSetup) {
                        DetailPrimaryPlayButton(
                            label = "Open Settings",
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
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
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
                                    if (index == 0) Modifier.focusRequester(firstOptionRequester) else Modifier,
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
                    color = TextMutedGrey,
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
    var isFocused by remember { mutableStateOf(false) }

    Surface(
        onClick = onClick,
        modifier = modifier
            .appleTvFocusBloom(
                isFocused = isFocused,
                cornerRadius = 10.dp,
                focusedScale = 1.015f,
                maxAlpha = 0.18f,
                spread = 7.dp,
            )
            .onFocusChanged { isFocused = it.isFocused },
        shape = ClickableSurfaceDefaults.shape(shape = shape),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.0f),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = ObsidianBg,
            contentColor = TextCrispWhite,
            focusedContainerColor = NeutralSurfaceElevated,
            focusedContentColor = Color.White,
        ),
        border = ClickableSurfaceDefaults.border(
            border = Border(
                border = if (isResolvingThis) {
                    BorderStroke(1.dp, Color.White)
                } else {
                    BorderStroke(
                        CinematicGlass.TopLitGlassStrokeWidth,
                        CinematicGlass.TopLitGlassBorderBrush,
                    )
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
                    StreamTag(label = option.addonName, textColor = TextCrispWhite)
                    Text(
                        text = option.displayTitle,
                        style = MaterialTheme.typography.titleSmall,
                        color = TextCrispWhite,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                Spacer(modifier = Modifier.width(8.dp))

                StreamTag(
                    label = if (isResolvingThis) "Resolving..." else option.sourceKind.label,
                    textColor = if (option.sourceKind == StreamSourceKind.DIRECT_HTTPS) Color(0xFF86EFAC) else NexTVAmber,
                )
            }

            if (option.displaySubtitle.isNotBlank()) {
                Text(
                    text = option.displaySubtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextMetaGrey,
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
                        StreamTag(label = badge, textColor = TextCrispWhite)
                    }
                    if (!option.sizeLabel.isNullOrBlank()) {
                        StreamTag(label = option.sizeLabel, textColor = TextMetaGrey)
                    }
                }
            }
        }
    }
}

@Composable
private fun StreamTag(
    label: String,
    textColor: Color,
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(5.dp))
            .background(Color(0x14FFFFFF))
            .border(1.dp, Color(0x1FFFFFFF), RoundedCornerShape(5.dp))
            .padding(horizontal = 7.dp, vertical = 2.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = textColor,
            maxLines = 1,
        )
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun VodDetailErrorPane(
    message: String,
    needsTmdbSetup: Boolean,
    contentFocusRequester: FocusRequester,
    sharedFocusRequester: FocusRequester? = null,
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
                    .then(
                        if (sharedFocusRequester != null) {
                            Modifier.focusRequester(sharedFocusRequester)
                        } else {
                            Modifier
                        },
                    )
                    .focusRequester(contentFocusRequester)
                    .focusProperties { left = FocusRequester.Cancel },
                shape = ClickableSurfaceDefaults.shape(shape = shape),
                colors = ClickableSurfaceDefaults.colors(
                    containerColor = NeutralSurface,
                    contentColor = TextCrispWhite,
                    focusedContainerColor = NeutralSurfaceElevated,
                    focusedContentColor = Color.White,
                ),
                border = ClickableSurfaceDefaults.border(
                    border = Border(border = BorderStroke(1.dp, NexTVLiveRed.copy(alpha = 0.55f)), shape = shape),
                    focusedBorder = Border(border = BorderStroke(CinematicGlass.FocusRimWidth, Color.White), shape = shape),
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
                            color = TextCrispWhite,
                        )
                    }
                    Text(
                        text = message,
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextMetaGrey,
                    )
                    Text(
                        text = if (needsTmdbSetup) "Open Settings" else "Retry",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                    )
                }
            }
            DetailGlassButton(
                label = "Back",
                icon = null,
                modifier = Modifier.focusProperties { left = FocusRequester.Cancel },
                onClick = onNavigateBack,
            )
        }
    }
}
