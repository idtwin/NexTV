package com.nextv.ui.components

import androidx.compose.foundation.Image
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.imageResource
import com.nextv.R

/**
 * Renders the density-matched Vigil prism emblem with [FilterQuality.High] (trilinear mipmapping)
 * so thin frosted-glass facets remain sharp across 720p/1080p TV viewing distances.
 */
@Composable
fun VigilEmblemImage(
    modifier: Modifier = Modifier,
    contentDescription: String? = null,
    alpha: Float = 1f,
) {
    val bitmap = ImageBitmap.imageResource(id = R.drawable.vigil_emblem)
    val painter = remember(bitmap) {
        BitmapPainter(bitmap, filterQuality = FilterQuality.High)
    }
    Image(
        painter = painter,
        contentDescription = contentDescription,
        contentScale = ContentScale.Fit,
        alpha = alpha,
        modifier = modifier,
    )
}
