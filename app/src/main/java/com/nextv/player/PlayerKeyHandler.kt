package com.nextv.player

import androidx.compose.ui.input.key.Key

enum class PlayerUiMode {
    HUD_HIDDEN,
    HUD_VISIBLE,
    OVERLAY_OPEN,
    MODAL_BLOCKING,
}

enum class HudFocusTarget {
    TIMELINE_SCRUBBER,
    PLAY_PAUSE,
    ACTION_ROW,
}

enum class PlayerKey {
    DPAD_UP,
    DPAD_DOWN,
    DPAD_LEFT,
    DPAD_RIGHT,
    DPAD_CENTER,
    ENTER,
    MEDIA_PLAY_PAUSE,
    MEDIA_PLAY,
    MEDIA_PAUSE,
    MEDIA_REWIND,
    MEDIA_FAST_FORWARD,
    CHANNEL_UP,
    CHANNEL_DOWN,
    LAST_CHANNEL,
    GUIDE,
    MENU,
    BACK,
    OTHER,
}

data class PlayerKeyContext(
    val mode: PlayerUiMode,
    val isLive: Boolean,
    val focusedHudTarget: HudFocusTarget = HudFocusTarget.PLAY_PAUSE,
    val upNextCardVisible: Boolean = false,
    val skipIntroButtonVisible: Boolean = false,
    val hasPendingLiveSurf: Boolean = false,
)

sealed interface PlayerKeyAction {
    data class PassThrough(val resetHudTimer: Boolean = false) : PlayerKeyAction
    data class ConsumeNoOp(val resetHudTimer: Boolean = false) : PlayerKeyAction
    data class WakeHud(val focusTarget: HudFocusTarget) : PlayerKeyAction
    data object HideHud : PlayerKeyAction
    data class QuickSeek(
        val deltaMs: Long,
        val showMiniPreview: Boolean,
        val resetHudTimer: Boolean,
    ) : PlayerKeyAction
    data object FocusActionRow : PlayerKeyAction
    data class TogglePlayPause(val wakeHud: Boolean) : PlayerKeyAction
    data class SetPlaying(val play: Boolean, val wakeHud: Boolean) : PlayerKeyAction
    data class ZapChannel(val delta: Int) : PlayerKeyAction
    data object CommitPendingSurf : PlayerKeyAction
    data object CancelPendingSurf : PlayerKeyAction
    data object FlipPreviousChannel : PlayerKeyAction
    data object OpenChannelSwitcher : PlayerKeyAction
    data object CloseOverlay : PlayerKeyAction
    data object DismissUpNext : PlayerKeyAction
    data object DismissSkipIntro : PlayerKeyAction
    data object ExitPlayer : PlayerKeyAction
}

/**
 * Pure, framework-independent state machine governing Android TV D-pad and media remote routing
 * across HUD hidden, HUD visible, overlay sheet/drawer, and blocking modal player states.
 */
object PlayerKeyRouter {
    const val QUICK_SEEK_STEP_MS = 10_000L

    fun route(
        context: PlayerKeyContext,
        key: PlayerKey,
    ): PlayerKeyAction = when (context.mode) {
        PlayerUiMode.MODAL_BLOCKING -> routeModalBlocking(key)
        PlayerUiMode.OVERLAY_OPEN -> routeOverlayOpen(key)
        PlayerUiMode.HUD_HIDDEN -> routeHudHidden(context, key)
        PlayerUiMode.HUD_VISIBLE -> routeHudVisible(context, key)
    }

    private fun routeModalBlocking(key: PlayerKey): PlayerKeyAction = when (key) {
        PlayerKey.BACK -> PlayerKeyAction.ExitPlayer
        PlayerKey.DPAD_UP,
        PlayerKey.DPAD_DOWN,
        PlayerKey.DPAD_LEFT,
        PlayerKey.DPAD_RIGHT,
        PlayerKey.DPAD_CENTER,
        PlayerKey.ENTER,
        -> PlayerKeyAction.PassThrough(resetHudTimer = false)
        else -> PlayerKeyAction.ConsumeNoOp(resetHudTimer = false)
    }

