package com.nextv.data.iptv

import android.app.Application
import com.google.crypto.tink.KeyTemplates
import com.google.crypto.tink.KeysetHandle
import com.google.crypto.tink.RegistryConfiguration
import com.google.crypto.tink.StreamingAead
import com.google.crypto.tink.streamingaead.StreamingAeadConfig
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.GZIPOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class LocalM3uPlaylistStoreTest {

    @get:Rule
    val tempDir = TemporaryFolder()

    private fun createStore(): LocalM3uPlaylistStore {
        StreamingAeadConfig.register()
        val streamingAead = KeysetHandle
            .generateNew(KeyTemplates.get("AES256_GCM_HKDF_4KB"))
            .getPrimitive(RegistryConfiguration.get(), StreamingAead::class.java)
        return LocalM3uPlaylistStore(
            storageDir = File(tempDir.root, "m3u_playlists"),
            streamingAeadFactory = { streamingAead },
        )
    }

    @Test
    fun saveFromStream_plainM3u_encryptsAtRestAndRoundTrips() = runTest {
        val store = createStore()
        val secretUrl = "https://provider.example.invalid/live/secret_token_987654/stream1.ts"
        val playlist = """
            #EXTM3U url-tvg="https://epg.example.invalid/guide.xml"
            #EXTINF:-1 tvg-id="news.1" group-title="News",News One
            $secretUrl
        """.trimIndent()
        val rawBytes = playlist.toByteArray(Charsets.UTF_8)

        val result = store.saveFromStream(
            profileId = "prof-plain",
            input = ByteArrayInputStream(rawBytes),
            contentLength = rawBytes.size.toLong(),
        )

        assertEquals("prof-plain", result.profileId)
        assertEquals(rawBytes.size.toLong(), result.byteCount)
        assertFalse(result.isGzipped)
        assertEquals(listOf("https://epg.example.invalid/guide.xml"), result.detectedEpgUrls)
        assertTrue(store.exists("prof-plain"))
        assertTrue(store.fileSizeBytes("prof-plain") > 0L)

        // Verify encrypted on disk (no plaintext leak)
        val encFile = File(tempDir.root, "m3u_playlists/prof-plain.m3u.enc")
        val rawOnDiskUtf8 = encFile.readBytes().toString(Charsets.UTF_8)
        assertFalse(rawOnDiskUtf8.contains("secret_token_987654"))
        assertFalse(rawOnDiskUtf8.contains("News One"))

        // Verify round-trip decrypt matches original bytes exactly
        val decrypted = store.openInputStream("prof-plain")!!.use { it.readBytes() }
        assertEquals(playlist, decrypted.toString(Charsets.UTF_8))

        // Delete removes stored file
        store.delete("prof-plain")
        assertFalse(store.exists("prof-plain"))
        assertNull(store.openInputStream("prof-plain"))
    }

    @Test
    fun saveFromStream_gzippedM3u_validatesDetectsEpgAndDecrypts() = runTest {
        val store = createStore()
        val playlist = """
            #EXTM3U x-tvg-url="https://epg.example.invalid/a.xml, https://epg.example.invalid/b.xml.gz"
            #EXTINF:-1 tvg-id="sports.hd" group-title="Sports",Sports HD
            https://streams.example.invalid/live/sports.m3u8
        """.trimIndent()
        val gzOut = ByteArrayOutputStream()
        GZIPOutputStream(gzOut).use { it.write(playlist.toByteArray(Charsets.UTF_8)) }
        val gzBytes = gzOut.toByteArray()

        val result = store.saveFromStream(
            profileId = "prof-gz",
            input = ByteArrayInputStream(gzBytes),
            contentLength = gzBytes.size.toLong(),
        )

        assertTrue(result.isGzipped)
        assertEquals(
            listOf("https://epg.example.invalid/a.xml", "https://epg.example.invalid/b.xml.gz"),
            result.detectedEpgUrls,
        )

        val parsed = mutableListOf<ParsedM3uChannel>()
        val count = M3uStreamingParser().parse(store.openInputStream("prof-gz")!!) { batch ->
            parsed.addAll(batch)
        }
        assertEquals(1, count)
        assertEquals("Sports HD", parsed.single().name)
    }

    @Test
    fun saveFromStream_rejectsEmptyInvalidAndOversizedWithoutLeavingTempFiles() = runTest {
        val store = createStore()
        val dir = File(tempDir.root, "m3u_playlists")

        var caughtEmpty = false
        try {
            store.saveFromStream("prof-empty", ByteArrayInputStream(ByteArray(0)), 0L)
        } catch (_: LocalM3uUploadException.EmptyFile) {
            caughtEmpty = true
        }
        assertTrue(caughtEmpty)

        val badBytes = "<html><body>Not an M3U playlist</body></html>".toByteArray(Charsets.UTF_8)
        var caughtInvalid = false
        try {
            store.saveFromStream("prof-bad", ByteArrayInputStream(badBytes), badBytes.size.toLong())
        } catch (_: LocalM3uUploadException.InvalidFormat) {
            caughtInvalid = true
        }
        assertTrue(caughtInvalid)
        assertFalse(store.exists("prof-bad"))

        val validBytes = "#EXTM3U\n#EXTINF:-1,Ch\nhttps://example.invalid/1.ts\n".toByteArray(Charsets.UTF_8)
        var caughtTooLarge = false
        try {
            store.saveFromStream(
                profileId = "prof-big",
                input = ByteArrayInputStream(validBytes),
                contentLength = validBytes.size.toLong(),
                maxBytes = 10L,
            )
        } catch (_: LocalM3uUploadException.TooLarge) {
            caughtTooLarge = true
        }
        assertTrue(caughtTooLarge)
        assertNotNull(dir)
        assertTrue(dir.listFiles().orEmpty().none { it.name.endsWith(".tmp.enc") })
    }

    @Test
    fun sanitizeFilename_stripsPathsAndDefaults() {
        assertEquals("playlist.m3u", LocalM3uPlaylistStore.sanitizeFilename(""))
        assertEquals("my_list.m3u8", LocalM3uPlaylistStore.sanitizeFilename("C:\\Users\\test\\my_list.m3u8"))
        assertEquals("iptv.m3u.gz", LocalM3uPlaylistStore.sanitizeFilename("/tmp/dir/iptv.m3u.gz"))
    }
}
