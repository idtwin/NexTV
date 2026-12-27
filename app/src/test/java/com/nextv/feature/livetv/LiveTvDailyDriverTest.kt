package com.nextv.feature.livetv

import com.nextv.data.db.entity.CategoryEntity
import com.nextv.data.db.entity.ChannelEntity
import com.nextv.data.db.entity.IptvSourceEntity
import com.nextv.player.HudFocusTarget
import com.nextv.player.PlayerKey
import com.nextv.player.PlayerKeyAction
import com.nextv.player.PlayerKeyContext
import com.nextv.player.PlayerKeyRouter
import com.nextv.player.PlayerUiMode
import com.nextv.player.PreviousChannelHistory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LiveTvDailyDriverTest {

    private val sources = listOf(
        IptvSourceEntity(
            id = 1L,
            profileId = "p1",
            name = "Main Xtream",
            type = "XTREAM",
            serverUrl = "https://mock.example.invalid",
            isEnabled = true,
            createdAtEpoch = 1L,
        ),
    )

    private val categories = listOf(
        CategoryEntity(id = 1L, sourceId = 1L, externalId = "c1", name = "Sports", type = "LIVE"),
        CategoryEntity(id = 2L, sourceId = 1L, externalId = "c2", name = "News", type = "LIVE"),
        CategoryEntity(id = 3L, sourceId = 1L, externalId = "c3", name = "Movies", type = "LIVE"),
        CategoryEntity(id = 4L, sourceId = 1L, externalId = "c4", name = "Kids", type = "LIVE"),
    )

    private val channels = listOf(
        ChannelEntity(id = 10L, sourceId = 1L, categoryId = 1L, externalId = "ch10", name = "Sports 1", streamUrl = "https://mock.invalid/10.ts"),
        ChannelEntity(id = 20L, sourceId = 1L, categoryId = 2L, externalId = "ch20", name = "News 1", streamUrl = "https://mock.invalid/20.ts"),
        ChannelEntity(id = 30L, sourceId = 1L, categoryId = 3L, externalId = "ch30", name = "Movies 1", streamUrl = "https://mock.invalid/30.ts"),
        ChannelEntity(id = 40L, sourceId = 1L, categoryId = 4L, externalId = "ch40", name = "Kids 1", streamUrl = "https://mock.invalid/40.ts"),
    )

    @Test
    fun pinnedCategories_floatDirectlyAfterAllAndFavorites_andUnpinnedStayAlphabetical() {
        val result = LiveTvFilterEngine.filterAndSort(
            sources = sources,
            categories = categories,
            channels = channels,
            activeProgramTitlesByChannelId = emptyMap(),
            filter = LiveTvFilterState(),
            searchQuery = "",
            pinnedCategories = listOf("sports", "Movies"),
        )

        assertEquals(
            listOf("All Channels", "Favorites", "Movies", "Sports", "Kids", "News"),
            result.categoryItems.map { it.name },
        )
        assertFalse(result.categoryItems[0].isPinned)
        assertFalse(result.categoryItems[1].isPinned)
        assertTrue(result.categoryItems[2].isPinned)
        assertTrue(result.categoryItems[3].isPinned)
        assertFalse(result.categoryItems[4].isPinned)
        assertFalse(result.categoryItems[5].isPinned)
    }

    @Test
    fun previousChannelHistory_flipsAtoB_andNeverSelfReferences() {
        val history = PreviousChannelHistory()
        assertNull(history.flipTarget())

        history.onChannelStarted(channels[0])
        assertNull(history.flipTarget())

        // Re-selecting same channel must not create a self-reference
        history.onChannelStarted(channels[0])
        assertNull(history.flipTarget())

        // Switch A -> B: previous is A
        history.onChannelStarted(channels[1])
        assertEquals(channels[0].id, history.flipTarget()?.id)

        // Flip B -> A: previous is B
        history.onChannelStarted(history.flipTarget()!!)
        assertEquals(channels[0].id, history.currentChannel?.id)
        assertEquals(channels[1].id, history.flipTarget()?.id)

        // Switch A -> C: previous is A
        history.onChannelStarted(channels[2])
        assertEquals(channels[0].id, history.flipTarget()?.id)

        history.reset()
        assertNull(history.currentChannel)
        assertNull(history.flipTarget())
    }

    @Test
    fun playerKeyRouter_routesLastChannelToFlipPreviousChannelInLiveMode() {
        val hiddenLive = PlayerKeyContext(mode = PlayerUiMode.HUD_HIDDEN, isLive = true)
        val hudLive = PlayerKeyContext(mode = PlayerUiMode.HUD_VISIBLE, isLive = true, focusedHudTarget = HudFocusTarget.ACTION_ROW)
        val hiddenVod = PlayerKeyContext(mode = PlayerUiMode.HUD_HIDDEN, isLive = false)

        assertEquals(PlayerKeyAction.FlipPreviousChannel, PlayerKeyRouter.route(hiddenLive, PlayerKey.LAST_CHANNEL))
        assertEquals(PlayerKeyAction.FlipPreviousChannel, PlayerKeyRouter.route(hudLive, PlayerKey.LAST_CHANNEL))
        assertTrue(PlayerKeyRouter.route(hiddenVod, PlayerKey.LAST_CHANNEL) is PlayerKeyAction.PassThrough)
    }
}
