package com.nextv.data.addons

import com.nextv.core.network.SafeNetworkError
import com.nextv.data.db.entity.AddonEntity
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import io.ktor.http.encodeURLPathPart
import io.ktor.http.isSuccess
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull
import javax.inject.Inject
import javax.inject.Singleton

/**
 * HTTP client for BYO Stremio-protocol add-ons supporting `stremio://` normalization,
 * path-embedded user configurations, manifest parsing, catalog/meta queries, stream extraction,
 * and subtitle lookups without logging or leaking raw add-on URLs.
 */
@Singleton
class StremioAddonClient @Inject constructor(
    private val httpClient: HttpClient,
    private val json: Json,
) {

    fun normalizeBaseUrl(rawUrl: String): String {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty()) return ""

        val withHttps = if (trimmed.startsWith(STREMIO_SCHEME, ignoreCase = true)) {
            "https://${trimmed.substring(STREMIO_SCHEME.length)}"
        } else {
            trimmed
        }

        val cleaned = withHttps
            .substringBefore('#')
            .substringBefore('?')
            .trimEnd('/')

        val withoutManifest = if (cleaned.endsWith(MANIFEST_SUFFIX, ignoreCase = true)) {
            cleaned.dropLast(MANIFEST_SUFFIX.length).trimEnd('/')
        } else {
            cleaned
        }

        return withoutManifest
    }

    suspend fun fetchManifest(manifestOrBaseUrl: String): StremioManifest {
        val base = requireBaseUrl(manifestOrBaseUrl)
        val root = executeGetJsonObject("$base$MANIFEST_SUFFIX")

        val resources = (root["resources"] as? JsonArray)?.mapNotNull { element ->
            when (element) {
                is JsonPrimitive -> element.optString()
                is JsonObject -> element.optStr("name")
                else -> null
            }
        }?.distinct().orEmpty()

        val types = (root["types"] as? JsonArray)?.mapNotNull { element ->
            (element as? JsonPrimitive)?.optString()
        }?.distinct().orEmpty()

        val idPrefixes = (root["idPrefixes"] as? JsonArray)?.mapNotNull { element ->
            (element as? JsonPrimitive)?.optString()
        }?.distinct().orEmpty()

        val catalogs = (root["catalogs"] as? JsonArray)?.mapNotNull { element ->
            val obj = element as? JsonObject ?: return@mapNotNull null
            val catType = obj.optStr("type") ?: return@mapNotNull null
            val catId = obj.optStr("id") ?: return@mapNotNull null
            val extraList = (obj["extra"] as? JsonArray)?.mapNotNull { extraEl ->
                val eObj = extraEl as? JsonObject ?: return@mapNotNull null
                val eName = eObj.optStr("name") ?: return@mapNotNull null
                val isReq = (eObj["isRequired"] as? JsonPrimitive)?.content?.equals("true", ignoreCase = true) == true
                val options = (eObj["options"] as? JsonArray)?.mapNotNull { opt ->
                    (opt as? JsonPrimitive)?.optString()
                }.orEmpty()
                StremioCatalogExtra(
                    name = eName,
                    isRequired = isReq,
                    options = options,
                )
            }.orEmpty().ifEmpty {
                val legacyGenres = (obj["genres"] as? JsonArray)?.mapNotNull { opt ->
                    (opt as? JsonPrimitive)?.optString()
                }.orEmpty()
                val legacySupported = (obj["extraSupported"] as? JsonArray)?.mapNotNull { opt ->
                    (opt as? JsonPrimitive)?.optString()
                }.orEmpty()
                val legacyRequired = (obj["extraRequired"] as? JsonArray)?.mapNotNull { opt ->
                    (opt as? JsonPrimitive)?.optString()
                }?.toSet().orEmpty()
                legacySupported.map { extraName ->
                    StremioCatalogExtra(
                        name = extraName,
                        isRequired = extraName in legacyRequired,
                        options = if (extraName.equals("genre", ignoreCase = true)) legacyGenres else emptyList(),
                    )
                }
            }
            StremioCatalogDescriptor(
                type = catType,
                id = catId,
                name = obj.optStr("name"),
                extra = extraList,
            )
        }.orEmpty()

        return StremioManifest(
            id = root.optStr("id") ?: "unknown.addon",
            name = root.optStr("name") ?: "Stremio Add-on",
            version = root.optStr("version") ?: "0.0.0",
            description = root.optStr("description"),
            resources = resources,
            types = types,
            catalogs = catalogs,
            idPrefixes = idPrefixes,
        )
    }

    suspend fun fetchCatalog(
        manifestOrBaseUrl: String,
        type: String,
        catalogId: String,
        searchQuery: String? = null,
        genre: String? = null,
    ): List<StremioMetaPreview> {
        val base = requireBaseUrl(manifestOrBaseUrl)
        val cleanType = type.trim().encodeURLPathPart()
        val cleanCatalogId = catalogId.trim().encodeURLPathPart()
        val extraParts = buildList {
            genre?.trim()?.takeIf { it.isNotEmpty() }?.let { g ->
                add("genre=${g.encodeURLPathPart()}")
            }
            searchQuery?.trim()?.takeIf { it.isNotEmpty() }?.let { query ->
                add("search=${query.encodeURLPathPart()}")
            }
        }
        val extraSegment = if (extraParts.isNotEmpty()) {
            "/${extraParts.joinToString("&")}"
        } else {
            ""
        }

        val root = executeGetJsonObject("$base/catalog/$cleanType/$cleanCatalogId$extraSegment.json")
        val metas = root["metas"] as? JsonArray ?: return emptyList()
        return metas.mapNotNull { element ->
            val obj = element as? JsonObject ?: return@mapNotNull null
            val id = obj.optStr("id") ?: return@mapNotNull null
            val name = obj.optStr("name") ?: return@mapNotNull null
            StremioMetaPreview(
                id = id,
                type = obj.optStr("type") ?: type,
                name = name,
                poster = obj.optStr("poster"),
                background = obj.optStr("background"),
                description = obj.optStr("description"),
                releaseInfo = obj.optStr("releaseInfo"),
                imdbRating = obj.optStr("imdbRating"),
            )
        }
    }

    suspend fun getCatalog(
        addon: AddonEntity,
        type: String,
        catalogId: String,
        genre: String? = null,
        search: String? = null,
    ): List<StremioMetaPreview> = fetchCatalog(
        manifestOrBaseUrl = addon.manifestUrl,
        type = type,
        catalogId = catalogId,
        searchQuery = search,
        genre = genre,
    )

    suspend fun fetchMeta(
        manifestOrBaseUrl: String,
        type: String,
        id: String,
    ): StremioMetaDetail? {
        val base = requireBaseUrl(manifestOrBaseUrl)
        val cleanType = type.trim().encodeURLPathPart()
        val cleanId = encodeStremioId(id)
        val root = executeGetJsonObject("$base/meta/$cleanType/$cleanId.json")
        val meta = root["meta"] as? JsonObject ?: return null

        val genres = (meta["genres"] as? JsonArray)?.mapNotNull { element ->
            (element as? JsonPrimitive)?.optString()
        }.orEmpty()

        val videos = (meta["videos"] as? JsonArray)?.mapNotNull { element ->
            val vObj = element as? JsonObject ?: return@mapNotNull null
            val videoId = vObj.optStr("id") ?: return@mapNotNull null
            StremioVideoItem(
                id = videoId,
                title = vObj.optStr("title") ?: vObj.optStr("name").orEmpty(),
                season = vObj.optInt("season"),
                episode = vObj.optInt("episode") ?: vObj.optInt("number"),
                released = vObj.optStr("released"),
                overview = vObj.optStr("overview") ?: vObj.optStr("description"),
                thumbnail = vObj.optStr("thumbnail"),
            )
        }.orEmpty()

        val trailerKeys = (meta["trailers"] as? JsonArray)?.mapNotNull { element ->
            val tObj = element as? JsonObject ?: return@mapNotNull null
            tObj.optStr("source")
        }.orEmpty()

        return StremioMetaDetail(
            id = meta.optStr("id") ?: id,
            type = meta.optStr("type") ?: type,
            name = meta.optStr("name").orEmpty(),
            poster = meta.optStr("poster"),
            background = meta.optStr("background"),
            description = meta.optStr("description"),
            releaseInfo = meta.optStr("releaseInfo"),
            imdbRating = meta.optStr("imdbRating"),
            genres = genres,
            videos = videos,
            logo = meta.optStr("logo"),
            runtime = meta.optStr("runtime"),
            trailerKeys = trailerKeys,
        )
    }

    suspend fun fetchStreams(
        manifestOrBaseUrl: String,
        type: String,
        id: String,
    ): List<StremioStream> {
        val base = requireBaseUrl(manifestOrBaseUrl)
        val cleanType = type.trim().encodeURLPathPart()
        val cleanId = encodeStremioId(id)
        val root = executeGetJsonObject("$base/stream/$cleanType/$cleanId.json")
        val streams = root["streams"] as? JsonArray ?: return emptyList()

        return streams.mapNotNull { element ->
            val obj = element as? JsonObject ?: return@mapNotNull null
            val streamUrl = obj.optStr("url")
            val infoHash = obj.optStr("infoHash")
            if (streamUrl == null && infoHash == null) return@mapNotNull null

            val hints = obj["behaviorHints"] as? JsonObject
            val streamName = obj.optStr("name").orEmpty()
            val streamTitle = obj.optStr("title").orEmpty()
            val streamDesc = obj.optStr("description").orEmpty()
            val hintFilename = hints?.optStr("filename")
            val combinedLabel = listOf(streamName, streamTitle, streamDesc, hintFilename.orEmpty())
                .filter { it.isNotBlank() }
                .joinToString(" ")

            StremioStream(
                name = streamName,
                title = streamTitle,
                description = streamDesc,
                url = streamUrl,
                infoHash = infoHash,
                fileIdx = obj.optInt("fileIdx"),
                bingeGroup = hints?.optStr("bingeGroup"),
                filename = hintFilename,
                videoSizeBytes = hints?.optLong("videoSize") ?: obj.optLong("fileSize"),
                badges = StreamBadgeExtractor.extract(combinedLabel),
            )
        }
    }

    suspend fun fetchSubtitles(
        manifestOrBaseUrl: String,
        type: String,
        id: String,
    ): List<StremioSubtitle> {
        val base = requireBaseUrl(manifestOrBaseUrl)
        val cleanType = type.trim().encodeURLPathPart()
        val cleanId = encodeStremioId(id)
        val root = executeGetJsonObject("$base/subtitles/$cleanType/$cleanId.json")
        val subtitles = root["subtitles"] as? JsonArray ?: return emptyList()

        return subtitles.mapNotNull { element ->
            val obj = element as? JsonObject ?: return@mapNotNull null
            val subUrl = obj.optStr("url") ?: return@mapNotNull null
            if (!StremioSubtitleUtils.isValidSubtitleUrl(subUrl)) return@mapNotNull null
            StremioSubtitle(
                id = obj.optStr("id").orEmpty(),
                url = subUrl.trim(),
                lang = obj.optStr("lang").orEmpty(),
            )
        }
    }

    private suspend fun executeGetJsonObject(url: String): JsonObject = withContext(Dispatchers.IO) {
        val response = try {
            httpClient.get(url)
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            throw IllegalStateException(SafeNetworkError.summarize(t))
        }

        if (!response.status.isSuccess()) {
            throw IllegalStateException("Add-on returned HTTP ${response.status.value}.")
        }

        val bodyText = response.bodyAsText().trim()
        if (bodyText.isEmpty()) {
            throw IllegalStateException("Add-on returned an empty response.")
        }

        val parsed = runCatching { json.parseToJsonElement(bodyText) }.getOrElse {
            throw IllegalStateException("Invalid JSON payload from add-on.")
        }
        parsed as? JsonObject ?: throw IllegalStateException("Unexpected add-on response structure.")
    }

    private fun requireBaseUrl(rawUrl: String): String {
        val base = normalizeBaseUrl(rawUrl)
        if (base.isEmpty()) {
            throw IllegalArgumentException("Add-on URL is empty.")
        }
        return base
    }

    private fun encodeStremioId(rawId: String): String =
        rawId.trim().encodeURLPathPart().replace("%3A", ":", ignoreCase = true)

    private fun JsonObject.optStr(key: String): String? =
        (this[key] as? JsonPrimitive)?.optString()

    private fun JsonObject.optInt(key: String): Int? {
        val primitive = this[key] as? JsonPrimitive ?: return null
        if (primitive is JsonNull) return null
        return primitive.intOrNull ?: primitive.content.trim().toIntOrNull()
    }

    private fun JsonObject.optLong(key: String): Long? {
        val primitive = this[key] as? JsonPrimitive ?: return null
        if (primitive is JsonNull) return null
        return primitive.longOrNull ?: primitive.content.trim().toLongOrNull()
    }

    private fun JsonPrimitive.optString(): String? {
        if (this is JsonNull) return null
        val clean = content.trim()
        return clean.takeIf { it.isNotEmpty() && !it.equals("null", ignoreCase = true) }
    }

    companion object {
        private const val STREMIO_SCHEME = "stremio://"
        private const val MANIFEST_SUFFIX = "/manifest.json"
    }
}
