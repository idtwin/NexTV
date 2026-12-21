package com.nextv.player

import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.media3.common.text.Cue
import androidx.media3.common.text.CueGroup
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nextv.core.crypto.SubtitleScale
import com.nextv.core.crypto.VaultRepository
import com.nextv.core.network.SafeNetworkError
import com.nextv.data.addons.AddonRepository
import com.nextv.data.addons.StremioStream
import com.nextv.data.db.dao.ChannelDao
import com.nextv.data.db.dao.WatchProgressDao
import com.nextv.data.db.entity.ChannelEntity
import com.nextv.data.db.entity.WatchProgressEntity
import com.nextv.data.debrid.DebridCandidate
import com.nextv.data.debrid.RealDebridError
import com.nextv.data.debrid.RealDebridResolutionException
import com.nextv.data.debrid.RealDebridResolver
import com.nextv.data.iptv.EpgQueryHelper
import com.nextv.feature.vod.formatFileSizeBytes
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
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
import java.util.Locale
import javax.inject.Inject

enum class TrackPickerTab(val label: String) {
    AUDIO("Audio"),
    SUBTITLES("Subtitles"),
}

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
    val streamUrl: String = "",
    val isPlaying: Boolean = false,
    val isPaused: Boolean = false,
    val isBuffering: Boolean = true,
    val currentPositionMs: Long = 0L,
    val durationMs: Long = 0L,
    val bufferedPositionMs: Long = 0L,
    val videoAudioBadge: String? = null,
    val streamBadges: List<String> = emptyList(),
    val subtitleScale: SubtitleScale = SubtitleScale.MEDIUM,
    val cues: List<Cue> = emptyList(),
    val audioTracks: List<AudioTrackUi> = emptyList(),
    val subtitleTracks: List<SubtitleTrackUi> = emptyList(),
    val showTrackPicker: Boolean = false,
    val selectedTrackTab: TrackPickerTab = TrackPickerTab.AUDIO,
    val showChannelDrawer: Boolean = false,
    val liveDrawerFavoritesOnly: Boolean = false,
    val liveChannels: List<ChannelEntity> = emptyList(),
    val currentLiveChannel: ChannelEntity? = null,
    val currentLiveChannelIndex: Int = 0,
    val currentLiveInfo: LiveChannelProgramSummary? = null,
    val showLiveInfoBanner: Boolean = false,
    val reconnectingAttempt: Int? = null,
    val reconnectingMaxAttempts: Int = LiveReconnectPolicy.DEFAULT_MAX_RETRIES,
    val pendingResumePositionMs: Long? = null,
    val errorMessage: String? = null,
    val isResolvingFailover: Boolean = false,
    val failoverRemainingCount: Int = 0,
    val nextEpisodeHint: NextEpisodeHint? = null,
    val showUpNextCard: Boolean = false,
    val upNextDismissed: Boolean = false,
    val isLoadingNextEpisode: Boolean = false,
    val nextEpisodePicker: NextEpisodeStreamPickerState = NextEpisodeStreamPickerState(),
    val shouldExit: Boolean = false,
)

