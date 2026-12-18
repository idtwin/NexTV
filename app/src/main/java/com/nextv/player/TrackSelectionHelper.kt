package com.nextv.player

import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.TrackSelectionParameters
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import java.util.Locale

data class AudioTrackUi(
    val id: String,
    val groupIndex: Int,
    val trackIndex: Int,
    val label: String,
    val language: String,
    val codecLabel: String?,
    val channelsLabel: String?,
    val isSupported: Boolean,
    val isSelected: Boolean,
)

data class SubtitleTrackUi(
    val id: String,
    val groupIndex: Int,
    val trackIndex: Int,
    val label: String,
    val language: String,
    val formatLabel: String?,
    val isOffOption: Boolean = false,
    val isSupported: Boolean = true,
    val isSelected: Boolean = false,
)

@UnstableApi
object TrackSelectionHelper {
    const val SUBTITLE_OFF_ID = "sub:off"

    fun extractAudioTracks(tracks: Tracks): List<AudioTrackUi> {
        val result = mutableListOf<AudioTrackUi>()
        var fallbackCounter = 1
        tracks.groups.forEachIndexed { groupIndex, group ->
            if (group.type != C.TRACK_TYPE_AUDIO) return@forEachIndexed
            for (trackIndex in 0 until group.length) {
                val format = group.getTrackFormat(trackIndex)
                val langName = resolveLanguageDisplayName(format.language)
                val codec = formatAudioCodec(format.sampleMimeType, format.codecs)
                val channels = formatChannels(format.channelCount)
                val baseLabel = format.label?.trim()?.takeIf { it.isNotEmpty() }
                    ?: langName
                    ?: "Audio Track $fallbackCounter"
                val detailParts = listOfNotNull(codec, channels)
                val fullLabel = if (detailParts.isEmpty()) {
                    baseLabel
                } else {
                    "$baseLabel (${detailParts.joinToString(" • ")})"
                }
                result.add(
                    AudioTrackUi(
                        id = "aud:$groupIndex:$trackIndex",
                        groupIndex = groupIndex,
                        trackIndex = trackIndex,
                        label = fullLabel,
                        language = format.language.orEmpty(),
                        codecLabel = codec,
                        channelsLabel = channels,
                        isSupported = group.isTrackSupported(trackIndex),
                        isSelected = group.isTrackSelected(trackIndex),
                    ),
                )
                fallbackCounter += 1
            }
        }
        return result
    }

    fun extractSubtitleTracks(
        tracks: Tracks,
        isTextDisabled: Boolean = false,
    ): List<SubtitleTrackUi> {
        val items = mutableListOf<SubtitleTrackUi>()
        var anySelected = false
        var fallbackCounter = 1

        tracks.groups.forEachIndexed { groupIndex, group ->
            if (group.type != C.TRACK_TYPE_TEXT) return@forEachIndexed
            for (trackIndex in 0 until group.length) {
                val format = group.getTrackFormat(trackIndex)
                val selected = !isTextDisabled && group.isTrackSelected(trackIndex)
                if (selected) anySelected = true

                val langName = resolveLanguageDisplayName(format.language)
                val formatBadge = formatSubtitleMime(format.sampleMimeType)
                val rawLabel = format.label?.trim()?.takeIf { it.isNotEmpty() }
                    ?: langName
                    ?: "Subtitle $fallbackCounter"

                items.add(
                    SubtitleTrackUi(
                        id = "sub:$groupIndex:$trackIndex",
                        groupIndex = groupIndex,
                        trackIndex = trackIndex,
                        label = rawLabel,
                        language = format.language.orEmpty(),
                        formatLabel = formatBadge,
                        isOffOption = false,
                        isSupported = group.isTrackSupported(trackIndex),
                        isSelected = selected,
                    ),
                )
                fallbackCounter += 1
            }
        }

        val offOption = SubtitleTrackUi(
            id = SUBTITLE_OFF_ID,
            groupIndex = -1,
            trackIndex = -1,
            label = "Off",
            language = "",
            formatLabel = null,
            isOffOption = true,
            isSupported = true,
            isSelected = isTextDisabled || !anySelected,
        )
        return listOf(offOption) + items
    }

