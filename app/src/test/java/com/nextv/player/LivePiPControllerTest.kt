package com.nextv.player

import androidx.media3.common.util.UnstableApi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(UnstableApi::class)
class LivePiPControllerTest {

    private class FakeLivePlayerBackend : LivePlayerBackend {
        var active: Boolean = false
        var releaseCount: Int = 0

        override fun hasActivePlayer(): Boolean = active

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
}
