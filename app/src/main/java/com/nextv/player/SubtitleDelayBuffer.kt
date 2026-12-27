package com.nextv.player

import androidx.media3.common.text.Cue
import java.util.Locale

data class TimedCueSnapshot(
    val mediaPositionMs: Long,
    val cues: List<Cue>,
)

/**
 * Pure, reflection-free cue presentation buffer powering live Subtitle Delay (`-10.0s`..`+10.0s`).
 *
 * Positive delays hold emitted cues until `currentPositionMs - delayMs` reaches each cue's
 * recorded media timestamp. Negative delays (lead) work in tandem with [OffsetTextRenderer],
 * which advances Media3's `TextRenderer` render clock so upcoming cues arrive early.
 */
class SubtitleDelayBuffer(
    private val retentionWindowMs: Long = RETENTION_WINDOW_MS,
) {
    private val snapshots = ArrayDeque<TimedCueSnapshot>()

    @Synchronized
    fun record(mediaPositionMs: Long, cues: List<Cue>) {
        val safePos = mediaPositionMs.coerceAtLeast(0L)
        while (snapshots.isNotEmpty() && snapshots.last().mediaPositionMs > safePos) {
            snapshots.removeLast()
        }
        if (snapshots.isNotEmpty() && snapshots.last().mediaPositionMs == safePos) {
            snapshots.removeLast()
        }
        snapshots.addLast(TimedCueSnapshot(mediaPositionMs = safePos, cues = cues))

        val pruneBefore = safePos - retentionWindowMs
        while (snapshots.size > 1 && snapshots[1].mediaPositionMs <= pruneBefore) {
            snapshots.removeFirst()
        }
    }

    @Synchronized
    fun resolveCues(currentPositionMs: Long, delayMs: Long): List<Cue> {
        if (snapshots.isEmpty()) return emptyList()
        val targetMediaTimeMs = (currentPositionMs - delayMs).coerceAtLeast(0L)
        var best: TimedCueSnapshot? = null
        for (snapshot in snapshots) {
            if (snapshot.mediaPositionMs <= targetMediaTimeMs) {
                best = snapshot
            } else {
                break
            }
        }
        return best?.cues.orEmpty()
    }

    @Synchronized
    fun hasEntries(): Boolean = snapshots.isNotEmpty()

    @Synchronized
    fun clear() {
        snapshots.clear()
    }

    companion object {
        const val MIN_DELAY_MS = -10_000L
        const val MAX_DELAY_MS = 10_000L
        const val STEP_MS = 250L
        const val LARGE_STEP_MS = 500L
        const val RETENTION_WINDOW_MS = 30_000L

        fun clampDelayMs(rawMs: Long): Long = rawMs.coerceIn(MIN_DELAY_MS, MAX_DELAY_MS)

        fun formatDelayLabel(delayMs: Long): String {
            val clamped = clampDelayMs(delayMs)
            if (clamped == 0L) return "0.0s"
            val seconds = clamped / 1_000.0
            val formatted = "%.2f".format(Locale.US, seconds)
            return if (clamped > 0L) "+${formatted}s" else "${formatted}s"
        }
    }
}
