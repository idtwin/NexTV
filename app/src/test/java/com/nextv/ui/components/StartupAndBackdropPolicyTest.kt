package com.nextv.ui.components

import com.nextv.ui.navigation.NexTVRoute
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test

class StartupAndBackdropPolicyTest {

    @Test
    fun shellStartupRoutePolicy_alwaysDefaultsToHomeAndDoesNotNavigateOnRailFocus() {
        assertEquals(NexTVRoute.Home, ShellStartupRoutePolicy.DEFAULT_START_ROUTE)
        assertNotEquals(NexTVRoute.LiveTv, ShellStartupRoutePolicy.DEFAULT_START_ROUTE)
        assertEquals(NexTVRoute.Home, ShellStartupRoutePolicy.resolveInitialTopLevelRoute(null))
        assertEquals(NexTVRoute.VodMovies, ShellStartupRoutePolicy.resolveInitialTopLevelRoute(NexTVRoute.VodMovies))
        assertFalse(ShellStartupRoutePolicy.shouldCommitRouteOnRailFocus())
    }

    @Test
    fun backdropImageDefaults_matchNativeCrispnessTargets() {
        assertEquals(342, BackdropImageDefaults.POSTER_WIDTH_PX)
        assertEquals(513, BackdropImageDefaults.POSTER_HEIGHT_PX)
        assertEquals(1920, BackdropImageDefaults.BROWSE_BACKDROP_WIDTH_PX)
        assertEquals(1080, BackdropImageDefaults.BROWSE_BACKDROP_HEIGHT_PX)
        assertEquals(800, BackdropImageDefaults.CLEAR_LOGO_WIDTH_PX)
        assertEquals(200, BackdropImageDefaults.CLEAR_LOGO_HEIGHT_PX)
    }

    @Test
    fun backdropAndPosterUrlNormalization_useOriginalForBackdropsAndW342ForPosters() {
        assertEquals(
            "https://image.tmdb.org/t/p/original/hero.jpg",
            normalizeBrowseBackdropUrl("https://image.tmdb.org/t/p/w1280/hero.jpg"),
        )
        assertEquals(
            "https://image.tmdb.org/t/p/original/hero.jpg",
            normalizeBrowseBackdropUrl("https://image.tmdb.org/t/p/w780/hero.jpg"),
        )
        assertEquals(
            "https://image.tmdb.org/t/p/w342/poster.jpg",
            normalizePosterThumbnailUrl("https://image.tmdb.org/t/p/original/poster.jpg"),
        )
        assertNull(normalizeBrowseBackdropUrl("null"))
        assertNull(normalizePosterThumbnailUrl("   "))
    }
}
