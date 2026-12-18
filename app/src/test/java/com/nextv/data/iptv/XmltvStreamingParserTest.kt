package com.nextv.data.iptv

import android.app.Application
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.time.Instant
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
}
