package com.dathaze.pocketpad.ui

import android.content.Context
import android.media.AudioAttributes
import android.os.Build
import android.os.SystemClock
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.Settings
import androidx.annotation.RequiresApi

/** Local touch and mechanical feedback. No game or Bluetooth state is needed. */
class Haptics(context: Context) {

    enum class Level { OFF, LIGHT, MEDIUM, STRONG }

    var level = Level.MEDIUM
    var stopsEnabled = true

    private val resolver = context.contentResolver
    private val vibrator: Vibrator? = try {
        val device = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            context.getSystemService(VibratorManager::class.java)?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Vibrator::class.java)
        }
        device?.takeIf { it.hasVibrator() }
    } catch (_: RuntimeException) {
        null
    }

    val available: Boolean get() = vibrator != null

    /** Advisory on Android 13+, where each vibration usage has its own system setting. */
    @Suppress("DEPRECATION")
    val enabledBySystem: Boolean
        get() = try {
            Settings.System.getInt(resolver, Settings.System.HAPTIC_FEEDBACK_ENABLED, 1) != 0
        } catch (_: SecurityException) {
            false
        }

    private val cadence = HapticCadence()
    private val effects = vibrator?.let { device ->
        val adjustable = try {
            device.hasAmplitudeControl()
        } catch (_: RuntimeException) {
            false
        }
        Pulse.entries.map { pulse ->
            VibrationEffect.createOneShot(
                pulse.durationMs,
                if (adjustable) pulse.strength else VibrationEffect.DEFAULT_AMPLITUDE
            )
        }
    }

    private val touchAudio = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
        .build()

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private object Usage {
        val touch = VibrationAttributes.createForUsage(VibrationAttributes.USAGE_TOUCH)
        val mechanical = VibrationAttributes.createForUsage(VibrationAttributes.USAGE_PHYSICAL_EMULATION)
    }

    fun press() = play(Cue.PRESS)

    @Suppress("DEPRECATION")
    internal fun play(cue: Cue) {
        if (cue == Cue.STOP && !stopsEnabled) return
        val motor = vibrator ?: return
        val pulse = cue.pulse(level) ?: return
        val effect = effects?.get(pulse.ordinal) ?: return
        if (!cadence.allow(cue, SystemClock.uptimeMillis())) return
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                // Android applies the user's intensity and mute setting separately for each usage.
                motor.vibrate(effect, if (cue.mechanical) Usage.mechanical else Usage.touch)
            } else if (enabledBySystem) {
                motor.vibrate(effect, touchAudio)
            }
        } catch (_: RuntimeException) {
            // A missing or unavailable vibrator must never interrupt finger tracking.
        }
    }
}

/** Different durations preserve the steps even on motors without amplitude control. */
internal enum class Pulse(val durationMs: Long, val strength: Int) {
    SOFT(6, 55), LIGHT(9, 92), MEDIUM(13, 146), FIRM(17, 205), STRONG(22, 255)
}

internal enum class Cue {
    TICK, PRESS, DIRECTION, PAD_KEY, STOP;

    val mechanical get() = this == PAD_KEY || this == DIRECTION || this == STOP

    fun merge(previous: Cue?, stopsEnabled: Boolean): Cue? {
        if (this == STOP && !stopsEnabled) return previous
        return if (previous == null || ordinal > previous.ordinal) this else previous
    }

    fun pulse(level: Haptics.Level): Pulse? = when (level) {
        Haptics.Level.OFF -> null
        Haptics.Level.LIGHT -> when (this) {
            TICK -> Pulse.SOFT
            PRESS, DIRECTION -> Pulse.LIGHT
            PAD_KEY, STOP -> Pulse.MEDIUM
        }
        Haptics.Level.MEDIUM -> when (this) {
            TICK -> Pulse.LIGHT
            PRESS, DIRECTION -> Pulse.MEDIUM
            PAD_KEY, STOP -> Pulse.FIRM
        }
        Haptics.Level.STRONG -> when (this) {
            TICK -> Pulse.MEDIUM
            PRESS, DIRECTION -> Pulse.FIRM
            PAD_KEY, STOP -> Pulse.STRONG
        }
    }
}

internal class HapticCadence {
    private var lastTouch = -1000L
    private var lastStop = -1000L
    private var lastKey = -1000L

    fun allow(cue: Cue, now: Long): Boolean {
        // A system-muted tap must not consume the next physical limit event.
        if (cue == Cue.STOP) {
            if (now - lastStop < 80L) return false
            lastStop = now
        } else if (cue.mechanical) {
            val spacing = if (cue == Cue.DIRECTION) 35L else 24L
            if (now - maxOf(lastKey, lastStop) < spacing) return false
            lastKey = now
        } else {
            val spacing = if (cue == Cue.PRESS) 28L else 64L
            if (now - maxOf(lastTouch, lastStop, lastKey) < spacing) return false
            lastTouch = now
        }
        return true
    }
}

/** One latch per finger-controlled axis. A little jitter along the rim never re-arms it. */
internal class TravelLimit {
    private var atEnd = false

    fun reset() { atEnd = false }

    fun trigger(value: Int): Boolean = update(value >= 255, value <= 217)

    fun stick(x: Float, y: Float, radius: Float): Boolean {
        val travel = radius * ControlGeometry.STICK_TRAVEL
        val distanceSquared = x * x + y * y
        val full = travel * travel
        return update(travel > 0f && distanceSquared >= full * 0.999f, distanceSquared <= full * 0.85f * 0.85f)
    }

    private fun update(reached: Boolean, withdrew: Boolean): Boolean {
        if (withdrew) atEnd = false
        if (atEnd || !reached) return false
        atEnd = true
        return true
    }
}
