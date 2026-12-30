package com.nextv.player

import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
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
    val errorMessage: String? = null,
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
) {
    @Inject
    constructor(
        playerController: NexTVPlayerController,
    ) : this(
        backend = playerController,
        playerController = playerController,
    )

    internal constructor(
        backend: LivePlayerBackend,
    ) : this(
        backend = backend,
        playerController = null,
    )

    private val _state = MutableStateFlow(LivePiPState())
    val state: StateFlow<LivePiPState> = _state.asStateFlow()

    private val _activePlayer = MutableStateFlow<ExoPlayer?>(null)
    val activePlayer: StateFlow<ExoPlayer?> = _activePlayer.asStateFlow()

    private val pipPlayerListener = object : Player.Listener {
        override fun onPlaybackStateChanged(playbackState: Int) {
            val isBuffering = playbackState == Player.STATE_BUFFERING
            _state.update { current ->
                if (!current.isEpgPipActive) return@update current
                current.copy(
                    isBuffering = isBuffering,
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

    fun canReuseActiveStream(request: PlaybackRequest.LiveChannel): Boolean {
        val current = _state.value
        val cleanUrl = request.streamUrl.trim()
        return backend.hasActivePlayer() &&
            current.isActive &&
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
            val isSameStream = current.channelId == normalized.channelId &&
                current.streamUrl == cleanUrl &&
                cleanUrl.isNotEmpty()
            _state.value = if (isSameStream) {
                current.copy(
                    mode = LivePiPMode.FULLSCREEN,
                    activeRequest = normalized,
                    channelName = normalized.channelName,
                    logoUrl = normalized.logoUrl,
                    currentProgramTitle = normalized.currentProgramTitle,
                    errorMessage = null,
                )
            } else {
                current.copy(
                    mode = LivePiPMode.FULLSCREEN,
                    errorMessage = null,
                )
            }
        }
        return normalized
    }

    fun enterFullscreen(request: PlaybackRequest.LiveChannel) {
        val cleanUrl = request.streamUrl.trim()
        val normalized = request.copy(streamUrl = cleanUrl)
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
            errorMessage = null,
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
            errorMessage = errorMessage,
        )
    }

    fun enterEpgPiP(request: PlaybackRequest.LiveChannel) {
        val cleanUrl = request.streamUrl.trim()
        val normalized = request.copy(streamUrl = cleanUrl)
        val controller = playerController
        controller?.attachListener(pipPlayerListener)
        val exo = controller?.getActivePlayer()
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
            errorMessage = null,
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
        if (current.isEpgPipActive &&
            current.channelId == normalized.channelId &&
            current.streamUrl == cleanUrl &&
            cleanUrl.isNotEmpty() &&
            current.errorMessage == null &&
            backend.hasActivePlayer()
        ) {
            return
        }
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
            errorMessage = if (cleanUrl.isBlank()) "Stream URL is empty for this channel." else null,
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

    fun stopAndRelease() {
        playerController?.attachListener(null)
        backend.releasePlayer()
        _activePlayer.value = null
        _state.value = LivePiPState()
    }
}
