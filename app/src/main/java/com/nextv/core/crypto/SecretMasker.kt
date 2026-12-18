package com.nextv.core.crypto

import java.net.URI
import java.net.URLDecoder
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
        return parseUriLenient(trimmed)?.let { uri ->
            val scheme = uri.scheme?.lowercase()
            val host = uri.host
            if (!scheme.isNullOrBlank() && !host.isNullOrBlank()) {
                val portPart = if (uri.port > 0) ":${uri.port}" else ""
                "$scheme://$host$portPart"
            } else {
                "Configured"
            }
        } ?: "Configured"
    }

    fun normalizeAddonUrl(rawUrl: String): String {
        var candidate = rawUrl.trim().trim('"', '\'')
        if (candidate.isEmpty()) return ""

        // Unwrap Stremio Web share URLs: https://web.stremio.com/#/addons?addon=https%3A%2F%2F...
        extractWebShareAddonParam(candidate)?.let { unwrapped ->
            candidate = unwrapped.trim().trim('"', '\'')
        }
        if (candidate.isEmpty()) return ""

        candidate = if (candidate.startsWith(STREMIO_SCHEME, ignoreCase = true)) {
            "https://${candidate.substring(STREMIO_SCHEME.length)}"
        } else {
            candidate
        }

        if (!candidate.startsWith("http://", ignoreCase = true) &&
            !candidate.startsWith("https://", ignoreCase = true)
        ) {
            return ""
        }

        val withoutFragment = candidate.substringBefore('#').trim()
        val qIdx = withoutFragment.indexOf('?')
        val pathPart = (if (qIdx >= 0) withoutFragment.substring(0, qIdx) else withoutFragment)
            .trimEnd('/')
        val queryPart = if (qIdx >= 0) withoutFragment.substring(qIdx) else ""

        val parsed = parseUriLenient(pathPart) ?: return ""
        val scheme = parsed.scheme?.lowercase().orEmpty()
        val host = parsed.host.orEmpty()
        if ((scheme != "http" && scheme != "https") || host.isBlank()) {
            return ""
        }

        val withManifest = if (pathPart.endsWith(MANIFEST_SUFFIX, ignoreCase = true)) {
            pathPart
        } else {
            "$pathPart$MANIFEST_SUFFIX"
        }
        return "$withManifest$queryPart"
    }

    fun parseAddonUrls(rawBlock: String): List<String> {
        val trimmed = rawBlock.trim()
        if (trimmed.isEmpty()) return emptyList()

        if (trimmed.startsWith("[") || trimmed.startsWith("{")) {
            val fromJson = parseJsonAddonExport(trimmed)
            if (fromJson.isNotEmpty()) return fromJson
        }

        return trimmed
            .lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.startsWith("#") }
            .map { normalizeAddonUrl(it) }
            .filter { it.isNotEmpty() }
            .distinct()
            .toList()
    }

    private fun extractWebShareAddonParam(candidate: String): String? {
        val isStremioWeb = candidate.contains("web.stremio.com", ignoreCase = true) ||
            candidate.contains("app.strem.io", ignoreCase = true)
        if (!isStremioWeb) return null
        val match = ADDON_QUERY_REGEX.find(candidate) ?: return null
        val encoded = match.groupValues[1]
        if (encoded.isBlank()) return null
        return runCatching {
            URLDecoder.decode(encoded.replace("+", "%2B"), Charsets.UTF_8.name())
        }.getOrNull()
    }

    private fun parseJsonAddonExport(trimmed: String): List<String> {
        val transportMatches = TRANSPORT_URL_REGEX.findAll(trimmed)
            .mapNotNull { m ->
                val raw = m.groupValues[1].replace("\\/", "/")
                normalizeAddonUrl(raw).takeIf { it.isNotEmpty() }
            }
            .distinct()
            .toList()
        if (transportMatches.isNotEmpty()) return transportMatches

        if (trimmed.startsWith("[")) {
            return JSON_STRING_REGEX.findAll(trimmed)
                .mapNotNull { m ->
                    val raw = m.groupValues[1].replace("\\/", "/")
                    normalizeAddonUrl(raw).takeIf { it.isNotEmpty() }
                }
                .distinct()
                .toList()
        }
        return emptyList()
    }

    fun addonIdFromUrl(normalizedUrl: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(normalizedUrl.toByteArray(Charsets.UTF_8))
        val hex = digest.joinToString(separator = "") { byte -> "%02x".format(byte) }
        return "addon_${hex.take(16)}"
    }

    fun addonDisplayNameFromUrl(normalizedUrl: String): String =
        parseUriLenient(normalizedUrl)?.host?.takeIf { it.isNotBlank() } ?: "Custom Add-on"

    private fun parseUriLenient(raw: String): URI? =
        runCatching {
            URI(raw.replace("|", "%7C").replace("{", "%7B").replace("}", "%7D"))
        }.getOrNull()

    private const val STREMIO_SCHEME = "stremio://"
    private const val MANIFEST_SUFFIX = "/manifest.json"
    private val ADDON_QUERY_REGEX = Regex("""(?:[?&#])addon=([^&#\s]+)""", RegexOption.IGNORE_CASE)
    private val TRANSPORT_URL_REGEX = Regex(""""transportUrl"\s*:\s*"([^"]+)"""")
    private val JSON_STRING_REGEX = Regex(""""([^"]+)"""")
}
