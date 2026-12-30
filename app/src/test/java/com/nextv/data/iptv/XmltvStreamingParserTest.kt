package com.nextv.data.iptv

import android.app.Application
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.time.Instant
import java.time.OffsetDateTime
import java.util.zip.GZIPOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class XmltvStreamingParserTest {

    private val parser = XmltvStreamingParser()

    @Test
    fun parseXmltvTimestamp_normalizesAllOffsetsToUtcEpochMillis() {
        val expectedUtc = Instant.parse("2026-12-18T10:00:00Z").toEpochMilli()

        assertEquals(expectedUtc, XmltvStreamingParser.parseXmltvTimestamp("20261218100000 +0000"))
        assertEquals(expectedUtc, XmltvStreamingParser.parseXmltvTimestamp("20261218050000 -0500"))
        assertEquals(expectedUtc, XmltvStreamingParser.parseXmltvTimestamp("20261218170000 +0700"))
        assertEquals(expectedUtc, XmltvStreamingParser.parseXmltvTimestamp("20261218100000"))
        assertEquals(expectedUtc, XmltvStreamingParser.parseXmltvTimestamp("202612181000 +0000"))
    }

    @Test
    fun parse_filtersWindowHandlesGzipAndEmitsBatches() = runTest {
        val now = Instant.parse("2026-12-18T12:00:00Z").toEpochMilli()
        val xmltv = """
            <?xml version="1.0" encoding="UTF-8"?>
            <tv>
              <channel id="ch.news"><display-name>News HD</display-name></channel>
              <programme start="20261218070000 +0000" stop="20261218090000 +0000" channel="ch.news">
                <title>Expired Old Show</title>
              </programme>
              <programme start="20261218063000 -0500" stop="20261218073000 -0500" channel="ch.news">
                <title>Noon Headlines</title>
                <desc>Top stories &amp; weather</desc>
                <category>News</category>
                <icon src="https://cdn.example.invalid/noon.png" />
              </programme>
              <programme start="20261218193000 +0700" stop="20261218203000 +0700" channel="ch.news">
                <title>Afternoon Briefing</title>
              </programme>
              <programme start="20261218150000" stop="20261218160000" channel="ch.news">
                <title>Afternoon Documentary</title>
              </programme>
              <programme start="20261219120000 +0000" stop="20261219130000 +0000" channel="ch.sports">
                <title>Match Replay</title>
              </programme>
              <programme start="20261220000000 +0000" stop="20261220010000 +0000" channel="ch.sports">
                <title>Within 48h Program</title>
              </programme>
              <programme start="20261220140000 +0000" stop="20261220150000 +0000" channel="ch.sports">
                <title>Far Future Program</title>
              </programme>
            </tv>
        """.trimIndent()

        val baos = ByteArrayOutputStream()
        GZIPOutputStream(baos).use { gzip ->
            gzip.write(xmltv.toByteArray(Charsets.UTF_8))
        }

        val emittedBatches = mutableListOf<List<ParsedXmltvProgram>>()
        val total = parser.parse(
            inputStream = ByteArrayInputStream(baos.toByteArray()),
            nowEpochMillis = now,
            batchSize = 2,
        ) { batch ->
            emittedBatches.add(batch)
        }

        assertEquals(5, total)
        assertEquals(listOf(2, 2, 1), emittedBatches.map { it.size })

        val all = emittedBatches.flatten()
        assertEquals(
            listOf(
                "Noon Headlines",
                "Afternoon Briefing",
                "Afternoon Documentary",
                "Match Replay",
                "Within 48h Program",
            ),
            all.map { it.title },
        )
        assertEquals("Top stories & weather", all[0].description)
        assertEquals("News", all[0].category)
        assertEquals("https://cdn.example.invalid/noon.png", all[0].iconUrl)
        assertNotNull(all[0].startEpoch)
    }

    @Test
    fun parseXmltvTimestamp_matchesJavaTimeAcrossEdgeCasesAndRejectsInvalidInputs() {
        val validCases = listOf(
            "19700101000000 Z" to "1970-01-01T00:00:00Z",
            "19700101000000Z" to "1970-01-01T00:00:00Z",
            "19700101000000 UTC" to "1970-01-01T00:00:00Z",
            "19700101000000 utc" to "1970-01-01T00:00:00Z",
            "20000229235959 +0000" to "2000-02-29T23:59:59Z",
            "20240229123045 +05:30" to "2024-02-29T12:30:45+05:30",
            "20240229123045 -03:30" to "2024-02-29T12:30:45-03:30",
            "202612181000 +1800" to "2026-12-18T10:00:00+18:00",
            "20261218100000 -1800" to "2026-12-18T10:00:00-18:00",
            "  20261218100000+0000  " to "2026-12-18T10:00:00Z",
            "202612181000" to "2026-12-18T10:00:00Z",
            "20261218100030" to "2026-12-18T10:00:30Z",
        )
        for ((xmltvInput, isoExpected) in validCases) {
            val expected = OffsetDateTime.parse(isoExpected).toInstant().toEpochMilli()
            assertEquals("Mismatch for '$xmltvInput'", expected, XmltvStreamingParser.parseXmltvTimestamp(xmltvInput))
        }

        val invalidCases = listOf(
            null,
            "",
            "   ",
            "20261218100",
            "2026121810005",
            "20260229120000 +0000", // non-leap year
            "21000229120000 +0000", // century non-leap year
            "20261301120000 +0000", // month 13
            "20261232120000 +0000", // day 32
            "20261218240000 +0000", // hour 24
            "20261218126000 +0000", // minute 60
            "20261218120060 +0000", // second 60
            "20261218120000 +1830", // > +18:00
            "20261218120000 +1900", // > +18:00
            "20261218120000 -1801", // < -18:00
            "20261218120000 +05:60", // offset minute 60
            "20261218120000 +050", // truncated offset
            "20261218120000 EST", // unsupported named offset
            "20261218120000 +0000 extra", // trailing garbage
        )
        for (badInput in invalidCases) {
            assertNull("Expected null for '$badInput'", XmltvStreamingParser.parseXmltvTimestamp(badInput))
        }
    }

    @Test
    fun parse_fastSkipsRejectedSubtreesWithNestedElementsWithoutLosingValidProgrammes() = runTest {
        val now = Instant.parse("2026-12-18T12:00:00Z").toEpochMilli()
        val xmltv = """
            <?xml version="1.0" encoding="UTF-8"?>
            <tv>
              <programme start="20261210000000 +0000" stop="20261210010000 +0000" channel="ch.old">
                <title>Old Nested Show</title>
                <desc>Should be skipped</desc>
                <credits><actor>Jane Doe</actor><director>John Smith</director></credits>
                <rating system="VCHIP"><value>TV-14</value></rating>
              </programme>
              <programme start="20261218113000 +0000" stop="20261218123000 +0000" channel="ch.keep">
                <title>Live Now</title>
                <desc>Still parsed cleanly</desc>
              </programme>
              <programme start="20261218113000 +0000" stop="20261218123000 +0000" channel="ch.drop">
                <title>Wrong Channel</title>
                <credits><actor>Someone</actor></credits>
              </programme>
              <programme start="20261218123000 +0000" stop="20261218133000 +0000" channel="ch.keep">
                <title>Up Next</title>
              </programme>
            </tv>
        """.trimIndent()

        val tempFile = java.io.File.createTempFile("xmltv_skip_test_", ".xml")
        try {
            tempFile.writeText(xmltv, Charsets.UTF_8)
            val kept = mutableListOf<ParsedXmltvProgram>()
            val total = parser.parseProgrammesFromFile(
                file = tempFile,
                allowedChannelIds = setOf("ch.keep"),
                nowEpochMillis = now,
            ) { batch ->
                kept.addAll(batch)
            }
            assertEquals(2, total)
            assertEquals(listOf("Live Now", "Up Next"), kept.map { it.title })
            assertEquals("Still parsed cleanly", kept[0].description)
        } finally {
            tempFile.delete()
        }
    }
}
