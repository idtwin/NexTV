package com.nextv.feature.vod

import com.nextv.core.crypto.VodBrowseRowsConfig
import com.nextv.data.cache.StartupConfigFingerprint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VodBrowseRowsAndHeroTest {

    private fun samplePoster(id: Long, title: String = "Title $id"): VodPosterItem = VodPosterItem(
        tmdbId = id,
        mediaType = "movie",
        title = title,
        posterUrl = null,
        backdropUrl = null,
        yearLabel = "2025",
        ratingLabel = "★ 8.0",
        rawRating = 8.0,
    )

    private fun sampleCw(tmdbId: Long, title: String = "Resume $tmdbId"): VodContinueWatchingItem =
        VodContinueWatchingItem(
            mediaKey = "movie:$tmdbId",
            tmdbId = tmdbId,
            mediaType = "movie",
            title = title,
            caption = "42% watched",
            posterUrl = null,
            backdropUrl = null,
            progressFraction = 0.42f,
        )

    private fun loadedShelf(sub: VodSubcategory, idBase: Long): VodShelfState = VodShelfState(
        subcategory = sub,
        items = listOf(samplePoster(idBase, "${sub.label} 1")),
        hasLoadedOnce = true,
    )

    @Test
    fun defaults_matchExpectedFourToggles() {
        val defaults = VodBrowseRowsConfig()
        assertTrue(defaults.showTrendingToday)
        assertTrue(defaults.showContinueWatching)
        assertTrue(defaults.showStreamingProviders)
        assertFalse(defaults.showGenresAndCategories)
        assertEquals(3, defaults.enabledCount)
        assertTrue(defaults.hasAnyEnabled)
    }

    @Test
    fun buildOrderedVodHubRows_defaultOrder_trendingThenCwThenProviders() {
        val config = VodBrowseRowsConfig()
        val movieShelves = listOf(
            loadedShelf(VodSubcategory.MOVIE_TRENDING, 1),
            loadedShelf(VodSubcategory.MOVIE_NETFLIX, 10),
            loadedShelf(VodSubcategory.MOVIE_MAX, 20),
            loadedShelf(VodSubcategory.MOVIE_ACTION_ADVENTURE, 30),
        )
        val rows = buildOrderedVodHubRows(
            kind = VodCatalogKind.MOVIES,
            config = config,
            shelves = movieShelves,
            continueWatchingItems = listOf(sampleCw(99)),
        )
        assertEquals(
            listOf(
                "shelf:MOVIE_TRENDING",
                "cw_row",
                "shelf:MOVIE_NETFLIX",
                "shelf:MOVIE_MAX",
            ),
            rows.map { it.rowKey },
        )
    }

    @Test
    fun buildOrderedVodHubRows_autoHidesContinueWatchingWhenEmpty() {
        val rows = buildOrderedVodHubRows(
            kind = VodCatalogKind.SERIES,
            config = VodBrowseRowsConfig(),
            shelves = listOf(
                loadedShelf(VodSubcategory.SERIES_TRENDING, 1),
                loadedShelf(VodSubcategory.SERIES_APPLE_TV_PLUS, 2),
            ),
            continueWatchingItems = emptyList(),
        )
        assertEquals(
            listOf("shelf:SERIES_TRENDING", "shelf:SERIES_APPLE_TV_PLUS"),
            rows.map { it.rowKey },
        )
    }

    @Test
    fun buildOrderedVodHubRows_minimalTwoRow_genresOnly_andAllOffEmpty() {
        val allShelves = listOf(
            loadedShelf(VodSubcategory.MOVIE_TRENDING, 1),
            loadedShelf(VodSubcategory.MOVIE_NETFLIX, 2),
            loadedShelf(VodSubcategory.MOVIE_ACTION_ADVENTURE, 3),
            loadedShelf(VodSubcategory.MOVIE_COMEDY, 4),
        )
        val cw = listOf(sampleCw(7))

        val minimalTwoRows = buildOrderedVodHubRows(
            kind = VodCatalogKind.MOVIES,
            config = VodBrowseRowsConfig(
                showTrendingToday = true,
                showContinueWatching = true,
                showStreamingProviders = false,
                showGenresAndCategories = false,
            ),
            shelves = allShelves,
            continueWatchingItems = cw,
        )
        assertEquals(listOf("shelf:MOVIE_TRENDING", "cw_row"), minimalTwoRows.map { it.rowKey })

        val genresOnly = buildOrderedVodHubRows(
            kind = VodCatalogKind.MOVIES,
            config = VodBrowseRowsConfig(
                showTrendingToday = false,
                showContinueWatching = false,
                showStreamingProviders = false,
                showGenresAndCategories = true,
            ),
            shelves = allShelves,
            continueWatchingItems = cw,
        )
        assertEquals(listOf("shelf:MOVIE_ACTION_ADVENTURE", "shelf:MOVIE_COMEDY"), genresOnly.map { it.rowKey })

        val allOff = buildOrderedVodHubRows(
            kind = VodCatalogKind.MOVIES,
            config = VodBrowseRowsConfig(
                showTrendingToday = false,
                showContinueWatching = false,
                showStreamingProviders = false,
                showGenresAndCategories = false,
            ),
            shelves = allShelves,
            continueWatchingItems = cw,
        )
        assertTrue(allOff.isEmpty())
    }

    @Test
    fun startupConfigFingerprint_changesWheneverAnyBrowseRowToggleFlips() {
        val base = StartupConfigFingerprint.compute(
            tmdbApiKey = "mock_tmdb_key",
            enabledAddonManifestUrls = emptyList(),
            playlistSourceIds = emptyList(),
            activeProfileId = null,
            vodBrowseRows = VodBrowseRowsConfig(),
        )
        val flipTrending = StartupConfigFingerprint.compute(
            tmdbApiKey = "mock_tmdb_key",
            enabledAddonManifestUrls = emptyList(),
            playlistSourceIds = emptyList(),
            activeProfileId = null,
            vodBrowseRows = VodBrowseRowsConfig(showTrendingToday = false),
        )
        val flipCw = StartupConfigFingerprint.compute(
            tmdbApiKey = "mock_tmdb_key",
            enabledAddonManifestUrls = emptyList(),
            playlistSourceIds = emptyList(),
            activeProfileId = null,
            vodBrowseRows = VodBrowseRowsConfig(showContinueWatching = false),
        )
        val flipProviders = StartupConfigFingerprint.compute(
            tmdbApiKey = "mock_tmdb_key",
            enabledAddonManifestUrls = emptyList(),
            playlistSourceIds = emptyList(),
            activeProfileId = null,
            vodBrowseRows = VodBrowseRowsConfig(showStreamingProviders = false),
        )
        val flipGenres = StartupConfigFingerprint.compute(
            tmdbApiKey = "mock_tmdb_key",
            enabledAddonManifestUrls = emptyList(),
            playlistSourceIds = emptyList(),
            activeProfileId = null,
            vodBrowseRows = VodBrowseRowsConfig(showGenresAndCategories = true),
        )
        val allDistinct = setOf(base, flipTrending, flipCw, flipProviders, flipGenres)
        assertEquals(5, allDistinct.size)
    }

    @Test
    fun streamingProviderSubcategories_includeSixProvidersForMoviesAndSeries() {
        assertEquals(6, VodSubcategory.streamingProvidersFor(VodCatalogKind.MOVIES).size)
        assertEquals(6, VodSubcategory.streamingProvidersFor(VodCatalogKind.SERIES).size)
        val movieShelves = VodSubcategory.shelvesFor(VodCatalogKind.MOVIES, VodBrowseRowsConfig())
        assertEquals(7, movieShelves.size)
        assertEquals(VodSubcategory.MOVIE_TRENDING, movieShelves.first())
        assertEquals(VodSubcategory.MOVIE_HULU, movieShelves.last())
    }

    @Test
    fun heroCarouselHelpers_pauseAndWrapDeterministically() {
        assertTrue(
            shouldAutoAdvanceHeroCarousel(
                itemCount = 5,
                isTabActive = true,
                isRailFocused = false,
                isHeroFocused = false,
                isScrolledBelowHero = false,
                isOverlayOpen = false,
            ),
        )
        assertFalse(
            shouldAutoAdvanceHeroCarousel(
                itemCount = 1,
                isTabActive = true,
                isRailFocused = false,
                isHeroFocused = false,
                isScrolledBelowHero = false,
                isOverlayOpen = false,
            ),
        )
        assertFalse(
            shouldAutoAdvanceHeroCarousel(
                itemCount = 5,
                isTabActive = false,
                isRailFocused = false,
                isHeroFocused = false,
                isScrolledBelowHero = false,
                isOverlayOpen = false,
            ),
        )
        assertFalse(
            shouldAutoAdvanceHeroCarousel(
                itemCount = 5,
                isTabActive = true,
                isRailFocused = true,
                isHeroFocused = false,
                isScrolledBelowHero = false,
                isOverlayOpen = false,
            ),
        )
        assertFalse(
            shouldAutoAdvanceHeroCarousel(
                itemCount = 5,
                isTabActive = true,
                isRailFocused = false,
                isHeroFocused = true,
                isScrolledBelowHero = false,
                isOverlayOpen = false,
            ),
        )
        assertFalse(
            shouldAutoAdvanceHeroCarousel(
                itemCount = 5,
                isTabActive = true,
                isRailFocused = false,
                isHeroFocused = false,
                isScrolledBelowHero = true,
                isOverlayOpen = false,
            ),
        )
        assertFalse(
            shouldAutoAdvanceHeroCarousel(
                itemCount = 5,
                isTabActive = true,
                isRailFocused = false,
                isHeroFocused = false,
                isScrolledBelowHero = false,
                isOverlayOpen = true,
            ),
        )
        assertEquals(0, nextHeroCarouselIndex(currentIndex = 4, itemCount = 5, delta = 1))
        assertEquals(4, nextHeroCarouselIndex(currentIndex = 0, itemCount = 5, delta = -1))
        assertEquals(0, nextHeroCarouselIndex(currentIndex = 2, itemCount = 0, delta = 1))
    }

    @Test
    fun computeCenteredShelfVerticalDelta_docksRow0AtTop_andCentersRow1Plus() {
        // Row 0 docks near firstRowTopPivotPx (16px) so Hero scrolls off-screen
        val row0Delta = computeCenteredShelfVerticalDelta(
            shelfRowIndex = 0,
            itemOffsetPx = 316f,
            itemSizePx = 250f,
            viewportHeightPx = 540f,
            beforeContentPaddingPx = 0f,
            firstRowTopPivotPx = 16f,
        )
        assertEquals(300f, row0Delta, 0.01f)

        // Row 1 centers inside 540px viewport: targetTop = (540 - 250) / 2 = 145px
        // With itemOffsetPx = 395px, delta = 395 - 145 = 250px -> 50 / 100 / 50 framing
        val row1Delta = computeCenteredShelfVerticalDelta(
            shelfRowIndex = 1,
            itemOffsetPx = 395f,
            itemSizePx = 250f,
            viewportHeightPx = 540f,
            beforeContentPaddingPx = 0f,
            firstRowTopPivotPx = 16f,
        )
        assertEquals(250f, row1Delta, 0.01f)
    }

    @Test
    fun trendingSearchChips_trimsDedupesCaps_andShowsOnlyWhenQueryBlank() {
        val chips = deriveTrendingSearchChips(
            titles = listOf(
                "  Severance ",
                "x",
                "severance",
                "The Last of Us",
                "Andor",
                "Fallout",
                "Shogun",
                "Silo",
                "Slow Horses",
                "The Bear",
                "Extra Overflow",
            ),
            maxCount = 8,
        )
        assertEquals(
            listOf(
                "Severance",
                "The Last of Us",
                "Andor",
                "Fallout",
                "Shogun",
                "Silo",
                "Slow Horses",
                "The Bear",
            ),
            chips,
        )
        assertTrue(shouldShowTrendingSearchChips(query = "", chips = chips))
        assertTrue(shouldShowTrendingSearchChips(query = "   ", chips = chips))
        assertFalse(shouldShowTrendingSearchChips(query = "sev", chips = chips))
        assertFalse(shouldShowTrendingSearchChips(query = "", chips = emptyList()))
    }
}
