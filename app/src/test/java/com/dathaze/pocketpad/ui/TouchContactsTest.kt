package com.dathaze.pocketpad.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class TouchContactsTest {
    private class Button : TouchContacts.Target {
        override var pointerId = -1
        var x = 0f
        var presses = 0
        var releases = 0
        var cancellations = 0
        override fun onDown(x: Float, y: Float) { presses++ }
        override fun onMove(x: Float, y: Float) { this.x = x }
        override fun onUp() { releases++ }
        override fun onCancel() { cancellations++ }
    }

    @Test
    fun changingIndicesAndLiftingOneFingerKeepOtherControlsBound() {
        val controls = TouchContacts()
        val stick = Button()
        val trigger = Button()
        val jump = Button()
        controls.down(2, 0f, 0f) { _, _ -> stick }
        controls.down(0, 0f, 0f) { _, _ -> trigger }
        controls.down(31, 0f, 0f) { _, _ -> jump }
        controls.down(3, 0f, 0f) { _, _ -> stick }
        assertEquals(3, controls.count)
        assertEquals(1, stick.presses)
        controls.up(0)
        assertEquals(1, trigger.releases)
        val snapshot = listOf(31, 2)
        controls.update(snapshot::indexOf) { target, index -> target.onMove(7f + index, 0f) }
        assertEquals(7f, jump.x, 0f)
        assertEquals(8f, stick.x, 0f)
        controls.clear()
        assertEquals(0, controls.count)
        assertEquals(1, stick.cancellations)
        assertEquals(1, jump.cancellations)
        assertEquals(0, jump.releases)
    }

    @Test
    fun missingFingerAndReusedIdCancelOnlyStaleTargets() {
        val controls = TouchContacts()
        val settings = Button()
        val shoulder = Button()
        val stick = Button()
        controls.down(4, 0f, 0f) { _, _ -> settings }
        controls.down(4, 0f, 0f) { _, _ -> shoulder }
        controls.down(6, 0f, 0f) { _, _ -> stick }
        assertEquals(-1, settings.pointerId)
        assertEquals(1, settings.cancellations)
        assertEquals(0, settings.releases)
        controls.update({ if (it == 6) 0 else -1 }) { target, _ -> target.onMove(10f, 0f) }
        assertEquals(1, shoulder.cancellations)
        assertEquals(1, controls.count)
        assertEquals(10f, stick.x, 0f)
        controls.up(6)
        controls.up(6)
        assertEquals(1, stick.releases)
        assertEquals(0, controls.count)
    }
}
