package com.nextv.feature.vod

import android.app.Application
import com.nextv.core.crypto.PairingSubmission
import com.nextv.core.crypto.PlaybackPrefs
import com.nextv.core.crypto.VaultRepository
import com.nextv.core.crypto.VaultSecrets
import com.nextv.core.network.ETagCache
import com.nextv.core.network.NexTVHttpClientFactory
import com.nextv.data.addons.StremioCatalogOption
import com.nextv.data.metadata.SeasonalCollection
import com.nextv.data.metadata.TmdbApiClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.concurrent.atomic.AtomicInteger

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class VodShelfHubTest {

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun sampleItem(id: Long, title: String = "Movie $id"): VodPosterItem = VodPosterItem(
        tmdbId = id,
        mediaType = "movie",
        title = title,
        posterUrl = null,
        backdropUrl = null,
        yearLabel = "2025",
        ratingLabel = "★ 7.8",
        rawRating = 7.8,
    )

    @Test
    fun resolveVodBrowseMode_switchesBetweenShelfHubAndGrid() {
        // Default TMDB -> SHELF_HUB
        assertEquals(
            VodBrowseMode.SHELF_HUB,
            resolveVodBrowseMode(
                filterState = VodFilterState(),
                searchQuery = "",
                seeAllSubcategory = null,
                hasTmdbKey = true,
            ),
        )

        // Default Cinemeta-only fallback -> SHELF_HUB
        val cinemeta = StremioCatalogOption(
            addonId = "cinemeta",
            addonName = "Cinemeta",
            manifestUrl = "https://cinemeta.example.invalid/manifest.json",
            type = "movie",
            catalogId = "top",
            catalogName = "Popular",
            genres = listOf("Action", "Comedy"),
        )
        val cinemetaSource = VodCatalogSource.StremioCatalog(cinemeta)
        assertEquals(
            VodBrowseMode.SHELF_HUB,
            resolveVodBrowseMode(
                filterState = VodFilterState(catalogSource = cinemetaSource),
                searchQuery = "",
                seeAllSubcategory = null,
                hasTmdbKey = false,
                defaultStremioCatalogKey = cinemeta.key,
            ),
        )

        // Active explicit filter, search, or See All -> GRID
        assertEquals(
            VodBrowseMode.GRID,
            resolveVodBrowseMode(
                filterState = VodFilterState(decade = VodDecadeFacet.DECADE_2010S),
                searchQuery = "",
                seeAllSubcategory = null,
            ),
        )
        assertEquals(
            VodBrowseMode.GRID,
            resolveVodBrowseMode(
                filterState = VodFilterState(network = VodNetworkFacet.HBO_MAX),
                searchQuery = "",
                seeAllSubcategory = null,
            ),
        )
        assertEquals(
            VodBrowseMode.GRID,
            resolveVodBrowseMode(
                filterState = VodFilterState(seasonalCollection = SeasonalCollection.AWARD_WINNERS),
                searchQuery = "",
                seeAllSubcategory = null,
            ),
        )
        assertEquals(
            VodBrowseMode.GRID,
            resolveVodBrowseMode(
                filterState = VodFilterState(),
                searchQuery = "dune",
                seeAllSubcategory = null,
            ),
        )
        assertEquals(
            VodBrowseMode.GRID,
            resolveVodBrowseMode(
                filterState = VodFilterState(),
                searchQuery = "",
                seeAllSubcategory = VodSubcategory.MOVIE_HORROR,
            ),
        )
    }

    @Test
    fun resolveShelfIndicesToLoad_respectsInitialAndLookaheadBounds() {
        assertEquals(0..2, resolveShelfIndicesToLoad(visibleShelfIndex = 0, totalShelfCount = 10))
        assertEquals(0..4, resolveShelfIndicesToLoad(visibleShelfIndex = 2, totalShelfCount = 10))
        assertEquals(0..9, resolveShelfIndicesToLoad(visibleShelfIndex = 8, totalShelfCount = 10))
        assertEquals(0..1, resolveShelfIndicesToLoad(visibleShelfIndex = 0, totalShelfCount = 2))
        assertEquals(IntRange.EMPTY, resolveShelfIndicesToLoad(visibleShelfIndex = 0, totalShelfCount = 0))
    }

    @Test
    fun resolveVodBrowseBackAction_focusesRailOnSingleBackInShelfHub() {
        assertEquals(
            VodBrowseBackAction.CANCEL_SMART_PLAY,
            resolveVodBrowseBackAction(
                hasSmartPlayCurtain = true,
                hasOverlayOpen = true,
                hasSeeAllSubcategory = true,
                browseMode = VodBrowseMode.SHELF_HUB,
                isRailFocused = false,
            ),
        )
        assertEquals(
            VodBrowseBackAction.DISMISS_OVERLAY,
            resolveVodBrowseBackAction(
                hasSmartPlayCurtain = false,
                hasOverlayOpen = true,
                hasSeeAllSubcategory = true,
                browseMode = VodBrowseMode.SHELF_HUB,
                isRailFocused = false,
            ),
        )
        assertEquals(
            VodBrowseBackAction.EXIT_SEE_ALL,
            resolveVodBrowseBackAction(
                hasSmartPlayCurtain = false,
                hasOverlayOpen = false,
                hasSeeAllSubcategory = true,
                browseMode = VodBrowseMode.GRID,
                isRailFocused = false,
            ),
        )
        // Single Back from any scrolled shelf card jumps immediately to NavigationRail
        assertEquals(
            VodBrowseBackAction.FOCUS_RAIL,
            resolveVodBrowseBackAction(
                hasSmartPlayCurtain = false,
                hasOverlayOpen = false,
                hasSeeAllSubcategory = false,
                browseMode = VodBrowseMode.SHELF_HUB,
                isRailFocused = false,
            ),
        )
        // Already on NavigationRail -> delegate to shell double-Back exit flow
        assertEquals(
            VodBrowseBackAction.DELEGATE_TO_SHELL,
            resolveVodBrowseBackAction(
                hasSmartPlayCurtain = false,
                hasOverlayOpen = false,
                hasSeeAllSubcategory = false,
                browseMode = VodBrowseMode.SHELF_HUB,
                isRailFocused = true,
            ),
        )
        // Grid mode without See All -> delegate to shell
        assertEquals(
            VodBrowseBackAction.DELEGATE_TO_SHELL,
            resolveVodBrowseBackAction(
                hasSmartPlayCurtain = false,
                hasOverlayOpen = false,
                hasSeeAllSubcategory = false,
                browseMode = VodBrowseMode.GRID,
                isRailFocused = false,
            ),
        )
    }

    @Test
    fun computeVerticalShelfPivotDelta_glidesExactlyWithoutOvershoot() {
        assertEquals(
            0f,
            computeVerticalShelfPivotDelta(itemOffsetPx = 0f, beforeContentPaddingPx = 8f, targetPivotPx = 8f),
            0.001f,
        )
        assertEquals(
            234f,
            computeVerticalShelfPivotDelta(itemOffsetPx = 234f, beforeContentPaddingPx = 8f, targetPivotPx = 8f),
            0.001f,
        )
        assertEquals(
            -234f,
            computeVerticalShelfPivotDelta(itemOffsetPx = -234f, beforeContentPaddingPx = 8f, targetPivotPx = 8f),
            0.001f,
        )
    }

    @Test
    fun resolveShelfFocusMediaKey_preservesLastFocusedKeyOrFirstVisible() {
        val items = listOf(sampleItem(1), sampleItem(2), sampleItem(3), sampleItem(4))
        assertEquals(
            items[2].mediaKey,
            resolveShelfFocusMediaKey(
                items = items,
                visibleKeys = listOf(items[1].mediaKey, items[2].mediaKey),
                lastFocusedKey = items[2].mediaKey,
            ),
        )
        assertEquals(
            items[1].mediaKey,
            resolveShelfFocusMediaKey(
                items = items,
                visibleKeys = listOf(items[1].mediaKey, items[2].mediaKey),
                lastFocusedKey = items[0].mediaKey,
            ),
        )
        assertEquals(
            items[0].mediaKey,
            resolveShelfFocusMediaKey(
                items = items,
                visibleKeys = emptyList(),
                lastFocusedKey = null,
            ),
        )
        assertNull(resolveShelfFocusMediaKey(emptyList(), emptyList(), null))
    }

    @Test
    fun visibleHubShelves_hidesEmptyLoadedShelvesButKeepsLoadingAndPopulated() {
        val loading = VodShelfState(subcategory = VodSubcategory.MOVIE_TRENDING, isLoading = true)
        val populated = VodShelfState(
            subcategory = VodSubcategory.MOVIE_COMEDY,
            items = listOf(sampleItem(1)),
            hasLoadedOnce = true,
        )
        val emptyLoaded = VodShelfState(
            subcategory = VodSubcategory.MOVIE_HORROR,
            items = emptyList(),
            hasLoadedOnce = true,
        )
        val errored = VodShelfState(
            subcategory = VodSubcategory.MOVIE_DOCUMENTARY,
            hasLoadedOnce = true,
            errorMessage = "Timeout",
        )
        val visible = visibleHubShelves(listOf(loading, populated, emptyLoaded, errored))
        assertEquals(
            listOf(
                VodSubcategory.MOVIE_TRENDING,
                VodSubcategory.MOVIE_COMEDY,
                VodSubcategory.MOVIE_DOCUMENTARY,
            ),
            visible.map { it.subcategory },
        )
    }

    @Test
    fun computeEdgeOnlyScrollDelta_keepsVisibleCardsStationaryAndScrollsOnlyAtEdges() {
        // Container [0..960], safe visible band [66..912] (start=66, end=48), card width 142
        assertEquals(
            0f,
            computeEdgeOnlyScrollDelta(itemStartPx = 66f, itemSizePx = 142f, containerSizePx = 960f, startMarginPx = 66f, endMarginPx = 48f),
            0.001f,
        )
        assertEquals(
            0f,
            computeEdgeOnlyScrollDelta(itemStartPx = 222f, itemSizePx = 142f, containerSizePx = 960f, startMarginPx = 66f, endMarginPx = 48f),
            0.001f,
        )
        assertEquals(
            0f,
            computeEdgeOnlyScrollDelta(itemStartPx = 690f, itemSizePx = 142f, containerSizePx = 960f, startMarginPx = 66f, endMarginPx = 48f),
            0.001f,
        )
        // Past right edge (item end = 990 > 912) -> minimal positive reveal (+78f)
        assertEquals(
            78f,
            computeEdgeOnlyScrollDelta(itemStartPx = 848f, itemSizePx = 142f, containerSizePx = 960f, startMarginPx = 66f, endMarginPx = 48f),
            0.001f,
        )
        // Past left edge (item start = -20 < 66) -> minimal negative reveal (-86f)
        assertEquals(
            -86f,
            computeEdgeOnlyScrollDelta(itemStartPx = -20f, itemSizePx = 142f, containerSizePx = 960f, startMarginPx = 66f, endMarginPx = 48f),
            0.001f,
        )
        // Sub-half-pixel jitter snaps to 0f
        assertEquals(
            0f,
            computeEdgeOnlyScrollDelta(itemStartPx = 65.7f, itemSizePx = 142f, containerSizePx = 960f, startMarginPx = 66f, endMarginPx = 48f),
            0.001f,
        )
        // Empty container and non-finite inputs safely return 0f
        assertEquals(
            0f,
            computeEdgeOnlyScrollDelta(itemStartPx = 200f, itemSizePx = 142f, containerSizePx = 0f, startMarginPx = 66f, endMarginPx = 48f),
            0.001f,
        )
        assertEquals(
            0f,
            computeEdgeOnlyScrollDelta(itemStartPx = Float.NaN, itemSizePx = 142f, containerSizePx = 960f, startMarginPx = 66f, endMarginPx = 48f),
            0.001f,
        )
    }

    @Test
    fun resolveHorizontalScrollMode_distinguishesSingleTapFromHeldRepeatAndBurst() {
        assertEquals(
            HorizontalShelfScrollMode.ANIMATED_SHORT,
            resolveHorizontalScrollMode(keyRepeatCount = 0, elapsedSinceLastMoveMs = Long.MAX_VALUE),
        )
        assertEquals(
            HorizontalShelfScrollMode.ANIMATED_SHORT,
            resolveHorizontalScrollMode(keyRepeatCount = 0, elapsedSinceLastMoveMs = 260L),
        )
        assertEquals(
            HorizontalShelfScrollMode.ANIMATED_SHORT,
            resolveHorizontalScrollMode(keyRepeatCount = 0, elapsedSinceLastMoveMs = VOD_RAPID_STEP_THRESHOLD_MS),
        )
        assertEquals(
            HorizontalShelfScrollMode.IMMEDIATE_LOCKSTEP,
            resolveHorizontalScrollMode(keyRepeatCount = 1, elapsedSinceLastMoveMs = 500L),
        )
        assertEquals(
            HorizontalShelfScrollMode.IMMEDIATE_LOCKSTEP,
            resolveHorizontalScrollMode(keyRepeatCount = 0, elapsedSinceLastMoveMs = 120L),
        )
        assertEquals(
            HorizontalShelfScrollMode.IMMEDIATE_LOCKSTEP,
            resolveHorizontalScrollMode(keyRepeatCount = 0, elapsedSinceLastMoveMs = 0L),
        )
    }

    @Test
    fun computeEdgeOnlyScrollDeltaForTarget_alignsOffscreenTargetToMinimalTrailingOrLeadingEdge() {
        // Visible item delegates directly to edge-only delta
        assertEquals(
            0f,
            computeEdgeOnlyScrollDeltaForTarget(
                targetIndex = 2,
                visibleItemStartPx = 378f,
                visibleItemSizePx = 142f,
                anchorIndex = 0,
                anchorStartPx = 66f,
                slotStridePx = 156f,
                defaultItemSizePx = 142f,
                containerSizePx = 960f,
                startMarginPx = 66f,
                endMarginPx = 48f,
            ),
            0.001f,
        )
        // Off-screen right item (index 6 when last visible is 5 at 846):
        // estimatedStart = 846 + 156 = 1002, estimatedEnd = 1144, visibleEnd = 912 -> minimal delta = +232f
        // (NOT a full page jump to Slot 0 which would be ~936f!)
        assertEquals(
            232f,
            computeEdgeOnlyScrollDeltaForTarget(
                targetIndex = 6,
                visibleItemStartPx = null,
                visibleItemSizePx = null,
                anchorIndex = 5,
                anchorStartPx = 846f,
                slotStridePx = 156f,
                defaultItemSizePx = 142f,
                containerSizePx = 960f,
                startMarginPx = 66f,
                endMarginPx = 48f,
            ),
            0.001f,
        )
        // Off-screen left item (index 2 when first visible is 3 at 66):
        // estimatedStart = 66 - 156 = -90, startMargin = 66 -> minimal delta = -156f
        assertEquals(
            -156f,
            computeEdgeOnlyScrollDeltaForTarget(
                targetIndex = 2,
                visibleItemStartPx = null,
                visibleItemSizePx = null,
                anchorIndex = 3,
                anchorStartPx = 66f,
                slotStridePx = 156f,
                defaultItemSizePx = 142f,
                containerSizePx = 960f,
                startMarginPx = 66f,
                endMarginPx = 48f,
            ),
            0.001f,
        )
        // Missing anchor safely returns 0f
        assertEquals(
            0f,
            computeEdgeOnlyScrollDeltaForTarget(
                targetIndex = 7,
                visibleItemStartPx = null,
                visibleItemSizePx = null,
                anchorIndex = null,
                anchorStartPx = null,
                slotStridePx = 156f,
                defaultItemSizePx = 142f,
                containerSizePx = 960f,
                startMarginPx = 66f,
                endMarginPx = 48f,
            ),
            0.001f,
        )
    }

    @Test
    fun computeRailItemHighlightProximity_tracksAnimatedPillIndexExactly() {
        assertEquals(1.0f, com.nextv.ui.components.computeRailItemHighlightProximity(2.0f, 2), 0.0001f)
        assertEquals(0.5f, com.nextv.ui.components.computeRailItemHighlightProximity(2.5f, 2), 0.0001f)
        assertEquals(0.5f, com.nextv.ui.components.computeRailItemHighlightProximity(2.5f, 3), 0.0001f)
        assertEquals(0.0f, com.nextv.ui.components.computeRailItemHighlightProximity(2.0f, 3), 0.0001f)
        assertEquals(0.0f, com.nextv.ui.components.computeRailItemHighlightProximity(4.0f, 1), 0.0001f)
        assertEquals(0.0f, com.nextv.ui.components.computeRailItemHighlightProximity(Float.NaN, 0), 0.0001f)
        assertEquals(0.0f, com.nextv.ui.components.computeRailItemHighlightProximity(Float.POSITIVE_INFINITY, 0), 0.0001f)
    }

    @Test
    fun resolveHubContentEntryTarget_alwaysTargetsMountedNode_forMoviesAndSeries() {
        val m1 = sampleItem(1, "Movie 1")
        val m2 = sampleItem(2, "Movie 2")
        val m3 = sampleItem(3, "Movie 3")
        val movieShelves = listOf(
            VodShelfState(subcategory = VodSubcategory.MOVIE_TRENDING, items = listOf(m1, m2), hasLoadedOnce = true),
            VodShelfState(subcategory = VodSubcategory.MOVIE_NEW_RELEASES, items = listOf(m3), hasLoadedOnce = true),
        )

        // Shelf 0 scrolled off-screen vertically -> picks visible Shelf 1 instead of unmounted Shelf 0
        assertEquals(
            HubContentEntryTarget.Card(VodSubcategory.MOVIE_NEW_RELEASES, m3.mediaKey),
            resolveHubContentEntryTarget(
                shelves = movieShelves,
                visibleShelfKeys = setOf("shelf:MOVIE_NEW_RELEASES"),
                activeShelfSubcategory = VodSubcategory.MOVIE_TRENDING,
            ),
        )

        // Horizontally scrolled row -> picks visible card instead of off-screen index 0
        assertEquals(
            HubContentEntryTarget.Card(VodSubcategory.MOVIE_TRENDING, m2.mediaKey),
            resolveHubContentEntryTarget(
                shelves = movieShelves,
                visibleShelfKeys = setOf("shelf:MOVIE_TRENDING"),
                activeShelfSubcategory = VodSubcategory.MOVIE_TRENDING,
                visibleCardKeysByShelf = mapOf(VodSubcategory.MOVIE_TRENDING to listOf(m2.mediaKey)),
            ),
        )

        // Series loading state -> targets LoadingShelf rather than unattached requester
        val seriesLoading = listOf(
            VodShelfState(subcategory = VodSubcategory.SERIES_TRENDING, isLoading = true),
        )
        assertEquals(
            HubContentEntryTarget.LoadingShelf(VodSubcategory.SERIES_TRENDING),
            resolveHubContentEntryTarget(
                shelves = seriesLoading,
                visibleShelfKeys = setOf("shelf:SERIES_TRENDING"),
                activeShelfSubcategory = VodSubcategory.SERIES_TRENDING,
            ),
        )

        // Empty shelf list -> falls back cleanly to HeaderFilter
        assertEquals(
            HubContentEntryTarget.HeaderFilter,
            resolveHubContentEntryTarget(
                shelves = emptyList(),
                visibleShelfKeys = emptySet(),
                activeShelfSubcategory = null,
            ),
        )
    }

    @Test
    fun viewModel_lazyLoadsShelves_paginatesIndependently_andRoundTripsSeeAll() = runBlocking {
        val trendingRequests = AtomicInteger(0)
        val netflixRequests = AtomicInteger(0)
        val discoverPageByProvider = mutableMapOf<String, MutableList<Int>>()

        val json = NexTVHttpClientFactory.createNexTVJson()
        val httpClient = NexTVHttpClientFactory.createHttpClient(
            engine = MockEngine { request ->
                val page = request.url.parameters["page"]?.toIntOrNull() ?: 1
                when (request.url.encodedPath) {
                    "/3/trending/movie/week" -> {
                        trendingRequests.incrementAndGet()
                        respondJson(
                            """{"page":$page,"total_pages":3,"results":[{"id":1,"title":"Trend One","release_date":"2026-01-01","vote_average":8.0}]}""",
                        )
                    }
                    "/3/discover/movie" -> {
                        val provider = request.url.parameters["with_watch_providers"]
                            ?: request.url.parameters["with_genres"]
                            ?: "default"
                        discoverPageByProvider.getOrPut(provider) { mutableListOf() }.add(page)
                        if (provider == "8") {
                            netflixRequests.incrementAndGet()
                            val body = if (page == 1) {
                                """{"page":1,"total_pages":3,"results":[{"id":10,"title":"Netflix One","release_date":"2026-12-01","vote_average":7.6}]}"""
                            } else {
                                // Includes duplicate id 10 to verify per-shelf dedup
                                """{"page":2,"total_pages":3,"results":[{"id":10,"title":"Netflix One Dup","release_date":"2026-12-01","vote_average":7.6},{"id":11,"title":"Netflix Two","release_date":"2026-12-02","vote_average":7.9}]}"""
                            }
                            respondJson(body)
                        } else {
                            respondJson(
                                """{"page":$page,"total_pages":2,"results":[{"id":${100 + provider.hashCode().rem(50).let { kotlin.math.abs(it) }},"title":"Provider $provider","release_date":"2025-05-05","vote_average":7.1}]}""",
                            )
                        }
                    }
                    else -> respond(content = "Not Found", status = HttpStatusCode.NotFound)
                }
            },
            json = json,
        )
        val tmdbClient = TmdbApiClient(
            baseUrl = "https://mock-tmdb.example.invalid/3",
            httpClient = httpClient,
            json = Json { ignoreUnknownKeys = true },
            etagCache = ETagCache(),
        )

        val viewModel = VodBrowseViewModel(
            tmdbApiClient = tmdbClient,
            vaultRepository = FakeShelfVaultRepository(VaultSecrets(tmdbApiKey = "mock_key")),
        )

        viewModel.initialize(VodCatalogKind.MOVIES)
        withTimeout(5_000L) {
            viewModel.uiState.first {
                it.shelves.firstOrNull()?.items?.singleOrNull()?.tmdbId == 1L
            }
        }
        assertEquals(7, viewModel.uiState.value.shelves.size)
        assertEquals(VodSubcategory.MOVIE_TRENDING, viewModel.uiState.value.shelves[0].subcategory)
        assertEquals(VodSubcategory.MOVIE_NETFLIX, viewModel.uiState.value.shelves[1].subcategory)
        assertEquals(VodSubcategory.MOVIE_HULU, viewModel.uiState.value.shelves[6].subcategory)
        assertEquals(1, trendingRequests.get())
        assertEquals(0, netflixRequests.get())

        // Trigger initial lazy shelf load (indices 0..2 only)
        viewModel.ensureShelvesLoadedAround(0)
        val afterInitialShelves = withTimeout(5_000L) {
            viewModel.uiState.first { state ->
                state.shelves.take(3).all { it.hasLoadedOnce && it.items.isNotEmpty() }
            }
        }
        assertEquals(1, netflixRequests.get())
        // Deeper provider shelf (index 6 Hulu) must remain unloaded
        assertFalse(afterInitialShelves.shelves[6].hasLoadedOnce)

        // Paginate Row 2 (Netflix) independently & verify dedup + Row 1 untouched
        viewModel.loadNextPageForShelf(VodSubcategory.MOVIE_NETFLIX)
        val afterRow2Page2 = withTimeout(5_000L) {
            viewModel.uiState.first { state ->
                val shelf = state.shelves.first { it.subcategory == VodSubcategory.MOVIE_NETFLIX }
                shelf.pagination.currentPage == 2 && shelf.items.size == 2
            }
        }
        val row1 = afterRow2Page2.shelves.first { it.subcategory == VodSubcategory.MOVIE_TRENDING }
        val row2 = afterRow2Page2.shelves.first { it.subcategory == VodSubcategory.MOVIE_NETFLIX }
        assertEquals(listOf("Trend One"), row1.items.map { it.title })
        assertEquals(listOf("Netflix One", "Netflix Two"), row2.items.map { it.title })
        assertEquals(2, netflixRequests.get())

        // Remember focused card in Row 2 -> open See All -> GRID -> exit See All -> SHELF_HUB
        viewModel.rememberFocusedShelfItem(VodSubcategory.MOVIE_NETFLIX, row2.items[1])
        viewModel.openSeeAll(VodSubcategory.MOVIE_NETFLIX)
        val seeAllState = withTimeout(5_000L) {
            viewModel.uiState.first { it.browseMode == VodBrowseMode.GRID }
        }
        assertEquals(VodSubcategory.MOVIE_NETFLIX, seeAllState.seeAllSubcategory)
        assertEquals(listOf("Netflix One", "Netflix Two"), seeAllState.items.map { it.title })

        viewModel.exitSeeAll()
        val returnedState = withTimeout(5_000L) {
            viewModel.uiState.first { it.browseMode == VodBrowseMode.SHELF_HUB }
        }
        assertEquals(
            VodSubcategory.MOVIE_NETFLIX to row2.items[1].mediaKey,
            returnedState.returnToShelfAfterGrid,
        )
        assertNull(returnedState.seeAllSubcategory)
    }

    private fun io.ktor.client.engine.mock.MockRequestHandleScope.respondJson(body: String) =
        respond(
            content = body,
            status = HttpStatusCode.OK,
            headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
        )

    private class FakeShelfVaultRepository(
        initialSecrets: VaultSecrets,
    ) : VaultRepository {
        private val secretsFlow = MutableStateFlow(initialSecrets)
        private val prefsFlow = MutableStateFlow(PlaybackPrefs())
        override val secrets: Flow<VaultSecrets> = secretsFlow
        override val playbackPrefs: Flow<PlaybackPrefs> = prefsFlow
        override suspend fun currentSecrets(): VaultSecrets = secretsFlow.value
        override suspend fun applyPairingUpdate(submission: PairingSubmission) = Unit
        override suspend fun updateXtreamSource(serverUrl: String, username: String, password: String) = Unit
        override suspend fun updateM3uSource(m3uUrl: String, xmltvUrl: String) = Unit
        override suspend fun clearIptvConfig() = Unit
        override suspend fun updateRealDebridToken(token: String) = Unit
        override suspend fun clearRealDebridToken() = Unit
        override suspend fun updateTmdbApiKey(apiKey: String) = Unit
        override suspend fun clearTmdbApiKey() = Unit
        override suspend fun addAddonManifestUrl(rawUrl: String) = Unit
        override suspend fun setAddonEnabled(addonId: String, enabled: Boolean) = Unit
        override suspend fun removeAddon(addonId: String, manifestUrl: String) = Unit
        override suspend fun updatePlaybackPrefs(transform: (PlaybackPrefs) -> PlaybackPrefs) = Unit
    }
}
