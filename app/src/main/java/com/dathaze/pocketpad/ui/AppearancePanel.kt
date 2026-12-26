package com.dathaze.pocketpad.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.view.Gravity
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.LinearLayout
import android.widget.LinearLayout.LayoutParams
import android.widget.SeekBar
import android.widget.TextView
import androidx.core.graphics.ColorUtils
import com.dathaze.pocketpad.R

internal class AppearancePanel(
    private val root: SettingsListView,
    private val widthDp: Int,
    private val preview: (Boolean) -> Unit,
    private val refresh: () -> Unit,
    private val onDim: (Int) -> Unit
) {
    private val context = root.context
    private val palette = PadTheme.current(context)
    private val tone = PadTheme.tone(context)
    private val pattern = PadTheme.backdrop(context)

    private fun dp(size: Int) = context.px(size)

    fun show(photoLabel: Int, openPhoto: () -> Unit) {
        heading(R.string.appearance_tone, true)
        val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = PadTheme.font(context, 700)
            textSize = PadTheme.size(context, 16f)
        }
        val widest = PadTone.entries.maxOf { text.measureText(context.getString(it.title)) }
        val labelWidth = kotlin.math.ceil(widest / context.resources.displayMetrics.density).toInt()
        val choices = PadTone.entries.iterator()
        SettingsColumns.swatches(widthDp, context.resources.configuration.fontScale, labelWidth).forEach { count ->
            val row = horizontal()
            repeat(count) {
                val choice = choices.next()
                val title = choice.title
                val option = Option(context, palette, title, tone == choice, choice.palette, null)
                row.addView(option, equalCell())
                option.silentAction {
                    if (choice != tone || (choice.initialBackdrop != null && choice.initialBackdrop != pattern)) {
                        PadTheme.setTone(context, choice)
                        refresh()
                    }
                }
            }
        }
        val header = heading(R.string.appearance_pattern)
        header.addView(TextView(context).apply {
            setText(photoLabel)
            val chosen = pattern == Backdrop.PHOTO
            val ink = if (chosen) palette.onPrimary else palette.primary
            padType(16, 600, ink)
            minHeight = dp(48)
            gravity = Gravity.CENTER
            setPadding(dp(14), 0, dp(14), 0)
            tapFill(if (chosen) palette.primary else palette.raised, ink, 24)
            val icon = androidx.appcompat.content.res.AppCompatResources.getDrawable(context, R.drawable.ic_pp_background)?.mutate()
            icon?.setBounds(0, 0, dp(20), dp(20))
            icon?.setTint(ink)
            compoundDrawablePadding = dp(6)
            setCompoundDrawablesRelative(icon, null, null, null)
            silentAction { openPhoto() }
        })
        val perRow = if (widthDp < 260 * context.resources.configuration.fontScale.coerceAtLeast(1f)) 2 else 4
        var backdrops = horizontal()
        for (style in Backdrop.entries.filter { it != Backdrop.PHOTO }) {
            if (backdrops.childCount == perRow) backdrops = horizontal()
            val option = Option(context, palette, style.title, pattern == style, palette, style)
            backdrops.addView(option, equalCell())
            option.silentAction {
                if (style != pattern) {
                    PadTheme.setBackdrop(context, style)
                    refresh()
                }
            }
        }
        if (pattern == Backdrop.PHOTO) addDimmer()
    }

    private fun horizontal() = LinearLayout(context).also {
        it.gravity = Gravity.CENTER_VERTICAL
        it.isBaselineAligned = false
        root.addView(it, LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { bottomMargin = dp(5) })
    }

    private fun equalCell() = LayoutParams(0, WRAP_CONTENT, 1f).apply {
        marginEnd = dp(2)
        marginStart = dp(2)
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun heading(label: Int, withPreview: Boolean = false): LinearLayout {
        val section = horizontal()
        val text = LayoutInflater.from(context).inflate(R.layout.row_settings_group, section, false) as TextView
        text.setText(label)
        text.padType(18, 650, palette.text)
        section.addView(text, equalCell())
        if (!withPreview) return section
        val peek = TextView(context).apply {
            setText(R.string.appearance_preview)
            padType(16, 650, palette.onPrimary)
            minHeight = dp(48)
            setPadding(dp(16), 0, dp(16), 0)
            gravity = Gravity.CENTER
            tapFill(palette.primary, palette.onPrimary, 24)
        }
        section.addView(peek)
        val end = Runnable { preview(false) }
        peek.silentAction {
            peek.removeCallbacks(end)
            preview(true)
            peek.postDelayed(end, 1300)
        }
        peek.setOnTouchListener { view, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    peek.removeCallbacks(end)
                    view.parent.requestDisallowInterceptTouchEvent(true)
                    preview(true)
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    view.parent.requestDisallowInterceptTouchEvent(false)
                    preview(false)
                }
            }
            true
        }
        return section
    }

    private fun addDimmer() {
        val row = horizontal()
        row.setPadding(dp(6), 0, dp(6), 0)
        row.addView(TextView(context).apply {
            setText(R.string.appearance_dim)
            padType(16, 600, palette.muted)
        })
        val label = TextView(context).apply {
            padType(16, 650, palette.primary)
            gravity = Gravity.END
            minWidth = dp(50)
        }
        val slider = TuningSlider(context, palette).apply {
            contentDescription = context.getString(R.string.appearance_dim)
            max = 85
            progress = PadTheme.dim(context)
            label.text = context.getString(R.string.tuning_percent, progress)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(bar: SeekBar, progress: Int, user: Boolean) {
                    if (!user) return
                    label.text = context.getString(R.string.tuning_percent, progress)
                    onDim(progress)
                }
                override fun onStartTrackingTouch(bar: SeekBar) = Unit
                override fun onStopTrackingTouch(bar: SeekBar) = Unit
            })
        }
        row.addView(slider, equalCell().apply { marginStart = dp(15) })
        row.addView(label)
    }

    private class Option(
        context: Context,
        private val theme: PadPalette,
        label: Int,
        active: Boolean,
        swatch: PadPalette,
        pattern: Backdrop?
    ) : LinearLayout(context) {
        init {
            orientation = VERTICAL
            gravity = Gravity.CENTER
            isSelected = active
            contentDescription = context.getString(label)
            setPadding(0, context.px(5), 0, context.px(5))
            val bg = if (active) theme.highest else theme.raised
            tapFill(bg, theme.primary, 16)
            val size = if (pattern == null) 36 else 32
            addView(Sample(context, swatch, pattern, active), LayoutParams(MATCH_PARENT, context.px(size)))
            addView(TextView(context).apply {
                setText(label)
                padType(16, if (active) 700 else 500, if (active) theme.text else theme.muted)
                gravity = Gravity.CENTER
                importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
            }, LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = context.px(3) })
        }
    }

    private class Sample(
        context: Context,
        private val palette: PadPalette,
        private val style: Backdrop?,
        private val active: Boolean
    ) : View(context) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val rect = RectF()
        override fun onDraw(canvas: Canvas) {
            val x = width / 2f
            val y = height / 2f
            val r = minOf(x, y) * .96f
            paint.style = Paint.Style.FILL
            if (style == null) {
                rect.set(x-r, y-r, x+r, y+r)
                paint.color = palette.primary
                canvas.drawArc(rect, 180f, 180f, true, paint)
                paint.color = palette.secondary
                canvas.drawArc(rect, 90f, 90f, true, paint)
                paint.color = palette.tertiary
                canvas.drawArc(rect, 0f, 90f, true, paint)
                paint.color = palette.background
                canvas.drawCircle(x, y, r * .47f, paint)
            } else {
                val margin = context.px(5).toFloat()
                val corner = context.px(11).toFloat()
                rect.set(margin, 0f, width - margin, height.toFloat())
                paint.color = style.color(palette)
                canvas.drawRoundRect(rect, corner, corner, paint)
                paint.style = Paint.Style.STROKE
                paint.color = ColorUtils.setAlphaComponent(palette.outline, 125)
                paint.strokeWidth = context.px(1).toFloat()
                canvas.drawRoundRect(rect, corner, corner, paint)
            }
            if (active) {
                paint.style = Paint.Style.FILL
                paint.color = palette.background
                canvas.drawCircle(x, y, r*.59f, paint)
                paint.strokeWidth = r*.125f
                paint.strokeCap = Paint.Cap.ROUND
                paint.color = palette.text
                canvas.drawLine(x-r*.29f, y, x-r*.06f, y+r*.20f, paint)
                canvas.drawLine(x-r*.06f, y+r*.20f, x+r*.29f, y-r*.20f, paint)
            }
        }
    }
}
