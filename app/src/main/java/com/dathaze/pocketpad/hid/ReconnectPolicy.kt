package com.dathaze.pocketpad.hid

/**
 * Only a successful HID connection may become an automatic destination.
 * Explicit choices supersede the saved host until a connection succeeds.
 */
internal class ReconnectPolicy(lastDevice: String?) {
    var lastSuccess = lastDevice
        private set
    var enabled = true
    private var manualSelection: String? = null
    private var attempts = 0

    val exhausted: Boolean get() = attempts >= DELAYS.size

    val target: String?
        get() = lastSuccess?.takeIf { enabled && (manualSelection == null || manualSelection == it) }

    fun select(address: String) {
        manualSelection = address
        resetBudget()
    }

    fun connected(address: String) {
        lastSuccess = address
        manualSelection = null
        resetBudget()
    }

    fun forget() {
        lastSuccess = null
        manualSelection = null
        resetBudget()
    }

    fun resetBudget() {
        attempts = 0
    }

    fun nextDelayMs(): Long? {
        if (target == null || exhausted) return null
        return DELAYS[attempts++]
    }

    private companion object {
        val DELAYS = longArrayOf(750L, 1_500L, 3_000L, 6_000L, 12_000L, 24_000L, 30_000L)
    }
}
