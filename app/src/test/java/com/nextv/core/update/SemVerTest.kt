package com.nextv.core.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SemVerTest {

    @Test
    fun parse_handlesPrefixShortFormAndPreRelease() {
        assertEquals(SemVer(1, 2, 3, null), SemVer.parse("v1.2.3"))
        assertEquals(SemVer(0, 10, 0, null), SemVer.parse("0.10"))
        assertEquals(SemVer(2, 0, 1, "beta.1"), SemVer.parse("V2.0.1-beta.1"))
        assertNull(SemVer.parse("not-a-version"))
        assertNull(SemVer.parse(""))
    }

    @Test
    fun isNewer_comparesNumericallyAndRanksStableAbovePreRelease() {
        assertTrue(SemVer.isNewer("v0.2.0", "0.1.0"))
        assertTrue(SemVer.isNewer("v0.10.0", "0.2.0"))
        assertTrue(SemVer.isNewer("1.0.0", "1.0.0-rc.1"))
        assertTrue(SemVer.isNewer("1.0.0-beta.2", "1.0.0-beta.1"))

        assertFalse(SemVer.isNewer("v0.1.0", "0.1.0"))
        assertFalse(SemVer.isNewer("v0.1.0", "0.2.0"))
        assertFalse(SemVer.isNewer("1.0.0-beta.1", "1.0.0"))
        assertFalse(SemVer.isNewer("invalid", "0.1.0"))
    }
}
