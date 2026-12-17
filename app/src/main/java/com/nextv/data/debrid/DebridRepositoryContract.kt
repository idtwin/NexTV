package com.nextv.data.debrid

/**
 * Repository contract for user-linked Real-Debrid account and stream resolution.
 */
interface DebridRepositoryContract {
    suspend fun isAuthorized(): Boolean
}
