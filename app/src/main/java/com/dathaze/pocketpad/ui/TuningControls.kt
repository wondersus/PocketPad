package com.dathaze.pocketpad.ui

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.view.View
import android.view.animation.PathInterpolator
import android.widget.Switch
import androidx.appcompat.widget.AppCompatCheckBox
import androidx.appcompat.widget.AppCompatSeekBar
import androidx.core.graphics.ColorUtils
import kotlin.math.roundToInt

private val tuningEase = PathInterpolator(.2f, 0f, 0f, 1f)

internal fun View.tuningMotion(
    from: Float,
    to: Float,
    durationMs: Long = 210L,
    update: (Float) -> Unit
): ValueAnimator? {
    if (!isAttachedToWindow || !isLaidOut || from == to || !ValueAnimator.areAnimatorsEnabled()) {
        update(to)
        return null
    }
    return ValueAnimator.ofFloat(from, to).apply {
        duration = durationMs
        interpolator = tuningEase
        addUpdateListener { update(it.animatedValue as Float) }
        start()
    }
}

/** Native keyboard, touch and accessibility handling with a split track and a flat handle. */
internal class TuningSlider(context: Context, private val palette: PadPalette) : AppCompatSeekBar(context) {
    private val dp = resources.displayMetrics.density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()
    private var grip = 0f
    private var active = false
    private var movement: ValueAnimator? = null

    init {
        background = null
        isSoundEffectsEnabled = false
        isHapticFeedbackEnabled = false
        progressDrawable = null
        thumb = null
        val end = (9 * dp).roundToInt()
        setPadding(end, 0, end, 0)
        minimumHeight = (48 * dp).roundToInt()
    }

    override fun onDraw(canvas: Canvas) {
        val cy = height / 2f
        val start = paddingLeft.toFloat()
        val end = (width - paddingRight).toFloat()
        if (end <= start || min >= max) return
        val x = start + (end - start) * (progress - min) / (max - min)
        val h = (9f + grip) * dp
        val space = 7 * dp
        val thumbHalf = (2.25f - .75f * grip) * dp
        val saved = canvas.save()
        if (layoutDirection == LAYOUT_DIRECTION_RTL) canvas.scale(-1f, 1f, width / 2f, cy)

        paint.color = palette.primary
        if (x - space > start) {
            rect.set(start - 8 * dp, cy - h, x - space, cy + h)
            canvas.drawRoundRect(rect, h, h, paint)
            if (rect.width() > h + 3 * dp) {
                rect.left += h
                canvas.drawRoundRect(rect, 3 * dp, 3 * dp, paint)
            }
        }
        if (x + space < end) {
            paint.color = ColorUtils.blendARGB(palette.raised, palette.primary, .24f)
            rect.set(x + space, cy - h, end + 8 * dp, cy + h)
            canvas.drawRoundRect(rect, h, h, paint)
            if (rect.width() > h + 3 * dp) {
                rect.right -= h
                canvas.drawRoundRect(rect, 3 * dp, 3 * dp, paint)
            }
            if (end - x > space + 3 * dp) {
                paint.color = palette.primary
                canvas.drawCircle(end - dp, cy, 2 * dp, paint)
            }
        }
        paint.color = palette.primary
        val extent = (19f + 3f * grip) * dp
        canvas.drawRoundRect(x - thumbHalf, cy - extent, x + thumbHalf, cy + extent,
            thumbHalf, thumbHalf, paint)
        canvas.restoreToCount(saved)
    }

    override fun drawableStateChanged() {
        super.drawableStateChanged()
        val next = isPressed || isFocused
        if (next == active) return
        active = next
        movement?.cancel()
        movement = tuningMotion(grip, if (next) 1f else 0f, if (next) 110L else 170L) {
            grip = it
            invalidate()
        }
    }

    override fun onDetachedFromWindow() {
        movement?.end()
        movement = null
        super.onDetachedFromWindow()
    }
}

