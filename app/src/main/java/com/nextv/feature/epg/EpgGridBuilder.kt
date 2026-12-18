package com.nextv.feature.epg

import com.nextv.data.db.entity.EpgProgramEntity

data class EpgTimelineWindow(
    val windowStartMs: Long,
    val windowEndMs: Long,
    val nowMs: Long,
    val halfHourTicks: List<Long>,
    val nowOffsetDp: Float,
    val totalWidthDp: Float,
    val dpPerMinute: Float,
)

data class EpgProgramCell(
    val cellKey: String,
    val channelId: Long,
    val title: String,
    val description: String?,
    val startEpoch: Long,
    val endEpoch: Long,
    val visibleStartMs: Long,
    val visibleEndMs: Long,
    val startOffsetDp: Float,
    val widthDp: Float,
    val isPlaceholder: Boolean,
    val isLiveNow: Boolean,
    val isPast: Boolean,
    val isFuture: Boolean,
)

/**
 * Pure schedule-to-grid layout builder computing time-aligned EPG cells, half-hour ticks,
 * contiguous gap-fill placeholders, and D-pad anchor focus lookup.
 */
object EpgGridBuilder {
    const val HALF_HOUR_MS: Long = 30L * 60L * 1_000L
    const val LOOKBACK_MS: Long = HALF_HOUR_MS
    const val LOOKAHEAD_MS: Long = 6L * 60L * 60L * 1_000L
    const val GAP_CHUNK_MS: Long = 60L * 60L * 1_000L
    const val DEFAULT_DP_PER_MINUTE: Float = 5f
    const val NO_GUIDE_TITLE: String = "No guide data"

    fun floorToHalfHour(epochMs: Long): Long =
        Math.floorDiv(epochMs, HALF_HOUR_MS) * HALF_HOUR_MS

    fun buildTimelineWindow(
        nowMs: Long,
        lookbackMs: Long = LOOKBACK_MS,
        lookaheadMs: Long = LOOKAHEAD_MS,
        dpPerMinute: Float = DEFAULT_DP_PER_MINUTE,
    ): EpgTimelineWindow {
        val anchorHalfHour = floorToHalfHour(nowMs)
        val windowStartMs = anchorHalfHour - lookbackMs
        val windowEndMs = anchorHalfHour + lookaheadMs
        require(windowEndMs > windowStartMs) { "windowEndMs must exceed windowStartMs" }
        require(dpPerMinute > 0f) { "dpPerMinute must be > 0" }

        val ticks = ArrayList<Long>()
        var cursor = windowStartMs
        while (cursor < windowEndMs) {
            ticks.add(cursor)
            cursor += HALF_HOUR_MS
        }

        val totalWidthDp = minutesToDp(windowEndMs - windowStartMs, dpPerMinute)
        val nowOffsetDp = minutesToDp((nowMs - windowStartMs).coerceIn(0L, windowEndMs - windowStartMs), dpPerMinute)

        return EpgTimelineWindow(
            windowStartMs = windowStartMs,
            windowEndMs = windowEndMs,
            nowMs = nowMs,
            halfHourTicks = ticks,
            nowOffsetDp = nowOffsetDp,
            totalWidthDp = totalWidthDp,
            dpPerMinute = dpPerMinute,
        )
    }

    fun buildRowCells(
        channelId: Long,
        programs: List<EpgProgramEntity>,
        window: EpgTimelineWindow,
        dpPerMinute: Float = window.dpPerMinute,
    ): List<EpgProgramCell> {
        val validPrograms = programs
            .asSequence()
            .filter {
                it.endEpoch > it.startEpoch &&
                    it.endEpoch > window.windowStartMs &&
                    it.startEpoch < window.windowEndMs
            }
            .sortedWith(compareBy<EpgProgramEntity> { it.startEpoch }.thenBy { it.endEpoch })
            .toList()

        val cells = ArrayList<EpgProgramCell>()
        var cursor = window.windowStartMs

        for (program in validPrograms) {
            val visibleStart = maxOf(program.startEpoch, cursor)
            val visibleEnd = minOf(program.endEpoch, window.windowEndMs)
            if (visibleEnd <= visibleStart) continue

            if (visibleStart > cursor) {
                appendGapCells(
                    out = cells,
                    channelId = channelId,
                    windowStartMs = window.windowStartMs,
                    gapStart = cursor,
                    gapEnd = visibleStart,
                    nowMs = window.nowMs,
                    dpPerMinute = dpPerMinute,
                )
            }

            cells.add(
                createCell(
                    channelId = channelId,
                    windowStartMs = window.windowStartMs,
                    cellKey = "prog_${channelId}_${program.id}_${visibleStart}",
                    title = program.title.ifBlank { NO_GUIDE_TITLE },
                    description = program.description,
                    startEpoch = program.startEpoch,
                    endEpoch = program.endEpoch,
                    visibleStartMs = visibleStart,
                    visibleEndMs = visibleEnd,
                    nowMs = window.nowMs,
                    dpPerMinute = dpPerMinute,
                    isPlaceholder = false,
                ),
            )
            cursor = visibleEnd
        }

        if (cursor < window.windowEndMs) {
            appendGapCells(
                out = cells,
                channelId = channelId,
                windowStartMs = window.windowStartMs,
                gapStart = cursor,
                gapEnd = window.windowEndMs,
                nowMs = window.nowMs,
                dpPerMinute = dpPerMinute,
            )
        }

        return cells
    }

