package com.dathaze.pocketpad.usb

import androidx.test.platform.app.InstrumentationRegistry
import com.dathaze.pocketpad.hid.GamepadState
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Test

class UsbTransportTest {
    // Requires TestUSBDevice running on the attached computer. Never creates a virtual pad.
    @Test fun monitorOverAdb() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("usbTest") == "1")
        val states = LinkedBlockingQueue<UsbGamepad.State>()
        val link = UsbGamepad(InstrumentationRegistry.getInstrumentation().targetContext.packageName) { _, state ->
            states.offer(state)
        }
        try {
            link.start()
            repeat(2) {
                assertEquals(UsbGamepad.State.MONITOR, states.poll(12, TimeUnit.SECONDS))
                val press = GamepadState().apply {
                    buttons = 0x481; hat = 3; lx = 31; ly = 47; rx = 198; ry = 206; lt = 179; rt = 247
                }
                link.send(press)
                link.send(GamepadState())
                assertEquals(UsbGamepad.State.WAITING, states.poll(4, TimeUnit.SECONDS))
            }
        } finally {
            link.close()
        }
    }
}
