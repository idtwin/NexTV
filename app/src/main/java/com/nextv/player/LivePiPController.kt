package com.nextv.player

import android.os.SystemClock
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import com.nextv.core.network.SafeNetworkError
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import javax.inject.Inject
import javax.inject.Singleton

enum class LivePiPMode {
    NONE,
    FULLSCREEN,
    EPG_PIP,
}

data class LivePiPState(
    val mode: LivePiPMode = LivePiPMode.NONE,
    val activeRequest: PlaybackRequest.LiveChannel? = null,
    val channelId: Long? = null,
    val channelName: String = "",
    val logoUrl: String? = null,
    val streamUrl: String = "",
    val currentProgramTitle: String? = null,
    val isBuffering: Boolean = false,
    val isPlaying: Boolean = false,
    val decodedStreamBadge: String? = null,
    val errorMessage: String? = null,
    val enteredEpgPipAtMs: Long = 0L,
) {
    val isActive: Boolean
        get() = mode != LivePiPMode.NONE && channelId != null

    val isEpgPipActive: Boolean
        get() = mode == LivePiPMode.EPG_PIP && channelId != null
}

/**
 * Shell-scoped coordinator keeping the active Live TV [ExoPlayer] instance alive across
 * transitions between Fullscreen Live TV and the TV Guide (EPG) PiP preview without re-buffering,
 * while guaranteeing clean decoder/audio release when VOD playback begins or PiP is stopped.
 */
