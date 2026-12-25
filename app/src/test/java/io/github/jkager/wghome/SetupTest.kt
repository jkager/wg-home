package io.github.jkager.wghome

import org.junit.Assert.*
import org.junit.Test

class SetupTest {
    private val ready = Setup(true, true, true, true, true, "Home", true, "Home")

    @Test fun startupAndBadgeShareAllEightRequiredChecks() {
        assertEquals(0, ready.remaining)
        assertEquals(8, Setup(false, false, false, false, false, "", false, "").remaining)
        assertEquals(1, ready.copy(unrestricted = false).remaining)
        assertEquals(2, ready.copy(remote = false, approved = "").remaining)
        assertEquals(1, ready.copy(tunnel = "Other").remaining)
        assertEquals(2, ready.copy(tunnel = "invalid name").remaining)
    }

    @Test fun buildHasVersionAndUtcTimestamp() {
        assertEquals("0.2.1", BuildConfig.VERSION_NAME)
        assertEquals(4, BuildConfig.VERSION_CODE)
        assertTrue(java.time.Instant.parse(BuildConfig.BUILT_AT).epochSecond > 0)
    }
}
