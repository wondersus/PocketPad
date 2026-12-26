package com.dathaze.pocketpad.hid

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReconnectPolicyTest {
    @Test
    fun onlySuccessfulConnectionsAreRemembered() {
        val policy = ReconnectPolicy(null)
        policy.select("pc")
        assertNull(policy.lastSuccess)
        assertNull(policy.target)
        assertNull(policy.nextDelayMs())
        policy.connected("pc")
        assertEquals("pc", policy.target)
        policy.select("tv")
        assertNull(policy.target)
        assertEquals("pc", policy.lastSuccess)
        policy.connected("tv")
        assertEquals("tv", policy.target)
    }

    @Test
    fun manualDisconnectSuppressesReconnectEvenAcrossRadioAndAppRestarts() {
        val policy = ReconnectPolicy("pc")
        policy.forget()
        policy.resetBudget()
        assertNull(policy.target)
        assertNull(policy.nextDelayMs())
        assertNull(ReconnectPolicy(policy.lastSuccess).target)
        policy.select("pc")
        assertNull(policy.target)
        policy.connected("pc")
        assertEquals("pc", policy.target)
    }

    @Test
    fun optionDoesNotDeleteRememberedHost() {
        val policy = ReconnectPolicy("pc")
        policy.enabled = false
        assertNull(policy.target)
        assertNull(policy.nextDelayMs())
        policy.enabled = true
        assertEquals("pc", policy.target)
    }

    @Test
    fun failedAttemptsAreBackedOffAndStopUntilSuccessfulConnectionOrRadioRecovery() {
        val policy = ReconnectPolicy("pc")
        val delays = List(7) { requireNotNull(policy.nextDelayMs()) }
        assertTrue(delays.all { it in 500L..30_000L })
        assertTrue(delays.zipWithNext().all { (earlier, later) -> later > earlier })
        repeat(100) { assertNull(policy.nextDelayMs()) }
        policy.resetBudget()
        assertEquals(delays.first(), policy.nextDelayMs())
        policy.connected("pc")
        assertEquals(delays.first(), policy.nextDelayMs())
    }
}