    private fun routeOverlayOpen(key: PlayerKey): PlayerKeyAction = when (key) {
        PlayerKey.BACK -> PlayerKeyAction.CloseOverlay
        PlayerKey.DPAD_UP,
        PlayerKey.DPAD_DOWN,
        PlayerKey.DPAD_LEFT,
        PlayerKey.DPAD_RIGHT,
        PlayerKey.DPAD_CENTER,
        PlayerKey.ENTER,
        -> PlayerKeyAction.PassThrough(resetHudTimer = false)
        else -> PlayerKeyAction.ConsumeNoOp(resetHudTimer = false)
    }

    private fun routeHudHidden(
        context: PlayerKeyContext,
        key: PlayerKey,
    ): PlayerKeyAction {
        if (!context.isLive && context.upNextCardVisible) {
            return when (key) {
                PlayerKey.BACK -> PlayerKeyAction.DismissUpNext
                PlayerKey.DPAD_LEFT,
                PlayerKey.DPAD_RIGHT,
                PlayerKey.DPAD_CENTER,
                PlayerKey.ENTER,
                -> PlayerKeyAction.PassThrough(resetHudTimer = false)
                PlayerKey.DPAD_UP -> PlayerKeyAction.WakeHud(HudFocusTarget.TIMELINE_SCRUBBER)
                PlayerKey.DPAD_DOWN,
                PlayerKey.MENU,
                -> PlayerKeyAction.WakeHud(HudFocusTarget.PLAY_PAUSE)
                PlayerKey.MEDIA_PLAY_PAUSE -> PlayerKeyAction.TogglePlayPause(wakeHud = true)
                PlayerKey.MEDIA_PLAY -> PlayerKeyAction.SetPlaying(play = true, wakeHud = true)
                PlayerKey.MEDIA_PAUSE -> PlayerKeyAction.SetPlaying(play = false, wakeHud = true)
                PlayerKey.MEDIA_REWIND -> PlayerKeyAction.QuickSeek(
                    deltaMs = -QUICK_SEEK_STEP_MS,
                    showMiniPreview = true,
                    resetHudTimer = false,
                )
                PlayerKey.MEDIA_FAST_FORWARD -> PlayerKeyAction.QuickSeek(
                    deltaMs = QUICK_SEEK_STEP_MS,
                    showMiniPreview = true,
                    resetHudTimer = false,
                )
                else -> PlayerKeyAction.PassThrough(resetHudTimer = false)
            }
        }

        if (!context.isLive && context.skipIntroButtonVisible) {
            return when (key) {
                PlayerKey.BACK -> PlayerKeyAction.DismissSkipIntro
                PlayerKey.DPAD_CENTER,
                PlayerKey.ENTER,
                -> PlayerKeyAction.PassThrough(resetHudTimer = false)
                PlayerKey.DPAD_LEFT,
                PlayerKey.MEDIA_REWIND,
                -> PlayerKeyAction.QuickSeek(
                    deltaMs = -QUICK_SEEK_STEP_MS,
                    showMiniPreview = true,
                    resetHudTimer = false,
                )
                PlayerKey.DPAD_RIGHT,
                PlayerKey.MEDIA_FAST_FORWARD,
                -> PlayerKeyAction.QuickSeek(
                    deltaMs = QUICK_SEEK_STEP_MS,
                    showMiniPreview = true,
                    resetHudTimer = false,
                )
                PlayerKey.DPAD_UP -> PlayerKeyAction.WakeHud(HudFocusTarget.TIMELINE_SCRUBBER)
                PlayerKey.DPAD_DOWN,
                PlayerKey.MENU,
                -> PlayerKeyAction.WakeHud(HudFocusTarget.PLAY_PAUSE)
                PlayerKey.MEDIA_PLAY_PAUSE -> PlayerKeyAction.TogglePlayPause(wakeHud = true)
                PlayerKey.MEDIA_PLAY -> PlayerKeyAction.SetPlaying(play = true, wakeHud = true)
                PlayerKey.MEDIA_PAUSE -> PlayerKeyAction.SetPlaying(play = false, wakeHud = true)
                else -> PlayerKeyAction.PassThrough(resetHudTimer = false)
            }
        }

        if (context.isLive) {
            return when (key) {
                PlayerKey.BACK -> if (context.hasPendingLiveSurf) {
                    PlayerKeyAction.CancelPendingSurf
                } else {
                    PlayerKeyAction.ExitPlayer
                }
                PlayerKey.DPAD_UP -> PlayerKeyAction.ZapChannel(-1)
                PlayerKey.DPAD_DOWN -> PlayerKeyAction.ZapChannel(+1)
                PlayerKey.CHANNEL_UP -> PlayerKeyAction.ZapChannel(+1)
                PlayerKey.CHANNEL_DOWN -> PlayerKeyAction.ZapChannel(-1)
                PlayerKey.DPAD_RIGHT,
                PlayerKey.LAST_CHANNEL,
                -> PlayerKeyAction.FlipPreviousChannel
                PlayerKey.DPAD_LEFT,
                PlayerKey.MENU,
                PlayerKey.GUIDE,
                -> PlayerKeyAction.OpenChannelSwitcher
                PlayerKey.DPAD_CENTER,
                PlayerKey.ENTER,
                -> if (context.hasPendingLiveSurf) {
                    PlayerKeyAction.CommitPendingSurf
                } else {
                    PlayerKeyAction.WakeHud(HudFocusTarget.PLAY_PAUSE)
                }
                PlayerKey.MEDIA_PLAY_PAUSE -> PlayerKeyAction.TogglePlayPause(wakeHud = true)
                PlayerKey.MEDIA_PLAY -> PlayerKeyAction.SetPlaying(play = true, wakeHud = true)
                PlayerKey.MEDIA_PAUSE -> PlayerKeyAction.SetPlaying(play = false, wakeHud = true)
                else -> PlayerKeyAction.PassThrough(resetHudTimer = false)
            }
        }

        return when (key) {
            PlayerKey.BACK -> PlayerKeyAction.ExitPlayer
            PlayerKey.DPAD_UP -> PlayerKeyAction.WakeHud(HudFocusTarget.TIMELINE_SCRUBBER)
            PlayerKey.DPAD_DOWN,
            PlayerKey.MENU,
            -> PlayerKeyAction.WakeHud(HudFocusTarget.PLAY_PAUSE)
            PlayerKey.DPAD_LEFT,
            PlayerKey.MEDIA_REWIND,
            -> PlayerKeyAction.QuickSeek(
                deltaMs = -QUICK_SEEK_STEP_MS,
                showMiniPreview = true,
                resetHudTimer = false,
            )
            PlayerKey.DPAD_RIGHT,
            PlayerKey.MEDIA_FAST_FORWARD,
            -> PlayerKeyAction.QuickSeek(
                deltaMs = QUICK_SEEK_STEP_MS,
                showMiniPreview = true,
                resetHudTimer = false,
            )
            PlayerKey.DPAD_CENTER,
            PlayerKey.ENTER,
            PlayerKey.MEDIA_PLAY_PAUSE,
            -> PlayerKeyAction.TogglePlayPause(wakeHud = true)
            PlayerKey.MEDIA_PLAY -> PlayerKeyAction.SetPlaying(play = true, wakeHud = true)
            PlayerKey.MEDIA_PAUSE -> PlayerKeyAction.SetPlaying(play = false, wakeHud = true)
            else -> PlayerKeyAction.PassThrough(resetHudTimer = false)
        }
    }

