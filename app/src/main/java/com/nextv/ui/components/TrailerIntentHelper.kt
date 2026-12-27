package com.nextv.ui.components

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri

/**
 * Launches a YouTube trailer via the native YouTube TV/mobile scheme with HTTPS fallback.
 * Surfaces a concise message via [onUnavailable] when no compatible viewer app is installed.
 */
fun launchYouTubeTrailer(
    context: Context,
    youtubeKey: String,
    onUnavailable: (String) -> Unit,
) {
    val cleanKey = youtubeKey.trim()
    if (cleanKey.isEmpty()) {
        onUnavailable("Trailer unavailable.")
        return
    }

    val newTaskFlag = if (context is Activity) 0 else Intent.FLAG_ACTIVITY_NEW_TASK
    val appIntent = Intent(Intent.ACTION_VIEW, Uri.parse("vnd.youtube:$cleanKey")).apply {
        if (newTaskFlag != 0) addFlags(newTaskFlag)
    }
    val launchedApp = runCatching {
        context.startActivity(appIntent)
        true
    }.getOrDefault(false)
    if (launchedApp) return

    val webIntent = Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/watch?v=$cleanKey")).apply {
        if (newTaskFlag != 0) addFlags(newTaskFlag)
    }
    val launchedWeb = runCatching {
        context.startActivity(webIntent)
        true
    }.getOrDefault(false)
    if (!launchedWeb) {
        onUnavailable("No YouTube or browser app installed to play trailers.")
    }
}
