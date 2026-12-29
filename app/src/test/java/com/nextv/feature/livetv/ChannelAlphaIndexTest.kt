package com.nextv.feature.livetv

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ChannelAlphaIndexTest {

    @Test
    fun bucketForChannelName_stripsCommonPrefixesAndHandlesDigits() {
        assertEquals("E", ChannelAlphaIndexer.bucketForChannelName("101 - ESPN HD"))
        assertEquals("C", ChannelAlphaIndexer.bucketForChannelName("[US] CNN International"))
        assertEquals("B", ChannelAlphaIndexer.bucketForChannelName("UK: BBC One"))
        assertEquals("H", ChannelAlphaIndexer.bucketForChannelName("(HD) HBO East"))
        assertEquals("A", ChannelAlphaIndexer.bucketForChannelName("04. ABC News"))
        assertEquals("S", ChannelAlphaIndexer.bucketForChannelName("Sky Sports"))
        assertEquals("#", ChannelAlphaIndexer.bucketForChannelName("24/7 Classics"))
        assertEquals("#", ChannelAlphaIndexer.bucketForChannelName("4K Nature"))
        assertEquals("#", ChannelAlphaIndexer.bucketForChannelName("!!!"))
    }

    @Test
    fun buildIndex_populatesOnlyPresentBucketsWithFirstMatchAndCounts() {
        val names = listOf(
            "24/7 Movies",
            "AMC",
            "[US] Animal Planet",
            "BBC One",
            "105 - ESPN",
            "ESPN 2",
        )
        val index = ChannelAlphaIndexer.buildIndex(names)
        assertEquals(27, index.buckets.size)

        val enabledLabels = index.enabledBuckets.map { it.label }
        assertEquals(listOf("#", "A", "B", "E"), enabledLabels)

        assertEquals(0, index.firstIndexByBucket["#"])
        assertEquals(1, index.firstIndexByBucket["A"])
        assertEquals(3, index.firstIndexByBucket["B"])
        assertEquals(4, index.firstIndexByBucket["E"])
        assertNull(index.firstIndexByBucket["Z"])

        val aBucket = index.buckets.first { it.label == "A" }
        assertTrue(aBucket.isEnabled)
        assertEquals(2, aBucket.count)

        val zBucket = index.buckets.first { it.label == "Z" }
        assertFalse(zBucket.isEnabled)
        assertEquals(0, zBucket.count)

        assertEquals("E", ChannelAlphaIndexer.activeBucketForIndex(names, 5))
        assertNull(ChannelAlphaIndexer.activeBucketForIndex(names, 99))
    }

    @Test
    fun emptyBucketLookupAndResolve_returnsNullWithoutFallbackToH() {
        val names = listOf(
            "ABC News",
            "BBC One",
            "HBO East",
            "HBO Zone",
            "Showtime",
        )
        val index = ChannelAlphaIndexer.buildIndex(names)

        // Confirm H IS populated so any erroneous fallback to H would be caught immediately.
        assertEquals(2, index.findIndexForBucket("H"))

        // Exact populated bucket lookups return their exact first channel index.
        assertEquals(0, index.findIndexForBucket("A"))
        assertEquals(1, index.findIndexForBucket("b"))
        assertEquals(2, index.findIndexForBucket(" H "))
        assertEquals(4, index.findIndexForBucket("S"))

        // Unpopulated / blank buckets MUST return null (strict no-op, never falling back to H or nearest letter).
        assertNull(index.findIndexForBucket("C"))
        assertNull(index.findIndexForBucket("G"))
        assertNull(index.findIndexForBucket("Q"))
        assertNull(index.findIndexForBucket("W"))
        assertNull(index.findIndexForBucket("Z"))
        assertNull(index.findIndexForBucket("#"))
        assertNull(index.findIndexForBucket(""))
        assertNull(index.findIndexForBucket("   "))

        val emptyQ = index.buckets.first { it.label == "Q" }
        assertFalse(emptyQ.isEnabled)
        assertNull(index.resolveBucketJump(emptyQ))

        val populatedS = index.buckets.first { it.label == "S" }
        assertTrue(populatedS.isEnabled)
        assertEquals(4, index.resolveBucketJump(populatedS))
    }

    @Test
    fun bucketForChannelName_doesNotStripNetworkNamesIntoGhostBuckets() {
        assertEquals("H", ChannelAlphaIndexer.bucketForChannelName("HBO - Zone"))
        assertEquals("H", ChannelAlphaIndexer.bucketForChannelName("HBO - West"))
        assertEquals("C", ChannelAlphaIndexer.bucketForChannelName("CBS - HD"))
        assertEquals("F", ChannelAlphaIndexer.bucketForChannelName("FOX - HD"))
        assertEquals("U", ChannelAlphaIndexer.bucketForChannelName("USA - HD"))
        assertEquals("H", ChannelAlphaIndexer.bucketForChannelName("US: HBO - Zone"))
    }
}
