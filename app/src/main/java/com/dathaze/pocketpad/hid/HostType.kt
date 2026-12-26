package com.dathaze.pocketpad.hid

import android.bluetooth.BluetoothHidDevice

/** Legacy modes keep their original descriptor, including the optional keyboard. */
enum class HostType(val subclass: Byte, val supportsKeyboard: Boolean) {
    GAMEPAD(BluetoothHidDevice.SUBCLASS2_GAMEPAD, false),
    TV_PC(BluetoothHidDevice.SUBCLASS1_COMBO, true),
    FIRE_TV(BluetoothHidDevice.SUBCLASS2_GAMEPAD, true);

    val storedValue: String get() = name

    val descriptor: ByteArray
        get() = if (supportsKeyboard) HidConstants.REPORT_DESCRIPTOR else HidConstants.PC_DESCRIPTOR

    fun writeReport(state: GamepadState, destination: ByteArray) {
        state.writeReport(destination)
        if (this != GAMEPAD) return
        // First ten buttons follow the XUSB DirectInput order. Preserve Guide and
        // digital triggers as extra buttons; analog LT/RT remain independent.
        val bits = state.buttons
        val mapped = (bits and 0x3f) or ((bits and 0x1f00) ushr 2) or ((bits and 0xc0) shl 5)
        destination[0] = mapped.toByte()
        destination[1] = (mapped ushr 8).toByte()
    }

    companion object {
        const val PREF = "host_type"

        /** Fallback for old preferences; new installations explicitly select GAMEPAD. */
        val DEFAULT = TV_PC

        fun fromPrefs(stored: String?): HostType =
            entries.firstOrNull { it.storedValue == stored } ?: DEFAULT
    }
}
