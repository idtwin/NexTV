package com.nextv.player

import com.nextv.core.crypto.SecretMasker
import com.nextv.data.debrid.DebridCandidate

data class SubtitleTrackOption(
    val url: String,
    val language: String,
    val label: String,
    val mimeType: String? = null,
    val addonName: String? = null,
)

data class NextEpisodeHint(
    val tmdbId: Long,
    val imdbId: String?,
    val seasonNumber: Int,
    val episodeNumber: Int,
    val episodeTitle: String,
    val backdropUrl: String? = null,
    val streamTitle: String,
    val seriesTitle: String = "",
    val posterUrl: String? = null,
    val clearLogoUrl: String? = null,
    val remainingEpisodesInSeason: List<NextEpisodeHint> = emptyList(),
)

/**
 * Playable media handoff contract shared between NexTV UI surfaces and the Media3 player.
 */
sealed interface PlaybackRequest {
    data class LiveChannel(
        val channelId: Long,
        val streamUrl: String,
        val channelName: String,
        val logoUrl: String? = null,
        val currentProgramTitle: String? = null,
        val categoryId: Long? = null,
        val channelIdsOrder: List<Long> = emptyList(),
        val customGroupId: String? = null,
    ) : PlaybackRequest

    data class VodStream(
        val mediaKey: String,
        val title: String,
        val streamUrl: String,
        val posterUrl: String? = null,
        val backdropUrl: String? = null,
        val clearLogoUrl: String? = null,
        val tmdbId: Long? = null,
        val imdbId: String? = null,
        val seasonNumber: Int? = null,
        val episodeNumber: Int? = null,
        val resumePositionMs: Long = 0L,
        val mediaType: String = "movie",
        val fallbackCandidates: List<DebridCandidate> = emptyList(),
        val externalSubtitles: List<SubtitleTrackOption> = emptyList(),
        val nextEpisodeHint: NextEpisodeHint? = null,
    ) : PlaybackRequest
}

fun PlaybackRequest.targetStreamUrl(): String = when (this) {
    is PlaybackRequest.LiveChannel -> streamUrl
    is PlaybackRequest.VodStream -> streamUrl
}

fun PlaybackRequest.maskedTargetSummary(): String {
    val clean = targetStreamUrl().trim()
    return if (clean.isEmpty()) {
        "Stream URL not yet resolved"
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
