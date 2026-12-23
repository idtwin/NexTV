package com.nextv.player

import com.nextv.core.crypto.AutoPlayNextMode
import com.nextv.data.metadata.SkipSegment
import com.nextv.data.metadata.SkipSegmentType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NextEpisodeCoordinatorTest {

    private val sampleHint = NextEpisodeHint(
        tmdbId = 101L,
        imdbId = "tt1234567",
        seasonNumber = 1,
        episodeNumber = 2,
        episodeTitle = "Second Contact",
        backdropUrl = "https://image.example.invalid/s01e02.jpg",
        streamTitle = "Signal • S01E02 • Second Contact",
    )

    @Test
    fun creditsMarker_triggersPreloadAndCardBefore45SecondFallback() {
        val coordinator = NextEpisodeCoordinator(countdownTotalSeconds = 10)
        coordinator.reset(sampleHint)
        val durationMs = 2_700_000L // 45m
        // Credits start at 42m (180s before end, well before 45s fallback)
        coordinator.updateSkipSegments(
            listOf(SkipSegment(SkipSegmentType.CREDITS, 2_520_000L, 2_700_000L)),
        )

        assertFalse(coordinator.shouldStartPreload(2_489_000L, durationMs, AutoPlayNextMode.AUTO_COUNTDOWN))
        assertTrue(coordinator.shouldStartPreload(2_490_000L, durationMs, AutoPlayNextMode.AUTO_COUNTDOWN))
        coordinator.markPreloadResolving()
        assertFalse(coordinator.shouldStartPreload(2_500_000L, durationMs, AutoPlayNextMode.AUTO_COUNTDOWN))

        val beforeCredits = coordinator.evaluatePosition(2_519_000L, durationMs, AutoPlayNextMode.AUTO_COUNTDOWN)
        assertFalse(beforeCredits.visible)

        val atCredits = coordinator.evaluatePosition(2_520_000L, durationMs, AutoPlayNextMode.AUTO_COUNTDOWN)
        assertTrue(atCredits.visible)
        assertEquals(10, atCredits.countdownSecondsRemaining)
    }

    @Test
    fun fallback45sAndStateEnded_triggerCardWhenNoCreditsMarker() {
        val coordinator = NextEpisodeCoordinator(countdownTotalSeconds = 10)
        coordinator.reset(sampleHint)
        val durationMs = 600_000L // 10m

        assertFalse(coordinator.shouldStartPreload(509_000L, durationMs, AutoPlayNextMode.AUTO_COUNTDOWN))
        assertTrue(coordinator.shouldStartPreload(510_000L, durationMs, AutoPlayNextMode.AUTO_COUNTDOWN))

        assertFalse(coordinator.evaluatePosition(554_000L, durationMs, AutoPlayNextMode.AUTO_COUNTDOWN).visible)
        assertTrue(coordinator.evaluatePosition(555_000L, durationMs, AutoPlayNextMode.AUTO_COUNTDOWN).visible)

        val endedCoordinator = NextEpisodeCoordinator()
        endedCoordinator.reset(sampleHint)
        val endedState = endedCoordinator.evaluatePosition(0L, 0L, AutoPlayNextMode.POPUP_ONLY, isPlaybackEnded = true)
        assertTrue(endedState.visible)
        assertNull(endedState.countdownSecondsRemaining)
    }

    @Test
    fun modeBehavior_autoCountdownVsPopupOnlyVsOff() {
        val durationMs = 300_000L
        val nearEnd = 280_000L

        // AUTO_COUNTDOWN ticks to 0 and fires
        val auto = NextEpisodeCoordinator(countdownTotalSeconds = 3)
        auto.reset(sampleHint)
        auto.evaluatePosition(nearEnd, durationMs, AutoPlayNextMode.AUTO_COUNTDOWN)
        assertFalse(auto.tickCountdownOneSecond(AutoPlayNextMode.AUTO_COUNTDOWN))
        assertEquals(2, auto.state.countdownSecondsRemaining)
        assertFalse(auto.tickCountdownOneSecond(AutoPlayNextMode.AUTO_COUNTDOWN))
        assertEquals(1, auto.state.countdownSecondsRemaining)
        assertTrue(auto.tickCountdownOneSecond(AutoPlayNextMode.AUTO_COUNTDOWN))
        assertTrue(auto.state.autoTriggerReady)

        // POPUP_ONLY shows card with no countdown and never auto-triggers
        val popup = NextEpisodeCoordinator(countdownTotalSeconds = 3)
        popup.reset(sampleHint)
        val popupState = popup.evaluatePosition(nearEnd, durationMs, AutoPlayNextMode.POPUP_ONLY)
        assertTrue(popupState.visible)
        assertNull(popupState.countdownSecondsRemaining)
        assertFalse(popup.tickCountdownOneSecond(AutoPlayNextMode.POPUP_ONLY))

        // OFF suppresses preload and popup
        val off = NextEpisodeCoordinator(countdownTotalSeconds = 3)
        off.reset(sampleHint)
        assertFalse(off.shouldStartPreload(nearEnd, durationMs, AutoPlayNextMode.OFF))
        assertFalse(off.evaluatePosition(nearEnd, durationMs, AutoPlayNextMode.OFF, isPlaybackEnded = true).visible)
    }

    @Test
    fun preloadManualSelectionOrFailure_cancelsCountdownAndDismissSuppressesCard() {
        val coordinator = NextEpisodeCoordinator(countdownTotalSeconds = 10)
        coordinator.reset(sampleHint)
        coordinator.evaluatePosition(570_000L, 600_000L, AutoPlayNextMode.AUTO_COUNTDOWN)
        assertEquals(10, coordinator.state.countdownSecondsRemaining)

        coordinator.markPreloadNeedsManual(
            options = emptyList(),
            externalSubtitles = emptyList(),
            message = "Token needed",
        )
        assertNull(coordinator.state.countdownSecondsRemaining)
        assertFalse(coordinator.tickCountdownOneSecond(AutoPlayNextMode.AUTO_COUNTDOWN))

        coordinator.markPreloadReady(streamUrl = "https://cdn.example.invalid/next.mp4")
        coordinator.evaluatePosition(575_000L, 600_000L, AutoPlayNextMode.AUTO_COUNTDOWN)
        assertEquals(10, coordinator.state.countdownSecondsRemaining)

        coordinator.dismiss()
        assertFalse(coordinator.state.visible)
        assertTrue(coordinator.state.dismissed)
        assertNull(coordinator.state.countdownSecondsRemaining)
        assertFalse(coordinator.evaluatePosition(590_000L, 600_000L, AutoPlayNextMode.AUTO_COUNTDOWN).visible)
    }
}
