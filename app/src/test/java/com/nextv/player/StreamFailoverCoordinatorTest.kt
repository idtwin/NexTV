package com.nextv.player

import com.nextv.data.debrid.DebridCandidate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StreamFailoverCoordinatorTest {

    @Test
    fun nextCandidate_advancesThroughCandidatesAndStopsWhenExhausted() {
        val cand1 = DebridCandidate(label = "Mirror 1", directUrl = "https://cdn1.example.invalid/video.mkv")
        val cand2 = DebridCandidate(label = "Mirror 2", infoHash = "abcdef1234567890abcdef1234567890abcdef12")
        val coordinator = StreamFailoverCoordinator(listOf(cand1, cand2))

        assertTrue(coordinator.hasNext)
        assertEquals(2, coordinator.remainingCount)

        assertEquals(cand1, coordinator.nextCandidate(previousFailureReason = "Primary read timeout"))
        assertEquals(1, coordinator.remainingCount)
        assertEquals(listOf("Primary read timeout"), coordinator.skippedReasons)

        assertEquals(cand2, coordinator.nextCandidate(previousFailureReason = "Mirror 1 HTTP 503"))
        assertFalse(coordinator.hasNext)
        assertEquals(0, coordinator.remainingCount)

        assertNull(coordinator.nextCandidate(previousFailureReason = "Mirror 2 uncached"))
        assertEquals(
            listOf("Primary read timeout", "Mirror 1 HTTP 503", "Mirror 2 uncached"),
            coordinator.skippedReasons,
        )
    }

    @Test
    fun reset_replacesQueueAndClearsTracking() {
        val coordinator = StreamFailoverCoordinator(listOf(DebridCandidate(label = "Old")))
        coordinator.nextCandidate("Failed")

        val fresh = DebridCandidate(label = "Fresh")
        coordinator.reset(listOf(fresh))

        assertEquals(1, coordinator.remainingCount)
        assertEquals(0, coordinator.triedCount)
        assertTrue(coordinator.skippedReasons.isEmpty())
        assertEquals(fresh, coordinator.nextCandidate())
    }
}
