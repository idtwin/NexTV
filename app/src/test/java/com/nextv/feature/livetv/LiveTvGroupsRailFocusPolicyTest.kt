package com.nextv.feature.livetv

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LiveTvGroupsRailFocusPolicyTest {

    private fun category(id: Long, name: String, count: Int = 10) = LiveTvCategoryItem(
        id = id,
        name = name,
        channelCount = count,
    )

    @Test
    fun isBackgroundFocusable_locksOutBackgroundWhileGroupsRailOrPlayerOverlayIsActive() {
        assertTrue(
            LiveTvGroupsRailFocusPolicy.isBackgroundFocusable(
                isGroupsRailOpen = false,
                isPlayerOverlayActive = false,
            ),
        )
        assertFalse(
            LiveTvGroupsRailFocusPolicy.isBackgroundFocusable(
                isGroupsRailOpen = true,
                isPlayerOverlayActive = false,
            ),
        )
        assertFalse(
            LiveTvGroupsRailFocusPolicy.isBackgroundFocusable(
                isGroupsRailOpen = false,
                isPlayerOverlayActive = true,
            ),
        )
        assertFalse(
            LiveTvGroupsRailFocusPolicy.isBackgroundFocusable(
                isGroupsRailOpen = true,
                isPlayerOverlayActive = true,
            ),
        )
    }

    @Test
    fun resolveTargetGroupIndex_targetsActiveGroup_orFallsBackDeterministically() {
        val categories = listOf(
            category(LiveTvUiState.ALL_CATEGORY_ID, "All Channels", 500),
            category(LiveTvUiState.FAVORITES_CATEGORY_ID, "Favorites", 12),
            category(LiveTvUiState.RECENT_CATEGORY_ID, "Recent", 5),
            category(101L, "News", 40),
            category(102L, "Sports", 80),
            category(140L, "Movies", 120),
        )

        assertEquals(0, LiveTvGroupsRailFocusPolicy.resolveTargetGroupIndex(categories, LiveTvUiState.ALL_CATEGORY_ID))
        assertEquals(1, LiveTvGroupsRailFocusPolicy.resolveTargetGroupIndex(categories, LiveTvUiState.FAVORITES_CATEGORY_ID))
        assertEquals(2, LiveTvGroupsRailFocusPolicy.resolveTargetGroupIndex(categories, LiveTvUiState.RECENT_CATEGORY_ID))
        assertEquals(5, LiveTvGroupsRailFocusPolicy.resolveTargetGroupIndex(categories, 140L))
        // Missing/removed group id falls back safely to index 0
        assertEquals(0, LiveTvGroupsRailFocusPolicy.resolveTargetGroupIndex(categories, 999L))
        // Empty category list signals Manage Groups... fallback
        assertEquals(-1, LiveTvGroupsRailFocusPolicy.resolveTargetGroupIndex(emptyList(), 101L))
    }
}