internal class TuningSwitch(
    context: Context,
    private val palette: PadPalette,
    checked: Boolean,
    change: (Boolean) -> Unit
) : AppCompatCheckBox(context) {
    private val dp = resources.displayMetrics.density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND }
    private var amount = if (checked) 1f else 0f
    private var movement: ValueAnimator? = null

    init {
        setButtonDrawable(null)
        background = null
        isChecked = checked
        isSoundEffectsEnabled = false
        isHapticFeedbackEnabled = false
        setOnCheckedChangeListener { _, enabled ->
            movement?.cancel()
            movement = tuningMotion(amount, if (enabled) 1f else 0f) {
                amount = it
                invalidate()
            }
            change(enabled)
        }
    }

    override fun getAccessibilityClassName(): CharSequence = Switch::class.java.name

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val end = width - 18 * dp
        val left = end - 52 * dp
        val y = height / 2f
        val x = left + (16 + 20 * amount) * dp
        val radius = 16 * dp
        paint.color = ColorUtils.blendARGB(palette.muted, palette.primary, amount)
        canvas.drawRoundRect(left, y - radius, end, y + radius, radius, radius, paint)
        paint.color = ColorUtils.blendARGB(palette.raised, palette.primary, amount)
        canvas.drawRoundRect(left + 2 * dp, y - 14 * dp, end - 2 * dp, y + 14 * dp,
            14 * dp, 14 * dp, paint)
        paint.color = ColorUtils.blendARGB(palette.muted, palette.onPrimary, amount)
        val r = (8 + 4 * amount) * dp
        val stretch = 14f * amount * (1f - amount) * dp
        canvas.drawRoundRect(x - r - stretch, y - r, x + r + stretch, y + r, r, r, paint)
        val checked = ((amount - .25f) / .75f).coerceIn(0f, 1f)
        if (checked > 0f) {
            paint.color = ColorUtils.setAlphaComponent(palette.primary, (checked * 255).roundToInt())
            paint.strokeWidth = 2 * dp
            val first = minOf(1f, checked * 3f)
            canvas.drawLine(x - 4.5f * dp, y, x + (-4.5f + 3.5f * first) * dp, y + 3.5f * first * dp, paint)
            val second = (checked * 1.5f - .5f).coerceAtLeast(0f)
            if (second > 0f) canvas.drawLine(x - dp, y + 3.5f * dp,
                x + (6f * second - 1f) * dp, y + (3.5f - 7f * second) * dp, paint)
        }
    }

    override fun onDetachedFromWindow() {
        movement?.end()
        movement = null
        super.onDetachedFromWindow()
    }
}

internal class TuningGlyph(context: Context, private val icon: Int, color: Int) : View(context) {
    private val ink = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        strokeWidth = 2f
        this.color = color
    }

    fun tint(color: Int) {
        ink.color = color
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        val size = minOf(width - paddingLeft - paddingRight, height - paddingTop - paddingBottom).toFloat()
        canvas.translate((width - size) / 2f, (height - size) / 2f)
        canvas.scale(size / 24f, size / 24f)
        when (icon) {
            BACK -> {
                canvas.drawLine(4f, 12f, 20f, 12f, ink)
                canvas.drawLine(4f, 12f, 11f, 5f, ink)
                canvas.drawLine(4f, 12f, 11f, 19f, ink)
            }
            LEFT, RIGHT -> {
                canvas.drawCircle(12f, 12f, 9.5f, ink)
                val x = if (icon == LEFT) 9.5f else 14.5f
                canvas.drawCircle(x, 10f, 4f, ink)
            }
            TRIGGER -> {
                canvas.drawRoundRect(3f, 3f, 10f, 21f, 3f, 3f, ink)
                canvas.drawRoundRect(14f, 6f, 21f, 21f, 3f, 3f, ink)
                canvas.drawLine(6f, 8f, 7f, 8f, ink)
                canvas.drawLine(17f, 11f, 18f, 11f, ink)
            }
            GENERAL -> {
                canvas.drawRoundRect(2f, 3f, 22f, 10f, 3.5f, 3.5f, ink)
                canvas.drawRoundRect(2f, 14f, 22f, 21f, 3.5f, 3.5f, ink)
                canvas.drawPoint(17f, 6.5f, ink)
                canvas.drawPoint(7f, 17.5f, ink)
            }
        }
    }

    companion object {
        const val BACK = -1
        const val LEFT = 0
        const val RIGHT = 1
        const val TRIGGER = 2
        const val GENERAL = 3
    }
}
