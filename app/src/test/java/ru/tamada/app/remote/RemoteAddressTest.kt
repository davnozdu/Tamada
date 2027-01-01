package ru.tamada.app.remote

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RemoteAddressTest {
    @Test
    fun wifiWinsOverMobileData() {
        assertEquals("10.0.1.5", TamadaRemoteServer.pickLanAddress(listOf("rmnet0" to "10.77.1.2", "wlan0" to "10.0.1.5")))
        assertEquals("192.168.43.1", TamadaRemoteServer.pickLanAddress(listOf("rmnet0" to "10.77.1.2", "ap0" to "192.168.43.1")))
        assertNull(TamadaRemoteServer.pickLanAddress(emptyList()))
    }

    @Test
    fun hostAddressesBecomeUrls() {
        assertEquals("http://192.168.1.42:8765", TamadaRemoteClient.normalizeBase(" 192.168.1.42 "))
        assertEquals("http://192.168.1.42:9000", TamadaRemoteClient.normalizeBase("192.168.1.42:9000/"))
        assertEquals("[fe80::1]:8765", TamadaRemoteClient.formatHostPort("fe80::1%wlan0", 8765))
        assertEquals("http://[fe80::1]:8765", TamadaRemoteClient.normalizeBase("[fe80::1]"))
    }
}
