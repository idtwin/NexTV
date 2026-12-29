package com.nextv.ui.components

import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.nextv.ui.navigation.NexTVNavItems
import com.nextv.ui.navigation.NexTVRoute
import com.nextv.ui.navigation.contentInsetForRoute
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RouteContentInsetTest {

    @Test
    fun fullBleedRoutes_haveZeroInsets() {
        val fullBleed = listOf(
            NexTVRoute.Home,
            NexTVRoute.VodMovies,
            NexTVRoute.VodSeries,
            NexTVRoute.VodDetail(tmdbId = 101L, mediaType = "movie"),
        )
        fullBleed.forEach { route ->
            val inset = contentInsetForRoute(route)
            assertEquals("start for $route", 0.dp, inset.calculateLeftPadding(LayoutDirection.Ltr))
            assertEquals("top for $route", 0.dp, inset.calculateTopPadding())
        }
    }

    @Test
    fun integratedTopHeaderRoutes_haveRailAndCompactTopInset() {
        listOf(NexTVRoute.LiveTv, NexTVRoute.Epg).forEach { route ->
            val inset = contentInsetForRoute(route)
            assertEquals("start for $route", 58.dp, inset.calculateLeftPadding(LayoutDirection.Ltr))
            assertEquals("top for $route", 12.dp, inset.calculateTopPadding())
        }
    }

    @Test
    fun standardRoutes_haveRailAndStatusBarInset() {
        listOf(NexTVRoute.SearchTorrents, NexTVRoute.Favorites, NexTVRoute.Settings).forEach { route ->
            val inset = contentInsetForRoute(route)
            assertEquals("start for $route", 58.dp, inset.calculateLeftPadding(LayoutDirection.Ltr))
            assertEquals("top for $route", 46.dp, inset.calculateTopPadding())
        }
    }

    @Test
    fun navItems_removesTopLevelTvGuide_andAlignsGlidingPillAcrossSevenRoutes() {
        assertEquals(7, NexTVNavItems.size)
        assertTrue(NexTVNavItems.any { it.route == NexTVRoute.LiveTv })
        assertFalse(NexTVNavItems.any { it.route == NexTVRoute.Epg })
        for (i in NexTVNavItems.indices) {
            assertEquals(1f, computeRailItemHighlightProximity(i.toFloat(), i), 0.001f)
            if (i + 1 < NexTVNavItems.size) {
                assertEquals(0f, computeRailItemHighlightProximity(i.toFloat(), i + 1), 0.001f)
            }
        }
    }
}
