package com.nextv.core.network

import io.ktor.client.plugins.HttpRequestTimeoutException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLException
import kotlinx.coroutines.TimeoutCancellationException

/**
 * Sanitizes network errors for UI display without leaking URLs, path tokens, or credentials.
 */
object SafeNetworkError {
    private val UrlRegex = Regex("(?:https?|stremio)://\\S+", RegexOption.IGNORE_CASE)
    private val MagnetRegex = Regex("magnet:\\?\\S+", RegexOption.IGNORE_CASE)
    private val BearerRegex = Regex("Bearer\\s+[A-Za-z0-9._\\-+/=]+", RegexOption.IGNORE_CASE)
    private val SecretParamRegex = Regex(
        "(?:api_key|apikey|key|auth|secret|username|user|password|pass|token)=[^&\\s\"']+",
        RegexOption.IGNORE_CASE,
    )
    private val OpaquePathTokenRegex = Regex("/[A-Za-z0-9_\\-=%]{24,}")

    fun summarize(throwable: Throwable): String {
        val root = generateSequence(throwable) { it.cause }.lastOrNull() ?: throwable
        return when (root) {
            is UnknownHostException -> "Unable to resolve server host."
            is SocketTimeoutException,
            is HttpRequestTimeoutException,
            is TimeoutCancellationException -> "Connection timed out."
            is ConnectException -> "Unable to connect to remote server."
            is SSLException -> "Secure TLS/SSL connection failed."
            else -> sanitizeMessage(throwable.message ?: root.message)
        }
    }

    fun sanitizeMessage(rawMessage: String?): String {
        val cleaned = rawMessage
            ?.let { UrlRegex.replace(it, "<redacted-url>") }
            ?.let { MagnetRegex.replace(it, "<redacted-magnet>") }
            ?.let { BearerRegex.replace(it, "Bearer <redacted>") }
            ?.let { SecretParamRegex.replace(it, "<redacted>") }
            ?.let { OpaquePathTokenRegex.replace(it, "/<redacted-path>") }
            ?.replace('\n', ' ')
            ?.trim()
            .orEmpty()
        return if (cleaned.isBlank()) {
            "Network request failed."
        } else {
            cleaned.take(120)
        }
    }
}
