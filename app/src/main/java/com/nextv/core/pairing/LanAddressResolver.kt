package com.nextv.core.pairing

import java.net.Inet4Address
import java.net.NetworkInterface

/**
 * Resolves the device's active non-loopback IPv4 LAN address for local phone pairing.
 */
object LanAddressResolver {
    fun resolveLanIpv4(): String {
        val candidates = mutableListOf<Pair<Int, String>>()
        runCatching {
            val interfaces = NetworkInterface.getNetworkInterfaces() ?: return@runCatching
            while (interfaces.hasMoreElements()) {
                val nif = interfaces.nextElement()
                if (!nif.isUp || nif.isLoopback || nif.isVirtual) continue

                val ifaceName = nif.name.lowercase()
                val ifaceScore = when {
                    ifaceName.startsWith("wlan") -> 30
                    ifaceName.startsWith("eth") -> 25
                    ifaceName.startsWith("en") -> 20
                    else -> 10
                }

                val addresses = nif.inetAddresses
                while (addresses.hasMoreElements()) {
                    val addr = addresses.nextElement()
                    if (addr is Inet4Address && !addr.isLoopbackAddress && !addr.isLinkLocalAddress) {
                        val host = addr.hostAddress ?: continue
                        val siteScore = if (addr.isSiteLocalAddress) 10 else 0
                        candidates += (ifaceScore + siteScore) to host
                    }
                }
            }
        }
        return candidates.maxByOrNull { it.first }?.second ?: "127.0.0.1"
    }
}
