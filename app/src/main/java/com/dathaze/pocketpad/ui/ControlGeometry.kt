package com.dathaze.pocketpad.ui

import com.dathaze.pocketpad.hid.HidConstants
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.pow

/**
 * The arithmetic behind the touch controls, kept out of [ControllerView] so it can be tested.
 *
 * These calculations decide what a host actually receives — which d-pad direction a thumb is
 * pointing, how far a stick is pushed — and they lived inside a `View` subclass, which cannot be
 * loaded in a plain JVM test. The suite could only check them by reading the file as text and
 * matching regexes against it, which verifies that the source *says* something rather than that
 * it *computes* something. Moving them here costs nothing and makes them ordinary functions with
 * ordinary tests.
 */
object ControlGeometry {

    /**
     * Fraction of the d-pad's radius treated as the centre rest position.
     *
     * A thumb sitting in the middle of the cross should mean "no direction", not whichever way
     * it happens to lean by a pixel.
     */
    const val DPAD_DEAD_ZONE = 0.18f
    private const val DPAD_RELEASE = 0.15f
    private const val DPAD_HOLD_ANGLE = 22.5 + 3.0

    /**
     * Which of the eight hat directions a touch at ([dx], [dy]) from the centre points at, or
     * [HidConstants.HAT_NEUTRAL] when it is inside the dead zone.
     *
     * [dx] is positive to the right and [dy] positive *downwards*, matching Android's screen
     * coordinates. Hat values run clockwise from 0 = up, which is what the report descriptor
     * declares.
     */
    fun hatFor(dx: Float, dy: Float, radius: Float): Int =
        hatFor(dx, dy, radius, HidConstants.HAT_NEUTRAL)

    /** The held sector extends slightly past its edges. No timer delays a reversal or release. */
    fun hatFor(dx: Float, dy: Float, radius: Float, previous: Int): Int {
        val distance = hypot(dx.toDouble(), dy.toDouble())
        if (radius <= 0f || distance <= radius * DPAD_RELEASE) return HidConstants.HAT_NEUTRAL
        // Measured from straight up, turning clockwise: atan2's first argument is the sideways
        // component and its second is the upward one, which is why dy is negated.
        val degrees = (Math.toDegrees(atan2(dx.toDouble(), -dy.toDouble())) + 360.0) % 360.0
        if (previous in 0..7) {
            val offset = kotlin.math.abs(degrees - previous * 45.0)
            if (minOf(offset, 360.0 - offset) <= DPAD_HOLD_ANGLE) return previous
        }
        // The inner band can sustain the current direction, but cannot start another one.
        if (distance < radius * DPAD_DEAD_ZONE) return HidConstants.HAT_NEUTRAL
        // Each direction owns 45 degrees, centred on itself, so the boundary sits at 22.5.
        return ((degrees + 22.5) / 45.0).toInt() % 8
    }

    /** True when [hat] is one of the four diagonals rather than a cardinal direction. */
    fun isDiagonal(hat: Int): Boolean = hat == 1 || hat == 3 || hat == 5 || hat == 7

    // ------------------------------------------------------------- hit testing

    /**
     * How far outside its drawn edge a control still answers to a touch.
     *
     * Thumbs are imprecise and the drawn circle is smaller than the area a player aims at, so
     * a little generosity helps. It is also what makes overlap possible, which is why
     * [hitScore] exists rather than a plain "is it inside?" test.
     */
    const val HIT_SLOP = 1.15f

    /**
     * How close a touch is to a control, as a fraction of that control's reach.
     *
     * Zero at the centre, 1 at the edge of its slop, above 1 outside it. Dividing by the
     * control's own reach is the point: it lets a small button a thumb is sitting on beat a
     * large one whose outer edge happens to stretch over the same pixel.
     *
     * Selecting by this instead of by list order fixes a real failure. Controls used to be
     * matched with `firstOrNull`, and the sticks come before the face buttons, so a face button
     * dragged near a stick in the layout editor became impossible to press — drawn plainly on
     * screen, clearly being touched, and silently ignored.
     */
    fun hitScore(dx: Float, dy: Float, radius: Float): Float {
        if (radius <= 0f) return Float.MAX_VALUE
        return (hypot(dx.toDouble(), dy.toDouble()) / (radius * HIT_SLOP)).toFloat()
    }

    /** A small margin on the held key prevents chattering at the shared edge of two buttons. */
    fun faceScore(dx: Float, dy: Float, radius: Float, held: Boolean): Float =
        hitScore(dx, dy, radius) * if (held) 0.89f else 1f