    private fun routeHudVisible(
        context: PlayerKeyContext,
        key: PlayerKey,
    ): PlayerKeyAction = when (key) {
        PlayerKey.BACK -> PlayerKeyAction.HideHud
        PlayerKey.MEDIA_PLAY_PAUSE -> PlayerKeyAction.TogglePlayPause(wakeHud = false)
        PlayerKey.MEDIA_PLAY -> PlayerKeyAction.SetPlaying(play = true, wakeHud = false)
        PlayerKey.MEDIA_PAUSE -> PlayerKeyAction.SetPlaying(play = false, wakeHud = false)
        PlayerKey.MEDIA_REWIND -> if (!context.isLive) {
            PlayerKeyAction.QuickSeek(
                deltaMs = -QUICK_SEEK_STEP_MS,
                showMiniPreview = false,
                resetHudTimer = true,
            )
        } else {
            PlayerKeyAction.ConsumeNoOp(resetHudTimer = true)
        }
        PlayerKey.MEDIA_FAST_FORWARD -> if (!context.isLive) {
            PlayerKeyAction.QuickSeek(
                deltaMs = QUICK_SEEK_STEP_MS,
                showMiniPreview = false,
                resetHudTimer = true,
            )
        } else {
            PlayerKeyAction.ConsumeNoOp(resetHudTimer = true)
        }
        PlayerKey.CHANNEL_UP -> if (context.isLive) {
            PlayerKeyAction.ZapChannel(+1)
        } else {
            PlayerKeyAction.PassThrough(resetHudTimer = false)
        }
        PlayerKey.CHANNEL_DOWN -> if (context.isLive) {
            PlayerKeyAction.ZapChannel(-1)
        } else {
            PlayerKeyAction.PassThrough(resetHudTimer = false)
        }
        PlayerKey.LAST_CHANNEL -> if (context.isLive) {
            PlayerKeyAction.FlipPreviousChannel
        } else {
            PlayerKeyAction.PassThrough(resetHudTimer = false)
        }
        PlayerKey.GUIDE -> if (context.isLive) {
            PlayerKeyAction.OpenChannelSwitcher
        } else {
            PlayerKeyAction.PassThrough(resetHudTimer = false)
        }
        PlayerKey.DPAD_LEFT -> if (!context.isLive && context.focusedHudTarget == HudFocusTarget.TIMELINE_SCRUBBER) {
            PlayerKeyAction.QuickSeek(
                deltaMs = -QUICK_SEEK_STEP_MS,
                showMiniPreview = false,
                resetHudTimer = true,
            )
        } else {
            PlayerKeyAction.PassThrough(resetHudTimer = true)
        }
        PlayerKey.DPAD_RIGHT -> if (!context.isLive && context.focusedHudTarget == HudFocusTarget.TIMELINE_SCRUBBER) {
            PlayerKeyAction.QuickSeek(
                deltaMs = QUICK_SEEK_STEP_MS,
                showMiniPreview = false,
                resetHudTimer = true,
            )
        } else {
            PlayerKeyAction.PassThrough(resetHudTimer = true)
        }
        PlayerKey.DPAD_DOWN -> if (!context.isLive && context.focusedHudTarget == HudFocusTarget.TIMELINE_SCRUBBER) {
            PlayerKeyAction.FocusActionRow
        } else {
            PlayerKeyAction.PassThrough(resetHudTimer = true)
        }
        PlayerKey.DPAD_UP -> if (!context.isLive && context.focusedHudTarget == HudFocusTarget.TIMELINE_SCRUBBER) {
            PlayerKeyAction.ConsumeNoOp(resetHudTimer = true)
        } else {
            PlayerKeyAction.PassThrough(resetHudTimer = true)
        }
        PlayerKey.DPAD_CENTER,
        PlayerKey.ENTER,
        -> if (!context.isLive && context.focusedHudTarget == HudFocusTarget.TIMELINE_SCRUBBER) {
            PlayerKeyAction.ConsumeNoOp(resetHudTimer = true)
        } else {
            PlayerKeyAction.PassThrough(resetHudTimer = true)
        }
        else -> PlayerKeyAction.PassThrough(resetHudTimer = false)
    }
}

