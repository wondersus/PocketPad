package com.dathaze.pocketpad.ui

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View
import android.view.animation.PathInterpolator
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.abs

private val settle = PathInterpolator(.18f, .8f, .24f, 1f)

internal fun View.enterPage(forward: Boolean) {
    animate().cancel()
    if (!ValueAnimator.areAnimatorsEnabled()) {
        alpha = 1f
        translationY = 0f
        return
    }
    alpha = .46f
    translationY = context.px(if (forward) 14 else -14).toFloat()
    animate().alpha(1f).translationY(0f).setDuration(210).setInterpolator(settle).start()
}

/** One continuous, interruptible selection indicator for both navigation orientations. */
class SectionTabs(context: Context, attrs: AttributeSet) : LinearLayout(context, attrs) {
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val bounds = RectF()
    private var motion: ValueAnimator? = null
    private var position = 0f
    private var selectedPage = 0
    private var highlighted = -1
    private val colors = PadTheme.current(context)

    init {
        setWillNotDraw(false)
        background = context.roundFill(colors.raised, 26)
        val gap = context.px(4)
        setPadding(gap, gap, gap, gap)
        fill.color = colors.primary
    }

    fun select(page: Int, animated: Boolean) {
        motion?.cancel()
        selectedPage = page
        for (i in 0 until childCount) getChildAt(i).isSelected = i == page
        if (!animated || !ValueAnimator.areAnimatorsEnabled()) {
            move(page.toFloat())
            return
        }
        motion = ValueAnimator.ofFloat(position, page.toFloat()).apply {
            duration = 190L + (abs(page - position) * 24).toLong()
            interpolator = settle
            addUpdateListener { move(it.animatedValue as Float) }
            start()
        }
    }

    private fun move(value: Float) {
        position = value
        val nearest = (position + .5f).toInt()
        if (nearest != highlighted) {
            highlighted = nearest
            for (i in 0 until childCount) {
                val tab = getChildAt(i) as TextView
                val ink = if (i == nearest) colors.onPrimary else colors.muted
                tab.setTextColor(ink)
                tab.compoundDrawablesRelative.forEach { it?.setTint(ink) }
            }
        }
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (childCount == 0) return
        val i = position.toInt().coerceIn(0, childCount - 1)
        val start = getChildAt(i)
        val end = getChildAt((i + 1).coerceAtMost(childCount - 1))
        val f = position - i
        fun at(a: Int, b: Int) = a + (b - a) * f
        bounds.set(at(start.left, end.left), at(start.top, end.top),
            at(start.right, end.right), at(start.bottom, end.bottom))
        val radius = (bounds.height() / 2f).coerceAtMost(context.px(30).toFloat())
        canvas.drawRoundRect(bounds, radius, radius, fill)
    }

    override fun onDetachedFromWindow() {
        motion?.cancel()
        move(selectedPage.toFloat())
        super.onDetachedFromWindow()
    }
}
