package com.nextv.core.update

import com.nextv.BuildConfig
import com.nextv.core.network.SafeNetworkError
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.isSuccess
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.longOrNull
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Fetches the latest published release metadata, APK asset URL, and optional SHA-256 digest
 * from a public GitHub repository's `/releases/latest` endpoint.
 */
@Singleton
class GitHubReleaseClient internal constructor(
    private val apiBaseUrl: String,
    private val httpClient: HttpClient,
    private val json: Json,
) {
    @Inject
    constructor(
        httpClient: HttpClient,
        json: Json,
    ) : this(
        apiBaseUrl = DEFAULT_API_BASE_URL,
        httpClient = httpClient,
        json = json,
    )

    suspend fun fetchLatestRelease(repoSlug: String): AppUpdateRelease = withContext(Dispatchers.IO) {
        val cleanSlug = repoSlug.trim()
        require(REPO_SLUG_REGEX.matches(cleanSlug)) {
            "Invalid GitHub repository slug. Expected owner/repo."
        }

        val url = "${apiBaseUrl.trimEnd('/')}/repos/$cleanSlug/releases/latest"
        val response = try {
            httpClient.get(url) {
                header(HttpHeaders.Accept, GITHUB_ACCEPT_HEADER)
                header(HttpHeaders.UserAgent, userAgent())
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            throw IllegalStateException(SafeNetworkError.summarize(t), t)
        }

        when {
            response.status == HttpStatusCode.NotFound ->
                throw IllegalStateException("No published releases found on GitHub yet.")
            response.status == HttpStatusCode.Forbidden || response.status == HttpStatusCode.TooManyRequests ->
                throw IllegalStateException("GitHub rate limit reached. Try again later.")
            !response.status.isSuccess() ->
                throw IllegalStateException("Update check failed (HTTP ${response.status.value}).")
        }

        val rawBody = response.bodyAsText().trim()
        val root = runCatching { json.parseToJsonElement(rawBody) as? JsonObject }.getOrNull()
            ?: throw IllegalStateException("Unexpected response from GitHub Releases.")

        val tagName = root.optStr("tag_name")
            ?: throw IllegalStateException("Latest GitHub release is missing a tag name.")
        val normalizedVersion = tagName.removePrefix("v").removePrefix("V").ifBlank { tagName }
        val title = root.optStr("name") ?: "Vigil $tagName"
        val releaseNotes = root.optStr("body").orEmpty()
        val htmlUrl = root.optStr("html_url").orEmpty()
        val publishedAt = root.optStr("published_at")

        val assets = (root["assets"] as? JsonArray)
            ?.mapNotNull { it as? JsonObject }
            .orEmpty()

        val apkCandidates = assets.mapNotNull { obj ->
            val name = obj.optStr("name") ?: return@mapNotNull null
            val downloadUrl = obj.optStr("browser_download_url") ?: return@mapNotNull null
            if (!name.endsWith(".apk", ignoreCase = true)) return@mapNotNull null
            if (!downloadUrl.startsWith("https://", ignoreCase = true)) return@mapNotNull null
            AssetCandidate(
                name = name,
                downloadUrl = downloadUrl,
                sizeBytes = obj.optLong("size") ?: 0L,
            )
        }

        val preferredApk = apkCandidates
            .sortedBy { candidate ->
                val lower = candidate.name.lowercase()
                when {
                    lower.contains("debug") || lower.contains("unsigned") -> 2
                    lower.contains("vigil") || lower.contains("release") -> 0
                    else -> 1
                }
            }
            .firstOrNull()
            ?: throw IllegalStateException("Latest release does not include an APK asset.")

        val shaAsset = assets.mapNotNull { obj ->
            val name = obj.optStr("name") ?: return@mapNotNull null
            val downloadUrl = obj.optStr("browser_download_url") ?: return@mapNotNull null
            val size = obj.optLong("size") ?: 0L
            if (!name.endsWith(".sha256", ignoreCase = true)) return@mapNotNull null
            if (!downloadUrl.startsWith("https://", ignoreCase = true)) return@mapNotNull null
            if (size > MAX_SHA_FILE_BYTES) return@mapNotNull null
            AssetCandidate(name = name, downloadUrl = downloadUrl, sizeBytes = size)
        }.firstOrNull { candidate ->
            candidate.name.equals("${preferredApk.name}.sha256", ignoreCase = true)
        } ?: assets.mapNotNull { obj ->
            val name = obj.optStr("name") ?: return@mapNotNull null
            val downloadUrl = obj.optStr("browser_download_url") ?: return@mapNotNull null
            val size = obj.optLong("size") ?: 0L
            if (!name.endsWith(".sha256", ignoreCase = true)) return@mapNotNull null
            if (!downloadUrl.startsWith("https://", ignoreCase = true)) return@mapNotNull null
            if (size > MAX_SHA_FILE_BYTES) return@mapNotNull null
            AssetCandidate(name = name, downloadUrl = downloadUrl, sizeBytes = size)
        }.firstOrNull()

        val expectedSha256 = shaAsset?.let { asset ->
            runCatching { fetchSha256FromAsset(asset.downloadUrl) }.getOrNull()
        } ?: extractSha256FromText(releaseNotes)

        AppUpdateRelease(
            tagName = tagName,
            versionName = normalizedVersion,
            title = title,
            releaseNotes = releaseNotes,
            apkDownloadUrl = preferredApk.downloadUrl,
            apkFilename = preferredApk.name,
            apkSizeBytes = preferredApk.sizeBytes,
            expectedSha256 = expectedSha256,
            htmlUrl = htmlUrl,
            publishedAt = publishedAt,
        )
    }

    private suspend fun fetchSha256FromAsset(downloadUrl: String): String? {
        val response = httpClient.get(downloadUrl) {
            header(HttpHeaders.UserAgent, userAgent())
        }
        if (!response.status.isSuccess()) return null
        val text = response.bodyAsText().take(MAX_SHA_FILE_BYTES.toInt())
        return extractSha256FromText(text)
    }

    private fun extractSha256FromText(text: String): String? =
        SHA256_HEX_REGEX.find(text)?.value?.lowercase()

    private fun userAgent(): String = "Vigil-AndroidTV/${BuildConfig.VERSION_NAME}"

    private data class AssetCandidate(
        val name: String,
        val downloadUrl: String,
        val sizeBytes: Long,
    )

    private fun JsonObject.optStr(key: String): String? {
        val primitive = this[key] as? JsonPrimitive ?: return null
        if (primitive is JsonNull) return null
        return primitive.content.trim().takeIf { it.isNotEmpty() && !it.equals("null", ignoreCase = true) }
    }

    private fun JsonObject.optLong(key: String): Long? {
        val primitive = this[key] as? JsonPrimitive ?: return null
        if (primitive is JsonNull) return null
        return primitive.longOrNull ?: primitive.content.trim().toLongOrNull()
    }

    companion object {
        const val DEFAULT_API_BASE_URL = "https://api.github.com"
        private const val GITHUB_ACCEPT_HEADER = "application/vnd.github+json"
        private const val MAX_SHA_FILE_BYTES = 4 * 1024L
        private val REPO_SLUG_REGEX = Regex("""^[A-Za-z0-9._-]+/[A-Za-z0-9._-]+$""")
        private val SHA256_HEX_REGEX = Regex("""\b[0-9a-fA-F]{64}\b""")
    }
}