    fun buildAudioSelectionParameters(
        current: TrackSelectionParameters,
        tracks: Tracks,
        groupIndex: Int,
        trackIndex: Int,
    ): TrackSelectionParameters {
        val group = tracks.groups.getOrNull(groupIndex) ?: return current
        if (group.type != C.TRACK_TYPE_AUDIO || trackIndex !in 0 until group.length) {
            return current
        }
        return current.buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, false)
            .setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, trackIndex))
            .build()
    }

    fun buildSubtitleSelectionParameters(
        current: TrackSelectionParameters,
        tracks: Tracks,
        option: SubtitleTrackUi,
    ): TrackSelectionParameters {
        if (option.isOffOption) {
            return current.buildUpon()
                .clearOverridesOfType(C.TRACK_TYPE_TEXT)
                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                .build()
        }
        val group = tracks.groups.getOrNull(option.groupIndex) ?: return current
        if (group.type != C.TRACK_TYPE_TEXT || option.trackIndex !in 0 until group.length) {
            return current
        }
        return current.buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
            .setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, option.trackIndex))
            .build()
    }

    fun formatStreamMetadataBadge(
        videoFormat: Format?,
        audioFormat: Format? = null,
    ): String? {
        val parts = mutableListOf<String>()
        videoFormat?.let { vf ->
            formatResolution(vf.width, vf.height)?.let(parts::add)
            formatVideoCodec(vf.sampleMimeType, vf.codecs)?.let(parts::add)
        }
        audioFormat?.let { af ->
            formatAudioCodec(af.sampleMimeType, af.codecs)?.let(parts::add)
        }
        return parts.takeIf { it.isNotEmpty() }?.joinToString(" • ")
    }

    fun extractStreamBadges(
        videoFormat: Format?,
        audioFormat: Format? = null,
    ): List<String> {
        val badges = mutableListOf<String>()
        videoFormat?.let { vf ->
            formatResolution(vf.width, vf.height)?.let(badges::add)
            formatHdrBadge(vf)?.let(badges::add)
            formatVideoCodec(vf.sampleMimeType, vf.codecs)?.let(badges::add)
        }
        audioFormat?.let { af ->
            val mime = af.sampleMimeType?.lowercase().orEmpty()
            val codec = af.codecs?.lowercase().orEmpty()
            val isAtmos = mime == MimeTypes.AUDIO_E_AC3_JOC || codec.contains("ec+3")
            if (isAtmos) {
                badges.add("Atmos")
            }
            val channels = formatChannels(af.channelCount)
            if (af.channelCount >= 6 && channels != null) {
                badges.add(channels)
            } else if (!isAtmos) {
                formatAudioCodec(af.sampleMimeType, af.codecs)?.let(badges::add)
            }
        }
        return badges.distinct()
    }

    private fun formatHdrBadge(format: Format): String? {
        val mime = format.sampleMimeType?.lowercase().orEmpty()
        if (mime == MimeTypes.VIDEO_DOLBY_VISION) return "DV"
        val transfer = format.colorInfo?.colorTransfer ?: return null
        return when (transfer) {
            C.COLOR_TRANSFER_ST2084, C.COLOR_TRANSFER_HLG -> "HDR"
            else -> null
        }
    }

    private fun formatResolution(width: Int, height: Int): String? = when {
        height >= 2000 || width >= 3600 -> "4K"
        height >= 1000 || width >= 1800 -> "1080p"
        height >= 700 || width >= 1200 -> "720p"
        height >= 460 -> "${height}p"
        height > 0 -> "${height}p"
        else -> null
    }

    private fun formatVideoCodec(mimeType: String?, codecs: String?): String? {
        val mime = mimeType?.lowercase().orEmpty()
        val codec = codecs?.lowercase().orEmpty()
        return when {
            mime == MimeTypes.VIDEO_H265 || mime == MimeTypes.VIDEO_DOLBY_VISION ||
                codec.startsWith("hev") || codec.startsWith("hvc") -> "HEVC"
            mime == MimeTypes.VIDEO_H264 || codec.startsWith("avc") -> "H.264"
            mime == MimeTypes.VIDEO_AV1 || codec.startsWith("av01") -> "AV1"
            mime == MimeTypes.VIDEO_VP9 || codec.startsWith("vp9") -> "VP9"
            mime == MimeTypes.VIDEO_MPEG2 -> "MPEG-2"
            mime.isNotBlank() -> mime.substringAfter('/').uppercase()
            else -> null
        }
    }

    private fun formatAudioCodec(mimeType: String?, codecs: String?): String? {
        val mime = mimeType?.lowercase().orEmpty()
        val codec = codecs?.lowercase().orEmpty()
        return when {
            mime == MimeTypes.AUDIO_E_AC3_JOC || codec.contains("ec+3") -> "EAC3 Atmos"
            mime == MimeTypes.AUDIO_E_AC3 || codec.startsWith("ec-3") -> "EAC3"
            mime == MimeTypes.AUDIO_AC3 || codec.startsWith("ac-3") -> "AC3"
            mime == MimeTypes.AUDIO_AAC || codec.startsWith("mp4a") -> "AAC"
            mime == MimeTypes.AUDIO_OPUS -> "Opus"
            mime == MimeTypes.AUDIO_DTS || mime == MimeTypes.AUDIO_DTS_HD || mime == "audio/vnd.dts.uhd" -> "DTS"
            mime == MimeTypes.AUDIO_TRUEHD -> "TrueHD"
            mime == MimeTypes.AUDIO_FLAC -> "FLAC"
            mime == MimeTypes.AUDIO_MPEG -> "MP3"
            mime.isNotBlank() -> mime.substringAfter('/').uppercase()
            else -> null
        }
    }

    private fun formatChannels(channelCount: Int): String? = when {
        channelCount >= 8 -> "7.1"
        channelCount >= 6 -> "5.1"
        channelCount == 2 -> "Stereo"
        channelCount == 1 -> "Mono"
        else -> null
    }

    private fun formatSubtitleMime(mimeType: String?): String? = when (mimeType?.lowercase()) {
        MimeTypes.APPLICATION_SUBRIP -> "SRT"
        MimeTypes.TEXT_VTT -> "VTT"
        MimeTypes.TEXT_SSA -> "ASS"
        MimeTypes.APPLICATION_TTML -> "TTML"
        MimeTypes.APPLICATION_PGS -> "PGS"
        MimeTypes.APPLICATION_DVBSUBS -> "DVB"
        MimeTypes.APPLICATION_CEA608 -> "CC"
        MimeTypes.APPLICATION_CEA708 -> "CC"
        else -> null
    }

    private fun resolveLanguageDisplayName(rawCode: String?): String? {
        val clean = rawCode?.trim()?.takeIf { it.isNotEmpty() && !it.equals(C.LANGUAGE_UNDETERMINED, ignoreCase = true) }
            ?: return null
        val display = runCatching { Locale.forLanguageTag(clean).displayLanguage }.getOrNull()?.trim()
        return display?.takeIf { it.isNotEmpty() }?.replaceFirstChar {
            if (it.isLowerCase()) it.titlecase(Locale.getDefault()) else it.toString()
        } ?: clean.uppercase()
    }
}
