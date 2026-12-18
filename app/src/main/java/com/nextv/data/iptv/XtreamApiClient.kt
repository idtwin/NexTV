package com.nextv.data.iptv

import com.nextv.core.crypto.LiveStreamFormat
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.client.statement.bodyAsText
import io.ktor.http.encodeURLParameter
import io.ktor.http.encodeURLPathPart
import io.ktor.http.isSuccess
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction
import java.util.Base64
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Client for Xtream Codes `player_api.php` endpoints, live stream URL construction,
 * and defensive parsing of heterogeneous provider JSON responses.
 */
@Singleton
class XtreamApiClient @Inject constructor(
    private val httpClient: HttpClient,
    private val json: Json,
) {

    fun normalizeServerUrl(rawUrl: String): String {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty()) return ""

        val withScheme = if (
            trimmed.startsWith("http://", ignoreCase = true) ||
            trimmed.startsWith("https://", ignoreCase = true)
        ) {
            trimmed
        } else {
            "http://$trimmed"
        }

        val withoutQuery = withScheme
            .substringBefore('#')
            .substringBefore('?')
            .trimEnd('/')

        val withoutApiSuffix = if (withoutQuery.endsWith(PLAYER_API_SUFFIX, ignoreCase = true)) {
            withoutQuery.dropLast(PLAYER_API_SUFFIX.length).trimEnd('/')
        } else {
            withoutQuery
        }

        return withoutApiSuffix
    }

    fun buildLiveStreamUrl(
        serverUrl: String,
        username: String,
        password: String,
        streamId: String,
        format: LiveStreamFormat,
    ): String {
        val base = normalizeServerUrl(serverUrl)
        val ext = if (format == LiveStreamFormat.HLS) "m3u8" else "ts"
        val userPart = username.trim().encodeURLPathPart()
        val passPart = password.trim().encodeURLPathPart()
        val idPart = streamId.trim().encodeURLPathPart()
        return "$base/live/$userPart/$passPart/$idPart.$ext"
    }

    fun buildDefaultXmltvUrl(
        serverUrl: String,
        username: String,
        password: String,
    ): String {
        val base = normalizeServerUrl(serverUrl)
        val encodedUser = username.trim().encodeURLParameter()
        val encodedPass = password.trim().encodeURLParameter()
        return "$base/xmltv.php?username=$encodedUser&password=$encodedPass"
    }

    fun decodeBase64OrRaw(raw: String?): String {
        val trimmed = raw?.trim().orEmpty()
        if (trimmed.isEmpty()) return ""

        val compact = trimmed.replace("\r", "").replace("\n", "")
        if (compact.length < 4 || compact.length % 4 == 1 || !BASE64_REGEX.matches(compact)) {
            return trimmed
        }

        val padded = when (compact.length % 4) {
            2 -> "$compact=="
            3 -> "$compact="
            else -> compact
        }

        return runCatching {
            val bytes = Base64.getDecoder().decode(padded)
            val decoder = Charsets.UTF_8
                .newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
            val decoded = decoder.decode(ByteBuffer.wrap(bytes)).toString()
            if (containsDisallowedControlChars(decoded)) {
                trimmed
            } else {
                decoded.trim()
            }
        }.getOrDefault(trimmed)
    }

    suspend fun getAccountInfo(
        serverUrl: String,
        username: String,
        password: String,
    ): XtreamAccountInfo {
        val root = executePlayerApi(
            serverUrl = serverUrl,
            username = username,
            password = password,
        ) as? JsonObject ?: return XtreamAccountInfo()

        val userObj = root["user_info"] as? JsonObject
        val serverObj = root["server_info"] as? JsonObject

        val userInfo = userObj?.let {
            XtreamUserInfo(
                status = it.optFlexibleString("status"),
                auth = it.optFlexibleInt("auth"),
                expDate = it.optFlexibleLong("exp_date"),
                activeCons = it.optFlexibleInt("active_cons"),
                maxConnections = it.optFlexibleInt("max_connections"),
            )
        }
        val serverInfo = serverObj?.let {
            XtreamServerInfo(
                url = it.optFlexibleString("url"),
                port = it.optFlexibleString("port"),
                httpsPort = it.optFlexibleString("https_port"),
                serverProtocol = it.optFlexibleString("server_protocol"),
                timezone = it.optFlexibleString("timezone"),
                timeNow = it.optFlexibleString("time_now"),
            )
        }

        return XtreamAccountInfo(userInfo = userInfo, serverInfo = serverInfo)
    }

    suspend fun getLiveCategories(
        serverUrl: String,
        username: String,
        password: String,
    ): List<XtreamLiveCategory> {
        val array = executePlayerApi(
            serverUrl = serverUrl,
            username = username,
            password = password,
            action = "get_live_categories",
        ) as? JsonArray ?: return emptyList()

        return array.mapNotNull { element ->
            val obj = element as? JsonObject ?: return@mapNotNull null
            val id = obj.optFlexibleString("category_id") ?: return@mapNotNull null
            val name = obj.optFlexibleString("category_name") ?: return@mapNotNull null
            XtreamLiveCategory(
                categoryId = id,
                categoryName = name,
                parentId = obj.optFlexibleInt("parent_id"),
            )
        }
    }

    suspend fun getLiveStreams(
        serverUrl: String,
        username: String,
        password: String,
    ): List<XtreamLiveStream> {
        val array = executePlayerApi(
            serverUrl = serverUrl,
            username = username,
            password = password,
            action = "get_live_streams",
        ) as? JsonArray ?: return emptyList()

        return array.mapNotNull { element ->
            val obj = element as? JsonObject ?: return@mapNotNull null
            val streamId = obj.optFlexibleString("stream_id") ?: return@mapNotNull null
            val name = obj.optFlexibleString("name") ?: return@mapNotNull null
            XtreamLiveStream(
                streamId = streamId,
                name = name,
                num = obj.optFlexibleInt("num"),
                streamIcon = obj.optFlexibleString("stream_icon"),
                epgChannelId = obj.optFlexibleString("epg_channel_id"),
                categoryId = obj.optFlexibleString("category_id"),
                streamType = obj.optFlexibleString("stream_type"),
            )
        }
    }

    suspend fun getShortEpg(
        serverUrl: String,
        username: String,
        password: String,
        streamId: String,
        limit: Int = 4,
    ): List<XtreamShortEpgEntry> {
        val root = executePlayerApi(
            serverUrl = serverUrl,
            username = username,
            password = password,
            action = "get_short_epg",
            extraParams = mapOf(
                "stream_id" to streamId.trim(),
                "limit" to limit.toString(),
            ),
        ) as? JsonObject ?: return emptyList()

        val listings = root["epg_listings"] as? JsonArray ?: return emptyList()
        return listings.mapNotNull { element ->
            val obj = element as? JsonObject ?: return@mapNotNull null
            val titleRaw = obj.optFlexibleString("title") ?: return@mapNotNull null
            val descRaw = obj.optFlexibleString("description")
            XtreamShortEpgEntry(
                id = obj.optFlexibleString("id"),
                epgId = obj.optFlexibleString("epg_id"),
                title = decodeBase64OrRaw(titleRaw),
                description = decodeBase64OrRaw(descRaw),
                start = obj.optFlexibleString("start"),
                end = obj.optFlexibleString("end"),
                startTimestamp = obj.optFlexibleLong("start_timestamp"),
                stopTimestamp = obj.optFlexibleLong("stop_timestamp"),
            )
        }
    }

    private suspend fun executePlayerApi(
        serverUrl: String,
        username: String,
        password: String,
        action: String? = null,
        extraParams: Map<String, String> = emptyMap(),
    ): JsonElement? = withContext(Dispatchers.IO) {
        val base = normalizeServerUrl(serverUrl)
        require(base.isNotBlank()) { "Xtream server URL is empty." }

        val response = httpClient.get("$base/player_api.php") {
            parameter("username", username.trim())
            parameter("password", password.trim())
            if (action != null) {
                parameter("action", action)
            }
            extraParams.forEach { (key, value) ->
                parameter(key, value)
            }
        }

        if (!response.status.isSuccess()) {
            throw IllegalStateException("Xtream server returned HTTP ${response.status.value}.")
        }

        val bodyText = response.bodyAsText().trim()
        if (bodyText.isEmpty()) return@withContext null
        runCatching { json.parseToJsonElement(bodyText) }.getOrNull()
    }

    private fun containsDisallowedControlChars(value: String): Boolean =
        value.any { ch ->
            (ch.code < 0x20 && ch != '\n' && ch != '\r' && ch != '\t') || ch.code == 0x7F
        }

    private companion object {
        const val PLAYER_API_SUFFIX = "/player_api.php"
        val BASE64_REGEX = Regex("^[A-Za-z0-9+/]+=*$")
    }
}
