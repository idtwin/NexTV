package com.nextv.ui.components

import com.nextv.ui.navigation.NexTVRoute
import com.nextv.ui.navigation.RetainedTabHostState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StartupAndBackdropPolicyTest {

    @Test
    fun shellStartupRoutePolicy_defaultsToHomeAndUses160msDebouncedAutoSwitch() {
        assertEquals(NexTVRoute.Home, ShellStartupRoutePolicy.DEFAULT_START_ROUTE)
        assertNotEquals(NexTVRoute.LiveTv, ShellStartupRoutePolicy.DEFAULT_START_ROUTE)
        assertEquals(NexTVRoute.Home, ShellStartupRoutePolicy.resolveInitialTopLevelRoute(null))
        assertEquals(NexTVRoute.VodMovies, ShellStartupRoutePolicy.resolveInitialTopLevelRoute(NexTVRoute.VodMovies))
        assertEquals(160L, ShellStartupRoutePolicy.RAIL_AUTO_SWITCH_DEBOUNCE_MS)
        assertTrue(ShellStartupRoutePolicy.shouldAutoSwitchOnRailFocus())
        assertFalse(ShellStartupRoutePolicy.shouldCommitRouteOnRailFocus())
    }

    @Test
    fun railActiveDot_rendersStrictlyWhenCollapsed() {
        assertTrue(shouldShowCollapsedRailActiveDot(isSelected = true, isExpanded = false))
        assertFalse(shouldShowCollapsedRailActiveDot(isSelected = false, isExpanded = false))
        assertFalse(shouldShowCollapsedRailActiveDot(isSelected = true, isExpanded = true))
        assertFalse(shouldShowCollapsedRailActiveDot(isSelected = false, isExpanded = true))
    }

    @Test
    fun railSwitchAction_debouncesOnFocusStepAndCommitsImmediatelyOnOkOrRight() {
        assertEquals(
            RailSwitchAction.SCHEDULE_DEBOUNCED_SWITCH,
            resolveRailSwitchAction(
                highlightedRoute = NexTVRoute.VodMovies,
                activeRoute = NexTVRoute.Home,
                trigger = RailNavigationTrigger.FOCUS_STEP,
            ),
        )
        assertEquals(
            RailSwitchAction.NO_OP,
            resolveRailSwitchAction(
                highlightedRoute = NexTVRoute.Home,
                activeRoute = NexTVRoute.Home,
                trigger = RailNavigationTrigger.FOCUS_STEP,
            ),
        )
        assertEquals(
            RailSwitchAction.COMMIT_AND_COLLAPSE,
            resolveRailSwitchAction(
                highlightedRoute = NexTVRoute.VodMovies,
                activeRoute = NexTVRoute.Home,
                trigger = RailNavigationTrigger.ACTIVATE_OK,
            ),
        )
        assertEquals(
            RailSwitchAction.COMMIT_AND_COLLAPSE,
            resolveRailSwitchAction(
                highlightedRoute = NexTVRoute.VodSeries,
                activeRoute = NexTVRoute.Home,
                trigger = RailNavigationTrigger.MOVE_RIGHT,
            ),
        )
        assertEquals(
            RailSwitchAction.COLLAPSE_ONLY,
            resolveRailSwitchAction(
                highlightedRoute = NexTVRoute.Home,
                activeRoute = NexTVRoute.Home,
                trigger = RailNavigationTrigger.MOVE_RIGHT,
            ),
        )
    }

    @Test
    fun retainedTabHostState_mountsLazilyAndIsolatesInactiveTabsAndOverlays() {
        val state = RetainedTabHostState(ShellStartupRoutePolicy.DEFAULT_START_ROUTE)
        assertEquals(NexTVRoute.Home, state.activeTopLevelRoute)
        assertEquals(listOf(NexTVRoute.Home), state.visitedRoutes)
        assertTrue(state.isTabActive(NexTVRoute.Home, hasSecondaryOverlay = false))
        assertFalse(state.isTabVisited(NexTVRoute.LiveTv))

        // Visit Live TV lazily without discarding Home
        state.selectTopLevel(NexTVRoute.LiveTv)
        assertEquals(NexTVRoute.LiveTv, state.activeTopLevelRoute)
        assertEquals(listOf(NexTVRoute.Home, NexTVRoute.LiveTv), state.visitedRoutes)
        assertTrue(state.isTabActive(NexTVRoute.LiveTv, hasSecondaryOverlay = false))
        assertFalse(state.isTabActive(NexTVRoute.Home, hasSecondaryOverlay = false))

        // Opening a secondary overlay (Epg Grid / VodDetail) deactivates underlying tab
        assertFalse(state.isTabActive(NexTVRoute.LiveTv, hasSecondaryOverlay = true))
        assertFalse(state.isTabActive(NexTVRoute.Home, hasSecondaryOverlay = true))

        // Revisiting Home does not duplicate entry
        state.selectTopLevel(NexTVRoute.Home)
        assertEquals(NexTVRoute.Home, state.activeTopLevelRoute)
        assertEquals(listOf(NexTVRoute.Home, NexTVRoute.LiveTv), state.visitedRoutes)

        // Secondary routes never enter top-level tab list
        val detailRoute = NexTVRoute.VodDetail(tmdbId = 1L, mediaType = "movie")
        state.selectTopLevel(detailRoute)
        assertEquals(NexTVRoute.Home, state.activeTopLevelRoute)
        assertFalse(state.isTabVisited(detailRoute))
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
