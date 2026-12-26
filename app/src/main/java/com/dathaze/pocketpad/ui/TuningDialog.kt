package com.dathaze.pocketpad.ui

import android.app.Activity
import android.content.SharedPreferences
import android.content.res.ColorStateList
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.text.Layout
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.LinearLayout
import android.widget.LinearLayout.LayoutParams
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.edit
import androidx.core.graphics.ColorUtils
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.dathaze.pocketpad.R
import kotlin.math.roundToInt

class TuningDialog(
    private val activity: Activity,
    private val prefs: SharedPreferences,
    private val applySettings: () -> Unit,
    private val onBack: () -> Unit
) {
    private val dialog = PanelDialog(activity)
    private val palette = PadTheme.current(activity)
    private var tuning = InputTuning.load(prefs)
    private val labels = intArrayOf(R.string.tab_left, R.string.tab_right, R.string.tab_triggers, R.string.tab_connect)
    private var page = 0
    private var wide = false
    private var twoColumns = false
    private var controlWidth = 0
    private var resetInHeader = false
    private val tabs = mutableListOf<Tab>()
    private lateinit var body: LinearLayout
    private lateinit var scroll: ScrollView

    private fun dp(value: Int) = (activity.resources.displayMetrics.density * value).roundToInt()

    private fun column() = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
    private fun row() = LinearLayout(activity).apply { gravity = Gravity.CENTER_VERTICAL }
    private fun shape(color: Int, radius: Int = 28) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(radius).toFloat()
    }

    private fun group(first: Boolean, last: Boolean) = GradientDrawable().apply {
        setColor(palette.raised)
        val top = dp(if (first) 24 else 7).toFloat()
        val bottom = dp(if (last) 24 else 7).toFloat()
        cornerRadii = floatArrayOf(top, top, top, top, bottom, bottom, bottom, bottom)
    }

    private fun View.action(ink: Int, activate: () -> Unit) {
        val ripple = ColorStateList.valueOf(ColorUtils.setAlphaComponent(ink, 43))
        background = RippleDrawable(ripple, background, null)
        isFocusable = true
        isSoundEffectsEnabled = false
        isHapticFeedbackEnabled = false
        setOnClickListener { activate() }
    }

    private fun TextView.style(size: Float, color: Int, weight: Int) {
        setTextSize(TypedValue.COMPLEX_UNIT_PX, PadTheme.size(activity, size))
        typeface = PadTheme.font(activity, weight)
        setTextColor(color)
        includeFontPadding = false
        isFallbackLineSpacing = true
        if (android.os.Build.VERSION.SDK_INT >= 29) {
            breakStrategy = android.graphics.text.LineBreaker.BREAK_STRATEGY_BALANCED
        }
        gravity = Gravity.CENTER_VERTICAL
    }

    private fun text(id: Int, size: Float, color: Int = palette.text, weight: Int = 550) =
        TextView(activity).apply {
            setText(id)
            style(size, color, weight)
        }

    private fun button(label: Int, filled: Boolean, click: () -> Unit): TextView {
        val ink = if (filled) palette.onPrimary else palette.primary
        return text(label, 17f, ink, 660).apply {
            gravity = Gravity.CENTER
            minHeight = dp(48)
            setPadding(dp(19), dp(6), dp(19), dp(6))
            background = shape(if (filled) palette.primary else palette.raised)
            action(ink, click)
        }
    }

    fun show() {
        dialog.setOnCancelListener { onBack() }
        buildPanel()
        dialog.show()
    }

    fun resize() {
        if (!dialog.isShowing) return
        buildPanel()
    }

    fun dismiss() = dialog.dismiss()

    private fun TextView.idealWidth(): Int =
        Layout.getDesiredWidth(text, paint).toInt() + paddingLeft + paddingRight + dp(2)

    private fun buildPanel() {
        val config = activity.resources.configuration
        val cutout = ViewCompat.getRootWindowInsets(activity.window.decorView)
            ?.getInsets(WindowInsetsCompat.Type.displayCutout())
        val side = if (config.screenWidthDp > config.screenHeightDp)
            maxOf(cutout?.left ?: 0, cutout?.right ?: 0) else 0
        val safeWidth = minOf(dp(config.screenWidthDp - 16),
            activity.resources.displayMetrics.widthPixels - dp(16) - 2 * side)
        wide = safeWidth >= dp(510) && config.screenWidthDp > config.screenHeightDp
        val width = minOf(safeWidth, dp(if (wide) 920 else 584)).coerceAtLeast(1)
        val maxHeight = when {
            wide -> 530
            config.fontScale > 1.1f -> 854
            else -> 746
        }
        val height = dp(minOf(maxHeight, config.screenHeightDp + if (wide) 6 else -18)).coerceAtLeast(1)
        val edge = dp(if (wide) 16 else 12)
        val usable = width - 2 * edge
        val panel = column().apply {
            background = shape(palette.surface)
            setPadding(edge, dp(10), edge, dp(12))
        }
        val header = row()
        header.addView(TuningGlyph(activity, TuningGlyph.BACK, palette.text).apply {
            contentDescription = activity.getString(R.string.tuning_back)
            background = shape(palette.raised)
            setPadding(dp(11), dp(11), dp(11), dp(11))
            action(palette.text) { dialog.cancel() }
        }, dp(48), dp(48))
        val title = text(R.string.action_tuning, 25f, weight = 690)
        val done = button(R.string.tuning_done, true, ::dismiss)
        val reset = button(R.string.tuning_reset, false, ::reset)
        val titleSpace = usable - dp(48 + 14 + 10) - done.idealWidth()
        resetInHeader = wide && titleSpace >= title.idealWidth() + reset.idealWidth() + dp(12)
        val titleBelow = titleSpace < title.idealWidth() * .60f
        header.addView(if (titleBelow) View(activity) else title, LayoutParams(0, WRAP_CONTENT, 1f).apply {
            marginStart = dp(14)
        })
        if (resetInHeader) header.addView(reset)
        header.addView(done, LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { marginStart = dp(10) })
        panel.addView(header, MATCH_PARENT, WRAP_CONTENT)

        body = column()
        scroll = ScrollView(activity).apply {
            isSoundEffectsEnabled = false
            isHapticFeedbackEnabled = false
            isVerticalScrollBarEnabled = true
            isFillViewport = wide
        }
        tabs.clear()
        if (wide) {
            val maxLabel = labels.maxOf { text(it, 19f, weight = 690).idealWidth() }
            val railWidth = maxOf(dp(if (width >= dp(755)) 180 else 150), maxLabel + dp(58))
                .coerceAtMost((usable * .33f).roundToInt())
            val icons = maxLabel + dp(48) <= railWidth
            controlWidth = usable - railWidth - dp(16)
            val rail = column()
            labels.indices.forEach { index ->
                val tab = Tab(index, icons)
                tabs.add(tab)
                rail.addView(tab, LayoutParams(MATCH_PARENT, WRAP_CONTENT, 1f).apply {
                    if (index > 0) topMargin = dp(4)
                })
            }
            val pane = row()
            pane.addView(ScrollView(activity).apply {
                isSoundEffectsEnabled = false
                isHapticFeedbackEnabled = false
                isFillViewport = true
                addView(rail, MATCH_PARENT, WRAP_CONTENT)
            }, railWidth, MATCH_PARENT)
            val stack = column()
            if (titleBelow) stack.addView(title, spacedTitle())
            stack.addView(body, LayoutParams(MATCH_PARENT, WRAP_CONTENT, 1f))
            scroll.addView(stack, MATCH_PARENT, WRAP_CONTENT)
            pane.addView(scroll, LayoutParams(0, MATCH_PARENT, 1f).apply { marginStart = dp(16) })
            panel.addView(pane, LayoutParams(MATCH_PARENT, 0, 1f).apply { topMargin = dp(12) })
        } else {
            // Narrow or enlarged text can use two rows. Scroll the tabs and content together
            // in that case, so the tabs never pin the controls below the bottom of the screen.
            controlWidth = usable
            val stack = column()
            if (titleBelow) stack.addView(title, spacedTitle())
            val sizes = labels.map { text(it, 17f, weight = 690).idealWidth() + dp(12) }
            val count = if (sizes.sum() + dp(12) <= usable) 4 else 2
            val tabGroup = column()
            for (indices in labels.indices.chunked(count)) {
                val line = row()
                indices.forEachIndexed { i, index ->
                    val tab = Tab(index, false)
                    tabs.add(tab)
                    val natural = if (count == 4 && sizes.max() * 4 + dp(12) > usable) sizes[index] else 0
                    line.addView(tab, LayoutParams(natural, MATCH_PARENT, 1f).apply {
                        if (i > 0) marginStart = dp(4)
                    })
                }
                tabGroup.addView(line, LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply {
                    if (indices.first() != 0) topMargin = dp(4)
                })
            }
            val pinned = count == 4 && !titleBelow && height >= dp(480)
            (if (pinned) panel else stack).addView(tabGroup,
                LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(12) })
            stack.addView(body, LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(12) })
            scroll.addView(stack, MATCH_PARENT, WRAP_CONTENT)
            panel.addView(scroll, LayoutParams(MATCH_PARENT, 0, 1f))
        }
        val labelWidth = (controlWidth - dp(1)) / 2 - dp(98)
        twoColumns = wide && labelWidth >= dp(148) && listOf(R.string.tuning_reconnect,
            R.string.tuning_background, R.string.tuning_screen, R.string.tuning_landscape).all {
            val label = text(it, 18f, weight = 570)
            label.measure(View.MeasureSpec.makeMeasureSpec(labelWidth, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))
            label.lineCount <= 2 && label.measuredHeight <= dp(48)
        }
        dialog.display(panel, width, height, palette.background)
        render()
    }

    private fun spacedTitle() = LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply {
        topMargin = dp(8)
        bottomMargin = dp(8)
    }

    private inner class Tab(private val index: Int, icons: Boolean) : LinearLayout(activity) {
        private val label = text(labels[index], if (wide) 19f else 17f)
        private val glyph = if (icons) TuningGlyph(activity, index, palette.primary) else null
        private val fill = GradientDrawable()
        private var amount = if (index == page) 1f else 0f
        private var motion: android.animation.ValueAnimator? = null

        init {
            isBaselineAligned = false
            gravity = Gravity.CENTER
            minimumHeight = dp(if (wide) 54 else 50)
            setPadding(dp(4), dp(6), dp(4), dp(6))
            background = fill
            contentDescription = activity.getString(labels[index])
            glyph?.let { addView(it, dp(26), dp(26)) }
            label.gravity = Gravity.CENTER
            if (icons) label.setPadding(dp(10), 0, 0, 0)
            addView(label)
            action(palette.primary) {
                if (index != page) {
                    val previous = page
                    page = index
                    tabs[previous].select(false)
                    select(true)
                    render(index > previous)
                }
            }
            select(index == page)
        }

        fun select(chosen: Boolean) {
            isSelected = chosen
            label.typeface = PadTheme.font(activity, if (chosen) 690 else 540)
            motion?.cancel()
            motion = tuningMotion(amount, if (chosen) 1f else 0f) { progress ->
                amount = progress
                fill.setColor(ColorUtils.blendARGB(palette.raised, palette.primary, progress))
                val resting = if (wide) 9 else 16
                fill.cornerRadius = dp(resting) + dp(31 - resting) * progress
                label.setTextColor(ColorUtils.blendARGB(palette.text, palette.onPrimary, progress))
                glyph?.tint(ColorUtils.blendARGB(palette.primary, palette.onPrimary, progress))
            }
        }

        override fun onDetachedFromWindow() {
            motion?.end()
            motion = null
            super.onDetachedFromWindow()
        }
    }

    private fun render(forward: Boolean? = null) {
        body.removeAllViews()
        scroll.scrollTo(0, 0)
        when (page) {
            0, 1 -> {
                val left = page == 0
                add(slider(R.string.tuning_dead, 0..35, if (left) tuning.leftDeadZone else tuning.rightDeadZone) {
                    save(if (left) tuning.copy(leftDeadZone = it) else tuning.copy(rightDeadZone = it))
                }, first = true)
                add(slider(R.string.tuning_gain, 50..150, if (left) tuning.leftSensitivity else tuning.rightSensitivity) {
                    save(if (left) tuning.copy(leftSensitivity = it) else tuning.copy(rightSensitivity = it))
                })
                add(slider(R.string.tuning_response, 50..200, if (left) tuning.leftCurve else tuning.rightCurve) {
                    save(if (left) tuning.copy(leftCurve = it) else tuning.copy(rightCurve = it))
                }, last = true)
                hint(R.string.stick_hint)
            }
            2 -> {
                add(toggle(R.string.tuning_race, tuning.analogTriggers) {
                    save(tuning.copy(analogTriggers = it))
                }, first = true)
                add(slider(R.string.tuning_gain, 50..200, tuning.triggerSensitivity) {
                    save(tuning.copy(triggerSensitivity = it))
                })
                add(slider(R.string.tuning_trigger_dead, 0..30, tuning.triggerDeadZone) {
                    save(tuning.copy(triggerDeadZone = it))
                }, last = true)
                hint(R.string.tuning_trigger_hint)
            }
            else -> {
                val options = listOf(
                    option(R.string.tuning_reconnect, AUTO),
                    option(R.string.tuning_background, BACKGROUND),
                    option(R.string.tuning_screen, SCREEN),
                    option(R.string.tuning_landscape, LANDSCAPE)
                )
                if (twoColumns) {
                    options.chunked(2).forEachIndexed { index, pair ->
                        add(row().apply {
                            addView(pair[0], LayoutParams(0, MATCH_PARENT, 1f))
                            addView(View(activity).apply { setBackgroundColor(palette.outline) }, dp(1), dp(30))
                            addView(pair[1], LayoutParams(0, MATCH_PARENT, 1f))
                            minimumHeight = dp(68)
                        }, first = index == 0)
                    }
                } else options.forEachIndexed { i, view -> add(view, first = i == 0) }
                add(slider(R.string.tuning_opacity, 30..100, tuning.opacity) {
                    save(tuning.copy(opacity = it))
                }, last = true)
                hint(R.string.tuning_general_hint)
            }
        }
        if (!resetInHeader) body.addView(button(R.string.tuning_reset, false, ::reset),
            LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { gravity = Gravity.CENTER_HORIZONTAL; topMargin = dp(12) })

        if (forward != null) body.enterPage(forward)
    }

    private fun add(view: View, first: Boolean = false, last: Boolean = false) {
        val bg = group(first, last)
        view.background = if (view.isClickable) {
            RippleDrawable(ColorStateList.valueOf(ColorUtils.setAlphaComponent(palette.primary, 48)), bg, null)
        } else bg
        body.addView(view, LayoutParams(MATCH_PARENT, WRAP_CONTENT, if (wide) 1f else 0f).apply {
            if (!first) topMargin = dp(4)
        })
    }

    private fun save(settings: InputTuning) {
        tuning = settings
        tuning.save(prefs)
        applySettings()
    }

    private fun reset() {
        val d = InputTuning()
        save(when (page) {
            0 -> tuning.copy(leftDeadZone = d.leftDeadZone, leftSensitivity = d.leftSensitivity, leftCurve = d.leftCurve)
            1 -> tuning.copy(rightDeadZone = d.rightDeadZone, rightSensitivity = d.rightSensitivity, rightCurve = d.rightCurve)
            2 -> tuning.copy(triggerSensitivity = d.triggerSensitivity, triggerDeadZone = d.triggerDeadZone,
                analogTriggers = d.analogTriggers)
            else -> {
                prefs.edit { remove(AUTO); remove(BACKGROUND); remove(SCREEN); remove(LANDSCAPE) }
                tuning.copy(opacity = d.opacity)
            }
        })
        render()
        Toast.makeText(activity, R.string.tuning_saved, Toast.LENGTH_SHORT).show()
    }

    private fun hint(label: Int) {
        body.addView(text(label, 15f, palette.muted, 460).apply {
            setPadding(dp(10), dp(if (wide) 5 else 15), dp(10), dp(1))
            setLineSpacing(0f, 1.1f)
        }, MATCH_PARENT, WRAP_CONTENT)
    }

    private fun option(label: Int, key: String) = toggle(label, prefs.getBoolean(key, true)) {
        prefs.edit { putBoolean(key, it) }
        applySettings()
    }

    private fun toggle(label: Int, initial: Boolean, change: (Boolean) -> Unit) =
        TuningSwitch(activity, palette, initial, change).apply {
            setText(label)
            style(18f, palette.text, 570)
            minHeight = dp(if (wide && !twoColumns) 50 else 60)
            setPadding(dp(18), dp(10), dp(80), dp(10))
        }

    private fun slider(label: Int, range: IntRange, value: Int, change: (Int) -> Unit): View {
        val block = column().apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(18), dp(if (wide) 3 else 13), dp(18), dp(if (wide) 0 else 6))
        }
        val line = row()
        val name = text(label, 18f, weight = 570)
        val number = TextView(activity).apply {
            style(21f, palette.primary, 710)
            text = activity.getString(R.string.tuning_percent, value)
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        val maxValue = Layout.getDesiredWidth(activity.getString(R.string.tuning_percent, range.last), number.paint)
        if (name.idealWidth() + maxValue + dp(48) > controlWidth) {
            block.addView(name)
            block.addView(number, LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { gravity = Gravity.END })
        } else {
            line.addView(name, LayoutParams(0, WRAP_CONTENT, 1f))
            line.addView(number)
            block.addView(line)
        }
        block.addView(TuningSlider(activity, palette).apply {
            contentDescription = activity.getString(label)
            min = range.first
            max = range.last
            progress = value
            ViewCompat.setStateDescription(this, number.text)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                private var dragging = false
                override fun onProgressChanged(bar: SeekBar, p: Int, fromUser: Boolean) {
                    number.text = activity.getString(R.string.tuning_percent, p)
                    ViewCompat.setStateDescription(bar, number.text)
                    bar.invalidate()
                    if (fromUser && !dragging) change(p)
                }
                override fun onStartTrackingTouch(bar: SeekBar) { dragging = true }
                override fun onStopTrackingTouch(bar: SeekBar) {
                    dragging = false
                    change(bar.progress)
                }
            })
        }, MATCH_PARENT, dp(48))
        return block
    }

    companion object {
        const val AUTO = "auto_reconnect"
        const val BACKGROUND = "keep_connected"
        const val SCREEN = "keep_screen_on"
        const val LANDSCAPE = "prefer_landscape"
    }
}
