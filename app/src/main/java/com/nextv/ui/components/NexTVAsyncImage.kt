package com.nextv.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.LiveTv
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import coil3.compose.AsyncImagePainter
import com.nextv.ui.theme.NexTVSurfaceElevated
import com.nextv.ui.theme.NexTVTextSecondary

/**
 * TV-safe Coil 3 image container rendering dark placeholder/monogram art while loading or on error.
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun NexTVAsyncImage(
    url: String?,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop,
    filterQuality: FilterQuality = FilterQuality.Medium,
    fallbackIcon: ImageVector = Icons.Rounded.LiveTv,
    fallbackLabel: String? = null,
    containerColor: Color = NexTVSurfaceElevated,
) {
    val cleanUrl = url?.trim().takeIf { !it.isNullOrEmpty() }
    var imageLoaded by remember(cleanUrl) { mutableStateOf(false) }

    Box(
        modifier = modifier.background(containerColor),
        contentAlignment = Alignment.Center,
    ) {
        if (cleanUrl != null) {
            AsyncImage(
                model = cleanUrl,
                contentDescription = contentDescription,
                contentScale = contentScale,
                filterQuality = filterQuality,
                modifier = Modifier.fillMaxSize(),
                onState = { state ->
                    imageLoaded = state is AsyncImagePainter.State.Success
                },
            )
        }

        if (!imageLoaded) {
            val monogram = buildMonogram(fallbackLabel)
            if (monogram != null) {
                Text(
                    text = monogram,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = NexTVTextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Clip,
                    modifier = Modifier.padding(4.dp),
                )
            } else {
                Icon(
                    imageVector = fallbackIcon,
                    contentDescription = contentDescription,
                    tint = NexTVTextSecondary,
                    modifier = Modifier.size(24.dp),
                )
            }
        }
    }
}

private fun buildMonogram(label: String?): String? {
    val words = label
        ?.trim()
        ?.split(Regex("\\s+"))
        ?.filter { it.isNotEmpty() }
        .orEmpty()
    if (words.isEmpty()) return null
    return if (words.size == 1) {
        words[0].take(2).uppercase()
    } else {
        "${words[0].first()}${words[1].first()}".uppercase()
    }
}
