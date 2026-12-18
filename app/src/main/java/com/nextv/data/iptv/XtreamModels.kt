package com.nextv.data.iptv

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull

data class XtreamUserInfo(
    val status: String? = null,
    val auth: Int? = null,
    val expDate: Long? = null,
    val activeCons: Int? = null,
    val maxConnections: Int? = null,
)

data class XtreamServerInfo(
    val url: String? = null,
    val port: String? = null,
    val httpsPort: String? = null,
    val serverProtocol: String? = null,
    val timezone: String? = null,
    val timeNow: String? = null,
)

data class XtreamAccountInfo(
    val userInfo: XtreamUserInfo? = null,
    val serverInfo: XtreamServerInfo? = null,
) {
    val isAuthenticated: Boolean
        get() {
            val user = userInfo ?: return false
            val blocked = user.status?.lowercase() in BLOCKED_STATUSES
            return user.auth == 1 && !blocked
        }

    private companion object {
        val BLOCKED_STATUSES = setOf("disabled", "expired", "banned")
    }
}

data class XtreamLiveCategory(
    val categoryId: String,
    val categoryName: String,
    val parentId: Int? = null,
)

data class XtreamLiveStream(
    val streamId: String,
    val name: String,
    val num: Int? = null,
    val streamIcon: String? = null,
    val epgChannelId: String? = null,
    val categoryId: String? = null,
    val streamType: String? = null,
)

data class XtreamShortEpgEntry(
    val id: String? = null,
    val epgId: String? = null,
    val title: String,
    val description: String = "",
    val start: String? = null,
    val end: String? = null,
    val startTimestamp: Long? = null,
    val stopTimestamp: Long? = null,
)

internal fun JsonObject.optFlexibleString(key: String): String? {
    val primitive = this[key].asScalarPrimitive() ?: return null
    val trimmed = primitive.content.trim()
    return trimmed.takeIf { it.isNotEmpty() && !it.equals("null", ignoreCase = true) }
}

internal fun JsonObject.optFlexibleInt(key: String): Int? {
    val primitive = this[key].asScalarPrimitive() ?: return null
    primitive.intOrNull?.let { return it }
    primitive.booleanOrNull?.let { return if (it) 1 else 0 }
    val raw = primitive.content.trim()
    if (raw.isEmpty() || raw.equals("null", ignoreCase = true)) return null
    return raw.toIntOrNull() ?: raw.toDoubleOrNull()?.toInt()
}

internal fun JsonObject.optFlexibleLong(key: String): Long? {
    val primitive = this[key].asScalarPrimitive() ?: return null
    primitive.longOrNull?.let { return it }
    val raw = primitive.content.trim()
    if (raw.isEmpty() || raw.equals("null", ignoreCase = true)) return null
    return raw.toLongOrNull() ?: raw.toDoubleOrNull()?.toLong()
}

private fun JsonElement?.asScalarPrimitive(): JsonPrimitive? =
    when (this) {
        null, is JsonNull, is JsonArray, is JsonObject -> null
        is JsonPrimitive -> this
    }
