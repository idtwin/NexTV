package com.nextv.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VodProgressPolicyTest {

    @Test
    fun shouldPromptResume_respects30SecondMinAnd90PercentCompletionCap() {
        val policy = VodProgressPolicy()

        assertFalse(policy.shouldPromptResume(savedPositionMs = 29_999L, durationMs = 3_600_000L))
        assertTrue(policy.shouldPromptResume(savedPositionMs = 30_000L, durationMs = 3_600_000L))
        assertTrue(policy.shouldPromptResume(savedPositionMs = 89_999L, durationMs = 100_000L))
        assertFalse(policy.shouldPromptResume(savedPositionMs = 90_000L, durationMs = 100_000L))
        assertTrue(policy.shouldPromptResume(savedPositionMs = 60_000L, durationMs = 0L))
    }

    @Test
    fun evaluateSave_throttlesTo10Seconds_forcesOnExit_andMarksCompletedAt90Percent() {
        val policy = VodProgressPolicy()

        assertEquals(
            VodProgressPolicy.VodProgressDecision.NoOp,
            policy.evaluateSave(positionMs = 0L, durationMs = 1_000_000L, nowMs = 10_000L),
        )

        assertEquals(
            VodProgressPolicy.VodProgressDecision.Save(positionMs = 15_000L, durationMs = 1_000_000L),
            policy.evaluateSave(positionMs = 15_000L, durationMs = 1_000_000L, nowMs = 10_000L),
        )

        // Within 10s interval -> NoOp unless force = true
        assertEquals(
            VodProgressPolicy.VodProgressDecision.NoOp,
            policy.evaluateSave(positionMs = 20_000L, durationMs = 1_000_000L, nowMs = 19_999L, force = false),
        )
        assertEquals(
            VodProgressPolicy.VodProgressDecision.Save(positionMs = 20_000L, durationMs = 1_000_000L),
            policy.evaluateSave(positionMs = 20_000L, durationMs = 1_000_000L, nowMs = 19_999L, force = true),
        )

        // Next regular tick after 10s passes -> Save
        assertEquals(
            VodProgressPolicy.VodProgressDecision.Save(positionMs = 31_000L, durationMs = 1_000_000L),
            policy.evaluateSave(positionMs = 31_000L, durationMs = 1_000_000L, nowMs = 30_000L),
        )

        // 90%+ completion -> MarkCompleted even within throttle window
        assertEquals(
            VodProgressPolicy.VodProgressDecision.MarkCompleted,
            policy.evaluateSave(positionMs = 900_000L, durationMs = 1_000_000L, nowMs = 31_000L),
        )
    }
}
