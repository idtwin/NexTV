package com.nextv.feature.vod

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.focus.FocusRequester
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import com.nextv.player.PlaybackRequest

@Composable
fun SeriesScreen(
    contentFocusRequester: FocusRequester,
    railFocusRequester: FocusRequester,
    onOpenSettings: () -> Unit,
    onOpenVodDetail: (tmdbId: Long, mediaType: String) -> Unit,
    onOpenVodDetailWithPicker: (tmdbId: Long, mediaType: String) -> Unit = onOpenVodDetail,
    onOpenStremioVodDetail: (stremioId: String, mediaType: String, addonId: String?) -> Unit = { _, _, _ -> },
    onOpenStremioVodDetailWithPicker: (stremioId: String, mediaType: String, addonId: String?) -> Unit = onOpenStremioVodDetail,
    onLaunchPlayback: (PlaybackRequest) -> Unit = {},
    viewModel: VodBrowseViewModel = hiltViewModel(),
) {
    remember(viewModel) {
        viewModel.initialize(VodCatalogKind.SERIES)
        true
    }
    VodBrowseScreen(
        kind = VodCatalogKind.SERIES,
        contentFocusRequester = contentFocusRequester,
        railFocusRequester = railFocusRequester,
        onOpenSettings = onOpenSettings,
        onOpenVodDetail = onOpenVodDetail,
        onOpenVodDetailWithPicker = onOpenVodDetailWithPicker,
        onOpenStremioVodDetail = onOpenStremioVodDetail,
        onOpenStremioVodDetailWithPicker = onOpenStremioVodDetailWithPicker,
        onLaunchPlayback = onLaunchPlayback,
        viewModel = viewModel,
    )
}
