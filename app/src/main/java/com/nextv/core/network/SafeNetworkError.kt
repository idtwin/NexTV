package com.nextv.core.network

import io.ktor.client.plugins.HttpRequestTimeoutException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLException

/**
 * Sanitizes network errors for UI display without leaking URLs, usernames, or passwords.
 */
object SafeNetworkError {
    private val UrlRegex = Regex("https?://\\S+", RegexOption.IGNORE_CASE)
    private val SecretParamRegex = Regex(
        "(?:username|user|password|pass|token)=[^&\\s\"']+",
        RegexOption.IGNORE_CASE,
    )

    fun summarize(throwable: Throwable): String {
        val root = generateSequence(throwable) { it.cause }.lastOrNull() ?: throwable
        return when (root) {
            is UnknownHostException -> "Unable to resolve server host."
            is SocketTimeoutException, is HttpRequestTimeoutException -> "Connection timed out."
            is ConnectException -> "Unable to connect to IPTV server."
            is SSLException -> "Secure TLS/SSL connection failed."
            else -> scrub(throwable.message ?: root.message)
        }
    }

    private fun scrub(rawMessage: String?): String {
        val cleaned = rawMessage
            ?.let { UrlRegex.replace(it, "<redacted-url>") }
            ?.let { SecretParamRegex.replace(it, "<redacted>") }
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
