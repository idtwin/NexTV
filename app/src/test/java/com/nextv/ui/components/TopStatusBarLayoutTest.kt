package com.nextv.ui.components

import androidx.compose.ui.unit.dp
import com.nextv.core.model.DebridStatus
import com.nextv.core.model.IptvStatus
import com.nextv.core.model.NetworkTransport
import com.nextv.core.model.SystemStatus
import com.nextv.feature.vod.DetailFocusedAction
import com.nextv.feature.vod.resolveDetailActionHint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TopStatusBarLayoutTest {

    @Test
    fun endClearance_reservesExtraSpaceForUpdatePillOrServiceError() {
        val healthy = SystemStatus(
            networkTransport = NetworkTransport.WIFI,
            iptvStatus = IptvStatus.CONNECTED,
            debridStatus = DebridStatus.PREMIUM_ONLINE,
        )
        assertEquals(
            TopStatusBarLayout.DEFAULT_END_CLEARANCE_DP,
            TopStatusBarLayout.endClearanceDp(healthy, updateVersionLabel = null),
        )
        assertEquals(
            TopStatusBarLayout.EXTRA_BADGE_END_CLEARANCE_DP,
            TopStatusBarLayout.endClearanceDp(healthy, updateVersionLabel = "0.2.3"),
        )
        assertEquals(
            188.dp,
            TopStatusBarLayout.headerEndPaddingDp(
                clearanceDp = TopStatusBarLayout.endClearanceDp(healthy, updateVersionLabel = "0.2.3"),
                parentEndPaddingDp = 20.dp,
            ),
        )
        assertEquals(
            88.dp,
            TopStatusBarLayout.headerEndPaddingDp(
                clearanceDp = TopStatusBarLayout.endClearanceDp(healthy, updateVersionLabel = null),
                parentEndPaddingDp = 20.dp,
            ),
        )

        val offline = healthy.copy(networkTransport = NetworkTransport.OFFLINE)
        assertEquals("Offline", TopStatusBarLayout.resolveErrorLabel(offline))
        assertEquals(
            TopStatusBarLayout.EXTRA_BADGE_END_CLEARANCE_DP,
            TopStatusBarLayout.endClearanceDp(offline, updateVersionLabel = null),
        )
    }

    @Test
    fun resolveDetailActionHint_updatesDynamicallyWithWatchlistFavoriteAndWatchedState() {
        assertNull(
            resolveDetailActionHint(
                focusedAction = null,
                isSeries = true,
                isInWatchlist = false,
                isFavorited = false,
            ),
        )
        assertEquals(
            "Add Series to Watchlist",
            resolveDetailActionHint(
                focusedAction = DetailFocusedAction.WATCHLIST,
                isSeries = true,
                isInWatchlist = false,
                isFavorited = false,
            ),
        )
        assertEquals(
            "Remove Series from Watchlist",
            resolveDetailActionHint(
                focusedAction = DetailFocusedAction.WATCHLIST,
                isSeries = true,
                isInWatchlist = true,
                isFavorited = false,
            ),
        )
        assertEquals(
            "Add to Watchlist",
            resolveDetailActionHint(
                focusedAction = DetailFocusedAction.WATCHLIST,
                isSeries = false,
                isInWatchlist = false,
                isFavorited = false,
            ),
        )
        assertEquals(
            "Remove from Watchlist",
            resolveDetailActionHint(
                focusedAction = DetailFocusedAction.WATCHLIST,
                isSeries = false,
                isInWatchlist = true,
                isFavorited = false,
            ),
        )
        assertEquals(
            "Favorite",
            resolveDetailActionHint(
                focusedAction = DetailFocusedAction.FAVORITE,
                isSeries = true,
                isInWatchlist = true,
                isFavorited = false,
            ),
        )
        assertEquals(
            "Favorited",
            resolveDetailActionHint(
                focusedAction = DetailFocusedAction.FAVORITE,
                isSeries = true,
                isInWatchlist = true,
                isFavorited = true,
            ),
        )
    }
}