    /** Whether a [hitScore] lands on the control at all. */
    fun isHit(score: Float): Boolean = score <= 1f

    /**
     * Whether two controls' touch areas intersect, so the layout editor can say so.
     *
     * Overlap is no longer fatal now that the nearest control wins, but it still means one of
     * the two is harder to hit than it looks, which is worth telling the user about.
     */
    fun overlaps(
        ax: Float, ay: Float, ar: Float,
        bx: Float, by: Float, br: Float,
    ): Boolean {
        if (ar <= 0f || br <= 0f) return false
        val gap = hypot((ax - bx).toDouble(), (ay - by).toDouble())
        return gap < (ar + br) * HIT_SLOP
    }

    // ------------------------------------------------------------------ sticks

    /** Fraction of a stick's radius the thumb can travel before the axis reads full scale. */
    const val STICK_TRAVEL = 0.82f

    /**
     * Fraction of that travel treated as centre.
     *
     * There was no dead zone at all, so a thumb resting on the stick produced a trickle of
     * small axis changes — drift in game, and a stream of reports the link did not need.
     * Output is rescaled across what remains, so leaving the dead zone starts from zero rather
     * than jumping.
     */
    const val STICK_DEAD_ZONE = 0.10f

    /**
     * Where a stick is pushed and what that should put in the report.
     *
     * [x] and [y] are 0..255 with 128 centred, matching the descriptor. [knobX] and [knobY] are
     * the drawn thumb position in pixels, clamped to the stick's travel — kept separate from
     * the axis values so the dead zone never makes the knob look stuck.
     */
    class StickReading {
        var x = CENTRE
        var y = CENTRE
        var knobX = 0f
        var knobY = 0f

        fun resetAxes() {
            x = CENTRE
            y = CENTRE
        }
    }

    class StickProfile(deadZone: Int, sensitivity: Int, curve: Int) {
        val dead = deadZone.coerceIn(0, 35) / 100f
        val gain = sensitivity.coerceIn(50, 150) / 100f
        val exponent = curve.coerceIn(50, 200) / 100f
    }

    private val linear = StickProfile((STICK_DEAD_ZONE * 100).toInt(), 100, 100)

    // Change the slope without clipping at high sensitivity or losing full travel at low.
    private fun response(value: Float, gain: Float): Float =
        gain * value / (1f + (gain - 1f) * value)

    fun stickReading(
        dx: Float, dy: Float, radius: Float,
        profile: StickProfile = linear,
        out: StickReading = StickReading()
    ): StickReading {
        val travel = radius * STICK_TRAVEL
        val distance = hypot(dx, dy)
        val scale = when {
            travel <= 0f -> 0f
            distance > travel -> travel / distance
            else -> 1f
        }
        out.knobX = dx * scale
        out.knobY = dy * scale
        val dead = travel * profile.dead
        if (travel <= 0f || distance <= dead) {
            out.resetAxes()
        } else {
            val radial = ((distance - dead) / (travel - dead)).coerceAtMost(1f)
            val shaped = response(radial, profile.gain).pow(profile.exponent)
            out.x = axisValue(dx / distance * shaped, out.x)
            out.y = axisValue(dy / distance * shaped, out.y)
        }
        return out
    }

    private fun axisValue(fraction: Float, previous: Int): Int {
        val raw = CENTRE + fraction * 127f
        val next = Math.round(raw).coerceIn(1, 255)
        // Prevent toggling around a rounding boundary without filtering fast motion.
        if (next == CENTRE || next == 1 || next == 255) return next
        return if (kotlin.math.abs(raw - previous) < .78f) previous else next
    }

    // ---------------------------------------------------------------- triggers

    /** How far the finger slides, in multiples of the button's radius, to ease a trigger off. */
    const val TRIGGER_TRAVEL = 2.5f

    const val PULL_TRAVEL = 3.8f

    /** Pull mode starts at rest. Tap mode starts at full pressure and eases off upwards. */
    fun triggerValue(
        dragY: Float, radius: Float,
        pull: Boolean = false, sensitivity: Int = 100, deadZone: Int = 0,
        available: Float = Float.MAX_VALUE
    ): Int {
        val travel = minOf(radius * (if (pull) PULL_TRAVEL else TRIGGER_TRAVEL), available)
        if (travel <= 0f) return if (pull) 0 else 255
        return triggerLevel((if (pull) dragY else -dragY) / travel, pull, sensitivity, deadZone)
    }

