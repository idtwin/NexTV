package com.nextv.player

import androidx.media3.common.util.UnstableApi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@androidx.annotation.OptIn(UnstableApi::class)
class LivePiPControllerTest {

    private class FakeLivePlayerBackend : LivePlayerBackend {
        var active: Boolean = false
        var healthyForReuse: Boolean = true
        var releaseCount: Int = 0
        var prepareCount: Int = 0

        override fun hasActivePlayer(): Boolean = active

        override fun isActivePlayerHealthyForReuse(): Boolean = active && healthyForReuse

        override fun releasePlayer() {
            releaseCount += 1
            active = false
        }
    }

    private fun channelRequest(id: Long, name: String, url: String) = PlaybackRequest.LiveChannel(
        channelId = id,
        streamUrl = url,
        channelName = name,
    )

    @Test
    fun fullscreenToEpgPipToFullscreen_preservesActiveChannelWithoutReleasing() {
        val backend = FakeLivePlayerBackend().apply { active = true }
        val controller = LivePiPController(backend)
        val ch1 = channelRequest(1L, "News HD", "https://live.example.invalid/1.m3u8")

        controller.enterFullscreen(ch1)
        assertEquals(LivePiPMode.FULLSCREEN, controller.state.value.mode)
        assertTrue(controller.canReuseActiveStream(ch1))

        controller.enterEpgPiP(ch1)
        assertEquals(LivePiPMode.EPG_PIP, controller.state.value.mode)
        assertTrue(controller.state.value.isEpgPipActive)
        assertTrue(controller.canReuseActiveStream(ch1))
        assertEquals(0, backend.releaseCount)

        controller.enterFullscreen(ch1)
        assertEquals(LivePiPMode.FULLSCREEN, controller.state.value.mode)
        assertEquals(1L, controller.state.value.channelId)
        assertEquals(0, backend.releaseCount)
    }

    @Test
    fun swapChannelInPip_updatesActiveChannelWithoutReleasingAndRejectsOldReuse() {
        val backend = FakeLivePlayerBackend().apply { active = true }
        val controller = LivePiPController(backend)
        val ch1 = channelRequest(1L, "News HD", "https://live.example.invalid/1.m3u8")
        val ch2 = channelRequest(2L, "Sports 4K", "https://live.example.invalid/2.m3u8")

        controller.enterEpgPiP(ch1)
        controller.swapChannelInPiP(ch2)

        assertEquals(LivePiPMode.EPG_PIP, controller.state.value.mode)
        assertEquals(2L, controller.state.value.channelId)
        assertEquals("Sports 4K", controller.state.value.channelName)
        assertFalse(controller.canReuseActiveStream(ch1))
        assertTrue(controller.canReuseActiveStream(ch2))
        assertEquals(0, backend.releaseCount)
    }

    @Test
    fun startingVodOrStoppingPip_releasesPlayerCleanly() {
        val backend = FakeLivePlayerBackend().apply { active = true }
        val controller = LivePiPController(backend)
        val ch1 = channelRequest(1L, "News HD", "https://live.example.invalid/1.m3u8")

        controller.enterEpgPiP(ch1)
        controller.onVodPlaybackStarting()
        assertEquals(1, backend.releaseCount)
        assertEquals(LivePiPMode.NONE, controller.state.value.mode)
        assertFalse(controller.state.value.isActive)

        backend.active = true
        controller.enterEpgPiP(ch1)
        controller.stopAndRelease()
        assertEquals(2, backend.releaseCount)
        assertEquals(LivePiPMode.NONE, controller.state.value.mode)
        assertFalse(controller.canReuseActiveStream(ch1))
    }

    @Test
    fun enterFullscreenWithDifferentChannel_replacesActiveChannelAndRejectsOldReuse() {
        val backend = FakeLivePlayerBackend().apply { active = true }
        val controller = LivePiPController(backend)
        val ch1 = channelRequest(1L, "News HD", "https://live.example.invalid/1.m3u8")
        val ch2 = channelRequest(2L, "Movies 4K", "https://live.example.invalid/2.m3u8")

        controller.enterEpgPiP(ch1)
        assertTrue(controller.canReuseActiveStream(ch1))

        controller.enterFullscreen(ch2)
        assertEquals(LivePiPMode.FULLSCREEN, controller.state.value.mode)
        assertEquals(2L, controller.state.value.channelId)
        assertEquals("Movies 4K", controller.state.value.channelName)
        assertFalse(controller.canReuseActiveStream(ch1))
        assertTrue(controller.canReuseActiveStream(ch2))
        assertEquals(0, backend.releaseCount)
    }

