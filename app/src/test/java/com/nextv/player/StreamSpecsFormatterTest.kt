package com.nextv.player

import android.app.Application
import androidx.media3.common.C
import androidx.media3.common.ColorInfo
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.TrackGroup
import androidx.media3.common.Tracks
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class StreamSpecsFormatterTest {

    @Test
    fun format_4kHdr10Eac3AndBitrate_formatsCleanTypographicLine() {
        val video = Format.Builder()
            .setSampleMimeType(MimeTypes.VIDEO_H265)
            .setWidth(3840)
            .setHeight(2160)
            .setColorInfo(ColorInfo.Builder().setColorTransfer(C.COLOR_TRANSFER_ST2084).build())
            .setAverageBitrate(18_400_000)
            .build()
        val audio = Format.Builder()
            .setSampleMimeType(MimeTypes.AUDIO_E_AC3)
            .setChannelCount(6)
            .build()

        val result = StreamSpecsFormatter.format(videoFormat = video, audioFormat = audio)
        assertEquals("4K HDR10  •  EAC3 5.1  •  18.4 Mbps", result)
    }

    @Test
    fun format_dolbyVisionTrueHd71_andHlgAtmos() {
        val dvVideo = Format.Builder()
            .setSampleMimeType(MimeTypes.VIDEO_DOLBY_VISION)
            .setCodecs("dvhe.08.06")
            .setWidth(3840)
            .setHeight(2160)
            .build()
        val trueHdAudio = Format.Builder()
            .setSampleMimeType(MimeTypes.AUDIO_TRUEHD)
            .setChannelCount(8)
            .build()

        assertEquals(
            "4K Dolby Vision  •  TrueHD 7.1",
            StreamSpecsFormatter.format(videoFormat = dvVideo, audioFormat = trueHdAudio),
        )

        val hlgVideo = Format.Builder()
            .setSampleMimeType(MimeTypes.VIDEO_H265)
            .setWidth(3840)
            .setHeight(2160)
            .setColorInfo(ColorInfo.Builder().setColorTransfer(C.COLOR_TRANSFER_HLG).build())
            .build()
        val atmosAudio = Format.Builder()
            .setSampleMimeType(MimeTypes.AUDIO_E_AC3_JOC)
            .setChannelCount(6)
            .build()

        assertEquals(
            "4K HLG  •  EAC3 Atmos 5.1",
            StreamSpecsFormatter.format(videoFormat = hlgVideo, audioFormat = atmosAudio),
        )
    }

    @Test
    fun format_1080pHevcAacStereo_omitsBitrateWhenUnknown() {
        val video = Format.Builder()
            .setSampleMimeType(MimeTypes.VIDEO_H265)
            .setWidth(1920)
            .setHeight(1080)
            .build()
        val audio = Format.Builder()
            .setSampleMimeType(MimeTypes.AUDIO_AAC)
            .setChannelCount(2)
            .build()

        assertEquals(
            "1080p HEVC  •  AAC 2.0",
            StreamSpecsFormatter.format(videoFormat = video, audioFormat = audio),
        )
    }

    @Test
    fun format_degradesGracefullyWhenFieldsMissingOrNull() {
        assertNull(StreamSpecsFormatter.format(videoFormat = null, audioFormat = null))

        val audioOnly = Format.Builder()
            .setSampleMimeType(MimeTypes.AUDIO_AAC)
            .setChannelCount(2)
            .setAverageBitrate(192_000)
            .build()
        assertEquals(
            "AAC 2.0  •  192 kbps",
            StreamSpecsFormatter.format(videoFormat = null, audioFormat = audioOnly),
        )

        val fallbackDimVideo = Format.Builder()
            .setSampleMimeType(MimeTypes.VIDEO_H264)
            .build()
        assertEquals(
            "720p H.264",
            StreamSpecsFormatter.format(
                videoFormat = fallbackDimVideo,
                audioFormat = null,
                videoWidth = 1280,
                videoHeight = 720,
            ),
        )
    }

    @Test
    fun formatFromTracks_prefersActiveSelectedVideoAndAudioTracks() {
        val v4k = Format.Builder()
            .setSampleMimeType(MimeTypes.VIDEO_H265)
            .setWidth(3840)
            .setHeight(2160)
            .setAverageBitrate(12_500_000)
            .build()
        val v1080 = Format.Builder()
            .setSampleMimeType(MimeTypes.VIDEO_H264)
            .setWidth(1920)
            .setHeight(1080)
            .build()
        val aStereo = Format.Builder()
            .setSampleMimeType(MimeTypes.AUDIO_AAC)
            .setChannelCount(2)
            .build()
        val aSurround = Format.Builder()
            .setSampleMimeType(MimeTypes.AUDIO_E_AC3)
            .setChannelCount(6)
            .build()

        val videoGroup = Tracks.Group(
            TrackGroup("video", v1080, v4k),
            false,
            intArrayOf(C.FORMAT_HANDLED, C.FORMAT_HANDLED),
            booleanArrayOf(false, true),
        )
        val audioGroup = Tracks.Group(
            TrackGroup("audio", aStereo, aSurround),
            false,
            intArrayOf(C.FORMAT_HANDLED, C.FORMAT_HANDLED),
            booleanArrayOf(false, true),
        )

        val line = StreamSpecsFormatter.formatFromTracks(Tracks(listOf(videoGroup, audioGroup)))
        assertEquals("4K HEVC  •  EAC3 5.1  •  12.5 Mbps", line)
    }

    @Test
    fun formatLiveStreamBadge_formatsResolutionFpsAndSurround_andSkipsBogusFps() {
        val v1080p60 = Format.Builder()
            .setSampleMimeType(MimeTypes.VIDEO_H264)
            .setWidth(1920)
            .setHeight(1080)
            .setFrameRate(59.94f)
            .build()
        val aStereo = Format.Builder()
            .setSampleMimeType(MimeTypes.AUDIO_AAC)
            .setChannelCount(2)
            .build()
        assertEquals("1080p · 60fps", StreamSpecsFormatter.formatLiveStreamBadge(v1080p60, aStereo))

        val v720p50 = Format.Builder()
            .setSampleMimeType(MimeTypes.VIDEO_H265)
            .setWidth(1280)
            .setHeight(720)
            .setFrameRate(50f)
            .build()
        val aSurround = Format.Builder()
            .setSampleMimeType(MimeTypes.AUDIO_AC3)
            .setChannelCount(6)
            .build()
        assertEquals("720p · 50fps · 5.1", StreamSpecsFormatter.formatLiveStreamBadge(v720p50, aSurround))

        val vBogusTinyFps = Format.Builder()
            .setSampleMimeType(MimeTypes.VIDEO_H264)
            .setWidth(1920)
            .setHeight(1080)
            .setFrameRate(0.1f)
            .build()
        assertEquals("1080p", StreamSpecsFormatter.formatLiveStreamBadge(vBogusTinyFps, aStereo))

        val vOutOfRangeFps = Format.Builder()
            .setSampleMimeType(MimeTypes.VIDEO_H264)
            .setWidth(1920)
            .setHeight(1080)
            .setFrameRate(999f)
            .build()
        assertEquals("1080p", StreamSpecsFormatter.formatLiveStreamBadge(vOutOfRangeFps, aStereo))

        val vNoValueFps = Format.Builder()
            .setSampleMimeType(MimeTypes.VIDEO_H264)
            .setFrameRate(Format.NO_VALUE.toFloat())
            .build()
        assertEquals(
            "1080p · 5.1",
            StreamSpecsFormatter.formatLiveStreamBadge(
                videoFormat = vNoValueFps,
                audioFormat = aSurround,
                videoWidth = 1920,
                videoHeight = 1080,
            ),
        )
    }
}
