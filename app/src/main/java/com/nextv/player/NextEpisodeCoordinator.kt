package com.nextv.player

import com.nextv.core.crypto.AutoPlayNextMode
import com.nextv.data.debrid.DebridCandidate
import com.nextv.data.metadata.SkipSegment

sealed interface NextEpisodePreloadState {
    data object Idle : NextEpisodePreloadState
    data object Resolving : NextEpisodePreloadState
    data class Ready(
        val hint: NextEpisodeHint,
        val streamUrl: String,
        val fallbackCandidates: List<DebridCandidate> = emptyList(),
        val externalSubtitles: List<SubtitleTrackOption> = emptyList(),
    ) : NextEpisodePreloadState

    data class NeedsManualSelection(
        val hint: NextEpisodeHint,
        val options: List<NextEpisodeStreamOption> = emptyList(),
        val externalSubtitles: List<SubtitleTrackOption> = emptyList(),
        val message: String? = null,
    ) : NextEpisodePreloadState

    data class Failed(
        val hint: NextEpisodeHint,
        val message: String,
    ) : NextEpisodePreloadState
}

data class NextEpisodeUiState(
    val visible: Boolean = false,
    val hint: NextEpisodeHint? = null,
    val countdownSecondsRemaining: Int? = null,
    val countdownTotalSeconds: Int = NextEpisodeCoordinator.DEFAULT_COUNTDOWN_SECONDS,
    val preloadState: NextEpisodePreloadState = NextEpisodePreloadState.Idle,
    val dismissed: Boolean = false,
    val autoTriggerReady: Boolean = false,
) {
    val countdownProgress: Float
        get() {
            val remaining = countdownSecondsRemaining ?: return 0f
            val total = countdownTotalSeconds.coerceAtLeast(1)
            return (remaining.toFloat() / total.toFloat()).coerceIn(0f, 1f)
        }
}

/**
 * Pure state coordinator managing Auto-Play Next Episode background stream pre-resolution,
 * outro/credits vs. 45-second fallback popup triggers, and the 10-second countdown ring.
 */
