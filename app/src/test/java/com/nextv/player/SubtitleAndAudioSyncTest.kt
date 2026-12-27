package com.nextv.player

import android.app.Application
import android.content.Context
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.text.Cue
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.nextv.core.crypto.PairingSubmission
import com.nextv.core.crypto.PlaybackPrefs
import com.nextv.core.crypto.SubtitleColorPreset
import com.nextv.core.crypto.SubtitleEdgeStyle
import com.nextv.core.crypto.SubtitleScale
import com.nextv.core.crypto.VaultRepository
import com.nextv.core.crypto.VaultSecrets
import com.nextv.core.crypto.VideoAspectRatioMode
import com.nextv.data.backup.VigilBackupManager
import com.nextv.data.db.NexTVDatabase
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.nio.ByteBuffer
import java.nio.ByteOrder

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class SubtitleAndAudioSyncTest {

    private lateinit var database: NexTVDatabase

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room
            .inMemoryDatabaseBuilder(context, NexTVDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun subtitleDelayBuffer_clampsFormatsAndTimeShiftsCuesCleanly() {
        assertEquals(-10_000L, SubtitleDelayBuffer.clampDelayMs(-25_000L))
        assertEquals(10_000L, SubtitleDelayBuffer.clampDelayMs(25_000L))
        assertEquals(250L, SubtitleDelayBuffer.clampDelayMs(250L))
        assertEquals("0.0s", SubtitleDelayBuffer.formatDelayLabel(0L))
        assertEquals("+0.25s", SubtitleDelayBuffer.formatDelayLabel(250L))
        assertEquals("-1.50s", SubtitleDelayBuffer.formatDelayLabel(-1_500L))

        val buffer = SubtitleDelayBuffer()
        val cueA = listOf(Cue.Builder().setText("Line A").build())
        val cueB = listOf(Cue.Builder().setText("Line B").build())

        buffer.record(mediaPositionMs = 1_000L, cues = cueA)
        buffer.record(mediaPositionMs = 3_000L, cues = cueB)

        // No delay: exact media position matching
        assertEquals("Line A", buffer.resolveCues(currentPositionMs = 1_500L, delayMs = 0L).single().text.toString())
        assertEquals("Line B", buffer.resolveCues(currentPositionMs = 3_200L, delayMs = 0L).single().text.toString())

        // Positive delay (+1000ms): at t=1500ms target is 500ms (nothing yet); at t=2000ms Line A appears
        assertTrue(buffer.resolveCues(currentPositionMs = 1_500L, delayMs = 1_000L).isEmpty())
        assertEquals("Line A", buffer.resolveCues(currentPositionMs = 2_000L, delayMs = 1_000L).single().text.toString())
        assertEquals("Line A", buffer.resolveCues(currentPositionMs = 3_500L, delayMs = 1_000L).single().text.toString())
        assertEquals("Line B", buffer.resolveCues(currentPositionMs = 4_000L, delayMs = 1_000L).single().text.toString())

        // Negative delay (-1000ms): at t=2000ms target is 3000ms so Line B appears early
        assertEquals("Line B", buffer.resolveCues(currentPositionMs = 2_000L, delayMs = -1_000L).single().text.toString())

        buffer.clear()
        assertFalse(buffer.hasEntries())
        assertTrue(buffer.resolveCues(currentPositionMs = 5_000L, delayMs = 0L).isEmpty())
    }

    @Test
    fun audioDelayProcessor_bypassesAt0ms_andDelaysAndDrainsPcmAtPositiveDelay() {
        val format = AudioProcessor.AudioFormat(
            /* sampleRate = */ 1_000,
            /* channelCount = */ 1,
            /* encoding = */ C.ENCODING_PCM_16BIT,
        )
        val processor = AudioDelayProcessor()
        processor.configure(format)
        assertEquals(0, processor.getDelayMs())
        assertFalse(processor.isActive)

        // At 100ms with 1000 Hz mono 16-bit PCM: 100 frames * 2 bytes = 200 bytes delay.
        processor.setDelayMs(100)
        processor.flush(AudioProcessor.StreamMetadata.DEFAULT)
        assertTrue(processor.isActive)

        val inputShorts = ShortArray(150) { idx -> (idx + 1).toShort() }
        val inputBuffer = ByteBuffer.allocateDirect(inputShorts.size * 2).order(ByteOrder.nativeOrder())
        inputShorts.forEach { inputBuffer.putShort(it) }
        inputBuffer.flip()

        processor.queueInput(inputBuffer)
        val delayedOut = processor.output
        val outShorts = ShortArray(delayedOut.remaining() / 2)
        delayedOut.order(ByteOrder.nativeOrder()).asShortBuffer().get(outShorts)

        // First 100 samples must be silence, next 50 samples must be input[0..49]
        val expectedFirst = ShortArray(150) { idx -> if (idx < 100) 0 else (idx - 99).toShort() }
        assertArrayEquals(expectedFirst, outShorts)

        // Drain remaining 100 delayed samples at EOF
        processor.queueEndOfStream()
        val tailOut = processor.output
        val tailShorts = ShortArray(tailOut.remaining() / 2)
        tailOut.order(ByteOrder.nativeOrder()).asShortBuffer().get(tailShorts)
        val expectedTail = ShortArray(100) { idx -> (51 + idx).toShort() }
        assertArrayEquals(expectedTail, tailShorts)
    }

    @Test
    fun backupRoundTrip_andLegacyV1JsonWithoutPhase19Fields_restoreSafely() = runBlocking {
        val vault = FakeSyncVaultRepository()
        val manager = VigilBackupManager(vault, database) { 1_700_000_000_000L }

        val customPrefs = PlaybackPrefs(
            subtitleScale = SubtitleScale.EXTRA_LARGE,
            subtitleColor = SubtitleColorPreset.SOFT_YELLOW,
            subtitleEdgeStyle = SubtitleEdgeStyle.OUTLINE,
            subtitleBackgroundOpacity = 35,
            subtitleBottomPaddingFraction = 0.14f,
            defaultAspectRatio = VideoAspectRatioMode.ZOOM,
            pinnedLiveCategories = listOf("Sports", "News"),
        )
        vault.updatePlaybackPrefs { customPrefs }

        val exportedJson = manager.exportBackupJson(includeSecrets = false)

        val targetVault = FakeSyncVaultRepository()
        val targetManager = VigilBackupManager(targetVault, database) { 1_700_000_100_000L }
        targetManager.importBackupJson(exportedJson)

        val roundTripped = targetVault.playbackPrefs.first()
        assertEquals(SubtitleScale.EXTRA_LARGE, roundTripped.subtitleScale)
        assertEquals(SubtitleColorPreset.SOFT_YELLOW, roundTripped.subtitleColor)
        assertEquals(SubtitleEdgeStyle.OUTLINE, roundTripped.subtitleEdgeStyle)
        assertEquals(35, roundTripped.subtitleBackgroundOpacity)
        assertEquals(0.14f, roundTripped.subtitleBottomPaddingFraction, 0.001f)
        assertEquals(VideoAspectRatioMode.ZOOM, roundTripped.defaultAspectRatio)
        assertEquals(listOf("Sports", "News"), roundTripped.pinnedLiveCategories)

        // Legacy v1 JSON missing every Phase 19 field must still import cleanly with safe defaults
        val legacyJson = """
            {
              "version": 1,
              "exportedAtEpochMillis": 1700000000000,
              "includesSecrets": false,
              "playbackPrefs": {
                "liveStreamFormat": "HLS",
                "autoReconnectLive": false,
                "subtitleScale": "LARGE",
                "skipIntroMode": "BUTTON",
                "autoPlayNextMode": "OFF",
                "smartPlayEnabled": true,
                "preferredQuality": "FHD_1080P",
                "maxFileSizeGb": 12,
                "excludeCamRips": true
              }
            }
        """.trimIndent()

        targetManager.importBackupJson(legacyJson)
        val importedLegacy = targetVault.playbackPrefs.first()
        assertEquals(SubtitleScale.LARGE, importedLegacy.subtitleScale)
        assertEquals(SubtitleColorPreset.WHITE, importedLegacy.subtitleColor)
        assertEquals(SubtitleEdgeStyle.DROP_SHADOW, importedLegacy.subtitleEdgeStyle)
        assertEquals(70, importedLegacy.subtitleBackgroundOpacity)
        assertEquals(0.08f, importedLegacy.subtitleBottomPaddingFraction, 0.001f)
        assertEquals(VideoAspectRatioMode.FIT, importedLegacy.defaultAspectRatio)
        assertTrue(importedLegacy.pinnedLiveCategories.isEmpty())
    }

    private class FakeSyncVaultRepository : VaultRepository {
        private val secretsFlow = MutableStateFlow(VaultSecrets())
        private val prefsFlow = MutableStateFlow(PlaybackPrefs())

        override val secrets: Flow<VaultSecrets> = secretsFlow
        override val playbackPrefs: Flow<PlaybackPrefs> = prefsFlow
        override suspend fun currentSecrets(): VaultSecrets = secretsFlow.value
        override suspend fun applyPairingUpdate(submission: PairingSubmission) = Unit
        override suspend fun updateXtreamSource(serverUrl: String, username: String, password: String) = Unit
        override suspend fun updateM3uSource(m3uUrl: String, xmltvUrl: String) = Unit
        override suspend fun clearIptvConfig() = Unit
        override suspend fun updateRealDebridToken(token: String) = Unit
        override suspend fun clearRealDebridToken() = Unit
        override suspend fun updateTmdbApiKey(apiKey: String) = Unit
        override suspend fun clearTmdbApiKey() = Unit
        override suspend fun addAddonManifestUrl(rawUrl: String) = Unit
        override suspend fun setAddonEnabled(addonId: String, enabled: Boolean) = Unit
        override suspend fun removeAddon(addonId: String, manifestUrl: String) = Unit
        override suspend fun updatePlaybackPrefs(transform: (PlaybackPrefs) -> PlaybackPrefs) {
            prefsFlow.value = transform(prefsFlow.value)
        }
    }
}
