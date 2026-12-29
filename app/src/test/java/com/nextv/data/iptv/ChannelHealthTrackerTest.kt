package com.nextv.data.iptv

import com.nextv.core.network.NexTVHttpClientFactory
import com.nextv.data.cache.StartupSnapshotCache
import kotlinx.coroutines.CancellationException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException
import java.util.concurrent.atomic.AtomicLong

class ChannelHealthTrackerTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val json = NexTVHttpClientFactory.createNexTVJson()

    private fun healthFile(): File =
        File(File(tempFolder.root, StartupSnapshotCache.SNAPSHOTS_DIR_NAME), ChannelHealthTracker.FILE_NAME)

    @Test
    fun atomicRoundTrip_incrementsFlagsAtTwo_andResetsOnSuccess() {
        val now = AtomicLong(1_700_000_000_000L)
        val file = healthFile()
        val tracker = ChannelHealthTracker(healthFile = file, json = json, nowProvider = now::get)

        assertEquals(0, tracker.consecutiveFailures(42L))
        assertFalse(tracker.isFlaggedDead(42L))

        val first = tracker.recordFailure(42L, "HTTP 404 Not Found")
        assertEquals(1, first.consecutiveFailures)
        assertFalse(first.isFlaggedDead)
        assertEquals("HTTP 404 Not Found", first.lastErrorReason)
        assertEquals(now.get(), first.lastFailureEpochMs)

        now.addAndGet(5_000L)
        val second = tracker.recordFailure(42L, "Connection timed out")
        assertEquals(2, second.consecutiveFailures)
        assertTrue(second.isFlaggedDead)
        assertTrue(tracker.isFlaggedDead(42L))

        // No temp files left behind
        val files = file.parentFile?.listFiles().orEmpty()
        assertTrue(files.none { it.name.endsWith(".tmp") })
        assertTrue(file.exists())

        // Reloading from disk preserves exact counts
        val reloaded = ChannelHealthTracker(healthFile = file, json = json, nowProvider = now::get)
        val record = reloaded.getRecord(42L)
        assertNotNull(record)
        assertEquals(2, record!!.consecutiveFailures)
        assertEquals("Connection timed out", record.lastErrorReason)
        assertTrue(reloaded.isFlaggedDead(42L))

        // STATE_READY / first frame resets count to 0 and clears persisted entry
        reloaded.recordSuccess(42L)
        assertEquals(0, reloaded.consecutiveFailures(42L))
        assertFalse(reloaded.isFlaggedDead(42L))
        assertNull(reloaded.getRecord(42L))

        val reloadedAfterReset = ChannelHealthTracker(healthFile = file, json = json, nowProvider = now::get)
        assertEquals(0, reloadedAfterReset.consecutiveFailures(42L))
    }

    @Test
    fun corruptFile_fallsBackSafelyAndDeletesBadJson() {
        val file = healthFile()
        file.parentFile?.mkdirs()
        file.writeText("{broken-json", Charsets.UTF_8)

        val tracker = ChannelHealthTracker(healthFile = file, json = json)
        assertEquals(0, tracker.consecutiveFailures(10L))
        assertFalse(file.exists())

        // Subsequent writes recover cleanly
        val rec = tracker.recordFailure(10L, "Stream unreachable")
        assertEquals(1, rec.consecutiveFailures)
        assertTrue(file.exists())
    }

    @Test
    fun genuineLiveFailureFilter_ignoresCancellations() {
        assertFalse(isGenuineLiveStreamFailure(null))
        assertFalse(isGenuineLiveStreamFailure(CancellationException("user zapped")))
        assertFalse(isGenuineLiveStreamFailure(RuntimeException("wrapped", CancellationException("stop"))))
        assertTrue(isGenuineLiveStreamFailure(IOException("HTTP 502")))
    }

    @Test
    fun buildLiveErrorOverlayModel_promotesHideChannelAtThreshold() {
        val singleFailure = buildLiveErrorOverlayModel(
            isLive = true,
            canHideChannel = true,
            canRetry = true,
            rawErrorMessage = "Stream unavailable (HTTP 404).",
            consecutiveFailures = 1,
        )
        assertEquals("Playback Error", singleFailure.headline)
        assertTrue(singleFailure.showHideChannel)
        assertEquals(LiveErrorPrimaryAction.RETRY, singleFailure.primaryAction)
        assertEquals("Stream unavailable (HTTP 404).", singleFailure.message)

        val repeatedFailure = buildLiveErrorOverlayModel(
            isLive = true,
            canHideChannel = true,
            canRetry = true,
            rawErrorMessage = "Stream unavailable (HTTP 404).",
            consecutiveFailures = 2,
        )
        assertEquals("Channel Unavailable", repeatedFailure.headline)
        assertTrue(repeatedFailure.showHideChannel)
        assertEquals(LiveErrorPrimaryAction.HIDE_CHANNEL, repeatedFailure.primaryAction)
        assertEquals(
            "Failed to load 2 times in a row — hide this channel from your guide?",
            repeatedFailure.message,
        )
        assertEquals("Stream unavailable (HTTP 404).", repeatedFailure.secondaryDetail)

        val vodFailure = buildLiveErrorOverlayModel(
            isLive = false,
            canHideChannel = false,
            canRetry = true,
            rawErrorMessage = "Network error",
            consecutiveFailures = 5,
        )
        assertFalse(vodFailure.showHideChannel)
        assertEquals(LiveErrorPrimaryAction.RETRY, vodFailure.primaryAction)
    }

    @Test
    fun startupSnapshotCachePrune_preservesChannelHealthJsonEvenWhenOld() {
        val now = AtomicLong(1_700_000_000_000L)
        val dir = File(tempFolder.root, StartupSnapshotCache.SNAPSHOTS_DIR_NAME).apply { mkdirs() }
        val health = File(dir, ChannelHealthTracker.FILE_NAME).apply {
            writeText("""{"version":1,"entries":{}}""", Charsets.UTF_8)
            setLastModified(now.get() - StartupSnapshotCache.MAX_RETENTION_MS - 60_000L)
        }
        val cache = StartupSnapshotCache(
            snapshotsDir = dir,
            json = json,
            nowProvider = now::get,
        )
        cache.pruneUnusedAndStale()
        assertTrue(health.exists())
    }
}
