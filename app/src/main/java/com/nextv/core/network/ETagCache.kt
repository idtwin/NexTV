package com.nextv.core.network

import java.security.MessageDigest

data class CachedHttpBody(
    val etag: String,
    val body: String,
    val storedAtEpochMillis: Long,
)

/**
 * Bounded in-memory LRU ETag cache supporting HTTP 304 Not Modified payload reuse.
 */
class ETagCache(
    private val maxEntries: Int = DEFAULT_MAX_ENTRIES,
    private val nowProvider: () -> Long = System::currentTimeMillis,
) {
    private val lock = Any()
    private val map = object : LinkedHashMap<String, CachedHttpBody>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CachedHttpBody>?): Boolean =
            size > maxEntries
    }

    init {
        require(maxEntries > 0) { "maxEntries must be > 0" }
    }

    fun get(key: String): CachedHttpBody? = synchronized(lock) { map[key] }

    fun put(
        key: String,
        etag: String,
        body: String,
    ) {
        val cleanEtag = etag.trim()
        if (cleanEtag.isEmpty()) return
        synchronized(lock) {
            map[key] = CachedHttpBody(
                etag = cleanEtag,
                body = body,
                storedAtEpochMillis = nowProvider(),
            )
        }
    }

    fun clear() {
        synchronized(lock) {
            map.clear()
        }
    }

    fun keyFor(
        url: String,
        authScope: String = "",
    ): String {
        val scopeHash = if (authScope.isBlank()) {
            "public"
        } else {
            val digest = MessageDigest.getInstance("SHA-256")
                .digest(authScope.toByteArray(Charsets.UTF_8))
            digest.joinToString(separator = "") { "%02x".format(it) }.take(12)
        }
        return "$scopeHash|$url"
    }

    companion object {
        const val DEFAULT_MAX_ENTRIES = 128
    }
}
