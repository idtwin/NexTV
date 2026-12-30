package com.nextv.player

import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Formats a concise, pill-free typographic technical specifications line for the player HUD
 * (e.g., `4K HDR10  •  EAC3 5.1  •  18.4 Mbps` or `1080p HEVC  •  AAC 2.0`).
 * Gracefully omits any field that Media3 does not report for the active stream.
 */
@UnstableApi
object StreamSpecsFormatter {
    const val SEPARATOR = "  •  "
    const val LIVE_SEPARATOR = " · "

    /**
     * Formats real decoded Media3 Live TV stream telemetry (e.g., `1080p · 60fps`,
     * `1080p · 50fps · 5.1`, or `720p · 50fps · 5.1`), skipping bogus `<= 0` frame rates.
     */
    fun formatLiveStreamBadgeFromTracks(
        tracks: Tracks,
        fallbackVideoFormat: Format? = null,
        fallbackAudioFormat: Format? = null,
        videoWidth: Int = 0,
        videoHeight: Int = 0,
    ): String? {
        val (selectedVideo, selectedAudio) = findSelectedVideoAndAudio(tracks)
        return formatLiveStreamBadge(
            videoFormat = selectedVideo ?: fallbackVideoFormat,
            audioFormat = selectedAudio ?: fallbackAudioFormat,
            videoWidth = videoWidth,
            videoHeight = videoHeight,
        )
    }

    fun formatLiveStreamBadge(
        videoFormat: Format?,
        audioFormat: Format?,
        videoWidth: Int = 0,
        videoHeight: Int = 0,
    ): String? {
        val width = videoFormat?.width?.takeIf { it > 0 } ?: videoWidth.takeIf { it > 0 } ?: 0
        val height = videoFormat?.height?.takeIf { it > 0 } ?: videoHeight.takeIf { it > 0 } ?: 0
        val resolution = formatResolution(width, height)
        val rawFps = videoFormat?.frameRate ?: Format.NO_VALUE.toFloat()
        val fpsLabel = if (rawFps.isFinite() && rawFps > 0f && rawFps <= 240f) {
            rawFps.roundToInt().takeIf { it > 0 }?.let { "${it}fps" }
        } else {
            null
        }
        val surroundChannels = audioFormat?.let { format ->
            when {
                format.channelCount >= 8 -> "7.1"
                format.channelCount >= 6 -> "5.1"
                else -> null
            }
        }
        val parts = buildList {
            if (resolution != null) add(resolution)
            if (fpsLabel != null) add(fpsLabel)
            if (surroundChannels != null) {
                add(surroundChannels)
            } else if (isEmpty() && audioFormat != null) {
                formatAudioSegment(audioFormat)?.let(::add)
            }
        }
        return parts.takeIf { it.isNotEmpty() }?.joinToString(LIVE_SEPARATOR)
    }

    fun formatFromTracks(
        tracks: Tracks,
        fallbackVideoFormat: Format? = null,
        fallbackAudioFormat: Format? = null,
        videoWidth: Int = 0,
        videoHeight: Int = 0,
    ): String? {
        val (selectedVideo, selectedAudio) = findSelectedVideoAndAudio(tracks)
        return format(
            videoFormat = selectedVideo ?: fallbackVideoFormat,
            audioFormat = selectedAudio ?: fallbackAudioFormat,
            videoWidth = videoWidth,
            videoHeight = videoHeight,
        )
    }

    private fun findSelectedVideoAndAudio(tracks: Tracks): Pair<Format?, Format?> {
        var selectedVideo: Format? = null
        var selectedAudio: Format? = null
        tracks.groups.forEach { group ->
            when (group.type) {
                C.TRACK_TYPE_VIDEO -> if (selectedVideo == null) {
                    for (i in 0 until group.length) {
                        if (group.isTrackSelected(i)) {
                            selectedVideo = group.getTrackFormat(i)
                            break
                        }
                    }
                }
                C.TRACK_TYPE_AUDIO -> if (selectedAudio == null) {
                    for (i in 0 until group.length) {
                        if (group.isTrackSelected(i)) {
                            selectedAudio = group.getTrackFormat(i)
                            break
                        }
                    }
                }
            }
        }
        return selectedVideo to selectedAudio
    }

    fun format(
        videoFormat: Format?,
        audioFormat: Format?,
        videoWidth: Int = 0,
        videoHeight: Int = 0,
    ): String? {
        val segments = mutableListOf<String>()

        formatVideoSegment(
            videoFormat = videoFormat,
            fallbackWidth = videoWidth,
            fallbackHeight = videoHeight,
        )?.let(segments::add)

        formatAudioSegment(audioFormat)?.let(segments::add)

        val bitrateBps = effectiveBitrate(videoFormat) ?: effectiveBitrate(audioFormat)
        bitrateBps?.let(::formatBitrate)?.let(segments::add)

        return segments.takeIf { it.isNotEmpty() }?.joinToString(SEPARATOR)
    }

