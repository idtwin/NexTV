package com.nextv.data.iptv

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ChannelDisplayFormatterTest {

    @Test
    fun format_stripsNoisyPrefixesAndWrappers_andExtractsDeduplicatedQualityBadges() {
        val usPipe = ChannelDisplayFormatter.format("US | ESPN [HD]")
        assertEquals("ESPN", usPipe.displayName)
        assertEquals(listOf("HD"), usPipe.qualityBadges)

        val ukColon = ChannelDisplayFormatter.format("UK: Sky Sports Main Event (FHD) [HEVC]")
        assertEquals("Sky Sports Main Event", ukColon.displayName)
        assertEquals(listOf("FHD", "HEVC"), ukColon.qualityBadges)

        val usaDash = ChannelDisplayFormatter.format("USA - HBO 4K UHD H.265")
        assertEquals("HBO", usaDash.displayName)
        assertEquals(listOf("4K", "HEVC"), usaDash.qualityBadges)

        val vipRaw = ChannelDisplayFormatter.format("VIP | RAW | TNT 1080p")
        assertEquals("TNT", vipRaw.displayName)
        assertEquals(listOf("FHD"), vipRaw.qualityBadges)
    }

    @Test
    fun format_doesNotTriggerHdFromFhdOrUhd_andPreservesRealChannelTitles() {
        val fhd = ChannelDisplayFormatter.format("Fox News FHD")
        assertEquals("Fox News", fhd.displayName)
        assertEquals(listOf("FHD"), fhd.qualityBadges)

        val uhd = ChannelDisplayFormatter.format("BT Sport Ultimate UHD")
        assertEquals("BT Sport Ultimate", uhd.displayName)
        assertEquals(listOf("4K"), uhd.qualityBadges)

        val bbc = ChannelDisplayFormatter.format("BBC One: London")
        assertEquals("BBC One: London", bbc.displayName)
        assertTrue(bbc.qualityBadges.isEmpty())

        val headlines = ChannelDisplayFormatter.format("24/7 Headlines")
        assertEquals("24/7 Headlines", headlines.displayName)
    }

    @Test
    fun format_neverReturnsBlankString_fallsBackToTrimmedRawName() {
        val onlyTags = ChannelDisplayFormatter.format("  [HD] (FHD)  ")
        assertEquals("[HD] (FHD)", onlyTags.displayName)
        assertEquals(listOf("FHD"), onlyTags.qualityBadges)

        val blank = ChannelDisplayFormatter.format("   ")
        assertEquals("", blank.displayName)
        assertTrue(blank.qualityBadges.isEmpty())
    }

    @Test
    fun normalizedCoreName_matchesBackupAndQualityVariants() {
        val variants = listOf(
            "US | ESPN HD",
            "USA - ESPN (FHD) [BACKUP]",
            "001 - VIP | ESPN 4K HEVC #2",
            "UK: ESPN RAW BK1 (1080p)",
        )
        val cores = variants.map(ChannelDisplayFormatter::normalizedCoreName).toSet()
        assertEquals(setOf("espn"), cores)
    }
}
