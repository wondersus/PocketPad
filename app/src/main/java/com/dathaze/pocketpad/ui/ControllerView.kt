package com.dathaze.pocketpad.ui

import android.annotation.SuppressLint
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import kotlin.math.max
import android.os.SystemClock
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import androidx.core.content.edit
import androidx.core.graphics.toColorInt
import androidx.core.graphics.withTranslation
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import kotlin.math.abs
import com.dathaze.pocketpad.R
import com.dathaze.pocketpad.hid.GamepadState
import com.dathaze.pocketpad.hid.HidConstants
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Full-screen touch gamepad with switchable skins:
 *
 *  - [Skin.XBOX]    — offset sticks, grouped shoulders and four colour-coded face buttons.
 *  - [Skin.PS]      — full PS4/PS5-style pad: d-pad, △○✕□, dual sticks,
 *                     L1/L2/R1/R2, L3/R3, SHARE/OPTIONS and a central PS
 *                     home button (press-and-hold works like the real thing).
 *  - [Skin.SNES]    — Super Nintendo: d-pad, X/A/B/Y in SNES colors, L/R,
 *                     SELECT/START, home.
 *  - [Skin.NES]     — NES: d-pad, B/A, SELECT/START, home.
 *  - [Skin.GAMEBOY] — Game Boy: d-pad, B/A (diagonal), SELECT/START, home.
 *
 * Every skin drives the same HID gamepad report, positionally mapped, so a
 * host (TV, tablet, emulator) sees one consistent controller no matter the
 * skin: bottom face = button 1 (Cross/B), right face = button 2 (Circle/A),
 * left face = button 3 (Square/Y), top face = button 4 (Triangle/X).
 *
 * The view draws and hit-tests every control itself so multitouch works
 * naturally. Layout adapts to portrait/landscape in [onSizeChanged].
 */
