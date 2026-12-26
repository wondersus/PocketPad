package com.dathaze.pocketpad.ui

import android.Manifest
import android.content.pm.ActivityInfo
import android.os.Build
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.widget.TextView
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.rule.GrantPermissionRule
import com.dathaze.pocketpad.MainActivity
import com.dathaze.pocketpad.R
import com.dathaze.pocketpad.hid.GamepadState
import com.dathaze.pocketpad.hid.HidConstants
import kotlin.math.cos
import kotlin.math.sin
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.rules.TestRule
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ControllerTouchTest {
    @get:Rule
    val nearby: TestRule = if (Build.VERSION.SDK_INT >= 31) {
        GrantPermissionRule.grant(
            Manifest.permission.BLUETOOTH_CONNECT,
            Manifest.permission.BLUETOOTH_ADVERTISE,
            Manifest.permission.BLUETOOTH_SCAN
        )
    } else RuleChain.emptyRuleChain()

    /** Exercise an Android 13 stack which reports registration asynchronously. */
    @Test fun readyAfterBackgroundAndResume() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            fun ready() {
                val deadline = SystemClock.elapsedRealtime() + 12_000L
                var text = ""
                do {
                    var ready = false
                    scenario.onActivity { activity ->
                        text = activity.findViewById<TextView>(R.id.status).text.toString()
                        ready = text == activity.getString(R.string.status_registered)
                    }
                    if (ready) return
                    SystemClock.sleep(100)
                } while (SystemClock.elapsedRealtime() < deadline)
                fail("HID not ready on unpaired test phone: $text")
            }
            ready()
            scenario.moveToState(Lifecycle.State.CREATED)
            SystemClock.sleep(1800)
            scenario.moveToState(Lifecycle.State.RESUMED)
            ready()
        }
    }

    @Test fun landscapeMultitouch() = exercise(landscape = true)

    @Test fun portraitMultitouch() = exercise(landscape = false)

    private fun exercise(landscape: Boolean) {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            var original = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            scenario.onActivity { activity ->
                original = activity.requestedOrientation
                activity.requestedOrientation = if (landscape) ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
                    else ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            }
            try {
                val timeout = SystemClock.uptimeMillis() + 8_000L
                while (SystemClock.uptimeMillis() < timeout) {
                    var tested = false
                    scenario.onActivity { activity ->
                        val pad = activity.findViewById<ControllerView>(R.id.controller)
                        if (pad.isLaidOut && !pad.isLayoutRequested && pad.hasWindowFocus() &&
                            (pad.width > pad.height) == landscape
                        ) {
                            testPad(pad)
                            tested = true
                        }
                    }
                    if (tested) return
                    SystemClock.sleep(50)
                }
                fail("No focused controller in the requested orientation (landscape=$landscape)")
            } finally {
                scenario.onActivity { it.requestedOrientation = original }
            }
        }
    }

    private fun testPad(pad: ControllerView) {
        val oldListener = pad.listener
        val oldSkin = pad.skin
        val oldTuning = pad.tuning
        val oldHaptics = pad.haptics.level
        val oldSound = pad.onClickSound
        val clicks = mutableListOf<PadClick>()
        var sent = 0
        var settingsOpened = false
        // Observe the real view without transmitting synthetic button presses to a paired host.
        pad.listener = object : ControllerView.Listener {
            override fun onTouchStateChanged() { sent++ }
            override fun onOpenSettings() { settingsOpened = true }
            override fun onHomeLongPress() = Unit
        }
        try {
            pad.haptics.level = Haptics.Level.OFF
            pad.onClickSound = { clicks.add(it) }
            pad.skin = ControllerView.Skin.XBOX
            pad.tuning = InputTuning()
            val state = pad.touchState
            val input = Fingers(pad)
            val left = input.onControl("lstick", 11)
            val right = input.onControl("rstick", 2)
            val a = input.onControl("fbottom", 19)
            val lt = input.onControl("l2", 5)
            val rt = input.onControl("r2", 7)
            val pressedLeft = left.copy(x = left.x + left.radius)
            val pressedRight = right.copy(y = right.y - right.radius)
            input.down(left)
            input.down(a)
            input.down(right)
            input.down(lt)
            input.down(rt)
            assertTrue(state.isPressed(HidConstants.BTN_CROSS))
            assertEquals(255, state.lt)
            assertEquals(255, state.rt)
            val beforeMove = sent
            input.move(pressedLeft, a, pressedRight, lt, rt)
            assertEquals(beforeMove + 1, sent)
            assertEquals(255, state.lx)
            assertEquals(128, state.ly)
            assertEquals(128, state.rx)
            assertTrue(state.ry < 5)
            // Pointer indices change when an earlier finger is released.
            input.lift(a)
            input.move(rt, pressedRight, lt, pressedLeft)
            assertTrue(!state.isPressed(HidConstants.BTN_CROSS))
            assertEquals(255, state.lx)
            assertTrue(state.ry < 5)
            input.lift(left)
            assertEquals(128, state.lx)
            assertTrue(state.ry < 5)
            input.lift(rt)
            assertEquals(0, state.rt)
            assertEquals(255, state.lt)
            input.cancel()
            assertArrayEquals(GamepadState().toReport(), state.toReport())

            // Opposite circles, both on one screen. A frame must never play two ticks.
            fun Finger.rotate(degrees: Int): Finger {
                val angle = Math.toRadians(degrees.toDouble())
                return copy(x = x + radius * .65f * cos(angle).toFloat(),
                    y = y + radius * .65f * sin(angle).toFloat())
            }
            for (sticks in listOf(listOf(left), listOf(right), listOf(left, right))) {
                sticks.forEach { input.down(it) }
                clicks.clear()
                for (degrees in 0..365 step 5) {
                    val points = sticks.map { it.rotate(if (it == left) degrees else -degrees) }
                    input.move(*points.toTypedArray())
                }
                input.move(*sticks.toTypedArray())
                input.cancel()
                assertEquals(List(12) { PadClick.TICK }, clicks)
                assertArrayEquals(GamepadState().toReport(), state.toReport())
            }

            pad.tuning = InputTuning(racingTriggers = true)
            input.down(lt)
            input.down(rt)
            assertArrayEquals(GamepadState().toReport(), state.toReport())
            input.move(lt.copy(y = lt.y + lt.radius), rt.copy(y = rt.y + 3f * rt.radius))
            assertTrue(state.lt in 1..200)
            assertEquals(255, state.rt)
            assertTrue(state.isPressed(HidConstants.BTN_L2))
            assertTrue(state.isPressed(HidConstants.BTN_R2))
            input.lift(lt)
            assertEquals(0, state.lt)
            assertEquals(255, state.rt)
            input.lift(rt)
            assertArrayEquals(GamepadState().toReport(), state.toReport())

            input.down(a)
            input.move(a.copy(x = a.x - 2 * a.radius))
            assertEquals(0, state.buttons)
            input.move(a)
            assertTrue(state.isPressed(HidConstants.BTN_CROSS))
            input.down(input.onControl("gear", 3))
            input.cancel()
            assertTrue(!settingsOpened)
            assertArrayEquals(GamepadState().toReport(), state.toReport())
        } finally {
            pad.cancelTouches()
            pad.skin = oldSkin
            pad.tuning = oldTuning
            pad.haptics.level = oldHaptics
            pad.onClickSound = oldSound
            pad.listener = oldListener
        }
    }

    private data class Finger(val id: Int, val x: Float, val y: Float, val radius: Float)

    private class Fingers(private val pad: ControllerView) {
        private var downTime = 0L
        private val points = mutableListOf<Finger>()

        // Read only debug layout coordinates, so cutouts, saved positions and size edits work.
        // All hit testing, pointer routing and axis calculations run via dispatchTouchEvent.
        fun onControl(key: String, id: Int): Finger {
            val field = ControllerView::class.java.getDeclaredField("controlKeys")
            field.isAccessible = true
            val control = requireNotNull((field.get(pad) as Map<*, *>)[key])
            fun read(name: String) = control.javaClass.getMethod(name).apply {
                isAccessible = true
            }.invoke(control) as Float
            return Finger(id, read("getCx"), read("getCy"), read("getRadius"))
        }

        fun down(point: Finger) {
            if (points.isEmpty()) downTime = SystemClock.uptimeMillis()
            points.add(point)
            dispatch(if (points.size == 1) MotionEvent.ACTION_DOWN else MotionEvent.ACTION_POINTER_DOWN,
                points.lastIndex)
        }

        fun move(vararg updated: Finger) {
            points.clear()
            points.addAll(updated)
            dispatch(MotionEvent.ACTION_MOVE)
        }

        fun lift(point: Finger) {
            val index = points.indexOfFirst { it.id == point.id }
            require(index >= 0)
            dispatch(if (points.size == 1) MotionEvent.ACTION_UP else MotionEvent.ACTION_POINTER_UP, index)
            points.removeAt(index)
        }

        fun cancel() {
            dispatch(MotionEvent.ACTION_CANCEL)
            points.clear()
        }

        private fun dispatch(action: Int, index: Int = 0) {
            val event = MotionEvent.obtain(
                downTime, SystemClock.uptimeMillis(),
                action or (index shl MotionEvent.ACTION_POINTER_INDEX_SHIFT),
                points.size,
                Array(points.size) { i -> MotionEvent.PointerProperties().apply {
                    id = points[i].id
                    toolType = MotionEvent.TOOL_TYPE_FINGER
                } },
                Array(points.size) { i -> MotionEvent.PointerCoords().apply {
                    x = points[i].x
                    y = points[i].y
                    pressure = 1f
                    size = 1f
                } },
                0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_TOUCHSCREEN, 0
            )
            try {
                assertTrue(pad.dispatchTouchEvent(event))
            } finally {
                event.recycle()
            }
        }
    }
}
