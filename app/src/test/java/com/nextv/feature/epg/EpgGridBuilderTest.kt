package com.nextv.feature.epg

import com.nextv.data.db.entity.EpgProgramEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

class EpgGridBuilderTest {

    @Test
    fun buildTimelineWindow_alignsHalfHourTicksAndNowOffset() {
        val nowMs = Instant.parse("2026-12-18T10:15:00Z").toEpochMilli()
        val window = EpgGridBuilder.buildTimelineWindow(nowMs = nowMs)

        assertEquals(Instant.parse("2026-12-18T09:30:00Z").toEpochMilli(), window.windowStartMs)
        assertEquals(Instant.parse("2026-12-18T16:00:00Z").toEpochMilli(), window.windowEndMs)
        // 30m lookback + 6h lookahead = 6.5h -> 13 half-hour slots
        assertEquals(13, window.halfHourTicks.size)
        // 45 minutes elapsed from 09:30 to 10:15 * 5 dp/min = 225 dp
        assertEquals(225f, window.nowOffsetDp, 0.01f)
        // 390 minutes * 5 dp/min = 1950 dp
        assertEquals(1950f, window.totalWidthDp, 0.01f)
    }

    @Test
    fun buildRowCells_clipsEdgesFillsGapsAndMarksLiveAndFutureStates() {
        val nowMs = Instant.parse("2026-12-18T10:15:00Z").toEpochMilli()
        val window = EpgGridBuilder.buildTimelineWindow(
            nowMs = nowMs,
            lookbackMs = EpgGridBuilder.HALF_HOUR_MS,
            lookaheadMs = 2L * 60L * 60L * 1_000L, // up to 12:00
        )

        val programs = listOf(
            // Starts before window (09:00..10:00) -> clipped to 09:30..10:00 (30m)
            EpgProgramEntity(
                id = 1L,
                epgChannelId = "ch.one",
                title = "Morning Brief",
                description = "World news",
                startEpoch = Instant.parse("2026-12-18T09:00:00Z").toEpochMilli(),
                endEpoch = Instant.parse("2026-12-18T10:00:00Z").toEpochMilli(),
            ),
            // Live program 10:00..10:45 (45m)
            EpgProgramEntity(
                id = 2L,
                epgChannelId = "ch.one",
                title = "Live Match",
                description = "Kickoff",
                startEpoch = Instant.parse("2026-12-18T10:00:00Z").toEpochMilli(),
                endEpoch = Instant.parse("2026-12-18T10:45:00Z").toEpochMilli(),
            ),
            // Future program 11:30..12:30 -> leaves 45m gap [10:45..11:30), clipped at 12:00 (30m)
            EpgProgramEntity(
                id = 3L,
                epgChannelId = "ch.one",
                title = "Late Show",
                description = null,
                startEpoch = Instant.parse("2026-12-18T11:30:00Z").toEpochMilli(),
                endEpoch = Instant.parse("2026-12-18T12:30:00Z").toEpochMilli(),
            ),
        )

        val cells = EpgGridBuilder.buildRowCells(
            channelId = 7L,
            programs = programs,
            window = window,
        )

        assertEquals(window.totalWidthDp, cells.sumOf { it.widthDp.toDouble() }.toFloat(), 0.1f)
        assertTrue(cells.all { it.visibleEndMs > it.visibleStartMs })

        val morning = cells[0]
        assertEquals("Morning Brief", morning.title)
        assertFalse(morning.isPlaceholder)
        assertTrue(morning.isPast)
        assertEquals(150f, morning.widthDp, 0.01f)

        val live = cells[1]
        assertEquals("Live Match", live.title)
        assertTrue(live.isLiveNow)
        assertEquals(225f, live.widthDp, 0.01f)

        val gap = cells[2]
        assertTrue(gap.isPlaceholder)
        assertEquals(EpgGridBuilder.NO_GUIDE_TITLE, gap.title)
        assertEquals(225f, gap.widthDp, 0.01f)

        val lateShow = cells.last()
        assertEquals("Late Show", lateShow.title)
        assertTrue(lateShow.isFuture)
        assertEquals(150f, lateShow.widthDp, 0.01f)
    }

    @Test
    fun findBestCellIndexForAnchor_matchesOverlappingOrNearestSlotAcrossChannels() {
        val nowMs = Instant.parse("2026-12-18T10:15:00Z").toEpochMilli()
        val window = EpgGridBuilder.buildTimelineWindow(
            nowMs = nowMs,
            lookbackMs = EpgGridBuilder.HALF_HOUR_MS,
            lookaheadMs = 2L * 60L * 60L * 1_000L,
        )

        val rowTwoPrograms = listOf(
            EpgProgramEntity(
                id = 10L,
                epgChannelId = "ch.two",
                title = "Show A",
                startEpoch = Instant.parse("2026-12-18T09:30:00Z").toEpochMilli(),
                endEpoch = Instant.parse("2026-12-18T10:30:00Z").toEpochMilli(),
            ),
            EpgProgramEntity(
                id = 11L,
                epgChannelId = "ch.two",
                title = "Show B",
                startEpoch = Instant.parse("2026-12-18T10:30:00Z").toEpochMilli(),
                endEpoch = Instant.parse("2026-12-18T12:00:00Z").toEpochMilli(),
            ),
        )
        val rowTwoCells = EpgGridBuilder.buildRowCells(2L, rowTwoPrograms, window)

        val anchorInFirstHalfHour = Instant.parse("2026-12-18T10:10:00Z").toEpochMilli()
        val anchorInSecondProgram = Instant.parse("2026-12-18T11:05:00Z").toEpochMilli()

        assertEquals(0, EpgGridBuilder.findBestCellIndexForAnchor(rowTwoCells, anchorInFirstHalfHour))
        assertEquals(1, EpgGridBuilder.findBestCellIndexForAnchor(rowTwoCells, anchorInSecondProgram))
    }

    @Test
    fun buildRowCells_emptyProgramsProducesChunkedPlaceholderCellsWithoutCollapsing() {
        val nowMs = Instant.parse("2026-12-18T10:00:00Z").toEpochMilli()
        val window = EpgGridBuilder.buildTimelineWindow(nowMs = nowMs)

        val cells = EpgGridBuilder.buildRowCells(channelId = 99L, programs = emptyList(), window = window)

        assertTrue(cells.isNotEmpty())
        assertTrue(cells.all { it.isPlaceholder && it.title == EpgGridBuilder.NO_GUIDE_TITLE })
        assertEquals(window.totalWidthDp, cells.sumOf { it.widthDp.toDouble() }.toFloat(), 0.1f)
    }
}
