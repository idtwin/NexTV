package com.nextv.data.debrid

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.time.Instant
import java.time.OffsetDateTime

sealed class RealDebridError(
    message: String,
    cause: Throwable? = null,
) : Exception(message, cause) {
    data class Unauthorized(
        val errorCode: Int? = null,
        val detail: String,
    ) : RealDebridError(detail)

    data class RateLimited(
        val errorCode: Int? = null,
        val detail: String,
    ) : RealDebridError(detail)

    data class InfringingOrBlocked(
        val errorCode: Int? = null,
        val detail: String,
    ) : RealDebridError(detail)

    data class ServiceUnavailable(
        val httpStatus: Int,
        val errorCode: Int? = null,
        val detail: String,
    ) : RealDebridError(detail)

    data class BadRequest(
        val httpStatus: Int,
        val errorCode: Int? = null,
        val detail: String,
    ) : RealDebridError(detail)

    data class NetworkError(
        val detail: String,
        override val cause: Throwable? = null,
    ) : RealDebridError(detail, cause)
}

@Serializable
data class RealDebridErrorDto(
    val error: String? = null,
    @SerialName("error_code")
    val errorCode: Int? = null,
)

@Serializable
data class RealDebridUserDto(
    val id: Long = 0L,
    val username: String = "",
    val email: String? = null,
    val points: Int = 0,
    val locale: String? = null,
    val type: String = "free",
    val premium: Long = 0L,
    val expiration: String? = null,
) {
    val isPremium: Boolean
        get() = type.equals("premium", ignoreCase = true)

    fun expirationEpochMillis(): Long? {
        val raw = expiration?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        return runCatching { Instant.parse(raw).toEpochMilli() }
            .recoverCatching { OffsetDateTime.parse(raw).toInstant().toEpochMilli() }
            .getOrNull()
    }
}

@Serializable
data class RealDebridActiveCountDto(
    val nb: Int = 0,
    val limit: Int = 0,
)

@Serializable
data class RealDebridTorrentSummaryDto(
    val id: String,
    val filename: String = "",
    val hash: String = "",
    val bytes: Long = 0L,
    val status: String = "",
    val progress: Double = 0.0,
    val links: List<String> = emptyList(),
    val added: String? = null,
)

@Serializable
data class RealDebridAddMagnetDto(
    val id: String,
    val uri: String = "",
)

@Serializable
data class RealDebridTorrentFileDto(
    val id: Int,
    val path: String = "",
    val bytes: Long = 0L,
    val selected: Int = 0,
)

@Serializable
data class RealDebridTorrentInfoDto(
    val id: String,
    val filename: String = "",
    @SerialName("original_filename")
    val originalFilename: String? = null,
    val hash: String = "",
    val bytes: Long = 0L,
    val status: String = "",
    val progress: Double = 0.0,
    val files: List<RealDebridTorrentFileDto> = emptyList(),
    val links: List<String> = emptyList(),
)

@Serializable
data class RealDebridUnrestrictedLinkDto(
    val id: String = "",
    val filename: String = "",
    val mimeType: String? = null,
    val filesize: Long = 0L,
    val link: String = "",
    val host: String? = null,
    val download: String = "",
    val streamable: Int = 0,
)
