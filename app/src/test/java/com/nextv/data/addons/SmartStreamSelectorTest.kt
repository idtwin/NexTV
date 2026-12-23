package com.nextv.data.addons

import com.nextv.core.crypto.PlaybackPrefs
import com.nextv.core.crypto.SmartQualityPref
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SmartStreamSelectorTest {

    @Test
    fun rank_returnsEmptyForEmptyOrNonPlayableStreams() {
        assertTrue(SmartStreamSelector.rank(emptyList()).isEmpty())

        val nonPlayable = listOf(
            entry(
                id = "bad-1",
                name = "Broken",
                description = "No url or infoHash",
                url = null,
                infoHash = null,
            ),
        )
        assertTrue(SmartStreamSelector.rank(nonPlayable).isEmpty())
    }

    @Test
    fun excludeCamRips_filtersCamAndTsButIgnoresTrailingTsExtensionAndFallsBackIfAllCam() {
        val mixed = listOf(
            entry(
                id = "cam-1",
                name = "Movie 2026 HDCAM",
                description = "Sample.2026.HDCAM.1080p.mkv",
                url = "https://cdn.example.invalid/cam.mp4",
            ),
            entry(
                id = "ts-1",
                name = "Movie TS",
                description = "Sample.2026.TELESYNC.720p.mp4",
                url = "https://cdn.example.invalid/ts.mp4",
            ),
            entry(
                id = "valid-ts-ext",
                name = "Movie 1080p",
                description = "Sample.2026.1080p.WEB-DL.DDP.5.1.ts",
                url = "https://cdn.example.invalid/valid.ts",
            ),
        )

        val ranked = SmartStreamSelector.rank(mixed, PlaybackPrefs(excludeCamRips = true))
        assertEquals(listOf("valid-ts-ext"), ranked.map { it.entry.id })
        assertFalse(ranked.single().isCamRip)

        // When excludeCamRips = false, CAM/TS entries stay in the list
        val unFiltered = SmartStreamSelector.rank(mixed, PlaybackPrefs(excludeCamRips = false))
        assertEquals(3, unFiltered.size)

        // Safe fallback when every stream is a CAM rip
        val allCam = listOf(
            entry(
                id = "only-cam-1",
                name = "CAM 720p",
                description = "Sample.2026.CAMRip.720p.mkv",
                url = "https://cdn.example.invalid/cam1.mkv",
            ),
            entry(
                id = "only-cam-2",
                name = "SCR 1080p",
                description = "Sample.2026.DVDSCR.1080p.mkv",
                url = "https://cdn.example.invalid/cam2.mkv",
            ),
        )
        val fallback = SmartStreamSelector.rank(allCam, PlaybackPrefs(excludeCamRips = true))
        assertEquals(2, fallback.size)
        assertTrue(fallback.all { it.isCamRip })
    }

    @Test
    fun maxFileSizeGb_parsesSizesFiltersOversizedAndFallsBackToSmallest() {
        val entries = listOf(
            entry(
                id = "huge-4k",
                name = "⚡ [RD+] 4K",
                description = "Movie.2026.2160p.DV.HDR.Atmos.HEVC • 62.5 GB",
                infoHash = "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa",
            ),
            entry(
                id = "medium-4k",
                name = "⚡ [RD+] 4K",
                description = "Movie.2026.2160p.HDR.HEVC • 18.2 GB",
                infoHash = "bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb",
            ),
            entry(
                id = "small-1080",
                name = "⚡ [RD+] 1080p",
                description = "Movie.2026.1080p.x264 • 950 MB",
                infoHash = "cccccccccccccccccccccccccccccccccccccccc",
            ),
            entry(
                id = "bytes-size",
                name = "⚡ [RD+] 1080p",
                description = "Movie.2026.1080p.HEVC",
                infoHash = "dddddddddddddddddddddddddddddddddddddddd",
                videoSizeBytes = 30L * 1_073_741_824L,
            ),
        )

        // Cap 25 GB drops 62.5 GB and 30 GiB entries
        val capped = SmartStreamSelector.rank(
            entries,
            PlaybackPrefs(preferredQuality = SmartQualityPref.UHD_4K_HDR, maxFileSizeGb = 25),
        )
        assertEquals(listOf("medium-4k", "small-1080"), capped.map { it.entry.id })
        assertEquals(18.2, capped[0].parsedSizeGb ?: 0.0, 0.01)
        assertEquals(950.0 / 1024.0, capped[1].parsedSizeGb ?: 0.0, 0.01)

        // Unlimited (0) keeps all streams and picks 62.5 GB DV Atmos 4K first
        val unlimited = SmartStreamSelector.rank(
            entries,
            PlaybackPrefs(preferredQuality = SmartQualityPref.UHD_4K_HDR, maxFileSizeGb = 0),
        )
        assertEquals("huge-4k", unlimited.first().entry.id)
        assertEquals(4, unlimited.size)

        // When every stream exceeds the cap, fall back to smallest available first
        val oversizedOnly = listOf(
            entry(
                id = "remux-80",
                name = "⚡ [RD+] 4K",
                description = "Movie.2026.2160p.DV.Atmos • 80 GB",
                infoHash = "1111111111111111111111111111111111111111",
            ),
            entry(
                id = "web-16",
                name = "⚡ [RD+] 1080p",
                description = "Movie.2026.1080p • 16.4 GB",
                infoHash = "2222222222222222222222222222222222222222",
            ),
            entry(
                id = "tb-entry",
                name = "⚡ [RD+] 4K",
                description = "Movie.2026.2160p • 1.2 TB",
                infoHash = "3333333333333333333333333333333333333333",
            ),
        )
        val fallback = SmartStreamSelector.rank(
            oversizedOnly,
            PlaybackPrefs(preferredQuality = SmartQualityPref.UHD_4K_HDR, maxFileSizeGb = 15),
        )
        assertEquals(listOf("web-16", "remux-80", "tb-entry"), fallback.map { it.entry.id })
        assertNull(SmartStreamSelector.parseFileSizeGb(StremioStream(name = "No Size", url = "https://cdn.example.invalid/a.mp4")))
    }

    @Test
    fun scoring_prefersDirectAndCachedOverUncachedAndRespectsQualityPreference() {
        val entries = listOf(
            entry(
                id = "uncached-4k",
                name = "⏳ 4K Uncached",
                description = "Show.2160p.DV.HDR.Atmos.HEVC • 12 GB",
                infoHash = "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa",
            ),
            entry(
                id = "cached-4k-dv",
                name = "⚡ [RD+] 4K",
                description = "Show.2160p.DV.HDR10+.Atmos.HEVC • 14 GB",
                infoHash = "bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb",
            ),
            entry(
                id = "cached-1080-ddp",
                name = "[RD+] 1080p cached",
                description = "Show.1080p.DDP.5.1.HEVC • 4.2 GB",
                infoHash = "cccccccccccccccccccccccccccccccccccccccc",
            ),
            entry(
                id = "direct-1080",
                name = "Direct HTTPS 1080p",
                description = "Show.1080p.H264",
                url = "https://cdn.example.invalid/show_1080p.mp4",
            ),
        )

        val uhdRank = SmartStreamSelector.rank(
            entries,
            PlaybackPrefs(preferredQuality = SmartQualityPref.UHD_4K_HDR),
        )
        // Cached 4K DV (9000+4000+500+350+350+180) beats Direct 1080p (10000+2500+80), uncached is last
        assertEquals("cached-4k-dv", uhdRank[0].entry.id)
        assertTrue(uhdRank[0].isInstantOrDirect)
        assertEquals("uncached-4k", uhdRank.last().entry.id)
        assertFalse(uhdRank.last().isInstantOrDirect)

        val fhdRank = SmartStreamSelector.rank(
            entries,
            PlaybackPrefs(preferredQuality = SmartQualityPref.FHD_1080P),
        )
        // Direct 1080p (10000+4000+80) beats cached 1080p (9000+4000+200+180) beats cached 4K (9000+1800+...)
        assertEquals(listOf("direct-1080", "cached-1080-ddp", "cached-4k-dv", "uncached-4k"), fhdRank.map { it.entry.id })
    }

    @Test
    fun scoring_usesAudioCodecAndAddonSortOrderTiebreakers() {
        val codecEntries = listOf(
            entry(
                id = "h264-ac3",
                name = "⚡ [RD+] 1080p",
                description = "Movie.1080p.AC3.x264 • 5 GB",
                infoHash = "1111111111111111111111111111111111111111",
                addonSortOrder = 0,
            ),
            entry(
                id = "hevc-atmos",
                name = "⚡ [RD+] 1080p",
                description = "Movie.1080p.Atmos.HEVC • 5 GB",
                infoHash = "2222222222222222222222222222222222222222",
                addonSortOrder = 1,
            ),
        )
        assertEquals("hevc-atmos", SmartStreamSelector.rank(codecEntries).first().entry.id)

        val identicalEntries = listOf(
            entry(
                id = "addon-low-prio",
                name = "⚡ [RD+] 1080p",
                description = "Movie.1080p.DDP.HEVC • 5 GB",
                infoHash = "3333333333333333333333333333333333333333",
                addonSortOrder = 3,
            ),
            entry(
                id = "addon-high-prio",
                name = "⚡ [RD+] 1080p",
                description = "Movie.1080p.DDP.HEVC • 5 GB",
                infoHash = "4444444444444444444444444444444444444444",
                addonSortOrder = 0,
            ),
        )
        assertEquals("addon-high-prio", SmartStreamSelector.rank(identicalEntries).first().entry.id)
    }

    private fun entry(
        id: String,
        name: String,
        description: String,
        url: String? = null,
        infoHash: String? = null,
        addonSortOrder: Int = 0,
        videoSizeBytes: Long? = null,
    ) = SmartStreamEntry(
        id = id,
        addonId = "addon-$addonSortOrder",
        addonName = "MockAddon $addonSortOrder",
        addonSortOrder = addonSortOrder,
        stream = StremioStream(
            name = name,
            description = description,
            url = url,
            infoHash = infoHash,
            videoSizeBytes = videoSizeBytes,
        ),
    )
}
