package com.dathaze.pocketpad.ui

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import android.os.SystemClock
import androidx.core.content.edit
import com.dathaze.pocketpad.R
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2

internal enum class PadClick(val raw: Int, val gain: Float, val spacingMs: Int) {
    TICK(R.raw.click_tick, .84f, 42),
    KEY(R.raw.click_key, 1f, 27),
    STOP(R.raw.click_stop, .98f, 58)
}

internal enum class ClickVolume(val gain: Float) {
    OFF(0f), SOFT(.32f), NORMAL(.62f), LOUD(.94f);

    companion object {
        fun saved(name: String?) = entries.firstOrNull { it.name == name } ?: NORMAL
    }
}

internal class ClickRhythm {
    private var last = -1000L
    private var previous: PadClick? = null

    fun accept(sound: PadClick, now: Long): Boolean {
        val gap = if (previous == sound) sound.spacingMs else 24
        if (now - last < gap) return false
        last = now
        previous = sound
        return true
    }
}

/** Twelve detents per turn, relative to where this thumb first pushed the stick. */
internal class StickClicks {
    private var anchor = Double.NaN

    fun reset() { anchor = Double.NaN }

    fun move(x: Float, y: Float, travel: Float): Boolean {
        val inner = travel * .35f
        if (travel <= 0f || x * x + y * y < inner * inner) {
            reset()
            return false
        }
        val angle = atan2(y.toDouble(), x.toDouble())
        if (anchor.isNaN()) {
            anchor = angle
            return false
        }
        // Choose the shortest turn across the -π/π seam. Retain fractional progress
        // so a smooth circle gives the same number of ticks at any input sample rate.
        val turn = Math.IEEEremainder(angle - anchor, 2 * PI)
        val steps = ((abs(turn) + 1e-6) / STEP).toInt()
        if (steps == 0) return false
        anchor = angle - (turn - Math.copySign(steps * STEP, turn))
        return true
    }

    private companion object {
        const val STEP = PI / 6.0
    }
}

internal class PadClicks(private val app: Context) {
    private val prefs = app.getSharedPreferences("pad_feedback", Context.MODE_PRIVATE)
    private val samples = IntArray(PadClick.entries.size)
    private val ready = BooleanArray(samples.size)
    private val pace = ClickRhythm()
    private var pool: SoundPool? = null

    var volume = ClickVolume.saved(prefs.getString("volume", null))
        set(value) {
            field = value
            prefs.edit { putString("volume", value.name) }
        }

    fun open() {
        if (pool != null) return
        val attributes = AudioAttributes.Builder()
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
            .build()
        try {
            val engine = SoundPool.Builder().setMaxStreams(3).setAudioAttributes(attributes).build()
            pool = engine
            engine.setOnLoadCompleteListener { source, id, result ->
                if (source === pool && result == 0) {
                    val index = samples.indexOf(id)
                    if (index >= 0) ready[index] = true
                }
            }
            for (sound in PadClick.entries) samples[sound.ordinal] = engine.load(app, sound.raw, 1)
        } catch (_: RuntimeException) {
            close()
        }
    }

    fun play(cue: PadClick) {
        val engine = pool ?: return
        if (volume == ClickVolume.OFF || !ready[cue.ordinal]) return
        if (!pace.accept(cue, SystemClock.uptimeMillis())) return
        val gain = volume.gain * cue.gain
        engine.play(samples[cue.ordinal], gain, gain, 1, 0, 1f)
    }

    fun close() {
        val old = pool
        pool = null
        old?.setOnLoadCompleteListener(null)
        old?.release()
        ready.fill(false)
        samples.fill(0)
    }
}
