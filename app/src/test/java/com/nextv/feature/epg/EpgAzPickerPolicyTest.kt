package com.nextv.feature.epg

import com.nextv.feature.livetv.ChannelAlphaIndexer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class EpgAzPickerPolicyTest {

    @Test
    fun selectBucket_returnsExactIndexForPopulatedAndNullNoOpForEmptyBuckets() {
        val index = ChannelAlphaIndexer.buildIndex(
            listOf(
                "24/7 Movies",
                "ABC News",
                "HBO East",
                "HBO Zone",
                "Showtime",
            ),
        )

        // Ensure H is populated so any fallback-to-H bug would immediately fail.
        assertEquals(2, EpgAzPickerPolicy.selectBucket(index, "H"))

        // Populated buckets jump directly to their exact first channel index.
        assertEquals(0, EpgAzPickerPolicy.selectBucket(index, "#"))
        assertEquals(1, EpgAzPickerPolicy.selectBucket(index, "A"))
        assertEquals(1, EpgAzPickerPolicy.selectBucket(index, " a "))
        assertEquals(4, EpgAzPickerPolicy.selectBucket(index, "S"))

        // Empty/unpopulated/blank buckets are strict no-ops (null, never H or nearest letter).
        assertNull(EpgAzPickerPolicy.selectBucket(index, "B"))
        assertNull(EpgAzPickerPolicy.selectBucket(index, "G"))
        assertNull(EpgAzPickerPolicy.selectBucket(index, "Q"))
        assertNull(EpgAzPickerPolicy.selectBucket(index, "W"))
        assertNull(EpgAzPickerPolicy.selectBucket(index, "Z"))
        assertNull(EpgAzPickerPolicy.selectBucket(index, ""))
        assertNull(EpgAzPickerPolicy.selectBucket(index, "   "))
    }

    @Test
    fun initialFocusBucketLabel_prefersActiveWhenPopulatedElseFirstPopulated() {
        val index = ChannelAlphaIndexer.buildIndex(
            listOf(
                "AMC",
                "HBO East",
                "Showtime",
            ),
        )

        assertEquals("H", EpgAzPickerPolicy.initialFocusBucketLabel(index, "H"))
        assertEquals("H", EpgAzPickerPolicy.initialFocusBucketLabel(index, "h"))
        assertEquals("A", EpgAzPickerPolicy.initialFocusBucketLabel(index, "Q"))
        assertEquals("A", EpgAzPickerPolicy.initialFocusBucketLabel(index, null))

        val emptyIndex = ChannelAlphaIndexer.buildIndex(emptyList())
        assertNull(EpgAzPickerPolicy.initialFocusBucketLabel(emptyIndex, "A"))
    }
}
