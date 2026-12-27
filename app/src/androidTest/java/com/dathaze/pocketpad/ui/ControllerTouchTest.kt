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
import androidx.test.platform.app.InstrumentationRegistry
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

    @Test fun landscapeIndependentTriggers() = exercise(landscape = true, check = Check.TRIGGERS)

    @Test fun portraitIndependentTriggers() = exercise(landscape = false, check = Check.TRIGGERS)

    @Test fun fastTriggerEdgesAndThumbDrift() = exercise(landscape = true, check = Check.EDGES)

    @Test fun portraitTriggerEdgesAndThumbDrift() = exercise(landscape = false, check = Check.EDGES)

    @Test fun landscapeFaceButtonSlides() = exerciseSlides(910, 420)

    @Test fun portraitFaceButtonSlides() = exerciseSlides(420, 910)

    @Test fun landscapeBriefDirectionsAndFinalSlides() = exerciseSlides(910, 420, Check.BRIEF)

    @Test fun portraitBriefDirectionsAndFinalSlides() = exerciseSlides(420, 910, Check.BRIEF)

    private fun exerciseSlides(width: Int, height: Int, check: Check = Check.SLIDES) {
        val runner = InstrumentationRegistry.getInstrumentation()
        runner.runOnMainSync {
            val pad = ControllerView(runner.targetContext)
            val density = pad.resources.displayMetrics.density
            pad.layout(0, 0, (width * density).toInt(), (height * density).toInt())
            testPad(pad, check)
        }
    }

    private enum class Check { MULTITOUCH, TRIGGERS, EDGES, SLIDES, BRIEF }

    private fun exercise(landscape: Boolean, check: Check = Check.MULTITOUCH) {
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
                            testPad(pad, check)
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

    private fun testPad(pad: ControllerView, check: Check) {
        val oldListener = pad.listener
        val oldSkin = pad.skin
        val oldTuning = pad.tuning
        val oldHaptics = pad.haptics.level
        val oldSound = pad.onClickSound
        val clicks = mutableListOf<PadClick>()
        val reports = mutableListOf<Int>()
        val hats = mutableListOf<Int>()
        val levels = mutableListOf<Pair<Int, Int>>()
        var settingsOpened = false
        // Observe the real view without transmitting synthetic button presses to a paired host.
        pad.listener = object : ControllerView.Listener {
            override fun onTouchStateChanged() {
                reports.add(pad.touchState.buttons)
                if (check == Check.BRIEF) hats.add(pad.touchState.hat)
                if (check == Check.EDGES) levels.add(pad.touchState.lt to pad.touchState.rt)
            }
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
            when (check) {
                Check.TRIGGERS -> return testTriggers(pad, input) { reports.size }
                Check.EDGES -> return testTriggerEdges(pad, input, levels)
                Check.SLIDES -> return testSlides(pad, input, reports, clicks)
                Check.BRIEF -> return testBriefInputs(pad, input, reports, hats, clicks)
                Check.MULTITOUCH -> Unit
            }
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
            val beforeMove = reports.size
            input.move(pressedLeft, a, pressedRight, lt, rt)
            assertEquals(beforeMove + 1, reports.size)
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

            pad.tuning = InputTuning(analogTriggers = true)
            input.down(lt)
            input.down(rt)
            assertArrayEquals(GamepadState().toReport(), state.toReport())
            input.move(input.pull(lt, .5f), input.pull(rt, 1f))
            assertTrue(state.lt in 115..130)
            assertEquals(255, state.rt)
            assertTrue(state.isPressed(HidConstants.BTN_L2))
            assertTrue(state.isPressed(HidConstants.BTN_R2))
            input.lift(lt)
            assertEquals(0, state.lt)
            assertEquals(255, state.rt)
            input.lift(rt)
            assertArrayEquals(GamepadState().toReport(), state.toReport())

            input.down(a)
            input.move(input.faceGap(a.id))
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

    private fun testBriefInputs(
        pad: ControllerView, input: Fingers, reports: MutableList<Int>, hats: MutableList<Int>,
        clicks: MutableList<PadClick>
    ) {
        val dpad = input.onControl("dpad", 12)
        val a = input.onControl("fbottom", 19)
        val b = input.onControl("fright", a.id)
        val other = input.onControl("ftop", 4)
        val cross = 1 shl HidConstants.BTN_CROSS
        val circle = 1 shl HidConstants.BTN_CIRCLE
        val triangle = 1 shl HidConstants.BTN_TRIANGLE
        hats.clear()
        input.down(dpad)
        input.sweep(dpad.copy(x = dpad.x + .7f * dpad.radius), dpad)
        input.lift(dpad)
        assertEquals(listOf(2, HidConstants.HAT_NEUTRAL), hats)

        reports.clear()
        clicks.clear()
        input.down(a)
        input.liftAt(b)
        assertEquals(listOf(cross, circle, 0), reports)
        assertEquals(List(2) { PadClick.KEY }, clicks)

        input.down(other)
        reports.clear()
        input.down(a)
        input.liftAt(b)
        assertEquals(listOf(triangle or cross, triangle or circle, triangle), reports)
        input.lift(other)

        val owner = b.copy(id = other.id)
        input.down(owner)
        input.down(a)
        reports.clear()
        clicks.clear()
        input.liftAt(b)
        assertEquals(listOf(circle), reports)
        assertTrue(clicks.isEmpty())
        input.lift(owner)

        fun onlyA(lift: () -> Unit) {
            reports.clear()
            input.down(a)
            lift()
            assertEquals(listOf(cross, 0), reports)
        }
        onlyA { input.liftAt(a) }
        onlyA { input.liftAt(b.copy(x = b.x + b.radius * 1.08f)) }
        onlyA { input.cancelAt(b) }
        if (Build.VERSION.SDK_INT >= 33) onlyA { input.liftAt(b, MotionEvent.FLAG_CANCELED) }
        pad.tuning = pad.tuning.copy(slideButtons = false)
        onlyA { input.liftAt(b) }
        assertArrayEquals(GamepadState().toReport(), pad.touchState.toReport())
    }

    private fun testSlides(
        pad: ControllerView, input: Fingers, reports: MutableList<Int>, clicks: MutableList<PadClick>
    ) {
        val state = pad.touchState
        val a = input.onControl("fbottom", 19)
        val b = input.onControl("fright", a.id)
        val x = input.onControl("fleft", a.id)
        val y = input.onControl("ftop", a.id)
        val gap = input.faceGap(a.id)
        val blank = a.copy(x = pad.width * .96f, y = pad.height * .96f)
        val cross = 1 shl HidConstants.BTN_CROSS
        val circle = 1 shl HidConstants.BTN_CIRCLE
        val triangle = 1 shl HidConstants.BTN_TRIANGLE
        val square = 1 shl HidConstants.BTN_SQUARE
        fun neutral() = assertArrayEquals(GamepadState().toReport(), state.toReport())

        val tactile = InstrumentationRegistry.getArguments().getString("tactile").toBoolean()
        fun pauseForMotor() { if (tactile) SystemClock.sleep(65) }
        if (tactile) pad.haptics.level = Haptics.Level.LIGHT
        val dpad = input.onControl("dpad", a.id)
        val up = dpad.copy(y = dpad.y - .7f * dpad.radius)
        val right = dpad.copy(x = dpad.x + .7f * dpad.radius)
        input.down(up)
        pauseForMotor()
        input.move(right)
        pauseForMotor()
        input.move(right)
        input.lift(right)
        assertEquals(listOf(PadClick.KEY, PadClick.TICK), clicks)
        neutral()

        // A single moving finger never emits an intermediate release or two held buttons.
        reports.clear()
        clicks.clear()
        input.down(a)
        pauseForMotor()
        input.move(b)
        pauseForMotor()
        input.move(y)
        pauseForMotor()
        input.move(x)
        pauseForMotor()
        assertEquals(listOf(cross, circle, triangle, square), reports)
        repeat(3) { input.move(x) }
        input.move(gap)
        neutral()
        input.lift(gap)
        assertEquals(List(4) { PadClick.KEY }, clicks)
        pad.haptics.level = Haptics.Level.OFF

        for (start in listOf(gap, blank)) {
            clicks.clear()
            input.down(start)
            neutral()
            input.move(a)
            assertEquals(cross, state.buttons)
            input.move(a)
            input.cancel()
            neutral()
            assertEquals(listOf(PadClick.KEY), clicks)
        }

        reports.clear()
        input.down(gap)
        input.sweep(a, gap)
        input.lift(gap)
        assertEquals(listOf(cross, 0), reports)

        // The second finger enters the first finger's button, then lifts before its owner.
        val owner = b.copy(id = 3)
        input.down(owner)
        input.down(a)
        assertEquals(cross or circle, state.buttons)
        clicks.clear()
        input.move(b.copy(x = b.x + b.radius * .25f), owner)
        assertEquals(circle, state.buttons)
        input.lift(b)
        assertEquals(circle, state.buttons)
        assertTrue(clicks.isEmpty())
        input.move(x.copy(id = owner.id))
        assertEquals(square, state.buttons)
        input.cancel()
        neutral()

        input.down(owner)
        input.down(a)
        clicks.clear()
        input.move(b, owner)
        input.lift(owner)
        assertEquals(circle, state.buttons)
        assertTrue(clicks.isEmpty())
        input.lift(b)
        neutral()

        pad.tuning = pad.tuning.copy(slideButtons = false)
        input.down(a)
        input.move(b)
        neutral()
        input.move(a)
        assertEquals(cross, state.buttons)
        input.move(b)
        input.down(a.copy(id = owner.id))
        assertEquals(cross, state.buttons)
        input.lift(a)
        assertEquals(cross, state.buttons)
        input.lift(a.copy(id = owner.id))
        neutral()
        input.down(gap)
        input.move(b)
        neutral()
        input.lift(b)
        pad.tuning = pad.tuning.copy(slideButtons = true)

        // Dragging a stick or trigger across the diamond must keep its original assignment.
        val stick = input.onControl("lstick", 11)
        val trigger = input.onControl("r2", 7)
        input.down(stick)
        input.down(trigger)
        clicks.clear()
        input.move(a.copy(id = trigger.id), x.copy(id = stick.id))
        assertTrue(state.lx > 128)
        assertEquals(255, state.rt)
        assertEquals(1 shl HidConstants.BTN_R2, state.buttons)
        assertTrue(PadClick.KEY !in clicks)
        input.cancel()
        neutral()
    }

    private fun testTriggerEdges(
        pad: ControllerView, input: Fingers, levels: MutableList<Pair<Int, Int>>
    ) {
        val state = pad.touchState
        val lt = input.onControl("l2", 18)
        val rt = input.onControl("r2", 1)
        fun Finger.pull(fraction: Float) = input.pull(this, fraction)
        fun neutral() = assertArrayEquals(GamepadState().toReport(), state.toReport())
        pad.tuning = InputTuning(analogTriggers = true)
        input.down(lt)
        levels.clear()
        input.sweep(lt.pull(1f), lt)
        input.lift(lt)
        assertEquals(listOf(255 to 0, 0 to 0), levels)
        neutral()

        input.down(rt)
        levels.clear()
        input.liftAt(rt.pull(1f))
        assertEquals(listOf(0 to 255, 0 to 0), levels)
        neutral()

        input.down(lt)
        input.down(rt)
        input.move(rt.pull(.5f), lt.pull(1.5f))
        val half = state.rt
        assertTrue(half in 115..130)
        assertEquals(255, state.lt)
        input.move(lt.pull(1.4f), rt.pull(.5f))
        assertTrue(state.lt in 220..250)
        assertEquals(half, state.rt)
        levels.clear()
        repeat(10) {
            val drift = if (it % 2 == 0) .001f else -.001f
            input.move(lt.pull(1.4f + drift), rt.pull(.5f - drift))
        }
        assertTrue(levels.isEmpty())
        input.liftAt(lt.pull(1.5f))
        assertEquals(listOf(255 to half, 0 to half), levels)
        input.cancel()
        neutral()

        pad.skin = ControllerView.Skin.TOUCH
        val fire = input.onControl("tfire", 4)
        val aim = input.onControl("taim", 7)
        input.down(fire)
        input.down(aim)
        input.move(aim.copy(y = 0f), fire.copy(y = 0f))
        assertEquals(255, state.lt)
        assertEquals(255, state.rt)
        input.lift(aim)
        assertEquals(0, state.lt)
        assertEquals(255, state.rt)
        input.cancel()
        neutral()
    }

    private fun testTriggers(pad: ControllerView, input: Fingers, reports: () -> Int) {
        val state = pad.touchState
        val lt = input.onControl("l2", 17)
        val rt = input.onControl("r2", 3)
        fun Finger.pull(fraction: Float) = input.pull(this, fraction)
        val rest = 0..0
        val half = 115..130
        val full = 255..255
        fun expect(left: IntRange, right: IntRange) {
            assertTrue("LT expected $left, got ${state.lt}", state.lt in left)
            assertTrue("RT expected $right, got ${state.rt}", state.rt in right)
            assertEquals("LT button", left != rest, state.isPressed(HidConstants.BTN_L2))
            assertEquals("RT button", right != rest, state.isPressed(HidConstants.BTN_R2))
            if (left == rest && right == rest) {
                assertArrayEquals(GamepadState().toReport(), state.toReport())
            }
        }

        // The default is still instant full travel without a drag.
        input.down(lt)
        expect(full, rest)
        input.down(rt)
        expect(full, full)
        input.lift(lt)
        expect(rest, full)
        input.lift(rt)
        expect(rest, rest)

        pad.tuning = InputTuning(analogTriggers = true)
        input.down(lt)
        input.down(rt)
        expect(rest, rest)
        // Reordering pointer indices must not swap sides. Small motion stays in the dead zone.
        input.move(rt.pull(.02f), lt.pull(.5f))
        expect(half, rest)
        input.move(lt.pull(.5f), rt.pull(1f))
        expect(half, full)
        val before = reports()
        input.move(rt.pull(.5f), lt.pull(1f))
        assertEquals("single report for two moving fingers", before + 1, reports())
        expect(full, half)
        val rightHeld = state.rt
        input.move(rt.pull(.5f), lt.pull(.33f))
        expect(60..73, half)
        assertEquals(rightHeld, state.rt)
        input.move(rt.pull(.5f), lt)
        expect(rest, half)
        input.move(rt.pull(.5f), lt.pull(1f))
        input.lift(lt)
        expect(rest, half)
        assertEquals(rightHeld, state.rt)
        input.move(rt.pull(1f))
        expect(rest, full)
        input.lift(rt)
        expect(rest, rest)

        // Release in the other order, re-grip RT, then lose the whole gesture.
        input.down(rt)
        input.down(lt)
        input.move(lt.pull(1f), rt.pull(.5f))
        expect(full, half)
        input.lift(rt)
        expect(full, rest)
        input.down(rt)
        input.move(rt.pull(1f), lt.pull(1f))
        expect(full, full)
        input.cancel()
        expect(rest, rest)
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

        fun faceGap(id: Int): Finger {
            val top = onControl("ftop", id)
            val bottom = onControl("fbottom", id)
            return top.copy(x = (top.x + bottom.x) / 2f, y = (top.y + bottom.y) / 2f)
        }

        fun pull(point: Finger, fraction: Float): Finger {
            // Use the actual button size and available space, including user-edited positions.
            val density = pad.resources.displayMetrics.density
            val room = pad.height - point.y
            val travel = minOf((3.8f * point.radius).coerceIn(88f * density, 128f * density),
                room - minOf(8f * density, room * .15f))
            return point.copy(y = point.y + fraction * travel)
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

        fun liftAt(point: Finger, flags: Int = 0) {
            points[points.indexOfFirst { it.id == point.id }] = point
            lift(point, flags)
        }

        fun lift(point: Finger, flags: Int = 0) {
            val index = points.indexOfFirst { it.id == point.id }
            require(index >= 0)
            dispatch(if (points.size == 1) MotionEvent.ACTION_UP else MotionEvent.ACTION_POINTER_UP, index, flags = flags)
            points.removeAt(index)
        }

        fun cancelAt(point: Finger) {
            points[points.indexOfFirst { it.id == point.id }] = point
            cancel()
        }

        fun cancel() {
            dispatch(MotionEvent.ACTION_CANCEL)
            points.clear()
        }

        fun sweep(via: Finger, end: Finger) {
            points[0] = via
            dispatch(MotionEvent.ACTION_MOVE, end = end)
            points[0] = end
        }

        private fun dispatch(action: Int, index: Int = 0, end: Finger? = null, flags: Int = 0) {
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
                0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_TOUCHSCREEN, flags
            )
            try {
                if (end != null) event.addBatch(event.eventTime + 2, end.x, end.y, 1f, 1f, 0)
                assertTrue(pad.dispatchTouchEvent(event))
            } finally {
                event.recycle()
            }
        }
    }
}
