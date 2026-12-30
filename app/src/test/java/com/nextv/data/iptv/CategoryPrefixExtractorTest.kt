package com.nextv.data.iptv

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CategoryPrefixExtractorTest {

    @Test
    fun extractPrefix_handlesDelimitersBracketsAndLeadingTags() {
        assertEquals("US", CategoryPrefixExtractor.extractPrefix("US | Sports"))
        assertEquals("US", CategoryPrefixExtractor.extractPrefix("[US] Entertainment"))
        assertEquals("UK", CategoryPrefixExtractor.extractPrefix("(UK) News HD"))
        assertEquals("CA", CategoryPrefixExtractor.extractPrefix("CA: Movies"))
        assertEquals("SPORTS", CategoryPrefixExtractor.extractPrefix("Sports - Soccer"))
        assertEquals("KIDS", CategoryPrefixExtractor.extractPrefix("Kids Cartoons"))
        assertEquals("ID", CategoryPrefixExtractor.extractPrefix("|ID| Local"))
        assertNull(CategoryPrefixExtractor.extractPrefix("   "))
        assertNull(CategoryPrefixExtractor.extractPrefix("All Channels"))
        assertNull(CategoryPrefixExtractor.extractPrefix("General"))
    }

    @Test
    fun extractPrefixes_filtersSingletonsSortsByCountAndCapsList() {
        val names = listOf(
            "US | News",
            "US | Sports",
            "US | Movies",
            "UK | Sports",
            "UK | News",
            "Sports - NBA",
            "Sports - NHL",
            "Sports - MLB",
            "Sports - NFL",
            "CA | Local", // singleton (< 2) must be excluded
            "All | Everything", // generic ALL must be excluded
        )
        val chips = CategoryPrefixExtractor.extractPrefixes(names, minGroupCount = 2, maxChips = 10)
        assertEquals(
            listOf(
                CategoryPrefixChip("SPORTS", 4),
                CategoryPrefixChip("US", 3),
                CategoryPrefixChip("UK", 2),
            ),
            chips,
        )

        val capped = CategoryPrefixExtractor.extractPrefixes(names, minGroupCount = 2, maxChips = 2)
        assertEquals(listOf("SPORTS", "US"), capped.map { it.prefix })
    }

    @Test
    fun matchesPrefix_matchesCleanlyAndAllowsAll() {
        assertTrue(CategoryPrefixExtractor.matchesPrefix("US | News", null))
        assertTrue(CategoryPrefixExtractor.matchesPrefix("US | News", "ALL"))
        assertTrue(CategoryPrefixExtractor.matchesPrefix("US | News", "us"))
        assertTrue(CategoryPrefixExtractor.matchesPrefix("[US] Movies", "US"))
        assertTrue(CategoryPrefixExtractor.matchesPrefix("Sports - EPL", "SPORTS"))
        assertFalse(CategoryPrefixExtractor.matchesPrefix("UK | Sports", "US"))
        assertFalse(CategoryPrefixExtractor.matchesPrefix("ID | News", "SPORTS"))
    }
}
