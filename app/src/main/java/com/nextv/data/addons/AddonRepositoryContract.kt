package com.nextv.data.addons

/**
 * Repository contract for bring-your-own Stremio-protocol add-ons.
 */
interface AddonRepositoryContract {
    suspend fun validateManifest(manifestUrl: String): Boolean
}
