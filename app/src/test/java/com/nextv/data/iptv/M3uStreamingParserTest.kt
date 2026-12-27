package com.nextv.data.iptv

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.GZIPOutputStream

class M3uStreamingParserTest {

    private val parser = M3uStreamingParser()

    @Test
    fun parse_extractsQuotedAttributesCommasExtGrpFallbackAndBatches() = runTest {
        val playlist = """
            #EXTM3U
            #EXTINF:-1 tvg-id="cnn.us" tvg-name="News, International" tvg-logo="https://cdn.example.invalid/cnn.png" group-title="News, US & World" tvg-chno="101",CNN International HD
            https://streams.example.invalid/live/cnn.m3u8
            #EXTINF:-1 tvg-id="espn.us" tvg-logo="https://cdn.example.invalid/espn.png",Arena Sports
            #EXTGRP:Sports Network
            https://streams.example.invalid/live/espn.ts
            #EXTINF:-1 group-title="Kids",Cartoon Stream
            https://streams.example.invalid/live/kids.m3u8
            #EXTINF:0 tvg-name="Science Channel",
            https://streams.example.invalid/live/science.ts
            https://streams.example.invalid/live/bare_feed.ts
        """.trimIndent()

        val emittedBatches = mutableListOf<List<ParsedM3uChannel>>()
        val total = parser.parse(
            inputStream = ByteArrayInputStream(playlist.toByteArray(Charsets.UTF_8)),
            batchSize = 2,
        ) { batch ->
            emittedBatches.add(batch)
        }

        assertEquals(5, total)
        assertEquals(listOf(2, 2, 1), emittedBatches.map { it.size })

        val all = emittedBatches.flatten()
        assertEquals("CNN International HD", all[0].name)
        assertEquals("cnn.us", all[0].tvgId)
        assertEquals("News, International", all[0].tvgName)
        assertEquals("https://cdn.example.invalid/cnn.png", all[0].logoUrl)
        assertEquals("News, US & World", all[0].groupTitle)
        assertEquals(101, all[0].channelNumber)

        assertEquals("Arena Sports", all[1].name)
        assertEquals("Sports Network", all[1].groupTitle)
        assertEquals(2, all[1].channelNumber)
        assertEquals(3, all[2].channelNumber)

        assertEquals("Science Channel", all[3].name)
        assertEquals(4, all[3].channelNumber)
        assertEquals("bare_feed.ts", all[4].name)
        assertEquals(5, all[4].channelNumber)
    }

    @Test
    fun parse_assignsSequentialChannelNumbersWhenTvgChnoMissingOrZero() = runTest {
        val playlist = """
            #EXTM3U
            #EXTINF:-1 tvg-id="ch1",First Channel
            https://streams.example.invalid/live/1.m3u8
            #EXTINF:-1 tvg-id="ch2" tvg-chno="0",Zero Chno Channel
            https://streams.example.invalid/live/2.m3u8
            #EXTINF:-1 tvg-id="ch3" tvg-chno="42",Explicit Channel
            https://streams.example.invalid/live/3.m3u8
            #EXTINF:-1 tvg-id="ch4" channel-number="-5",Negative Chno Channel
            https://streams.example.invalid/live/4.m3u8
        """.trimIndent()

        val parsed = mutableListOf<ParsedM3uChannel>()
        val total = parser.parse(
            inputStream = ByteArrayInputStream(playlist.toByteArray(Charsets.UTF_8)),
            batchSize = 10,
        ) { batch ->
            parsed.addAll(batch)
        }

        assertEquals(4, total)
        assertEquals(listOf(1, 2, 42, 4), parsed.map { it.channelNumber })
    }

    @Test
    fun parse_automaticallyDecompressesGzipStreamWithBom() = runTest {
        val rawM3u = "\uFEFF#EXTM3U\n" +
            "#EXTINF:-1 tvg-id=\"doc.hd\" group-title=\"Docs\",Discovery Mock\n" +
            "https://streams.example.invalid/doc.m3u8\n"

        val baos = ByteArrayOutputStream()
        GZIPOutputStream(baos).use { gzip ->
            gzip.write(rawM3u.toByteArray(Charsets.UTF_8))
        }

        val parsed = mutableListOf<ParsedM3uChannel>()
        val total = parser.parse(
            inputStream = ByteArrayInputStream(baos.toByteArray()),
            batchSize = 10,
        ) { batch ->
            parsed.addAll(batch)
        }

        assertEquals(1, total)
        assertEquals("Discovery Mock", parsed.single().name)
        assertEquals("doc.hd", parsed.single().tvgId)
        assertEquals("Docs", parsed.single().groupTitle)
    }

    @Test
    fun extractHeaderEpgUrls_andParseCallback_extractsSingleAndCommaSeparatedUrls() = runTest {
        val header = """#EXTM3U url-tvg="https://epg.example.invalid/one.xml,https://epg.example.invalid/two.xml.gz" x-tvg-url="http://epg.example.invalid/three.xml, ftp://skip.invalid/bad.xml" """
        assertEquals(
            listOf(
                "https://epg.example.invalid/one.xml",
                "https://epg.example.invalid/two.xml.gz",
                "http://epg.example.invalid/three.xml",
            ),
            parser.extractHeaderEpgUrls(header),
        )

        val playlist = """
            $header
            #EXTINF:-1 tvg-id="c1",Channel One
            https://streams.example.invalid/1.m3u8
        """.trimIndent()
        val capturedHeaderUrls = mutableListOf<String>()
        val total = parser.parse(
            inputStream = ByteArrayInputStream(playlist.toByteArray(Charsets.UTF_8)),
            onHeaderEpgUrls = { urls -> capturedHeaderUrls.addAll(urls) },
        ) { }

        assertEquals(1, total)
        assertEquals(
            listOf(
                "https://epg.example.invalid/one.xml",
                "https://epg.example.invalid/two.xml.gz",
                "http://epg.example.invalid/three.xml",
            ),
            capturedHeaderUrls,
        )
    }
}