    @Test
    fun prepareFullscreenExpansion_detachesPipPlayerCleanlyAndSupportsReuseOrReplacement() {
        val backend = FakeLivePlayerBackend().apply { active = true }
        val controller = LivePiPController(backend)
        val ch1 = channelRequest(1L, "News HD", "https://live.example.invalid/1.m3u8")
        val ch2 = channelRequest(2L, "Movies 4K", "https://live.example.invalid/2.m3u8")

        // Same-channel expansion from Mini PiP keeps reuse active, clears Mini PiP activePlayer,
        // and supports clean BACK return to Mini PiP without releasing ExoPlayer.
        controller.enterEpgPiP(ch1)
        val preparedSame = controller.prepareFullscreenExpansion(ch1)
        assertEquals(ch1.channelId, preparedSame.channelId)
        assertEquals(LivePiPMode.FULLSCREEN, controller.state.value.mode)
        assertFalse(controller.state.value.isEpgPipActive)
        assertEquals(null, controller.activePlayer.value)
        assertTrue(controller.canReuseActiveStream(preparedSame))

        controller.enterFullscreen(preparedSame)
        assertEquals(null, controller.activePlayer.value)
        assertEquals(LivePiPMode.FULLSCREEN, controller.state.value.mode)

        // Pressing BACK returns cleanly to Mini PiP.
        controller.enterEpgPiP(preparedSame)
        assertTrue(controller.state.value.isEpgPipActive)
        assertEquals(0, backend.releaseCount)

        // Different-channel expansion hides Mini PiP immediately and refuses stale reuse.
        val preparedOther = controller.prepareFullscreenExpansion(ch2)
        assertEquals(LivePiPMode.FULLSCREEN, controller.state.value.mode)
        assertFalse(controller.state.value.isEpgPipActive)
        assertEquals(null, controller.activePlayer.value)
        assertFalse(controller.canReuseActiveStream(preparedOther))
    }

    @Test
    fun repeatedMiniPipExpandAndBackCycles_remainDeterministicWithoutReleasing() {
        val backend = FakeLivePlayerBackend().apply { active = true }
        val controller = LivePiPController(backend)
        val guard = PlayerBackDispatchGuard()
        val ch1 = channelRequest(1L, "News HD", "https://live.example.invalid/1.m3u8")

        controller.enterEpgPiP(ch1)
        var nowMs = 1_000L
        repeat(4) { cycle ->
            val prepared = controller.prepareFullscreenExpansion(ch1)
            assertEquals("cycle $cycle mode", LivePiPMode.FULLSCREEN, controller.state.value.mode)
            assertFalse("cycle $cycle pip hidden", controller.state.value.isEpgPipActive)
            assertTrue("cycle $cycle reusable", controller.canReuseActiveStream(prepared))
            controller.enterFullscreen(prepared)

            // Back pressed directly on KeyEvent preview: handled immediately, duplicate system back suppressed.
            val backAction = PlayerBackDispatchGuard.resolveBackAction(
                showCinemaCurtain = false,
                mode = PlayerUiMode.HUD_HIDDEN,
                isLive = true,
            )
            assertEquals(PlayerKeyAction.ExitPlayer, backAction)
            guard.markPreviewKeyBackHandled(nowMs)
            assertFalse(guard.shouldHandleSystemBack(nowMs + 40L))

            controller.enterEpgPiP(prepared)
            assertTrue("cycle $cycle back to pip", controller.state.value.isEpgPipActive)
            assertEquals(0, backend.releaseCount)

            // Next cycle's system back (after dedup window) fires cleanly.
            nowMs += PlayerBackDispatchGuard.DEFAULT_DEDUP_WINDOW_MS + 100L
            assertTrue(guard.shouldHandleSystemBack(nowMs))
        }
    }

    @Test
    fun shouldRetainLivePiPForRoute_keepsOnlyTopLevelLiveTv() {
        assertTrue(com.nextv.ui.components.shouldRetainLivePiPForRoute(isDetailRoute = false, activeRoute = com.nextv.ui.navigation.NexTVRoute.LiveTv))
        assertFalse(com.nextv.ui.components.shouldRetainLivePiPForRoute(isDetailRoute = true, activeRoute = com.nextv.ui.navigation.NexTVRoute.LiveTv))
        assertFalse(com.nextv.ui.components.shouldRetainLivePiPForRoute(isDetailRoute = false, activeRoute = com.nextv.ui.navigation.NexTVRoute.Home))
        assertFalse(com.nextv.ui.components.shouldRetainLivePiPForRoute(isDetailRoute = false, activeRoute = com.nextv.ui.navigation.NexTVRoute.VodMovies))
        assertFalse(com.nextv.ui.components.shouldRetainLivePiPForRoute(isDetailRoute = false, activeRoute = com.nextv.ui.navigation.NexTVRoute.VodSeries))
        assertFalse(com.nextv.ui.components.shouldRetainLivePiPForRoute(isDetailRoute = false, activeRoute = com.nextv.ui.navigation.NexTVRoute.SearchTorrents))
        assertFalse(com.nextv.ui.components.shouldRetainLivePiPForRoute(isDetailRoute = false, activeRoute = com.nextv.ui.navigation.NexTVRoute.Favorites))
        assertFalse(com.nextv.ui.components.shouldRetainLivePiPForRoute(isDetailRoute = false, activeRoute = com.nextv.ui.navigation.NexTVRoute.Settings))
    }

