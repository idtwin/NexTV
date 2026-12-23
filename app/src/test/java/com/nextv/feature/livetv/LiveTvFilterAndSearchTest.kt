package com.nextv.feature.livetv

import com.nextv.data.db.entity.CategoryEntity
import com.nextv.data.db.entity.ChannelEntity
import com.nextv.data.db.entity.IptvSourceEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LiveTvFilterAndSearchTest {

    private val sources = listOf(
        IptvSourceEntity(
            id = 1L,
            profileId = "profile-a",
            name = "Main Xtream",
            type = "XTREAM",
            serverUrl = "https://mock-xtream.example.invalid",
            isEnabled = true,
            createdAtEpoch = 1_000L,
        ),
        IptvSourceEntity(
            id = 2L,
            profileId = "profile-b",
            name = "Backup M3U",
            type = "M3U",
            serverUrl = "https://mock-m3u.example.invalid/playlist.m3u",
            isEnabled = true,
            createdAtEpoch = 2_000L,
        ),
        IptvSourceEntity(
            id = 3L,
            profileId = "profile-disabled",
            name = "Disabled Playlist",
            type = "M3U",
            serverUrl = "https://mock-disabled.example.invalid/playlist.m3u",
            isEnabled = false,
            createdAtEpoch = 3_000L,
        ),
    )

    private val categories = listOf(
        CategoryEntity(id = 10L, sourceId = 1L, externalId = "cat-news", name = "News", type = "LIVE"),
        CategoryEntity(id = 11L, sourceId = 1L, externalId = "cat-sports", name = "Sports", type = "LIVE"),
        CategoryEntity(id = 20L, sourceId = 2L, externalId = "cat-movies", name = "Movies", type = "LIVE"),
    )

    private val channels = listOf(
        ChannelEntity(
            id = 101L,
            sourceId = 1L,
            categoryId = 10L,
            externalId = "ch-101",
            name = "Global News Raw",
            customName = "Prime World News",
            customNumber = 5,
            streamUrl = "https://mock.invalid/live/101.ts",
            isFavorite = false,
        ),
        ChannelEntity(
            id = 102L,
            sourceId = 1L,
            categoryId = 11L,
            externalId = "ch-102",
            name = "Alpha Sports HD",
            customNumber = 2,
            streamUrl = "https://mock.invalid/live/102.ts",
            isFavorite = true,
        ),
        ChannelEntity(
            id = 201L,
            sourceId = 2L,
            categoryId = 20L,
            externalId = "ch-201",
            name = "Cinema One",
            customNumber = 12,
            streamUrl = "https://mock.invalid/live/201.ts",
            isFavorite = true,
        ),
        ChannelEntity(
            id = 301L,
            sourceId = 3L,
            categoryId = null,
            externalId = "ch-301",
            name = "Hidden Disabled Channel",
            streamUrl = "https://mock.invalid/live/301.ts",
        ),
    )

    private val activeProgramTitles = mapOf(
        101L to "Evening World Report",
        102L to "Championship Final Live",
    )

    @Test
    fun profileOptions_excludeDisabledSources() {
        val options = LiveTvFilterEngine.buildProfileOptions(sources)
        assertEquals(listOf(null, "profile-b", "profile-a"), options.map { it.id })
        assertEquals("All Enabled Profiles", options.first().name)
    }

    @Test
    fun filtersByProfile_category_favorites_andHasLiveEpg() {
        val all = LiveTvFilterEngine.filterAndSort(
            sources = sources,
            categories = categories,
            channels = channels,
            activeProgramTitlesByChannelId = activeProgramTitles,
            filter = LiveTvFilterState(),
            searchQuery = "",
        )
        assertEquals(3, all.matchingChannels.size)
        // Default sort is Channel Number (2, 5, 12)
        assertEquals(listOf(102L, 101L, 201L), all.matchingChannels.map { it.channel.id })

        val profileB = LiveTvFilterEngine.filterAndSort(
            sources = sources,
            categories = categories,
            channels = channels,
            activeProgramTitlesByChannelId = activeProgramTitles,
            filter = LiveTvFilterState(profileId = "profile-b"),
            searchQuery = "",
        )
        assertEquals(listOf(201L), profileB.matchingChannels.map { it.channel.id })

        val favWithEpg = LiveTvFilterEngine.filterAndSort(
            sources = sources,
            categories = categories,
            channels = channels,
            activeProgramTitlesByChannelId = activeProgramTitles,
            filter = LiveTvFilterState(favoritesOnly = true, hasLiveEpgOnly = true),
            searchQuery = "",
        )
        assertEquals(listOf(102L), favWithEpg.matchingChannels.map { it.channel.id })

        val sportsOnly = LiveTvFilterEngine.filterAndSort(
            sources = sources,
            categories = categories,
            channels = channels,
            activeProgramTitlesByChannelId = activeProgramTitles,
            filter = LiveTvFilterState(categoryId = 11L),
            searchQuery = "",
        )
        assertEquals(listOf(102L), sportsOnly.matchingChannels.map { it.channel.id })
    }

    @Test
    fun sortsByNameAscDesc_andFavoritesFirst() {
        val asc = LiveTvFilterEngine.filterAndSort(
            sources = sources,
            categories = categories,
            channels = channels,
            activeProgramTitlesByChannelId = activeProgramTitles,
            filter = LiveTvFilterState(sortOption = LiveTvSortOption.NAME_ASC),
            searchQuery = "",
        )
        assertEquals(listOf("Alpha Sports HD", "Cinema One", "Prime World News"), asc.matchingChannels.map { it.channel.effectiveName })

        val desc = LiveTvFilterEngine.filterAndSort(
            sources = sources,
            categories = categories,
            channels = channels,
            activeProgramTitlesByChannelId = activeProgramTitles,
            filter = LiveTvFilterState(sortOption = LiveTvSortOption.NAME_DESC),
            searchQuery = "",
        )
        assertEquals(listOf("Prime World News", "Cinema One", "Alpha Sports HD"), desc.matchingChannels.map { it.channel.effectiveName })

        val favFirst = LiveTvFilterEngine.filterAndSort(
            sources = sources,
            categories = categories,
            channels = channels,
            activeProgramTitlesByChannelId = activeProgramTitles,
            filter = LiveTvFilterState(sortOption = LiveTvSortOption.FAVORITES_FIRST),
            searchQuery = "",
        )
        assertEquals(listOf(102L, 201L, 101L), favFirst.matchingChannels.map { it.channel.id })
    }

    @Test
    fun instantSearch_matchesCustomName_rawName_number_andLiveEpgShowTitle() {
        // Custom name
        val byCustom = LiveTvFilterEngine.filterAndSort(
            sources, categories, channels, activeProgramTitles, LiveTvFilterState(), "prime world",
        )
        assertEquals(listOf(101L), byCustom.matchingChannels.map { it.channel.id })

        // Raw name
        val byRaw = LiveTvFilterEngine.filterAndSort(
            sources, categories, channels, activeProgramTitles, LiveTvFilterState(), "global news",
        )
        assertEquals(listOf(101L), byRaw.matchingChannels.map { it.channel.id })

        // Padded channel number
        val byNumber = LiveTvFilterEngine.filterAndSort(
            sources, categories, channels, activeProgramTitles, LiveTvFilterState(), "012",
        )
        assertEquals(listOf(201L), byNumber.matchingChannels.map { it.channel.id })

        // Currently airing EPG show title
        val byShow = LiveTvFilterEngine.filterAndSort(
            sources, categories, channels, activeProgramTitles, LiveTvFilterState(), "championship final",
        )
        assertEquals(listOf(102L), byShow.matchingChannels.map { it.channel.id })

        // Active filter badge count
        assertEquals(0, LiveTvFilterState().activeFilterCount())
        val customFilter = LiveTvFilterState(
            profileId = "profile-a",
            favoritesOnly = true,
            hasLiveEpgOnly = true,
            sortOption = LiveTvSortOption.NAME_ASC,
        )
        assertFalse(customFilter.isDefault)
        assertEquals(4, customFilter.activeFilterCount())
        assertTrue(customFilter.activeFilterCount() > 0)
    }

    @Test
    fun collapsedDuplicateChannelNumbers_assignSequentialDisplayNumbersWhilePreservingCustomNumber() {
        val duplicateChannels = listOf(
            ChannelEntity(
                id = 501L,
                sourceId = 2L,
                categoryId = 20L,
                externalId = "dup-1",
                name = "One",
                channelNumber = 1,
                streamUrl = "https://mock.invalid/live/501.ts",
            ),
            ChannelEntity(
                id = 502L,
                sourceId = 2L,
                categoryId = 20L,
                externalId = "dup-2",
                name = "Two",
                channelNumber = 1,
                customNumber = 99,
                streamUrl = "https://mock.invalid/live/502.ts",
            ),
            ChannelEntity(
                id = 503L,
                sourceId = 2L,
                categoryId = 20L,
                externalId = "dup-3",
                name = "Three",
                channelNumber = 1,
                streamUrl = "https://mock.invalid/live/503.ts",
            ),
        )

        val result = LiveTvFilterEngine.filterAndSort(
            sources = sources,
            categories = categories,
            channels = duplicateChannels,
            activeProgramTitlesByChannelId = emptyMap(),
            filter = LiveTvFilterState(profileId = "profile-b"),
            searchQuery = "",
        )

        assertEquals(
            listOf(501L to 1, 503L to 3, 502L to 99),
            result.matchingChannels.map { it.channel.id to it.displayNumber },
        )
        assertEquals(
            listOf("001", "003", "099"),
            result.matchingChannels.map { "%03d".format(it.displayNumber) },
        )
    }
}