fun Key.toPlayerKey(): PlayerKey = when (this) {
    Key.DirectionUp -> PlayerKey.DPAD_UP
    Key.DirectionDown -> PlayerKey.DPAD_DOWN
    Key.DirectionLeft -> PlayerKey.DPAD_LEFT
    Key.DirectionRight -> PlayerKey.DPAD_RIGHT
    Key.DirectionCenter -> PlayerKey.DPAD_CENTER
    Key.Enter, Key.NumPadEnter -> PlayerKey.ENTER
    Key.MediaPlayPause -> PlayerKey.MEDIA_PLAY_PAUSE
    Key.MediaPlay -> PlayerKey.MEDIA_PLAY
    Key.MediaPause -> PlayerKey.MEDIA_PAUSE
    Key.MediaRewind -> PlayerKey.MEDIA_REWIND
    Key.MediaFastForward -> PlayerKey.MEDIA_FAST_FORWARD
    Key.ChannelUp -> PlayerKey.CHANNEL_UP
    Key.ChannelDown -> PlayerKey.CHANNEL_DOWN
    Key.LastChannel, Key.MediaPrevious -> PlayerKey.LAST_CHANNEL
    Key.Guide -> PlayerKey.GUIDE
    Key.Menu -> PlayerKey.MENU
    Key.Back, Key.Escape -> PlayerKey.BACK
    else -> PlayerKey.OTHER
}

/**
 * Pure-Kotlin policy governing progressive seek acceleration while Left/Right/RW/FF are held,
 * end-of-stream clamping to avoid EOF / HTTP 416 range errors, and signed delta formatting.
 */