class NextEpisodeCoordinator(
    private val countdownTotalSeconds: Int = DEFAULT_COUNTDOWN_SECONDS,
) {
    private var hint: NextEpisodeHint? = null
    private var creditsStartMs: Long? = null
    private var preloadState: NextEpisodePreloadState = NextEpisodePreloadState.Idle
    private var preloadAttempted: Boolean = false
    private var visible: Boolean = false
    private var dismissed: Boolean = false
    private var countdownSecondsRemaining: Int? = null
    private var autoTriggerReady: Boolean = false

    val state: NextEpisodeUiState
        get() = NextEpisodeUiState(
            visible = visible,
            hint = hint,
            countdownSecondsRemaining = countdownSecondsRemaining,
            countdownTotalSeconds = countdownTotalSeconds,
            preloadState = preloadState,
            dismissed = dismissed,
            autoTriggerReady = autoTriggerReady,
        )

    fun reset(nextEpisodeHint: NextEpisodeHint?) {
        hint = nextEpisodeHint
        creditsStartMs = null
        preloadState = NextEpisodePreloadState.Idle
        preloadAttempted = false
        visible = false
        dismissed = false
        countdownSecondsRemaining = null
        autoTriggerReady = false
    }

    fun updateSkipSegments(segments: List<SkipSegment>) {
        creditsStartMs = segments
            .filter { it.isValid && it.type.isOutroOrCredits() }
            .minOfOrNull { it.startMs }
    }

    fun shouldStartPreload(
        positionMs: Long,
        durationMs: Long,
        mode: AutoPlayNextMode,
    ): Boolean {
        if (hint == null || dismissed || preloadAttempted) return false
        if (mode == AutoPlayNextMode.OFF) return false

        val creditsStart = creditsStartMs
        val hitCreditsLead = creditsStart != null &&
            positionMs >= (creditsStart - PRELOAD_LEAD_BEFORE_CREDITS_MS).coerceAtLeast(0L)
        val hitDurationLead = durationMs > 0L &&
            (durationMs - positionMs).coerceAtLeast(0L) <= PRELOAD_LEAD_FROM_END_MS
        return hitCreditsLead || hitDurationLead
    }

    fun markPreloadResolving() {
        if (hint == null) return
        preloadAttempted = true
        preloadState = NextEpisodePreloadState.Resolving
    }

    fun markPreloadReady(
        streamUrl: String,
        fallbackCandidates: List<DebridCandidate> = emptyList(),
        externalSubtitles: List<SubtitleTrackOption> = emptyList(),
    ) {
        val currentHint = hint ?: return
        preloadAttempted = true
        preloadState = NextEpisodePreloadState.Ready(
            hint = currentHint,
            streamUrl = streamUrl,
            fallbackCandidates = fallbackCandidates,
            externalSubtitles = externalSubtitles,
        )
    }

    fun markPreloadNeedsManual(
        options: List<NextEpisodeStreamOption>,
        externalSubtitles: List<SubtitleTrackOption>,
        message: String?,
    ) {
        val currentHint = hint ?: return
        preloadAttempted = true
        preloadState = NextEpisodePreloadState.NeedsManualSelection(
            hint = currentHint,
            options = options,
            externalSubtitles = externalSubtitles,
            message = message,
        )
        // Pause automatic countdown so the user can explicitly pick a source or exit cleanly.
        countdownSecondsRemaining = null
        autoTriggerReady = false
    }

    fun markPreloadFailed(message: String) {
        val currentHint = hint ?: return
        preloadAttempted = true
        preloadState = NextEpisodePreloadState.Failed(
            hint = currentHint,
            message = message,
        )
        countdownSecondsRemaining = null
        autoTriggerReady = false
    }

    fun evaluatePosition(
        positionMs: Long,
        durationMs: Long,
        mode: AutoPlayNextMode,
        isPlaybackEnded: Boolean = false,
    ): NextEpisodeUiState {
        if (hint == null || dismissed || mode == AutoPlayNextMode.OFF) {
            visible = false
            countdownSecondsRemaining = null
            autoTriggerReady = false
            return state
        }

        val creditsStart = creditsStartMs
        val inCredits = creditsStart != null && positionMs >= creditsStart
        val inFinalWindow = durationMs > CARD_FALLBACK_LEAD_FROM_END_MS &&
            (durationMs - positionMs).coerceAtLeast(0L) in 0L..CARD_FALLBACK_LEAD_FROM_END_MS
        val shouldShow = isPlaybackEnded || inCredits || inFinalWindow

        if (shouldShow && !visible) {
            visible = true
            autoTriggerReady = false
            countdownSecondsRemaining = if (mode == AutoPlayNextMode.AUTO_COUNTDOWN && canAutoAdvance()) {
                countdownTotalSeconds
            } else {
                null
            }
        } else if (!shouldShow && visible && !isPlaybackEnded) {
            // User seeked backward before the credits/final window.
            visible = false
            countdownSecondsRemaining = null
            autoTriggerReady = false
        } else if (visible) {
            if (mode == AutoPlayNextMode.POPUP_ONLY || !canAutoAdvance()) {
                countdownSecondsRemaining = null
                autoTriggerReady = false
            } else if (countdownSecondsRemaining == null && !autoTriggerReady) {
                countdownSecondsRemaining = countdownTotalSeconds
            }
        }

        return state
    }

    /**
     * Advances the countdown timer by 1 second. Returns `true` when countdown hits 0 and
     * automatic transition should fire.
     */
    fun tickCountdownOneSecond(mode: AutoPlayNextMode): Boolean {
        if (!visible || dismissed || mode != AutoPlayNextMode.AUTO_COUNTDOWN || !canAutoAdvance()) {
            countdownSecondsRemaining = null
            autoTriggerReady = false
            return false
        }
        val current = countdownSecondsRemaining ?: return false
        if (current <= 1) {
            countdownSecondsRemaining = 0
            autoTriggerReady = true
            return true
        }
        countdownSecondsRemaining = current - 1
        return false
    }

    fun dismiss() {
        visible = false
        dismissed = true
        countdownSecondsRemaining = null
        autoTriggerReady = false
    }

    private fun canAutoAdvance(): Boolean =
        preloadState !is NextEpisodePreloadState.NeedsManualSelection &&
            preloadState !is NextEpisodePreloadState.Failed

    companion object {
        const val PRELOAD_LEAD_FROM_END_MS = 90_000L
        const val PRELOAD_LEAD_BEFORE_CREDITS_MS = 30_000L
        const val CARD_FALLBACK_LEAD_FROM_END_MS = 45_000L
        const val DEFAULT_COUNTDOWN_SECONDS = 10
    }
}