class ControllerView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    enum class Skin { PS, XBOX, SNES, NES, GAMEBOY, TOUCH }

    /** Connection state shown by the halo around the PS/home button. */
    enum class LinkState { IDLE, DISCOVERABLE, CONNECTED }

    interface Listener {
        /** Touch state changed — read [touchState] and send a report. */
        fun onTouchStateChanged()
        fun onOpenSettings()
        /** PS/home button held for ~0.7 s while not connected. */
        fun onHomeLongPress()
    }

    var listener: Listener? = null
    internal var onClickSound: ((PadClick) -> Unit)? = null

    /** Live state produced by the touch controls. */
    val touchState = GamepadState()

    /** Haptic feedback engine; intensity is user-configurable. */
    val haptics = Haptics(context)

    /** Drives the halo around the PS/home button. */
    var linkState: LinkState = LinkState.IDLE
        set(value) {
            if (field == value) return
            field = value
            invalidate()
        }

    var tuning = InputTuning()
        set(value) {
            if (field == value) return
            cancelTouches()
            field = value
            invalidate()
        }

    var skin: Skin = Skin.XBOX
        set(value) {
            if (field == value) return
            field = value
            releaseAllPointers()
            applySkin()
            if (width > 0 && height > 0) layoutControls(width.toFloat(), height.toFloat())
            invalidate()
        }

    var palette = PadTheme.current(context)
        set(value) {
            field = value
            controls.colors = value
            invalidate()
        }

    var backdrop = PadTheme.backdrop(context)
        set(value) {
            field = value
            invalidate()
        }

    var photoDim = 45
        set(value) {
            field = value.coerceIn(0, 85)
            invalidate()
        }

    private val controls = PadControls(context, palette)
    private var frameTime = 0L

    // ---------------------------------------------------------------- controls

    private val contacts = TouchContacts()

    private abstract inner class Control : TouchContacts.Target {
        var cx = 0f
        var cy = 0f

        /** The size this control's layout gave it, before the user's own sizing. */
        var baseRadius = 0f

        /**
         * The user's size for this control, from the slider in the layout editor.
         *
         * Separate from [baseRadius] so the two survive each other: the layout is recomputed
         * from scratch on every rotation and skin change, and folding the user's choice into
         * the radius would mean either losing it or compounding it each time.
         */
        var sizeScale = ControlScale.DEFAULT
            set(value) {
                field = ControlScale.clamp(value)
            }

        /** What everything else uses: the layout's size, scaled by the user's choice. */
        val radius: Float get() = baseRadius * sizeScale

        override var pointerId = -1
            set(value) {
                if (value != field) {
                    if ((field < 0) != (value < 0)) animatePress(value >= 0)
                    field = value
                }
            }
        override val pressed: Boolean get() = pointerId != -1

        private var pressedAt = 0L
        private var releasedAt = 0L
        protected fun animatePress(active: Boolean) {
            if (isEditingLayout || !ValueAnimator.areAnimatorsEnabled()) {
                pressedAt = 0L
                releasedAt = 0L
            } else if (active) {
                pressedAt = SystemClock.uptimeMillis()
                releasedAt = 0L
            } else {
                releasedAt = SystemClock.uptimeMillis()
                pressedAt = 0L
            }
        }

        /** A quick press remains visible after the frame even if down and up arrived together. */
        protected fun pressure(): Float {
            if (isEditingLayout) return 0f
            if (pressed) {
                val t = (frameTime - pressedAt) / 65f
                if (pressedAt == 0L || t >= 1f) return 1f
                postInvalidateOnAnimation()
                return 1f - 0.46f * (1f - t) * (1f - t)
            }
            if (releasedAt == 0L) return 0f
            val t = (frameTime - releasedAt) / 180f
            if (t >= 1f) {
                releasedAt = 0L
                return 0f
            }
            postInvalidateOnAnimation()
            return (1f - t) * (1f - t) * (1f - 2.3f * t)
        }

        /** What the layout editor calls this control when it is selected. */
        open val editName: String get() = context.getString(R.string.edit_name_control)

        /**
         * Whether this control only takes touches no other control wanted.
         *
         * Only the touch style's camera surface sets this. It covers the whole screen, so
         * scoring it against the buttons by distance would let it win near the middle of the
         * display; instead it is held back and offered the touch only if nothing else claimed
         * it. That is what keeps a finger dragging the camera from stealing the fire button.
         */
        open val claimsLeftovers: Boolean get() = false

        open fun contains(x: Float, y: Float): Boolean =
            hypot((x - cx).toDouble(), (y - cy).toDouble()) <= radius * 1.15

        override fun onDown(x: Float, y: Float) {}
        override fun onMove(x: Float, y: Float) {}
        override fun onUp() {}
        abstract fun draw(canvas: Canvas)

    }

    /**
     * Round momentary button bound to one HID button bit. Held as long as the
     * finger stays down — so a long press on PS/home behaves exactly like
     * holding the button on a physical controller.
     */
    private inner class PadButton(
        var label: String,
        val buttonIndex: Int,
        var labelColor: Int? = null,
        var labelScale: Float = 1f,
        val isHome: Boolean = false
    ) : Control() {
        override val editName: String get() = label
        override val slides get() = this === faceTop || this === faceBottom ||
            this === faceRight || this === faceLeft

        private val longPressRunnable = Runnable {
            if (linkState != LinkState.CONNECTED) {
                listener?.onHomeLongPress()
            }
        }

        private var homeDownAt = 0L

        private val isTrigger = buttonIndex == HidConstants.BTN_L2 || buttonIndex == HidConstants.BTN_R2
        private val triggerLimit = if (isTrigger) TravelLimit() else null
        private val stroke = if (isTrigger) TriggerStroke() else null
        private val triggerMotion = if (isTrigger) TriggerMotion() else null
        private val pullMode: Boolean
            get() = tuning.analogTriggers && skin != Skin.TOUCH

        private var inBounds = true
        override val pressed: Boolean get() = super.pressed && (inBounds || isEditingLayout)

        override fun onDown(x: Float, y: Float) {
            inBounds = true
            val changed = if (stroke != null) {
                val room = if (pullMode) height - safeBottom - y else y - safeTop
                setTrigger(stroke.start(y, radius, resources.displayMetrics.density, room, pullMode))
            } else {
                touchState.setButton(buttonIndex, true)
                true
            }
            // Deliver the input before playing either local effect.
            if (changed) notifyChanged()
            triggerLimit?.reset()
            if (slides) padFeedback(Cue.PAD_KEY)
            else pressFeedback(isShoulder && triggerLimit?.trigger(triggerLevel) == true)
            if (isHome && linkState != LinkState.CONNECTED) {
                homeDownAt = SystemClock.uptimeMillis()
                postDelayed(longPressRunnable, 700)
            }
        }

        fun sampleTrigger(event: MotionEvent, sample: Int) {
            if (pointerId < 0 || stroke == null) return
            val index = event.findPointerIndex(pointerId)
            if (index < 0) return
            if (sample < 0) return moveTrigger(event.getY(index))
            val y = event.getHistoricalY(index, sample)
            val next = if (sample + 1 == event.historySize) event.getY(index)
                else event.getHistoricalY(index, sample + 1)
            if (stroke.turningPoint(y, next)) moveTrigger(y)
        }

        private fun moveTrigger(y: Float) {
            if (stroke == null || skin == Skin.TOUCH) return
            val value = stroke.move(y, tuning.triggerSensitivity, tuning.triggerDeadZone)
            val wasPressed = touchState.isPressed(buttonIndex)
            if (!setTrigger(value)) return
            notifyChanged()
            if (triggerLimit?.trigger(value) == true) queueCue(Cue.STOP)
            else if (wasPressed != touchState.isPressed(buttonIndex)) queueCue(Cue.TICK, audible = false)
        }

        override fun onMove(x: Float, y: Float) {
            if (isTrigger) return moveTrigger(y)
            // Captured buttons tolerate a little thumb drift.
            val inside = if (inBounds) hypot(x - cx, y - cy) <= radius * 1.45f else contains(x, y)
            if (inside == inBounds) return
            inBounds = inside
            animatePress(inside)
            if (isHome && !inside) {
                homeDownAt = 0L
                removeCallbacks(longPressRunnable)
            }
            touchState.setButton(buttonIndex, inside)
            notifyChanged()
            if (inside) queueCue(if (slides) Cue.PAD_KEY else Cue.PRESS)
        }

        override fun onUp() {
            if (slides && !inBounds) return
            if (isHome) {
                homeDownAt = 0L
                removeCallbacks(longPressRunnable)
            }
            if (isTrigger) {
                if (!setTrigger(0)) return
            } else touchState.setButton(buttonIndex, false)
            notifyChanged()
        }

        /**
         * L2/R2 are triggers, so they drive the analog axis as well as the button bit — games
         * that read a throttle need the axis. Returns whether anything actually changed.
         */
        private val triggerLevel: Int
            get() = if (buttonIndex == HidConstants.BTN_L2) touchState.lt else touchState.rt

        private fun setTrigger(value: Int): Boolean {
            if (!isTrigger || triggerLevel == value) return false
            touchState.setButton(
                buttonIndex, ControlGeometry.triggerPressed(value, touchState.isPressed(buttonIndex))
            )
            if (buttonIndex == HidConstants.BTN_L2) touchState.lt = value else touchState.rt = value
            return true
        }

        var pill = false

        val isShoulder get() = this === btnL1 || this === btnR1 || this === btnL2 || this === btnR2

        val isCaption get() = skin != Skin.XBOX && (this === btnShare || this === btnOptions)

        override fun contains(x: Float, y: Float): Boolean {
            if (super.contains(x, y)) return true
            if (isCaption) return PadBounds.labelContains(x - cx, y - cy, radius)
            if (!isShoulder) return false
            if (pill) return ControlGeometry.pillContains(x - cx, y - cy, radius)
            return abs(x - cx) <= radius * ControlGeometry.PILL_HALF_WIDTH &&
                abs(y - cy) <= radius * ControlGeometry.PILL_HALF_HEIGHT
        }

        override fun draw(canvas: Canvas) {
            val force = pressure()
            when {
                isHome -> {
                    val pending = homeDownAt != 0L && linkState == LinkState.IDLE
                    val hold = if (pending) ((frameTime - homeDownAt) / 700f).coerceIn(0f, 1f) else 0f
                    controls.home(canvas, cx, cy, radius, force, linkState, hold)
                    if ((pending && hold < 1f) || linkState == LinkState.DISCOVERABLE) {
                        postInvalidateOnAnimation()
                    }
                }
                isShoulder -> {
                    val leftCap = this === btnL2 || this === btnR1 ||
                        (skin == Skin.SNES && this === btnL1)
                    val level = if (isTrigger) triggerLevel / 255f else 0f
                    val pull = isTrigger && pullMode && !isEditingLayout
                    val motion = triggerMotion
                    val travel = if (motion != null) {
                        val depth = motion.step(level, frameTime, pull && ValueAnimator.areAnimatorsEnabled())
                        if (motion.moving) postInvalidateOnAnimation()
                        if (pull) min(radius * 0.32f, dp(11f)) * depth else 0f
                    } else 0f
                    controls.shoulder(canvas, cx, cy, radius, force, label, leftCap,
                        isTrigger, pill || skin == Skin.SNES, level, travel)
                }
                isCaption -> controls.caption(canvas, cx, cy, radius, force, label)
                skin == Skin.XBOX && (this === btnShare || this === btnOptions) ->
                    controls.utility(canvas, cx, cy, radius, force, this === btnOptions)
                else -> {
                    val face = slides
                    val color = when {
                        face -> palette.buttonTint(labelColor)
                        this === touchFire -> palette.buttonTint(palette.tertiary)
                        this === touchAim -> palette.buttonTint(palette.secondary)
                        else -> null
                    }
                    val size = when {
                        face -> 0.99f
                        this === btnL3 || this === btnR3 -> 0.74f
                        else -> max(0.46f, labelScale)
                    }
                    val onTint = when {
                        color == null -> null
                        this === touchFire -> palette.onTertiary
                        this === touchAim -> palette.onSecondary
                        else -> null
                    }
                    controls.key(canvas, cx, cy, radius, force, label, size, color, face && skin == Skin.PS, onTint)
                    if (isTrigger && pressed) {
                        val ink = if (force > 0.4f) palette.onPrimary else onTint ?: palette.text
                        controls.meter(canvas, radius, triggerLevel / 255f, ink, cy + radius * 0.50f, cx)
                    }
                }
            }
        }
    }

    /**
     * Movement stick for the touch style, centred wherever the thumb lands.
     *
     * Kept separate from [Stick] rather than adding a mode to it, so there is no way for this
     * to alter how the Xbox or PlayStation sticks behave.
     */
    private inner class FloatingMoveStick : Control() {
        override val editName: String get() = context.getString(R.string.edit_name_move_stick)

        private var originX = 0f
        private var originY = 0f
        private var knobX = 0f
        private var knobY = 0f
        private var active = false
        private val origin = TouchModeGeometry.FloatingStick.Origin()
        private val reading = ControlGeometry.StickReading()
        private val limit = TravelLimit()
        private val rotation = StickClicks()

        override fun onDown(x: Float, y: Float) {
            originX = x
            originY = y
            active = true
            limit.reset()
            rotation.reset()
            knobX = 0f
            knobY = 0f
            pressFeedback()
            invalidate()
        }

        override fun onMove(x: Float, y: Float) {
            val travel = radius * ControlGeometry.STICK_TRAVEL
            TouchModeGeometry.FloatingStick.follow(originX, originY, x, y, travel, origin)
            originX = origin.x
            originY = origin.y
            ControlGeometry.stickReading(x - originX, y - originY, radius, tuning.left, reading)
            knobX = reading.knobX
            knobY = reading.knobY
            if (rotation.move(knobX, knobY, radius * ControlGeometry.STICK_TRAVEL)) queueTickSound()
            if (limit.stick(knobX, knobY, radius)) queueCue(Cue.STOP)
            if (touchState.lx != reading.x || touchState.ly != reading.y) {
                touchState.lx = reading.x
                touchState.ly = reading.y
                notifyChanged()
            }
        }

        override fun onUp() {
            active = false
            reading.resetAxes()
            knobX = 0f
            knobY = 0f
            if (touchState.lx != 128 || touchState.ly != 128) {
                touchState.lx = 128
                touchState.ly = 128
                notifyChanged()
            }
            invalidate()
        }

        override fun draw(canvas: Canvas) {
            controls.stick(canvas, if (active) originX else cx, if (active) originY else cy,
                radius, knobX, knobY, pressure(), true)
        }
    }

    /**
     * The look area: everything not covered by a button turns the camera.
     *
     * Reports the right stick from how fast the finger is moving. That is an approximation and
     * not the same thing as the phone's own camera control — see [TouchModeGeometry.CameraDrag]
     * for exactly why it cannot be.
     */
    private inner class CameraSurface : Control() {
        private var lastX = 0f
        private var lastY = 0f
        private var downX = 0f
        private var downY = 0f
        private var homeDownAt = 0L
        private var moved = false

        /** Only ever takes a touch no button wanted. */
        override val claimsLeftovers: Boolean get() = true

        /** The whole view, so it catches anything left over wherever it lands. */
        override fun contains(x: Float, y: Float): Boolean = true

        private val recentre = Runnable { settle() }

        override fun onDown(x: Float, y: Float) {
            lastX = x; lastY = y
            downX = x; downY = y
            moved = false
        }

        override fun onMove(x: Float, y: Float) {
            val dx = x - lastX
            val dy = y - lastY
            lastX = x; lastY = y
            if (!moved && TouchModeGeometry.CameraDrag.isDrag(x - downX, y - downY, tapSlop)) {
                moved = true
            }
            val rx = TouchModeGeometry.CameraDrag.axisFor(dx, cameraSensitivity)
            val ry = TouchModeGeometry.CameraDrag.axisFor(dy, cameraSensitivity)
            if (touchState.rx != rx || touchState.ry != ry) {
                touchState.rx = rx
                touchState.ry = ry
                notifyChanged()
            }
            // A finger held still sends no events, which would otherwise read as "keep
            // turning at the last speed" indefinitely.
            removeCallbacks(recentre)
            postDelayed(recentre, TouchModeGeometry.CameraDrag.IDLE_RECENTRE_MS)
        }

        override fun onUp() {
            removeCallbacks(recentre)
            settle()
        }

        private fun settle() {
            if (touchState.rx == 128 && touchState.ry == 128) return
            touchState.rx = 128
            touchState.ry = 128
            notifyChanged()
        }

        override fun draw(canvas: Canvas) = Unit
    }

    /** A button that holds one d-pad direction, for quick-slot selection in the touch style. */
    private inner class HatButton(var label: String, private val direction: Int) : Control() {
        override val editName: String get() = label

        override fun onDown(x: Float, y: Float) {
            touchState.hat = direction
            notifyChanged()
            pressFeedback()
        }

        override fun onUp() {
            if (touchState.hat == direction) {
                touchState.hat = HidConstants.HAT_NEUTRAL
                notifyChanged()
            }
        }

        override fun draw(canvas: Canvas) {
            controls.key(canvas, cx, cy, radius, pressure(), label, 0.92f, null, false)
        }
    }

    /** Eight-way d-pad driving the HID hat switch. */
    private inner class Dpad : Control() {
        override val editName: String get() = context.getString(R.string.edit_name_dpad)

        override fun onDown(x: Float, y: Float) {
            update(x, y, first = true)
        }

        override fun onMove(x: Float, y: Float) = update(x, y, first = false)

        override fun onUp() {
            if (touchState.hat == HidConstants.HAT_NEUTRAL) return
            touchState.hat = HidConstants.HAT_NEUTRAL
            notifyChanged()
        }

        private fun update(x: Float, y: Float, first: Boolean) {
            // Angle 0 = up, clockwise, snapped to the nearest of 8 directions. The arithmetic
            // lives in ControlGeometry so it can be tested without a View.
            val newHat = ControlGeometry.hatFor(x - cx, y - cy, radius, touchState.hat)
            if (newHat != touchState.hat) {
                touchState.hat = newHat
                notifyChanged()
                if (newHat != HidConstants.HAT_NEUTRAL) {
                    padFeedback(if (first) Cue.PAD_KEY else Cue.DIRECTION)
                }
            }
        }

        override fun draw(canvas: Canvas) = controls.dpad(canvas, cx, cy, radius, touchState.hat)
    }

    /** Analog stick driving one axis pair. */
    private inner class Stick(val isLeft: Boolean) : Control() {
        private val reading = ControlGeometry.StickReading()
        private val limit = TravelLimit()
        private val rotation = StickClicks()
        override val editName: String
            get() = context.getString(
                if (isLeft) R.string.edit_name_left_stick else R.string.edit_name_right_stick
            )

        private var knobX = 0f
        private var knobY = 0f

        override fun onDown(x: Float, y: Float) {
            limit.reset()
            rotation.reset()
            update(x, y)
            rotation.move(knobX, knobY, radius * ControlGeometry.STICK_TRAVEL)
            pressFeedback(limit.stick(knobX, knobY, radius))
        }

        override fun onMove(x: Float, y: Float) {
            update(x, y)
            if (rotation.move(knobX, knobY, radius * ControlGeometry.STICK_TRAVEL)) queueTickSound()
            if (limit.stick(knobX, knobY, radius)) queueCue(Cue.STOP)
        }

        override fun onUp() {
            reading.resetAxes()
            knobX = 0f
            knobY = 0f
            setAxes(128, 128)
        }

        private fun update(x: Float, y: Float) {
            // Travel, clamping and the dead zone all live in ControlGeometry so they can be
            // tested. The knob position is kept separate from the axis values, so resting
            // inside the dead zone still moves the drawn thumb instead of looking stuck.
            val profile = if (isLeft) tuning.left else tuning.right
            ControlGeometry.stickReading(x - cx, y - cy, radius, profile, reading)
            knobX = reading.knobX
            knobY = reading.knobY
            setAxes(reading.x, reading.y)
        }

        private fun setAxes(ax: Int, ay: Int) {
            if (isLeft) {
                if (touchState.lx != ax || touchState.ly != ay) {
                    touchState.lx = ax
                    touchState.ly = ay
                    notifyChanged()
                }
            } else {
                if (touchState.rx != ax || touchState.ry != ay) {
                    touchState.rx = ax
                    touchState.ry = ay
                    notifyChanged()
                }
            }
        }

        override fun draw(canvas: Canvas) =
            controls.stick(canvas, cx, cy, radius, knobX, knobY, pressure(), isLeft)
    }

    /** Settings gear — opens the connection/skin menu instead of sending input. */
    private inner class GearButton : Control() {
        private var armed = false
        override val editName: String get() = context.getString(R.string.edit_name_settings)

        override fun onDown(x: Float, y: Float) {
            armed = true
        }

        override fun onMove(x: Float, y: Float) {
            if (!contains(x, y)) armed = false
        }

        override fun onCancel() { armed = false }

        override fun onUp() {
            if (armed) listener?.onOpenSettings()
            armed = false
        }

        override fun draw(canvas: Canvas) {
            controls.gear(canvas, cx, cy, radius, pressure())
        }
    }

    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = dp(1.3f)
    }

    private val accentColor get() = palette.primary
    private val selectionColor get() = palette.tertiary

    // PS face colors
    private val psTriangleColor = "#77E4A2".toColorInt()
    private val psCircleColor = "#FF938A".toColorInt()
    private val psCrossColor = "#8CC9FF".toColorInt()
    private val psSquareColor = "#FF9FCE".toColorInt()

    // SNES (Super Famicom) face colors: X blue, A red, B yellow, Y green
    private val snesXColor = "#86B7FF".toColorInt()
    private val snesAColor = "#FF857E".toColorInt()
    private val snesBColor = "#FFD86B".toColorInt()
    private val snesYColor = "#89E5A8".toColorInt()

    // Xbox face colours (A green, B red, X blue, Y amber)
    private val xbA = "#A2E889".toColorInt()
    private val xbB = "#FF9289".toColorInt()
    private val xbX = "#90C3FF".toColorInt()
    private val xbY = "#FFDB72".toColorInt()
    private val nesColor = "#FF777E".toColorInt()
    private val gbColor = "#ED9CCD".toColorInt()

    // ---------------------------------------------------------------- layout

    // Positional face buttons: bottom/right/left/top — HID mapping is fixed,
    // labels and colors change with the skin.
    private val dpad = Dpad()
    private val leftStick = Stick(isLeft = true)
    private val rightStick = Stick(isLeft = false)
    private val faceBottom = PadButton("✕", HidConstants.BTN_CROSS, psCrossColor)
    private val faceRight = PadButton("○", HidConstants.BTN_CIRCLE, psCircleColor)
    private val faceLeft = PadButton("□", HidConstants.BTN_SQUARE, psSquareColor)
    private val faceTop = PadButton("△", HidConstants.BTN_TRIANGLE, psTriangleColor)
    private val btnL1 = PadButton("L1", HidConstants.BTN_L1)
    private val btnL2 = PadButton("L2", HidConstants.BTN_L2)
    private val btnR1 = PadButton("R1", HidConstants.BTN_R1)
    private val btnR2 = PadButton("R2", HidConstants.BTN_R2)
    private val btnL3 = PadButton("L3", HidConstants.BTN_L3, labelScale = 0.9f)
    private val btnR3 = PadButton("R3", HidConstants.BTN_R3, labelScale = 0.9f)
    private val btnShare = PadButton("SHARE", HidConstants.BTN_SHARE, labelScale = 0.38f)
    private val btnOptions = PadButton("OPTIONS", HidConstants.BTN_OPTIONS, labelScale = 0.3f)
    private val btnHome =
        PadButton("PS", HidConstants.BTN_PS, labelScale = 0.8f, isHome = true)
    private val gear = GearButton()

    // ---- Touch style only. None of these appear in any other style's control list. ----
    private val moveStick = FloatingMoveStick()
    private val cameraSurface = CameraSurface()
    private val touchFire = PadButton("FIRE", HidConstants.BTN_R2, labelScale = 0.42f)
    private val touchAim = PadButton("AIM", HidConstants.BTN_L2, labelScale = 0.46f)
    private val touchJump = PadButton("JUMP", HidConstants.BTN_CROSS, labelScale = 0.40f)
    private val touchCrouch = PadButton("CROUCH", HidConstants.BTN_CIRCLE, labelScale = 0.32f)
    private val touchUse = PadButton("USE", HidConstants.BTN_SQUARE, labelScale = 0.44f)
    private val touchSwap = PadButton("SWAP", HidConstants.BTN_TRIANGLE, labelScale = 0.40f)
    private val touchSprint = PadButton("SPRINT", HidConstants.BTN_L3, labelScale = 0.34f)
    private val touchBuild = PadButton("BUILD", HidConstants.BTN_L1, labelScale = 0.38f)
    private val touchEdit = PadButton("EDIT", HidConstants.BTN_R1, labelScale = 0.42f)
    private val touchMenu = PadButton("MENU", HidConstants.BTN_OPTIONS, labelScale = 0.36f)
    private val touchMark = PadButton("MARK", HidConstants.BTN_SHARE, labelScale = 0.36f)
    private val slot1 = HatButton("1", 0)
    private val slot2 = HatButton("2", 2)
    private val slot3 = HatButton("3", 4)
    private val slot4 = HatButton("4", 6)

    private val cameraSensitivity: Float
        get() = TouchModeGeometry.CameraDrag.DEFAULT_SENSITIVITY * tuning.right.gain

    /** Movement past this is a drag rather than a tap, in pixels. */
    private val tapSlop: Float
        get() = 12f * resources.displayMetrics.density

    private var activeControls: List<Control> = emptyList()
    private var faceKeys = emptyArray<Control>()

    // ---------------------------------------------------- custom layouts

    /** Stable keys for saving each control's position. */
    private val controlKeys: Map<String, Control> = mapOf(
        "dpad" to dpad, "lstick" to leftStick, "rstick" to rightStick,
        "ftop" to faceTop, "fright" to faceRight, "fbottom" to faceBottom,
        "fleft" to faceLeft, "l1" to btnL1, "l2" to btnL2, "r1" to btnR1,
        "r2" to btnR2, "l3" to btnL3, "r3" to btnR3, "share" to btnShare,
        "options" to btnOptions, "home" to btnHome, "gear" to gear,
        // Touch style. Saved under the same per-style, per-orientation key as everything
        // else, so moving these cannot disturb any other style's layout. The camera surface
        // is deliberately absent: it is the whole screen and there is nothing to place.
        "tmove" to moveStick, "tfire" to touchFire, "taim" to touchAim, "tjump" to touchJump,
        "tcrouch" to touchCrouch, "tuse" to touchUse, "tswap" to touchSwap,
        "tsprint" to touchSprint, "tbuild" to touchBuild, "tedit" to touchEdit,
        "tmenu" to touchMenu, "tmark" to touchMark,
        "tslot1" to slot1, "tslot2" to slot2, "tslot3" to slot3, "tslot4" to slot4
    )

    private val layoutPrefs =
        context.getSharedPreferences("pocketpad_layouts", Context.MODE_PRIVATE)

    /** True while the user is dragging buttons around. */
    var isEditingLayout = false
        private set

    // ------------------------------------------------- custom background

    private var bgBitmap: Bitmap? = null
    private var bgPanX = 0.5f
    private var bgPanY = 0.5f
    private val bgBitmapPaint = Paint(Paint.FILTER_BITMAP_FLAG)

    /** True while the user is dragging the background picture into place. */
    var isPanningBackground = false
        private set

    val hasBackgroundImage: Boolean get() = bgBitmap != null

    /** Set (or clear, with null) the custom background picture. */
    fun setBackgroundImage(bitmap: Bitmap?, panX: Float, panY: Float) {
        val previous = bgBitmap
        bgBitmap = bitmap
        // Free the picture being replaced instead of waiting on the collector;
        // full-screen bitmaps are several megabytes each.
        if (previous != null && previous !== bitmap && !previous.isRecycled) {
            previous.recycle()
        }
        bgPanX = panX.coerceIn(0f, 1f)
        bgPanY = panY.coerceIn(0f, 1f)
        invalidate()
    }

    fun enterBackgroundPanMode() {
        releaseAllPointers()
        isPanningBackground = true
        invalidate()
    }

    /** Exit pan mode, returning the chosen position to persist. */
    fun finishBackgroundPan(): Pair<Float, Float> {
        isPanningBackground = false
        invalidate()
        return bgPanX to bgPanY
    }

    fun setBackgroundPan(panX: Float, panY: Float) {
        bgPanX = panX.coerceIn(0f, 1f)
        bgPanY = panY.coerceIn(0f, 1f)
        invalidate()
    }

    fun centerBackground() = setBackgroundPan(0.5f, 0.5f)

    fun enterLayoutEditMode() {
        releaseAllPointers()
        isEditingLayout = true
        select(null)
        invalidate()
    }

    /**
     * Told when the selected control changes, so the editor can show its name and size.
     *
     * Null means nothing is selected — on entering edit mode, or after a tap on empty space.
     */
    var onSelectionChanged: ((name: String?, scale: Float, centreY: Float) -> Unit)? = null

    private var selected: Control? = null

    private fun select(control: Control?) {
        if (selected === control) return
        selected = control
        announceSelection()
        invalidate()
    }

    /**
     * Tell the editor what is selected, how big it is, and where it sits.
     *
     * The position is what lets the panel move to the opposite side of the screen, so it is
     * never covering the control whose size it is about to change. [NO_SELECTION] rather than a
     * nullable float, so the panel has one thing to test.
     */
    private fun announceSelection() {
        val control = selected
        onSelectionChanged?.invoke(
            control?.editName,
            control?.sizeScale ?: ControlScale.DEFAULT,
            control?.cy ?: NO_SELECTION,
        )
    }

    /** Where the selected control sits, or [NO_SELECTION] when nothing is selected. */
    fun selectedControlCentreY(): Float = selected?.cy ?: NO_SELECTION

    /** Resize the selected control. Does nothing when nothing is selected. */
    fun setSelectedControlScale(scale: Float) {
        val control = selected ?: return
        control.sizeScale = scale
        positionSafely(control, control.cx, control.cy)
        invalidate()
    }

    /** Put the selected control back to the size its layout gives it. */
    fun resetSelectedControlSize() {
        val control = selected ?: return
        control.sizeScale = ControlScale.DEFAULT
        positionSafely(control, control.cx, control.cy)
        announceSelection()
        invalidate()
    }

    /** Persist the current positions for this skin + orientation and exit. */
    fun saveEditedLayout() {
        val w = safeWidth()
        val h = safeHeight()
        if (w > 0 && h > 0) {
            val serialized = LayoutStore.encode(
                controlKeys.entries.map { (key, c) ->
                    LayoutStore.Placement(key, (c.cx - offX) / w, (c.cy - offY) / h, c.sizeScale)
                }
            )
            layoutPrefs.edit { putString(layoutPrefKey(), serialized) }
        }
        isEditingLayout = false
        select(null)
        invalidate()
    }

    /** Forget the saved layout for this skin + orientation; back to default. */
    fun resetLayoutToDefault() {
        layoutPrefs.edit { remove(layoutPrefKey()) }
        relayout()
        // relayout() rebuilt every control, so the one that was selected now holds the layout's
        // own size again; tell the editor so its slider agrees with what is on screen.
        announceSelection()
        invalidate()
    }

    /** Exit without saving; reload whatever was stored (or the default). */
    fun cancelLayoutEdit() {
        isEditingLayout = false
        select(null)
        relayout()
        invalidate()
    }

    private fun layoutPrefKey(): String =
        "${skin.name}_${if (height >= width) "P" else "L"}"

    private fun safeWidth() = (width - safeLeft - safeRight).coerceAtLeast(1f)
    private fun safeHeight() = (height - safeTop - safeBottom).coerceAtLeast(1f)

    private fun relayout() {
        if (width > 0 && height > 0) layoutControls(width.toFloat(), height.toFloat())
    }

    /** Re-apply a user-saved layout on top of the defaults. */
    private fun applySavedLayout() {
        val saved = layoutPrefs.getString(layoutPrefKey(), null) ?: return
        val w = safeWidth()
        val h = safeHeight()
        for (placement in LayoutStore.decode(saved)) {
            val control = controlKeys[placement.key] ?: continue
            control.sizeScale = placement.scale
            positionSafely(control, offX + placement.fx * w, offY + placement.fy * h)
        }
    }

    private fun positionSafely(control: Control, x: Float, y: Float) {
        val extent = control.radius * when {
            control === btnHome -> 1.16f
            control === dpad -> 1.054f
            control is Stick || control === moveStick -> 1.02f
            else -> 1f
        }
        val halfWidth = when {
            control is PadButton && control.isCaption -> PadBounds.LABEL_HALF_WIDTH * extent
            control is PadButton && control.isShoulder -> ControlGeometry.PILL_HALF_WIDTH * extent
            else -> extent
        }
        control.cx = PadBounds.center(x, safeLeft, safeWidth(), halfWidth)
        control.cy = PadBounds.center(y, safeTop, safeHeight(), extent)
    }

    // Safe-area offsets so controls avoid the camera cutout and gesture bars.
    private var safeLeft = 0f
    private var safeTop = 0f
    private var safeRight = 0f
    private var safeBottom = 0f
    private var offX = 0f
    private var offY = 0f

    init {
        applySkin()
        ViewCompat.setOnApplyWindowInsetsListener(this) { _, insets ->
            val bars = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
            if (safeLeft == bars.left.toFloat() && safeRight == bars.right.toFloat() &&
                safeTop == bars.top.toFloat() && safeBottom == bars.bottom.toFloat()
            ) return@setOnApplyWindowInsetsListener insets
            safeLeft = bars.left.toFloat()
            safeTop = bars.top.toFloat()
            safeRight = bars.right.toFloat()
            safeBottom = bars.bottom.toFloat()
            if (width > 0 && height > 0) {
                layoutControls(width.toFloat(), height.toFloat())
                invalidate()
            }
            insets
        }
    }

    private fun applySkin() {
        btnHome.labelScale = 0.8f
        // Cleared for every skin and switched back on below for PlayStation only, so a skin
        // added later cannot inherit the bar by forgetting to say otherwise.
        btnL1.pill = false; btnL2.pill = false; btnR1.pill = false; btnR2.pill = false
        when (skin) {
            Skin.PS -> {
                faceBottom.label = "✕"; faceBottom.labelColor = psCrossColor; faceBottom.labelScale = 1f
                faceRight.label = "○"; faceRight.labelColor = psCircleColor; faceRight.labelScale = 1f
                faceLeft.label = "□"; faceLeft.labelColor = psSquareColor; faceLeft.labelScale = 1f
                faceTop.label = "△"; faceTop.labelColor = psTriangleColor; faceTop.labelScale = 1f
                btnL1.label = "L1"; btnR1.label = "R1"
                btnL2.label = "L2"; btnR2.label = "R2"
                btnL3.label = "L3"; btnR3.label = "R3"
                // The four shoulder buttons are bars on this skin, like a real DualShock.
                btnL1.pill = true; btnL2.pill = true; btnR1.pill = true; btnR2.pill = true
                btnShare.label = "SHARE"; btnShare.labelScale = 0.38f
                btnOptions.label = "OPTIONS"; btnOptions.labelScale = 0.3f
                btnHome.label = "PS"
                activeControls = listOf(
                    dpad, leftStick, rightStick,
                    faceTop, faceRight, faceBottom, faceLeft,
                    btnL1, btnL2, btnR1, btnR2, btnL3, btnR3,
                    btnShare, btnOptions, btnHome, gear
                )
            }
            Skin.XBOX -> {
                // Positions are what the host actually reads, and they match
                // PlayStation one-for-one: bottom/right/left/top = A/B/X/Y.
                faceBottom.label = "A"; faceBottom.labelColor = xbA; faceBottom.labelScale = 1.15f
                faceRight.label = "B"; faceRight.labelColor = xbB; faceRight.labelScale = 1.15f
                faceLeft.label = "X"; faceLeft.labelColor = xbX; faceLeft.labelScale = 1.15f
                faceTop.label = "Y"; faceTop.labelColor = xbY; faceTop.labelScale = 1.15f
                btnL1.label = "LB"; btnR1.label = "RB"
                btnL2.label = "LT"; btnR2.label = "RT"
                btnL3.label = "LS"; btnR3.label = "RS"
                btnShare.label = "VIEW"; btnShare.labelScale = 0.68f
                btnOptions.label = "MENU"; btnOptions.labelScale = 0.65f
                btnHome.label = "HOME"; btnHome.labelScale = 0.68f
                activeControls = listOf(
                    dpad, leftStick, rightStick,
                    faceTop, faceRight, faceBottom, faceLeft,
                    btnL1, btnL2, btnR1, btnR2, btnL3, btnR3,
                    btnShare, btnOptions, btnHome, gear
                )
            }
            Skin.SNES -> {
                faceTop.label = "X"; faceTop.labelColor = snesXColor; faceTop.labelScale = 0.9f
                faceRight.label = "A"; faceRight.labelColor = snesAColor; faceRight.labelScale = 0.9f
                faceBottom.label = "B"; faceBottom.labelColor = snesBColor; faceBottom.labelScale = 0.9f
                faceLeft.label = "Y"; faceLeft.labelColor = snesYColor; faceLeft.labelScale = 0.9f
                btnL1.label = "L"; btnR1.label = "R"
                btnShare.label = "SELECT"; btnShare.labelScale = 0.34f
                btnOptions.label = "START"; btnOptions.labelScale = 0.34f
                btnHome.label = "⌂"
                activeControls = listOf(
                    dpad, faceTop, faceRight, faceBottom, faceLeft,
                    btnL1, btnR1, btnShare, btnOptions, btnHome, gear
                )
            }
            Skin.TOUCH -> {
                // Named by what each one does rather than by a pad's letters, because the
                // point of this style is that nobody has to translate. The camera surface is
                // listed last and only takes touches the buttons did not want.
                activeControls = listOf(
                    moveStick,
                    touchFire, touchAim, touchJump, touchCrouch, touchUse, touchSwap,
                    touchSprint, touchBuild, touchEdit, touchMenu, touchMark,
                    slot1, slot2, slot3, slot4,
                    gear,
                    cameraSurface
                )
            }
            Skin.NES, Skin.GAMEBOY -> {
                val color = if (skin == Skin.NES) nesColor else gbColor
                faceRight.label = "A"; faceRight.labelColor = color; faceRight.labelScale = 0.9f
                faceBottom.label = "B"; faceBottom.labelColor = color; faceBottom.labelScale = 0.9f
                btnShare.label = "SELECT"; btnShare.labelScale = 0.34f
                btnOptions.label = "START"; btnOptions.labelScale = 0.34f
                btnHome.label = "⌂"
                activeControls = listOf(
                    dpad, faceRight, faceBottom, btnShare, btnOptions, btnHome, gear
                )
            }
        }
        faceKeys = activeControls.filter { it.slides }.toTypedArray()
    }

    private fun faceAt(current: TouchContacts.Target?, x: Float, y: Float): Control? {
        var nearest: Control? = null
        var best = Float.MAX_VALUE
        for (key in faceKeys) {
            val score = ControlGeometry.faceScore(x - key.cx, y - key.cy, key.radius, key === current)
            if (score < best && ControlGeometry.isHit(score)) {
                nearest = key
                best = score
            }
        }
        return nearest
    }

    /**
     * The free control nearest this touch, or null when none reaches it.
     *
     * Nearest rather than first-in-the-list: hit areas are deliberately larger than what is
     * drawn, so they can overlap, and list order used to decide the winner. Since the sticks
     * are listed before the face buttons, a face button moved near a stick in the layout editor
     * became permanently unpressable.
     */
    private fun pickControlAt(x: Float, y: Float): Control? {
        var best: Control? = null
        var bestScore = Float.MAX_VALUE
        for (control in activeControls) {
            if (control.claimsLeftovers) continue
            if (control.pointerId != -1 && (isEditingLayout || !control.slides)) continue
            val score = ControlGeometry.hitScore(x - control.cx, y - control.cy, control.radius)
            if (score >= bestScore) continue
            if (!ControlGeometry.isHit(score) &&
                !(control is PadButton && (control.isShoulder || control.isCaption) && control.contains(x, y))
            ) continue
            bestScore = score
            best = control
        }
        if (best != null) return best
        // Nothing wanted it, so a surface that takes leftovers may have it — the camera area
        // in the touch style. Buttons are always offered the touch first.
        return activeControls.firstOrNull { !it.pressed && it.claimsLeftovers }
    }

    /**
     * Pairs of visible controls whose touch areas intersect in the current layout.
     *
     * Overlap no longer makes a control unreachable, but it does make one of the pair harder to
     * hit than it looks, so the editor says so on save rather than letting it pass unnoticed.
     */
    fun overlappingControlCount(): Int {
        var count = 0
        for (i in activeControls.indices) {
            for (j in i + 1 until activeControls.size) {
                val a = activeControls[i]
                val b = activeControls[j]
                // The camera surface covers everything by design; counting it would report
                // every control in the touch style as overlapping.
                if (a.claimsLeftovers || b.claimsLeftovers) continue
                if (ControlGeometry.overlaps(a.cx, a.cy, a.radius, b.cx, b.cy, b.radius)) count++
            }
        }
        return count
    }

    private fun releaseAllPointers() {
        beginBatch()
        contacts.clear()
        for (control in activeControls) control.pointerId = -1
        editDownX.clear()
        editDownY.clear()
        editDragging.clear()
        touchState.reset()
        notifyChanged()
        endBatch()
        invalidate()
    }

    fun cancelTouches() {
        if (contacts.count > 0) releaseAllPointers()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        cancelTouches()
        if (w == 0 || h == 0) return
        layoutControls(w.toFloat(), h.toFloat())
    }

    private fun layoutControls(fullW: Float, fullH: Float) {
        // Lay out inside the safe area (excludes cutout + gesture bars).
        val available = (fullW - safeLeft - safeRight).coerceAtLeast(1f)
        val h = (fullH - safeTop - safeBottom).coerceAtLeast(1f)
        val extra = PadBounds.balance(available, h, safeLeft, safeRight)
        offX = safeLeft + if (safeLeft < safeRight) extra else 0f
        offY = safeTop
        val w = available - extra
        val portrait = h >= w
        when (skin) {
            Skin.PS -> if (portrait) layoutPsPortrait(w, h) else layoutPsLandscape(w, h)
            Skin.XBOX -> if (portrait) layoutXboxPortrait(w, h) else layoutXboxLandscape(w, h)
            Skin.SNES -> if (portrait) layoutSnesPortrait(w, h) else layoutSnesLandscape(w, h)
            Skin.TOUCH -> if (portrait) layoutTouchPortrait(w, h) else layoutTouchLandscape(w, h)
            Skin.NES, Skin.GAMEBOY ->
                if (portrait) layoutRetroPortrait(w, h) else layoutRetroLandscape(w, h)
        }
        // Saved positions use the entire safe area, including the free edge opposite the cutout.
        offX = safeLeft
        applySavedLayout()
    }

    private fun place(c: Control, x: Float, y: Float, r: Float) {
        c.cx = offX + x
        c.cy = offY + y
        c.baseRadius = r
        // Back to the layout's own size; applySavedLayout puts the user's choice back on top,
        // exactly as it does for the position.
        c.sizeScale = ControlScale.DEFAULT
    }

    private fun dp(value: Float) = value * resources.displayMetrics.density

    private val statusPillBottom: Float
        get() = dp(6f + 34f)

    /** Radius for every shoulder and trigger, never under 48dp across. */
    private fun triggerRadius(unit: Float): Float =
        ControlGeometry.triggerRadius(unit, resources.displayMetrics.density)

    /**
     * Place a pair of triggers on one side of the screen, outboard button first.
     *
     * Spacing is derived from the radius rather than from fixed fractions of the width, so the
     * gap between LT and LB survives any size they are given. Placing them by fraction is what
     * let them grow into each other.
     */
    private fun placeTriggerPair(
        outer: Control,
        inner: Control,
        w: Float,
        y: Float,
        r: Float,
        leftSide: Boolean,
    ) {
        val density = resources.displayMetrics.density
        val room = w > r * 16f
        val halfWidth = ControlGeometry.PILL_HALF_WIDTH * r
        val margin = max(ControlGeometry.triggerMargin(w, r, density), halfWidth + if (room) dp(14f) else 0f)
        val step = max(ControlGeometry.triggerStep(r, density), 2f * halfWidth + if (room) dp(8f) else 0f)
        if (leftSide) {
            place(outer, margin, y, r)
            place(inner, margin + step, y, r)
        } else {
            place(outer, w - margin, y, r)
            place(inner, w - margin - step, y, r)
        }
    }

    /** A single shoulder on one side, at the same outboard position a pair's outer button gets. */
    private fun placeSingleTrigger(c: Control, w: Float, y: Float, r: Float, leftSide: Boolean) {
        val margin = ControlGeometry.triggerMargin(w, r, resources.displayMetrics.density)
        place(c, if (leftSide) margin else w - margin, y, r)
    }

    // Measure portrait rows up from the bottom edge, so tall screens add space above the hands.
    private fun portraitUnit(w: Float, h: Float): Float =
        minOf(w, dp(460f), (h - dp(106f)).coerceAtLeast(1f) / 1.40f)

    /**
     * Where the trigger row sits in landscape. The pill is centred and the triggers are out at
     * the edges, so they do not meet; this only has to keep them fully on screen.
     */
    private fun triggerRowLandscape(h: Float, r: Float): Float = max(h * 0.126f, r * 1.18f + dp(4f))

    private fun placeGearTopCentre(w: Float, h: Float, r: Float) {
        val y = if (w > h) max(statusPillBottom + r + dp(16f), h * 0.215f)
            else statusPillBottom + r + dp(12f)
        place(gear, w * 0.5f, y, r)
    }

    // ------------------------------------------------------------ PS layouts
    // The top ~8% of the safe area stays empty for the status pill, and no
    // control sits inside another's halo — spacing modeled on a real pad.

    private fun layoutPsPortrait(w: Float, h: Float) {
        val unit = portraitUnit(w, h)
        val small = unit * 0.068f
        val face = unit * 0.082f
        val trigger = triggerRadius(unit)
        val triggerY = h - unit * 1.09f
        val main = h - unit * 0.74f
        val lower = h - unit * 0.295f
        val menu = h - unit * 1.29f
        placeTriggerPair(btnL1, btnL2, w, triggerY, trigger, leftSide = true)
        placeTriggerPair(btnR1, btnR2, w, triggerY, trigger, leftSide = false)
        place(dpad, w * 0.245f, main, unit * 0.195f)
        place(leftStick, w * 0.246f, lower, unit * 0.178f)
        val fx = w * 0.745f
        val off = unit * 0.146f
        place(faceTop, fx, main - off, face)
        place(faceRight, fx + off, main, face)
        place(faceBottom, fx, main + off, face)
        place(faceLeft, fx - off, main, face)
        place(rightStick, w * 0.754f, lower, unit * 0.178f)
        place(btnL3, w * 0.5f, lower - unit * 0.10f, small * 0.87f)
        place(btnR3, w * 0.5f, lower + unit * 0.10f, small * 0.87f)
        place(btnShare, w * 0.255f, menu, small)
        place(btnHome, w * 0.50f, menu, small * 1.15f)
        place(btnOptions, w * 0.745f, menu, small)
        placeGearTopCentre(w, h, small * 0.9f)
    }

    private fun layoutPsLandscape(w: Float, h: Float) {
        val unit = min(h, w * 0.46f)
        val small = unit * 0.072f
        val face = unit * 0.090f
        // Shoulders sit outboard of the clusters below them rather than
        // directly on top, so R1 does not stack over the top face button.
        val trigger = triggerRadius(unit)
        val triggerY = triggerRowLandscape(h, trigger)
        placeTriggerPair(btnL2, btnL1, w, triggerY, trigger, leftSide = true)
        placeTriggerPair(btnR2, btnR1, w, triggerY, trigger, leftSide = false)
        place(dpad, w * 0.155f, h * 0.55f, unit * 0.205f)
        val fx = w * 0.845f
        val fy = h * 0.55f
        val off = unit * 0.165f
        place(faceTop, fx, fy - off, face)
        place(faceRight, fx + off, fy, face)
        place(faceBottom, fx, fy + off, face)
        place(faceLeft, fx - off, fy, face)
        place(leftStick, w * 0.35f, h * 0.71f, unit * 0.150f)
        place(rightStick, w * 0.65f, h * 0.71f, unit * 0.150f)
        place(btnL3, w * 0.445f, h * 0.89f, small * 0.84f)
        place(btnR3, w * 0.555f, h * 0.89f, small * 0.84f)
        place(btnShare, w * 0.38f, max(h * 0.24f, statusPillBottom + small + dp(8f)), small)
        place(btnHome, w * 0.50f, h * 0.44f, small * 1.2f)
        place(btnOptions, w * 0.62f, max(h * 0.24f, statusPillBottom + small + dp(8f)), small)
        placeGearTopCentre(w, h, small * 0.9f)
    }

    // ---------------------------------------------------------- Touch layouts
    // Modelled on where a phone shooter puts things: movement under the left thumb, the
    // actions that matter most under the right, and everything else out at the edges so the
    // middle of the screen stays free for the camera.

    private fun layoutTouchLandscape(w: Float, h: Float) {
        val unit = min(h, w * 0.46f)
        val small = unit * 0.075f
        val slot = unit * 0.062f

        // The camera takes whatever is left, so it is given the whole area.
        place(cameraSurface, w * 0.5f, h * 0.5f, max(w, h))

        place(moveStick, w * 0.16f, h * 0.68f, unit * 0.23f)
        place(touchSprint, w * 0.07f, h * 0.30f, small)

        // Right thumb: fire largest and nearest the resting position, aim just above it.
        place(touchFire, w * 0.88f, h * 0.70f, unit * 0.145f)
        place(touchAim, w * 0.735f, h * 0.52f, unit * 0.105f)
        place(touchJump, w * 0.936f, h * 0.44f, unit * 0.095f)
        place(touchCrouch, w * 0.80f, h * 0.90f, small)
        place(touchUse, w * 0.62f, h * 0.76f, unit * 0.088f)
        place(touchSwap, w * 0.62f, h * 0.52f, small)

        val actionRow = max(h * 0.18f, statusPillBottom + small + dp(6f))
        place(touchBuild, w * 0.93f, actionRow, small)
        place(touchEdit, w * 0.81f, actionRow, small)
        place(touchMark, w * 0.69f, actionRow, small)
        place(touchMenu, w * 0.57f, actionRow, small)

        // Quick slots along the bottom middle, out of the way of both thumbs.
        val slotY = h - slot - dp(8f)
        place(slot1, w * 0.40f, slotY, slot)
        place(slot2, w * 0.465f, slotY, slot)
        place(slot3, w * 0.53f, slotY, slot)
        place(slot4, w * 0.595f, slotY, slot)

        place(gear, w * 0.045f, h * 0.10f, small * 0.9f)
    }

    private fun layoutTouchPortrait(w: Float, h: Float) {
        val unit = portraitUnit(w, h)
        val small = unit * 0.075f
        val slot = unit * 0.066f
        val actions = h - unit * 1.10f
        val main = h - unit * 0.54f
        val slotY = h - unit * 0.145f
        place(cameraSurface, w * 0.5f, h * 0.5f, max(w, h))
        place(moveStick, w * 0.245f, main, unit * 0.202f)
        place(touchSprint, w * 0.15f, main - unit * 0.33f, small)

        place(touchFire, w * 0.81f, main, unit * 0.134f)
        place(touchAim, w * 0.62f, main - unit * 0.25f, unit * 0.099f)
        place(touchJump, w * 0.865f, main - unit * 0.30f, unit * 0.090f)
        place(touchCrouch, w * 0.82f, main + unit * 0.29f, small)
        place(touchUse, w * 0.54f, main + unit * 0.13f, unit * 0.08f)
        place(touchSwap, w * 0.38f, main - unit * 0.29f, small)

        place(touchBuild, w * 0.83f, actions, small)
        place(touchEdit, w * 0.61f, actions, small)
        place(touchMark, w * 0.39f, actions, small)
        place(touchMenu, w * 0.17f, actions, small)
        place(slot1, w * 0.13f, slotY, slot)
        place(slot2, w * 0.30f, slotY, slot)
        place(slot3, w * 0.47f, slotY, slot)
        place(slot4, w * 0.64f, slotY, slot)
        placeGearTopCentre(w, h, small * 0.9f)
    }

    // ----------------------------------------------------------- Xbox layouts
    // Xbox's signature offset: the left stick takes the high-left position and
    // the d-pad drops below it, mirrored by the face cluster and right stick.

    private fun layoutXboxPortrait(w: Float, h: Float) {
        val unit = portraitUnit(w, h)
        val small = unit * 0.068f
        val face = unit * 0.082f
        val trigger = triggerRadius(unit)
        val triggerY = h - unit * 1.09f
        val main = h - unit * 0.74f
        val lower = h - unit * 0.295f
        val menu = h - unit * 1.29f
        placeTriggerPair(btnL2, btnL1, w, triggerY, trigger, leftSide = true)
        placeTriggerPair(btnR2, btnR1, w, triggerY, trigger, leftSide = false)
        place(leftStick, w * 0.24f, main, unit * 0.198f)
        place(dpad, w * 0.246f, lower, unit * 0.178f)
        val fx = w * 0.745f
        val off = unit * 0.146f
        place(faceTop, fx, main - off, face)
        place(faceRight, fx + off, main, face)
        place(faceBottom, fx, main + off, face)
        place(faceLeft, fx - off, main, face)
        place(rightStick, w * 0.754f, lower, unit * 0.178f)
        place(btnL3, w * 0.5f, lower - unit * 0.10f, small * 0.87f)
        place(btnR3, w * 0.5f, lower + unit * 0.10f, small * 0.87f)
        place(btnShare, w * 0.255f, menu, small)
        place(btnHome, w * 0.50f, menu, small * 1.15f)
        place(btnOptions, w * 0.745f, menu, small)
        placeGearTopCentre(w, h, small * 0.9f)
    }

    private fun layoutXboxLandscape(w: Float, h: Float) {
        val unit = min(h, w * 0.46f)
        val small = unit * 0.072f
        val face = unit * 0.095f
        val trigger = triggerRadius(unit)
        val triggerY = triggerRowLandscape(h, trigger)
        placeTriggerPair(btnL2, btnL1, w, triggerY, trigger, leftSide = true)
        placeTriggerPair(btnR2, btnR1, w, triggerY, trigger, leftSide = false)
        val mainRow = h * 0.507f
        val lowerRow = h * 0.774f
        place(leftStick, w * 0.141f, mainRow, unit * 0.20f)
        val fx = w * 0.839f
        val fy = mainRow
        val off = unit * 0.166f
        place(faceTop, fx, fy - off, face)
        place(faceRight, fx + off, fy, face)
        place(faceBottom, fx, fy + off, face)
        place(faceLeft, fx - off, fy, face)
        place(dpad, w * 0.323f, lowerRow, unit * 0.174f)
        place(rightStick, w * 0.677f, lowerRow, unit * 0.18f)
        place(btnL3, w * 0.457f, lowerRow, small * 0.9f)
        place(btnR3, w * 0.543f, lowerRow, small * 0.9f)
        place(btnShare, w * 0.387f, mainRow, small)
        place(btnHome, w * 0.50f, mainRow, small * 1.42f)
        place(btnOptions, w * 0.613f, mainRow, small)
        placeGearTopCentre(w, h, small * 0.91f)
    }

    // ---------------------------------------------------------- SNES layouts

    private fun layoutSnesPortrait(w: Float, h: Float) {
        val unit = portraitUnit(w, h)
        val small = unit * 0.075f
        val face = unit * 0.082f
        val trigger = triggerRadius(unit)
        val triggerY = h - unit * 0.93f
        placeSingleTrigger(btnL1, w, triggerY, trigger, leftSide = true)
        placeSingleTrigger(btnR1, w, triggerY, trigger, leftSide = false)
        val main = h - unit * 0.56f
        val menu = h - unit * 0.19f
        place(dpad, w * 0.25f, main, unit * 0.20f)
        val fx = w * 0.745f
        val off = unit * 0.15f
        place(faceTop, fx, main - off, face)
        place(faceRight, fx + off, main, face)
        place(faceBottom, fx, main + off, face)
        place(faceLeft, fx - off, main, face)
        place(btnShare, w * 0.255f, menu, small)
        place(btnOptions, w * 0.745f, menu, small)
        place(btnHome, w * 0.50f, menu, small)
        placeGearTopCentre(w, h, small * 0.9f)
    }

    private fun layoutSnesLandscape(w: Float, h: Float) {
        val unit = min(h, w * 0.46f)
        val small = unit * 0.076f
        val face = unit * 0.095f
        val trigger = triggerRadius(unit)
        val triggerY = triggerRowLandscape(h, trigger)
        placeSingleTrigger(btnL1, w, triggerY, trigger, leftSide = true)
        placeSingleTrigger(btnR1, w, triggerY, trigger, leftSide = false)
        place(dpad, w * 0.16f, h * 0.58f, unit * 0.22f)
        val fx = w * 0.84f
        val fy = h * 0.58f
        val off = unit * 0.172f
        place(faceTop, fx, fy - off, face)
        place(faceRight, fx + off, fy, face)
        place(faceBottom, fx, fy + off, face)
        place(faceLeft, fx - off, fy, face)
        place(btnShare, w * 0.38f, max(h * 0.24f, statusPillBottom + small + dp(8f)), small)
        place(btnOptions, w * 0.62f, max(h * 0.24f, statusPillBottom + small + dp(8f)), small)
        place(btnHome, w * 0.50f, h * 0.52f, small)
        placeGearTopCentre(w, h, small * 0.9f)
    }

    // ------------------------------------------------- NES / Game Boy layouts

    private fun layoutRetroPortrait(w: Float, h: Float) {
        val unit = portraitUnit(w, h)
        val small = unit * 0.078f
        val face = unit * 0.106f
        val main = h - unit * 0.53f
        val menu = h - unit * 0.18f
        place(dpad, w * 0.25f, main, unit * 0.20f)
        place(faceRight, w * 0.84f, main - unit * 0.075f, face)
        place(faceBottom, w * 0.625f, main + unit * 0.075f, face)
        place(btnShare, w * 0.255f, menu, small)
        place(btnOptions, w * 0.745f, menu, small)
        place(btnHome, w * 0.50f, menu, small)
        placeGearTopCentre(w, h, small * 0.9f)
    }

    private fun layoutRetroLandscape(w: Float, h: Float) {
        val unit = min(h, w * 0.46f)
        val small = unit * 0.08f
        val face = unit * 0.115f
        place(dpad, w * 0.16f, h * 0.55f, unit * 0.22f)
        place(faceRight, w * 0.89f, h * 0.44f, face)
        place(faceBottom, w * 0.76f, h * 0.63f, face)
        place(btnShare, w * 0.38f, max(h * 0.24f, statusPillBottom + small + dp(8f)), small)
        place(btnOptions, w * 0.62f, max(h * 0.24f, statusPillBottom + small + dp(8f)), small)
        place(btnHome, w * 0.50f, h * 0.48f, small)
        placeGearTopCentre(w, h, small * 0.9f)
    }

    // --------------------------------------------------------------- drawing

    override fun onDraw(canvas: Canvas) {
        frameTime = SystemClock.uptimeMillis()
        if ((backdrop == Backdrop.PHOTO || isPanningBackground) && hasBackgroundImage) {
            drawBackgroundImage(canvas)
        } else {
            canvas.drawColor(backdrop.color(palette))
        }
        val fade = tuning.opacity < 100 && !isEditingLayout
        if (fade) canvas.saveLayerAlpha(null, tuning.opacity.coerceIn(30, 100) * 255 / 100)
        for (control in activeControls) control.draw(canvas)
        if (fade) canvas.restore()
        if (isEditingLayout) {
            // Accent ring marks every control as grabbable.
            strokePaint.color = accentColor
            for (control in activeControls) {
                // The camera surface is the whole screen and cannot be placed, so it gets no
                // grab ring — one would just draw a circle round the entire display.
                if (control.claimsLeftovers) continue
                strokePaint.alpha = if (control.pressed) 255 else 120
                canvas.drawCircle(control.cx, control.cy, control.radius * 1.08f, strokePaint)
            }
            strokePaint.alpha = 255
            // The selected control gets a second, heavier ring, so it is obvious which one the
            // size slider is about to change.
            selected?.let { control ->
                val ringWidth = strokePaint.strokeWidth
                strokePaint.strokeWidth = ringWidth * 2.5f
                strokePaint.color = selectionColor
                canvas.drawCircle(control.cx, control.cy, control.radius * 1.22f, strokePaint)
                strokePaint.strokeWidth = ringWidth
                strokePaint.color = accentColor
            }
        }
    }

    /**
     * Center-crop the picture to fill the screen; [bgPanX]/[bgPanY] slide it
     * inside the overflow so the user can frame it however they like. The
     * scrim on top keeps the controls readable over any photo.
     */
    private fun drawBackgroundImage(canvas: Canvas) {
        val bmp = bgBitmap ?: return
        val vw = width.toFloat()
        val vh = height.toFloat()
        if (vw <= 0f || vh <= 0f) return
        val scale = max(vw / bmp.width, vh / bmp.height)
        val dw = bmp.width * scale
        val dh = bmp.height * scale
        val dx = -(dw - vw) * bgPanX
        val dy = -(dh - vh) * bgPanY
        canvas.withTranslation(dx, dy) {
            scale(scale, scale)
            drawBitmap(bmp, 0f, 0f, bgBitmapPaint)
        }
        if (photoDim > 0) canvas.drawColor(Color.argb(photoDim * 255 / 100, 0, 0, 0))
    }

    // ----------------------------------------------------------------- touch

    private val trackingTriggers get() = btnL2.pointerId >= 0 || btnR2.pointerId >= 0

    private fun captureHistory(event: MotionEvent) {
        if (event.historySize == 0) return
        val triggers = trackingTriggers
        val hatIndex = if (dpad.pointerId >= 0) event.findPointerIndex(dpad.pointerId) else -1
        if (!triggers && contacts.slideCount == 0 && hatIndex < 0) return
        // Keep turning points and button edges. Replaying every axis sample adds work
        // to the sender and would move the shooter camera twice.
        for (sample in 0 until event.historySize) {
            beginBatch()
            if (triggers) {
                btnL2.sampleTrigger(event, sample)
                btnR2.sampleTrigger(event, sample)
            }
            if (hatIndex >= 0) {
                dpad.onMove(event.getHistoricalX(hatIndex, sample), event.getHistoricalY(hatIndex, sample))
            }
            if (contacts.slideCount > 0) {
                contacts.update(event::findPointerIndex, { event.getHistoricalX(it, sample) },
                    { event.getHistoricalY(it, sample) }, slidesOnly = true, pickSlide = ::faceAt)
            }
            endBatch()
        }
    }

    private fun samplePointerChange(event: MotionEvent, lifting: Boolean) {
        val checkSlide = lifting && contacts.slideCount > 0
        if (!trackingTriggers && !checkSlide) return
        beginBatch()
        if (trackingTriggers) {
            btnL2.sampleTrigger(event, -1)
            btnR2.sampleTrigger(event, -1)
        }
        if (checkSlide) {
            val i = event.actionIndex
            contacts.finishSlide(event.getPointerId(i), event.getX(i), event.getY(i)) { current, x, y ->
                // The last coordinate can be the only sample on a new key. Ignore near misses on lift.
                faceAt(current, x, y)?.takeIf { hypot(x - it.cx, y - it.cy) <= it.radius }
            }
        }
        endBatch()
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (isPanningBackground) {
            handleBackgroundPanTouch(event)
            return true
        }
        if (isEditingLayout) {
            handleEditTouch(event)
            return true
        }
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                if (event.actionMasked == MotionEvent.ACTION_DOWN) {
                    cancelTouches()
                    // Process live stick movement without waiting for the next display frame.
                    // The touch-shooter camera uses per-frame displacement, so keep it batched.
                    if (linkState == LinkState.CONNECTED && skin != Skin.TOUCH) {
                        requestUnbufferedDispatch(event)
                    }
                }
                if (event.actionMasked == MotionEvent.ACTION_POINTER_DOWN) samplePointerChange(event, lifting = false)
                val index = event.actionIndex
                contacts.down(
                    event.getPointerId(index), event.getX(index), event.getY(index),
                    allowSlides = tuning.slideButtons && faceKeys.isNotEmpty(), pick = ::pickControlAt
                )
                invalidate()
            }
            MotionEvent.ACTION_MOVE -> {
                if (contacts.count == 0) return true
                captureHistory(event)
                beginBatch()
                contacts.update(event::findPointerIndex, event::getX, event::getY, pickSlide = ::faceAt)
                endBatch()
                invalidate()
            }
            MotionEvent.ACTION_POINTER_UP, MotionEvent.ACTION_UP -> {
                val cancelled = android.os.Build.VERSION.SDK_INT >= 33 &&
                    event.flags and MotionEvent.FLAG_CANCELED != 0
                if (!cancelled) {
                    captureHistory(event)
                    samplePointerChange(event, lifting = true)
                }
                contacts.up(event.getPointerId(event.actionIndex), cancelled)
                if (event.actionMasked == MotionEvent.ACTION_UP) cancelTouches()
                invalidate()
            }
            MotionEvent.ACTION_CANCEL -> cancelTouches()
        }
        return true
    }

    private var panLastX = 0f
    private var panLastY = 0f

    /** In background-pan mode, a finger drags the picture, not the buttons. */
    private fun handleBackgroundPanTouch(event: MotionEvent) {
        val bmp = bgBitmap ?: return
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                panLastX = event.x
                panLastY = event.y
            }
            MotionEvent.ACTION_MOVE -> {
                val vw = width.toFloat()
                val vh = height.toFloat()
                val scale = max(vw / bmp.width, vh / bmp.height)
                val overflowX = bmp.width * scale - vw
                val overflowY = bmp.height * scale - vh
                if (overflowX > 1f) {
                    bgPanX = (bgPanX - (event.x - panLastX) / overflowX).coerceIn(0f, 1f)
                }
                if (overflowY > 1f) {
                    bgPanY = (bgPanY - (event.y - panLastY) / overflowY).coerceIn(0f, 1f)
                }
                panLastX = event.x
                panLastY = event.y
                invalidate()
            }
        }
    }

    /** In edit mode, fingers drag controls instead of pressing them. */
    // Where each finger went down in edit mode, and whether it has travelled far enough to
    // count as a drag. A tap selects a control so it can be resized; a drag moves it.
    private val editDownX = HashMap<Int, Float>()
    private val editDownY = HashMap<Int, Float>()
    private val editDragging = HashSet<Int>()

    private val editSlop: Float
        get() = ViewConfiguration.get(context).scaledTouchSlop.toFloat()

    private fun forgetEditPointer(id: Int) {
        editDownX.remove(id)
        editDownY.remove(id)
        editDragging.remove(id)
    }

    private fun handleEditTouch(event: MotionEvent) {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                val index = event.actionIndex
                val id = event.getPointerId(index)
                val x = event.getX(index)
                val y = event.getY(index)
                editDownX[id] = x
                editDownY[id] = y
                editDragging.remove(id)
                val control = pickControlAt(x, y)
                // The camera surface is the whole screen: it can be neither moved nor selected,
                // or every tap on empty space would land on it.
                if (control != null && !control.claimsLeftovers) {
                    control.pointerId = id
                    invalidate()
                }
            }

            MotionEvent.ACTION_MOVE -> {
                for (i in 0 until event.pointerCount) {
                    val id = event.getPointerId(i)
                    val x = event.getX(i)
                    val y = event.getY(i)
                    if (id !in editDragging) {
                        val dx = x - (editDownX[id] ?: x)
                        val dy = y - (editDownY[id] ?: y)
                        // Nothing moves until the finger has travelled far enough to mean it;
                        // otherwise a tap meant as "select this" nudges the control on its way
                        // up, and every selection would quietly shift the layout.
                        if (hypot(dx.toDouble(), dy.toDouble()) <= editSlop) continue
                        editDragging.add(id)
                    }
                    val control = activeControls.firstOrNull { it.pointerId == id } ?: continue
                    positionSafely(control, x, y)
                }
                invalidate()
            }

            MotionEvent.ACTION_POINTER_UP, MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (event.actionMasked == MotionEvent.ACTION_CANCEL) {
                    for (control in activeControls) control.pointerId = -1
                    editDownX.clear()
                    editDownY.clear()
                    editDragging.clear()
                } else {
                    val id = event.getPointerId(event.actionIndex)
                    val control = activeControls.firstOrNull { it.pointerId == id }
                    control?.pointerId = -1
                    // A finger that never travelled is a tap: select what was under it, or
                    // clear the selection when it landed on nothing.
                    if (id !in editDragging) select(control)
                    forgetEditPointer(id)
                }
                invalidate()
            }
        }
    }

    /**
     * If the window loses focus mid-press — notification shade, incoming call
     * — the matching ACTION_UP may never arrive. Releasing here stops a held
     * button or a deflected stick from being transmitted indefinitely.
     */
    override fun onWindowFocusChanged(hasWindowFocus: Boolean) {
        super.onWindowFocusChanged(hasWindowFocus)
        if (!hasWindowFocus) releaseAllPointers()
    }

    /** Simultaneous movement and cancellation each produce one state update. */
    private var batching = false
    private var batchDirty = false
    private var pendingCue: Cue? = null
    private var pendingSound: Cue? = null

    private fun padFeedback(cue: Cue) {
        if (batching) queueCue(cue) else {
            onClickSound?.invoke(PadClick.KEY)
            haptics.play(cue)
        }
    }

    private fun pressFeedback(reachedStop: Boolean = false) {
        onClickSound?.invoke(if (reachedStop) PadClick.STOP else PadClick.KEY)
        if (reachedStop && haptics.stopsEnabled) haptics.play(Cue.STOP) else haptics.press()
    }

    // One sound and one tactile event per sample. Their settings are independent.
    private fun queueCue(cue: Cue, audible: Boolean = true) {
        pendingCue = cue.merge(pendingCue, haptics.stopsEnabled)
        if (audible) pendingSound = cue.merge(pendingSound, stopsEnabled = true)
    }

    private fun queueTickSound() {
        if (pendingSound == null) pendingSound = Cue.TICK
    }

    private fun beginBatch() {
        batching = true
        batchDirty = false
        pendingCue = null
        pendingSound = null
    }

    private fun endBatch() {
        batching = false
        if (batchDirty) {
            batchDirty = false
            listener?.onTouchStateChanged()
        }
        pendingSound?.let { cue ->
            onClickSound?.invoke(when (cue) {
                Cue.TICK, Cue.DIRECTION -> PadClick.TICK
                Cue.PRESS, Cue.PAD_KEY -> PadClick.KEY
                Cue.STOP -> PadClick.STOP
            })
        }
        pendingCue?.let { haptics.play(it) }
        pendingCue = null
        pendingSound = null
    }

    private fun notifyChanged() {
        if (batching) {
            batchDirty = true
            return
        }
        listener?.onTouchStateChanged()
    }

    companion object {
        /** Reported as the selected control's position when nothing is selected. */
        const val NO_SELECTION = -1f
    }
}
