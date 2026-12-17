package com.nextv.core.pairing

/**
 * Contract for QR / PIN device pairing flows (e.g., Real-Debrid OAuth device code) in Phase 2+.
 */
interface DevicePairingContract {
    suspend fun requestDeviceCode(): String
}
