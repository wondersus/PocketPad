package com.dathaze.pocketpad.ui

import android.content.SharedPreferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.lang.reflect.Proxy
import kotlin.math.hypot

class InputTuningTest {
    private val geometry = ControlGeometry
    private val radius = 100f
    private val travel = radius * geometry.STICK_TRAVEL

    @Test
    fun radialRestAndCentreAreIndependentPerThumb() {
        val settings = InputTuning(leftDeadZone = 25, rightDeadZone = 1)
        val left = geometry.stickReading(12f, -12f, radius, settings.left)
        val right = geometry.stickReading(12f, -12f, radius, settings.right)
        assertEquals(128, left.x)
        assertEquals(128, left.y)
        assertTrue(right.x > 128 && right.y < 128)
        val returned = geometry.stickReading(0f, 0f, radius, settings.right, right)
        assertSame(right, returned)
        assertEquals(128, returned.x)
        assertEquals(128, returned.y)
        assertEquals(0f, returned.knobX, 0f)
    }

    @Test
    fun sensitivityAndCurveNeverLoseOrOvershootTheRim() {
        val out = ControlGeometry.StickReading()
        for (gain in listOf(50, 100, 150)) for (curve in listOf(50, 100, 200)) {
            val profile = ControlGeometry.StickProfile(10, gain, curve)
            var previous = 128
            for (step in 0..120) {
                val distance = travel * step / 100f
                geometry.stickReading(distance, 0f, radius, profile, out)
                assertTrue(out.x in previous..255)
                assertEquals(128, out.y)
                if (step <= 10) assertEquals(128, out.x)
                if (step >= 100) assertEquals(255, out.x)
                previous = out.x
            }
            geometry.stickReading(-999f, 999f, radius, profile, out)
            assertEquals(128 - out.x, out.y - 128)
            assertEquals(127f, hypot(out.x - 128f, out.y - 128f), 1f)
        }
    }

    @Test
    fun increasingGainAndIncreasingCurveHaveDistinctEffects() {
        fun midpoint(gain: Int, curve: Int) = geometry.stickReading(
            travel / 2f, 0f, radius, ControlGeometry.StickProfile(0, gain, curve)
        ).x
        assertTrue(midpoint(100, 180) < midpoint(100, 100))
        assertTrue(midpoint(100, 100) < midpoint(140, 100))
        assertTrue(midpoint(50, 100) < midpoint(100, 100))
    }

    @Test
    fun bothTriggerModesCanReachTheirEndpointsNearTheScreenEdge() {
        for (gain in listOf(50, 100, 200)) {
            fun pedal(delta: Float) = geometry.triggerValue(delta, 40f, true, gain, 10, 60f)
            fun shoot(delta: Float) = geometry.triggerValue(delta, 40f, false, gain, 10, 20f)
            assertEquals(0, pedal(0f))
            assertEquals(0, pedal(5f))
            assertTrue(pedal(30f) in 1..254)
            assertEquals(255, pedal(60f))
            assertEquals(255, shoot(0f))
            assertEquals(255, shoot(-2f))
            assertTrue(shoot(-10f) in 1..254)
            assertEquals(0, shoot(-20f))
            var previous = 0
            for (drag in -20..150) {
                val next = pedal(drag.toFloat())
                assertTrue(next in previous..255)
                previous = next
            }
        }
        assertTrue(geometry.triggerValue(40f, 40f, true, 150) > geometry.triggerValue(40f, 40f, true, 50))
    }

    @Test
    fun pullHasFineControlAtBothEndsAndNoJumpAtTheDeadZone() {
        val travel = 40f * ControlGeometry.PULL_TRAVEL
        fun pull(fraction: Float) = geometry.triggerValue(travel * fraction, 40f, true, deadZone = 4)
        assertEquals(0, pull(-1f))
        assertEquals(0, pull(.04f))
        assertTrue(pull(.28f) in 45..55)
        assertTrue(pull(.52f) in 127..128)
        assertTrue(pull(.76f) in 200..210)
        assertEquals(255, pull(1f))
        assertEquals(255, pull(2f))
        for (gain in listOf(50, 100, 200)) {
            val values = (0..1000).map { geometry.triggerValue(travel * it / 1000f, 40f, true, gain, 4) }
            assertEquals((0..255).toList(), values.distinct())
            assertEquals(values.sorted(), values)
        }
    }

    @Test
    fun steeringDoesNotOscillateBetweenAdjacentStepsOrDelayReversals() {
        val profile = ControlGeometry.StickProfile(0, 100, 100)
        val result = ControlGeometry.StickReading()
        fun steer(value: Float) = geometry.stickReading(value * travel / 127f, 0f, radius, profile, result).x
        assertEquals(168, steer(40f))
        repeat(20) { assertEquals(168, steer(if (it % 2 == 0) 40.68f else 40.33f)) }
        assertEquals(169, steer(40.9f))
        assertEquals(169, steer(40.38f))
        assertEquals(1, steer(-127f))
        assertEquals(255, steer(127f))
        assertEquals(128, steer(0f))
    }