    @Test
    fun enterEpgPiP_seedsDecodedStreamBadge_andResetsOnChannelSwapOrRelease() {
        val backend = FakeLivePlayerBackend().apply { active = true }
        val controller = LivePiPController(backend)
        val ch1 = channelRequest(1L, "News HD", "https://live.example.invalid/1.m3u8")
        val ch2 = channelRequest(2L, "Sports 4K", "https://live.example.invalid/2.m3u8")

        controller.enterEpgPiP(ch1, decodedStreamBadge = "1080p · 60fps")
        assertEquals("1080p · 60fps", controller.state.value.decodedStreamBadge)

        // Same-channel update preserves decoded telemetry
        controller.updateActiveLiveChannel(ch1, isBuffering = false, isPlaying = true)
        assertEquals("1080p · 60fps", controller.state.value.decodedStreamBadge)

        // Swapping to a different channel clears stale telemetry
        controller.swapChannelInPiP(ch2)
        assertEquals(null, controller.state.value.decodedStreamBadge)

        controller.enterEpgPiP(ch2, decodedStreamBadge = "4K · 60fps · 5.1")
        assertEquals("4K · 60fps · 5.1", controller.state.value.decodedStreamBadge)
        controller.stopAndRelease()
        assertEquals(null, controller.state.value.decodedStreamBadge)
    }

    @Test
    fun startOrSwapPiP_whileFullscreen_isStrictNoOp_andOkWakesHudWithoutMinimizing() {
        val backend = FakeLivePlayerBackend().apply { active = true }
        val controller = LivePiPController(backend)
        val ch1 = channelRequest(1L, "News HD", "https://live.example.invalid/1.m3u8")
        val ch2 = channelRequest(2L, "Sports 4K", "https://live.example.invalid/2.m3u8")

        controller.enterFullscreen(ch1)
        assertEquals(LivePiPMode.FULLSCREEN, controller.state.value.mode)
        assertEquals(null, controller.activePlayer.value)

        // Pressing OK in fullscreen must only wake the HUD, never trigger minimize/ExitPlayer.
        val okAction = PlayerKeyRouter.route(
            context = PlayerKeyContext(mode = PlayerUiMode.HUD_HIDDEN, isLive = true),
            key = PlayerKey.DPAD_CENTER,
        )
        assertEquals(PlayerKeyAction.WakeHud(HudFocusTarget.PLAY_PAUSE), okAction)

        // Even if a stale background callback invokes startOrSwapPiP while fullscreen is active,
        // LivePiPController refuses to shrink into EPG_PIP or expose activePlayer.
        controller.startOrSwapPiP(ch1)
        controller.startOrSwapPiP(ch2)
        assertEquals(LivePiPMode.FULLSCREEN, controller.state.value.mode)
        assertFalse(controller.state.value.isEpgPipActive)
        assertEquals(1L, controller.state.value.channelId)
        assertEquals(null, controller.activePlayer.value)
        assertEquals(0, backend.releaseCount)
    }

    @Test
    fun zeroReloadHandoff_preservesHealthyStream_blocksReleaseInFullscreen_andRejectsErroredPip() {
        val backend = FakeLivePlayerBackend().apply {
            active = true
            healthyForReuse = true
        }
        val controller = LivePiPController(backend)
        val ch1 = channelRequest(1L, "News HD", "https://live.example.invalid/1.m3u8")

        controller.enterEpgPiP(ch1, decodedStreamBadge = "1080p · 60fps")
        val prepared = controller.prepareFullscreenExpansion(ch1)

        // Same healthy stream stays reusable (zero prepare()/setMediaItem() needed) and keeps badge.
        assertTrue(controller.canReuseActiveStream(prepared))
        assertEquals("1080p · 60fps", controller.state.value.decodedStreamBadge)
        assertEquals(0, backend.prepareCount)

        // Underlying retained Live TV ON_STOP calling stopAndReleaseIfEpgPip() during FULLSCREEN is a no-op!
        controller.stopAndReleaseIfEpgPip()
        assertEquals(0, backend.releaseCount)
        assertEquals(LivePiPMode.FULLSCREEN, controller.state.value.mode)
        assertTrue(controller.canReuseActiveStream(prepared))

        controller.enterFullscreen(prepared)
        assertEquals("1080p · 60fps", controller.state.value.decodedStreamBadge)
        assertEquals(0, backend.prepareCount)

        // If PiP player becomes idle/errored, prepareFullscreenExpansion refuses reuse so player prepares fresh.
        controller.enterEpgPiP(ch1)
        backend.healthyForReuse = false
        val preparedUnhealthy = controller.prepareFullscreenExpansion(ch1)
        assertFalse(controller.canReuseActiveStream(preparedUnhealthy))
        assertEquals(null, controller.state.value.decodedStreamBadge)
    }
}
