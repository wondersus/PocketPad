package com.dathaze.pocketpad.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.os.SystemClock
import androidx.core.graphics.ColorUtils
import androidx.core.graphics.withTranslation
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/** Visible edges shared by the painter, hit testing and layout editor. All units are pixels. */
internal object PadBounds {
    const val LABEL_HALF_WIDTH = 1.35f
    const val STICK_OFFSET = 0.56f

    /** Mirror a side cutout for centred default controls, limited to spare width on wide phones. */
    fun balance(width: Float, height: Float, left: Float, right: Float): Float =
        abs(left - right).coerceAtMost((width - 1.65f * height).coerceAtLeast(0f))

    fun center(at: Float, start: Float, span: Float, extent: Float): Float {
        val inset = extent.coerceIn(0f, span * 0.5f)
        return start + (at - start).coerceIn(inset, span - inset)
    }

    fun labelContains(dx: Float, dy: Float, radius: Float): Boolean {
        val end = (LABEL_HALF_WIDTH - 1f) * radius
        return hypot((abs(dx) - end).coerceAtLeast(0f), dy) <= radius
    }
}

/** Geometry is in local coordinates around each control. Reuse paths and paints across frames. */
internal class PadControls(context: Context, var colors: PadPalette) {
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val letters = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
        typeface = PadTheme.font(context, 750)
        textAlign = Paint.Align.CENTER
    }
    private val bounds = RectF()
    private val corners = FloatArray(8)
    private val shape = Path()

    private fun blend(from: Int, to: Int, ratio: Float) =
        ColorUtils.blendARGB(from, to, ratio.coerceIn(0f, 1f))

    private fun solid(color: Int): Paint {
        fill.color = color
        return fill
    }

    private fun ink(color: Int, width: Float): Paint {
        line.color = color
        line.strokeWidth = width
        return line
    }

    private fun Canvas.legend(text: String, size: Float, maxWidth: Float, color: Int, y: Float = 0f) {
        letters.color = color
        letters.textSize = size
        val span = letters.measureText(text)
        if (span > maxWidth) letters.textSize = size * maxWidth / span
        // All Latin legends are uppercase. Align to their optical centre, not the descent.
        drawText(text, 0f, y + letters.textSize * 0.358f, letters)
    }

    /** Round buttons push into a soft square; a quick tap also gets a visible release. */
    fun key(
        canvas: Canvas, x: Float, y: Float, radius: Float, pressure: Float,
        label: String, size: Float, tint: Int?, symbol: Boolean, onTint: Int? = null
    ) = canvas.withTranslation(x, y) {
        val r = radius * (1f - 0.105f * pressure)
        val corner = r * (1f - 0.56f * pressure)
        // Swap foreground and background together. Cross-fading inverts their contrast midway.
        val active = pressure > 0.4f
        val face = when {
            tint == null -> if (active) colors.primary else colors.highest
            onTint != null -> if (active) colors.primary else tint
            else -> blend(tint, 0xffffffff.toInt(), pressure * 0.37f)
        }
        val text = when {
            tint == null -> if (active) colors.onPrimary else colors.text
            onTint != null -> if (active) colors.onPrimary else onTint
            else -> blend(0xff101117.toInt(), tint, 0.10f)
        }
        if (pressure > 0f) drawCircle(0f, 0f, radius * 1.06f,
            solid(ColorUtils.setAlphaComponent(tint ?: colors.primary, (pressure * 70).toInt())))
        drawRoundRect(-r, -r, r, r, corner, corner, solid(face))
        if (colors.monochrome && !active) {
            drawRoundRect(-r, -r, r, r, corner, corner, ink(colors.outline, r * 0.023f))
        }
        if (symbol) {
            val s = r * 0.41f
            val pen = ink(text, r * 0.115f)
            when (label) {
                "✕" -> {
                    drawLine(-s, -s, s, s, pen)
                    drawLine(-s, s, s, -s, pen)
                }
                "○" -> drawCircle(0f, 0f, s * 1.18f, pen)
                "□" -> drawRoundRect(-s, -s, s, s, r * 0.04f, r * 0.04f, pen)
                else -> {
                    shape.rewind()
                    shape.moveTo(0f, -s * 1.33f)
                    shape.lineTo(s * 1.25f, s * 0.90f)
                    shape.lineTo(-s * 1.25f, s * 0.90f)
                    shape.close()
                    drawPath(shape, pen)
                }
            }
        } else {
            legend(label, r * size, r * 1.66f, text)
        }
    }

    fun shoulder(
        canvas: Canvas, x: Float, y: Float, radius: Float, pressure: Float,
        label: String, leftCap: Boolean, trigger: Boolean, pill: Boolean, level: Float, travel: Float
    ) = canvas.withTranslation(x, y) {
        val r = radius * (1f - pressure * 0.07f)
        val hw = r * ControlGeometry.PILL_HALF_WIDTH
        val hh = r * ControlGeometry.PILL_HALF_HEIGHT
        val outer = hh * (1f - 0.44f * pressure)
        val inner = hh * (if (pill) 1f else 0.29f + pressure * 0.24f)
        for (i in corners.indices) {
            corners[i] = if ((i < 2 || i > 5) == leftCap) outer else inner
        }
        bounds.set(-hw, -hh, hw, hh)
        shape.rewind()
        shape.addRoundRect(bounds, corners, Path.Direction.CW)
        val base = when {
            colors.monochrome -> if (trigger) colors.highest else colors.raised
            trigger -> colors.secondary
            else -> colors.highest
        }
        val fg = if (trigger && !colors.monochrome) colors.onSecondary else colors.text
        val face = if (pressure > 0.4f) colors.primary else base
        val text = if (pressure > 0.4f) colors.onPrimary else fg
        if (travel > 0f) {
            drawPath(shape, solid(colors.raised))
            translate(0f, travel)
        }
        drawPath(shape, solid(face))
        legend(label, r * 0.73f, hw * 1.58f, text, if (trigger) -r * 0.085f else 0f)
        if (trigger) meter(this, r, level, text, r * 0.407f)
    }

    fun meter(canvas: Canvas, r: Float, level: Float, color: Int, y: Float, x: Float = 0f) {
        val from = x - r * 0.66f
        val end = x + r * 0.66f
        val thickness = r * 0.095f
        canvas.drawLine(from, y, end, y, ink(ColorUtils.setAlphaComponent(color, 72), thickness))
        if (level > 0f) {
            canvas.drawLine(from, y, from + (end - from) * level, y, ink(color, thickness))
        }
    }

    fun caption(canvas: Canvas, x: Float, y: Float, radius: Float, pressure: Float, label: String) =
        canvas.withTranslation(x, y) {
            val r = radius * (1f - 0.07f * pressure)
            val hw = r * PadBounds.LABEL_HALF_WIDTH
            val corner = r * (1f - 0.52f * pressure)
            val active = pressure > 0.4f
            drawRoundRect(-hw, -r, hw, r, corner, corner, solid(if (active) colors.primary else colors.raised))
            legend(label, r * 0.54f, hw * 1.72f, if (active) colors.onPrimary else colors.text)
        }

    /** The two centre utility buttons share a shape but retain distinct pictograms. */
    fun utility(canvas: Canvas, x: Float, y: Float, radius: Float, pressure: Float, menu: Boolean) =
        canvas.withTranslation(x, y) {
            val r = radius * (1f - pressure * 0.09f)
            val corner = r * (1f - pressure * 0.48f)
            val base = if (pressure > 0.4f) colors.primary else colors.raised
            drawRoundRect(-r, -r, r, r, corner, corner, solid(base))
            val pen = ink(if (pressure > 0.4f) colors.onPrimary else colors.text, 0.088f * r)
            if (menu) {
                for (i in -1..1) drawLine(-0.40f * r, i * r * 0.27f, 0.40f * r, i * r * 0.27f, pen)
            } else {
                drawRoundRect(-0.46f * r, -0.40f * r, 0.16f * r, 0.12f * r, 0.075f * r, 0.075f * r, pen)
                drawRoundRect(-0.26f * r, -0.22f * r, 0.52f * r, 0.43f * r, 0.08f * r, 0.08f * r, solid(base))
                drawRoundRect(-0.15f * r, -0.11f * r, 0.47f * r, 0.38f * r, 0.075f * r, 0.075f * r, pen)
            }
        }

    fun gear(canvas: Canvas, x: Float, y: Float, radius: Float, pressure: Float) =
        canvas.withTranslation(x, y) {
            val r = radius * (1f - 0.10f * pressure)
            val corner = r * (1f - 0.5f * pressure)
            val base = if (pressure > 0.4f) colors.primary else colors.raised
            val fg = if (pressure > 0.4f) colors.onPrimary else colors.text
            drawRoundRect(-r, -r, r, r, corner, corner, solid(base))
            rotate(pressure * 24f)
            drawCircle(0f, 0f, r * 0.396f, solid(fg))
            for (i in 0..3) {
                drawRoundRect(-0.123f * r, -0.491f * r, 0.123f * r, 0.491f * r, 0.051f * r, 0.051f * r, fill)
                rotate(45f)
            }
            drawCircle(0f, 0f, 0.195f * r, solid(base))
        }

    /** A soft 12-lobed shape with a separate, legible status ring. */
    private val cookie = Path().apply {
        for (i in 0 until 192) {
            val angle = i * PI / 96.0
            val distance = 0.951 + 0.049 * cos(12 * angle)
            val x = (distance * cos(angle)).toFloat()
            val y = (distance * sin(angle)).toFloat()
            if (i == 0) moveTo(x, y) else lineTo(x, y)
        }
        close()
    }
    private val house = Path().apply {
        moveTo(-0.408f, -0.063f)
        quadTo(-0.408f, -0.13f, -0.35f, -0.172f)
        lineTo(-0.064f, -0.402f)
        quadTo(0f, -0.45f, 0.064f, -0.402f)
        lineTo(0.35f, -0.172f)
        quadTo(0.408f, -0.13f, 0.408f, -0.063f)
        lineTo(0.408f, 0.3f)
        quadTo(0.408f, 0.39f, 0.318f, 0.39f)
        lineTo(0.112f, 0.39f)
        lineTo(0.112f, 0.135f)
        quadTo(0.112f, 0.08f, 0.06f, 0.08f)
        lineTo(-0.06f, 0.08f)
        quadTo(-0.112f, 0.08f, -0.112f, 0.135f)
        lineTo(-0.112f, 0.39f)
        lineTo(-0.318f, 0.39f)
        quadTo(-0.408f, 0.39f, -0.408f, 0.3f)
        close()
    }

    fun home(
        canvas: Canvas, x: Float, y: Float, radius: Float, pressure: Float,
        link: ControllerView.LinkState, hold: Float
    ) = canvas.withTranslation(x, y) {
        val searching = link == ControllerView.LinkState.DISCOVERABLE
        val connected = link == ControllerView.LinkState.CONNECTED
        val tint = if (connected) colors.success else colors.primary
        val pulse = if (searching) {
            val phase = (SystemClock.uptimeMillis() % 1400L) / 1400.0
            abs(sin(phase * PI)).toFloat()
        } else 0f
        if (searching || connected) {
            drawCircle(0f, 0f, radius * (1.16f + 0.08f * pulse),
                solid(ColorUtils.setAlphaComponent(tint, 30 + (pulse * 32).toInt())))
        }
        val outer = radius * 1.12f
        val rim = when {
            connected -> tint
            searching -> ColorUtils.setAlphaComponent(tint, 115 + (pulse * 140).toInt())
            else -> ColorUtils.setAlphaComponent(tint, 88)
        }
        drawCircle(0f, 0f, outer, ink(rim, radius * (if (connected || searching) 0.057f else 0.029f)))
        if (hold > 0f) {
            bounds.set(-outer, -outer, outer, outer)
            drawArc(bounds, -90f, hold * 360f, false, ink(colors.primary, radius * 0.073f))
        }
        val r = radius * (1f - 0.11f * pressure)
        scale(r, r)
        rotate(14f * pressure)
        val dark = colors.monochrome && pressure <= 0.4f
        drawPath(cookie, solid(if (dark) colors.highest else blend(colors.primary, colors.tertiary, pressure)))
        rotate(-14f * pressure)
        drawPath(house, solid(if (dark) colors.text else blend(colors.onPrimary, colors.onTertiary, pressure)))
    }

    /** One continuous rounded cross with a short travel and independent diagonal indicators. */
    private val cross = Path().apply {
        addRoundRect(-0.342f, -0.946f, 0.342f, 0.946f, 0.182f, 0.182f, Path.Direction.CW)
        addRoundRect(-0.946f, -0.342f, 0.946f, 0.342f, 0.182f, 0.182f, Path.Direction.CW)
    }

    fun dpad(canvas: Canvas, x: Float, y: Float, radius: Float, hat: Int) =
        canvas.withTranslation(x, y) {
            val active = hat in 0..7
            val vertical = if (!active || hat == 2 || hat == 6) 0 else if (hat in 3..5) 1 else -1
            val horizontal = if (!active || hat == 0 || hat == 4) 0 else if (hat in 1..3) 1 else -1
            scale(radius, radius)
            drawCircle(0f, 0f, 1.054f, solid(colors.surface))
            translate(horizontal * 0.038f, vertical * 0.038f)
            drawPath(cross, solid(blend(colors.highest, colors.secondary, 0.21f)))
            drawCircle(0f, 0f, 0.135f, solid(ColorUtils.setAlphaComponent(colors.text, 30)))
            for (axis in 0 until 4) {
                val on = when (axis) {
                    0 -> vertical == -1
                    1 -> horizontal == 1
                    2 -> vertical == 1
                    else -> horizontal == -1
                }
                if (on) {
                    drawRoundRect(-0.332f, -0.94f, 0.332f, -0.30f, 0.17f, 0.17f, solid(colors.secondary))
                }
                val pen = ink(if (on) colors.onSecondary else colors.text, 0.087f)
                drawLine(-0.138f, -0.544f, 0f, -0.679f, pen)
                drawLine(0f, -0.679f, 0.138f, -0.544f, pen)
                rotate(90f)
            }
        }

    private val grip = Path().apply {
        for (row in -2..2) for (col in -2..2) {
            if (row * row + col * col <= 5) {
                addCircle(col * 0.107f, row * 0.107f, 0.023f, Path.Direction.CW)
            }
        }
    }

    fun stick(
        canvas: Canvas, x: Float, y: Float, radius: Float, knobX: Float, knobY: Float,
        pressure: Float, left: Boolean
    ) = canvas.withTranslation(x, y) {
        if (radius <= 0f) return@withTranslation
        val accent = if (left) colors.primary else colors.secondary
        val accentInk = when {
            colors.monochrome -> colors.text
            left -> colors.onPrimary
            else -> colors.onSecondary
        }
        val travel = radius * ControlGeometry.STICK_TRAVEL
        val dx = knobX / travel
        val dy = knobY / travel
        val span = hypot(dx, dy).coerceAtMost(1f)
        scale(radius, radius)
        drawCircle(0f, 0f, 1.02f, solid(colors.surface))
        drawCircle(0f, 0f, 0.954f, solid(colors.raised))
        drawCircle(0f, 0f, 0.778f, solid(blend(colors.surface, colors.background, 0.43f)))
        bounds.set(-0.862f, -0.862f, 0.862f, 0.862f)
        for (i in 0..3) {
            drawArc(bounds, 90f * i - 6f, 12f, false, ink(accent, 0.046f))
            for (tick in 1..5) {
                drawArc(bounds, 90f * i + 15f * tick, 0.8f, false,
                    ink(ColorUtils.setAlphaComponent(colors.muted, 150), 0.021f))
            }
        }
        if (span > 0.01f) {
            val angle = atan2(dy, dx) * 180f / PI.toFloat()
            val sweep = span * 85f
            drawArc(bounds, angle - sweep / 2f, sweep, false, ink(accent, 0.09f))
            drawCircle(0f, 0f, 0.733f, solid(ColorUtils.setAlphaComponent(accent, (span * 42).toInt())))
        }
        // The thumb can reach full input without the cap covering the neighbouring button.
        translate(dx * PadBounds.STICK_OFFSET, dy * PadBounds.STICK_OFFSET)
        val cap = 0.58f - pressure * 0.038f
        drawCircle(0f, 0f, cap + 0.046f, solid(colors.surface))
        val capColor = if (colors.monochrome) blend(colors.highest, colors.outline, span * 0.42f) else accent
        drawCircle(0f, 0f, cap, solid(capColor))
        if (colors.monochrome) drawCircle(0f, 0f, cap, ink(accent, 0.015f))
        drawCircle(0f, 0f, cap - 0.085f, ink(ColorUtils.setAlphaComponent(accentInk, 44), 0.017f))
        drawPath(grip, solid(ColorUtils.setAlphaComponent(accentInk, 109)))
    }
}