    @Test
    fun excessPullDoesNotCreateDeadTravelWhenBackingOff() {
        for (density in listOf(1f, 2.75f, 4f)) for (radiusDp in listOf(15f, 32f, 70f)) {
            val stroke = TriggerStroke()
            val start = 70f * density
            val reach = TriggerStroke.pullDistance(radiusDp * density, density)
            assertTrue(reach / density in 88f..128f)
            assertEquals(0, stroke.start(start, radiusDp * density, density, 500f * density, true))
            fun read(fraction: Float) = stroke.move(start + fraction * reach, 100, 4)
            assertEquals(0, read(.025f))
            assertTrue(read(.5f) in 115..130)
            assertEquals(255, read(1.65f))
            assertTrue(read(1.60f) in 230..254)
            assertTrue(read(1.15f) in 115..130)
            assertEquals(0, read(.65f))
            assertEquals(0, read(0f))
            assertTrue(read(.5f) in 115..130)
        }
    }

    @Test
    fun holdingAStrokeSuppressesTremorButSlowSmallMovementsAccumulate() {
        val stroke = TriggerStroke()
        stroke.start(30f, 40f, 1f, 400f, true)
        fun value(y: Float) = stroke.move(y, 100, 4)
        val half = value(94f)
        repeat(30) { assertEquals(half, value(if (it % 2 == 0) 94.4f else 93.6f)) }
        for (i in 1..8) value(94f + .1f * i)
        assertTrue(value(94.8f) > half)
        assertEquals(255, value(158f))
        assertEquals(0, value(30f))
    }

    @Test
    fun nearEdgeAndRegripAlwaysRecoverBothEnds() {
        val stroke = TriggerStroke()
        for (gain in listOf(50, 100, 200)) for (pull in listOf(true, false)) {
            val base = if (pull) 0 else 255
            assertEquals(base, stroke.start(90f, 34f, 2f, 10f, pull))
            val end = if (pull) 99f else 81f
            assertEquals(255 - base, stroke.move(end, gain, 30))
            assertEquals(base, stroke.move(90f, gain, 30))
        }
    }

    @Test
    fun triggerAnimationIsDampedBoundedAndStopsRequestingFrames() {
        val key = TriggerMotion()
        assertTrue(key.step(1f, 1000L, true) in 0.1f..0.8f)
        assertTrue(key.moving)
        var previous = 0f
        for (time in 1016L..1208L step 16) {
            val position = key.step(1f, time, true)
            assertTrue(position in previous..1f)
            previous = position
        }
        assertEquals(1f, previous, 0f)
        assertFalse(key.moving)
        assertTrue(key.step(0f, 1800L, true) in 0.4f..0.95f)
        for (time in 1816L..2040L step 16) previous = key.step(0f, time, true)
        assertEquals(0f, previous, 0f)
        assertFalse(key.moving)
        assertEquals(1f, key.step(1f, 2056L, false), 0f)
        assertEquals(0f, key.step(0f, 2072L, false), 0f)
        assertFalse(key.moving)
    }

    @Test
    fun digitalTriggerDoesNotBounceAtThePressThreshold() {
        assertFalse(geometry.triggerPressed(0, false))
        assertTrue(geometry.triggerPressed(51, false))
        assertTrue(geometry.triggerPressed(40, true))
        assertFalse(geometry.triggerPressed(40, false))
        assertFalse(geometry.triggerPressed(0, true))
    }

    @Test
    fun preferencesRoundTripAndResetAllTuningWithoutRemovingOtherSettings() {
        val saved = mutableMapOf<String, Any>("unrelated" to 12)
        val editor = proxy<SharedPreferences.Editor> { instance, method, params ->
            when (method) {
                "putInt", "putBoolean" -> instance.also { saved[params[0] as String] = params[1] }
                "apply" -> null
                else -> error(method)
            }
        }
        val prefs = proxy<SharedPreferences> { _, method, params ->
            when (method) {
                "getInt", "getBoolean" -> saved[params[0] as String] ?: params[1]
                "edit" -> editor
                else -> error(method)
            }
        }
        assertEquals(InputTuning(), InputTuning.load(prefs))
        assertFalse(InputTuning.load(prefs).analogTriggers)
        saved["trigger.racing"] = true
        assertTrue(InputTuning.load(prefs).analogTriggers)
        assertTrue(InputTuning.load(prefs).slideButtons)
        val custom = InputTuning(9, 17, 85, 115, 180, 95, 170, 16, true, 44, slideButtons = false)
        custom.save(prefs)
        assertEquals(custom, InputTuning.load(prefs))
        InputTuning().save(prefs)
        assertEquals(InputTuning(), InputTuning.load(prefs))
        assertEquals(12, saved["unrelated"])
    }

    private inline fun <reified T> proxy(
        crossinline result: (Any, String, Array<out Any>) -> Any?
    ): T = Proxy.newProxyInstance(
        T::class.java.classLoader, arrayOf(T::class.java)
    ) { instance, method, params ->
        result(instance, method.name, params ?: emptyArray())
    } as T
}