object ProgressiveSeekPolicy {
    const val REPEAT_STEP_INTERVAL_MS = 160L
    const val END_SAFETY_MARGIN_MS = 2_000L
    const val SINGLE_TAP_DEBOUNCE_MS = 260L
    const val HELD_SAFETY_COMMIT_MS = 480L
    const val MAX_STEP_MS = 300_000L

    fun clampSeekTargetMs(
        targetMs: Long,
        durationMs: Long,
    ): Long = when {
        durationMs > END_SAFETY_MARGIN_MS -> targetMs.coerceIn(0L, durationMs - END_SAFETY_MARGIN_MS)
        durationMs > 0L -> targetMs.coerceIn(0L, durationMs)
        else -> targetMs.coerceAtLeast(0L)
    }

    fun stepForHoldDurationMs(heldMs: Long): Long = when {
        heldMs < 1_000L -> 10_000L
        heldMs < 2_200L -> 15_000L
        heldMs < 3_600L -> 30_000L
        heldMs < 5_200L -> 60_000L
        heldMs < 7_000L -> 120_000L
        else -> MAX_STEP_MS
    }

    fun formatSeekDelta(deltaMs: Long): String {
        val totalSeconds = deltaMs / 1_000L
        val sign = if (totalSeconds >= 0L) "+" else "-"
        val absSeconds = kotlin.math.abs(totalSeconds)
        val hours = absSeconds / 3_600L
        val minutes = (absSeconds % 3_600L) / 60L
        val seconds = absSeconds % 60L
        return when {
            hours > 0L && minutes > 0L -> "${sign}${hours}h ${minutes}m"
            hours > 0L -> "${sign}${hours}h"
            minutes > 0L && seconds > 0L -> "${sign}${minutes}m ${seconds}s"
            minutes > 0L -> "${sign}${minutes}m"
            else -> "${sign}${absSeconds}s"
        }
    }

    fun formatMinimalSeekLabel(
        targetFormatted: String,
        direction: Int,
    ): String = when {
        direction < 0 -> "« $targetFormatted"
        direction > 0 -> "$targetFormatted »"
        else -> targetFormatted
    }
}

/**
 * Pure-Kotlin helper coordinating direct `Key.Back`/`Key.Escape` preview events and Android's
 * `BackHandler` dispatcher so Back ALWAYS fires cleanly (even when a Media3 `SurfaceView`
 * interferes with `OnBackPressedDispatcher`) without double-handling a single press.
 */
class PlayerBackDispatchGuard(
    private val dedupWindowMs: Long = DEFAULT_DEDUP_WINDOW_MS,
) {
    @Volatile
    private var lastPreviewBackHandledAtMs: Long = NO_TIMESTAMP

    fun markPreviewKeyBackHandled(nowMs: Long) {
        lastPreviewBackHandledAtMs = nowMs
    }

    fun shouldHandleSystemBack(nowMs: Long): Boolean {
        val last = lastPreviewBackHandledAtMs
        if (last == NO_TIMESTAMP) return true
        val elapsed = nowMs - last
        return elapsed < 0L || elapsed >= dedupWindowMs
    }

    fun reset() {
        lastPreviewBackHandledAtMs = NO_TIMESTAMP
    }

    companion object {
        const val DEFAULT_DEDUP_WINDOW_MS = 160L
        private const val NO_TIMESTAMP = -1L

        fun resolveBackAction(
            showCinemaCurtain: Boolean,
            mode: PlayerUiMode,
            isLive: Boolean,
            focusedHudTarget: HudFocusTarget = HudFocusTarget.PLAY_PAUSE,
            upNextCardVisible: Boolean = false,
            skipIntroButtonVisible: Boolean = false,
            hasPendingLiveSurf: Boolean = false,
        ): PlayerKeyAction = when {
            isLive && hasPendingLiveSurf -> PlayerKeyAction.CancelPendingSurf
            showCinemaCurtain -> PlayerKeyAction.ExitPlayer
            else -> PlayerKeyRouter.route(
                context = PlayerKeyContext(
                    mode = mode,
                    isLive = isLive,
                    focusedHudTarget = focusedHudTarget,
                    upNextCardVisible = upNextCardVisible,
                    skipIntroButtonVisible = skipIntroButtonVisible,
                    hasPendingLiveSurf = hasPendingLiveSurf,
                ),
                key = PlayerKey.BACK,
            )
        }
    }
}
