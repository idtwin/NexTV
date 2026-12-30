package com.nextv.player

import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.media3.common.VideoSize
import androidx.media3.common.text.Cue
import androidx.media3.common.text.CueGroup
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nextv.core.crypto.AutoPlayNextMode
import com.nextv.core.crypto.SkipIntroMode
import com.nextv.core.crypto.SubtitleColorPreset
import com.nextv.core.crypto.SubtitleEdgeStyle
import com.nextv.core.crypto.SubtitleScale
import com.nextv.core.crypto.VaultRepository
import com.nextv.core.crypto.VideoAspectRatioMode
import com.nextv.core.network.SafeNetworkError
import com.nextv.data.addons.AddonRepository
import com.nextv.data.addons.SmartStreamEntry
import com.nextv.data.addons.SmartStreamSelector
import com.nextv.data.addons.StremioStream
import com.nextv.data.addons.StremioSubtitleUtils
import com.nextv.data.cache.ChannelAspectMode
import com.nextv.data.cache.ChannelAspectRatioStore
import com.nextv.data.cache.LiveLineupOrganizerStore
import com.nextv.data.cache.RecentLiveChannelsStore
import com.nextv.data.cache.WarmTabStateStore
import com.nextv.data.db.dao.CategoryDao
import com.nextv.data.db.dao.ChannelDao
import com.nextv.data.db.dao.IptvSourceDao
import com.nextv.data.db.dao.WatchProgressDao
import com.nextv.data.db.entity.ChannelEntity
import com.nextv.data.db.entity.WatchProgressEntity
import com.nextv.data.debrid.DebridCandidate
import com.nextv.data.debrid.RealDebridError
import com.nextv.data.debrid.RealDebridResolutionException
import com.nextv.data.debrid.RealDebridResolver
import com.nextv.data.iptv.ActiveIptvFilter
import com.nextv.data.iptv.ChannelBackupCandidate
import com.nextv.data.iptv.ChannelBackupFinder
import com.nextv.data.iptv.ChannelHealthTracker
import com.nextv.data.iptv.EpgQueryHelper
import com.nextv.data.iptv.isGenuineLiveStreamFailure
import com.nextv.data.metadata.SkipSegment
import com.nextv.data.metadata.SkipSegmentType
import com.nextv.data.metadata.SkipSegmentsClient
import com.nextv.data.metadata.TmdbApiClient
import com.nextv.data.metadata.WatchTrackingRepository
import com.nextv.feature.vod.formatFileSizeBytes
import com.nextv.player.ui.CurtainLoadStage
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.withContext
import java.util.Locale
import javax.inject.Inject

enum class TrackPickerTab(val label: String) {
    AUDIO("Audio"),
    SUBTITLES("Subtitles"),
}

enum class LiveDrawerTab(val label: String) {
    CURRENT_GROUP("Group"),
    FAVORITES("Favorites"),
    RECENT("Recent"),
}

enum class LiveDrawerGroupKind {
    FAVORITES,
    RECENT,
    CUSTOM,
    ALL,
    PROVIDER_CATEGORY,
}

data class LiveDrawerGroupItem(
    val key: String,
    val label: String,
    val count: Int,
    val kind: LiveDrawerGroupKind,
    val categoryId: Long? = null,
    val customGroupId: String? = null,
)

data class NextEpisodeStreamOption(
    val id: String,
    val addonName: String,
    val displayTitle: String,
    val displaySubtitle: String,
    val badges: List<String>,
    val sizeLabel: String?,
    val isDirectHttps: Boolean,
    val candidate: DebridCandidate,
)

data class NextEpisodeStreamPickerState(
    val isOpen: Boolean = false,
    val hint: NextEpisodeHint? = null,
    val isLoading: Boolean = false,
    val resolvingOptionId: String? = null,
    val options: List<NextEpisodeStreamOption> = emptyList(),
    val externalSubtitles: List<SubtitleTrackOption> = emptyList(),
    val errorMessage: String? = null,
)

data class LiveChannelProgramSummary(
    val channel: ChannelEntity,
    val displayNumber: Int,
    val currentTitle: String,
    val currentTimeRange: String?,
    val nextTitle: String?,
    val nextTimeRange: String?,
    val elapsedFraction: Float,
    val currentStartEpoch: Long,
    val currentEndEpoch: Long,
)

data class PlayerUiState(
    val isLive: Boolean = false,
    val title: String = "",
    val subtitleText: String? = null,
    val logoOrArtworkUrl: String? = null,
    val backdropUrl: String? = null,
    val clearLogoUrl: String? = null,
    val streamUrl: String = "",
    val isPlaying: Boolean = false,
    val isPaused: Boolean = false,
    val isBuffering: Boolean = true,
    val hasRenderedFirstFrame: Boolean = false,
    val curtainStage: CurtainLoadStage = CurtainLoadStage.CONNECTING,
    val currentPositionMs: Long = 0L,
    val durationMs: Long = 0L,
    val bufferedPositionMs: Long = 0L,
    val videoAudioBadge: String? = null,
    val streamBadges: List<String> = emptyList(),
    val streamSpecsLine: String? = null,
    val liveStreamSpecsBadge: String? = null,
    val aspectRatioMode: VideoAspectRatioMode = VideoAspectRatioMode.FIT,
    val subtitleScale: SubtitleScale = SubtitleScale.MEDIUM,
    val subtitleColor: SubtitleColorPreset = SubtitleColorPreset.WHITE,
    val subtitleEdgeStyle: SubtitleEdgeStyle = SubtitleEdgeStyle.DROP_SHADOW,
    val subtitleBackgroundOpacity: Int = 70,
    val subtitleBottomPaddingFraction: Float = 0.08f,
    val subtitleDelayMs: Long = 0L,
    val audioDelayMs: Int = 0,
    val onlineSubtitles: List<SubtitleTrackOption> = emptyList(),
    val isLoadingOnlineSubtitles: Boolean = false,
    val onlineSubtitlesLoaded: Boolean = false,
    val onlineSubtitlesError: String? = null,
    val activeExternalSubtitleUrl: String? = null,
    val skipIntroMode: SkipIntroMode = SkipIntroMode.BUTTON,
    val autoPlayNextMode: AutoPlayNextMode = AutoPlayNextMode.AUTO_COUNTDOWN,
    val skipSegments: List<SkipSegment> = emptyList(),
    val activeSkipSegment: SkipSegment? = null,
    val skipToastMessage: String? = null,
    val cues: List<Cue> = emptyList(),
    val audioTracks: List<AudioTrackUi> = emptyList(),
    val subtitleTracks: List<SubtitleTrackUi> = emptyList(),
    val showTrackPicker: Boolean = false,
    val selectedTrackTab: TrackPickerTab = TrackPickerTab.AUDIO,
    val showChannelDrawer: Boolean = false,
    val liveDrawerTab: LiveDrawerTab = LiveDrawerTab.CURRENT_GROUP,
    val liveDrawerFavoritesOnly: Boolean = false,
    val liveDrawerGroups: List<LiveDrawerGroupItem> = emptyList(),
    val selectedLiveDrawerGroupKey: String = PlayerViewModel.DRAWER_GROUP_ALL,
    val liveDrawerGroupChannels: List<ChannelEntity> = emptyList(),
    val liveChannels: List<ChannelEntity> = emptyList(),
    val liveFavoriteChannels: List<ChannelEntity> = emptyList(),
    val liveRecentChannels: List<ChannelEntity> = emptyList(),
    val currentLiveGroupLabel: String = "Channels",
    val liveDrawerNowPlaying: Map<Long, FastGuideNowPlaying> = emptyMap(),
    val currentLiveChannel: ChannelEntity? = null,
    val previousLiveChannel: ChannelEntity? = null,
    val currentLiveChannelIndex: Int = 0,
    val currentLiveInfo: LiveChannelProgramSummary? = null,
    val pendingSurfChannel: ChannelEntity? = null,
    val pendingSurfChannelIndex: Int? = null,
    val pendingSurfInfo: LiveChannelProgramSummary? = null,
    val showLiveInfoBanner: Boolean = false,
    val reconnectingAttempt: Int? = null,
    val reconnectingMaxAttempts: Int = LiveReconnectPolicy.DEFAULT_MAX_RETRIES,
    val pendingResumePositionMs: Long? = null,
    val errorMessage: String? = null,
    val showBackupPicker: Boolean = false,
    val isLoadingBackupPicker: Boolean = false,
    val backupCandidates: List<ChannelBackupCandidate> = emptyList(),
    val liveConsecutiveFailureCount: Int = 0,
    val didHideCurrentChannel: Boolean = false,
    val isResolvingFailover: Boolean = false,
    val failoverRemainingCount: Int = 0,
    val nextEpisodeHint: NextEpisodeHint? = null,
    val showUpNextCard: Boolean = false,
    val upNextDismissed: Boolean = false,
    val nextEpisodeCountdownSeconds: Int? = null,
    val nextEpisodeCountdownProgress: Float = 0f,
    val nextEpisodePreloadState: NextEpisodePreloadState = NextEpisodePreloadState.Idle,
    val isLoadingNextEpisode: Boolean = false,
    val nextEpisodePicker: NextEpisodeStreamPickerState = NextEpisodeStreamPickerState(),
    val shouldExit: Boolean = false,
)

