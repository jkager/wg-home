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
}
