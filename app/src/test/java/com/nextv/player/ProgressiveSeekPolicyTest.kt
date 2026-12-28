package com.nextv.player

import com.nextv.player.ui.CurtainLoadStage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProgressiveSeekPolicyTest {

    @Test
    fun stepForHoldDurationMs_rampsProgressivelyAndCapsAtFiveMinutes() {
        assertEquals(10_000L, ProgressiveSeekPolicy.stepForHoldDurationMs(0L))
        assertEquals(10_000L, ProgressiveSeekPolicy.stepForHoldDurationMs(999L))
        assertEquals(15_000L, ProgressiveSeekPolicy.stepForHoldDurationMs(1_000L))
        assertEquals(15_000L, ProgressiveSeekPolicy.stepForHoldDurationMs(2_199L))
        assertEquals(30_000L, ProgressiveSeekPolicy.stepForHoldDurationMs(2_200L))
        assertEquals(60_000L, ProgressiveSeekPolicy.stepForHoldDurationMs(3_600L))
        assertEquals(120_000L, ProgressiveSeekPolicy.stepForHoldDurationMs(5_200L))
        assertEquals(300_000L, ProgressiveSeekPolicy.stepForHoldDurationMs(7_000L))
        assertEquals(300_000L, ProgressiveSeekPolicy.stepForHoldDurationMs(60_000L))
    }

    @Test
    fun clampSeekTargetMs_strictlyEnforcesTwoSecondEndMarginAndZeroFloor() {
        assertEquals(0L, ProgressiveSeekPolicy.clampSeekTargetMs(-15_000L, 120_000L))
        assertEquals(118_000L, ProgressiveSeekPolicy.clampSeekTargetMs(120_000L, 120_000L))
        assertEquals(118_000L, ProgressiveSeekPolicy.clampSeekTargetMs(119_500L, 120_000L))
        assertEquals(60_000L, ProgressiveSeekPolicy.clampSeekTargetMs(60_000L, 120_000L))
        assertEquals(1_500L, ProgressiveSeekPolicy.clampSeekTargetMs(5_000L, 1_500L))
        assertEquals(0L, ProgressiveSeekPolicy.clampSeekTargetMs(-500L, 0L))
        assertEquals(45_000L, ProgressiveSeekPolicy.clampSeekTargetMs(45_000L, 0L))
    }

    @Test
    fun formatSeekDelta_formatsSecondsMinutesAndHoursClearly() {
        assertEquals("+10s", ProgressiveSeekPolicy.formatSeekDelta(10_000L))
        assertEquals("-30s", ProgressiveSeekPolicy.formatSeekDelta(-30_000L))
        assertEquals("+1m", ProgressiveSeekPolicy.formatSeekDelta(60_000L))
        assertEquals("+1m 30s", ProgressiveSeekPolicy.formatSeekDelta(90_000L))
        assertEquals("-5m", ProgressiveSeekPolicy.formatSeekDelta(-300_000L))
        assertEquals("+1h 5m", ProgressiveSeekPolicy.formatSeekDelta(3_900_000L))
    }

    @Test
    fun formatMinimalSeekLabel_showsTargetTimestampWithOptionalChevronsOnly() {
        assertEquals("14:22 »", ProgressiveSeekPolicy.formatMinimalSeekLabel("14:22", 1))
        assertEquals("« 14:22", ProgressiveSeekPolicy.formatMinimalSeekLabel("14:22", -1))
        assertEquals("14:22", ProgressiveSeekPolicy.formatMinimalSeekLabel("14:22", 0))
    }

    @Test
    fun curtainLoadStage_usesTruthfulLabelsWithoutMisleadingPercentages() {
        CurtainLoadStage.entries.forEach { stage ->
            assertTrue("Stage $stage label must be non-blank", stage.label.isNotBlank())
            assertFalse(
                "Stage $stage label must not contain misleading percentage",
                stage.label.contains('%'),
            )
        }
        assertEquals("Finding streams…", CurtainLoadStage.FINDING_BEST_SOURCE.label)
        assertEquals("Resolving link…", CurtainLoadStage.CONNECTING_DEBRID.label)
        assertEquals("Connecting…", CurtainLoadStage.CONNECTING.label)
        assertEquals("Buffering video…", CurtainLoadStage.BUFFERING_VIDEO.label)
    }
}
