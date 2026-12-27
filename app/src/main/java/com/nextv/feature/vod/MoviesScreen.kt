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
    onOpenVodDetailWithPicker: (tmdbId: Long, mediaType: String) -> Unit = onOpenVodDetail,
    onOpenStremioVodDetail: (stremioId: String, mediaType: String, addonId: String?) -> Unit = { _, _, _ -> },
    onOpenStremioVodDetailWithPicker: (stremioId: String, mediaType: String, addonId: String?) -> Unit = onOpenStremioVodDetail,
    onLaunchPlayback: (PlaybackRequest) -> Unit = {},
) {
    VodBrowseScreen(
        kind = VodCatalogKind.MOVIES,
        contentFocusRequester = contentFocusRequester,
        railFocusRequester = railFocusRequester,
        onOpenSettings = onOpenSettings,
        onOpenVodDetail = onOpenVodDetail,
        onOpenVodDetailWithPicker = onOpenVodDetailWithPicker,
        onOpenStremioVodDetail = onOpenStremioVodDetail,
        onOpenStremioVodDetailWithPicker = onOpenStremioVodDetailWithPicker,
        onLaunchPlayback = onLaunchPlayback,
    )
}
