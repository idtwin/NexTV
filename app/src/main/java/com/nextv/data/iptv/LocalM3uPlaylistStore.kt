package com.nextv.data.iptv

import android.content.Context
import com.google.crypto.tink.StreamingAead
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.InputStreamReader
import java.util.zip.ZipException
import javax.inject.Inject
import javax.inject.Provider
import javax.inject.Singleton

sealed class LocalM3uUploadException(message: String) : Exception(message) {
    class EmptyFile : LocalM3uUploadException("Uploaded M3U file is empty.")
    class TooLarge(val maxBytes: Long) :
        LocalM3uUploadException("Uploaded M3U file exceeds the ${maxBytes / (1024L * 1024L)} MB limit.")

    class InvalidFormat(detail: String) : LocalM3uUploadException(detail)
}

data class SavedLocalM3uResult(
    val profileId: String,
    val byteCount: Long,
    val isGzipped: Boolean,
    val detectedEpgUrls: List<String>,
)

/**
 * Stores uploaded M3U / M3U8 / M3U.GZ playlists in app-private storage encrypted
 * with Tink [StreamingAead] so large playlists stream straight to/from disk with bounded RAM.
 */
@Singleton
class LocalM3uPlaylistStore internal constructor(
    private val storageDir: File,
    private val streamingAeadFactory: () -> StreamingAead,
) {
    @Inject
    constructor(
        @ApplicationContext context: Context,
        streamingAeadProvider: Provider<StreamingAead>,
    ) : this(
        storageDir = File(context.filesDir, DIRECTORY_NAME),
        streamingAeadFactory = { streamingAeadProvider.get() },
    )

    private val parser = M3uStreamingParser()

    suspend fun saveFromStream(
        profileId: String,
        input: InputStream,
        contentLength: Long,
        maxBytes: Long = MAX_UPLOAD_BYTES,
    ): SavedLocalM3uResult = withContext(Dispatchers.IO) {
        if (contentLength == 0L) {
            throw LocalM3uUploadException.EmptyFile()
        }
        if (contentLength > maxBytes) {
            throw LocalM3uUploadException.TooLarge(maxBytes)
        }

        val safeId = safeFileKey(profileId)
        val aad = aadFor(profileId)
        if (!storageDir.exists()) {
            storageDir.mkdirs()
        }

        val tmpFile = File(storageDir, "$safeId.tmp.enc")
        val targetFile = File(storageDir, "$safeId.m3u.enc")
        runCatching { tmpFile.delete() }

        val aead = streamingAeadFactory()
        val maxToRead = if (contentLength > 0L) contentLength else (maxBytes + 1L)
        var totalBytesRead = 0L
        var firstByte = -1
        var secondByte = -1

        try {
            aead.newEncryptingStream(FileOutputStream(tmpFile), aad).use { out ->
                val buffer = ByteArray(STREAM_BUFFER_BYTES)
                var remaining = maxToRead
                while (remaining > 0L) {
                    val toRead = minOf(buffer.size.toLong(), remaining).toInt()
                    val read = input.read(buffer, 0, toRead)
                    if (read <= 0) break

                    if (totalBytesRead == 0L) {
                        firstByte = buffer[0].toInt() and 0xFF
                        if (read >= 2) {
                            secondByte = buffer[1].toInt() and 0xFF
                        }
                    } else if (totalBytesRead == 1L && secondByte == -1) {
                        secondByte = buffer[0].toInt() and 0xFF
                    }

                    totalBytesRead += read
                    if (totalBytesRead > maxBytes) {
                        throw LocalM3uUploadException.TooLarge(maxBytes)
                    }
                    out.write(buffer, 0, read)
                    remaining -= read
                }
            }

            if (totalBytesRead == 0L) {
                throw LocalM3uUploadException.EmptyFile()
            }

            val isGzipped = firstByte == GZIP_MAGIC_BYTE_0 && secondByte == GZIP_MAGIC_BYTE_1
            val detectedEpgUrls = validateEncryptedFileAndExtractEpg(aead, tmpFile, aad)

            if (!tmpFile.renameTo(targetFile)) {
                targetFile.delete()
                if (!tmpFile.renameTo(targetFile)) {
                    tmpFile.copyTo(targetFile, overwrite = true)
                    tmpFile.delete()
                }
            }

            SavedLocalM3uResult(
                profileId = profileId,
                byteCount = totalBytesRead,
                isGzipped = isGzipped,
                detectedEpgUrls = detectedEpgUrls,
            )
        } catch (t: Throwable) {
            runCatching { tmpFile.delete() }
            throw t
        }
    }

    fun openInputStream(profileId: String): InputStream? {
        val file = targetFileFor(profileId)
        if (!file.exists() || file.length() <= 0L) return null
        val aead = streamingAeadFactory()
        return aead.newDecryptingStream(FileInputStream(file), aadFor(profileId))
    }

    fun exists(profileId: String): Boolean {
        val file = targetFileFor(profileId)
        return file.exists() && file.length() > 0L
    }

    fun fileSizeBytes(profileId: String): Long {
        val file = targetFileFor(profileId)
        return if (file.exists()) file.length() else 0L
    }

    fun delete(profileId: String) {
        val safeId = safeFileKey(profileId)
        runCatching { File(storageDir, "$safeId.m3u.enc").delete() }
        runCatching { File(storageDir, "$safeId.tmp.enc").delete() }
    }

    fun deleteAll() {
        runCatching {
            storageDir.listFiles()?.forEach { file ->
                runCatching { file.delete() }
            }
        }
    }

    private fun validateEncryptedFileAndExtractEpg(
        aead: StreamingAead,
        encryptedFile: File,
        aad: ByteArray,
    ): List<String> {
        val detectedUrls = LinkedHashSet<String>()
        var foundPlaylistMarker = false
        var nonBlankLines = 0
        var charsRead = 0

        try {
            aead.newDecryptingStream(FileInputStream(encryptedFile), aad).use { decrypted ->
                val unwrapped = GzipStreamDetector.wrapIfGzipped(decrypted)
                BufferedReader(InputStreamReader(unwrapped, Charsets.UTF_8)).use { reader ->
                    var isFirstLine = true
                    while (nonBlankLines < VALIDATION_MAX_LINES && charsRead < VALIDATION_MAX_CHARS) {
                        var line = reader.readLine() ?: break
                        charsRead += line.length + 1
                        if (isFirstLine) {
                            isFirstLine = false
                            line = line.removePrefix(UTF8_BOM)
                        }
                        val trimmed = line.trim()
                        if (trimmed.isEmpty()) continue
                        nonBlankLines++

                        if (trimmed.startsWith("#EXTM3U", ignoreCase = true)) {
                            foundPlaylistMarker = true
                            detectedUrls.addAll(parser.extractHeaderEpgUrls(trimmed))
                        } else if (trimmed.startsWith("#EXTINF:", ignoreCase = true)) {
                            foundPlaylistMarker = true
                        } else if (hasStreamScheme(trimmed)) {
                            foundPlaylistMarker = true
                        }
                    }
                }
            }
        } catch (_: ZipException) {
            throw LocalM3uUploadException.InvalidFormat("Uploaded file is not a valid GZip-compressed M3U playlist.")
        } catch (_: IOException) {
            throw LocalM3uUploadException.InvalidFormat("Uploaded file is not a valid M3U/M3U8 playlist.")
        }

        if (!foundPlaylistMarker) {
            throw LocalM3uUploadException.InvalidFormat("Uploaded file is not a valid M3U/M3U8 playlist.")
        }
        return detectedUrls.toList()
    }

    private fun hasStreamScheme(line: String): Boolean =
        STREAM_SCHEMES.any { scheme -> line.startsWith(scheme, ignoreCase = true) }

    private fun targetFileFor(profileId: String): File =
        File(storageDir, "${safeFileKey(profileId)}.m3u.enc")

    private fun safeFileKey(profileId: String): String {
        val cleaned = profileId.trim().replace(SAFE_KEY_REGEX, "_")
        return cleaned.ifEmpty { "default" }
    }

    private fun aadFor(profileId: String): ByteArray =
        "vigil-m3u:${profileId.trim()}".toByteArray(Charsets.UTF_8)

    companion object {
        const val MAX_UPLOAD_BYTES = 50L * 1024L * 1024L
        private const val DIRECTORY_NAME = "m3u_playlists"
        private const val STREAM_BUFFER_BYTES = 16 * 1024
        private const val VALIDATION_MAX_LINES = 60
        private const val VALIDATION_MAX_CHARS = 64 * 1024
        private const val GZIP_MAGIC_BYTE_0 = 0x1F
        private const val GZIP_MAGIC_BYTE_1 = 0x8B
        private const val UTF8_BOM = "\uFEFF"
        private const val MAX_FILENAME_LENGTH = 120
        private val SAFE_KEY_REGEX = Regex("[^A-Za-z0-9_-]")
        private val STREAM_SCHEMES = listOf("http://", "https://", "rtmp://", "rtsp://", "udp://", "rtp://")

        fun sanitizeFilename(raw: String?): String {
            val base = raw.orEmpty()
                .substringAfterLast('/')
                .substringAfterLast('\\')
                .trim()
                .take(MAX_FILENAME_LENGTH)
            return base.ifEmpty { "playlist.m3u" }
        }
    }
}
