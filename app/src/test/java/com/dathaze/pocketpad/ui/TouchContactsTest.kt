package com.dathaze.pocketpad.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class TouchContactsTest {
    private class Button(override val slides: Boolean = false) : TouchContacts.Target {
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
        controls.update(snapshot::indexOf, { 7f + it }, { 0f }) { target, _, _ -> target }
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
        controls.update({ if (it == 6) 0 else -1 }, { 10f }, { 0f }) { target, _, _ -> target }
        assertEquals(1, shoulder.cancellations)
        assertEquals(1, controls.count)
        assertEquals(10f, stick.x, 0f)
        controls.up(6)
        controls.up(6)
        assertEquals(1, stick.releases)
        assertEquals(0, controls.count)
    }

    @Test
    fun slidingFingersCanSwapAndCannotDislodgeAHeldKey() {
        val contacts = TouchContacts()
        val a = Button(true)
        val b = Button(true)
        contacts.down(31, 0f, 0f, true) { _, _ -> a }
        contacts.down(2, 0f, 0f, true) { _, _ -> b }
        fun sample(low: Button?, high: Button?) {
            contacts.update({ it }, { it.toFloat() }, { 0f }) { _, id, _ -> if (id == 2f) low else high }
        }
        sample(b, b)
        assertEquals(2, b.pointerId)
        assertEquals(-1, a.pointerId)
        sample(a, b)
        assertEquals(2, a.pointerId)
        assertEquals(31, b.pointerId)
        sample(b, a)
        assertEquals(31, a.pointerId)
        assertEquals(2, b.pointerId)
        sample(null, null)
        assertEquals(2, contacts.slideCount)
        contacts.clear()
        assertEquals(0, contacts.slideCount)
        assertEquals(0, contacts.count)
        sample(a, b)
        assertEquals(-1, a.pointerId)
        assertEquals(-1, b.pointerId)
    }

    @Test
    fun sharedKeyStaysPressedUntilTheLastFingerLeaves() {
        val contacts = TouchContacts()
        val b = Button(true)
        contacts.down(12, 0f, 0f, true) { _, _ -> b }
        contacts.down(2, 0f, 0f, true) { _, _ -> null }
        contacts.update({ it }, { 0f }, { 0f }) { _, _, _ -> b }
        contacts.up(12)
        assertEquals(2, b.pointerId)
        assertEquals(0, b.releases)
        assertEquals(1, b.presses)
        contacts.up(2)
        assertEquals(-1, b.pointerId)
        assertEquals(1, b.releases)
        assertEquals(0, contacts.count)
    }

    @Test
    fun gapsCanEnterKeysButCapturedControlsIgnoreHistoricalSamples() {
        val contacts = TouchContacts()
        val button = Button(true)
        val stick = Button()
        contacts.down(0, 0f, 0f, true) { _, _ -> null }
        contacts.down(1, 0f, 0f, true) { _, _ -> stick }
        contacts.update({ it }, { 45f }, { 0f }, slidesOnly = true) { _, _, _ -> button }
        assertEquals(0f, stick.x, 0f)
        assertEquals(0, button.pointerId)
        contacts.update({ if (it == 0) -1 else 0 }, { 90f }, { 0f }) { _, _, _ -> null }
        assertEquals(90f, stick.x, 0f)
        assertEquals(1, button.cancellations)
        assertEquals(0, contacts.slideCount)
        contacts.down(0, 0f, 0f, false) { _, _ -> null }
        assertEquals(1, contacts.count)
        contacts.down(0, 0f, 0f, false) { _, _ -> button }
        contacts.update({ it }, { 88f }, { 0f }) { _, _, _ -> error("disabled") }
        assertEquals(88f, button.x, 0f)
        assertEquals(0, contacts.slideCount)
    }
}
