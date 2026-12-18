package com.nextv.player

import com.nextv.core.crypto.SecretMasker

/**
 * Playable media handoff contract shared between Phase 5 UI surfaces and the Phase 6 Media3 player.
 */
sealed interface PlaybackRequest {
    data class LiveChannel(
        val channelId: Long,
        val streamUrl: String,
        val channelName: String,
        val logoUrl: String? = null,
        val currentProgramTitle: String? = null,
    ) : PlaybackRequest

    data class VodStream(
        val mediaKey: String,
        val title: String,
        val streamUrl: String,
        val posterUrl: String? = null,
        val backdropUrl: String? = null,
        val resumePositionMs: Long = 0L,
    ) : PlaybackRequest
}

fun PlaybackRequest.targetStreamUrl(): String = when (this) {
    is PlaybackRequest.LiveChannel -> streamUrl
    is PlaybackRequest.VodStream -> streamUrl
}

fun PlaybackRequest.maskedTargetSummary(): String {
    val clean = targetStreamUrl().trim()
    return if (clean.isEmpty()) {
        "Resolved via BYO add-ons + Real-Debrid in Phase 5B"
    } else {
        SecretMasker.maskUrlForDisplay(clean)
    }
}

fun inferStreamFormat(streamUrl: String): String {
    val clean = streamUrl.trim().substringBefore('?').substringBefore('#').lowercase()
    if (clean.isEmpty()) return "Pending Stream (Phase 5B)"
    return when {
        clean.endsWith(".m3u8") -> "HLS"
        clean.endsWith(".ts") -> "MPEG-TS"
        clean.endsWith(".mpd") -> "DASH"
        clean.endsWith(".mkv") -> "MKV"
        clean.endsWith(".mp4") -> "MP4"
        else -> "HTTP Stream"
    }
}

fun formatDurationMs(durationMs: Long): String {
    val totalSeconds = (durationMs.coerceAtLeast(0L) / 1_000L)
    val hours = totalSeconds / 3_600L
    val minutes = (totalSeconds % 3_600L) / 60L
    val seconds = totalSeconds % 60L
    return if (hours > 0L) {
        "%d:%02d:%02d".format(hours, minutes, seconds)
    } else {
        "%02d:%02d".format(minutes, seconds)
    }
}
