package com.dathaze.pocketpad.hid

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class StandaloneGamepadTest {
    private val profile = HostType.GAMEPAD

    @Test
    fun descriptorDeclaresOneNineByteGamepadWithoutKeyboard() {
        assertEquals(2.toByte(), profile.subclass)
        assertFalse(profile.supportsKeyboard)
        assertTrue(HostType.TV_PC.supportsKeyboard)
        assertTrue(HostType.FIRE_TV.supportsKeyboard)
        val d = profile.descriptor
        val inputs = mutableListOf<List<Int>>()
        val usages = mutableListOf<Int>()
        val ids = mutableListOf<Int>()
        var count = 0
        var size = 0
        var unit = 0
        var maximum = 0
        var physicalMaximum = 0
        var depth = 0
        var index = 0
        while (index < d.size) {
            val prefix = d[index++].toInt() and 255
            val length = prefix and 3
            var value = 0
            repeat(if (length == 3) 4 else length) {
                value = value or ((d[index++].toInt() and 255) shl (8 * it))
            }
            when (prefix and 0xFC) {
                0xA0 -> depth++
                0xC0 -> depth--
                0x84 -> ids.add(value)
                0x08 -> usages.add(value)
                0x64 -> unit = value
                0x44 -> physicalMaximum = value
                0x24 -> maximum = value
                0x74 -> size = value
                0x94 -> count = value
                0x80 -> inputs.add(listOf(count * size, value, maximum, unit, physicalMaximum))
            }
            assertTrue(depth >= 0)
        }
        assertEquals(0, depth)
        assertEquals(listOf(HidConstants.REPORT_ID), ids)
        assertEquals(listOf(5, 0x39, 0x30, 0x31, 0x33, 0x34, 0x32, 0x35), usages)
        assertEquals(listOf(13, 3, 4, 4, 48), inputs.map { it.first() })
        assertEquals(HidConstants.GAMEPAD_REPORT_SIZE * 8, inputs.sumOf { it.first() })
        assertEquals(listOf(2, 3, 0x42, 3, 2), inputs.map { it[1] })
        assertEquals(listOf(4, 0x42, 7, 0x14, 315), inputs[2])
        assertEquals(listOf(48, 2, 255, 0, 0), inputs.last())
    }

    @Test
    fun windowsButtonsFollowTheStandardTenThenGuideAndTriggers() {
        val order = with(HidConstants) {
            listOf(BTN_CROSS, BTN_CIRCLE, BTN_SQUARE, BTN_TRIANGLE, BTN_L1, BTN_R1,
                BTN_SHARE, BTN_OPTIONS, BTN_L3, BTN_R3, BTN_PS, BTN_L2, BTN_R2)
        }
        val destination = ByteArray(9)
        order.forEachIndexed { slot, index ->
            val state = GamepadState().apply { setButton(index, true) }
            profile.writeReport(state, destination)
            val bits = (destination[0].toInt() and 255) or (destination[1].toInt() shl 8)
            assertEquals(1 shl slot, bits)
            for (old in listOf(HostType.TV_PC, HostType.FIRE_TV)) {
                old.writeReport(state, destination)
                assertArrayEquals(state.toReport(), destination)
            }
        }
    }

    @Test
    fun eachAxisIsIndependentAndNeutralIsRestored() {
        val state = GamepadState().apply {
            buttons = 0xffff
            lx = 0
            ly = 255
            rx = 128
            ry = 75
            lt = 246
            rt = 128
        }
        val destination = ByteArray(9)
        for (angle in 0..8) {
            state.hat = angle
            profile.writeReport(state, destination)
            assertEquals(listOf(255, 31, angle, 0, 255, 128, 75, 246, 128),
                destination.map { it.toInt() and 255 })
        }
        state.reset()
        profile.writeReport(state, destination)
        assertArrayEquals(HidConstants.neutralGamepadReport(), destination)
    }

    @Test
    fun controlRequestsRespectTheActiveDescriptorAndHeldInputs() {
        val held = GamepadState().apply { lt = 174; hat = 5; setButton(0, true) }.toReport()
        val reply = HidReportRequests.getReport(1, 1, 8, 1, false, held)
        assertArrayEquals(held.copyOf(8), (reply as HidRequestOutcome.Reply).payload)
        assertSame(HidRequestOutcome.UnknownReportId, HidReportRequests.getReport(1, 2, 8, 1, false))
        assertSame(HidRequestOutcome.UnknownReportId, HidReportRequests.setReport(1, 2, 1, false))
        val keyboard = HidConstants.keyboardReport(HidConstants.KEY_ENTER)
        val keyReply = HidReportRequests.getReport(1, 2, 0, 1, true, held, keyboard)
        assertArrayEquals(keyboard, (keyReply as HidRequestOutcome.Reply).payload)
    }
}
