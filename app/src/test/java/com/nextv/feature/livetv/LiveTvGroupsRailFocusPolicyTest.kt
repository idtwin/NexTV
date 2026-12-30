package com.nextv.feature.livetv

import androidx.media3.common.util.UnstableApi
import com.nextv.feature.epg.EpgProgramCell
import com.nextv.player.LivePiPController
import com.nextv.player.LivePiPMode
import com.nextv.player.LivePiPState
import com.nextv.player.LivePlayerBackend
import com.nextv.player.PlaybackRequest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneOffset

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

    @Test
    fun timelineLayout_buildsTicks_positionsNonOverlappingCells_andScrollsCleanly() {
        val minuteMs = 60_000L
        // 11:05:00 UTC
        val nowMs = 1_700_046_300_000L
        val windowEndMs = nowMs + 120L * minuteMs

        val ticks = LiveTimelineLayout.buildRulerTicks(
            nowMs = nowMs,
            windowEndMs = windowEndMs,
            dpPerMinute = 4f,
            zoneId = ZoneOffset.UTC,
        )
        assertTrue(ticks.first().isNow)
        assertEquals("Now", ticks.first().label)
        assertEquals(0f, ticks.first().offsetDp, 0.01f)
        // First half-hour >= 11:05 + 12m (11:17) is 11:30
        assertEquals("11:30", ticks[1].label)
        assertEquals(100f, ticks[1].offsetDp, 0.1f)
        assertEquals("12:00", ticks[2].label)

        val cells = listOf(
            // Ended cell (filtered out)
            EpgProgramCell("past", 1L, "Past", null, nowMs - 60 * minuteMs, nowMs - 1 * minuteMs, nowMs - 60 * minuteMs, nowMs - 1 * minuteMs, 0f, 100f, false, false, true, false),
            // Short active cell (10m remaining -> clamped to MIN_TIMELINE_CELL_WIDTH_DP = 112f)
            EpgProgramCell("live", 1L, "Live", null, nowMs - 20 * minuteMs, nowMs + 10 * minuteMs, nowMs - 20 * minuteMs, nowMs + 10 * minuteMs, 0f, 120f, false, true, false, false),
            // Future 60m cell (60 * 4f = 240f)
            EpgProgramCell("next", 1L, "Next", null, nowMs + 10 * minuteMs, nowMs + 70 * minuteMs, nowMs + 10 * minuteMs, nowMs + 70 * minuteMs, 120f, 240f, false, false, false, true),
        )
        val positioned = LiveTimelineLayout.buildPositionedCells(cells, nowMs, dpPerMinute = 4f)
        assertEquals(2, positioned.size)
        assertEquals("live", positioned[0].cell.cellKey)
        assertEquals(0f, positioned[0].startOffsetDp, 0.01f)
        assertEquals(LiveTimelineLayout.MIN_TIMELINE_CELL_WIDTH_DP, positioned[0].widthDp, 0.01f)
        assertEquals("next", positioned[1].cell.cellKey)
        assertEquals(
            LiveTimelineLayout.MIN_TIMELINE_CELL_WIDTH_DP + LiveTimelineLayout.TIMELINE_CELL_GAP_DP,
            positioned[1].startOffsetDp,
            0.01f,
        )
        assertEquals(240f, positioned[1].widthDp, 0.01f)

        // Horizontal scroll helper keeps focused cell inside viewport
        val scrollRight = LiveTimelineLayout.computeNextScrollDp(
            currentScrollDp = 0f,
            cellStartDp = 300f,
            cellEndDp = 520f,
            viewportWidthDp = 400f,
            edgePaddingDp = 16f,
        )
        assertEquals(136f, scrollRight, 0.01f)
        val scrollLeft = LiveTimelineLayout.computeNextScrollDp(
            currentScrollDp = scrollRight,
            cellStartDp = 0f,
            cellEndDp = 112f,
            viewportWidthDp = 400f,
            edgePaddingDp = 16f,
        )
        assertEquals(0f, scrollLeft, 0.01f)
    }
}
