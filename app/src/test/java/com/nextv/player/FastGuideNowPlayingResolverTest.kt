package com.nextv.player

import com.nextv.data.db.entity.ChannelEntity
import com.nextv.data.db.entity.EpgProgramEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FastGuideNowPlayingResolverTest {

    private fun channel(id: Long, name: String, epgId: String?, customEpgId: String? = null) = ChannelEntity(
        id = id,
        sourceId = 1L,
        externalId = "ext-$id",
        name = name,
        streamUrl = "https://live.example.invalid/$id.m3u8",
        epgChannelId = epgId,
        customEpgChannelId = customEpgId,
    )

    @Test
    fun resolve_returnsActiveProgramWithProgressAndOmitsUnmatchedChannels() {
        val nowMs = 1_700_000_000_000L
        val halfHourMs = 30L * 60L * 1_000L
        val channels = listOf(
            channel(1L, "News HD", epgId = "news.us"),
            channel(2L, "No Guide", epgId = null),
            channel(3L, "Future Only", epgId = "future.us"),
            channel(4L, "Custom Mapped", epgId = "wrong.id", customEpgId = "movies.us"),
        )
        val programs = mapOf(
            "news.us" to listOf(
                EpgProgramEntity(
                    epgChannelId = "news.us",
                    title = "Evening Report",
                    startEpoch = nowMs - halfHourMs,
                    endEpoch = nowMs + halfHourMs,
                ),
            ),
            "future.us" to listOf(
                EpgProgramEntity(
                    epgChannelId = "future.us",
                    title = "Later Tonight",
                    startEpoch = nowMs + halfHourMs,
                    endEpoch = nowMs + (2 * halfHourMs),
                ),
            ),
            "movies.us" to listOf(
                EpgProgramEntity(
                    epgChannelId = "movies.us",
                    title = "   ",
                    startEpoch = nowMs - halfHourMs,
                    endEpoch = nowMs + halfHourMs,
                ),
                EpgProgramEntity(
                    epgChannelId = "movies.us",
                    title = "Midnight Classic",
                    startEpoch = nowMs - (15L * 60L * 1_000L),
                    endEpoch = nowMs + (45L * 60L * 1_000L),
                ),
            ),
        )

        val resolved = FastGuideNowPlayingResolver.resolve(channels, programs, nowMs)
        assertEquals(setOf(1L, 4L), resolved.keys)

        val news = resolved[1L]
        assertNotNull(news)
        assertEquals("Evening Report", news?.programTitle)
        assertEquals(0.5f, news?.progressFraction ?: 0f, 0.01f)
        assertFalse(news?.timeRange.isNullOrBlank())

        val movies = resolved[4L]
        assertNotNull(movies)
        assertEquals("Midnight Classic", movies?.programTitle)
        assertEquals(0.25f, movies?.progressFraction ?: 0f, 0.01f)

        assertTrue(2L !in resolved)
        assertTrue(3L !in resolved)
    }
}
