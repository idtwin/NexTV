package com.nextv.core.crypto

import java.net.URI
import java.security.MessageDigest

/**
 * Pure helper utilities for masking sensitive values in UI summaries and normalizing BYO add-on URLs.
 */
object SecretMasker {
    fun maskSecret(secret: String): String {
        val trimmed = secret.trim()
        if (trimmed.isEmpty()) return "Not configured"
        if (trimmed.length <= 4) return "••••"
        return "••••${trimmed.takeLast(4)}"
    }

    fun maskUrlForDisplay(rawUrl: String): String {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty()) return "Not configured"
        return runCatching {
            val uri = URI(trimmed)
            val scheme = uri.scheme?.lowercase()
            val host = uri.host
            if (!scheme.isNullOrBlank() && !host.isNullOrBlank()) {
                val portPart = if (uri.port > 0) ":${uri.port}" else ""
                "$scheme://$host$portPart"
            } else {
                "Configured"
            }
        }.getOrDefault("Configured")
    }

    fun normalizeAddonUrl(rawUrl: String): String {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty()) return ""
        return if (trimmed.startsWith("stremio://", ignoreCase = true)) {
            "https://" + trimmed.substring("stremio://".length)
        } else {
            trimmed
        }
    }

    fun parseAddonUrls(rawBlock: String): List<String> =
        rawBlock
            .lineSequence()
            .flatMap { line -> line.split(',').asSequence() }
            .map { normalizeAddonUrl(it) }
            .filter { it.isNotBlank() }
            .distinct()
            .toList()

    fun addonIdFromUrl(normalizedUrl: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(normalizedUrl.toByteArray(Charsets.UTF_8))
        val hex = digest.joinToString(separator = "") { byte -> "%02x".format(byte) }
        return "addon_${hex.take(16)}"
    }

    fun addonDisplayNameFromUrl(normalizedUrl: String): String =
        runCatching {
            val host = URI(normalizedUrl).host
            if (!host.isNullOrBlank()) host else "Custom Add-on"
        }.getOrDefault("Custom Add-on")
}
