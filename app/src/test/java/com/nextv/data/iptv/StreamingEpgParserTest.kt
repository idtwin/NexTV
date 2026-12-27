package com.nextv.data.iptv

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.time.Instant
import java.util.zip.GZIPOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class StreamingEpgParserTest {

    private lateinit var cacheDir: File
    private val parser = XmltvStreamingParser()

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        cacheDir = File(context.cacheDir, "two_pass_epg_test_${System.nanoTime()}").apply { mkdirs() }
    }

    @After
    fun tearDown() {
        cacheDir.deleteRecursively()
    }

    @Test
    fun parseTwoPassFromStream_filtersUnmatchedChannelsAndOutOfWindowProgrammes_andCleansTempFile() = runTest {
        val now = Instant.parse("2026-12-18T12:00:00Z").toEpochMilli()
        val xmltv = """
            <?xml version="1.0" encoding="UTF-8"?>
            <tv>
              <channel id="ESPN2.us"><display-name>ESPN 2</display-name><display-name>ESPN2 HD</display-name></channel>
              <channel id="UNMATCHED.us"><display-name>Unmatched Channel</display-name></channel>
              <programme start="20261218020000 +0000" stop="20261218050000 +0000" channel="ESPN2.us">
                <title>Too Old (-7h)</title>
              </programme>
              <programme start="20261218060000 +0000" stop="20261218073000 +0000" channel="ESPN2.us">
                <title>Within Past 6h</title>
              </programme>
              <programme start="20261218113000 +0000" stop="20261218130000 +0000" channel="ESPN2.us">
                <title>Live Now</title>
              </programme>
              <programme start="20261218113000 +0000" stop="20261218130000 +0000" channel="UNMATCHED.us">
                <title>Should Discard Unmatched</title>
              </programme>
              <programme start="20261220110000 +0000" stop="20261220120000 +0000" channel="ESPN2.us">
                <title>Within Future 48h</title>
              </programme>
              <programme start="20261220130000 +0000" stop="20261220140000 +0000" channel="ESPN2.us">
                <title>Too Far Future (+49h)</title>
              </programme>
            </tv>
        """.trimIndent()

        val gzBytes = ByteArrayOutputStream().also { out ->
            GZIPOutputStream(out).use { it.write(xmltv.toByteArray(Charsets.UTF_8)) }
        }.toByteArray()

        var scannedCount = 0
        val kept = mutableListOf<ParsedXmltvProgram>()
        val total = parser.parseTwoPassFromStream(
            inputStream = ByteArrayInputStream(gzBytes),
            cacheDir = cacheDir,
            nowEpochMillis = now,
            resolveAllowedChannelIds = { scan ->
                scannedCount = scan.channels.size
                assertTrue(scan.hasExplicitChannelTags)
                setOf("ESPN2.us")
            },
        ) { batch ->
            kept.addAll(batch)
        }

        assertEquals(2, scannedCount)
        assertEquals(3, total)
        assertEquals(
            listOf("Within Past 6h", "Live Now", "Within Future 48h"),
            kept.map { it.title },
        )
        assertTrue(cacheDir.listFiles().orEmpty().isEmpty())
    }
}
