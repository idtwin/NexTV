package com.nextv.data.metadata

import java.io.File

internal object TmdbBaseUrlProvider {
    fun resolveBaseUrl(): String = TmdbApiClient.DEFAULT_BASE_URL

    @Suppress("UNUSED_PARAMETER")
    fun configureForDebug(filesDir: File) = Unit
}
