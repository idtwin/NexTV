package com.nextv.feature.livetv

import androidx.media3.common.util.UnstableApi
import com.nextv.player.LivePiPController
import com.nextv.player.LivePiPMode
import com.nextv.player.LivePiPState
import com.nextv.player.LivePlayerBackend
import com.nextv.player.PlaybackRequest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LiveTvGroupsRailFocusPolicyTest {

    private fun category(id: Long, name: String, count: Int = 10) = LiveTvCategoryItem(
        id = id,
        name = name,
        channelCount = count,
    )

    @Test
    fun isBackgroundFocusable_locksOutBackgroundWhileGroupsRailOrPlayerOverlayIsActive() {
        assertTrue(
            LiveTvGroupsRailFocusPolicy.isBackgroundFocusable(
                isGroupsRailOpen = false,
                isPlayerOverlayActive = false,
            ),
        )
        assertFalse(
            LiveTvGroupsRailFocusPolicy.isBackgroundFocusable(
                isGroupsRailOpen = true,
                isPlayerOverlayActive = false,
            ),
        )
        assertFalse(
            LiveTvGroupsRailFocusPolicy.isBackgroundFocusable(
                isGroupsRailOpen = false,
                isPlayerOverlayActive = true,
            ),
        )
        assertFalse(
            LiveTvGroupsRailFocusPolicy.isBackgroundFocusable(
                isGroupsRailOpen = true,
                isPlayerOverlayActive = true,
            ),
        )
    }

    @Test
    fun resolveTargetGroupIndex_targetsActiveGroup_orFallsBackDeterministically() {
        val categories = listOf(
            category(LiveTvUiState.ALL_CATEGORY_ID, "All Channels", 500),
            category(LiveTvUiState.FAVORITES_CATEGORY_ID, "Favorites", 12),
            category(LiveTvUiState.RECENT_CATEGORY_ID, "Recent", 5),
            category(101L, "News", 40),
            category(102L, "Sports", 80),
            category(140L, "Movies", 120),
        )

        assertEquals(0, LiveTvGroupsRailFocusPolicy.resolveTargetGroupIndex(categories, LiveTvUiState.ALL_CATEGORY_ID))
        assertEquals(1, LiveTvGroupsRailFocusPolicy.resolveTargetGroupIndex(categories, LiveTvUiState.FAVORITES_CATEGORY_ID))
        assertEquals(2, LiveTvGroupsRailFocusPolicy.resolveTargetGroupIndex(categories, LiveTvUiState.RECENT_CATEGORY_ID))
        assertEquals(5, LiveTvGroupsRailFocusPolicy.resolveTargetGroupIndex(categories, 140L))
        // Missing/removed group id falls back safely to index 0
        assertEquals(0, LiveTvGroupsRailFocusPolicy.resolveTargetGroupIndex(categories, 999L))
        // Empty category list signals Manage Groups... fallback
        assertEquals(-1, LiveTvGroupsRailFocusPolicy.resolveTargetGroupIndex(emptyList(), 101L))
    }

    @androidx.annotation.OptIn(UnstableApi::class)
    @Test
    fun backToPipPolicy_expandsPlayingChannel_respectsOverlays_andEnforcesCooldown() {
        var fakeNowMs = 10_000L
        val backend = object : LivePlayerBackend {
            var active = true
            override fun hasActivePlayer(): Boolean = active
            override fun releasePlayer() {
                active = false
            }
        }
        val controller = LivePiPController(backend = backend, clockMs = { fakeNowMs })
        val playingReq = PlaybackRequest.LiveChannel(
            channelId = 42L,
            streamUrl = "https://mock.example.invalid/42.m3u8",
            channelName = "Playing Channel",
        )

        // (d) Idle state -> fallthrough to NavigationRail
        assertEquals(
            LiveTvBackAction.Fallthrough,
            LiveTvBackToPipPolicy.resolveBackAction(
                pipState = controller.state.value,
                hasOpenOverlayOrDialog = false,
                nowMs = fakeNowMs,
            ),
        )

        // Minimize fullscreen -> EPG_PIP stamps enteredEpgPipAtMs = 10_000L
        controller.enterEpgPiP(playingReq)
        assertEquals(LivePiPMode.EPG_PIP, controller.state.value.mode)
        assertEquals(10_000L, controller.state.value.enteredEpgPipAtMs)

        // (c) Inside 350ms post-minimize cooldown -> suppressed (no bounce back!)
        assertEquals(
            LiveTvBackAction.SuppressBounce,
            LiveTvBackToPipPolicy.resolveBackAction(
                pipState = controller.state.value,
                hasOpenOverlayOrDialog = false,
                nowMs = 10_200L,
            ),
        )

        // (a) Outside 350ms cooldown + no overlays -> expands the playing Mini PiP channel ID (42L)
        val expanded = LiveTvBackToPipPolicy.resolveBackAction(
            pipState = controller.state.value,
            hasOpenOverlayOrDialog = false,
            nowMs = 10_350L,
        )
        assertTrue(expanded is LiveTvBackAction.ExpandPipToFullscreen)
        assertEquals(42L, (expanded as LiveTvBackAction.ExpandPipToFullscreen).request.channelId)

        // (b) Open overlay/dialog -> fallthrough so overlay closes instead of expanding
        assertEquals(
            LiveTvBackAction.Fallthrough,
            LiveTvBackToPipPolicy.resolveBackAction(
                pipState = controller.state.value,
                hasOpenOverlayOrDialog = true,
                nowMs = 11_000L,
            ),
        )

        // (d) Errored Mini PiP -> fallthrough
        val errored = LivePiPState(
            mode = LivePiPMode.EPG_PIP,
            activeRequest = playingReq,
            channelId = 42L,
            streamUrl = playingReq.streamUrl,
            errorMessage = "HTTP 404",
        )
        assertEquals(
            LiveTvBackAction.Fallthrough,
            LiveTvBackToPipPolicy.resolveBackAction(
                pipState = errored,
                hasOpenOverlayOrDialog = false,
                nowMs = 11_000L,
            ),
        )
    }
}
