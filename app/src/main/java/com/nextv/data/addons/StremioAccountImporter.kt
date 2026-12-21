package com.nextv.data.addons

import com.nextv.core.crypto.SecretMasker
import com.nextv.core.network.SafeNetworkError
import io.ktor.client.HttpClient
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Ephemeral one-click Stremio account add-on importer.
 * Login credentials (email, password, authKey) are never persisted or logged.
 */
@Singleton
class StremioAccountImporter internal constructor(
    private val httpClient: HttpClient,
    private val json: Json,
    private val apiBaseUrl: String,
) {
    @Inject
    constructor(
        httpClient: HttpClient,
        json: Json,
    ) : this(
        httpClient = httpClient,
        json = json,
        apiBaseUrl = DEFAULT_STREMIO_API_BASE,
    )

    suspend fun fetchAddonUrls(
        email: String = "",
        password: String = "",
        authKey: String = "",
    ): List<String> = withContext(Dispatchers.IO) {
        val cleanAuthKey = authKey.trim().ifEmpty {
            val cleanEmail = email.trim()
            if (cleanEmail.isEmpty() || password.isEmpty()) {
                throw IllegalArgumentException("Provide either a Stremio authKey or email and password.")
            }
            loginForAuthKey(email = cleanEmail, password = password)
        }

        val collectionBody = buildJsonObject {
            put("type", "AddonCollectionGet")
            put("authKey", cleanAuthKey)
            put("update", true)
        }
        val responseRoot = postJson("$apiBaseUrl/api/addonCollectionGet", collectionBody)
        val resultObj = responseRoot["result"] as? JsonObject
        val addonsArray = resultObj?.get("addons") as? JsonArray
            ?: throw IllegalStateException("Stremio returned an unexpected add-on collection.")

        addonsArray.mapNotNull { element ->
            val addonObj = element as? JsonObject ?: return@mapNotNull null
            val rawUrl = (addonObj["transportUrl"] as? JsonPrimitive)
                ?.takeUnless { it is JsonNull }
                ?.content
                ?.trim()
                .orEmpty()
            SecretMasker.normalizeAddonUrl(rawUrl).takeIf { it.isNotEmpty() }
        }.distinct()
    }

    private suspend fun loginForAuthKey(
        email: String,
        password: String,
    ): String {
        val loginBody = buildJsonObject {
            put("type", "Login")
            put("email", email)
            put("password", password)
        }
        val responseRoot = postJson("$apiBaseUrl/api/login", loginBody)
        val resultObj = responseRoot["result"] as? JsonObject
        val key = (resultObj?.get("authKey") as? JsonPrimitive)
            ?.takeUnless { it is JsonNull }
            ?.content
            ?.trim()
            .orEmpty()
        if (key.isEmpty()) {
            throw IllegalStateException("Stremio login succeeded without an authKey.")
        }
        return key
    }

    private suspend fun postJson(url: String, body: JsonObject): JsonObject {
        val response = try {
            httpClient.post(url) {
                contentType(ContentType.Application.Json)
                setBody(body.toString())
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            throw IllegalStateException(SafeNetworkError.summarize(t))
        }

        val text = response.bodyAsText().trim()
        val parsed = runCatching { json.parseToJsonElement(text) as? JsonObject }.getOrNull()
        val errorObj = parsed?.get("error") as? JsonObject
        if (errorObj != null) {
            val message = (errorObj["message"] as? JsonPrimitive)
                ?.takeUnless { it is JsonNull }
                ?.content
                ?.trim()
                ?.takeIf { it.isNotEmpty() }
                ?: "Stremio API error."
            throw IllegalStateException(message)
        }

        if (!response.status.isSuccess()) {
            throw IllegalStateException("Stremio API returned HTTP ${response.status.value}.")
        }

        return parsed ?: throw IllegalStateException("Invalid JSON response from Stremio API.")
    }

    companion object {
        const val DEFAULT_STREMIO_API_BASE = "https://api.strem.io"
    }
}
