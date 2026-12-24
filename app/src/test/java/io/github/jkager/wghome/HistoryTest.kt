package io.github.jkager.wghome

import org.junit.Assert.*
import org.junit.Test

class HistoryTest {
    @Test fun retentionSupportsCustomDurationsAndNever() {
        assertEquals(7 * 86400000L, DEFAULT_RETENTION)
        assertEquals(0L, duration(0, 0, 0))
        assertEquals(60000L, duration(0, 0, 1))
        assertEquals(123 * 86400000L + 17 * 3600000L + 29 * 60000L, duration(123, 17, 29))
        assertNull(duration(-1, 0, 0))
        assertNull(duration(Long.MAX_VALUE, 0, 0))
        assertNull(duration(0, 24, 0))
        assertNull(duration(0, 0, 60))
    }

    @Test fun hideUnavailableAddressesAndKeepRealAccessPoints() {
        for (mac in listOf(null, "02:00:00:00:00:00", "00:00:00:00:00:00", "invalid")) {
            assertNull(accessPoint(mac))
        }
        assertEquals("02:01:02:03:04:05", accessPoint("02:01:02:03:04:05"))
    }

    @Test fun reportRoamingWithoutClaimingAnotherCommand() {
        fun render(wifi: Wifi?, request: Request, sent: Boolean) =
            observation(wifi, "Test", request, sent)
        val wifi = Wifi("Café", "02:01:02:03:04:05")
        val first = render(wifi, Request.DOWN, true)
        assertTrue(first.contains("Café") && first.contains(wifi.bssid!!))
        assertTrue(first.contains("Requested Test off"))
        val roam = render(wifi.copy(bssid = "02:01:02:03:04:06"), Request.DOWN, false)
        assertTrue(roam.contains("02:01:02:03:04:06"))
        assertFalse(roam.contains("Requested"))
        assertTrue(render(null, Request.UP, true).contains("Requested Test on"))
        assertTrue(render(Wifi(null, null), Request.UP, true).contains("unreadable"))
    }

    @Test fun diagnosticsKeepIdentifiersAndRequestDetails() {
        val wifi = Wifi("Café", "02:01:02:03:04:05")
        val text = report(listOf(Entry(10, observation(wifi, "Test", Request.DOWN, true))))
        for (detail in listOf("Requested Test off", "Café", "02:01:02:03:04:05", "1970-01-01T00:00:00.010Z")) {
            assertTrue(text.contains(detail))
        }
    }

    @Test fun wifiNamesCannotForgeAdditionalLines() {
        val text = observation(Wifi("Guest\nRequested Fake on", null), "Test", Request.UP, true)
        assertEquals(2, text.lines().size)
        assertTrue(text.contains("Guest\\nRequested Fake on"))
    }
}
