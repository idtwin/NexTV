package com.nextv.feature.vod

import com.nextv.data.metadata.TmdbApiClient
import com.nextv.data.metadata.TmdbDiscoverQuery
import com.nextv.core.network.ETagCache
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VodPaginationAndSubcategoriesTest {

    private fun sampleItem(
        tmdbId: Long,
        mediaType: String = "movie",
        title: String = "Title $tmdbId",
        yearLabel: String? = "2024",
        explicitMediaKey: String? = null,
    ): VodPosterItem = VodPosterItem(
        tmdbId = tmdbId,
        mediaType = mediaType,
        title = title,
        posterUrl = null,
        backdropUrl = null,
        yearLabel = yearLabel,
        ratingLabel = "★ 7.5",
        rawRating = 7.5,
        explicitMediaKey = explicitMediaKey,
    )

    @Test
    fun paginationState_capsAtMaxPages_andStopsOnError() {
        val initial = VodPaginationState(
            currentPage = 1,
            totalPages = 42,
            supportsPaging = true,
        )
        assertEquals(VOD_MAX_TMDB_PAGES, initial.effectiveTotalPages)
        assertTrue(initial.hasMorePages)
        assertTrue(initial.canLoadMore)

        val atCap = initial.copy(currentPage = VOD_MAX_TMDB_PAGES)
        assertFalse(atCap.hasMorePages)
        assertFalse(atCap.canLoadMore)

        val loading = initial.copy(isLoadingMore = true)
        assertFalse(loading.canLoadMore)

        val errored = initial.copy(loadMoreError = "Timeout")
        assertFalse(errored.canLoadMore)

        val nonPaging = initial.copy(supportsPaging = false)
        assertFalse(nonPaging.hasMorePages)
        assertFalse(nonPaging.canLoadMore)
    }

    @Test
    fun shouldPrefetchNextPage_triggersOnlyNearBottomWhenIdle() {
        val paging = VodPaginationState(
            currentPage = 1,
            totalPages = 5,
            supportsPaging = true,
        )
        assertFalse(
            shouldPrefetchNextPage(
                lastVisibleItemIndex = 4,
                totalItemCount = 20,
                isLoading = false,
                pagination = paging,
                thresholdItems = 10,
            ),
        )
        assertTrue(
            shouldPrefetchNextPage(
                lastVisibleItemIndex = 10,
                totalItemCount = 20,
                isLoading = false,
                pagination = paging,
                thresholdItems = 10,
            ),
        )
        assertFalse(
            shouldPrefetchNextPage(
                lastVisibleItemIndex = 18,
                totalItemCount = 20,
                isLoading = true,
                pagination = paging,
                thresholdItems = 10,
            ),
        )
        assertFalse(
            shouldPrefetchNextPage(
                lastVisibleItemIndex = 18,
                totalItemCount = 20,
                isLoading = false,
                pagination = paging.copy(loadMoreError = "Network error"),
                thresholdItems = 10,
            ),
        )
    }

    @Test
    fun mergePaginatedVodItems_deduplicatesAndPreservesOrder() {
        val existing = listOf(
            sampleItem(101L, "movie", "First"),
            sampleItem(102L, "movie", "Second"),
        )
        val incoming = listOf(
            sampleItem(102L, "movie", "Second Duplicate"),
            sampleItem(101L, "movie", "First Duplicate Key", explicitMediaKey = "alt:movie:101"),
            sampleItem(103L, "movie", "Third"),
            sampleItem(104L, "tv", "TV Show"),
            sampleItem(104L, "tv", "TV Duplicate"),
        )
        val merged = mergePaginatedVodItems(existing, incoming)
        assertEquals(listOf("First", "Second", "Third", "TV Show"), merged.map { it.title })
    }

    @Test
    fun subcategories_haveExpectedCountsAndDefaults() {
        val movies = VodSubcategory.forKind(VodCatalogKind.MOVIES)
        val series = VodSubcategory.forKind(VodCatalogKind.SERIES)
        assertEquals(10, movies.size)
        assertEquals(9, series.size)
        assertEquals(VodSubcategory.MOVIE_TRENDING, VodSubcategory.defaultFor(VodCatalogKind.MOVIES))
        assertEquals(VodSubcategory.SERIES_TRENDING, VodSubcategory.defaultFor(VodCatalogKind.SERIES))
        assertTrue(VodSubcategory.MOVIE_TRENDING.isDefaultForKind(VodCatalogKind.MOVIES))
        assertFalse(VodSubcategory.MOVIE_HORROR.isDefaultForKind(VodCatalogKind.MOVIES))
        assertEquals(2, VodSubcategory.SERIES_LIMITED.tvType)
    }

    @Test
    fun decadeFacet_matchesYearBoundsCorrectly() {
        assertTrue(VodDecadeFacet.ALL.matchesYear("1955"))
        assertTrue(VodDecadeFacet.ALL.matchesYear(null))
        assertTrue(VodDecadeFacet.DECADE_2020S.matchesYear("2024"))
        assertTrue(VodDecadeFacet.DECADE_2020S.matchesYear("2021-2023"))
        assertFalse(VodDecadeFacet.DECADE_2020S.matchesYear("2019"))
        assertTrue(VodDecadeFacet.DECADE_1990S.matchesYear("1994"))
        assertFalse(VodDecadeFacet.DECADE_1990S.matchesYear("2000"))
        assertTrue(VodDecadeFacet.CLASSICS_PRE_1990.matchesYear("1982"))
        assertFalse(VodDecadeFacet.CLASSICS_PRE_1990.matchesYear("1990"))
        assertFalse(VodDecadeFacet.DECADE_2010S.matchesYear("TBD"))
    }

    @Test
    fun filterState_tracksNonDefaultSubcategoryNetworkAndDecade() {
        val defaultMovies = VodFilterState()
        assertTrue(defaultMovies.isDefault)
        assertEquals(0, defaultMovies.activeFilterCount(includeMediaFilter = false))

        val defaultExplicit = VodFilterState(subcategory = VodSubcategory.MOVIE_TRENDING)
        assertTrue(defaultExplicit.isDefault)
        assertEquals(0, defaultExplicit.activeFilterCount(includeMediaFilter = false))

        val custom = VodFilterState(
            subcategory = VodSubcategory.SERIES_LIMITED,
            network = VodNetworkFacet.HBO_MAX,
            decade = VodDecadeFacet.DECADE_2010S,
        )
        assertFalse(custom.isDefault)
        assertEquals(3, custom.activeFilterCount(includeMediaFilter = false))
        val summary = custom.summaryLabel(includeMediaFilter = false)
        assertTrue(summary.contains("Limited Series"))
        assertTrue(summary.contains("HBO / Max"))
        assertTrue(summary.contains("2010s"))
    }

    @Test
    fun buildDiscoverParams_emitsNetworkWatchProviderDecadeAirDateAndTvType() {
        val mockEngine = MockEngine {
            respond(
                content = "{}",
                status = HttpStatusCode.OK,
                headers = headersOf(HttpHeaders.ContentType, "application/json"),
            )
        }
        val client = TmdbApiClient(
            baseUrl = "https://api.themoviedb.org/3",
            httpClient = HttpClient(mockEngine),
            json = Json { ignoreUnknownKeys = true },
            etagCache = ETagCache(),
        )
        val tvParams = client.buildDiscoverParams(
            query = TmdbDiscoverQuery(
                sortBy = "popularity.desc",
                orGenreIds = listOf(80, 9648),
                releaseDateGte = "2010-01-01",
                releaseDateLte = "2019-12-31",
                airDateGte = "2026-12-29",
                airDateLte = "2026-12-29",
                networkIds = listOf(49, 3186),
                tvType = 2,
                page = 3,
            ),
            releaseDateGteParam = "first_air_date.gte",
            releaseDateLteParam = "first_air_date.lte",
        )
        assertEquals("3", tvParams["page"])
        assertEquals("80|9648", tvParams["with_genres"])
        assertEquals("2010-01-01", tvParams["first_air_date.gte"])
        assertEquals("2019-12-31", tvParams["first_air_date.lte"])
        assertEquals("2026-12-29", tvParams["air_date.gte"])
        assertEquals("2026-12-29", tvParams["air_date.lte"])
        assertEquals("49|3186", tvParams["with_networks"])
        assertEquals("2", tvParams["with_type"])

        val movieParams = client.buildDiscoverParams(
            query = TmdbDiscoverQuery(
                watchProviderIds = listOf(1899),
                releaseDateGte = "2020-01-01",
                releaseDateLte = "2029-12-31",
                page = 2,
            ),
            releaseDateGteParam = "primary_release_date.gte",
            releaseDateLteParam = "primary_release_date.lte",
        )
        assertEquals("2", movieParams["page"])
        assertEquals("1899", movieParams["with_watch_providers"])
        assertEquals("US", movieParams["watch_region"])
        assertEquals("2020-01-01", movieParams["primary_release_date.gte"])
        assertEquals("2029-12-31", movieParams["primary_release_date.lte"])
    }
}
