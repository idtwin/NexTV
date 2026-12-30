package com.nextv.ui.components

import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.nextv.ui.navigation.NexTVNavItems
import com.nextv.ui.navigation.NexTVRoute
import com.nextv.ui.navigation.contentInsetForRoute
import org.junit.Assert.assertEquals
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
        val inset = contentInsetForRoute(NexTVRoute.LiveTv)
        assertEquals("start for LiveTv", 58.dp, inset.calculateLeftPadding(LayoutDirection.Ltr))
        assertEquals("top for LiveTv", 12.dp, inset.calculateTopPadding())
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
    fun navItems_matchesBatchAOrder_andAlignsGlidingPillAcrossSevenRoutes() {
        assertEquals(7, NexTVNavItems.size)
        assertEquals(
            listOf(
                NexTVRoute.Home,
                NexTVRoute.VodMovies,
                NexTVRoute.VodSeries,
                NexTVRoute.LiveTv,
                NexTVRoute.SearchTorrents,
                NexTVRoute.Favorites,
                NexTVRoute.Settings,
            ),
            NexTVNavItems.map { it.route },
        )
        assertTrue(NexTVNavItems.any { it.route == NexTVRoute.LiveTv })
        for (i in NexTVNavItems.indices) {
            assertEquals(1f, computeRailItemHighlightProximity(i.toFloat(), i), 0.001f)
            if (i + 1 < NexTVNavItems.size) {
                assertEquals(0f, computeRailItemHighlightProximity(i.toFloat(), i + 1), 0.001f)
            }
        }
    }
}
