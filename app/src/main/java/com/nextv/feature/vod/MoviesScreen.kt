package com.nextv.feature.vod

import androidx.compose.runtime.Composable
import androidx.compose.ui.focus.FocusRequester
import com.nextv.player.PlaybackRequest

@Composable
fun MoviesScreen(
    contentFocusRequester: FocusRequester,
    railFocusRequester: FocusRequester,
    onOpenSettings: () -> Unit,
    onOpenVodDetail: (tmdbId: Long, mediaType: String) -> Unit,
    onOpenStremioVodDetail: (stremioId: String, mediaType: String, addonId: String?) -> Unit = { _, _, _ -> },
    onLaunchPlayback: (PlaybackRequest) -> Unit = {},
) {
    VodBrowseScreen(
        kind = VodCatalogKind.MOVIES,
        contentFocusRequester = contentFocusRequester,
        railFocusRequester = railFocusRequester,
        onOpenSettings = onOpenSettings,
        onOpenVodDetail = onOpenVodDetail,
        onOpenStremioVodDetail = onOpenStremioVodDetail,
        onLaunchPlayback = onLaunchPlayback,
    )
}