@UnstableApi
@HiltViewModel
class PlayerViewModel @Inject constructor(
    private val playerController: NexTVPlayerController,
    private val channelDao: ChannelDao,
    private val epgQueryHelper: EpgQueryHelper,
    private val watchProgressDao: WatchProgressDao,
    private val vaultRepository: VaultRepository,
    private val realDebridResolver: RealDebridResolver,
    private val addonRepository: AddonRepository,
) : ViewModel() {

    private val _player = MutableStateFlow<ExoPlayer?>(null)
    val player: StateFlow<ExoPlayer?> = _player.asStateFlow()

    private val _uiState = MutableStateFlow(PlayerUiState())
    val uiState: StateFlow<PlayerUiState> = _uiState.asStateFlow()

    private val liveReconnectPolicy = LiveReconnectPolicy()
    private val vodProgressPolicy = VodProgressPolicy()
    private val failoverCoordinator = StreamFailoverCoordinator()

    private var autoReconnectLive: Boolean = true
    private var activeRequest: PlaybackRequest? = null
    private var activeVodRequest: PlaybackRequest.VodStream? = null
    private var activeExternalSubtitles: List<SubtitleTrackOption> = emptyList()
    private var currentStreamUrl: String = ""
    private var resumePositionForLifecycleMs: Long = 0L
    private var wasReleasedByLifecycle: Boolean = false
    private var isTextTrackDisabledByUser: Boolean = false

    private var startJob: Job? = null
    private var pollJob: Job? = null
    private var reconnectJob: Job? = null
    private var liveBannerJob: Job? = null
    private var failoverJob: Job? = null
    private var epgLoadJob: Job? = null
    private var nextEpisodeJob: Job? = null

    private val playerListener = object : Player.Listener {
        override fun onPlaybackStateChanged(playbackState: Int) {
            val exo = _player.value
            val isBuffering = playbackState == Player.STATE_BUFFERING
            if (playbackState == Player.STATE_READY) {
                liveReconnectPolicy.reset()
                _uiState.update {
                    it.copy(
                        isBuffering = false,
                        isPaused = !(exo?.playWhenReady ?: true),
                        reconnectingAttempt = null,
                        errorMessage = null,
                    )
                }
                refreshTracksAndMetadata()
                syncTimingFromPlayer(exo)
            } else if (playbackState == Player.STATE_ENDED) {
                _uiState.update { state ->
                    state.copy(
                        isBuffering = false,
                        isPlaying = false,
                        isPaused = true,
                        showUpNextCard = !state.isLive &&
                            state.nextEpisodeHint != null &&
                            !state.upNextDismissed &&
                            !state.nextEpisodePicker.isOpen,
                    )
                }
                if (!_uiState.value.isLive) {
                    val dur = (exo?.duration ?: _uiState.value.durationMs).coerceAtLeast(0L)
                    if (dur > 0L) {
                        saveVodProgress(positionMs = dur, durationMs = dur, force = true)
                    }
                }
            } else {
                _uiState.update { it.copy(isBuffering = isBuffering) }
            }
        }

        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
            _uiState.update { it.copy(isPaused = !playWhenReady) }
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

        override fun onCues(cueGroup: CueGroup) {
            _uiState.update { it.copy(cues = cueGroup.cues) }
        }

        override fun onPlayerError(error: PlaybackException) {
            handlePlayerError(error)
        }
    }

    init {
        viewModelScope.launch {
            vaultRepository.playbackPrefs.collect { prefs ->
                autoReconnectLive = prefs.autoReconnectLive
                _uiState.update { it.copy(subtitleScale = prefs.subtitleScale) }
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
        isTextTrackDisabledByUser = false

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

        val allChannels = runCatching { channelDao.getAll().first() }.getOrDefault(emptyList())
        val byId = allChannels.associateBy { it.id }
        val orderedList = if (request.channelIdsOrder.isNotEmpty()) {
            val picked = request.channelIdsOrder.mapNotNull { byId[it] }
            if (picked.any { it.id == request.channelId }) picked else allChannels
        } else {
            allChannels
        }
        val activeChannel = byId[request.channelId] ?: ChannelEntity(
            id = request.channelId,
            sourceId = 0L,
            categoryId = request.categoryId,
            externalId = request.channelId.toString(),
            name = request.channelName,
            logoUrl = request.logoUrl,
            streamUrl = request.streamUrl,
        )
        val channelList = if (orderedList.isEmpty()) {
            listOf(activeChannel)
        } else if (orderedList.any { it.id == activeChannel.id }) {
            orderedList
        } else {
            listOf(activeChannel) + orderedList
        }
        val currentIdx = channelList.indexOfFirst { it.id == activeChannel.id }.coerceAtLeast(0)

        currentStreamUrl = activeChannel.streamUrl.trim()
        resumePositionForLifecycleMs = 0L

        _uiState.update {
            it.copy(
                isLive = true,
                title = activeChannel.effectiveName,
                subtitleText = request.currentProgramTitle,
                logoOrArtworkUrl = activeChannel.logoUrl,
                streamUrl = currentStreamUrl,
                isBuffering = true,
                isPlaying = false,
                isPaused = false,
                currentPositionMs = 0L,
                durationMs = 0L,
                bufferedPositionMs = 0L,
                videoAudioBadge = null,
                streamBadges = emptyList(),
                cues = emptyList(),
                audioTracks = emptyList(),
                subtitleTracks = TrackSelectionHelper.extractSubtitleTracks(Tracks.EMPTY, isTextDisabled = true),
                showTrackPicker = false,
                showChannelDrawer = false,
                liveChannels = channelList,
                currentLiveChannel = activeChannel,
                currentLiveChannelIndex = currentIdx,
                reconnectingAttempt = null,
                pendingResumePositionMs = null,
                errorMessage = if (currentStreamUrl.isBlank()) "Stream URL is empty for this channel." else null,
                isResolvingFailover = false,
                failoverRemainingCount = 0,
                nextEpisodeHint = null,
                showUpNextCard = false,
                upNextDismissed = false,
                isLoadingNextEpisode = false,
                nextEpisodePicker = NextEpisodeStreamPickerState(),
                shouldExit = false,
            )
        }

        updateLiveEpgInfo(channel = activeChannel, displayIndex = currentIdx)
        triggerLiveBannerTimeout()

        if (currentStreamUrl.isNotBlank()) {
            prepareMediaUrl(streamUrl = currentStreamUrl, startPositionMs = 0L)
            startPollingLoop()
        }
    }

    private suspend fun beginVodPlayback(request: PlaybackRequest.VodStream) {
        activeVodRequest = request
        activeExternalSubtitles = request.externalSubtitles
        failoverCoordinator.reset(request.fallbackCandidates)
        liveReconnectPolicy.reset()
        vodProgressPolicy.reset()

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

        _uiState.update {
            it.copy(
                isLive = false,
                title = displayTitle,
                subtitleText = displaySubtitle,
                logoOrArtworkUrl = request.backdropUrl ?: request.posterUrl,
                streamUrl = currentStreamUrl,
                isBuffering = emptyUrlError == null && !promptResume,
                isPlaying = false,
                isPaused = false,
                currentPositionMs = resumePositionForLifecycleMs,
                durationMs = storedDuration,
                bufferedPositionMs = 0L,
                videoAudioBadge = null,
                streamBadges = emptyList(),
                cues = emptyList(),
                audioTracks = emptyList(),
                subtitleTracks = TrackSelectionHelper.extractSubtitleTracks(Tracks.EMPTY, isTextDisabled = true),
                showTrackPicker = false,
                showChannelDrawer = false,
                liveChannels = emptyList(),
                currentLiveChannel = null,
                currentLiveInfo = null,
                showLiveInfoBanner = false,
                reconnectingAttempt = null,
                pendingResumePositionMs = candidateResumePos.takeIf { promptResume && emptyUrlError == null },
                errorMessage = emptyUrlError,
                isResolvingFailover = false,
                failoverRemainingCount = failoverCoordinator.remainingCount,
                nextEpisodeHint = request.nextEpisodeHint,
                showUpNextCard = false,
                upNextDismissed = false,
                isLoadingNextEpisode = false,
                nextEpisodePicker = NextEpisodeStreamPickerState(),
                shouldExit = false,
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
        _uiState.update { it.copy(pendingResumePositionMs = null, isBuffering = true) }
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
        _uiState.update { it.copy(pendingResumePositionMs = null, currentPositionMs = 0L, isBuffering = true) }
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
        val maxDuration = knownDur.takeIf { it > 0L } ?: Long.MAX_VALUE
        val target = (exo.currentPosition + deltaMs).coerceIn(0L, maxDuration)
        exo.seekTo(target)
        _uiState.update { state ->
            val shouldShowUpNext = shouldShowUpNextCard(
                state = state,
                positionMs = target,
                durationMs = knownDur,
            )
            state.copy(
                currentPositionMs = target,
                showUpNextCard = shouldShowUpNext,
            )
        }
    }

    fun seekTo(positionMs: Long) {
        val exo = _player.value ?: return
        if (_uiState.value.isLive) return
        val knownDur = exo.duration.takeIf { it > 0L && it != C.TIME_UNSET } ?: _uiState.value.durationMs
        val clamped = if (knownDur > 0L) positionMs.coerceIn(0L, knownDur) else positionMs.coerceAtLeast(0L)
        exo.seekTo(clamped)
        _uiState.update { state ->
            state.copy(
                currentPositionMs = clamped,
                showUpNextCard = shouldShowUpNextCard(state, clamped, knownDur),
            )
        }
    }

    fun zapRelative(delta: Int) {
        val state = _uiState.value
        if (!state.isLive || state.liveChannels.isEmpty()) return
        val size = state.liveChannels.size
        val nextIndex = ((state.currentLiveChannelIndex + delta) % size + size) % size
        val targetChannel = state.liveChannels[nextIndex]
        switchLiveChannel(channel = targetChannel, index = nextIndex)
    }

    fun selectChannel(channel: ChannelEntity) {
        val state = _uiState.value
        if (!state.isLive) return
        val index = state.liveChannels.indexOfFirst { it.id == channel.id }.coerceAtLeast(0)
        switchLiveChannel(channel = channel, index = index)
        _uiState.update { it.copy(showChannelDrawer = false) }
    }

    private fun switchLiveChannel(
        channel: ChannelEntity,
        index: Int,
    ) {
        reconnectJob?.cancel()
        liveReconnectPolicy.reset()
        currentStreamUrl = channel.streamUrl.trim()
        resumePositionForLifecycleMs = 0L

        _uiState.update {
            it.copy(
                title = channel.effectiveName,
                logoOrArtworkUrl = channel.logoUrl,
                streamUrl = currentStreamUrl,
                currentLiveChannel = channel,
                currentLiveChannelIndex = index,
                isBuffering = true,
                isPaused = false,
                videoAudioBadge = null,
                streamBadges = emptyList(),
                cues = emptyList(),
                reconnectingAttempt = null,
                errorMessage = if (currentStreamUrl.isBlank()) "Stream URL is empty for this channel." else null,
            )
        }

        updateLiveEpgInfo(channel = channel, displayIndex = index)
        triggerLiveBannerTimeout()

        if (currentStreamUrl.isNotBlank()) {
            prepareMediaUrl(streamUrl = currentStreamUrl, startPositionMs = 0L)
            startPollingLoop()
        }
    }

    fun toggleChannelDrawer(show: Boolean) {
        if (!_uiState.value.isLive) return
        _uiState.update { it.copy(showChannelDrawer = show) }
    }

    fun toggleLiveDrawerFavoritesOnly() {
        _uiState.update { it.copy(liveDrawerFavoritesOnly = !it.liveDrawerFavoritesOnly) }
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
    }

    fun selectTrackTab(tab: TrackPickerTab) {
        _uiState.update { it.copy(selectedTrackTab = tab) }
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

    fun dismissUpNextCard() {
        _uiState.update { it.copy(showUpNextCard = false, upNextDismissed = true) }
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

            _uiState.update {
                it.copy(
                    showUpNextCard = false,
                    isLoadingNextEpisode = true,
                )
            }

            val stremioId = "$cleanImdb:${hint.seasonNumber}:${hint.episodeNumber}"
            var options: List<NextEpisodeStreamOption> = emptyList()
            var mappedSubtitles: List<SubtitleTrackOption> = emptyList()
            try {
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

                options = aggregated.groups.flatMap { group ->
                    group.streams.mapIndexedNotNull { idx, stream ->
                        stream.toNextEpisodeOption(
                            id = "${group.addonId}:$idx",
                            addonName = group.addonName,
                            season = hint.seasonNumber,
                            episode = hint.episodeNumber,
                        )
                    }
                }
                mappedSubtitles = mapStremioSubtitles(externalSubs)

                if (options.isEmpty()) {
                    val addonError = aggregated.errors.firstOrNull()?.let { "${it.addonName}: ${it.message}" }
                    _uiState.update {
                        it.copy(
                            isLoadingNextEpisode = false,
                            nextEpisodePicker = NextEpisodeStreamPickerState(
                                isOpen = true,
                                hint = hint,
                                errorMessage = addonError
                                    ?: "No playable streams returned for ${formatEpisodeTag(hint)}.",
                            ),
                        )
                    }
                    return@launch
                }

                val firstDirectIdx = options.indexOfFirst {
                    it.isDirectHttps && !it.candidate.directUrl.isNullOrBlank()
                }
                if (firstDirectIdx == 0) {
                    val directOption = options[0]
                    val remaining = options.drop(1).map { it.candidate }
                    transitionToNextEpisode(
                        hint = hint,
                        streamUrl = directOption.candidate.directUrl.orEmpty(),
                        fallbackCandidates = remaining,
                        externalSubtitles = mappedSubtitles,
                    )
                    return@launch
                }

                val rdToken = vaultRepository.currentSecrets().realDebridToken.trim()
                if (rdToken.isEmpty()) {
                    if (firstDirectIdx >= 0) {
                        val directOption = options[firstDirectIdx]
                        val remaining = options.drop(firstDirectIdx + 1).map { it.candidate }
                        transitionToNextEpisode(
                            hint = hint,
                            streamUrl = directOption.candidate.directUrl.orEmpty(),
                            fallbackCandidates = remaining,
                            externalSubtitles = mappedSubtitles,
                        )
                    } else {
                        _uiState.update {
                            it.copy(
                                isLoadingNextEpisode = false,
                                nextEpisodePicker = NextEpisodeStreamPickerState(
                                    isOpen = true,
                                    hint = hint,
                                    options = options,
                                    externalSubtitles = mappedSubtitles,
                                    errorMessage = "Select a stream for ${formatEpisodeTag(hint)} (Real-Debrid token needed for magnet links).",
                                ),
                            )
                        }
                    }
                    return@launch
                }

                val candidates = options.map { it.candidate }
                val resolved = realDebridResolver.resolveFirstPlayable(
                    token = rdToken,
                    candidates = candidates,
                    instantOnly = true,
                )
                val usedIdx = candidates.indexOf(resolved.sourceCandidate).coerceAtLeast(0)
                val remaining = candidates.drop(usedIdx + 1)
                transitionToNextEpisode(
                    hint = hint,
                    streamUrl = resolved.playbackUrl,
                    fallbackCandidates = remaining,
                    externalSubtitles = mappedSubtitles,
                )
            } catch (ce: CancellationException) {
                throw ce
            } catch (auth: RealDebridError.Unauthorized) {
                _uiState.update {
                    it.copy(
                        isLoadingNextEpisode = false,
                        nextEpisodePicker = NextEpisodeStreamPickerState(
                            isOpen = true,
                            hint = hint,
                            options = options,
                            externalSubtitles = mappedSubtitles,
                            errorMessage = SafeNetworkError.sanitizeMessage(auth.detail),
                        ),
                    )
                }
            } catch (t: Throwable) {
                _uiState.update {
                    it.copy(
                        isLoadingNextEpisode = false,
                        nextEpisodePicker = NextEpisodeStreamPickerState(
                            isOpen = true,
                            hint = hint,
                            options = options,
                            externalSubtitles = mappedSubtitles,
                            errorMessage = SafeNetworkError.summarize(t),
                        ),
                    )
                }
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
            resumePositionMs = 0L,
            mediaType = "tv",
            fallbackCandidates = fallbackCandidates,
            externalSubtitles = externalSubtitles,
            nextEpisodeHint = hint.remainingEpisodesInSeason.firstOrNull(),
        )
        pollJob?.cancel()
        reconnectJob?.cancel()
        failoverJob?.cancel()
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
            _uiState.update { it.copy(cues = emptyList()) }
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
            playerController.release()
            _player.value = null
        }
    }

    fun onStartLifecycle() {
        if (!wasReleasedByLifecycle) return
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
        playerController.release()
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
    ) {
        val mediaItem: MediaItem = playerController.buildMediaItem(
            streamUrl = streamUrl,
            externalSubtitles = externalSubtitles,
        )
        val exoPlayer = playerController.prepare(
            mediaItem = mediaItem,
            startPositionMs = startPositionMs,
            playWhenReady = true,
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
                    _uiState.update {
                        it.copy(
                            isBuffering = false,
                            isPlaying = false,
                            reconnectingAttempt = null,
                            errorMessage = if (LiveReconnectPolicy.isPermanentHttpError(httpCode)) {
                                "Stream unavailable (HTTP $httpCode)."
                            } else {
                                SafeNetworkError.summarize(error)
                            },
                        )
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
        _uiState.update {
            it.copy(
                audioTracks = audio,
                subtitleTracks = subtitles,
                videoAudioBadge = badge ?: it.videoAudioBadge,
                streamBadges = if (badges.isNotEmpty()) badges else it.streamBadges,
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
        _uiState.update { state ->
            val effectiveDur = if (dur > 0L) dur else state.durationMs
            val showUpNext = shouldShowUpNextCard(
                state = state,
                positionMs = pos,
                durationMs = effectiveDur,
            )
            state.copy(
                currentPositionMs = pos,
                durationMs = effectiveDur,
                bufferedPositionMs = buffered,
                showUpNextCard = showUpNext,
            )
        }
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
                viewModelScope.launch {
                    runCatching { watchProgressDao.deleteByMediaKey(vod.mediaKey) }
                }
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

    private fun updateLiveEpgInfo(
        channel: ChannelEntity,
        displayIndex: Int,
    ) {
        epgLoadJob?.cancel()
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
                        currentTitle = active?.title ?: "No guide data",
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
        failoverJob?.cancel()
        epgLoadJob?.cancel()
        nextEpisodeJob?.cancel()
    }

    private fun shouldShowUpNextCard(
        state: PlayerUiState,
        positionMs: Long,
        durationMs: Long,
    ): Boolean {
        if (state.isLive || state.nextEpisodeHint == null) return false
        if (state.upNextDismissed || state.isLoadingNextEpisode || state.nextEpisodePicker.isOpen) return false
        if (durationMs <= UP_NEXT_LEAD_MS) return false
        val remainingMs = (durationMs - positionMs).coerceAtLeast(0L)
        return remainingMs in 0L..UP_NEXT_LEAD_MS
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
            val displayLang = rawLang.takeIf { it.isNotEmpty() }?.let { code ->
                runCatching {
                    Locale.forLanguageTag(code).displayLanguage
                        .takeIf { it.isNotBlank() && !it.equals(code, ignoreCase = true) }
                        ?: code.uppercase()
                }.getOrElse { code.uppercase() }
            } ?: "External Subtitle #${idx + 1}"
            SubtitleTrackOption(
                url = sub.url.trim(),
                language = rawLang.ifBlank { "und" },
                label = displayLang,
            )
        }

    companion object {
        private const val POSITION_POLL_INTERVAL_MS = 1_000L
        private const val LIVE_BANNER_TIMEOUT_MS = 4_000L
        private const val UP_NEXT_LEAD_MS = 30_000L
        private const val EPG_WINDOW_BEFORE_MS = 3_600_000L
        private const val EPG_WINDOW_AFTER_MS = 6 * 3_600_000L
        private val EPISODE_TAG_COMPACT_REGEX = Regex("\\bS(\\d+)E(\\d+)\\b", RegexOption.IGNORE_CASE)
    }
}
