package com.nextv.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import coil3.request.ImageRequest
import coil3.request.allowRgb565
import coil3.request.crossfade
import coil3.size.Precision
import com.nextv.data.metadata.TmdbImageUrls

/**
 * Builds a bounded native-1080p Coil [ImageRequest] for full-screen backdrops.
 * Upgrades TMDB backdrop URLs (`w300`/`w780`/`w1280`) to `original`, decodes in
 * 32-bit ARGB_8888 (preventing dark-shadow banding), and disables Coil crossfade
 * so outer Compose `Crossfade` layers never wash out.
 */
@Composable
fun rememberHdBackdropImageRequest(url: String?): ImageRequest? {
    val context = LocalContext.current
    val upgradedUrl = remember(url) { TmdbImageUrls.upgradeBackdropUrl(url) }
    return remember(context, upgradedUrl) {
        upgradedUrl?.let { target ->
            ImageRequest.Builder(context)
                .data(target)
                .size(1920, 1080)
                .precision(Precision.INEXACT)
                .allowRgb565(false)
                .crossfade(false)
                .build()
        }
    }
}
