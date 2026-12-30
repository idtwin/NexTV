package com.nextv.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayerKeyRouterTest {

    private val dpadArrows = listOf(
        PlayerKey.DPAD_UP,
        PlayerKey.DPAD_DOWN,
        PlayerKey.DPAD_LEFT,
        PlayerKey.DPAD_RIGHT,
    )

    @Test
    fun arrowKeys_neverEmitPauseOrTogglePlay_inAnyMode() {
        val contexts = listOf(
            PlayerKeyContext(mode = PlayerUiMode.HUD_HIDDEN, isLive = false),
            PlayerKeyContext(mode = PlayerUiMode.HUD_HIDDEN, isLive = false, upNextCardVisible = true),
            PlayerKeyContext(mode = PlayerUiMode.HUD_HIDDEN, isLive = true),
            PlayerKeyContext(
                mode = PlayerUiMode.HUD_VISIBLE,
                isLive = false,
                focusedHudTarget = HudFocusTarget.TIMELINE_SCRUBBER,
            ),
            PlayerKeyContext(
                mode = PlayerUiMode.HUD_VISIBLE,
                isLive = false,
                focusedHudTarget = HudFocusTarget.PLAY_PAUSE,
            ),
            PlayerKeyContext(
                mode = PlayerUiMode.HUD_VISIBLE,
                isLive = false,
                focusedHudTarget = HudFocusTarget.ACTION_ROW,
            ),
            PlayerKeyContext(
                mode = PlayerUiMode.HUD_VISIBLE,
                isLive = true,
                focusedHudTarget = HudFocusTarget.PLAY_PAUSE,
            ),
            PlayerKeyContext(mode = PlayerUiMode.OVERLAY_OPEN, isLive = false),
            PlayerKeyContext(mode = PlayerUiMode.OVERLAY_OPEN, isLive = true),
            PlayerKeyContext(mode = PlayerUiMode.MODAL_BLOCKING, isLive = false),
        )

        for (ctx in contexts) {
            for (arrow in dpadArrows) {
                val action = PlayerKeyRouter.route(ctx, arrow)
                assertFalse(
                    "Arrow key $arrow in context $ctx must never toggle play/pause (got $action)",
                    action is PlayerKeyAction.TogglePlayPause || action is PlayerKeyAction.SetPlaying,
                )
            }
        }
    }

    @Test
    fun vodHudHidden_dpadUpAndDownWakeHudWithFocusWithoutPausing() {
        val hiddenVod = PlayerKeyContext(mode = PlayerUiMode.HUD_HIDDEN, isLive = false)

        assertEquals(
            PlayerKeyAction.WakeHud(HudFocusTarget.TIMELINE_SCRUBBER),
            PlayerKeyRouter.route(hiddenVod, PlayerKey.DPAD_UP),
        )
        assertEquals(
            PlayerKeyAction.WakeHud(HudFocusTarget.PLAY_PAUSE),
            PlayerKeyRouter.route(hiddenVod, PlayerKey.DPAD_DOWN),
        )
        assertEquals(
            PlayerKeyAction.WakeHud(HudFocusTarget.PLAY_PAUSE),
            PlayerKeyRouter.route(hiddenVod, PlayerKey.MENU),
        )
    }

    @Test
    fun vodHudHidden_dpadLeftAndRightEmitQuickSeekWithoutPausing() {
        val hiddenVod = PlayerKeyContext(mode = PlayerUiMode.HUD_HIDDEN, isLive = false)

        assertEquals(
            PlayerKeyAction.QuickSeek(
                deltaMs = -PlayerKeyRouter.QUICK_SEEK_STEP_MS,
                showMiniPreview = true,
                resetHudTimer = false,
            ),
            PlayerKeyRouter.route(hiddenVod, PlayerKey.DPAD_LEFT),
        )
        assertEquals(
            PlayerKeyAction.QuickSeek(
                deltaMs = PlayerKeyRouter.QUICK_SEEK_STEP_MS,
                showMiniPreview = true,
                resetHudTimer = false,
            ),
            PlayerKeyRouter.route(hiddenVod, PlayerKey.DPAD_RIGHT),
        )
        assertEquals(
            PlayerKeyAction.QuickSeek(
                deltaMs = -PlayerKeyRouter.QUICK_SEEK_STEP_MS,
                showMiniPreview = true,
                resetHudTimer = false,
            ),
            PlayerKeyRouter.route(hiddenVod, PlayerKey.MEDIA_REWIND),
        )
        assertEquals(
            PlayerKeyAction.QuickSeek(
                deltaMs = PlayerKeyRouter.QUICK_SEEK_STEP_MS,
                showMiniPreview = true,
                resetHudTimer = false,
            ),
            PlayerKeyRouter.route(hiddenVod, PlayerKey.MEDIA_FAST_FORWARD),
        )
    }

    @Test
    fun vodHudHidden_centerEnterMediaPlayPauseTogglePlaybackAndWakeHud() {
        val hiddenVod = PlayerKeyContext(mode = PlayerUiMode.HUD_HIDDEN, isLive = false)

        listOf(PlayerKey.DPAD_CENTER, PlayerKey.ENTER, PlayerKey.MEDIA_PLAY_PAUSE).forEach { key ->
            assertEquals(
                PlayerKeyAction.TogglePlayPause(wakeHud = true),
                PlayerKeyRouter.route(hiddenVod, key),
            )
        }
    }

    @Test
    fun hudVisible_backHidesHudFirst_secondBackInHiddenExitsPlayer() {
        val visibleVod = PlayerKeyContext(
            mode = PlayerUiMode.HUD_VISIBLE,
            isLive = false,
            focusedHudTarget = HudFocusTarget.PLAY_PAUSE,
        )
        val hiddenVod = PlayerKeyContext(mode = PlayerUiMode.HUD_HIDDEN, isLive = false)

        assertEquals(PlayerKeyAction.HideHud, PlayerKeyRouter.route(visibleVod, PlayerKey.BACK))
        assertEquals(PlayerKeyAction.ExitPlayer, PlayerKeyRouter.route(hiddenVod, PlayerKey.BACK))

        val visibleLive = PlayerKeyContext(
            mode = PlayerUiMode.HUD_VISIBLE,
            isLive = true,
            focusedHudTarget = HudFocusTarget.PLAY_PAUSE,
        )
        val hiddenLive = PlayerKeyContext(mode = PlayerUiMode.HUD_HIDDEN, isLive = true)

        assertEquals(PlayerKeyAction.HideHud, PlayerKeyRouter.route(visibleLive, PlayerKey.BACK))
        assertEquals(PlayerKeyAction.ExitPlayer, PlayerKeyRouter.route(hiddenLive, PlayerKey.BACK))
    }

    @Test
    fun vodHudVisible_timelineScrubberScrubsLeftRightAndMovesDownToActionRow() {
        val scrubberFocused = PlayerKeyContext(
            mode = PlayerUiMode.HUD_VISIBLE,
            isLive = false,
            focusedHudTarget = HudFocusTarget.TIMELINE_SCRUBBER,
        )

        assertEquals(
            PlayerKeyAction.QuickSeek(
                deltaMs = -PlayerKeyRouter.QUICK_SEEK_STEP_MS,
                showMiniPreview = false,
                resetHudTimer = true,
            ),
            PlayerKeyRouter.route(scrubberFocused, PlayerKey.DPAD_LEFT),
        )
        assertEquals(
            PlayerKeyAction.QuickSeek(
                deltaMs = PlayerKeyRouter.QUICK_SEEK_STEP_MS,
                showMiniPreview = false,
                resetHudTimer = true,
            ),
            PlayerKeyRouter.route(scrubberFocused, PlayerKey.DPAD_RIGHT),
        )
        assertEquals(
            PlayerKeyAction.FocusActionRow,
            PlayerKeyRouter.route(scrubberFocused, PlayerKey.DPAD_DOWN),
        )
        assertEquals(
            PlayerKeyAction.ConsumeNoOp(resetHudTimer = true),
            PlayerKeyRouter.route(scrubberFocused, PlayerKey.DPAD_UP),
        )
        assertEquals(
            PlayerKeyAction.ConsumeNoOp(resetHudTimer = true),
            PlayerKeyRouter.route(scrubberFocused, PlayerKey.DPAD_CENTER),
        )
    }

    @Test
    fun hudVisible_actionRowNavigatesAndResetsTimerAndMediaPlayPauseWorks() {
        val actionFocused = PlayerKeyContext(
            mode = PlayerUiMode.HUD_VISIBLE,
            isLive = false,
            focusedHudTarget = HudFocusTarget.ACTION_ROW,
        )

        (dpadArrows + listOf(PlayerKey.DPAD_CENTER, PlayerKey.ENTER)).forEach { key ->
            val action = PlayerKeyRouter.route(actionFocused, key)
            assertTrue(action is PlayerKeyAction.PassThrough && action.resetHudTimer)
        }
        assertEquals(
            PlayerKeyAction.TogglePlayPause(wakeHud = false),
            PlayerKeyRouter.route(actionFocused, PlayerKey.MEDIA_PLAY_PAUSE),
        )
    }

    @Test
    fun liveTvHudHidden_routesSurfDrawerLastChannelBounceAndMinimalOkHud() {
        val hiddenLive = PlayerKeyContext(mode = PlayerUiMode.HUD_HIDDEN, isLive = true)

        assertEquals(PlayerKeyAction.ZapChannel(-1), PlayerKeyRouter.route(hiddenLive, PlayerKey.DPAD_UP))
        assertEquals(PlayerKeyAction.ZapChannel(+1), PlayerKeyRouter.route(hiddenLive, PlayerKey.DPAD_DOWN))
        assertEquals(PlayerKeyAction.ZapChannel(+1), PlayerKeyRouter.route(hiddenLive, PlayerKey.CHANNEL_UP))
        assertEquals(PlayerKeyAction.ZapChannel(-1), PlayerKeyRouter.route(hiddenLive, PlayerKey.CHANNEL_DOWN))
        assertEquals(PlayerKeyAction.OpenChannelSwitcher, PlayerKeyRouter.route(hiddenLive, PlayerKey.DPAD_LEFT))
        assertEquals(PlayerKeyAction.OpenChannelSwitcher, PlayerKeyRouter.route(hiddenLive, PlayerKey.GUIDE))
        assertEquals(PlayerKeyAction.FlipPreviousChannel, PlayerKeyRouter.route(hiddenLive, PlayerKey.DPAD_RIGHT))
        assertEquals(PlayerKeyAction.FlipPreviousChannel, PlayerKeyRouter.route(hiddenLive, PlayerKey.LAST_CHANNEL))
        assertEquals(
            PlayerKeyAction.WakeHud(HudFocusTarget.PLAY_PAUSE),
            PlayerKeyRouter.route(hiddenLive, PlayerKey.DPAD_CENTER),
        )
        assertEquals(
            PlayerKeyAction.WakeHud(HudFocusTarget.PLAY_PAUSE),
            PlayerKeyRouter.route(hiddenLive, PlayerKey.ENTER),
        )
        assertEquals(
            PlayerKeyAction.TogglePlayPause(wakeHud = true),
            PlayerKeyRouter.route(hiddenLive, PlayerKey.MEDIA_PLAY_PAUSE),
        )

        // While a pending debounced surf banner is visible, OK tunes immediately and Back cancels it.
        val pendingSurf = PlayerKeyContext(
            mode = PlayerUiMode.HUD_HIDDEN,
            isLive = true,
            hasPendingLiveSurf = true,
        )
        assertEquals(PlayerKeyAction.CommitPendingSurf, PlayerKeyRouter.route(pendingSurf, PlayerKey.DPAD_CENTER))
        assertEquals(PlayerKeyAction.CommitPendingSurf, PlayerKeyRouter.route(pendingSurf, PlayerKey.ENTER))
        assertEquals(PlayerKeyAction.CancelPendingSurf, PlayerKeyRouter.route(pendingSurf, PlayerKey.BACK))
        assertEquals(
            PlayerKeyAction.CancelPendingSurf,
            PlayerBackDispatchGuard.resolveBackAction(
                showCinemaCurtain = true,
                mode = PlayerUiMode.HUD_HIDDEN,
                isLive = true,
                hasPendingLiveSurf = true,
            ),
        )
    }

    @Test
    fun overlayOpen_keepsDpadInsideOverlayAndBackClosesOverlay() {
        val overlayCtx = PlayerKeyContext(mode = PlayerUiMode.OVERLAY_OPEN, isLive = false)

        (dpadArrows + listOf(PlayerKey.DPAD_CENTER, PlayerKey.ENTER)).forEach { key ->
            assertEquals(PlayerKeyAction.PassThrough(resetHudTimer = false), PlayerKeyRouter.route(overlayCtx, key))
        }
        assertEquals(PlayerKeyAction.CloseOverlay, PlayerKeyRouter.route(overlayCtx, PlayerKey.BACK))
        assertEquals(
            PlayerKeyAction.ConsumeNoOp(resetHudTimer = false),
            PlayerKeyRouter.route(overlayCtx, PlayerKey.MEDIA_PLAY_PAUSE),
        )
    }

    @Test
    fun upNextCardVisible_allowsCardNavigationAndBackDismissesBeforeExiting() {
        val upNextCtx = PlayerKeyContext(
            mode = PlayerUiMode.HUD_HIDDEN,
            isLive = false,
            upNextCardVisible = true,
        )

        assertEquals(PlayerKeyAction.DismissUpNext, PlayerKeyRouter.route(upNextCtx, PlayerKey.BACK))
        assertEquals(PlayerKeyAction.PassThrough(resetHudTimer = false), PlayerKeyRouter.route(upNextCtx, PlayerKey.DPAD_LEFT))
        assertEquals(PlayerKeyAction.PassThrough(resetHudTimer = false), PlayerKeyRouter.route(upNextCtx, PlayerKey.DPAD_RIGHT))
        assertEquals(PlayerKeyAction.PassThrough(resetHudTimer = false), PlayerKeyRouter.route(upNextCtx, PlayerKey.DPAD_CENTER))
        assertEquals(
            PlayerKeyAction.WakeHud(HudFocusTarget.PLAY_PAUSE),
            PlayerKeyRouter.route(upNextCtx, PlayerKey.DPAD_DOWN),
        )
    }

    @Test
    fun skipIntroButtonVisible_arrowKeysNeverPauseAndBackDismissesBeforeExiting() {
        val skipCtx = PlayerKeyContext(
            mode = PlayerUiMode.HUD_HIDDEN,
            isLive = false,
            skipIntroButtonVisible = true,
        )

        for (arrow in dpadArrows) {
            val action = PlayerKeyRouter.route(skipCtx, arrow)
            assertFalse(
                "Arrow key $arrow with Skip Intro visible must never pause/toggle (got $action)",
                action is PlayerKeyAction.TogglePlayPause || action is PlayerKeyAction.SetPlaying,
            )
        }
        assertEquals(PlayerKeyAction.DismissSkipIntro, PlayerKeyRouter.route(skipCtx, PlayerKey.BACK))
        assertEquals(PlayerKeyAction.PassThrough(resetHudTimer = false), PlayerKeyRouter.route(skipCtx, PlayerKey.DPAD_CENTER))
        assertEquals(
            PlayerKeyAction.QuickSeek(-PlayerKeyRouter.QUICK_SEEK_STEP_MS, showMiniPreview = true, resetHudTimer = false),
            PlayerKeyRouter.route(skipCtx, PlayerKey.DPAD_LEFT),
        )
    }

    @Test
    fun liveSideChannelDrawerPipAndGuideKey_routeCleanlyWithoutPausing() {
        val drawerPipCtx = PlayerKeyContext(mode = PlayerUiMode.OVERLAY_OPEN, isLive = true)
        for (arrow in dpadArrows) {
            val action = PlayerKeyRouter.route(drawerPipCtx, arrow)
            assertEquals(PlayerKeyAction.PassThrough(resetHudTimer = false), action)
        }
        assertEquals(PlayerKeyAction.CloseOverlay, PlayerKeyRouter.route(drawerPipCtx, PlayerKey.BACK))

        val hiddenLive = PlayerKeyContext(mode = PlayerUiMode.HUD_HIDDEN, isLive = true)
        val hudLive = PlayerKeyContext(mode = PlayerUiMode.HUD_VISIBLE, isLive = true)
        assertEquals(PlayerKeyAction.OpenChannelSwitcher, PlayerKeyRouter.route(hiddenLive, PlayerKey.GUIDE))
        assertEquals(PlayerKeyAction.OpenChannelSwitcher, PlayerKeyRouter.route(hudLive, PlayerKey.GUIDE))
    }

    @Test
    fun playerBackDispatchGuard_deduplicatesSamePressAndAllowsDistinctBackActions() {
        val guard = PlayerBackDispatchGuard(dedupWindowMs = 160L)
        assertTrue(guard.shouldHandleSystemBack(100L))

        guard.markPreviewKeyBackHandled(200L)
        assertFalse(guard.shouldHandleSystemBack(200L))
        assertFalse(guard.shouldHandleSystemBack(359L))
        assertTrue(guard.shouldHandleSystemBack(360L))

        guard.reset()
        assertTrue(guard.shouldHandleSystemBack(210L))

        assertEquals(
            PlayerKeyAction.ExitPlayer,
            PlayerBackDispatchGuard.resolveBackAction(
                showCinemaCurtain = true,
                mode = PlayerUiMode.OVERLAY_OPEN,
                isLive = true,
            ),
        )
        assertEquals(
            PlayerKeyAction.CloseOverlay,
            PlayerBackDispatchGuard.resolveBackAction(
                showCinemaCurtain = false,
                mode = PlayerUiMode.OVERLAY_OPEN,
                isLive = true,
            ),
        )
        assertEquals(
            PlayerKeyAction.HideHud,
            PlayerBackDispatchGuard.resolveBackAction(
                showCinemaCurtain = false,
                mode = PlayerUiMode.HUD_VISIBLE,
                isLive = true,
            ),
        )
        assertEquals(
            PlayerKeyAction.ExitPlayer,
            PlayerBackDispatchGuard.resolveBackAction(
                showCinemaCurtain = false,
                mode = PlayerUiMode.HUD_HIDDEN,
                isLive = true,
            ),
        )
    }
}
