package com.nextv.core.network

import com.nextv.core.model.NetworkTransport
import org.junit.Assert.assertEquals
import org.junit.Test

class ConnectivityMonitorTest {
    @Test
    fun classifyNetworkTransport_handlesWifiEthernetAndOffline() {
        assertEquals(
            NetworkTransport.WIFI,
            classifyNetworkTransport(hasInternet = true, hasEthernet = false, hasWifi = true),
        )
        assertEquals(
            NetworkTransport.ETHERNET,
            classifyNetworkTransport(hasInternet = true, hasEthernet = true, hasWifi = false),
        )
        assertEquals(
            NetworkTransport.ETHERNET,
            classifyNetworkTransport(hasInternet = true, hasEthernet = true, hasWifi = true),
        )
        assertEquals(
            NetworkTransport.OFFLINE,
            classifyNetworkTransport(hasInternet = false, hasEthernet = true, hasWifi = true),
        )
        assertEquals(
            NetworkTransport.OFFLINE,
            classifyNetworkTransport(hasInternet = true, hasEthernet = false, hasWifi = false),
        )
    }
}