    private fun formatVideoSegment(
        videoFormat: Format?,
        fallbackWidth: Int,
        fallbackHeight: Int,
    ): String? {
        val width = videoFormat?.width?.takeIf { it > 0 } ?: fallbackWidth.takeIf { it > 0 } ?: 0
        val height = videoFormat?.height?.takeIf { it > 0 } ?: fallbackHeight.takeIf { it > 0 } ?: 0
        val resolution = formatResolution(width, height)
        val hdr = videoFormat?.let(::formatHdrLabel)
        val codec = videoFormat?.let { formatVideoCodec(it.sampleMimeType, it.codecs) }

        val parts = buildList {
            if (resolution != null) add(resolution)
            when {
                hdr != null -> add(hdr)
                codec != null -> add(codec)
            }
        }
        return parts.takeIf { it.isNotEmpty() }?.joinToString(" ")
    }

    private fun formatAudioSegment(audioFormat: Format?): String? {
        if (audioFormat == null) return null
        val codec = formatAudioCodec(audioFormat.sampleMimeType, audioFormat.codecs)
        val channels = formatChannels(audioFormat.channelCount)
        val parts = buildList {
            if (codec != null) add(codec)
            if (channels != null) add(channels)
        }
        return parts.takeIf { it.isNotEmpty() }?.joinToString(" ")
    }

    private fun formatResolution(width: Int, height: Int): String? = when {
        height >= 2000 || width >= 3600 -> "4K"
        height >= 1400 || width >= 2500 -> "1440p"
        height >= 1000 || width >= 1800 -> "1080p"
        height >= 700 || width >= 1200 -> "720p"
        height > 0 -> "${height}p"
        else -> null
    }

    private fun formatHdrLabel(format: Format): String? {
        val mime = format.sampleMimeType?.lowercase(Locale.ROOT).orEmpty()
        val codec = format.codecs?.lowercase(Locale.ROOT).orEmpty()
        if (mime == MimeTypes.VIDEO_DOLBY_VISION ||
            codec.startsWith("dvhe") ||
            codec.startsWith("dvh1") ||
            codec.startsWith("dav1") ||
            codec.startsWith("dvav")
        ) {
            return "Dolby Vision"
        }
        if (codec.contains("hdr10+")) return "HDR10+"
        return when (format.colorInfo?.colorTransfer) {
            C.COLOR_TRANSFER_ST2084 -> "HDR10"
            C.COLOR_TRANSFER_HLG -> "HLG"
            else -> null
        }
    }

    private fun formatVideoCodec(mimeType: String?, codecs: String?): String? {
        val mime = mimeType?.lowercase(Locale.ROOT).orEmpty()
        val codec = codecs?.lowercase(Locale.ROOT).orEmpty()
        return when {
            mime == MimeTypes.VIDEO_H265 ||
                mime == MimeTypes.VIDEO_DOLBY_VISION ||
                codec.startsWith("hev") ||
                codec.startsWith("hvc") -> "HEVC"
            mime == MimeTypes.VIDEO_H264 || codec.startsWith("avc") -> "H.264"
            mime == MimeTypes.VIDEO_AV1 || codec.startsWith("av01") -> "AV1"
            mime == MimeTypes.VIDEO_VP9 || codec.startsWith("vp9") -> "VP9"
            mime == MimeTypes.VIDEO_MPEG2 -> "MPEG-2"
            else -> null
        }
    }

    private fun formatAudioCodec(mimeType: String?, codecs: String?): String? {
        val mime = mimeType?.lowercase(Locale.ROOT).orEmpty()
        val codec = codecs?.lowercase(Locale.ROOT).orEmpty()
        return when {
            mime == MimeTypes.AUDIO_E_AC3_JOC || codec.contains("ec+3") -> "EAC3 Atmos"
            mime == MimeTypes.AUDIO_E_AC3 || codec.startsWith("ec-3") -> "EAC3"
            mime == MimeTypes.AUDIO_AC3 || codec.startsWith("ac-3") -> "AC3"
            mime == MimeTypes.AUDIO_TRUEHD -> "TrueHD"
            mime == MimeTypes.AUDIO_DTS_HD || mime == "audio/vnd.dts.uhd" -> "DTS-HD"
            mime == MimeTypes.AUDIO_DTS -> "DTS"
            mime == MimeTypes.AUDIO_AAC || codec.startsWith("mp4a") -> "AAC"
            mime == MimeTypes.AUDIO_OPUS -> "Opus"
            mime == MimeTypes.AUDIO_FLAC -> "FLAC"
            mime == MimeTypes.AUDIO_MPEG -> "MP3"
            mime.startsWith("audio/raw") -> "PCM"
            else -> null
        }
    }

    private fun formatChannels(channelCount: Int): String? = when {
        channelCount >= 8 -> "7.1"
        channelCount >= 6 -> "5.1"
        channelCount == 2 -> "2.0"
        channelCount == 1 -> "1.0"
        else -> null
    }

    private fun effectiveBitrate(format: Format?): Int? {
        if (format == null) return null
        return listOf(format.bitrate, format.averageBitrate, format.peakBitrate)
            .firstOrNull { it > 0 }
    }

    private fun formatBitrate(bps: Int): String? = when {
        bps >= 1_000_000 -> "%.1f Mbps".format(Locale.US, bps / 1_000_000.0)
        bps >= 1_000 -> "%d kbps".format(Locale.US, bps / 1_000)
        else -> null
    }
}
