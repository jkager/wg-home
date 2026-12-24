package io.github.jkager.wghome

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PolicyTest {
    private val config = Settings(true, "HomeTest", setOf("Home", "Café ", "Office"))

    @Test fun exactMatchesRequestDown() {
        for (ssid in config.home) assertEquals(Request.DOWN, config.request(ssid))
    }

    @Test fun otherNetworksRequestUp() {
        for (ssid in listOf("home", "Home-Guest", "Café", " Home", "Office ")) {
            assertEquals(Request.UP, config.request(ssid))
        }
    }

    @Test fun absentOrUnreadableNetworkRequestsUp() {
        assertEquals(Request.UP, config.request(null))
        assertEquals(Request.UP, config.copy(home = emptySet()).request("Home"))
    }

    @Test fun disabledOrIncompleteSettingsLeaveTheTunnelAlone() {
        for (ssid in listOf("Office", "Elsewhere", null)) {
            assertNull(config.copy(enabled = false).request(ssid))
            assertNull(config.copy(tunnel = "").request(ssid))
        }
    }

    @Test fun onlyDecodeQuotedWifiNames() {
        assertEquals("Home ", decodeSsid("\"Home \""))
        assertEquals("\"Home\"", decodeSsid("\"\"Home\"\""))
        for (raw in listOf(null, "<unknown ssid>", "0x1234", "\"\"")) {
            assertNull(decodeSsid(raw))
        }
    }

    @Test fun tunnelNamesFollowWireGuardsRules() {
        for (name in listOf("", "a b", "aaaaaaaaaaaaaaaa", "a/b")) {
            assertNull(config.copy(tunnel = name).request(null))
        }
        assertEquals(Request.UP, config.copy(tunnel = "a_Z-0.1+=").request(null))
    }
}
