package com.nextv.player

import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.HttpDataSource

/**
 * Exponential backoff reconnect policy for transient live stream drops, with fast-fail for permanent HTTP 4xx errors.
 */
@OptIn(UnstableApi::class)
class LiveReconnectPolicy(
    private val baseDelayMs: Long = DEFAULT_BASE_DELAY_MS,
    private val maxRetries: Int = DEFAULT_MAX_RETRIES,
) {
    sealed interface ReconnectDecision {
        data class Retry(
            val attempt: Int,
            val maxAttempts: Int,
            val delayMs: Long,
        ) : ReconnectDecision

        data class GiveUp(
            val attemptsMade: Int,
            val permanentError: Boolean = false,
        ) : ReconnectDecision
    }

    var attemptsMade: Int = 0
        private set

    fun nextAttempt(
        autoReconnectEnabled: Boolean,
        httpResponseCode: Int? = null,
    ): ReconnectDecision {
        if (isPermanentHttpError(httpResponseCode)) {
            return ReconnectDecision.GiveUp(
                attemptsMade = attemptsMade,
                permanentError = true,
            )
        }
        if (!autoReconnectEnabled || attemptsMade >= maxRetries) {
            return ReconnectDecision.GiveUp(
                attemptsMade = attemptsMade,
                permanentError = false,
            )
        }
        val attemptNumber = attemptsMade + 1
        val multiplier = 1L shl attemptsMade.coerceAtMost(10)
        val delayMs = baseDelayMs * multiplier
        attemptsMade = attemptNumber
        return ReconnectDecision.Retry(
            attempt = attemptNumber,
            maxAttempts = maxRetries,
            delayMs = delayMs,
        )
    }

    fun nextAttempt(
        autoReconnectEnabled: Boolean,
        error: Throwable?,
    ): ReconnectDecision = nextAttempt(
        autoReconnectEnabled = autoReconnectEnabled,
        httpResponseCode = extractHttpResponseCode(error),
    )

    fun reset() {
        attemptsMade = 0
    }

    companion object {
        const val DEFAULT_BASE_DELAY_MS = 1_500L
        const val DEFAULT_MAX_RETRIES = 4
        val PERMANENT_HTTP_ERROR_CODES: Set<Int> = setOf(401, 403, 404, 410)

        fun isPermanentHttpError(statusCode: Int?): Boolean =
            statusCode != null && statusCode in PERMANENT_HTTP_ERROR_CODES

        fun extractHttpResponseCode(error: Throwable?): Int? {
            var cursor = error
            var depth = 0
            while (cursor != null && depth < 12) {
                if (cursor is HttpDataSource.InvalidResponseCodeException) {
                    return cursor.responseCode
                }
                cursor = cursor.cause
                depth++
            }
            return null
        }
    }
}
