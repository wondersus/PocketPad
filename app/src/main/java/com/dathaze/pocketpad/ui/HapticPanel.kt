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
        val space = activity.panelSpace()
        val landscape = space.width > space.height
        val width = (space.width - 16).coerceIn(1, if (landscape || space.width >= 760) 928 else 564)
        val height = (space.height - 16).coerceIn(1, if (landscape) 492 else 680)
        val compact = height < 356 || width < 350
        val inset = dp(if (compact) 8 else 14)
        val gap = dp(if (compact) 8 else 12)
        val inner = (dp(width) - 2 * inset).coerceAtLeast(1)
        val cardInset = dp(if (compact) 6 else 8)
        val widestOption = (sounds.values + names.values).maxOf { textWidth(it, 17) } + dp(12)
        val heading = maxOf(textWidth(R.string.click_volume, 18), textWidth(R.string.haptics_strength, 18)) + dp(20)

        // Keep room for two options beside one another before giving the waveform its own pane.
        val minControls = maxOf(dp(300), 2 * widestOption + dp(4) + 2 * cardInset)
        val sideRoom = inner - gap - minControls
        val wide = width >= 560 && (landscape || width >= 740) && sideRoom >= dp(146)
        val side = if (wide) (inner * .25f).toInt().coerceIn(dp(146), minOf(dp(228), sideRoom)) else 0
        val controlsWidth = if (wide) inner - gap - side else inner
        val optionsWidth = controlsWidth - 2 * cardInset
        val four = 4 * widestOption + 3 * dp(4)
        val inline = (landscape || wide || height < 500) && optionsWidth >= heading + four
        val across = when {
            optionsWidth >= four -> 4
            optionsWidth >= 2 * widestOption + dp(4) -> 2
            else -> 1
        }

        val panel = column().apply {
            background = activity.roundFill(p.surface, 30)
            setPadding(inset, inset, inset, inset)
        }
        val header = row()
        header.addView(TuningGlyph(activity, TuningGlyph.BACK, p.text).apply {
            contentDescription = activity.getString(R.string.tuning_back)
            setPadding(dp(11), dp(11), dp(11), dp(11))
            tapFill(p.raised, p.text, 24)
            silentAction { dialog.cancel() }
        }, dp(48), dp(48))
        val done = label(R.string.sheet_done, 17, p.onPrimary).apply {
            minHeight = dp(48)
            gravity = Gravity.CENTER
            setPadding(dp(if (compact) 12 else 18), 0, dp(if (compact) 12 else 18), 0)
            tapFill(p.primary, p.onPrimary, 25)
            silentAction { dismiss() }
        }
        val title = label(R.string.action_haptics, if (wide) 25 else 22, p.text, 700)
        done.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED)
        val titleWidth = (inner - dp(48) - 2 * gap - done.measuredWidth).coerceAtLeast(1)
        title.measure(View.MeasureSpec.makeMeasureSpec(titleWidth, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.UNSPECIFIED)
        val separateTitle = titleWidth < dp(98) || title.measuredHeight > dp(62)
        val titleHeight = if (separateTitle) 0 else WRAP_CONTENT
        header.addView(if (separateTitle) View(activity) else title, LayoutParams(0, titleHeight, 1f).apply {
            marginStart = gap
            marginEnd = gap
        })
        header.addView(done)
        panel.addView(header, MATCH_PARENT, WRAP_CONTENT)
        val area = if (wide) row().apply { gravity = Gravity.TOP } else column()
        val body = if (!separateTitle) area else column().apply {
            addView(title, LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { bottomMargin = gap })
            addView(area, MATCH_PARENT, WRAP_CONTENT)
        }
        val scroller = ScrollView(activity).apply {
            isFillViewport = true
            addView(body, MATCH_PARENT, WRAP_CONTENT)
        }
        panel.addView(scroller, LayoutParams(MATCH_PARENT, 0, 1f).apply { topMargin = gap })

        sample = VibrationSample(activity)
        val banner = !wide && height < 500 && inner >= textWidth(R.string.feedback_scope, 17) + dp(120)
        val summary = (if (banner) row() else column()).apply {
            gravity = Gravity.CENTER
            setPadding(gap, gap, gap, gap)
            background = activity.roundFill(p.highest, 24)
            val waveform = when {
                banner -> LayoutParams(0, dp(38), 1f).apply { marginEnd = gap }
                wide -> LayoutParams(MATCH_PARENT, dp(if (compact) 72 else 100))
                else -> LayoutParams(MATCH_PARENT, dp(if (compact) 38 else 52))
            }
            addView(sample, waveform)
            addView(label(R.string.feedback_scope, 17, p.primary, 620).apply { gravity = Gravity.CENTER })
        }
        area.addView(summary, if (wide) LayoutParams(side, MATCH_PARENT)
            else LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        val controls = column()
        area.addView(controls, if (wide) LayoutParams(0, WRAP_CONTENT, 1f).apply { marginStart = gap }
            else LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = gap })

        fun <T> group(title: Int, labels: Map<T, Int>, views: MutableMap<T, TextView>, select: (T) -> Unit) {
            val first = controls.isEmpty()
            val card = if (inline) row() else column()
            card.background = activity.roundFill(p.raised, if (first) 24 else 7, 7)
            card.setPadding(cardInset, cardInset, cardInset, cardInset)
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
            minHeight = dp(if (compact) 52 else 62)
            setPadding(dp(if (compact) 12 else 18), dp(8), dp(82), dp(8))
            tapFill(p.raised, p.primary, 7, 24)
        }
        controls.addView(stops, LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(4) })
        val actionWidth = textWidth(R.string.haptics_system_action, 16) + dp(24)
        warning = if (controlsWidth >= actionWidth + dp(214)) row() else column()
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
        }, if (warning.orientation == LinearLayout.HORIZONTAL) WRAP_CONTENT else MATCH_PARENT, WRAP_CONTENT)
        controls.addView(warning, LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(4) })
        bind()
        // Compact the window around the controls on tall displays. On short displays the
        // scrollable body takes the space remaining below the navigation buttons.
        panel.measure(View.MeasureSpec.makeMeasureSpec(dp(width), View.MeasureSpec.EXACTLY),
            View.MeasureSpec.UNSPECIFIED)
        val naturalHeight = panel.measuredHeight + if (warning.orientation == LinearLayout.VERTICAL) dp(24) else 0
        dialog.display(panel, dp(width), minOf(dp(height), naturalHeight), p.background)
    }

    private fun textWidth(id: Int, sp: Int): Int {
        val probe = label(id, sp, p.text, 700)
        return kotlin.math.ceil(probe.paint.measureText(probe.text.toString())).toInt()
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
            disabled && android.os.Build.VERSION.SDK_INT < 33 -> R.string.haptics_touch_off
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
