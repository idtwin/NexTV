package com.nextv.player

import android.app.Application
import android.net.Uri
import androidx.media3.common.C
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.HttpDataSource
import androidx.media3.exoplayer.source.LoadEventInfo
import androidx.media3.exoplayer.source.MediaLoadData
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.IOException

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class LiveReconnectPolicyTest {

    @Test
    fun nextAttempt_returnsExponentialBackoffUpToMaxRetries_thenGivesUp() {
        val policy = LiveReconnectPolicy(baseDelayMs = 1_500L, maxRetries = 4)

        val d1 = policy.nextAttempt(autoReconnectEnabled = true)
        val d2 = policy.nextAttempt(autoReconnectEnabled = true)
        val d3 = policy.nextAttempt(autoReconnectEnabled = true)
        val d4 = policy.nextAttempt(autoReconnectEnabled = true)
        val d5 = policy.nextAttempt(autoReconnectEnabled = true)

        assertEquals(LiveReconnectPolicy.ReconnectDecision.Retry(1, 4, 1_500L), d1)
        assertEquals(LiveReconnectPolicy.ReconnectDecision.Retry(2, 4, 3_000L), d2)
        assertEquals(LiveReconnectPolicy.ReconnectDecision.Retry(3, 4, 6_000L), d3)
        assertEquals(LiveReconnectPolicy.ReconnectDecision.Retry(4, 4, 12_000L), d4)
        assertEquals(LiveReconnectPolicy.ReconnectDecision.GiveUp(attemptsMade = 4), d5)
    }

    @Test
    fun nextAttempt_whenDisabled_givesUpImmediately() {
        val policy = LiveReconnectPolicy()
        val decision = policy.nextAttempt(autoReconnectEnabled = false)
        assertTrue(decision is LiveReconnectPolicy.ReconnectDecision.GiveUp)
        assertEquals(0, policy.attemptsMade)
    }

    @Test
    fun nextAttempt_permanentHttp4xxErrors_failFastWithoutConsumingRetries() {
        listOf(401, 403, 404, 410).forEach { code ->
            val byCodePolicy = LiveReconnectPolicy(baseDelayMs = 1_500L, maxRetries = 4)
            val byCodeDecision = byCodePolicy.nextAttempt(
                autoReconnectEnabled = true,
                httpResponseCode = code,
            )
            assertEquals(
                LiveReconnectPolicy.ReconnectDecision.GiveUp(attemptsMade = 0, permanentError = true),
                byCodeDecision,
            )
            assertEquals(0, byCodePolicy.attemptsMade)

            val wrapped = IllegalStateException(
                "Source failure",
                httpException(code),
            )
            val byErrorPolicy = LiveReconnectPolicy(baseDelayMs = 1_500L, maxRetries = 4)
            val byErrorDecision = byErrorPolicy.nextAttempt(
                autoReconnectEnabled = true,
                error = wrapped,
            )
            assertEquals(
                LiveReconnectPolicy.ReconnectDecision.GiveUp(attemptsMade = 0, permanentError = true),
                byErrorDecision,
            )
            assertEquals(0, byErrorPolicy.attemptsMade)
        }
    }

    @Test
    fun nextAttempt_transient503AndIoErrors_retryWithExponentialBackoff() {
        val policy = LiveReconnectPolicy(baseDelayMs = 1_500L, maxRetries = 4)
        val transient503 = IllegalStateException("Upstream busy", httpException(503))
        val transientIo = RuntimeException("Socket drop", IOException("Connection reset"))

        assertEquals(
            LiveReconnectPolicy.ReconnectDecision.Retry(1, 4, 1_500L),
            policy.nextAttempt(autoReconnectEnabled = true, error = transient503),
        )
        assertEquals(
            LiveReconnectPolicy.ReconnectDecision.Retry(2, 4, 3_000L),
            policy.nextAttempt(autoReconnectEnabled = true, error = transientIo),
        )
        assertEquals(
            LiveReconnectPolicy.ReconnectDecision.Retry(3, 4, 6_000L),
            policy.nextAttempt(autoReconnectEnabled = true, httpResponseCode = null),
        )
        assertEquals(
            LiveReconnectPolicy.ReconnectDecision.Retry(4, 4, 12_000L),
            policy.nextAttempt(autoReconnectEnabled = true, error = transient503),
        )
        assertEquals(
            LiveReconnectPolicy.ReconnectDecision.GiveUp(attemptsMade = 4, permanentError = false),
            policy.nextAttempt(autoReconnectEnabled = true, error = transient503),
        )
    }

    @Test
    fun loadErrorHandlingPolicy_failsFastOn404And403_andRetriesTransientErrors() {
        val policy = NexTVLoadErrorHandlingPolicy()
        val dataSpec = DataSpec(Uri.EMPTY)
        val loadEvent = LoadEventInfo(1L, dataSpec, 0L)
        val mediaData = MediaLoadData(C.DATA_TYPE_MEDIA)

        val delay404 = policy.getRetryDelayMsFor(
            LoadErrorHandlingPolicy.LoadErrorInfo(loadEvent, mediaData, httpException(404), 1),
        )
        val delay403 = policy.getRetryDelayMsFor(
            LoadErrorHandlingPolicy.LoadErrorInfo(loadEvent, mediaData, httpException(403), 1),
        )
        val delay503 = policy.getRetryDelayMsFor(
            LoadErrorHandlingPolicy.LoadErrorInfo(loadEvent, mediaData, httpException(503), 1),
        )
        val delayIo = policy.getRetryDelayMsFor(
            LoadErrorHandlingPolicy.LoadErrorInfo(loadEvent, mediaData, IOException("Transient read error"), 1),
        )

        assertEquals(C.TIME_UNSET, delay404)
        assertEquals(C.TIME_UNSET, delay403)
        assertNotEquals(C.TIME_UNSET, delay503)
        assertTrue(delay503 >= 0L)
        assertNotEquals(C.TIME_UNSET, delayIo)
        assertTrue(delayIo >= 0L)
    }

    @Test
    fun reset_restoresRetryBudgetAfterRecovery() {
        val policy = LiveReconnectPolicy(baseDelayMs = 1_000L, maxRetries = 2)
        assertTrue(policy.nextAttempt(true) is LiveReconnectPolicy.ReconnectDecision.Retry)
        assertTrue(policy.nextAttempt(true) is LiveReconnectPolicy.ReconnectDecision.Retry)
        assertTrue(policy.nextAttempt(true) is LiveReconnectPolicy.ReconnectDecision.GiveUp)

        policy.reset()
        assertEquals(0, policy.attemptsMade)
        assertEquals(LiveReconnectPolicy.ReconnectDecision.Retry(1, 2, 1_000L), policy.nextAttempt(true))
    }

    private fun httpException(code: Int): HttpDataSource.InvalidResponseCodeException =
        HttpDataSource.InvalidResponseCodeException(
            code,
            "HTTP $code",
            null,
            emptyMap(),
            DataSpec(Uri.EMPTY),
            ByteArray(0),
        )
}
