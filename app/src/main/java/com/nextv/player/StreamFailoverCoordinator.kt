package com.nextv.player

import com.nextv.data.debrid.DebridCandidate

/**
 * Steps sequentially through queued VOD fallback candidates when playback hits a fatal source error.
 */
class StreamFailoverCoordinator(
    initialCandidates: List<DebridCandidate> = emptyList(),
) {
    private var candidates: List<DebridCandidate> = initialCandidates
    private var nextIndex: Int = 0
    private val _skippedReasons = mutableListOf<String>()

    val remainingCount: Int
        get() = (candidates.size - nextIndex).coerceAtLeast(0)

    val hasNext: Boolean
        get() = remainingCount > 0

    val triedCount: Int
        get() = nextIndex

    val skippedReasons: List<String>
        get() = _skippedReasons.toList()

    fun reset(newCandidates: List<DebridCandidate>) {
        candidates = newCandidates
        nextIndex = 0
        _skippedReasons.clear()
    }

    fun nextCandidate(previousFailureReason: String? = null): DebridCandidate? {
        previousFailureReason?.trim()?.takeIf { it.isNotEmpty() }?.let { reason ->
            _skippedReasons.add(reason)
        }
        if (nextIndex >= candidates.size) return null
        val candidate = candidates[nextIndex]
        nextIndex += 1
        return candidate
    }
}
