package com.dathaze.pocketpad.usb

import com.dathaze.pocketpad.hid.GamepadState
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertNull
import org.junit.Test

class UsbFramesTest {
    private val frames = UsbFrames()
    private val neutral = GamepadState().toReport()

    @Test fun everyReceiverStartsAtRest() {
        val held = GamepadState().apply { buttons = 3; lt = 220 }
        frames.offer(held)
        assertNull(frames.next(0))
        frames.begin()
        assertArrayEquals(neutral, frames.next(0))
        frames.offer(held)
        frames.reset()
        assertNull(frames.next(0))
        frames.begin()
        assertArrayEquals(neutral, frames.next(0))
    }

    @Test fun tapAndReleaseAreSeparateEvenWithPendingAxisChanges() {
        frames.begin()
        frames.next(0)
        val pad = GamepadState().apply { buttons = 1; lx = 133 }
        frames.offer(pad)
        pad.lx = 255
        frames.offer(pad)
        val down = pad.toReport()
        pad.reset()
        frames.offer(pad)
        assertArrayEquals(down, frames.next(0))
        assertArrayEquals(neutral, frames.next(0))
    }

    @Test fun heartbeatKeepsTheLastStateAndRawButtonOrder() {
        frames.begin()
        val pad = GamepadState().apply {
            buttons = 0x1a46; hat = 7; lx = 255; ly = 0; rx = 99; ry = 4; lt = 173; rt = 64
        }
        frames.offer(pad)
        frames.next(0)
        val expected = byteArrayOf(0x46, 0x1a, 7, -1, 0, 99, 4, -83, 64)
        assertArrayEquals(expected, frames.next(0))
        pad.reset()
        assertArrayEquals(expected, frames.next(0))
    }
}
