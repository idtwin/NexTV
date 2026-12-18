package com.nextv.player

/**
 * Controls VOD resume-prompt thresholds, 10-second throttled persistence, and completion cleanup.
 */
class VodProgressPolicy(
    private val minResumeThresholdMs: Long = MIN_RESUME_THRESHOLD_MS,
    private val completionFraction: Double = COMPLETION_FRACTION,
    private val saveIntervalMs: Long = SAVE_INTERVAL_MS,
) {
    sealed interface VodProgressDecision {
        data object NoOp : VodProgressDecision
        data class Save(val positionMs: Long, val durationMs: Long) : VodProgressDecision
        data object MarkCompleted : VodProgressDecision
    }

    private var lastSavedAtMs: Long = Long.MIN_VALUE

    fun shouldPromptResume(
        savedPositionMs: Long,
        durationMs: Long,
    ): Boolean {
        if (savedPositionMs < minResumeThresholdMs) return false
        if (durationMs <= 0L) return true
        return (savedPositionMs.toDouble() / durationMs.toDouble()) < completionFraction
    }

    fun isCompleted(
        positionMs: Long,
        durationMs: Long,
    ): Boolean {
        if (durationMs <= 0L || positionMs <= 0L) return false
        return (positionMs.toDouble() / durationMs.toDouble()) >= completionFraction
    }

    fun evaluateSave(
        positionMs: Long,
        durationMs: Long,
        nowMs: Long,
        force: Boolean = false,
    ): VodProgressDecision {
        if (positionMs <= 0L) return VodProgressDecision.NoOp
        if (isCompleted(positionMs = positionMs, durationMs = durationMs)) {
            lastSavedAtMs = nowMs
            return VodProgressDecision.MarkCompleted
        }
        val elapsedSinceSave = if (lastSavedAtMs == Long.MIN_VALUE) {
            saveIntervalMs
        } else {
            nowMs - lastSavedAtMs
        }
        if (!force && elapsedSinceSave < saveIntervalMs) {
            return VodProgressDecision.NoOp
        }
        lastSavedAtMs = nowMs
        return VodProgressDecision.Save(
            positionMs = positionMs,
            durationMs = durationMs.coerceAtLeast(0L),
        )
    }

    fun reset() {
        lastSavedAtMs = Long.MIN_VALUE
    }

    companion object {
        const val MIN_RESUME_THRESHOLD_MS = 30_000L
        const val COMPLETION_FRACTION = 0.95
        const val SAVE_INTERVAL_MS = 10_000L
    }
}
