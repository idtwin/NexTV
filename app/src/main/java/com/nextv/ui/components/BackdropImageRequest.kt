package com.nextv.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import coil3.request.allowHardware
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

/**
 * Builds a bounded 1280x720 Coil [ImageRequest] for browse-hub hero backdrops.
 * Keeps TMDB URLs capped at `w1280` (downgrading `/original/` to `/w1280/` if present),
 * uses hardware bitmaps and stable cache keys for fast low-RAM TV scrolling.
 */
@Composable
fun rememberBrowseBackdropImageRequest(url: String?): ImageRequest? {
    val context = LocalContext.current
    val normalized = remember(url) { normalizeBrowseBackdropUrl(url) }
    return remember(context, normalized) {
        normalized?.let { target ->
            ImageRequest.Builder(context)
                .data(target)
                .size(1280, 720)
                .precision(Precision.INEXACT)
                .allowHardware(true)
                .allowRgb565(false)
                .memoryCachePolicy(CachePolicy.ENABLED)
                .diskCachePolicy(CachePolicy.ENABLED)
                .memoryCacheKey("browse_backdrop:$target")
                .diskCacheKey("browse_backdrop:$target")
                .crossfade(false)
                .build()
        }
    }
}

/**
 * Builds a bounded thumbnail Coil [ImageRequest] sized strictly to rendered poster cards
 * (~240x360 px by default), preventing full-resolution TMDB `original` decodes in scrolling rows.
 */
@Composable
fun rememberPosterThumbnailImageRequest(
    url: String?,
    widthPx: Int = 240,
    heightPx: Int = 360,
): ImageRequest? {
    val context = LocalContext.current
    val normalized = remember(url) { normalizePosterThumbnailUrl(url) }
    return remember(context, normalized, widthPx, heightPx) {
        normalized?.let { target ->
            ImageRequest.Builder(context)
                .data(target)
                .size(widthPx, heightPx)
                .precision(Precision.INEXACT)
                .allowHardware(true)
                .memoryCachePolicy(CachePolicy.ENABLED)
                .diskCachePolicy(CachePolicy.ENABLED)
                .memoryCacheKey("poster:${widthPx}x${heightPx}:$target")
                .diskCacheKey(target)
                .crossfade(false)
                .build()
        }
    }
}

/**
 * Builds a bounded Coil [ImageRequest] for spotlight clearlogo PNGs.
 */
@Composable
fun rememberClearLogoImageRequest(
    url: String?,
    widthPx: Int = 600,
    heightPx: Int = 120,
): ImageRequest? {
    val context = LocalContext.current
    val clean = remember(url) {
        url?.trim()?.takeIf { it.isNotEmpty() && !it.equals("null", ignoreCase = true) }
    }
    return remember(context, clean, widthPx, heightPx) {
        clean?.let { target ->
            ImageRequest.Builder(context)
                .data(target)
                .size(widthPx, heightPx)
                .precision(Precision.INEXACT)
                .allowHardware(true)
                .memoryCachePolicy(CachePolicy.ENABLED)
                .diskCachePolicy(CachePolicy.ENABLED)
                .memoryCacheKey("logo:${widthPx}x${heightPx}:$target")
                .diskCacheKey(target)
                .crossfade(false)
                .build()
        }
    }
}

private fun normalizeBrowseBackdropUrl(url: String?): String? {
    val trimmed = url?.trim().orEmpty()
    if (trimmed.isEmpty() || trimmed.equals("null", ignoreCase = true)) return null
    return trimmed.replace("image.tmdb.org/t/p/original/", "image.tmdb.org/t/p/w1280/")
}

private fun normalizePosterThumbnailUrl(url: String?): String? {
    val trimmed = url?.trim().orEmpty()
    if (trimmed.isEmpty() || trimmed.equals("null", ignoreCase = true)) return null
    return trimmed.replace("image.tmdb.org/t/p/original/", "image.tmdb.org/t/p/w342/")
}
