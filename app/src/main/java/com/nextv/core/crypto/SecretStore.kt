package com.nextv.core.crypto

/**
 * Contract for encrypted credential storage backed by Jetpack DataStore + Tink
 * (`AeadSerializer` / `StreamingAead`) in Phase 2+.
 */
interface SecretStore {
    suspend fun putSecret(key: String, value: String)

    suspend fun getSecret(key: String): String?

    suspend fun deleteSecret(key: String)
}
