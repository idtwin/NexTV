package com.nextv.data.metadata

import java.io.File

internal object TmdbBaseUrlProvider {
    private const val OVERRIDE_FILE_NAME = "debug_tmdb_base_url.txt"

    @Volatile
    private var overrideUrl: String? = null

    fun configureForDebug(filesDir: File) {
        val file = File(filesDir, OVERRIDE_FILE_NAME)
        val raw = if (file.exists()) {
            runCatching { file.readText().trim() }.getOrNull()
        } else {
            null
        }
        overrideUrl = raw?.takeIf { it.startsWith("http://") || it.startsWith("https://") }
            ?.trimEnd('/')
    }

    fun resolveBaseUrl(): String = overrideUrl ?: TmdbApiClient.DEFAULT_BASE_URL
}