    fun findBestCellIndexForAnchor(
        cells: List<EpgProgramCell>,
        anchorEpochMs: Long,
    ): Int {
        if (cells.isEmpty()) return 0

        val exactIndex = cells.indexOfFirst { cell ->
            anchorEpochMs >= cell.visibleStartMs && anchorEpochMs < cell.visibleEndMs
        }
        if (exactIndex >= 0) return exactIndex

        var bestIndex = 0
        var bestDistance = Long.MAX_VALUE
        cells.forEachIndexed { index, cell ->
            val distance = when {
                anchorEpochMs < cell.visibleStartMs -> cell.visibleStartMs - anchorEpochMs
                anchorEpochMs >= cell.visibleEndMs -> anchorEpochMs - cell.visibleEndMs
                else -> 0L
            }
            if (distance < bestDistance) {
                bestDistance = distance
                bestIndex = index
            }
        }
        return bestIndex
    }

    private fun appendGapCells(
        out: MutableList<EpgProgramCell>,
        channelId: Long,
        windowStartMs: Long,
        gapStart: Long,
        gapEnd: Long,
        nowMs: Long,
        dpPerMinute: Float,
    ) {
        var cursor = gapStart
        while (cursor < gapEnd) {
            val chunkEnd = if (gapEnd - cursor <= GAP_CHUNK_MS) {
                gapEnd
            } else {
                val nextHalfHour = floorToHalfHour(cursor) + HALF_HOUR_MS
                val nextHour = (Math.floorDiv(cursor, GAP_CHUNK_MS) + 1L) * GAP_CHUNK_MS
                minOf(gapEnd, maxOf(nextHour, nextHalfHour))
            }
            out.add(
                createCell(
                    channelId = channelId,
                    windowStartMs = windowStartMs,
                    cellKey = "gap_${channelId}_$cursor",
                    title = NO_GUIDE_TITLE,
                    description = null,
                    startEpoch = cursor,
                    endEpoch = chunkEnd,
                    visibleStartMs = cursor,
                    visibleEndMs = chunkEnd,
                    nowMs = nowMs,
                    dpPerMinute = dpPerMinute,
                    isPlaceholder = true,
                ),
            )
            cursor = chunkEnd
        }
    }

    private fun createCell(
        channelId: Long,
        windowStartMs: Long,
        cellKey: String,
        title: String,
        description: String?,
        startEpoch: Long,
        endEpoch: Long,
        visibleStartMs: Long,
        visibleEndMs: Long,
        nowMs: Long,
        dpPerMinute: Float,
        isPlaceholder: Boolean,
    ): EpgProgramCell {
        val startOffsetDp = minutesToDp((visibleStartMs - windowStartMs).coerceAtLeast(0L), dpPerMinute)
        val widthDp = minutesToDp(visibleEndMs - visibleStartMs, dpPerMinute).coerceAtLeast(1f)
        val isLive = nowMs in startEpoch until endEpoch
        val isPast = endEpoch <= nowMs
        val isFuture = startEpoch > nowMs
        return EpgProgramCell(
            cellKey = cellKey,
            channelId = channelId,
            title = title,
            description = description,
            startEpoch = startEpoch,
            endEpoch = endEpoch,
            visibleStartMs = visibleStartMs,
            visibleEndMs = visibleEndMs,
            startOffsetDp = startOffsetDp,
            widthDp = widthDp,
            isPlaceholder = isPlaceholder,
            isLiveNow = isLive,
            isPast = isPast,
            isFuture = isFuture,
        )
    }

    private fun minutesToDp(durationMs: Long, dpPerMinute: Float): Float =
        (durationMs.toFloat() / 60_000f) * dpPerMinute
}
