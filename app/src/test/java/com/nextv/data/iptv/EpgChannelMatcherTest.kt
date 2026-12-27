package com.nextv.data.iptv

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EpgChannelMatcherTest {

    @Test
    fun exactTvgId_matchesCaseInsensitivelyInPass1() {
        val result = EpgChannelMatcher.match(
            candidates = listOf(
                EpgMatchCandidate(channelKey = "c1", channelId = 1L, name = "Random Label", tvgId = "ESPN2.US"),
            ),
            xmltvChannels = listOf(
                XmltvChannelEntry(id = "espn2.us", displayNames = listOf("ESPN 2")),
            ),
        )
        val match = result.matchesByChannelKey["c1"]
        assertNotNull(match)
        assertEquals("espn2.us", match?.xmltvChannelId)
        assertEquals(EpgMatchPass.EXACT_TVG_ID, match?.pass)
    }

    @Test
    fun noisyNameNormalization_stripsQualityCodecAndProviderPrefix() {
        val result = EpgChannelMatcher.match(
            candidates = listOf(
                EpgMatchCandidate(channelKey = "c1", channelId = 1L, name = "US| ESPN 2 FHD 60FPS [Multi-Sub]"),
            ),
            xmltvChannels = listOf(
                XmltvChannelEntry(id = "ESPN2.us", displayNames = listOf("ESPN2 HD")),
                XmltvChannelEntry(id = "ESPN2.uk", displayNames = listOf("ESPN2")),
            ),
        )
        val match = result.matchesByChannelKey["c1"]
        assertNotNull(match)
        assertEquals("ESPN2.us", match?.xmltvChannelId)
        assertEquals(EpgMatchPass.NORMALIZED_NAME, match?.pass)
    }

    @Test
    fun regionalTieBreaker_preventsUsUkCollision() {
        val xmltv = listOf(
            XmltvChannelEntry(id = "TNT.us", displayNames = listOf("TNT HD")),
            XmltvChannelEntry(id = "TNT.uk", displayNames = listOf("TNT")),
        )
        val result = EpgChannelMatcher.match(
            candidates = listOf(
                EpgMatchCandidate(channelKey = "us_ch", channelId = 1L, name = "US: TNT HD"),
                EpgMatchCandidate(channelKey = "uk_ch", channelId = 2L, name = "UK: TNT FHD"),
            ),
            xmltvChannels = xmltv,
        )
        assertEquals("TNT.us", result.matchesByChannelKey["us_ch"]?.xmltvChannelId)
        assertEquals("TNT.uk", result.matchesByChannelKey["uk_ch"]?.xmltvChannelId)
    }

    @Test
    fun eastWestAndPlusOneFeedVariants_disambiguatedStrictly() {
        val xmltv = listOf(
            XmltvChannelEntry(id = "HBO.east.us", displayNames = listOf("HBO East")),
            XmltvChannelEntry(id = "HBO.west.us", displayNames = listOf("HBO West")),
            XmltvChannelEntry(id = "SkyOne.uk", displayNames = listOf("Sky One")),
            XmltvChannelEntry(id = "SkyOnePlus1.uk", displayNames = listOf("Sky One +1")),
        )
        val result = EpgChannelMatcher.match(
            candidates = listOf(
                EpgMatchCandidate(channelKey = "east", channelId = 1L, name = "US| HBO East FHD"),
                EpgMatchCandidate(channelKey = "west", channelId = 2L, name = "US| HBO Pacific HD"),
                EpgMatchCandidate(channelKey = "plus1", channelId = 3L, name = "UK: Sky One +1"),
            ),
            xmltvChannels = xmltv,
        )
        assertEquals("HBO.east.us", result.matchesByChannelKey["east"]?.xmltvChannelId)
        assertEquals("HBO.west.us", result.matchesByChannelKey["west"]?.xmltvChannelId)
        assertEquals("SkyOnePlus1.uk", result.matchesByChannelKey["plus1"]?.xmltvChannelId)
    }

    @Test
    fun broadcastAliases_matchCanonicalCounterparts() {
        val xmltv = listOf(
            XmltvChannelEntry(id = "bbc.one.uk", displayNames = listOf("BBC One")),
            XmltvChannelEntry(id = "cnn.intl", displayNames = listOf("CNN International")),
            XmltvChannelEntry(id = "fxm.us", displayNames = listOf("FX Movie Channel")),
            XmltvChannelEntry(id = "hbo2.us", displayNames = listOf("HBO2")),
        )
        val result = EpgChannelMatcher.match(
            candidates = listOf(
                EpgMatchCandidate(channelKey = "b1", channelId = 1L, name = "UK| BBC1 FHD"),
                EpgMatchCandidate(channelKey = "c1", channelId = 2L, name = "CNNI HD"),
                EpgMatchCandidate(channelKey = "f1", channelId = 3L, name = "US| FXM 1080p"),
                EpgMatchCandidate(channelKey = "h2", channelId = 4L, name = "US| HBO 2 HEVC"),
            ),
            xmltvChannels = xmltv,
        )
        assertEquals("bbc.one.uk", result.matchesByChannelKey["b1"]?.xmltvChannelId)
        assertEquals("cnn.intl", result.matchesByChannelKey["c1"]?.xmltvChannelId)
        assertEquals("fxm.us", result.matchesByChannelKey["f1"]?.xmltvChannelId)
        assertEquals("hbo2.us", result.matchesByChannelKey["h2"]?.xmltvChannelId)
    }

    @Test
    fun strictThreshold_rejectsUnrelatedChannelsAndNumericMismatches() {
        val xmltv = listOf(
            XmltvChannelEntry(id = "hbo2.us", displayNames = listOf("HBO 2")),
            XmltvChannelEntry(id = "cnn.us", displayNames = listOf("CNN News")),
        )
        val result = EpgChannelMatcher.match(
            candidates = listOf(
                EpgMatchCandidate(channelKey = "hbo3", channelId = 1L, name = "US| HBO 3 HD"),
                EpgMatchCandidate(channelKey = "random", channelId = 2L, name = "Discovery Science World"),
            ),
            xmltvChannels = xmltv,
        )
        assertNull(result.matchesByChannelKey["hbo3"])
        assertNull(result.matchesByChannelKey["random"])
    }

    @Test
    fun stickyManualOverride_takesPrecedenceAndIsNeverOverwritten() {
        val xmltv = listOf(
            XmltvChannelEntry(id = "espn2.us", displayNames = listOf("ESPN 2")),
            XmltvChannelEntry(id = "manual.override.id", displayNames = listOf("My Custom Guide")),
        )
        val result = EpgChannelMatcher.match(
            candidates = listOf(
                EpgMatchCandidate(
                    channelKey = "pinned",
                    channelId = 1L,
                    name = "US| ESPN 2 HD",
                    tvgId = "espn2.us",
                    customEpgChannelId = "manual.override.id",
                ),
                EpgMatchCandidate(
                    channelKey = "pinned_missing",
                    channelId = 2L,
                    name = "US| ESPN 2 HD",
                    tvgId = "espn2.us",
                    customEpgChannelId = "other.feed.id",
                ),
            ),
            xmltvChannels = xmltv,
        )
        val pinned = result.matchesByChannelKey["pinned"]
        assertNotNull(pinned)
        assertEquals("manual.override.id", pinned?.xmltvChannelId)
        assertEquals(EpgMatchPass.MANUAL_OVERRIDE, pinned?.pass)
        assertTrue(result.matchesByChannelKey["pinned_missing"] == null)
    }
}
