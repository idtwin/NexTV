package com.nextv.ui.components

import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.nextv.ui.navigation.NexTVRoute
import com.nextv.ui.navigation.contentInsetForRoute
import org.junit.Assert.assertEquals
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
            assertEquals("start for $route", 80.dp, inset.calculateLeftPadding(LayoutDirection.Ltr))
            assertEquals("top for $route", 12.dp, inset.calculateTopPadding())
        }
    }

    @Test
    fun standardRoutes_haveRailAndStatusBarInset() {
        listOf(NexTVRoute.SearchTorrents, NexTVRoute.Favorites, NexTVRoute.Settings).forEach { route ->
            val inset = contentInsetForRoute(route)
            assertEquals("start for $route", 80.dp, inset.calculateLeftPadding(LayoutDirection.Ltr))
            assertEquals("top for $route", 46.dp, inset.calculateTopPadding())
        }
    }
}
