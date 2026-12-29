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
 * Shared decode target dimensions ensuring crisp 1:1 poster, backdrop, and clearlogo clarity
 * on 1080p/4K Android TV displays without unnecessary uncompressed RAM spikes.
 */
object BackdropImageDefaults {
    const val POSTER_WIDTH_PX = 342
    const val POSTER_HEIGHT_PX = 513
    const val BROWSE_BACKDROP_WIDTH_PX = 1920
    const val BROWSE_BACKDROP_HEIGHT_PX = 1080
    const val CLEAR_LOGO_WIDTH_PX = 800
    const val CLEAR_LOGO_HEIGHT_PX = 200
}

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
                .size(
                    BackdropImageDefaults.BROWSE_BACKDROP_WIDTH_PX,
                    BackdropImageDefaults.BROWSE_BACKDROP_HEIGHT_PX,
                )
                .precision(Precision.INEXACT)
                .allowHardware(true)
                .allowRgb565(false)
                .memoryCachePolicy(CachePolicy.ENABLED)
                .diskCachePolicy(CachePolicy.ENABLED)
                .crossfade(false)
                .build()
        }
    }
}

/**
 * Builds a bounded 1920x1080 Coil [ImageRequest] for browse-hub hero backdrops.
 * Prefers TMDB `/original/` downsampled cleanly by Coil to native 1080p HD,
 * using hardware bitmaps and stable cache keys for crisp 1080p/4K TV clarity.
 */
@Composable
fun rememberBrowseBackdropImageRequest(url: String?): ImageRequest? {
    val context = LocalContext.current
    val normalized = remember(url) { normalizeBrowseBackdropUrl(url) }
    return remember(context, normalized) {
        normalized?.let { target ->
            ImageRequest.Builder(context)
                .data(target)
                .size(
                    BackdropImageDefaults.BROWSE_BACKDROP_WIDTH_PX,
                    BackdropImageDefaults.BROWSE_BACKDROP_HEIGHT_PX,
                )
                .precision(Precision.INEXACT)
                .allowHardware(true)
                .allowRgb565(false)
                .memoryCachePolicy(CachePolicy.ENABLED)
                .diskCachePolicy(CachePolicy.ENABLED)
                .memoryCacheKey("browse_backdrop_hd:$target")
                .diskCacheKey("browse_backdrop_hd:$target")
                .crossfade(false)
                .build()
        }
    }
}

/**
 * Builds a bounded thumbnail Coil [ImageRequest] sized 1:1 to TMDB `/w342/` posters
 * (`342x513` px by default), preventing 1080p TVs from upscaling posters by 20–25%.
 */
@Composable
fun rememberPosterThumbnailImageRequest(
    url: String?,
    widthPx: Int = BackdropImageDefaults.POSTER_WIDTH_PX,
    heightPx: Int = BackdropImageDefaults.POSTER_HEIGHT_PX,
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
 * Builds a bounded Coil [ImageRequest] for spotlight clearlogo PNGs (`800x200`).
 */
@Composable
fun rememberClearLogoImageRequest(
    url: String?,
    widthPx: Int = BackdropImageDefaults.CLEAR_LOGO_WIDTH_PX,
    heightPx: Int = BackdropImageDefaults.CLEAR_LOGO_HEIGHT_PX,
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

internal fun normalizeBrowseBackdropUrl(url: String?): String? =
    TmdbImageUrls.upgradeBackdropUrl(url)

internal fun normalizePosterThumbnailUrl(url: String?): String? {
    val trimmed = url?.trim().orEmpty()
    if (trimmed.isEmpty() || trimmed.equals("null", ignoreCase = true)) return null
    return trimmed.replace("image.tmdb.org/t/p/original/", "image.tmdb.org/t/p/w342/")
}
