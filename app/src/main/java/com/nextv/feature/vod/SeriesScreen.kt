package com.nextv.feature.vod

import androidx.compose.runtime.Composable
import androidx.compose.ui.focus.FocusRequester

@Composable
fun SeriesScreen(
    contentFocusRequester: FocusRequester,
    railFocusRequester: FocusRequester,
    onOpenSettings: () -> Unit,
    onOpenVodDetail: (tmdbId: Long, mediaType: String) -> Unit,
) {
    VodBrowseScreen(
        kind = VodCatalogKind.SERIES,
        contentFocusRequester = contentFocusRequester,
        railFocusRequester = railFocusRequester,
        onOpenSettings = onOpenSettings,
        onOpenVodDetail = onOpenVodDetail,
    )
}