@UnstableApi
@HiltViewModel
class PlayerViewModel @Inject constructor(
    private val playerController: NexTVPlayerController,
    private val livePiPController: LivePiPController,
    private val channelDao: ChannelDao,
    private val categoryDao: CategoryDao,
    private val iptvSourceDao: IptvSourceDao,
    private val epgQueryHelper: EpgQueryHelper,
    private val watchProgressDao: WatchProgressDao,
    private val vaultRepository: VaultRepository,
    private val realDebridResolver: RealDebridResolver,
    private val addonRepository: AddonRepository,
    private val skipSegmentsClient: SkipSegmentsClient,
    private val tmdbApiClient: TmdbApiClient,
    private val watchTrackingRepository: WatchTrackingRepository,
    private val channelHealthTracker: ChannelHealthTracker,
    private val warmTabStateStore: WarmTabStateStore,
    private val recentLiveChannelsStore: RecentLiveChannelsStore,
    private val channelAspectRatioStore: ChannelAspectRatioStore,
    private val liveLineupOrganizerStore: LiveLineupOrganizerStore,
    private val activeLiveSessionStore: ActiveLiveSessionStore,
) : ViewModel() {

    private val _player = MutableStateFlow<ExoPlayer?>(null)
    val player: StateFlow<ExoPlayer?> = _player.asStateFlow()

    private val _uiState = MutableStateFlow(PlayerUiState())
    val uiState: StateFlow<PlayerUiState> = _uiState.asStateFlow()

    private val liveReconnectPolicy = LiveReconnectPolicy()
    private val vodProgressPolicy = VodProgressPolicy()
    private val failoverCoordinator = StreamFailoverCoordinator()
    private val nextEpisodeCoordinator = NextEpisodeCoordinator()
    private val subtitleDelayBuffer = SubtitleDelayBuffer()
    private val previousChannelHistory = PreviousChannelHistory()
    private val dismissedSkipSegmentKeys = mutableSetOf<String>()
    private val autoSkippedSegmentKeys = mutableSetOf<String>()
    private val autoMarkedWatchedKeys = mutableSetOf<String>()

    private var autoReconnectLive: Boolean = true
    private var defaultAspectRatioPref: VideoAspectRatioMode = VideoAspectRatioMode.FIT
    private var skipIntroMode: SkipIntroMode = SkipIntroMode.BUTTON
    private var autoPlayNextMode: AutoPlayNextMode = AutoPlayNextMode.AUTO_COUNTDOWN
    private var activeRequest: PlaybackRequest? = null
    private var activeVodRequest: PlaybackRequest.VodStream? = null
    private var activeExternalSubtitles: List<SubtitleTrackOption> = emptyList()
    private var currentStreamUrl: String = ""
    private var resumePositionForLifecycleMs: Long = 0L
    private var wasReleasedByLifecycle: Boolean = false
    private var handedOffToEpgPip: Boolean = false
    private var isTextTrackDisabledByUser: Boolean = false
    private var latestVideoWidth: Int = 0
    private var latestVideoHeight: Int = 0
    private var pendingExternalSubtitleId: String? = null
    private var aspectRatioOverriddenInSession: Boolean = false

    private var startJob: Job? = null
    private var pollJob: Job? = null
    private var reconnectJob: Job? = null
    private var liveBannerJob: Job? = null
    private var surfEpgLoadJob: Job? = null
    private var backupLookupJob: Job? = null
    private val surfDebounceController = LiveSurfDebounceController(
        scope = viewModelScope,
        debounceMs = LIVE_SURF_DEBOUNCE_MS,
        onCommit = { targetChannel, targetIndex ->
            surfEpgLoadJob?.cancel()
            _uiState.update {
                it.copy(
                    pendingSurfChannel = null,
                    pendingSurfChannelIndex = null,
                    pendingSurfInfo = null,
                )
            }
            switchLiveChannel(channel = targetChannel, index = targetIndex)
        },
    )
    private var failoverJob: Job? = null
    private var epgLoadJob: Job? = null
    private var drawerEpgLoadJob: Job? = null
    private var drawerGroupLoadJob: Job? = null
    private var nextEpisodeJob: Job? = null
    private var nextEpisodePreloadJob: Job? = null
    private var upNextCountdownJob: Job? = null
    private var skipSegmentsJob: Job? = null
    private var skipToastJob: Job? = null
    private var clearLogoJob: Job? = null
    private var subtitleDelayTickJob: Job? = null
    private var onlineSubtitlesJob: Job? = null

    private val playerListener = object : Player.Listener {
        override fun onRenderedFirstFrame() {
            val liveChannelId = _uiState.value.takeIf { it.isLive }?.currentLiveChannel?.id
            _uiState.update {
                it.copy(
                    hasRenderedFirstFrame = true,
                    isBuffering = false,
                    liveConsecutiveFailureCount = if (it.isLive) 0 else it.liveConsecutiveFailureCount,
                )
            }
            if (liveChannelId != null) {
                viewModelScope.launch(Dispatchers.IO) {
                    channelHealthTracker.recordSuccess(liveChannelId)
                }
            }
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            val exo = _player.value
            val isBuffering = playbackState == Player.STATE_BUFFERING
            if (playbackState == Player.STATE_READY) {
                liveReconnectPolicy.reset()
                val liveChannelId = _uiState.value.takeIf { it.isLive }?.currentLiveChannel?.id
                _uiState.update {
                    it.copy(
                        isBuffering = false,
                        hasRenderedFirstFrame = true,
                        isPaused = !(exo?.playWhenReady ?: true),
                        reconnectingAttempt = null,
                        errorMessage = null,
                        liveConsecutiveFailureCount = if (it.isLive) 0 else it.liveConsecutiveFailureCount,
                    )
                }
                if (liveChannelId != null) {
                    viewModelScope.launch(Dispatchers.IO) {
                        channelHealthTracker.recordSuccess(liveChannelId)
                    }
                }
                refreshTracksAndMetadata()
                syncTimingFromPlayer(exo)
            } else if (playbackState == Player.STATE_ENDED) {
                val dur = (exo?.duration?.takeIf { it > 0L && it != C.TIME_UNSET } ?: _uiState.value.durationMs).coerceAtLeast(0L)
                if (!_uiState.value.isLive) {
                    val nextState = nextEpisodeCoordinator.evaluatePosition(
                        positionMs = dur,
                        durationMs = dur,
                        mode = autoPlayNextMode,
                        isPlaybackEnded = true,
                    )
                    applyNextEpisodeState(nextState)
                    _uiState.update { state ->
                        state.copy(
                            isBuffering = false,
                            isPlaying = false,
                            isPaused = true,
                        )
                    }
                    syncCountdownJob()
                    activeVodRequest?.let { markActiveVodCompleted(it) }
                    if (dur > 0L) {
                        saveVodProgress(positionMs = dur, durationMs = dur, force = true)
                    }
                } else {
                    _uiState.update { state ->
                        state.copy(
                            isBuffering = false,
                            isPlaying = false,
                            isPaused = true,
                        )
                    }
                }
            } else {
                _uiState.update { state ->
                    state.copy(
                        isBuffering = isBuffering,
                        curtainStage = if (isBuffering && !state.hasRenderedFirstFrame) {
                            CurtainLoadStage.BUFFERING_VIDEO
                        } else {
                            state.curtainStage
                        },
                    )
                }
            }
        }

        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
            _uiState.update { it.copy(isPaused = !playWhenReady) }
            syncCountdownJob()
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            val exo = _player.value
            _uiState.update {
                it.copy(
                    isPlaying = isPlaying,
                    isPaused = exo?.let { player -> !player.playWhenReady } ?: !isPlaying,
                )
            }
            if (!isPlaying && !_uiState.value.isLive && exo != null && exo.playbackState != Player.STATE_IDLE) {
                saveVodProgress(
                    positionMs = exo.currentPosition.coerceAtLeast(0L),
                    durationMs = exo.duration.coerceAtLeast(0L),
                    force = true,
                )
            }
        }

        override fun onTracksChanged(tracks: Tracks) {
            refreshTracksAndMetadata(tracks)
        }

        override fun onVideoSizeChanged(videoSize: VideoSize) {
            if (videoSize.width > 0 && videoSize.height > 0) {
                latestVideoWidth = videoSize.width
                latestVideoHeight = videoSize.height
                refreshTracksAndMetadata()
            }
        }

        override fun onPositionDiscontinuity(
            oldPosition: Player.PositionInfo,
            newPosition: Player.PositionInfo,
            reason: Int,
        ) {
            if (reason == Player.DISCONTINUITY_REASON_SEEK ||
                reason == Player.DISCONTINUITY_REASON_SEEK_ADJUSTMENT
            ) {
                subtitleDelayBuffer.clear()
                _uiState.update { it.copy(cues = emptyList()) }
            }
        }

        override fun onCues(cueGroup: CueGroup) {
            val exo = _player.value
            val currentPosMs = exo?.currentPosition?.coerceAtLeast(0L) ?: _uiState.value.currentPositionMs
            val delayMs = _uiState.value.subtitleDelayMs
            val leadMs = (-delayMs).coerceAtLeast(0L)
            subtitleDelayBuffer.record(
                mediaPositionMs = currentPosMs + leadMs,
                cues = cueGroup.cues,
            )
            if (delayMs == 0L) {
                _uiState.update { it.copy(cues = cueGroup.cues) }
            } else {
                val resolved = subtitleDelayBuffer.resolveCues(
                    currentPositionMs = currentPosMs,
                    delayMs = delayMs,
                )
                _uiState.update { it.copy(cues = resolved) }
                ensureSubtitleDelayTicker()
            }
        }

        override fun onPlayerError(error: PlaybackException) {
            handlePlayerError(error)
        }
    }

    init {
        viewModelScope.launch {
            vaultRepository.playbackPrefs.collect { prefs ->
                autoReconnectLive = prefs.autoReconnectLive
                defaultAspectRatioPref = prefs.defaultAspectRatio
                skipIntroMode = prefs.skipIntroMode
                autoPlayNextMode = prefs.autoPlayNextMode
                _uiState.update {
                    it.copy(
                        subtitleScale = prefs.subtitleScale,
                        subtitleColor = prefs.subtitleColor,
                        subtitleEdgeStyle = prefs.subtitleEdgeStyle,
                        subtitleBackgroundOpacity = prefs.subtitleBackgroundOpacity,
                        subtitleBottomPaddingFraction = prefs.subtitleBottomPaddingFraction,
                        aspectRatioMode = if (aspectRatioOverriddenInSession || it.isLive) {
                            it.aspectRatioMode
                        } else {
                            prefs.defaultAspectRatio
                        },
                        skipIntroMode = prefs.skipIntroMode,
                        autoPlayNextMode = prefs.autoPlayNextMode,
                        activeSkipSegment = if (prefs.skipIntroMode == SkipIntroMode.OFF) null else it.activeSkipSegment,
                    )
                }
                if (prefs.autoPlayNextMode == AutoPlayNextMode.OFF) {
                    upNextCountdownJob?.cancel()
                    _uiState.update {
                        it.copy(
                            showUpNextCard = false,
                            nextEpisodeCountdownSeconds = null,
                            nextEpisodeCountdownProgress = 0f,
                        )
                    }
                } else {
                    syncCountdownJob()
                }
            }
        }
        val allHidden = channelDao.getHiddenChannels()
        viewModelScope.launch {
            allHidden.collect { hiddenChannels ->
                val state = _uiState.value
                if (!state.isLive || state.liveChannels.isEmpty() || hiddenChannels.isEmpty()) return@collect
                val hiddenIds = hiddenChannels.mapTo(HashSet(hiddenChannels.size)) { it.id }
                val filteredLive = state.liveChannels.filterNot { it.id in hiddenIds }
                if (filteredLive.size == state.liveChannels.size) return@collect
                previousChannelHistory.pruneNotIn(filteredLive.mapTo(HashSet(filteredLive.size)) { it.id })
                val updatedIdx = state.currentLiveChannel?.let { active ->
                    filteredLive.indexOfFirst { it.id == active.id }.coerceAtLeast(0)
                } ?: 0
                _uiState.update {
                    it.copy(
                        liveChannels = filteredLive,
                        currentLiveChannelIndex = updatedIdx,
                        previousLiveChannel = previousChannelHistory.flipTarget(),
                    )
                }
            }
        }
    }

    fun startPlayback(request: PlaybackRequest) {
        if (activeRequest === request && _player.value != null && !wasReleasedByLifecycle) {
            return
        }
        cancelAsyncPlaybackWork()
        activeRequest = request
        wasReleasedByLifecycle = false
        handedOffToEpgPip = false
        isTextTrackDisabledByUser = false
        latestVideoWidth = 0
        latestVideoHeight = 0
        pendingExternalSubtitleId = null
        aspectRatioOverriddenInSession = false
        subtitleDelayBuffer.clear()
        playerController.setSubtitleLeadMs(0L)
        if (request !is PlaybackRequest.LiveChannel) {
            previousChannelHistory.reset()
        }

        startJob = viewModelScope.launch {
            when (request) {
                is PlaybackRequest.LiveChannel -> beginLivePlayback(request)
                is PlaybackRequest.VodStream -> beginVodPlayback(request)
            }
        }
    }

    private suspend fun beginLivePlayback(request: PlaybackRequest.LiveChannel) {
        activeVodRequest = null
        activeExternalSubtitles = emptyList()
        liveReconnectPolicy.reset()
        vodProgressPolicy.reset()

        val requestedIds = request.channelIdsOrder
        val scopedChannels = runCatching {
            when {
                requestedIds.isNotEmpty() -> {
                    val centerIdx = requestedIds.indexOf(request.channelId).takeIf { it >= 0 } ?: 0
                    val windowSize = 250
                    val windowStart = (centerIdx - (windowSize / 2)).coerceAtLeast(0)
                    val windowEnd = (windowStart + windowSize).coerceAtMost(requestedIds.size)
                    val windowIds = requestedIds.subList(windowStart, windowEnd)
                    val fetched = channelDao.getByIds(windowIds)
                    val fetchedById = fetched.associateBy { it.id }
                    windowIds.mapNotNull { fetchedById[it] }
                }
                request.categoryId != null && request.categoryId > 0L ->
                    channelDao.getByCategory(request.categoryId).first().take(250)
                else ->
                    channelDao.observeVisibleAllCapped(0, listOf(-1L), 250).first()
            }
        }.getOrDefault(emptyList())
        val byId = scopedChannels.associateBy { it.id }
        val activeChannel = byId[request.channelId]
            ?: runCatching { channelDao.getById(request.channelId) }.getOrNull()
            ?: ChannelEntity(
                id = request.channelId,
                sourceId = 0L,
                categoryId = request.categoryId,
                externalId = request.channelId.toString(),
                name = request.channelName,
                logoUrl = request.logoUrl,
                streamUrl = request.streamUrl,
            )
        val channelList = if (scopedChannels.isEmpty()) {
            listOf(activeChannel)
        } else if (scopedChannels.any { it.id == activeChannel.id }) {
            scopedChannels
        } else {
            listOf(activeChannel) + scopedChannels
        }
        val currentIdx = channelList.indexOfFirst { it.id == activeChannel.id }.coerceAtLeast(0)

        currentStreamUrl = activeChannel.streamUrl.trim()
        resumePositionForLifecycleMs = 0L
        previousChannelHistory.onChannelStarted(activeChannel)
        val persistedPrevChannel = withContext(Dispatchers.IO) {
            runCatching { recentLiveChannelsStore.recordTuned(activeChannel.id) }
            val currentFlip = previousChannelHistory.flipTarget()
            if (currentFlip != null) {
                currentFlip
            } else {
                val prevId = recentLiveChannelsStore.getPreviousChannelId(activeChannel.id)
                prevId?.let { id -> runCatching { channelDao.getById(id) }.getOrNull()?.takeUnless { it.isHidden } }
            }
        }
        val channelAspectOverride = withContext(Dispatchers.IO) {
            channelAspectRatioStore.getMode(activeChannel.id)
        }
        val resolvedLiveAspect = when (channelAspectOverride) {
            ChannelAspectMode.FIT -> VideoAspectRatioMode.FIT
            ChannelAspectMode.FILL -> VideoAspectRatioMode.ZOOM
            null -> defaultAspectRatioPref
        }
        aspectRatioOverriddenInSession = channelAspectOverride != null
        val groupLabel = resolveGroupLabel(request.categoryId ?: activeChannel.categoryId)
        val initialDrawerGroupKey = when {
            !request.customGroupId.isNullOrBlank() -> LiveLineupOrganizerStore.customGroupKey(request.customGroupId)
            request.categoryId != null && request.categoryId > 0L ->
                LiveLineupOrganizerStore.categoryGroupKey(request.categoryId)
            activeLiveSessionStore.state.value.activeGroupId != null ->
                activeLiveSessionStore.state.value.let { session ->
                    ActiveLiveSessionStore.groupToDrawerKey(
                        groupId = session.activeGroupId,
                        customGroupId = session.activeCustomGroupId,
                    )
                }
            activeChannel.categoryId != null && activeChannel.categoryId > 0L ->
                LiveLineupOrganizerStore.categoryGroupKey(activeChannel.categoryId)
            else -> DRAWER_GROUP_ALL
        }
        val (resolvedGroupId, resolvedCustomGroupId) = ActiveLiveSessionStore.drawerKeyToGroup(initialDrawerGroupKey)
        activeLiveSessionStore.updateActiveChannel(
            groupId = resolvedGroupId,
            customGroupId = resolvedCustomGroupId,
            channelId = activeChannel.id,
            source = LiveSessionUpdateSource.FULLSCREEN_PLAYER,
        )
        val normalizedRequest = request.copy(
            channelId = activeChannel.id,
            streamUrl = currentStreamUrl,
            channelName = activeChannel.effectiveName,
            logoUrl = activeChannel.logoUrl,
            categoryId = activeChannel.categoryId ?: request.categoryId,
            channelIdsOrder = windowLiveChannelIds(channelList, currentIdx),
            customGroupId = resolvedCustomGroupId,
        )
        val canReuseLivePlayer = livePiPController.canReuseActiveStream(normalizedRequest)
        val reusedExo = if (canReuseLivePlayer) playerController.getActivePlayer() else null
        val reusedBadge = if (canReuseLivePlayer) livePiPController.state.value.decodedStreamBadge else null

        _uiState.update {
            it.copy(
                isLive = true,
                title = activeChannel.effectiveName,
                subtitleText = request.currentProgramTitle,
                logoOrArtworkUrl = activeChannel.logoUrl,
                backdropUrl = activeChannel.logoUrl,
                clearLogoUrl = null,
                streamUrl = currentStreamUrl,
                isBuffering = !canReuseLivePlayer || reusedExo?.playbackState == Player.STATE_BUFFERING,
                hasRenderedFirstFrame = canReuseLivePlayer && reusedExo != null,
                curtainStage = CurtainLoadStage.TUNING_CHANNEL,
                isPlaying = reusedExo?.isPlaying == true,
                isPaused = reusedExo?.let { exo -> !exo.playWhenReady } ?: false,
                currentPositionMs = 0L,
                durationMs = 0L,
                bufferedPositionMs = 0L,
                videoAudioBadge = null,
                streamBadges = emptyList(),
                streamSpecsLine = null,
                liveStreamSpecsBadge = reusedBadge,
                aspectRatioMode = resolvedLiveAspect,
                subtitleDelayMs = 0L,
                audioDelayMs = playerController.getAudioDelayMs(),
                onlineSubtitles = emptyList(),
                isLoadingOnlineSubtitles = false,
                onlineSubtitlesLoaded = false,
                onlineSubtitlesError = null,
                activeExternalSubtitleUrl = null,
                skipSegments = emptyList(),
                activeSkipSegment = null,
                skipToastMessage = null,
                cues = emptyList(),
                audioTracks = emptyList(),
                subtitleTracks = TrackSelectionHelper.extractSubtitleTracks(Tracks.EMPTY, isTextDisabled = true),
                showTrackPicker = false,
                showChannelDrawer = false,
                liveDrawerTab = LiveDrawerTab.CURRENT_GROUP,
                liveDrawerFavoritesOnly = false,
                selectedLiveDrawerGroupKey = initialDrawerGroupKey,
                liveChannels = channelList,
                currentLiveGroupLabel = groupLabel,
                currentLiveChannel = activeChannel,
                previousLiveChannel = persistedPrevChannel,
                currentLiveChannelIndex = currentIdx,
                pendingSurfChannel = null,
                pendingSurfChannelIndex = null,
                pendingSurfInfo = null,
                reconnectingAttempt = null,
                pendingResumePositionMs = null,
                errorMessage = if (currentStreamUrl.isBlank()) "Stream URL is empty for this channel." else null,
                showBackupPicker = false,
                isLoadingBackupPicker = false,
                backupCandidates = emptyList(),
                liveConsecutiveFailureCount = 0,
                didHideCurrentChannel = false,
                isResolvingFailover = false,
                failoverRemainingCount = 0,
                nextEpisodeHint = null,
                showUpNextCard = false,
                upNextDismissed = false,
                nextEpisodeCountdownSeconds = null,
                nextEpisodeCountdownProgress = 0f,
                nextEpisodePreloadState = NextEpisodePreloadState.Idle,
                isLoadingNextEpisode = false,
                nextEpisodePicker = NextEpisodeStreamPickerState(),
                shouldExit = false,
            )
        }

        updateLiveEpgInfo(channel = activeChannel, displayIndex = currentIdx)
        refreshDrawerListsAndNowPlaying()
        triggerLiveBannerTimeout()

        if (canReuseLivePlayer && reusedExo != null) {
            livePiPController.enterFullscreen(normalizedRequest)
            // Let any departing Mini PiP ContentFrame DisposableEffect finish releasing its SurfaceView
            // before fullscreen ContentFrame binds to the shared ExoPlayer hardware decoder.
            delay(48L)
            reusedExo.playWhenReady = true
            playerController.attachListener(playerListener)
            _player.value = reusedExo
            refreshTracksAndMetadata(reusedExo.currentTracks)
            startPollingLoop()
        } else if (currentStreamUrl.isNotBlank()) {
            livePiPController.enterFullscreen(normalizedRequest)
            prepareMediaUrl(streamUrl = currentStreamUrl, startPositionMs = 0L)
            startPollingLoop()
        }
    }

    private suspend fun beginVodPlayback(request: PlaybackRequest.VodStream) {
        livePiPController.onVodPlaybackStarting()
        activeVodRequest = request
        activeExternalSubtitles = request.externalSubtitles
        failoverCoordinator.reset(request.fallbackCandidates)
        liveReconnectPolicy.reset()
        vodProgressPolicy.reset()
        dismissedSkipSegmentKeys.clear()
        autoSkippedSegmentKeys.clear()
        autoMarkedWatchedKeys.remove(request.mediaKey)
        nextEpisodeCoordinator.reset(request.nextEpisodeHint)

        val savedRecord = runCatching { watchProgressDao.getByMediaKey(request.mediaKey) }.getOrNull()
        val storedPosition = savedRecord?.takeUnless { it.isCompleted }?.positionMs ?: 0L
        val storedDuration = savedRecord?.durationMs ?: 0L
        val candidateResumePos = maxOf(request.resumePositionMs, storedPosition)
        val promptResume = vodProgressPolicy.shouldPromptResume(
            savedPositionMs = candidateResumePos,
            durationMs = storedDuration,
        )

        currentStreamUrl = request.streamUrl.trim()
        resumePositionForLifecycleMs = if (promptResume) candidateResumePos else 0L

        val emptyUrlError = if (currentStreamUrl.isBlank()) {
            "No direct stream URL resolved for this title. Open Details to select a source."
        } else {
            null
        }
        val (displayTitle, displaySubtitle) = splitVodTitleAndSubtitle(request.title)
        val parsedIds = parseVodIdentifiers(request)

        _uiState.update {
            it.copy(
                isLive = false,
                title = displayTitle,
                subtitleText = displaySubtitle,
                logoOrArtworkUrl = request.backdropUrl ?: request.posterUrl,
                backdropUrl = request.backdropUrl ?: request.posterUrl,
                clearLogoUrl = request.clearLogoUrl,
                streamUrl = currentStreamUrl,
                isBuffering = emptyUrlError == null && !promptResume,
                hasRenderedFirstFrame = false,
                curtainStage = CurtainLoadStage.CONNECTING,
                isPlaying = false,
                isPaused = false,
                currentPositionMs = resumePositionForLifecycleMs,
                durationMs = storedDuration,
                bufferedPositionMs = 0L,
                videoAudioBadge = null,
                streamBadges = emptyList(),
                streamSpecsLine = null,
                liveStreamSpecsBadge = null,
                subtitleDelayMs = 0L,
                audioDelayMs = playerController.getAudioDelayMs(),
                onlineSubtitles = activeExternalSubtitles,
                isLoadingOnlineSubtitles = false,
                onlineSubtitlesLoaded = false,
                onlineSubtitlesError = null,
                activeExternalSubtitleUrl = null,
                skipSegments = emptyList(),
                activeSkipSegment = null,
                skipToastMessage = null,
                cues = emptyList(),
                audioTracks = emptyList(),
                subtitleTracks = TrackSelectionHelper.extractSubtitleTracks(Tracks.EMPTY, isTextDisabled = true),
                showTrackPicker = false,
                showChannelDrawer = false,
                liveChannels = emptyList(),
                currentLiveChannel = null,
                previousLiveChannel = null,
                currentLiveInfo = null,
                pendingSurfChannel = null,
                pendingSurfChannelIndex = null,
                pendingSurfInfo = null,
                showLiveInfoBanner = false,
                reconnectingAttempt = null,
                pendingResumePositionMs = candidateResumePos.takeIf { promptResume && emptyUrlError == null },
                errorMessage = emptyUrlError,
                showBackupPicker = false,
                isLoadingBackupPicker = false,
                backupCandidates = emptyList(),
                isResolvingFailover = false,
                failoverRemainingCount = failoverCoordinator.remainingCount,
                nextEpisodeHint = request.nextEpisodeHint,
                showUpNextCard = false,
                upNextDismissed = false,
                nextEpisodeCountdownSeconds = null,
                nextEpisodeCountdownProgress = 0f,
                nextEpisodePreloadState = NextEpisodePreloadState.Idle,
                isLoadingNextEpisode = false,
                nextEpisodePicker = NextEpisodeStreamPickerState(),
                shouldExit = false,
            )
        }

        launchSkipSegmentsFetch(
            imdbId = parsedIds.imdbId,
            tmdbId = parsedIds.tmdbId,
            season = parsedIds.season,
            episode = parsedIds.episode,
        )
        if (request.clearLogoUrl.isNullOrBlank() && parsedIds.tmdbId != null) {
            launchClearLogoFetch(
                mediaType = request.mediaType,
                tmdbId = parsedIds.tmdbId,
            )
        }

        if (emptyUrlError == null && !promptResume) {
            prepareMediaUrl(
                streamUrl = currentStreamUrl,
                startPositionMs = 0L,
                externalSubtitles = activeExternalSubtitles,
            )
            startPollingLoop()
        }
    }

    fun confirmResume() {
        val resumeMs = _uiState.value.pendingResumePositionMs ?: return
        _uiState.update {
            it.copy(
                pendingResumePositionMs = null,
                isBuffering = true,
                curtainStage = CurtainLoadStage.CONNECTING,
            )
        }
        resumePositionForLifecycleMs = resumeMs
        if (currentStreamUrl.isNotBlank()) {
            prepareMediaUrl(
                streamUrl = currentStreamUrl,
                startPositionMs = resumeMs,
                externalSubtitles = activeExternalSubtitles,
            )
            startPollingLoop()
        }
    }

    fun startOver() {
        _uiState.update {
            it.copy(
                pendingResumePositionMs = null,
                currentPositionMs = 0L,
                isBuffering = true,
                curtainStage = CurtainLoadStage.CONNECTING,
            )
        }
        resumePositionForLifecycleMs = 0L
        if (currentStreamUrl.isNotBlank()) {
            prepareMediaUrl(
                streamUrl = currentStreamUrl,
                startPositionMs = 0L,
                externalSubtitles = activeExternalSubtitles,
            )
            startPollingLoop()
        }
    }

    fun togglePlayPause() {
        val exo = _player.value ?: return
        if (exo.playWhenReady && exo.playbackState != Player.STATE_ENDED) {
            exo.pause()
        } else {
            if (exo.playbackState == Player.STATE_ENDED) {
                exo.seekTo(0L)
            }
            exo.play()
        }
        _uiState.update { it.copy(isPaused = !exo.playWhenReady) }
    }

    fun setPlaying(play: Boolean) {
        val exo = _player.value ?: return
        if (play) {
            if (exo.playbackState == Player.STATE_ENDED) {
                exo.seekTo(0L)
            }
            exo.play()
        } else {
            exo.pause()
        }
        _uiState.update { it.copy(isPaused = !exo.playWhenReady) }
    }

    fun seekBy(deltaMs: Long) {
        val exo = _player.value ?: return
        if (_uiState.value.isLive) return
        val knownDur = exo.duration.takeIf { it > 0L && it != C.TIME_UNSET } ?: _uiState.value.durationMs
        val target = ProgressiveSeekPolicy.clampSeekTargetMs(exo.currentPosition + deltaMs, knownDur)
        exo.seekTo(target)
        _uiState.update { it.copy(currentPositionMs = target) }
        evaluateVodMarkersAt(positionMs = target, durationMs = knownDur)
    }

    fun seekTo(positionMs: Long) {
        val exo = _player.value ?: return
        if (_uiState.value.isLive) return
        val knownDur = exo.duration.takeIf { it > 0L && it != C.TIME_UNSET } ?: _uiState.value.durationMs
        val clamped = ProgressiveSeekPolicy.clampSeekTargetMs(positionMs, knownDur)
        exo.seekTo(clamped)
        _uiState.update { it.copy(currentPositionMs = clamped) }
        evaluateVodMarkersAt(positionMs = clamped, durationMs = knownDur)
    }

    fun skipActiveSegment() {
        val segment = _uiState.value.activeSkipSegment ?: return
        val exo = _player.value ?: return
        dismissedSkipSegmentKeys.add(segment.stableKey)
        autoSkippedSegmentKeys.add(segment.stableKey)
        val knownDur = exo.duration.takeIf { it > 0L && it != C.TIME_UNSET } ?: _uiState.value.durationMs
        val target = if (knownDur > 0L) segment.endMs.coerceIn(0L, knownDur) else segment.endMs.coerceAtLeast(0L)
        exo.seekTo(target)
        _uiState.update {
            it.copy(
                currentPositionMs = target,
                activeSkipSegment = null,
            )
        }
        val toastText = if (segment.type == SkipSegmentType.RECAP) "Skipped Recap" else "Skipped Intro"
        showSkipToast(toastText)
    }

    fun dismissActiveSkipSegment() {
        val segment = _uiState.value.activeSkipSegment ?: return
        dismissedSkipSegmentKeys.add(segment.stableKey)
        _uiState.update { it.copy(activeSkipSegment = null) }
    }

    fun minimizeToEpgPiP(): Boolean {
        val state = _uiState.value
        val activeChannel = state.currentLiveChannel ?: return false
        if (!state.isLive || currentStreamUrl.isBlank()) return false
        val (sessionGroupId, sessionCustomGroupId) = ActiveLiveSessionStore.drawerKeyToGroup(state.selectedLiveDrawerGroupKey)
        activeLiveSessionStore.updateActiveChannel(
            groupId = sessionGroupId,
            customGroupId = sessionCustomGroupId,
            channelId = activeChannel.id,
            source = LiveSessionUpdateSource.FULLSCREEN_PLAYER,
        )
        val request = PlaybackRequest.LiveChannel(
            channelId = activeChannel.id,
            streamUrl = currentStreamUrl,
            channelName = activeChannel.effectiveName,
            logoUrl = activeChannel.logoUrl,
            currentProgramTitle = state.currentLiveInfo?.currentTitle ?: state.subtitleText,
            categoryId = activeChannel.categoryId,
            channelIdsOrder = windowLiveChannelIds(state.liveChannels, state.currentLiveChannelIndex),
            customGroupId = sessionCustomGroupId,
        )
        handedOffToEpgPip = true
        cancelAsyncPlaybackWork()
        activeRequest = null
        activeVodRequest = null
        wasReleasedByLifecycle = false
        _uiState.update {
            it.copy(
                showTrackPicker = false,
                showChannelDrawer = false,
                showBackupPicker = false,
                isLoadingBackupPicker = false,
                backupCandidates = emptyList(),
                errorMessage = null,
                pendingResumePositionMs = null,
                shouldExit = false,
                nextEpisodePicker = NextEpisodeStreamPickerState(),
            )
        }
        _player.value = null
        livePiPController.enterEpgPiP(
            request = request,
            decodedStreamBadge = state.liveStreamSpecsBadge,
        )
        return true
    }

    fun zapRelative(delta: Int) {
        val state = _uiState.value
        if (!state.isLive || state.liveChannels.isEmpty()) return
        val stepped = surfDebounceController.step(
            channels = state.liveChannels,
            activeChannelId = state.currentLiveChannel?.id,
            activeIndex = state.currentLiveChannelIndex,
            delta = delta,
        )
        if (stepped == null) {
            surfEpgLoadJob?.cancel()
            _uiState.update {
                it.copy(
                    pendingSurfChannel = null,
                    pendingSurfChannelIndex = null,
                    pendingSurfInfo = null,
                )
            }
            triggerLiveBannerTimeout()
            return
        }
        val (targetChannel, nextIndex) = stepped
        surfEpgLoadJob?.cancel()
        liveBannerJob?.cancel()

        val displayNumber = targetChannel.effectiveChannelNumber ?: (nextIndex + 1)
        val cachedNow = state.liveDrawerNowPlaying[targetChannel.id]
        val instantSummary = LiveChannelProgramSummary(
            channel = targetChannel,
            displayNumber = displayNumber,
            currentTitle = cachedNow?.programTitle?.takeIf { it.isNotBlank() } ?: "Live Broadcast",
            currentTimeRange = cachedNow?.timeRange,
            nextTitle = null,
            nextTimeRange = null,
            elapsedFraction = cachedNow?.progressFraction ?: 0f,
            currentStartEpoch = 0L,
            currentEndEpoch = 0L,
        )

        _uiState.update {
            it.copy(
                pendingSurfChannel = targetChannel,
                pendingSurfChannelIndex = nextIndex,
                pendingSurfInfo = instantSummary,
                showLiveInfoBanner = true,
            )
        }

        val epgId = targetChannel.effectiveEpgChannelId
        if (!epgId.isNullOrBlank()) {
            surfEpgLoadJob = viewModelScope.launch {
                val nowMs = System.currentTimeMillis()
                val programs = runCatching {
                    epgQueryHelper.loadProgramsInWindow(
                        epgChannelIds = listOf(epgId),
                        windowStartEpoch = nowMs - EPG_WINDOW_BEFORE_MS,
                        windowEndEpoch = nowMs + EPG_WINDOW_AFTER_MS,
                    )[epgId].orEmpty()
                }.getOrDefault(emptyList())
                val active = programs.firstOrNull { nowMs in it.startEpoch until it.endEpoch }
                val next = programs.firstOrNull { it.startEpoch >= (active?.endEpoch ?: nowMs) }
                val elapsed = active?.let {
                    EpgQueryHelper.computeElapsedProgress(it.startEpoch, it.endEpoch, nowMs)
                } ?: 0f
                _uiState.update { current ->
                    if (current.pendingSurfChannel?.id != targetChannel.id) {
                        current
                    } else {
                        current.copy(
                            pendingSurfInfo = LiveChannelProgramSummary(
                                channel = targetChannel,
                                displayNumber = displayNumber,
                                currentTitle = active?.title ?: "Live Broadcast",
                                currentTimeRange = active?.let { prog ->
                                    EpgQueryHelper.formatClockRange(prog.startEpoch, prog.endEpoch)
                                },
                                nextTitle = next?.title,
                                nextTimeRange = next?.let { prog ->
                                    EpgQueryHelper.formatClockRange(prog.startEpoch, prog.endEpoch)
                                },
                                elapsedFraction = elapsed,
                                currentStartEpoch = active?.startEpoch ?: 0L,
                                currentEndEpoch = active?.endEpoch ?: 0L,
                            ),
                        )
                    }
                }
            }
        }
    }

    fun commitPendingSurf() {
        surfEpgLoadJob?.cancel()
        surfDebounceController.commitNow()
    }

    fun cancelPendingSurf() {
        surfDebounceController.cancel()
        surfEpgLoadJob?.cancel()
        if (_uiState.value.pendingSurfChannel != null || _uiState.value.pendingSurfInfo != null) {
            _uiState.update {
                it.copy(
                    pendingSurfChannel = null,
                    pendingSurfChannelIndex = null,
                    pendingSurfInfo = null,
                    showLiveInfoBanner = false,
                )
            }
        }
    }

    fun selectChannel(channel: ChannelEntity) {
        val state = _uiState.value
        if (!state.isLive) return
        cancelPendingSurf()
        val existingIdx = state.liveChannels.indexOfFirst { it.id == channel.id }
        val targetList = when {
            state.liveDrawerGroupChannels.any { it.id == channel.id } -> state.liveDrawerGroupChannels
            existingIdx >= 0 -> state.liveChannels
            state.liveDrawerTab == LiveDrawerTab.FAVORITES && state.liveFavoriteChannels.any { it.id == channel.id } ->
                state.liveFavoriteChannels
            state.liveDrawerTab == LiveDrawerTab.RECENT && state.liveRecentChannels.any { it.id == channel.id } ->
                state.liveRecentChannels
            else -> listOf(channel) + state.liveChannels
        }
        val index = targetList.indexOfFirst { it.id == channel.id }.coerceAtLeast(0)
        val updatedGroupLabel = state.liveDrawerGroups
            .firstOrNull { it.key == state.selectedLiveDrawerGroupKey }
            ?.label
            ?.takeIf { it.isNotBlank() }
            ?: state.currentLiveGroupLabel
        _uiState.update {
            it.copy(
                liveChannels = targetList,
                currentLiveGroupLabel = updatedGroupLabel,
                showChannelDrawer = false,
            )
        }
        switchLiveChannel(channel = targetList[index], index = index)
    }

    fun flipToPreviousChannel() {
        val state = _uiState.value
        if (!state.isLive) return
        cancelPendingSurf()
        val currentId = state.currentLiveChannel?.id
        val inMemoryPrev = previousChannelHistory.flipTarget()
        if (inMemoryPrev != null && inMemoryPrev.id != currentId) {
            val idx = state.liveChannels.indexOfFirst { it.id == inMemoryPrev.id }
            if (idx >= 0) {
                switchLiveChannel(channel = state.liveChannels[idx], index = idx)
            } else {
                val targetGroupKey = inMemoryPrev.categoryId
                    ?.takeIf { it > 0L }
                    ?.let { LiveLineupOrganizerStore.categoryGroupKey(it) }
                    ?: DRAWER_GROUP_ALL
                val updated = listOf(inMemoryPrev) + state.liveChannels
                _uiState.update {
                    it.copy(
                        liveChannels = updated,
                        selectedLiveDrawerGroupKey = targetGroupKey,
                    )
                }
                switchLiveChannel(channel = inMemoryPrev, index = 0)
            }
            return
        }
        viewModelScope.launch {
            val prevId = withContext(Dispatchers.IO) {
                recentLiveChannelsStore.getPreviousChannelId(currentId)
            }
            val fetched = prevId?.let { id ->
                withContext(Dispatchers.IO) {
                    runCatching { channelDao.getById(id) }.getOrNull()?.takeUnless { it.isHidden }
                }
            }
            if (fetched == null || fetched.id == currentId) {
                showSkipToast("No previous channel yet", durationMs = NO_PREVIOUS_CHANNEL_TOAST_MS)
                return@launch
            }
            val latestChannels = _uiState.value.liveChannels
            val idx = latestChannels.indexOfFirst { it.id == fetched.id }
            if (idx >= 0) {
                switchLiveChannel(channel = latestChannels[idx], index = idx)
            } else {
                val targetGroupKey = fetched.categoryId
                    ?.takeIf { it > 0L }
                    ?.let { LiveLineupOrganizerStore.categoryGroupKey(it) }
                    ?: DRAWER_GROUP_ALL
                val updated = listOf(fetched) + latestChannels
                _uiState.update {
                    it.copy(
                        liveChannels = updated,
                        selectedLiveDrawerGroupKey = targetGroupKey,
                    )
                }
                switchLiveChannel(channel = fetched, index = 0)
            }
        }
    }

    private fun switchLiveChannel(
        channel: ChannelEntity,
        index: Int,
    ) {
        reconnectJob?.cancel()
        surfDebounceController.cancel()
        surfEpgLoadJob?.cancel()
        backupLookupJob?.cancel()
        liveReconnectPolicy.reset()
        subtitleDelayBuffer.clear()
        latestVideoWidth = 0
        latestVideoHeight = 0
        currentStreamUrl = channel.streamUrl.trim()
        resumePositionForLifecycleMs = 0L
        previousChannelHistory.onChannelStarted(channel)
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { recentLiveChannelsStore.recordTuned(channel.id) }
        }
        val channelAspectOverride = channelAspectRatioStore.getMode(channel.id)
        val resolvedLiveAspect = when (channelAspectOverride) {
            ChannelAspectMode.FIT -> VideoAspectRatioMode.FIT
            ChannelAspectMode.FILL -> VideoAspectRatioMode.ZOOM
            null -> defaultAspectRatioPref
        }
        aspectRatioOverriddenInSession = channelAspectOverride != null

        _uiState.update {
            it.copy(
                title = channel.effectiveName,
                logoOrArtworkUrl = channel.logoUrl,
                backdropUrl = channel.logoUrl,
                streamUrl = currentStreamUrl,
                aspectRatioMode = resolvedLiveAspect,
                currentLiveChannel = channel,
                previousLiveChannel = previousChannelHistory.flipTarget(),
                currentLiveChannelIndex = index,
                pendingSurfChannel = null,
                pendingSurfChannelIndex = null,
                pendingSurfInfo = null,
                isBuffering = true,
                hasRenderedFirstFrame = false,
                curtainStage = CurtainLoadStage.TUNING_CHANNEL,
                isPaused = false,
                videoAudioBadge = null,
                streamBadges = emptyList(),
                streamSpecsLine = null,
                liveStreamSpecsBadge = null,
                cues = emptyList(),
                reconnectingAttempt = null,
                errorMessage = if (currentStreamUrl.isBlank()) "Stream URL is empty for this channel." else null,
                showBackupPicker = false,
                isLoadingBackupPicker = false,
                backupCandidates = emptyList(),
            )
        }

        val (sessionGroupId, sessionCustomGroupId) = ActiveLiveSessionStore.drawerKeyToGroup(
            _uiState.value.selectedLiveDrawerGroupKey,
        )
        activeLiveSessionStore.updateActiveChannel(
            groupId = sessionGroupId,
            customGroupId = sessionCustomGroupId,
            channelId = channel.id,
            source = LiveSessionUpdateSource.FULLSCREEN_PLAYER,
        )

        val liveReq = PlaybackRequest.LiveChannel(
            channelId = channel.id,
            streamUrl = currentStreamUrl,
            channelName = channel.effectiveName,
            logoUrl = channel.logoUrl,
            categoryId = channel.categoryId,
            channelIdsOrder = windowLiveChannelIds(_uiState.value.liveChannels, index),
            customGroupId = sessionCustomGroupId,
        )
        livePiPController.updateActiveLiveChannel(
            request = liveReq,
            isBuffering = currentStreamUrl.isNotBlank(),
            isPlaying = false,
            errorMessage = if (currentStreamUrl.isBlank()) "Stream URL is empty for this channel." else null,
        )

        updateLiveEpgInfo(channel = channel, displayIndex = index)
        triggerLiveBannerTimeout()

        if (currentStreamUrl.isNotBlank()) {
            prepareMediaUrl(streamUrl = currentStreamUrl, startPositionMs = 0L)
            startPollingLoop()
        }
    }

    fun toggleChannelDrawer(show: Boolean) {
        if (!_uiState.value.isLive) return
        if (show) {
            cancelPendingSurf()
        }
        _uiState.update { it.copy(showChannelDrawer = show) }
        if (show) {
            refreshDrawerListsAndNowPlaying()
        }
    }

    fun selectLiveDrawerTab(tab: LiveDrawerTab) {
        if (!_uiState.value.isLive) return
        val groupKey = when (tab) {
            LiveDrawerTab.FAVORITES -> DRAWER_GROUP_FAVORITES
            LiveDrawerTab.RECENT -> DRAWER_GROUP_RECENT
            LiveDrawerTab.CURRENT_GROUP -> _uiState.value.currentLiveChannel?.categoryId
                ?.takeIf { it > 0L }
                ?.let { LiveLineupOrganizerStore.categoryGroupKey(it) }
                ?: DRAWER_GROUP_ALL
        }
        selectLiveDrawerGroup(groupKey)
    }

    fun selectLiveDrawerGroup(groupKey: String) {
        if (!_uiState.value.isLive) return
        val cleanKey = groupKey.trim().ifEmpty { DRAWER_GROUP_ALL }
        val mappedTab = when (cleanKey) {
            DRAWER_GROUP_FAVORITES -> LiveDrawerTab.FAVORITES
            DRAWER_GROUP_RECENT -> LiveDrawerTab.RECENT
            else -> LiveDrawerTab.CURRENT_GROUP
        }
        _uiState.update {
            it.copy(
                selectedLiveDrawerGroupKey = cleanKey,
                liveDrawerTab = mappedTab,
                liveDrawerFavoritesOnly = mappedTab == LiveDrawerTab.FAVORITES,
            )
        }
        val (sessionGroupId, sessionCustomGroupId) = ActiveLiveSessionStore.drawerKeyToGroup(cleanKey)
        activeLiveSessionStore.updateActiveGroup(
            groupId = sessionGroupId,
            customGroupId = sessionCustomGroupId,
            source = LiveSessionUpdateSource.FULLSCREEN_PLAYER,
        )
        loadDrawerGroupChannelsAndEpg(cleanKey)
    }

    private fun refreshDrawerListsAndNowPlaying() {
        drawerEpgLoadJob?.cancel()
        drawerEpgLoadJob = viewModelScope.launch {
            val secrets = runCatching { vaultRepository.currentSecrets() }.getOrNull()
            val prefs = runCatching { vaultRepository.playbackPrefs.first() }.getOrNull()
            val activeProfileId = secrets?.activeIptvProfileId
            val pinnedLower = prefs?.pinnedLiveCategories.orEmpty().mapTo(HashSet()) { it.trim().lowercase() }
            val organizerState = liveLineupOrganizerStore.currentState()
            val orderIndexByKey = organizerState.groupOrder
                .mapIndexed { idx, key -> key to idx }
                .toMap()

            val sources = withContext(Dispatchers.IO) {
                runCatching { iptvSourceDao.getAllOnce() }.getOrDefault(emptyList())
            }
            val scope = ActiveIptvFilter.resolveSqlSourceScope(sources, activeProfileId)
            val allowedSourceSet = if (scope.useSourceFilter == 1) {
                if (scope.isEmptyMatch) emptySet() else scope.sourceIds.toSet()
            } else {
                null
            }

            val allCategories = withContext(Dispatchers.IO) {
                runCatching { categoryDao.getAll().first() }.getOrDefault(emptyList())
            }
            val scopedCategories = if (allowedSourceSet == null) {
                allCategories
            } else {
                allCategories.filter { it.sourceId in allowedSourceSet }
            }
            val visibleCategoryIds = scopedCategories.filterNot { it.isHidden }.mapTo(HashSet()) { it.id }

            val countsByCat = if (scope.isEmptyMatch) {
                emptyMap()
            } else {
                withContext(Dispatchers.IO) {
                    runCatching {
                        channelDao.observeCategoryChannelCounts(
                            useSourceFilter = scope.useSourceFilter,
                            sourceIds = scope.sourceIds,
                        ).first()
                    }.getOrDefault(emptyList()).associate { it.categoryId to it.channelCount }
                }
            }
            val allVisibleCount = if (scope.isEmptyMatch) {
                0
            } else {
                withContext(Dispatchers.IO) {
                    runCatching {
                        channelDao.observeVisibleChannelCount(
                            useSourceFilter = scope.useSourceFilter,
                            sourceIds = scope.sourceIds,
                        ).first()
                    }.getOrDefault(0)
                }
            }
            val favCount = if (scope.isEmptyMatch) {
                0
            } else {
                withContext(Dispatchers.IO) {
                    runCatching {
                        channelDao.observeFavoriteChannelCount(
                            useSourceFilter = scope.useSourceFilter,
                            sourceIds = scope.sourceIds,
                        ).first()
                    }.getOrDefault(0)
                }
            }
            val favorites = if (scope.isEmptyMatch) {
                emptyList()
            } else {
                withContext(Dispatchers.IO) {
                    runCatching {
                        channelDao.observeVisibleFavorites(
                            useSourceFilter = scope.useSourceFilter,
                            sourceIds = scope.sourceIds,
                            limit = MAX_DRAWER_TAB_CHANNELS,
                        ).first()
                    }.getOrDefault(emptyList())
                }
            }
            val recentIds = withContext(Dispatchers.IO) {
                recentLiveChannelsStore.recentChannelIds()
            }
            val recents = if (recentIds.isEmpty()) {
                emptyList()
            } else {
                withContext(Dispatchers.IO) {
                    val fetched = runCatching { channelDao.getByIds(recentIds) }.getOrDefault(emptyList())
                    val byId = fetched.associateBy { it.id }
                    recentIds.mapNotNull { id ->
                        val ch = byId[id] ?: return@mapNotNull null
                        if (allowedSourceSet != null && ch.sourceId !in allowedSourceSet) return@mapNotNull null
                        ch
                    }
                }
            }

            // Batch hydrate custom group counts
            val allCustomChannelIds = organizerState.customGroups
                .asSequence()
                .flatMap { it.channelIds.asSequence() }
                .filter { it > 0L }
                .distinct()
                .toList()
            val validCustomById = if (allCustomChannelIds.isEmpty() || scope.isEmptyMatch) {
                emptyMap()
            } else {
                withContext(Dispatchers.IO) {
                    val fetched = ArrayList<ChannelEntity>()
                    allCustomChannelIds.chunked(500).forEach { chunk ->
                        fetched.addAll(runCatching { channelDao.getByIds(chunk) }.getOrDefault(emptyList()))
                    }
                    fetched.filter { allowedSourceSet == null || it.sourceId in allowedSourceSet }
                        .associateBy { it.id }
                }
            }

            val customGroupItems = organizerState.customGroups
                .mapIndexed { idx, group ->
                    val key = LiveLineupOrganizerStore.customGroupKey(group.id)
                    val count = group.channelIds.count { it in validCustomById }
                    val item = LiveDrawerGroupItem(
                        key = key,
                        label = group.name,
                        count = count,
                        kind = LiveDrawerGroupKind.CUSTOM,
                        customGroupId = group.id,
                    )
                    Triple(orderIndexByKey[key] ?: Int.MAX_VALUE, idx, item)
                }
                .sortedWith(compareBy<Triple<Int, Int, LiveDrawerGroupItem>> { it.first }.thenBy { it.second })
                .map { it.third }

            val providerItems = scopedCategories
                .filterNot { it.isHidden }
                .mapIndexed { idx, cat ->
                    val key = LiveLineupOrganizerStore.categoryGroupKey(cat.id)
                    val isPinned = cat.name.trim().lowercase() in pinnedLower
                    val item = LiveDrawerGroupItem(
                        key = key,
                        label = cat.name,
                        count = countsByCat[cat.id] ?: 0,
                        kind = LiveDrawerGroupKind.PROVIDER_CATEGORY,
                        categoryId = cat.id,
                    )
                    Triple(if (isPinned) 0 else 1, orderIndexByKey[key] ?: (100_000 + idx), item)
                }
                .sortedWith(compareBy<Triple<Int, Int, LiveDrawerGroupItem>> { it.first }.thenBy { it.second })
                .map { it.third }

            val groups = buildList {
                add(LiveDrawerGroupItem(DRAWER_GROUP_FAVORITES, "Favorites", favCount, LiveDrawerGroupKind.FAVORITES))
                if (recents.isNotEmpty()) {
                    add(LiveDrawerGroupItem(DRAWER_GROUP_RECENT, "Recent", recents.size, LiveDrawerGroupKind.RECENT))
                }
                addAll(customGroupItems)
                add(LiveDrawerGroupItem(DRAWER_GROUP_ALL, "All Channels", allVisibleCount, LiveDrawerGroupKind.ALL))
                addAll(providerItems)
            }

            val currentSelectedKey = _uiState.value.selectedLiveDrawerGroupKey
            val resolvedKey = when {
                groups.any { it.key == currentSelectedKey } -> currentSelectedKey
                else -> {
                    val activeCatId = _uiState.value.currentLiveChannel?.categoryId
                    if (activeCatId != null && activeCatId in visibleCategoryIds) {
                        LiveLineupOrganizerStore.categoryGroupKey(activeCatId)
                    } else {
                        DRAWER_GROUP_ALL
                    }
                }
            }
            val effectiveTab = when (resolvedKey) {
                DRAWER_GROUP_FAVORITES -> LiveDrawerTab.FAVORITES
                DRAWER_GROUP_RECENT -> LiveDrawerTab.RECENT
                else -> LiveDrawerTab.CURRENT_GROUP
            }
            _uiState.update {
                it.copy(
                    liveDrawerTab = effectiveTab,
                    liveDrawerFavoritesOnly = effectiveTab == LiveDrawerTab.FAVORITES,
                    liveDrawerGroups = groups,
                    selectedLiveDrawerGroupKey = resolvedKey,
                    liveFavoriteChannels = favorites,
                    liveRecentChannels = recents,
                )
            }
            loadDrawerGroupChannelsAndEpg(resolvedKey)
        }
    }

    private fun loadDrawerGroupChannelsAndEpg(groupKey: String) {
        drawerGroupLoadJob?.cancel()
        drawerGroupLoadJob = viewModelScope.launch {
            val activeProfileId = runCatching { vaultRepository.currentSecrets().activeIptvProfileId }.getOrNull()
            val sources = withContext(Dispatchers.IO) {
                runCatching { iptvSourceDao.getAllOnce() }.getOrDefault(emptyList())
            }
            val scope = ActiveIptvFilter.resolveSqlSourceScope(sources, activeProfileId)
            val allowedSourceSet = if (scope.useSourceFilter == 1) {
                if (scope.isEmptyMatch) emptySet() else scope.sourceIds.toSet()
            } else {
                null
            }
            val activeChannel = _uiState.value.currentLiveChannel

            val channels: List<ChannelEntity> = when {
                groupKey == DRAWER_GROUP_FAVORITES -> {
                    if (scope.isEmptyMatch) {
                        emptyList()
                    } else {
                        withContext(Dispatchers.IO) {
                            runCatching {
                                channelDao.observeVisibleFavorites(
                                    useSourceFilter = scope.useSourceFilter,
                                    sourceIds = scope.sourceIds,
                                    limit = MAX_DRAWER_GROUP_CHANNELS,
                                ).first()
                            }.getOrDefault(emptyList())
                        }
                    }
                }
                groupKey == DRAWER_GROUP_RECENT -> {
                    val recentIds = withContext(Dispatchers.IO) { recentLiveChannelsStore.recentChannelIds() }
                    if (recentIds.isEmpty()) {
                        emptyList()
                    } else {
                        withContext(Dispatchers.IO) {
                            val fetched = runCatching { channelDao.getByIds(recentIds) }.getOrDefault(emptyList())
                            val byId = fetched.associateBy { it.id }
                            recentIds.mapNotNull { id ->
                                val ch = byId[id] ?: return@mapNotNull null
                                if (allowedSourceSet != null && ch.sourceId !in allowedSourceSet) return@mapNotNull null
                                ch
                            }
                        }
                    }
                }
                groupKey.startsWith("custom:") -> {
                    val customId = groupKey.removePrefix("custom:")
                    val group = liveLineupOrganizerStore.getCustomGroup(customId)
                    if (group == null || group.channelIds.isEmpty() || scope.isEmptyMatch) {
                        emptyList()
                    } else {
                        withContext(Dispatchers.IO) {
                            val fetched = ArrayList<ChannelEntity>()
                            group.channelIds.chunked(500).forEach { chunk ->
                                fetched.addAll(runCatching { channelDao.getByIds(chunk) }.getOrDefault(emptyList()))
                            }
                            val byId = fetched
                                .filter { allowedSourceSet == null || it.sourceId in allowedSourceSet }
                                .associateBy { it.id }
                            group.channelIds.mapNotNull { byId[it] }.take(MAX_DRAWER_GROUP_CHANNELS)
                        }
                    }
                }
                groupKey.startsWith("cat:") -> {
                    val catId = groupKey.removePrefix("cat:").toLongOrNull()
                    if (catId == null || catId <= 0L || scope.isEmptyMatch) {
                        emptyList()
                    } else {
                        withContext(Dispatchers.IO) {
                            val loaded = runCatching {
                                channelDao.observeVisibleByCategory(
                                    categoryId = catId,
                                    useSourceFilter = scope.useSourceFilter,
                                    sourceIds = scope.sourceIds,
                                    limit = MAX_DRAWER_GROUP_CHANNELS,
                                ).first()
                            }.getOrDefault(emptyList())
                            if (activeChannel != null &&
                                activeChannel.categoryId == catId &&
                                loaded.none { it.id == activeChannel.id }
                            ) {
                                listOf(activeChannel) + loaded
                            } else {
                                loaded
                            }
                        }
                    }
                }
                else -> {
                    if (scope.isEmptyMatch) {
                        emptyList()
                    } else {
                        withContext(Dispatchers.IO) {
                            val loaded = runCatching {
                                channelDao.observeVisibleAllCapped(
                                    useSourceFilter = scope.useSourceFilter,
                                    sourceIds = scope.sourceIds,
                                    limit = MAX_DRAWER_GROUP_CHANNELS,
                                ).first()
                            }.getOrDefault(emptyList())
                            if (activeChannel != null && loaded.none { it.id == activeChannel.id }) {
                                listOf(activeChannel) + loaded
                            } else {
                                loaded
                            }
                        }
                    }
                }
            }

            _uiState.update { state ->
                if (state.selectedLiveDrawerGroupKey != groupKey) {
                    state
                } else {
                    state.copy(liveDrawerGroupChannels = channels)
                }
            }

            val epgIds = channels.mapNotNull { it.effectiveEpgChannelId }.distinct()
            if (epgIds.isEmpty()) return@launch
            val nowMs = System.currentTimeMillis()
            val programsByEpgId = withContext(Dispatchers.IO) {
                runCatching {
                    epgQueryHelper.loadProgramsInWindow(
                        epgChannelIds = epgIds,
                        windowStartEpoch = nowMs - EPG_WINDOW_BEFORE_MS,
                        windowEndEpoch = nowMs + EPG_WINDOW_AFTER_MS,
                    )
                }.getOrDefault(emptyMap())
            }
            val resolved = FastGuideNowPlayingResolver.resolve(
                channels = channels,
                programsByEpgId = programsByEpgId,
                nowMs = nowMs,
            )
            _uiState.update { state ->
                state.copy(liveDrawerNowPlaying = state.liveDrawerNowPlaying + resolved)
            }
        }
    }

    private suspend fun resolveGroupLabel(categoryId: Long?): String {
        if (categoryId == null || categoryId <= 0L) return "Group"
        return withContext(Dispatchers.IO) {
            runCatching {
                categoryDao.getAll().first().firstOrNull { it.id == categoryId }?.name
            }.getOrNull()?.trim()?.takeIf { it.isNotEmpty() } ?: "Group"
        }
    }

    fun toggleCurrentLiveChannelFavorite() {
        val state = _uiState.value
        val current = state.currentLiveChannel ?: return
        if (!state.isLive || current.id <= 0L) return
        val nextFav = !current.isFavorite
        val updated = current.copy(isFavorite = nextFav)
        _uiState.update { latest ->
            latest.copy(
                currentLiveChannel = updated,
                currentLiveInfo = latest.currentLiveInfo?.copy(channel = updated),
                liveChannels = latest.liveChannels.map { if (it.id == updated.id) updated else it },
                liveFavoriteChannels = if (nextFav) {
                    (latest.liveFavoriteChannels + updated).distinctBy { it.id }
                } else {
                    latest.liveFavoriteChannels.filterNot { it.id == updated.id }
                },
            )
        }
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { channelDao.setFavorite(channelId = updated.id, isFavorite = nextFav) }
        }
        showSkipToast(if (nextFav) "Added to Favorites" else "Removed from Favorites", durationMs = 1_500L)
    }

    fun openBackupPicker() {
        val state = _uiState.value
        val target = state.currentLiveChannel ?: return
        if (!state.isLive) return
        backupLookupJob?.cancel()
        _uiState.update {
            it.copy(
                showBackupPicker = true,
                isLoadingBackupPicker = true,
                backupCandidates = emptyList(),
            )
        }
        backupLookupJob = viewModelScope.launch {
            val found = withContext(Dispatchers.IO) {
                val activeProfileId = runCatching { vaultRepository.currentSecrets().activeIptvProfileId }.getOrNull()
                val sources = runCatching { iptvSourceDao.getAllOnce() }.getOrDefault(emptyList())
                val scope = ActiveIptvFilter.resolveSqlSourceScope(sources, activeProfileId)
                val allCategories = runCatching { categoryDao.getAll().first() }.getOrDefault(emptyList())
                val catNames = allCategories.associate { it.id to it.name }
                val hiddenCategoryIds = allCategories.filter { it.isHidden }.mapTo(HashSet()) { it.id }
                if (scope.isEmptyMatch) {
                    emptyList()
                } else {
                    ChannelBackupFinder.findBackups(
                        targetChannel = target,
                        channelDao = channelDao,
                        categoryNamesById = catNames,
                        hiddenCategoryIds = hiddenCategoryIds,
                        useSourceFilter = scope.useSourceFilter,
                        sourceIds = scope.sourceIds,
                    )
                }
            }
            _uiState.update { latest ->
                if (!latest.showBackupPicker || latest.currentLiveChannel?.id != target.id) {
                    latest
                } else {
                    latest.copy(
                        isLoadingBackupPicker = false,
                        backupCandidates = found,
                    )
                }
            }
        }
    }

    fun closeBackupPicker() {
        backupLookupJob?.cancel()
        _uiState.update {
            it.copy(
                showBackupPicker = false,
                isLoadingBackupPicker = false,
                backupCandidates = emptyList(),
            )
        }
    }

    fun selectBackupChannel(channel: ChannelEntity) {
        closeBackupPicker()
        val backupCatId = channel.categoryId?.takeIf { it > 0L }
        val backupGroupKey = backupCatId?.let { LiveLineupOrganizerStore.categoryGroupKey(it) }
        _uiState.update {
            it.copy(
                errorMessage = null,
                selectedLiveDrawerGroupKey = backupGroupKey ?: it.selectedLiveDrawerGroupKey,
            )
        }
        selectChannel(channel)
    }

    fun toggleLiveDrawerFavoritesOnly() {
        val next = if (_uiState.value.liveDrawerTab == LiveDrawerTab.FAVORITES) {
            LiveDrawerTab.CURRENT_GROUP
        } else {
            LiveDrawerTab.FAVORITES
        }
        selectLiveDrawerTab(next)
    }

    fun toggleTrackPicker(show: Boolean) {
        refreshTracksAndMetadata()
        _uiState.update { it.copy(showTrackPicker = show) }
    }

    fun openTrackPicker(tab: TrackPickerTab) {
        refreshTracksAndMetadata()
        _uiState.update {
            it.copy(
                showTrackPicker = true,
                selectedTrackTab = tab,
            )
        }
        if (tab == TrackPickerTab.SUBTITLES && !_uiState.value.isLive && !_uiState.value.onlineSubtitlesLoaded) {
            fetchOnlineSubtitles(force = false)
        }
    }

    fun selectTrackTab(tab: TrackPickerTab) {
        _uiState.update { it.copy(selectedTrackTab = tab) }
        if (tab == TrackPickerTab.SUBTITLES && !_uiState.value.isLive && !_uiState.value.onlineSubtitlesLoaded) {
            fetchOnlineSubtitles(force = false)
        }
    }

    fun cycleAspectRatio() {
        aspectRatioOverriddenInSession = true
        val state = _uiState.value
        if (state.isLive) {
            val nextMode = if (state.aspectRatioMode == VideoAspectRatioMode.FIT) {
                VideoAspectRatioMode.ZOOM
            } else {
                VideoAspectRatioMode.FIT
            }
            val storeMode = if (nextMode == VideoAspectRatioMode.ZOOM) {
                ChannelAspectMode.FILL
            } else {
                ChannelAspectMode.FIT
            }
            _uiState.update { it.copy(aspectRatioMode = nextMode) }
            val channelId = state.currentLiveChannel?.id
            if (channelId != null && channelId > 0L) {
                viewModelScope.launch(Dispatchers.IO) {
                    runCatching { channelAspectRatioStore.setMode(channelId, storeMode) }
                }
            }
            showSkipToast(if (storeMode == ChannelAspectMode.FILL) "Aspect Ratio: Fill" else "Aspect Ratio: Fit")
            return
        }
        val next = when (state.aspectRatioMode) {
            VideoAspectRatioMode.FIT -> VideoAspectRatioMode.ZOOM
            VideoAspectRatioMode.ZOOM -> VideoAspectRatioMode.FILL
            VideoAspectRatioMode.FILL -> VideoAspectRatioMode.FIT
        }
        _uiState.update { it.copy(aspectRatioMode = next) }
        viewModelScope.launch {
            runCatching {
                vaultRepository.updatePlaybackPrefs { current ->
                    current.copy(defaultAspectRatio = next)
                }
            }
        }
        val label = when (next) {
            VideoAspectRatioMode.FIT -> "Fit"
            VideoAspectRatioMode.ZOOM -> "Zoom"
            VideoAspectRatioMode.FILL -> "Fill"
        }
        showSkipToast("Aspect Ratio: $label")
    }

    fun updateSubtitleScale(scale: SubtitleScale) {
        _uiState.update { it.copy(subtitleScale = scale) }
        viewModelScope.launch {
            runCatching {
                vaultRepository.updatePlaybackPrefs { current ->
                    current.copy(subtitleScale = scale)
                }
            }
        }
    }

    fun updateSubtitleColor(color: SubtitleColorPreset) {
        _uiState.update { it.copy(subtitleColor = color) }
        viewModelScope.launch {
            runCatching {
                vaultRepository.updatePlaybackPrefs { current ->
                    current.copy(subtitleColor = color)
                }
            }
        }
    }

    fun updateSubtitleEdgeStyle(edgeStyle: SubtitleEdgeStyle) {
        _uiState.update { it.copy(subtitleEdgeStyle = edgeStyle) }
        viewModelScope.launch {
            runCatching {
                vaultRepository.updatePlaybackPrefs { current ->
                    current.copy(subtitleEdgeStyle = edgeStyle)
                }
            }
        }
    }

    fun updateSubtitleBackgroundOpacity(opacity: Int) {
        val clamped = opacity.coerceIn(0, 100)
        _uiState.update { it.copy(subtitleBackgroundOpacity = clamped) }
        viewModelScope.launch {
            runCatching {
                vaultRepository.updatePlaybackPrefs { current ->
                    current.copy(subtitleBackgroundOpacity = clamped)
                }
            }
        }
    }

    fun updateSubtitleBottomPaddingFraction(fraction: Float) {
        val clamped = fraction.coerceIn(0.03f, 0.25f)
        _uiState.update { it.copy(subtitleBottomPaddingFraction = clamped) }
        viewModelScope.launch {
            runCatching {
                vaultRepository.updatePlaybackPrefs { current ->
                    current.copy(subtitleBottomPaddingFraction = clamped)
                }
            }
        }
    }

    fun adjustSubtitleDelay(deltaMs: Long) {
        setSubtitleDelayMs(_uiState.value.subtitleDelayMs + deltaMs)
    }

    fun resetSubtitleDelay() {
        setSubtitleDelayMs(0L)
    }

    private fun setSubtitleDelayMs(rawMs: Long) {
        val next = SubtitleDelayBuffer.clampDelayMs(rawMs)
        playerController.setSubtitleLeadMs((-next).coerceAtLeast(0L))
        val posMs = _player.value?.currentPosition?.coerceAtLeast(0L) ?: _uiState.value.currentPositionMs
        val updatedCues = if (subtitleDelayBuffer.hasEntries()) {
            subtitleDelayBuffer.resolveCues(currentPositionMs = posMs, delayMs = next)
        } else {
            _uiState.value.cues
        }
        _uiState.update {
            it.copy(
                subtitleDelayMs = next,
                cues = updatedCues,
            )
        }
        if (next == 0L) {
            subtitleDelayTickJob?.cancel()
            subtitleDelayTickJob = null
        } else {
            ensureSubtitleDelayTicker()
        }
    }

    private fun ensureSubtitleDelayTicker() {
        if (subtitleDelayTickJob?.isActive == true) return
        subtitleDelayTickJob = viewModelScope.launch {
            while (isActive) {
                delay(SUBTITLE_DELAY_TICK_MS)
                val delayMs = _uiState.value.subtitleDelayMs
                if (delayMs == 0L) break
                val exo = _player.value ?: continue
                val posMs = exo.currentPosition.coerceAtLeast(0L)
                val resolved = subtitleDelayBuffer.resolveCues(
                    currentPositionMs = posMs,
                    delayMs = delayMs,
                )
                if (_uiState.value.cues != resolved) {
                    _uiState.update { it.copy(cues = resolved) }
                }
            }
        }
    }

    fun adjustAudioDelay(deltaMs: Int) {
        setAudioDelayMs(_uiState.value.audioDelayMs + deltaMs)
    }

    fun resetAudioDelay() {
        setAudioDelayMs(0)
    }

    private fun setAudioDelayMs(rawMs: Int) {
        val previous = _uiState.value.audioDelayMs
        val next = AudioDelayProcessor.clampDelayMs(rawMs)
        playerController.setAudioDelayMs(next)
        _uiState.update { it.copy(audioDelayMs = next) }
        val exo = _player.value
        val toggledActiveBoundary = (previous == 0 && next > 0) || (previous > 0 && next == 0)
        if (toggledActiveBoundary && exo != null && !_uiState.value.isLive) {
            exo.seekTo(exo.currentPosition.coerceAtLeast(0L))
        }
    }

    fun fetchOnlineSubtitles(force: Boolean = false) {
        val vod = activeVodRequest ?: return
        if (_uiState.value.isLive) return
        if (!force && (_uiState.value.isLoadingOnlineSubtitles || _uiState.value.onlineSubtitlesLoaded)) return

        val parsedIds = parseVodIdentifiers(vod)
        val cleanImdb = parsedIds.imdbId?.trim()?.takeIf { it.isNotEmpty() }
        if (cleanImdb == null) {
            _uiState.update {
                it.copy(
                    isLoadingOnlineSubtitles = false,
                    onlineSubtitlesLoaded = true,
                    onlineSubtitlesError = "IMDb ID unavailable for this title.",
                )
            }
            return
        }

        val stremioType = if (vod.mediaType.equals("tv", ignoreCase = true) ||
            vod.mediaType.equals("series", ignoreCase = true)
        ) {
            "series"
        } else {
            "movie"
        }
        val queryId = if (stremioType == "series" && parsedIds.season != null && parsedIds.episode != null) {
            "$cleanImdb:${parsedIds.season}:${parsedIds.episode}"
        } else {
            cleanImdb
        }

        onlineSubtitlesJob?.cancel()
        _uiState.update {
            it.copy(
                isLoadingOnlineSubtitles = true,
                onlineSubtitlesError = null,
            )
        }
        onlineSubtitlesJob = viewModelScope.launch {
            try {
                val fetched = addonRepository.fetchAggregatedSubtitles(
                    type = stremioType,
                    id = queryId,
                )
                val mapped = mapStremioSubtitles(fetched)
                _uiState.update {
                    it.copy(
                        onlineSubtitles = mapped,
                        isLoadingOnlineSubtitles = false,
                        onlineSubtitlesLoaded = true,
                        onlineSubtitlesError = if (mapped.isEmpty()) {
                            "No external subtitles found from enabled add-ons."
                        } else {
                            null
                        },
                    )
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                _uiState.update {
                    it.copy(
                        isLoadingOnlineSubtitles = false,
                        onlineSubtitlesLoaded = true,
                        onlineSubtitlesError = SafeNetworkError.summarize(t),
                    )
                }
            }
        }
    }

    fun selectExternalSubtitle(option: SubtitleTrackOption) {
        val exo = _player.value ?: return
        val cleanUrl = option.url.trim()
        if (cleanUrl.isEmpty() || currentStreamUrl.isBlank()) return

        val exactPosMs = exo.currentPosition.coerceAtLeast(0L)
        val wasPlaying = exo.playWhenReady
        val merged = listOf(option) + activeExternalSubtitles.filterNot { it.url.trim() == cleanUrl }
        activeExternalSubtitles = merged
        pendingExternalSubtitleId = "ext_sub_0"
        isTextTrackDisabledByUser = false
        subtitleDelayBuffer.clear()

        _uiState.update {
            it.copy(
                activeExternalSubtitleUrl = cleanUrl,
                hasRenderedFirstFrame = true,
            )
        }
        prepareMediaUrl(
            streamUrl = currentStreamUrl,
            startPositionMs = exactPosMs,
            externalSubtitles = activeExternalSubtitles,
            playWhenReady = wasPlaying,
        )
        showSkipToast("Subtitle: ${option.label}")
    }

    fun dismissUpNextCard() {
        upNextCountdownJob?.cancel()
        nextEpisodeCoordinator.dismiss()
        applyNextEpisodeState(nextEpisodeCoordinator.state)
    }

    fun openNextEpisodeManualPicker() {
        upNextCountdownJob?.cancel()
        val preload = nextEpisodeCoordinator.state.preloadState
        val hint = _uiState.value.nextEpisodeHint ?: return
        when (preload) {
            is NextEpisodePreloadState.NeedsManualSelection -> {
                _uiState.update {
                    it.copy(
                        showUpNextCard = false,
                        isLoadingNextEpisode = false,
                        nextEpisodePicker = NextEpisodeStreamPickerState(
                            isOpen = true,
                            hint = hint,
                            options = preload.options,
                            externalSubtitles = preload.externalSubtitles,
                            errorMessage = preload.message,
                        ),
                    )
                }
            }
            is NextEpisodePreloadState.Failed -> {
                _uiState.update {
                    it.copy(
                        showUpNextCard = false,
                        isLoadingNextEpisode = false,
                        nextEpisodePicker = NextEpisodeStreamPickerState(
                            isOpen = true,
                            hint = hint,
                            errorMessage = preload.message,
                        ),
                    )
                }
            }
            else -> playNextEpisode()
        }
    }

    fun closeNextEpisodePicker() {
        nextEpisodeJob?.cancel()
        _uiState.update {
            it.copy(
                isLoadingNextEpisode = false,
                nextEpisodePicker = NextEpisodeStreamPickerState(),
            )
        }
    }

    fun playNextEpisode() {
        val state = _uiState.value
        val hint = state.nextEpisodeHint ?: return
        if (state.isLoadingNextEpisode) return

        upNextCountdownJob?.cancel()
        val preloaded = nextEpisodeCoordinator.state.preloadState
        if (preloaded is NextEpisodePreloadState.Ready) {
            nextEpisodeJob?.cancel()
            nextEpisodeJob = viewModelScope.launch {
                transitionToNextEpisode(
                    hint = preloaded.hint,
                    streamUrl = preloaded.streamUrl,
                    fallbackCandidates = preloaded.fallbackCandidates,
                    externalSubtitles = preloaded.externalSubtitles,
                )
            }
            return
        }
        if (preloaded is NextEpisodePreloadState.NeedsManualSelection) {
            openNextEpisodeManualPicker()
            return
        }
        if (preloaded is NextEpisodePreloadState.Resolving && nextEpisodePreloadJob?.isActive == true) {
            val (nextTitle, nextSub) = splitVodTitleAndSubtitle(hint.streamTitle)
            _uiState.update {
                it.copy(
                    title = nextTitle,
                    subtitleText = nextSub,
                    backdropUrl = hint.backdropUrl ?: it.backdropUrl,
                    clearLogoUrl = hint.clearLogoUrl ?: it.clearLogoUrl,
                    hasRenderedFirstFrame = false,
                    curtainStage = CurtainLoadStage.CONNECTING_DEBRID,
                    showUpNextCard = false,
                    isLoadingNextEpisode = true,
                )
            }
            nextEpisodeJob?.cancel()
            nextEpisodeJob = viewModelScope.launch {
                nextEpisodePreloadJob?.join()
                val resolvedAfterJoin = nextEpisodeCoordinator.state.preloadState
                when (resolvedAfterJoin) {
                    is NextEpisodePreloadState.Ready -> transitionToNextEpisode(
                        hint = resolvedAfterJoin.hint,
                        streamUrl = resolvedAfterJoin.streamUrl,
                        fallbackCandidates = resolvedAfterJoin.fallbackCandidates,
                        externalSubtitles = resolvedAfterJoin.externalSubtitles,
                    )
                    is NextEpisodePreloadState.NeedsManualSelection -> {
                        _uiState.update {
                            it.copy(
                                isLoadingNextEpisode = false,
                                hasRenderedFirstFrame = true,
                                nextEpisodePicker = NextEpisodeStreamPickerState(
                                    isOpen = true,
                                    hint = hint,
                                    options = resolvedAfterJoin.options,
                                    externalSubtitles = resolvedAfterJoin.externalSubtitles,
                                    errorMessage = resolvedAfterJoin.message,
                                ),
                            )
                        }
                    }
                    is NextEpisodePreloadState.Failed -> {
                        _uiState.update {
                            it.copy(
                                isLoadingNextEpisode = false,
                                hasRenderedFirstFrame = true,
                                nextEpisodePicker = NextEpisodeStreamPickerState(
                                    isOpen = true,
                                    hint = hint,
                                    errorMessage = resolvedAfterJoin.message,
                                ),
                            )
                        }
                    }
                    else -> {
                        _uiState.update { it.copy(isLoadingNextEpisode = false) }
                        playNextEpisode()
                    }
                }
            }
            return
        }

        nextEpisodeJob?.cancel()
        nextEpisodeJob = viewModelScope.launch {
            val cleanImdb = hint.imdbId?.trim()?.takeIf { it.isNotEmpty() }
            if (cleanImdb == null) {
                _uiState.update {
                    it.copy(
                        showUpNextCard = false,
                        isLoadingNextEpisode = false,
                        nextEpisodePicker = NextEpisodeStreamPickerState(
                            isOpen = true,
                            hint = hint,
                            errorMessage = "IMDb ID missing for ${formatEpisodeTag(hint)}. Return to Details to pick a source.",
                        ),
                    )
                }
                return@launch
            }

            val (nextTitle, nextSub) = splitVodTitleAndSubtitle(hint.streamTitle)
            _uiState.update {
                it.copy(
                    title = nextTitle,
                    subtitleText = nextSub,
                    backdropUrl = hint.backdropUrl ?: it.backdropUrl,
                    clearLogoUrl = hint.clearLogoUrl ?: it.clearLogoUrl,
                    hasRenderedFirstFrame = false,
                    curtainStage = CurtainLoadStage.FETCHING_STREAM,
                    showUpNextCard = false,
                    isLoadingNextEpisode = true,
                )
            }

            val outcome = resolveNextEpisodeStreams(hint) { stage ->
                _uiState.update { it.copy(curtainStage = stage) }
            }
            when (outcome) {
                is NextEpisodePreloadState.Ready -> transitionToNextEpisode(
                    hint = outcome.hint,
                    streamUrl = outcome.streamUrl,
                    fallbackCandidates = outcome.fallbackCandidates,
                    externalSubtitles = outcome.externalSubtitles,
                )
                is NextEpisodePreloadState.NeedsManualSelection -> {
                    _uiState.update {
                        it.copy(
                            isLoadingNextEpisode = false,
                            hasRenderedFirstFrame = true,
                            nextEpisodePicker = NextEpisodeStreamPickerState(
                                isOpen = true,
                                hint = hint,
                                options = outcome.options,
                                externalSubtitles = outcome.externalSubtitles,
                                errorMessage = outcome.message,
                            ),
                        )
                    }
                }
                is NextEpisodePreloadState.Failed -> {
                    _uiState.update {
                        it.copy(
                            isLoadingNextEpisode = false,
                            hasRenderedFirstFrame = true,
                            nextEpisodePicker = NextEpisodeStreamPickerState(
                                isOpen = true,
                                hint = hint,
                                errorMessage = outcome.message,
                            ),
                        )
                    }
                }
                else -> _uiState.update { it.copy(isLoadingNextEpisode = false) }
            }
        }
    }

    fun selectNextEpisodeStream(optionIndex: Int) {
        val picker = _uiState.value.nextEpisodePicker
        val hint = picker.hint ?: return
        if (!picker.isOpen || picker.resolvingOptionId != null) return
        val selected = picker.options.getOrNull(optionIndex) ?: return

        if (selected.isDirectHttps && !selected.candidate.directUrl.isNullOrBlank()) {
            val remaining = picker.options.drop(optionIndex + 1).map { it.candidate }
            nextEpisodeJob?.cancel()
            nextEpisodeJob = viewModelScope.launch {
                transitionToNextEpisode(
                    hint = hint,
                    streamUrl = selected.candidate.directUrl.orEmpty(),
                    fallbackCandidates = remaining,
                    externalSubtitles = picker.externalSubtitles,
                )
            }
            return
        }

        nextEpisodeJob?.cancel()
        nextEpisodeJob = viewModelScope.launch {
            val rdToken = vaultRepository.currentSecrets().realDebridToken.trim()
            if (rdToken.isEmpty()) {
                _uiState.update {
                    it.copy(
                        nextEpisodePicker = it.nextEpisodePicker.copy(
                            resolvingOptionId = null,
                            errorMessage = "Real-Debrid token is required for torrent/magnet streams. Configure it in Settings.",
                        ),
                    )
                }
                return@launch
            }

            _uiState.update {
                it.copy(
                    nextEpisodePicker = it.nextEpisodePicker.copy(
                        resolvingOptionId = selected.id,
                        errorMessage = null,
                    ),
                )
            }

            val failoverQueue = picker.options.drop(optionIndex).map { it.candidate }
            try {
                val resolved = realDebridResolver.resolveFirstPlayable(
                    token = rdToken,
                    candidates = failoverQueue,
                    instantOnly = true,
                )
                val usedIdx = failoverQueue.indexOf(resolved.sourceCandidate).coerceAtLeast(0)
                val remaining = failoverQueue.drop(usedIdx + 1)
                transitionToNextEpisode(
                    hint = hint,
                    streamUrl = resolved.playbackUrl,
                    fallbackCandidates = remaining,
                    externalSubtitles = picker.externalSubtitles,
                )
            } catch (ce: CancellationException) {
                throw ce
            } catch (auth: RealDebridError.Unauthorized) {
                _uiState.update {
                    it.copy(
                        nextEpisodePicker = it.nextEpisodePicker.copy(
                            resolvingOptionId = null,
                            errorMessage = SafeNetworkError.sanitizeMessage(auth.detail),
                        ),
                    )
                }
            } catch (ex: RealDebridResolutionException) {
                _uiState.update {
                    it.copy(
                        nextEpisodePicker = it.nextEpisodePicker.copy(
                            resolvingOptionId = null,
                            errorMessage = SafeNetworkError.sanitizeMessage(ex.message),
                        ),
                    )
                }
            } catch (t: Throwable) {
                _uiState.update {
                    it.copy(
                        nextEpisodePicker = it.nextEpisodePicker.copy(
                            resolvingOptionId = null,
                            errorMessage = SafeNetworkError.summarize(t),
                        ),
                    )
                }
            }
        }
    }

    private suspend fun transitionToNextEpisode(
        hint: NextEpisodeHint,
        streamUrl: String,
        fallbackCandidates: List<DebridCandidate>,
        externalSubtitles: List<SubtitleTrackOption>,
    ) {
        val exo = _player.value
        if (exo != null && !_uiState.value.isLive) {
            saveVodProgress(
                positionMs = exo.currentPosition.coerceAtLeast(0L),
                durationMs = exo.duration.coerceAtLeast(0L),
                force = true,
            )
        }
        val previousVod = activeVodRequest
        val nextRequest = PlaybackRequest.VodStream(
            mediaKey = "tv:${hint.tmdbId}:s${hint.seasonNumber}:e${hint.episodeNumber}",
            title = hint.streamTitle,
            streamUrl = streamUrl,
            posterUrl = hint.posterUrl ?: previousVod?.posterUrl,
            backdropUrl = hint.backdropUrl ?: previousVod?.backdropUrl,
            clearLogoUrl = hint.clearLogoUrl ?: previousVod?.clearLogoUrl,
            tmdbId = hint.tmdbId.takeIf { it > 0L },
            imdbId = hint.imdbId ?: previousVod?.imdbId,
            seasonNumber = hint.seasonNumber,
            episodeNumber = hint.episodeNumber,
            resumePositionMs = 0L,
            mediaType = "tv",
            fallbackCandidates = fallbackCandidates,
            externalSubtitles = externalSubtitles,
            nextEpisodeHint = hint.remainingEpisodesInSeason.firstOrNull(),
        )
        pollJob?.cancel()
        reconnectJob?.cancel()
        failoverJob?.cancel()
        nextEpisodePreloadJob?.cancel()
        upNextCountdownJob?.cancel()
        skipSegmentsJob?.cancel()
        activeRequest = nextRequest
        wasReleasedByLifecycle = false
        isTextTrackDisabledByUser = false
        beginVodPlayback(nextRequest)
    }

    fun selectAudioTrack(track: AudioTrackUi) {
        val exo = _player.value ?: return
        val updated = TrackSelectionHelper.buildAudioSelectionParameters(
            current = exo.trackSelectionParameters,
            tracks = exo.currentTracks,
            groupIndex = track.groupIndex,
            trackIndex = track.trackIndex,
        )
        exo.trackSelectionParameters = updated
        refreshTracksAndMetadata(exo.currentTracks)
    }

    fun selectSubtitleTrack(track: SubtitleTrackUi) {
        val exo = _player.value ?: return
        isTextTrackDisabledByUser = track.isOffOption
        val updated = TrackSelectionHelper.buildSubtitleSelectionParameters(
            current = exo.trackSelectionParameters,
            tracks = exo.currentTracks,
            option = track,
        )
        exo.trackSelectionParameters = updated
        if (track.isOffOption) {
            _uiState.update { it.copy(cues = emptyList(), activeExternalSubtitleUrl = null) }
        }
        refreshTracksAndMetadata(exo.currentTracks)
    }

    fun retryPlayback() {
        val state = _uiState.value
        reconnectJob?.cancel()
        if (state.isLive) {
            liveReconnectPolicy.reset()
        }
        if (currentStreamUrl.isBlank()) {
            _uiState.update { it.copy(shouldExit = true) }
            return
        }
        _uiState.update {
            it.copy(
                errorMessage = null,
                reconnectingAttempt = null,
                isBuffering = true,
                curtainStage = if (state.isLive) CurtainLoadStage.TUNING_CHANNEL else CurtainLoadStage.CONNECTING,
            )
        }
        val resumeMs = if (state.isLive) 0L else (_player.value?.currentPosition ?: state.currentPositionMs).coerceAtLeast(0L)
        prepareMediaUrl(
            streamUrl = currentStreamUrl,
            startPositionMs = resumeMs,
            externalSubtitles = activeExternalSubtitles,
        )
        startPollingLoop()
    }

    fun hideCurrentLiveChannel() {
        val state = _uiState.value
        if (!state.isLive) return
        val channel = state.currentLiveChannel ?: return
        val currentList = state.liveChannels
        val idx = currentList.indexOfFirst { it.id == channel.id }
        val nextChannelId = if (idx >= 0) {
            currentList.getOrNull(idx + 1)?.id ?: currentList.getOrNull(idx - 1)?.id
        } else {
            currentList.firstOrNull { it.id != channel.id }?.id
        }
        warmTabStateStore.updateLiveTvFocusAfterChannelHidden(
            hiddenChannelId = channel.id,
            nextChannelId = nextChannelId,
        )
        exitPlayback()
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                runCatching { channelDao.setHidden(channelId = channel.id, isHidden = true) }
                runCatching { channelHealthTracker.clearChannel(channel.id) }
                runCatching { recentLiveChannelsStore.removeChannel(channel.id) }
            }
            _uiState.update {
                it.copy(
                    didHideCurrentChannel = true,
                    shouldExit = true,
                )
            }
        }
    }

    fun tryNextSource() {
        val state = _uiState.value
        if (state.isLive || state.isResolvingFailover) return
        if (!failoverCoordinator.hasNext) return

        failoverJob?.cancel()
        failoverJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isResolvingFailover = true,
                    errorMessage = null,
                    isBuffering = true,
                    curtainStage = CurtainLoadStage.CONNECTING_DEBRID,
                )
            }
            var nextUrl: String? = null
            var lastError: String? = null

            while (failoverCoordinator.hasNext) {
                val candidate = failoverCoordinator.nextCandidate(lastError) ?: break
                try {
                    val resolvedUrl = resolveCandidateToUrl(candidate)
                    if (resolvedUrl.isNotBlank()) {
                        nextUrl = resolvedUrl
                        break
                    } else {
                        lastError = "Candidate has empty stream URL."
                    }
                } catch (ce: CancellationException) {
                    throw ce
                } catch (t: Throwable) {
                    lastError = SafeNetworkError.summarize(t)
                }
            }

            if (nextUrl != null) {
                currentStreamUrl = nextUrl
                val resumeMs = (_player.value?.currentPosition ?: state.currentPositionMs).coerceAtLeast(0L)
                _uiState.update {
                    it.copy(
                        streamUrl = nextUrl,
                        isResolvingFailover = false,
                        errorMessage = null,
                        failoverRemainingCount = failoverCoordinator.remainingCount,
                    )
                }
                prepareMediaUrl(
                    streamUrl = nextUrl,
                    startPositionMs = resumeMs,
                    externalSubtitles = activeExternalSubtitles,
                )
                startPollingLoop()
            } else {
                _uiState.update {
                    it.copy(
                        isResolvingFailover = false,
                        isBuffering = false,
                        failoverRemainingCount = failoverCoordinator.remainingCount,
                        errorMessage = lastError ?: "All fallback sources failed.",
                    )
                }
            }
        }
    }

    fun revealLiveBanner() {
        if (!_uiState.value.isLive) return
        triggerLiveBannerTimeout()
    }

    fun onStopLifecycle() {
        if (handedOffToEpgPip) return
        val exo = _player.value
        if (exo != null) {
            val pos = exo.currentPosition.coerceAtLeast(0L)
            val dur = exo.duration.coerceAtLeast(0L)
            if (!_uiState.value.isLive) {
                saveVodProgress(positionMs = pos, durationMs = dur, force = true)
                resumePositionForLifecycleMs = pos
            }
            wasReleasedByLifecycle = true
            pollJob?.cancel()
            reconnectJob?.cancel()
            upNextCountdownJob?.cancel()
            livePiPController.stopAndRelease()
            _player.value = null
        }
    }

    fun onStartLifecycle() {
        if (!wasReleasedByLifecycle || handedOffToEpgPip) return
        wasReleasedByLifecycle = false
        val state = _uiState.value
        if (currentStreamUrl.isBlank() || state.pendingResumePositionMs != null || state.errorMessage != null) {
            return
        }
        val startPos = if (state.isLive) 0L else resumePositionForLifecycleMs
        prepareMediaUrl(
            streamUrl = currentStreamUrl,
            startPositionMs = startPos,
            externalSubtitles = activeExternalSubtitles,
        )
        startPollingLoop()
    }

    fun exitPlayback() {
        if (handedOffToEpgPip) {
            cancelAsyncPlaybackWork()
            activeRequest = null
            activeVodRequest = null
            wasReleasedByLifecycle = false
            handedOffToEpgPip = false
            _player.value = null
            return
        }
        val exo = _player.value
        if (exo != null && !_uiState.value.isLive) {
            saveVodProgress(
                positionMs = exo.currentPosition.coerceAtLeast(0L),
                durationMs = exo.duration.coerceAtLeast(0L),
                force = true,
            )
        }
        cancelAsyncPlaybackWork()
        activeRequest = null
        activeVodRequest = null
        wasReleasedByLifecycle = false
        playerController.setSubtitleLeadMs(0L)
        subtitleDelayBuffer.clear()
        previousChannelHistory.reset()
        livePiPController.stopAndRelease()
        _player.value = null
    }

    override fun onCleared() {
        exitPlayback()
        super.onCleared()
    }

    private fun prepareMediaUrl(
        streamUrl: String,
        startPositionMs: Long,
        externalSubtitles: List<SubtitleTrackOption> = emptyList(),
        playWhenReady: Boolean = true,
    ) {
        val mediaItem: MediaItem = playerController.buildMediaItem(
            streamUrl = streamUrl,
            externalSubtitles = externalSubtitles,
        )
        val exoPlayer = playerController.prepare(
            mediaItem = mediaItem,
            startPositionMs = startPositionMs,
            playWhenReady = playWhenReady,
            listener = playerListener,
        )
        _player.value = exoPlayer
        if (isTextTrackDisabledByUser) {
            exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                .buildUpon()
                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                .build()
        }
    }

    private fun handlePlayerError(error: PlaybackException) {
        val state = _uiState.value
        if (state.isLive) {
            when (val decision = liveReconnectPolicy.nextAttempt(autoReconnectEnabled = autoReconnectLive, error = error)) {
                is LiveReconnectPolicy.ReconnectDecision.Retry -> {
                    _uiState.update {
                        it.copy(
                            isBuffering = true,
                            isPlaying = false,
                            reconnectingAttempt = decision.attempt,
                            reconnectingMaxAttempts = decision.maxAttempts,
                            errorMessage = null,
                        )
                    }
                    reconnectJob?.cancel()
                    reconnectJob = viewModelScope.launch {
                        delay(decision.delayMs)
                        if (currentStreamUrl.isNotBlank()) {
                            prepareMediaUrl(streamUrl = currentStreamUrl, startPositionMs = 0L)
                        }
                    }
                }

                is LiveReconnectPolicy.ReconnectDecision.GiveUp -> {
                    val httpCode = LiveReconnectPolicy.extractHttpResponseCode(error)
                    val summary = if (LiveReconnectPolicy.isPermanentHttpError(httpCode)) {
                        "Stream unavailable (HTTP $httpCode)."
                    } else {
                        SafeNetworkError.summarize(error)
                    }
                    val failedChannelId = state.currentLiveChannel?.id
                    val shouldRecordHealth = failedChannelId != null &&
                        !wasReleasedByLifecycle &&
                        activeRequest != null &&
                        isGenuineLiveStreamFailure(error)
                    _uiState.update {
                        it.copy(
                            isBuffering = false,
                            isPlaying = false,
                            reconnectingAttempt = null,
                            errorMessage = summary,
                        )
                    }
                    if (shouldRecordHealth) {
                        viewModelScope.launch {
                            val updated = withContext(Dispatchers.IO) {
                                channelHealthTracker.recordFailure(
                                    channelId = failedChannelId,
                                    errorReason = summary,
                                )
                            }
                            _uiState.update { latest ->
                                if (latest.isLive &&
                                    latest.currentLiveChannel?.id == failedChannelId &&
                                    latest.errorMessage != null
                                ) {
                                    latest.copy(liveConsecutiveFailureCount = updated.consecutiveFailures)
                                } else {
                                    latest
                                }
                            }
                        }
                    }
                }
            }
        } else {
            _uiState.update {
                it.copy(
                    isBuffering = false,
                    isPlaying = false,
                    errorMessage = SafeNetworkError.summarize(error),
                    failoverRemainingCount = failoverCoordinator.remainingCount,
                )
            }
        }
    }

    private fun refreshTracksAndMetadata(explicitTracks: Tracks? = null) {
        val exo = _player.value ?: return
        val tracks = explicitTracks ?: exo.currentTracks
        val pendingSubId = pendingExternalSubtitleId
        if (pendingSubId != null) {
            var matchedGroup = -1
            var matchedTrack = -1
            outer@ for (gIdx in tracks.groups.indices) {
                val group = tracks.groups[gIdx]
                if (group.type != C.TRACK_TYPE_TEXT) continue
                for (tIdx in 0 until group.length) {
                    val fmtId = group.getTrackFormat(tIdx).id
                    if (fmtId == pendingSubId || fmtId?.endsWith(":$pendingSubId") == true) {
                        matchedGroup = gIdx
                        matchedTrack = tIdx
                        break@outer
                    }
                }
            }
            if (matchedGroup >= 0 && matchedTrack >= 0) {
                pendingExternalSubtitleId = null
                isTextTrackDisabledByUser = false
                val targetOption = SubtitleTrackUi(
                    id = "sub:$matchedGroup:$matchedTrack",
                    groupIndex = matchedGroup,
                    trackIndex = matchedTrack,
                    label = "",
                    language = "",
                    formatLabel = null,
                )
                exo.trackSelectionParameters = TrackSelectionHelper.buildSubtitleSelectionParameters(
                    current = exo.trackSelectionParameters,
                    tracks = tracks,
                    option = targetOption,
                )
            }
        }
        val textDisabled = isTextTrackDisabledByUser ||
            exo.trackSelectionParameters.disabledTrackTypes.contains(C.TRACK_TYPE_TEXT)

        val audio = TrackSelectionHelper.extractAudioTracks(tracks)
        val subtitles = TrackSelectionHelper.extractSubtitleTracks(
            tracks = tracks,
            isTextDisabled = textDisabled,
        )
        val badge = TrackSelectionHelper.formatStreamMetadataBadge(
            videoFormat = exo.videoFormat,
            audioFormat = exo.audioFormat,
        )
        val badges = TrackSelectionHelper.extractStreamBadges(
            videoFormat = exo.videoFormat,
            audioFormat = exo.audioFormat,
        )
        val specsLine = StreamSpecsFormatter.formatFromTracks(
            tracks = tracks,
            fallbackVideoFormat = exo.videoFormat,
            fallbackAudioFormat = exo.audioFormat,
            videoWidth = latestVideoWidth,
            videoHeight = latestVideoHeight,
        )
        val liveSpecsBadge = StreamSpecsFormatter.formatLiveStreamBadgeFromTracks(
            tracks = tracks,
            fallbackVideoFormat = exo.videoFormat,
            fallbackAudioFormat = exo.audioFormat,
            videoWidth = latestVideoWidth,
            videoHeight = latestVideoHeight,
        )
        _uiState.update {
            it.copy(
                audioTracks = audio,
                subtitleTracks = subtitles,
                videoAudioBadge = badge ?: it.videoAudioBadge,
                streamBadges = if (badges.isNotEmpty()) badges else it.streamBadges,
                streamSpecsLine = specsLine ?: it.streamSpecsLine,
                liveStreamSpecsBadge = liveSpecsBadge ?: it.liveStreamSpecsBadge,
            )
        }
    }

    private fun startPollingLoop() {
        pollJob?.cancel()
        pollJob = viewModelScope.launch {
            while (isActive) {
                val exo = _player.value
                if (exo != null) {
                    syncTimingFromPlayer(exo)
                    val state = _uiState.value
                    if (state.isLive) {
                        val liveInfo = state.currentLiveInfo
                        if (liveInfo != null && liveInfo.currentEndEpoch > liveInfo.currentStartEpoch) {
                            val nowMs = System.currentTimeMillis()
                            val elapsed = EpgQueryHelper.computeElapsedProgress(
                                liveInfo.currentStartEpoch,
                                liveInfo.currentEndEpoch,
                                nowMs,
                            )
                            _uiState.update {
                                it.copy(currentLiveInfo = liveInfo.copy(elapsedFraction = elapsed))
                            }
                        }
                    } else if (state.pendingResumePositionMs == null && exo.isPlaying) {
                        saveVodProgress(
                            positionMs = exo.currentPosition.coerceAtLeast(0L),
                            durationMs = exo.duration.coerceAtLeast(0L),
                            force = false,
                        )
                    }
                }
                delay(POSITION_POLL_INTERVAL_MS)
            }
        }
    }

    private fun syncTimingFromPlayer(exo: ExoPlayer?) {
        if (exo == null) return
        val pos = exo.currentPosition.coerceAtLeast(0L)
        val dur = exo.duration.takeIf { it > 0L && it != C.TIME_UNSET } ?: 0L
        val buffered = exo.bufferedPosition.coerceAtLeast(0L)
        resumePositionForLifecycleMs = pos
        val effectiveDur = if (dur > 0L) dur else _uiState.value.durationMs
        _uiState.update { state ->
            state.copy(
                currentPositionMs = pos,
                durationMs = effectiveDur,
                bufferedPositionMs = buffered,
            )
        }
        if (!_uiState.value.isLive && _uiState.value.pendingResumePositionMs == null) {
            evaluateVodMarkersAt(positionMs = pos, durationMs = effectiveDur)
        }
    }

    private fun evaluateVodMarkersAt(
        positionMs: Long,
        durationMs: Long,
    ) {
        val state = _uiState.value
        if (state.isLive || state.pendingResumePositionMs != null) return

        // 1. Skip Intro / Recap evaluation
        val matchingIntro = if (skipIntroMode != SkipIntroMode.OFF) {
            state.skipSegments.firstOrNull { seg ->
                seg.isValid &&
                    seg.type.isIntroOrRecap() &&
                    positionMs in seg.startMs until seg.endMs
            }
        } else {
            null
        }

        when {
            matchingIntro == null -> {
                if (state.activeSkipSegment != null) {
                    _uiState.update { it.copy(activeSkipSegment = null) }
                }
            }
            skipIntroMode == SkipIntroMode.AUTO_SKIP -> {
                if (autoSkippedSegmentKeys.add(matchingIntro.stableKey)) {
                    dismissedSkipSegmentKeys.add(matchingIntro.stableKey)
                    val exo = _player.value
                    val target = if (durationMs > 0L) {
                        matchingIntro.endMs.coerceIn(0L, durationMs)
                    } else {
                        matchingIntro.endMs.coerceAtLeast(0L)
                    }
                    exo?.seekTo(target)
                    _uiState.update {
                        it.copy(
                            currentPositionMs = target,
                            activeSkipSegment = null,
                        )
                    }
                    showSkipToast(if (matchingIntro.type == SkipSegmentType.RECAP) "Skipped Recap" else "Skipped Intro")
                    return
                }
            }
            skipIntroMode == SkipIntroMode.BUTTON -> {
                val nextActive = matchingIntro.takeUnless { it.stableKey in dismissedSkipSegmentKeys }
                if (state.activeSkipSegment?.stableKey != nextActive?.stableKey) {
                    _uiState.update { it.copy(activeSkipSegment = nextActive) }
                }
            }
        }

        // 2. Auto-Play Next Episode pre-resolution & card evaluation
        if (nextEpisodeCoordinator.shouldStartPreload(positionMs, durationMs, autoPlayNextMode)) {
            startNextEpisodePreload()
        }
        val nextState = nextEpisodeCoordinator.evaluatePosition(
            positionMs = positionMs,
            durationMs = durationMs,
            mode = autoPlayNextMode,
            isPlaybackEnded = false,
        )
        applyNextEpisodeState(nextState)
        syncCountdownJob()
    }

    private fun startNextEpisodePreload() {
        val hint = _uiState.value.nextEpisodeHint ?: return
        nextEpisodePreloadJob?.cancel()
        nextEpisodeCoordinator.markPreloadResolving()
        applyNextEpisodeState(nextEpisodeCoordinator.state)
        nextEpisodePreloadJob = viewModelScope.launch {
            val outcome = resolveNextEpisodeStreams(hint)
            when (outcome) {
                is NextEpisodePreloadState.Ready -> {
                    nextEpisodeCoordinator.markPreloadReady(
                        streamUrl = outcome.streamUrl,
                        fallbackCandidates = outcome.fallbackCandidates,
                        externalSubtitles = outcome.externalSubtitles,
                    )
                }
                is NextEpisodePreloadState.NeedsManualSelection -> {
                    nextEpisodeCoordinator.markPreloadNeedsManual(
                        options = outcome.options,
                        externalSubtitles = outcome.externalSubtitles,
                        message = outcome.message,
                    )
                }
                is NextEpisodePreloadState.Failed -> {
                    nextEpisodeCoordinator.markPreloadFailed(outcome.message)
                }
                else -> Unit
            }
            applyNextEpisodeState(nextEpisodeCoordinator.state)
            syncCountdownJob()
        }
    }

    private suspend fun resolveNextEpisodeStreams(
        hint: NextEpisodeHint,
        onStage: ((CurtainLoadStage) -> Unit)? = null,
    ): NextEpisodePreloadState {
        val cleanImdb = hint.imdbId?.trim()?.takeIf { it.isNotEmpty() }
            ?: return NextEpisodePreloadState.Failed(
                hint = hint,
                message = "IMDb ID missing for ${formatEpisodeTag(hint)}.",
            )
        val stremioId = "$cleanImdb:${hint.seasonNumber}:${hint.episodeNumber}"
        var options: List<NextEpisodeStreamOption> = emptyList()
        var mappedSubtitles: List<SubtitleTrackOption> = emptyList()
        return try {
            onStage?.invoke(CurtainLoadStage.FETCHING_STREAM)
            val (aggregated, externalSubs) = supervisorScope {
                val streamsDeferred = async {
                    addonRepository.fetchAggregatedStreams(
                        type = "series",
                        id = stremioId,
                    )
                }
                val subtitlesDeferred = async {
                    runCatching {
                        addonRepository.fetchAggregatedSubtitles(
                            type = "series",
                            id = stremioId,
                        )
                    }.getOrDefault(emptyList())
                }
                streamsDeferred.await() to subtitlesDeferred.await()
            }

            val currentPrefs = runCatching { vaultRepository.playbackPrefs.first() }.getOrDefault(com.nextv.core.crypto.PlaybackPrefs())
            val rankedEntries = SmartStreamSelector.rank(
                entries = aggregated.groups.flatMapIndexed { groupIdx, group ->
                    group.streams.mapIndexed { idx, stream ->
                        SmartStreamEntry(
                            id = "${group.addonId}:$idx",
                            addonId = group.addonId,
                            addonName = group.addonName,
                            addonSortOrder = groupIdx,
                            stream = stream,
                        )
                    }
                },
                prefs = currentPrefs,
            )
            options = rankedEntries.mapNotNull { ranked ->
                ranked.entry.stream.toNextEpisodeOption(
                    id = ranked.entry.id,
                    addonName = ranked.entry.addonName,
                    season = hint.seasonNumber,
                    episode = hint.episodeNumber,
                )
            }
            mappedSubtitles = mapStremioSubtitles(externalSubs)

            if (options.isEmpty()) {
                val addonError = aggregated.errors.firstOrNull()?.let { "${it.addonName}: ${it.message}" }
                return NextEpisodePreloadState.Failed(
                    hint = hint,
                    message = addonError ?: "No playable streams returned for ${formatEpisodeTag(hint)}.",
                )
            }

            val firstDirectIdx = options.indexOfFirst {
                it.isDirectHttps && !it.candidate.directUrl.isNullOrBlank()
            }
            if (firstDirectIdx == 0) {
                val directOption = options[0]
                return NextEpisodePreloadState.Ready(
                    hint = hint,
                    streamUrl = directOption.candidate.directUrl.orEmpty(),
                    fallbackCandidates = options.drop(1).map { it.candidate },
                    externalSubtitles = mappedSubtitles,
                )
            }

            val rdToken = vaultRepository.currentSecrets().realDebridToken.trim()
            if (rdToken.isEmpty()) {
                if (firstDirectIdx >= 0) {
                    val directOption = options[firstDirectIdx]
                    return NextEpisodePreloadState.Ready(
                        hint = hint,
                        streamUrl = directOption.candidate.directUrl.orEmpty(),
                        fallbackCandidates = options.drop(firstDirectIdx + 1).map { it.candidate },
                        externalSubtitles = mappedSubtitles,
                    )
                }
                return NextEpisodePreloadState.NeedsManualSelection(
                    hint = hint,
                    options = options,
                    externalSubtitles = mappedSubtitles,
                    message = "Select a stream for ${formatEpisodeTag(hint)} (Real-Debrid token needed).",
                )
            }

            onStage?.invoke(CurtainLoadStage.CONNECTING_DEBRID)
            val candidates = options.map { it.candidate }
            val resolved = realDebridResolver.resolveFirstPlayable(
                token = rdToken,
                candidates = candidates,
                instantOnly = true,
            )
            val usedIdx = candidates.indexOf(resolved.sourceCandidate).coerceAtLeast(0)
            NextEpisodePreloadState.Ready(
                hint = hint,
                streamUrl = resolved.playbackUrl,
                fallbackCandidates = candidates.drop(usedIdx + 1),
                externalSubtitles = mappedSubtitles,
            )
        } catch (ce: CancellationException) {
            throw ce
        } catch (auth: RealDebridError.Unauthorized) {
            NextEpisodePreloadState.NeedsManualSelection(
                hint = hint,
                options = options,
                externalSubtitles = mappedSubtitles,
                message = SafeNetworkError.sanitizeMessage(auth.detail),
            )
        } catch (t: Throwable) {
            if (options.isNotEmpty()) {
                NextEpisodePreloadState.NeedsManualSelection(
                    hint = hint,
                    options = options,
                    externalSubtitles = mappedSubtitles,
                    message = SafeNetworkError.summarize(t),
                )
            } else {
                NextEpisodePreloadState.Failed(
                    hint = hint,
                    message = SafeNetworkError.summarize(t),
                )
            }
        }
    }

    private fun applyNextEpisodeState(nextState: NextEpisodeUiState) {
        _uiState.update { state ->
            state.copy(
                showUpNextCard = !state.isLive &&
                    nextState.visible &&
                    !state.nextEpisodePicker.isOpen &&
                    !state.isLoadingNextEpisode,
                upNextDismissed = nextState.dismissed,
                nextEpisodeCountdownSeconds = nextState.countdownSecondsRemaining,
                nextEpisodeCountdownProgress = nextState.countdownProgress,
                nextEpisodePreloadState = nextState.preloadState,
            )
        }
    }

    private fun syncCountdownJob() {
        val state = _uiState.value
        val shouldTick = !state.isLive &&
            state.showUpNextCard &&
            !state.isPaused &&
            !state.nextEpisodePicker.isOpen &&
            !state.isLoadingNextEpisode &&
            autoPlayNextMode == AutoPlayNextMode.AUTO_COUNTDOWN &&
            state.nextEpisodeCountdownSeconds != null &&
            state.nextEpisodeCountdownSeconds > 0
        if (!shouldTick) {
            upNextCountdownJob?.cancel()
            return
        }
        if (upNextCountdownJob?.isActive == true) return
        upNextCountdownJob = viewModelScope.launch {
            while (isActive) {
                delay(1_000L)
                val fired = nextEpisodeCoordinator.tickCountdownOneSecond(autoPlayNextMode)
                applyNextEpisodeState(nextEpisodeCoordinator.state)
                if (fired) {
                    playNextEpisode()
                    break
                }
                if (nextEpisodeCoordinator.state.countdownSecondsRemaining == null) {
                    break
                }
            }
        }
    }

    private fun launchSkipSegmentsFetch(
        imdbId: String?,
        tmdbId: Long?,
        season: Int?,
        episode: Int?,
    ) {
        skipSegmentsJob?.cancel()
        if (imdbId.isNullOrBlank() && tmdbId == null) return
        skipSegmentsJob = viewModelScope.launch {
            val segments = runCatching {
                skipSegmentsClient.fetchSegments(
                    imdbId = imdbId,
                    tmdbId = tmdbId,
                    season = season,
                    episode = episode,
                )
            }.getOrDefault(emptyList())
            if (segments.isNotEmpty()) {
                nextEpisodeCoordinator.updateSkipSegments(segments)
                _uiState.update { it.copy(skipSegments = segments) }
            }
        }
    }

    private fun launchClearLogoFetch(
        mediaType: String,
        tmdbId: Long,
    ) {
        clearLogoJob?.cancel()
        clearLogoJob = viewModelScope.launch {
            val apiKey = runCatching { vaultRepository.currentSecrets().tmdbApiKey.trim() }.getOrDefault("")
            if (apiKey.isEmpty()) return@launch
            val logoUrl = runCatching {
                tmdbApiClient.getClearLogoUrl(
                    apiKeyOrToken = apiKey,
                    mediaType = mediaType,
                    tmdbId = tmdbId,
                )
            }.getOrNull()
            if (!logoUrl.isNullOrBlank()) {
                _uiState.update { state ->
                    if (state.clearLogoUrl.isNullOrBlank()) {
                        state.copy(clearLogoUrl = logoUrl)
                    } else {
                        state
                    }
                }
            }
        }
    }

    private fun showSkipToast(
        message: String,
        durationMs: Long = SKIP_TOAST_DURATION_MS,
    ) {
        skipToastJob?.cancel()
        _uiState.update { it.copy(skipToastMessage = message) }
        skipToastJob = viewModelScope.launch {
            delay(durationMs)
            _uiState.update { it.copy(skipToastMessage = null) }
        }
    }

    private data class ParsedVodIdentifiers(
        val imdbId: String?,
        val tmdbId: Long?,
        val season: Int?,
        val episode: Int?,
    )

    private fun parseVodIdentifiers(request: PlaybackRequest.VodStream): ParsedVodIdentifiers {
        var tmdbId = request.tmdbId?.takeIf { it > 0L }
        var season = request.seasonNumber
        var episode = request.episodeNumber
        val parts = request.mediaKey.split(':')
        if (tmdbId == null && parts.size >= 2) {
            tmdbId = parts[1].toLongOrNull()?.takeIf { it > 0L }
        }
        if (season == null || episode == null) {
            parts.forEach { part ->
                if (part.startsWith("s", ignoreCase = true) && part.length > 1) {
                    season = season ?: part.substring(1).toIntOrNull()
                } else if (part.startsWith("e", ignoreCase = true) && part.length > 1) {
                    episode = episode ?: part.substring(1).toIntOrNull()
                }
            }
        }
        val imdbId = request.imdbId?.trim()?.takeIf { it.isNotEmpty() }
            ?: request.nextEpisodeHint?.imdbId?.trim()?.takeIf { it.isNotEmpty() }
        return ParsedVodIdentifiers(
            imdbId = imdbId,
            tmdbId = tmdbId,
            season = season,
            episode = episode,
        )
    }

    private fun saveVodProgress(
        positionMs: Long,
        durationMs: Long,
        force: Boolean,
    ) {
        val vod = activeVodRequest ?: return
        val decision = vodProgressPolicy.evaluateSave(
            positionMs = positionMs,
            durationMs = durationMs,
            nowMs = System.currentTimeMillis(),
            force = force,
        )
        when (decision) {
            VodProgressPolicy.VodProgressDecision.NoOp -> Unit
            VodProgressPolicy.VodProgressDecision.MarkCompleted -> {
                markActiveVodCompleted(vod)
            }

            is VodProgressPolicy.VodProgressDecision.Save -> {
                viewModelScope.launch {
                    runCatching {
                        watchProgressDao.upsert(
                            WatchProgressEntity(
                                mediaKey = vod.mediaKey,
                                mediaType = vod.mediaType,
                                title = vod.title,
                                posterUrl = vod.backdropUrl ?: vod.posterUrl,
                                positionMs = decision.positionMs,
                                durationMs = decision.durationMs,
                                updatedAtEpoch = System.currentTimeMillis(),
                                isCompleted = false,
                            ),
                        )
                    }
                }
            }
        }
    }

    private fun markActiveVodCompleted(vod: PlaybackRequest.VodStream) {
        if (!autoMarkedWatchedKeys.add(vod.mediaKey)) return
        val parsed = parseVodIdentifiers(vod)
        viewModelScope.launch {
            runCatching {
                watchTrackingRepository.recordCompletedPlayback(
                    mediaKey = vod.mediaKey,
                    mediaType = vod.mediaType,
                    tmdbId = parsed.tmdbId,
                    seasonNumber = parsed.season,
                    episodeNumber = parsed.episode,
                )
            }
        }
    }

    private fun updateLiveEpgInfo(
        channel: ChannelEntity,
        displayIndex: Int,
    ) {
        epgLoadJob?.cancel()
        drawerEpgLoadJob?.cancel()
        drawerGroupLoadJob?.cancel()
        val displayNumber = channel.effectiveChannelNumber ?: (displayIndex + 1)
        val epgId = channel.effectiveEpgChannelId
        if (epgId == null) {
            _uiState.update {
                it.copy(
                    currentLiveInfo = LiveChannelProgramSummary(
                        channel = channel,
                        displayNumber = displayNumber,
                        currentTitle = "Live Broadcast",
                        currentTimeRange = null,
                        nextTitle = null,
                        nextTimeRange = null,
                        elapsedFraction = 0f,
                        currentStartEpoch = 0L,
                        currentEndEpoch = 0L,
                    ),
                )
            }
            return
        }

        epgLoadJob = viewModelScope.launch {
            val nowMs = System.currentTimeMillis()
            val programs = runCatching {
                epgQueryHelper.loadProgramsInWindow(
                    epgChannelIds = listOf(epgId),
                    windowStartEpoch = nowMs - EPG_WINDOW_BEFORE_MS,
                    windowEndEpoch = nowMs + EPG_WINDOW_AFTER_MS,
                )[epgId].orEmpty()
            }.getOrDefault(emptyList())

            val active = programs.firstOrNull { nowMs in it.startEpoch until it.endEpoch }
            val next = programs.firstOrNull { it.startEpoch >= (active?.endEpoch ?: nowMs) }
            val elapsed = active?.let {
                EpgQueryHelper.computeElapsedProgress(it.startEpoch, it.endEpoch, nowMs)
            } ?: 0f

            _uiState.update {
                it.copy(
                    subtitleText = active?.title ?: it.subtitleText,
                    currentLiveInfo = LiveChannelProgramSummary(
                        channel = channel,
                        displayNumber = displayNumber,
                        currentTitle = active?.title ?: "Live Broadcast",
                        currentTimeRange = active?.let { prog ->
                            EpgQueryHelper.formatClockRange(prog.startEpoch, prog.endEpoch)
                        },
                        nextTitle = next?.title,
                        nextTimeRange = next?.let { prog ->
                            EpgQueryHelper.formatClockRange(prog.startEpoch, prog.endEpoch)
                        },
                        elapsedFraction = elapsed,
                        currentStartEpoch = active?.startEpoch ?: 0L,
                        currentEndEpoch = active?.endEpoch ?: 0L,
                    ),
                )
            }
        }
    }

    private fun triggerLiveBannerTimeout() {
        liveBannerJob?.cancel()
        _uiState.update { it.copy(showLiveInfoBanner = true) }
        liveBannerJob = viewModelScope.launch {
            delay(LIVE_BANNER_TIMEOUT_MS)
            _uiState.update { it.copy(showLiveInfoBanner = false) }
        }
    }

    private suspend fun resolveCandidateToUrl(candidate: DebridCandidate): String {
        val direct = candidate.directUrl?.trim().orEmpty()
        if (direct.isNotEmpty() && !candidate.unrestrictDirectUrl) {
            return direct
        }
        val token = vaultRepository.currentSecrets().realDebridToken.trim()
        if (token.isEmpty()) {
            throw IllegalStateException("Real-Debrid token required for fallback source.")
        }
        return realDebridResolver.resolveFirstPlayable(
            token = token,
            candidates = listOf(candidate),
            instantOnly = true,
        ).playbackUrl
    }

    private fun cancelAsyncPlaybackWork() {
        startJob?.cancel()
        pollJob?.cancel()
        reconnectJob?.cancel()
        liveBannerJob?.cancel()
        surfDebounceController.cancel()
        surfEpgLoadJob?.cancel()
        backupLookupJob?.cancel()
        failoverJob?.cancel()
        epgLoadJob?.cancel()
        drawerEpgLoadJob?.cancel()
        drawerGroupLoadJob?.cancel()
        nextEpisodeJob?.cancel()
        nextEpisodePreloadJob?.cancel()
        upNextCountdownJob?.cancel()
        skipSegmentsJob?.cancel()
        skipToastJob?.cancel()
        clearLogoJob?.cancel()
        subtitleDelayTickJob?.cancel()
        onlineSubtitlesJob?.cancel()
    }

    private fun splitVodTitleAndSubtitle(rawTitle: String): Pair<String, String?> {
        val parts = rawTitle.split(" • ", limit = 2)
        if (parts.size < 2) return rawTitle to null
        val mainTitle = parts[0].trim().ifEmpty { rawTitle }
        val formattedSub = parts[1]
            .trim()
            .replace(EPISODE_TAG_COMPACT_REGEX) { match ->
                "S${match.groupValues[1]} E${match.groupValues[2]}"
            }
            .takeIf { it.isNotEmpty() }
        return mainTitle to formattedSub
    }

    private fun formatEpisodeTag(hint: NextEpisodeHint): String =
        "S%02d E%02d".format(hint.seasonNumber, hint.episodeNumber)

    private fun StremioStream.toNextEpisodeOption(
        id: String,
        addonName: String,
        season: Int,
        episode: Int,
    ): NextEpisodeStreamOption? {
        val candidate = toDebridCandidate(
            season = season,
            episode = episode,
            addonName = addonName,
        )
        if (candidate.directUrl == null && candidate.magnetUri == null && candidate.infoHash == null) {
            return null
        }
        val rawHeading = listOf(name, title)
            .firstOrNull { it.isNotBlank() }
            ?: filename?.takeIf { it.isNotBlank() }
            ?: addonName
        val rawDetails = description
            .takeIf { it.isNotBlank() }
            ?: title.takeIf { it.isNotBlank() && it != rawHeading }
            ?: filename.orEmpty()
        val flattenedSubtitle = rawDetails
            .lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .joinToString(" • ")

        return NextEpisodeStreamOption(
            id = id,
            addonName = addonName,
            displayTitle = SafeNetworkError.sanitizeMessage(rawHeading),
            displaySubtitle = if (flattenedSubtitle.isEmpty()) "" else SafeNetworkError.sanitizeMessage(flattenedSubtitle),
            badges = badges,
            sizeLabel = videoSizeBytes?.let(::formatFileSizeBytes)?.takeIf { it.isNotEmpty() },
            isDirectHttps = candidate.directUrl != null,
            candidate = candidate,
        )
    }

    private fun mapStremioSubtitles(subtitles: List<com.nextv.data.addons.StremioSubtitle>): List<SubtitleTrackOption> =
        subtitles.mapIndexed { idx, sub ->
            val rawLang = sub.lang.trim()
            val displayLang = if (rawLang.isNotEmpty()) {
                StremioSubtitleUtils.displayLanguageName(rawLang)
            } else {
                "External Subtitle #${idx + 1}"
            }
            SubtitleTrackOption(
                url = sub.url.trim(),
                language = rawLang.ifBlank { "und" },
                label = displayLang,
                addonName = sub.addonName.trim().takeIf { it.isNotEmpty() },
            )
        }

    private fun windowLiveChannelIds(
        channels: List<ChannelEntity>,
        centerIndex: Int,
        maxWindow: Int = MAX_ZAP_ORDER_WINDOW,
    ): List<Long> {
        if (channels.isEmpty()) return emptyList()
        if (channels.size <= maxWindow) return channels.map { it.id }
        val safeCenter = centerIndex.coerceIn(0, channels.lastIndex)
        val start = (safeCenter - (maxWindow / 2)).coerceIn(0, channels.size - maxWindow)
        return channels.subList(start, start + maxWindow).map { it.id }
    }

    companion object {
        const val DRAWER_GROUP_FAVORITES = "favorites"
        const val DRAWER_GROUP_RECENT = "recent"
        const val DRAWER_GROUP_ALL = "all"
        private const val MAX_ZAP_ORDER_WINDOW = 120
        private const val MAX_DRAWER_TAB_CHANNELS = 250
        private const val MAX_DRAWER_GROUP_CHANNELS = 300
        private const val LIVE_SURF_DEBOUNCE_MS = 450L
        private const val NO_PREVIOUS_CHANNEL_TOAST_MS = 1_500L
        private const val POSITION_POLL_INTERVAL_MS = 1_000L
        private const val LIVE_BANNER_TIMEOUT_MS = 4_000L
        private const val SKIP_TOAST_DURATION_MS = 2_000L
        private const val SUBTITLE_DELAY_TICK_MS = 100L
        private const val EPG_WINDOW_BEFORE_MS = 3_600_000L
        private const val EPG_WINDOW_AFTER_MS = 6 * 3_600_000L
        private val EPISODE_TAG_COMPACT_REGEX = Regex("\\bS(\\d+)E(\\d+)\\b", RegexOption.IGNORE_CASE)
    }
}