    internal fun triggerLevel(progress: Float, pull: Boolean, sensitivity: Int, deadZone: Int): Int {
        val dead = deadZone.coerceIn(0, 30) / 100f
        val t = ((progress - dead) / (1f - dead)).coerceIn(0f, 1f)
        // Blend smoothstep with linear travel so both ends stay precise without going flat.
        val shaped = if (pull) t * (0.45f + 0.55f * t * (3f - 2f * t)) else t
        val scaled = response(shaped, sensitivity.coerceIn(50, 200) / 100f)
        return Math.round(255f * (if (pull) scaled else 1f - scaled)).coerceIn(0, 255)
    }

    /** Separate press and release thresholds avoid rapid repeats near the switching point. */
    fun triggerPressed(value: Int, wasPressed: Boolean) = value >= if (wasPressed) 26 else 51

    // --------------------------------------------------- trigger size and spacing

    /**
     * The smallest comfortable touch target, in dp, from Android's accessibility guidance.
     *
     * The shoulders and triggers used to be sized purely as a fraction of the screen, with no
     * floor at all, so on a short screen or at a large display size they came out under this and
     * were genuinely awkward to hit. [triggerRadius] now treats it as a hard minimum.
     */
    const val MIN_TOUCH_TARGET_DP = 48f

    /**
     * Clear space kept between two neighbouring triggers, in dp.
     *
     * LT and LB were placed at fixed fractions of the screen width, which is independent of how
     * big they are — so making them any larger ran them into each other. Spacing them by their
     * own radius plus this gap means they cannot touch at any size.
     */
    const val TRIGGER_SPACING_DP = 14f

    /** Trigger radius as a fraction of the layout unit, before the minimum is applied. */
    const val TRIGGER_UNIT_FRACTION = 0.095f

    /** Radius for a shoulder or trigger: scales with the screen, never below the minimum. */
    fun triggerRadius(unit: Float, density: Float): Float {
        val floor = MIN_TOUCH_TARGET_DP * density / 2f
        return max(unit * TRIGGER_UNIT_FRACTION, floor)
    }

    /**
     * Centre-to-centre distance between two triggers side by side.
     *
     * Not just a visible gap: it is at least wide enough that their *touch* areas do not
     * intersect either. A control answers to a touch out to [HIT_SLOP] times its radius, so two
     * of them clear each other only from `2 * HIT_SLOP * radius` apart. At the old fixed
     * fractions LT and LB sat about 6dp apart on a phone — visibly separate, but with
     * overlapping touch areas, so one of the two was harder to hit than it looked. That is
     * exactly the complaint this answers, and [overlaps] agrees with it by construction.
     */
    fun triggerStep(radius: Float, density: Float): Float =
        radius * 2f + max(TRIGGER_SPACING_DP * density, radius * (HIT_SLOP - 1f) * 2f)

    /**
     * How far the outermost trigger's centre sits from its edge of the screen — far enough in
     * that the whole button is on screen with a margin, however large it has become.
     */
    fun triggerMargin(width: Float, radius: Float, density: Float): Float =
        max(radius + TRIGGER_SPACING_DP * density, width * 0.055f)

    // ------------------------------------------------------- shoulder "pill"

    /**
     * The PlayStation skin draws L1/L2/R1/R2 as a rounded bar rather than a circle, the way the
     * shoulder buttons on a real DualShock look. Only those four, and only on that skin.
     *
     * Both are multiples of the control's existing `radius`, which is deliberate: the radius
     * still governs layout, spacing and the resize slider, so nothing about where these buttons
     * sit or how big the user has made them changes — only how they are painted and, slightly,
     * where they can be tapped.
     *
     * [PILL_HALF_WIDTH] is held at or below [HIT_SLOP] so the bar can never grow into the gap
     * [triggerStep] keeps between two neighbouring triggers. Widening it past that would undo
     * the spacing fix that stopped LT and LB from touching.
     */
    const val PILL_HALF_WIDTH = 1.12f
    const val PILL_HALF_HEIGHT = 0.70f

    /**
     * Whether ([dx], [dy]) from the centre falls inside the drawn bar.
     *
     * A stadium: every point within [PILL_HALF_HEIGHT] of the horizontal segment through the
     * centre. Used **in addition to** the circular hit test, never instead of it — the union can
     * only ever make a button easier to hit, so the 48dp minimum target still holds.
     */
    fun pillContains(dx: Float, dy: Float, radius: Float): Boolean {
        val halfWidth = PILL_HALF_WIDTH * radius
        val halfHeight = PILL_HALF_HEIGHT * radius
        val flat = max(0f, halfWidth - halfHeight)
        val nearestX = dx.coerceIn(-flat, flat)
        return hypot((dx - nearestX).toDouble(), dy.toDouble()) <= halfHeight
    }

    private const val CENTRE = 128
}