@UnstableApi
@Singleton
class LivePiPController internal constructor(
    private val backend: LivePlayerBackend,
    private val playerController: NexTVPlayerController?,
    private val clockMs: () -> Long = SystemClock::elapsedRealtime,
) {
    @Inject
    constructor(
        playerController: NexTVPlayerController,
    ) : this(
        backend = playerController,
        playerController = playerController,
        clockMs = SystemClock::elapsedRealtime,
    )

    internal constructor(
        backend: LivePlayerBackend,
        clockMs: () -> Long = System::currentTimeMillis,
    ) : this(
        backend = backend,
        playerController = null,
        clockMs = clockMs,
    )

    private val _state = MutableStateFlow(LivePiPState())
    val state: StateFlow<LivePiPState> = _state.asStateFlow()

    private val _activePlayer = MutableStateFlow<ExoPlayer?>(null)
    val activePlayer: StateFlow<ExoPlayer?> = _activePlayer.asStateFlow()

    @Volatile
    private var latestVideoWidth: Int = 0

    @Volatile
    private var latestVideoHeight: Int = 0

    private val pipPlayerListener = object : Player.Listener {
        override fun onPlaybackStateChanged(playbackState: Int) {
            val isBuffering = playbackState == Player.STATE_BUFFERING
            val badge = if (playbackState == Player.STATE_READY) {
                computeLiveStreamBadge()
            } else {
                null
            }
            _state.update { current ->
                if (!current.isEpgPipActive) return@update current
                current.copy(
                    isBuffering = isBuffering,
                    decodedStreamBadge = badge ?: current.decodedStreamBadge,
                    errorMessage = if (playbackState == Player.STATE_READY) null else current.errorMessage,
                )
            }
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            _state.update { current ->
                if (!current.isEpgPipActive) return@update current
                current.copy(isPlaying = isPlaying)
            }
        }

        override fun onTracksChanged(tracks: Tracks) {
            val badge = computeLiveStreamBadge(tracks) ?: return
            _state.update { current ->
                if (!current.isEpgPipActive) return@update current
                current.copy(decodedStreamBadge = badge)
            }
        }

        override fun onVideoSizeChanged(videoSize: VideoSize) {
            if (videoSize.width > 0 && videoSize.height > 0) {
                latestVideoWidth = videoSize.width
                latestVideoHeight = videoSize.height
                val badge = computeLiveStreamBadge() ?: return
                _state.update { current ->
                    if (!current.isEpgPipActive) return@update current
                    current.copy(decodedStreamBadge = badge)
                }
            }
        }

        override fun onPlayerError(error: PlaybackException) {
            _state.update { current ->
                if (!current.isEpgPipActive) return@update current
                current.copy(
                    isBuffering = false,
                    isPlaying = false,
                    errorMessage = SafeNetworkError.summarize(error),
                )
            }
        }
    }

    private fun computeLiveStreamBadge(explicitTracks: Tracks? = null): String? {
        val exo = playerController?.getActivePlayer() ?: return null
        val tracks = explicitTracks ?: exo.currentTracks
        return StreamSpecsFormatter.formatLiveStreamBadgeFromTracks(
            tracks = tracks,
            fallbackVideoFormat = exo.videoFormat,
            fallbackAudioFormat = exo.audioFormat,
            videoWidth = latestVideoWidth,
            videoHeight = latestVideoHeight,
        )
    }

    fun canReuseActiveStream(request: PlaybackRequest.LiveChannel): Boolean {
        val current = _state.value
        val cleanUrl = request.streamUrl.trim()
        return backend.isActivePlayerHealthyForReuse() &&
            current.isActive &&
            current.errorMessage == null &&
            current.channelId == request.channelId &&
            current.streamUrl == cleanUrl &&
            cleanUrl.isNotEmpty()
    }

    /**
     * Synchronously detaches the Mini PiP listener and video surface *before* fullscreen
     * `PlayerScreen` mounts its `ContentFrame`, preventing concurrent dual-`SurfaceView`
     * races on the shared `ExoPlayer` hardware decoder.
     *
     * When expanding the same channel, preserves `channelId`/`streamUrl` so
     * [canReuseActiveStream] stays `true` for instant zero-rebuffer handoff.
     * When launching a different channel, immediately hides Mini PiP while keeping
     * [canReuseActiveStream] `false` so the new stream replaces the old one cleanly.
     */
    fun prepareFullscreenExpansion(request: PlaybackRequest.LiveChannel): PlaybackRequest.LiveChannel {
        val cleanUrl = request.streamUrl.trim()
        val normalized = request.copy(streamUrl = cleanUrl)
        playerController?.attachListener(null)
        playerController?.getActivePlayer()?.let { exo ->
            runCatching { exo.clearVideoSurface() }
        }
        _activePlayer.value = null
        val current = _state.value
        if (current.isEpgPipActive) {
            val isSameHealthyStream = current.channelId == normalized.channelId &&
                current.streamUrl == cleanUrl &&
                cleanUrl.isNotEmpty() &&
                current.errorMessage == null &&
                backend.isActivePlayerHealthyForReuse()
            _state.value = if (isSameHealthyStream) {
                current.copy(
                    mode = LivePiPMode.FULLSCREEN,
                    activeRequest = normalized,
                    channelName = normalized.channelName,
                    logoUrl = normalized.logoUrl,
                    currentProgramTitle = normalized.currentProgramTitle,
                    errorMessage = null,
                    enteredEpgPipAtMs = 0L,
                )
            } else {
                LivePiPState(
                    mode = LivePiPMode.FULLSCREEN,
                    activeRequest = normalized,
                    channelId = null,
                    channelName = normalized.channelName,
                    logoUrl = normalized.logoUrl,
                    streamUrl = "",
                    currentProgramTitle = normalized.currentProgramTitle,
                    isBuffering = false,
                    isPlaying = false,
                    decodedStreamBadge = null,
                    errorMessage = null,
                    enteredEpgPipAtMs = 0L,
                )
            }
        }
        return normalized
    }

    fun enterFullscreen(request: PlaybackRequest.LiveChannel) {
        val cleanUrl = request.streamUrl.trim()
        val normalized = request.copy(streamUrl = cleanUrl)
        val previous = _state.value
        val preservedBadge = if (previous.channelId == normalized.channelId && previous.streamUrl == cleanUrl) {
            previous.decodedStreamBadge
        } else {
            null
        }
        val exo = playerController?.getActivePlayer()
        // Never expose the shared ExoPlayer to the Mini PiP ContentFrame while in fullscreen.
        _activePlayer.value = null
        _state.value = LivePiPState(
            mode = LivePiPMode.FULLSCREEN,
            activeRequest = normalized,
            channelId = normalized.channelId,
            channelName = normalized.channelName,
            logoUrl = normalized.logoUrl,
            streamUrl = cleanUrl,
            currentProgramTitle = normalized.currentProgramTitle,
            isBuffering = exo?.playbackState == Player.STATE_BUFFERING,
            isPlaying = exo?.isPlaying == true,
            decodedStreamBadge = preservedBadge,
            errorMessage = null,
            enteredEpgPipAtMs = 0L,
        )
    }

    fun updateActiveLiveChannel(
        request: PlaybackRequest.LiveChannel,
        isBuffering: Boolean,
        isPlaying: Boolean,
        errorMessage: String? = null,
    ) {
        val cleanUrl = request.streamUrl.trim()
        val normalized = request.copy(streamUrl = cleanUrl)
        val currentMode = _state.value.mode.let {
            if (it == LivePiPMode.NONE) LivePiPMode.FULLSCREEN else it
        }
        val isSameChannel = _state.value.channelId == normalized.channelId &&
            _state.value.streamUrl == cleanUrl
        if (!isSameChannel) {
            latestVideoWidth = 0
            latestVideoHeight = 0
        }
        val preservedBadge = if (isSameChannel) _state.value.decodedStreamBadge else null
        _activePlayer.value = if (currentMode == LivePiPMode.EPG_PIP) {
            playerController?.getActivePlayer()
        } else {
            null
        }
        _state.value = LivePiPState(
            mode = currentMode,
            activeRequest = normalized,
            channelId = normalized.channelId,
            channelName = normalized.channelName,
            logoUrl = normalized.logoUrl,
            streamUrl = cleanUrl,
            currentProgramTitle = normalized.currentProgramTitle,
            isBuffering = isBuffering,
            isPlaying = isPlaying,
            decodedStreamBadge = preservedBadge,
            errorMessage = errorMessage,
        )
    }

    fun enterEpgPiP(
        request: PlaybackRequest.LiveChannel,
        decodedStreamBadge: String? = null,
    ) {
        val cleanUrl = request.streamUrl.trim()
        val normalized = request.copy(streamUrl = cleanUrl)
        val controller = playerController
        controller?.attachListener(pipPlayerListener)
        val exo = controller?.getActivePlayer()
        val resolvedBadge = decodedStreamBadge?.takeIf { it.isNotBlank() }
            ?: computeLiveStreamBadge()
        _activePlayer.value = exo
        _state.value = LivePiPState(
            mode = LivePiPMode.EPG_PIP,
            activeRequest = normalized,
            channelId = normalized.channelId,
            channelName = normalized.channelName,
            logoUrl = normalized.logoUrl,
            streamUrl = cleanUrl,
            currentProgramTitle = normalized.currentProgramTitle,
            isBuffering = exo?.playbackState == Player.STATE_BUFFERING,
            isPlaying = exo?.isPlaying == true,
            decodedStreamBadge = resolvedBadge,
            errorMessage = null,
            enteredEpgPipAtMs = clockMs(),
        )
    }

    /**
     * Starts Mini PiP preview directly from [LivePiPMode.NONE] or swaps the stream when already
     * in [LivePiPMode.EPG_PIP]. No-op if the exact same healthy channel stream is already playing.
     */
    fun startOrSwapPiP(request: PlaybackRequest.LiveChannel) {
        val cleanUrl = request.streamUrl.trim()
        val normalized = request.copy(streamUrl = cleanUrl)
        val current = _state.value
        if (current.mode == LivePiPMode.FULLSCREEN) {
            return
        }
        if (current.isEpgPipActive &&
            current.channelId == normalized.channelId &&
            current.streamUrl == cleanUrl &&
            cleanUrl.isNotEmpty() &&
            current.errorMessage == null &&
            backend.hasActivePlayer()
        ) {
            return
        }
        latestVideoWidth = 0
        latestVideoHeight = 0
        _state.value = LivePiPState(
            mode = LivePiPMode.EPG_PIP,
            activeRequest = normalized,
            channelId = normalized.channelId,
            channelName = normalized.channelName,
            logoUrl = normalized.logoUrl,
            streamUrl = cleanUrl,
            currentProgramTitle = normalized.currentProgramTitle,
            isBuffering = cleanUrl.isNotEmpty(),
            isPlaying = false,
            decodedStreamBadge = null,
            errorMessage = if (cleanUrl.isBlank()) "Stream URL is empty for this channel." else null,
            enteredEpgPipAtMs = 0L,
        )
        if (cleanUrl.isNotBlank() && playerController != null) {
            val mediaItem = playerController.buildMediaItem(streamUrl = cleanUrl)
            val exo = playerController.prepare(
                mediaItem = mediaItem,
                startPositionMs = 0L,
                playWhenReady = true,
                listener = pipPlayerListener,
            )
            _activePlayer.value = exo
        }
    }

    fun swapChannelInPiP(request: PlaybackRequest.LiveChannel) {
        if (_state.value.mode != LivePiPMode.EPG_PIP) return
        startOrSwapPiP(request)
    }

    fun onVodPlaybackStarting() {
        if (_state.value.isActive || backend.hasActivePlayer()) {
            stopAndRelease()
        }
    }

    fun stopAndReleaseIfEpgPip() {
        if (_state.value.mode == LivePiPMode.EPG_PIP) {
            stopAndRelease()
        }
    }

    fun stopAndRelease() {
        latestVideoWidth = 0
        latestVideoHeight = 0
        playerController?.attachListener(null)
        backend.releasePlayer()
        _activePlayer.value = null
        _state.value = LivePiPState()
    }
}
