package com.dathaze.pocketpad.ui

import android.animation.ValueAnimator
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Paint
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.LinearLayout
import android.widget.LinearLayout.LayoutParams
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.core.view.isEmpty
import androidx.core.view.isNotEmpty
import com.dathaze.pocketpad.R
import com.dathaze.pocketpad.ui.Haptics.Level
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sin

internal class HapticPanel(
    private val activity: Activity,
    private val motor: Haptics,
    private val clicks: PadClicks,
    private val back: () -> Unit,
    private val save: (Level, Boolean) -> Unit
) {
    private val dialog = PanelDialog(activity)
    private val p = PadTheme.current(activity)
    private val options = linkedMapOf<Level, TextView>()
    private val volumes = linkedMapOf<ClickVolume, TextView>()
    private lateinit var sample: VibrationSample
    private lateinit var stops: TuningSwitch
    private lateinit var note: TextView
    private lateinit var warning: LinearLayout
    private val names = mapOf(Level.OFF to R.string.haptics_off, Level.LIGHT to R.string.haptics_light,
        Level.MEDIUM to R.string.haptics_medium, Level.STRONG to R.string.haptics_strong)

    private val sounds = mapOf(ClickVolume.OFF to R.string.haptics_off, ClickVolume.SOFT to R.string.click_soft,
        ClickVolume.NORMAL to R.string.click_normal, ClickVolume.LOUD to R.string.click_loud)

    private fun dp(d: Int) = activity.px(d)
    private fun row() = LinearLayout(activity).apply { isBaselineAligned = false; gravity = Gravity.CENTER_VERTICAL }
    private fun column() = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
    private fun label(textId: Int, size: Int, ink: Int, weight: Int = 600) = TextView(activity).apply {
        setText(textId)
        padType(size, weight, ink)
    }

    fun show() {
        dialog.setOnCancelListener { back() }
        render()
        dialog.show()
    }

    fun resize() { if (dialog.isShowing) render() }
    fun dismiss() = dialog.dismiss()

    private fun render() {
        options.clear()
        volumes.clear()
        val config = activity.resources.configuration
        val wide = config.screenWidthDp >= 680 && config.screenWidthDp > config.screenHeightDp
        val width = minOf(config.screenWidthDp - 22, if (wide) 892 else 520).coerceAtLeast(1)
        val height = minOf(config.screenHeightDp - 20, if (wide) 388 else 600).coerceAtLeast(1)
        val panel = column().apply {
            background = activity.roundFill(p.surface, 30)
            setPadding(dp(14), dp(12), dp(14), dp(14))
        }
        val header = row()
        header.addView(TuningGlyph(activity, TuningGlyph.BACK, p.text).apply {
            contentDescription = activity.getString(R.string.tuning_back)
            setPadding(dp(11), dp(11), dp(11), dp(11))
            tapFill(p.raised, p.text, 24)
            silentAction { dialog.cancel() }
        }, dp(48), dp(48))
        header.addView(label(R.string.action_haptics, if (wide) 25 else 22, p.text, 700),
            LayoutParams(0, WRAP_CONTENT, 1f).apply { marginStart = dp(12) })
        header.addView(label(R.string.sheet_done, 17, p.onPrimary).apply {
            minHeight = dp(48)
            gravity = Gravity.CENTER
            setPadding(dp(18), 0, dp(18), 0)
            tapFill(p.primary, p.onPrimary, 25)
            silentAction { dismiss() }
        })
        panel.addView(header)
        val area = if (wide) row().apply { gravity = Gravity.TOP } else column()
        val scroller = ScrollView(activity).apply {
            isFillViewport = true
            addView(area, MATCH_PARENT, WRAP_CONTENT)
        }
        panel.addView(scroller, LayoutParams(MATCH_PARENT, 0, 1f).apply { topMargin = dp(12) })

        sample = VibrationSample(activity)
        val summary = column().apply {
            gravity = Gravity.CENTER
            setPadding(dp(14), dp(12), dp(14), dp(12))
            background = activity.roundFill(p.highest, 24)
            addView(sample, MATCH_PARENT, dp(if (wide) 100 else 52))
            addView(label(R.string.feedback_scope, 17, p.primary, 620).apply { gravity = Gravity.CENTER })
        }
        val side = if (wide) (width * .27f).toInt() else 0
        area.addView(summary, if (wide) LayoutParams(dp(side), MATCH_PARENT)
            else LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        val controls = column()
        area.addView(controls, if (wide) LayoutParams(0, WRAP_CONTENT, 1f).apply { marginStart = dp(12) }
            else LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(12) })
        val widestOption = (sounds.values + names.values).maxOf { textWidth(it, 17) } + dp(12)
        val heading = maxOf(textWidth(R.string.click_volume, 18), textWidth(R.string.haptics_strength, 18)) + dp(26)
        val space = dp(width - side - if (wide) 112 else 64)
        val inline = wide && space >= heading + 4 * widestOption
        val across = if (space >= 4 * widestOption) 4 else 2
        fun <T> group(title: Int, labels: Map<T, Int>, views: MutableMap<T, TextView>, select: (T) -> Unit) {
            val first = controls.isEmpty()
            val card = if (inline) row() else column()
            card.background = activity.roundFill(p.raised, if (first) 24 else 7, 7)
            card.setPadding(dp(8), dp(8), dp(8), dp(8))
            controls.addView(card, LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply {
                if (!first) topMargin = dp(4)
            })
            val caption = label(title, 18, p.text).apply {
                setPadding(dp(8), 0, 0, if (inline) 0 else dp(8))
            }
            card.addView(caption, if (inline) heading else MATCH_PARENT, WRAP_CONTENT)
            for ((index, items) in labels.entries.chunked(across).withIndex()) {
                val line = row()
                card.addView(line, if (inline) LayoutParams(0, WRAP_CONTENT, 1f)
                    else LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { if (index > 0) topMargin = dp(4) })
                for ((value, id) in items) {
                    val option = label(id, 17, p.text).apply {
                        gravity = Gravity.CENTER
                        minHeight = dp(48)
                        contentDescription = "${caption.text} ${text}"
                        silentAction { select(value) }
                    }
                    views[value] = option
                    line.addView(option, LayoutParams(0, MATCH_PARENT, 1f).apply {
                        if (line.isNotEmpty()) marginStart = dp(4)
                    })
                }
            }
        }
        group(R.string.click_volume, sounds, volumes) { value ->
            clicks.volume = value
            bind()
            sample.pulse()
        }
        group(R.string.haptics_strength, names, options) { level ->
            motor.level = level
            save(level, motor.stopsEnabled)
            bind()
            sample.pulse()
        }
        stops = TuningSwitch(activity, p, motor.stopsEnabled) { on ->
            motor.stopsEnabled = on
            save(motor.level, on)
        }.apply {
            setText(R.string.haptics_stops)
            padType(18, 570, p.text)
            gravity = Gravity.CENTER_VERTICAL
            minHeight = dp(62)
            setPadding(dp(18), dp(10), dp(86), dp(10))
            tapFill(p.raised, p.primary, 7, 24)
        }
        controls.addView(stops, LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(4) })
        warning = if (wide && config.fontScale <= 1.2f) row() else column()
        note = label(R.string.haptics_note, 15, p.muted, 500).apply {
            setPadding(dp(8), dp(6), dp(8), dp(6))
        }
        warning.addView(note, if (warning.orientation == LinearLayout.HORIZONTAL)
            LayoutParams(0, WRAP_CONTENT, 1f) else LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        warning.addView(label(R.string.haptics_system_action, 16, p.primary).apply {
            gravity = Gravity.CENTER
            minHeight = dp(48)
            setPadding(dp(12), 0, dp(12), 0)
            tapFill(p.raised, p.primary, 24)
            silentAction {
                try {
                    activity.startActivity(Intent(Settings.ACTION_SOUND_SETTINGS))
                } catch (_: ActivityNotFoundException) {
                    Toast.makeText(activity, R.string.haptics_system_missing, Toast.LENGTH_LONG).show()
                }
            }
        })
        controls.addView(warning, LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(6) })
        bind()
        dialog.display(panel, dp(width), dp(height), p.background)
    }

    private fun textWidth(id: Int, sp: Int): Int {
        val probe = label(id, sp, p.text, 700)
        return probe.paint.measureText(probe.text.toString()).toInt()
    }

    private fun <T> choose(buttons: Map<T, TextView>, current: T) {
        for ((level, option) in buttons) {
            val selected = level == current
            val ink = if (selected) p.onPrimary else p.text
            option.isSelected = selected
            option.padType(17, if (selected) 700 else 550, ink)
            option.tapFill(if (selected) p.primary else p.highest, ink, if (selected) 26 else 14)
        }
    }

    private fun bind() {
        choose(volumes, clicks.volume)
        choose(options, motor.level)
        val enabled = motor.level != Level.OFF && motor.available
        stops.isEnabled = enabled
        stops.alpha = if (enabled) 1f else .45f
        sample.level = maxOf(if (enabled) motor.level.ordinal else 0, clicks.volume.ordinal)
        val disabled = !motor.enabledBySystem
        note.setText(when {
            !enabled && clicks.volume == ClickVolume.OFF -> R.string.feedback_disabled
            !motor.available -> R.string.haptics_no_motor
            !enabled -> R.string.haptics_off_note
            disabled -> R.string.haptics_system_off
            else -> R.string.haptics_note
        })
        warning.getChildAt(1).visibility = if (enabled && disabled) View.VISIBLE else View.GONE
    }
}

private class VibrationSample(context: Context) : View(context) {
    private val ink = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = PadTheme.current(context).primary
        strokeCap = Paint.Cap.ROUND
    }
    var level = 0
        set(value) { field = value; invalidate() }
    private var move: ValueAnimator? = null
    private var pulse = 0f
    fun pulse() {
        move?.cancel()
        if (ValueAnimator.areAnimatorsEnabled()) {
            move = ValueAnimator.ofFloat(0f, 1f, .2f, .68f, 0f).apply {
                duration = 350
                addUpdateListener { pulse = it.animatedValue as Float; invalidate() }
                start()
            }
        }
    }

    override fun onDetachedFromWindow() {
        move?.cancel()
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        val step = width / 24f
        val middle = height * .5f
        ink.strokeWidth = minOf(step * .56f, context.px(5).toFloat())
        for (i in -10..10) {
            val x = width / 2f + i * step
            val envelope = (.28f + .72f * abs(sin(i * .64f + 1.55f))) * exp(-i * i * .026f)
            val h = maxOf(1f, middle * envelope * level * (.22f + .065f * pulse))
            canvas.drawLine(x, middle - h, x, middle + h, ink)
        }
    }
}
