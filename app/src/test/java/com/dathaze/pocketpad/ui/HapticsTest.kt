package com.dathaze.pocketpad.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HapticsTest {
    @Test
    fun offSilencesAllEventsAndExistingSavedNamesStillWork() {
        for (name in listOf("OFF", "LIGHT", "STRONG")) {
            assertEquals(name, Haptics.Level.valueOf(name).name)
        }
        Cue.entries.forEach { assertNull(it.pulse(Haptics.Level.OFF)) }
    }

    @Test
    fun strengthAndDurationIncreaseTogetherForBothKindsOfMotor() {
        val levels = listOf(Haptics.Level.LIGHT, Haptics.Level.MEDIUM, Haptics.Level.STRONG)
        fun checkAscending(values: List<Pulse>) {
            assertTrue(values.all { it.durationMs in 1L..25L && it.strength in 1..255 })
            values.zipWithNext().forEach { (weak, strong) ->
                assertTrue(weak.durationMs < strong.durationMs)
                assertTrue(weak.strength < strong.strength)
            }
        }
        Cue.entries.forEach { cue -> checkAscending(levels.map { cue.pulse(it)!! }) }
        levels.forEach { level -> checkAscending(listOf(Cue.TICK, Cue.PRESS, Cue.STOP).map { it.pulse(level)!! }) }
    }

    @Test
    fun simultaneousFingersGenerateOneCueAndDisabledStopsDoNotSilenceOrdinaryButtons() {
        for (order in listOf(Cue.entries.toList(), Cue.entries.reversed())) {
            var enabled: Cue? = null
            var disabled: Cue? = null
            for (cue in order) {
                enabled = cue.merge(enabled, true)
                disabled = cue.merge(disabled, false)
            }
            assertEquals(Cue.STOP, enabled)
            assertEquals(Cue.PAD_KEY, disabled)
            assertEquals(Cue.PRESS, Cue.PRESS.merge(Cue.TICK, false))
        }
        assertNull(Cue.STOP.merge(null, false))
    }

    @Test
    fun repeatedPressesAndDirectionChangesAreThrottledWithoutStarvingTheNextPress() {
        val cadence = HapticCadence()
        assertTrue(cadence.allow(Cue.PRESS, 0))
        assertFalse(cadence.allow(Cue.PRESS, 12))
        assertTrue(cadence.allow(Cue.PRESS, 28))
        for (time in 29L..91L) assertFalse(cadence.allow(Cue.TICK, time))
        assertTrue(cadence.allow(Cue.TICK, 92))
        assertTrue(cadence.allow(Cue.PRESS, 120))
    }

    @Test
    fun mechanicalStopsAreRateLimitedIndependentlyOfSystemMutedTouches() {
        val cadence = HapticCadence()
        assertTrue(cadence.allow(Cue.PRESS, 100))
        assertTrue(cadence.allow(Cue.STOP, 115))
        assertFalse(cadence.allow(Cue.STOP, 116))
        assertFalse(cadence.allow(Cue.TICK, 120))
        assertTrue(cadence.allow(Cue.STOP, 195))
    }

    @Test
    fun padKeysAndDirectionStepsAreIndependentOfTouchAndLimitVibration() {
        val cadence = HapticCadence()
        assertTrue(Cue.PAD_KEY.mechanical && Cue.DIRECTION.mechanical)
        assertFalse(Cue.TICK.mechanical || Cue.PRESS.mechanical)
        assertEquals(Cue.DIRECTION, Cue.DIRECTION.merge(null, stopsEnabled = false))
        assertTrue(cadence.allow(Cue.PRESS, 0))
        assertTrue(cadence.allow(Cue.PAD_KEY, 1))
        assertFalse(cadence.allow(Cue.PAD_KEY, 16))
        assertTrue(cadence.allow(Cue.PAD_KEY, 25))
        assertFalse(cadence.allow(Cue.DIRECTION, 56))
        assertTrue(cadence.allow(Cue.DIRECTION, 60))
        assertTrue(cadence.allow(Cue.STOP, 65))
        assertFalse(cadence.allow(Cue.DIRECTION, 75))
        assertTrue(cadence.allow(Cue.DIRECTION, 100))
    }

    @Test
    fun aTriggerHitsItsLimitOnceUntilItWithdrawsOrTheFingerLifts() {
        val trigger = TravelLimit()
        assertFalse(trigger.trigger(0))
        assertFalse(trigger.trigger(254))
        assertTrue(trigger.trigger(255))
        for (value in listOf(255, 254, 255, 225, 255)) assertFalse(trigger.trigger(value))
        assertFalse(trigger.trigger(200))
        assertTrue(trigger.trigger(255))
        trigger.reset()
        assertTrue(trigger.trigger(255))
    }

    @Test
    fun leftRightAndFloatingSticksCanDetectAnEdgeInAnyDirectionWithoutBuzzingAlongIt() {
        val radius = 100f
        val first = TravelLimit()
        val second = TravelLimit()
        fun move(limit: TravelLimit, x: Float, y: Float): Boolean {
            val state = ControlGeometry.stickReading(x, y, radius)
            return limit.stick(state.knobX, state.knobY, radius)
        }
        assertFalse(first.stick(0f, 0f, 0f))
        assertFalse(move(first, 0f, 0f))
        assertFalse(move(first, 80f, 0f))
        assertTrue(move(first, 90f, 90f))
        assertTrue(move(second, -90f, -90f))
        assertFalse(move(first, 0f, 81f))
        assertFalse(move(first, 0f, 105f))
        assertFalse(move(first, 0f, 60f))
        assertTrue(move(first, -100f, 0f))
        assertFalse(move(second, -100f, 0f))
        second.reset()
        assertTrue(move(second, 0f, -100f))
    }
}
