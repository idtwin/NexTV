package com.nextv.data.metadata

/**
 * Repository contract for TMDB catalog metadata enrichment.
 */
interface MetadataRepositoryContract {
    suspend fun isConfigured(): Boolean
}
