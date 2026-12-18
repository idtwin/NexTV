package com.nextv.player

import android.app.Application
import androidx.media3.common.C
import androidx.media3.common.ColorInfo
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.TrackGroup
import androidx.media3.common.TrackSelectionParameters
import androidx.media3.common.Tracks
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class TrackSelectionHelperTest {

    @Test
    fun extractTracksAndBuildOverrides_formatsLabelsAndTogglesSubtitlesOff() {
        val videoFormat = Format.Builder()
            .setSampleMimeType(MimeTypes.VIDEO_H265)
            .setWidth(3840)
            .setHeight(2160)
            .build()
        val engAudio = Format.Builder()
            .setSampleMimeType(MimeTypes.AUDIO_E_AC3)
            .setLanguage("en")
            .setChannelCount(6)
            .build()
        val spaAudio = Format.Builder()
            .setSampleMimeType(MimeTypes.AUDIO_AAC)
            .setLanguage("es")
            .setChannelCount(2)
            .build()
        val engSub = Format.Builder()
            .setSampleMimeType(MimeTypes.APPLICATION_SUBRIP)
            .setLanguage("en")
            .build()
        val freSub = Format.Builder()
            .setSampleMimeType(MimeTypes.TEXT_VTT)
            .setLanguage("fr")
            .setLabel("French Forced")
            .build()

        val audioTrackGroup = TrackGroup("audio", engAudio, spaAudio)
        val audioGroup = Tracks.Group(
            audioTrackGroup,
            false,
            intArrayOf(C.FORMAT_HANDLED, C.FORMAT_HANDLED),
            booleanArrayOf(true, false),
        )
        val subTrackGroup = TrackGroup("subs", engSub, freSub)
        val subGroup = Tracks.Group(
            subTrackGroup,
            false,
            intArrayOf(C.FORMAT_HANDLED, C.FORMAT_HANDLED),
            booleanArrayOf(false, true),
        )
        val tracks = Tracks(listOf(audioGroup, subGroup))

        val badge = TrackSelectionHelper.formatStreamMetadataBadge(videoFormat = videoFormat, audioFormat = engAudio)
        assertEquals("4K • HEVC • EAC3", badge)

        val audioTracks = TrackSelectionHelper.extractAudioTracks(tracks)
        assertEquals(2, audioTracks.size)
        assertTrue(audioTracks[0].isSelected)
        assertTrue(audioTracks[0].label.contains("EAC3"))
        assertTrue(audioTracks[0].label.contains("5.1"))
        assertFalse(audioTracks[1].isSelected)
        assertTrue(audioTracks[1].label.contains("AAC"))
        assertTrue(audioTracks[1].label.contains("Stereo"))

        val subtitleTracks = TrackSelectionHelper.extractSubtitleTracks(tracks, isTextDisabled = false)
        assertEquals(3, subtitleTracks.size)
        assertEquals("Off", subtitleTracks[0].label)
        assertFalse(subtitleTracks[0].isSelected)
        assertEquals("SRT", subtitleTracks[1].formatLabel)
        assertEquals("French Forced", subtitleTracks[2].label)
        assertEquals("VTT", subtitleTracks[2].formatLabel)
        assertTrue(subtitleTracks[2].isSelected)

        val baseParams = TrackSelectionParameters.DEFAULT
        val switchAudioParams = TrackSelectionHelper.buildAudioSelectionParameters(
            current = baseParams,
            tracks = tracks,
            groupIndex = audioTracks[1].groupIndex,
            trackIndex = audioTracks[1].trackIndex,
        )
        assertEquals(listOf(1), switchAudioParams.overrides[audioTrackGroup]?.trackIndices)

        val disableSubParams = TrackSelectionHelper.buildSubtitleSelectionParameters(
            current = baseParams,
            tracks = tracks,
            option = subtitleTracks.first(),
        )
        assertTrue(disableSubParams.disabledTrackTypes.contains(C.TRACK_TYPE_TEXT))
        assertFalse(disableSubParams.overrides.containsKey(subTrackGroup))

        val disabledSubsUi = TrackSelectionHelper.extractSubtitleTracks(tracks, isTextDisabled = true)
        assertTrue(disabledSubsUi[0].isSelected)
        assertFalse(disabledSubsUi[2].isSelected)
    }

    @Test
    fun extractStreamBadges_detectsResolutionHdrCodecAndSurround() {
        val hdrColorInfo = ColorInfo.Builder()
            .setColorTransfer(C.COLOR_TRANSFER_ST2084)
            .build()
        val videoFormat = Format.Builder()
            .setSampleMimeType(MimeTypes.VIDEO_H265)
            .setWidth(3840)
            .setHeight(2160)
            .setColorInfo(hdrColorInfo)
            .build()
        val audioFormat = Format.Builder()
            .setSampleMimeType(MimeTypes.AUDIO_E_AC3)
            .setChannelCount(6)
            .build()

        val badges = TrackSelectionHelper.extractStreamBadges(
            videoFormat = videoFormat,
            audioFormat = audioFormat,
        )
        assertEquals(listOf("4K", "HDR", "HEVC", "5.1"), badges)
    }
}
