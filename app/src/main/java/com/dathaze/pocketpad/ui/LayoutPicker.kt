package com.dathaze.pocketpad.ui

import android.app.Activity
import android.graphics.Canvas
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.LinearLayout.LayoutParams
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.graphics.createBitmap
import com.dathaze.pocketpad.R
import com.dathaze.pocketpad.ui.ControllerView.Skin
import kotlin.math.roundToInt

internal class LayoutPicker(
    private val activity: Activity,
    private val current: Skin,
    private val back: () -> Unit,
    private val select: (Skin) -> Unit
) {
    private val dialog = PanelDialog(activity)
    private val palette = PadTheme.current(activity)
    private val choices = listOf(
        Skin.XBOX to R.string.skin_xbox, Skin.PS to R.string.skin_ps,
        Skin.TOUCH to R.string.skin_touch, Skin.SNES to R.string.skin_snes,
        Skin.NES to R.string.skin_nes, Skin.GAMEBOY to R.string.skin_gameboy
    )

    private fun dp(value: Int) = activity.px(value)

    fun show() {
        dialog.setOnCancelListener { back() }
        render()
        dialog.show()
    }

    fun resize() {
        if (dialog.isShowing) render()
    }

    fun dismiss() = dialog.dismiss()

    private fun shortName(skin: Skin) = when (skin) {
        Skin.XBOX -> R.string.sheet_style_xbox
        Skin.PS -> R.string.sheet_style_ps
        Skin.TOUCH -> R.string.sheet_style_touch
        Skin.SNES -> R.string.sheet_style_snes
        Skin.NES -> R.string.sheet_style_nes
        Skin.GAMEBOY -> R.string.sheet_style_gameboy
    }

    private fun render() {
        val space = activity.panelSpace()
        val landscape = space.width > space.height
        val width = (space.width - 16).coerceIn(1, 960)
        val height = (space.height - 16).coerceIn(1, if (landscape) 620 else 840)
        val compact = height < 360 || width < 350
        val inset = dp(if (compact) 8 else 12)
        val gap = dp(if (compact) 6 else 8)
        val inner = (dp(width) - 2 * inset).coerceAtLeast(1)

        // Reserve enough space for a selected (bold) name, using the current language and font.
        val probe = TextView(activity).apply {
            layoutParams = LayoutParams(WRAP_CONTENT, WRAP_CONTENT)
            padType(17, 700, palette.text)
        }
        fun textWidth(id: Int) = kotlin.math.ceil(probe.paint.measureText(activity.getString(id))).toInt()
        val minTile = maxOf(dp(128), choices.maxOf { textWidth(shortName(it.first)) } + dp(18))
        val columns = when {
            (landscape || width >= 680) && inner >= 3 * minTile + 2 * gap -> 3
            inner >= 2 * minTile + gap -> 2
            else -> 1
        }
        val rows = choices.size / columns
        val tileWidth = ((inner - gap * (columns - 1)) / columns - 2 * dp(6)).coerceAtLeast(1)
        val useShortNames = choices.any { textWidth(it.second) + dp(4) > tileWidth }
        fun caption(skin: Skin, label: Int) = if (useShortNames) shortName(skin) else label

        val panel = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            background = activity.roundFill(palette.surface, 28)
            setPadding(inset, inset, inset, inset)
        }
        val header = LinearLayout(activity).apply { gravity = Gravity.CENTER_VERTICAL }
        header.addView(TuningGlyph(activity, TuningGlyph.BACK, palette.text).apply {
            contentDescription = activity.getString(R.string.tuning_back)
            setPadding(dp(11), dp(11), dp(11), dp(11))
            tapFill(palette.raised, palette.text, 24)
            silentAction { dialog.cancel() }
        }, dp(48), dp(48))
        header.addView(TextView(activity).apply {
            padType(if (compact) 22 else 24, 700, palette.text)
            setText(R.string.action_skin)
        }, LayoutParams(0, WRAP_CONTENT, 1f).apply { marginStart = dp(12) })
        panel.addView(header)
        fun exact(size: Int) = View.MeasureSpec.makeMeasureSpec(size, View.MeasureSpec.EXACTLY)
        header.measure(exact(inner), View.MeasureSpec.UNSPECIFIED)
        val captionHeight = choices.maxOf { (skin, label) ->
            probe.setText(caption(skin, label))
            probe.measure(exact(tileWidth), View.MeasureSpec.UNSPECIFIED)
            probe.measuredHeight
        }
        val rowHeight = (dp(height) - 2 * inset - header.measuredHeight - rows * gap) / rows
        val previewHeight = (rowHeight - captionHeight - 2 * dp(5) - dp(3))
            .coerceAtLeast(dp(if (landscape) 56 else 104))
        val grid = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        panel.addView(ScrollView(activity).apply { addView(grid, MATCH_PARENT, WRAP_CONTENT) },
            LayoutParams(MATCH_PARENT, 0, 1f).apply { topMargin = gap })

        // Only the off-screen renderer switches skins. No taps or input can reach the live pad.
        val renderer = ControllerView(activity).apply {
            palette = this@LayoutPicker.palette
            backdrop = Backdrop.SOLID
            layout(0, 0, dp(space.width).coerceAtLeast(1), dp(space.height).coerceAtLeast(1))
        }
        val scale = minOf(1f, tileWidth.toFloat() / renderer.width, previewHeight.toFloat() / renderer.height,
            720f / maxOf(renderer.width, renderer.height))
        for (group in choices.chunked(columns)) {
            val row = LinearLayout(activity).apply { isBaselineAligned = false }
            grid.addView(row, LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply {
                if (grid.childCount > 0) topMargin = gap
            })
            for ((skin, label) in group) {
                renderer.skin = skin
                val image = createBitmap((renderer.width * scale).roundToInt().coerceAtLeast(1),
                    (renderer.height * scale).roundToInt().coerceAtLeast(1))
                val canvas = Canvas(image)
                canvas.scale(scale, scale)
                renderer.draw(canvas)
                val active = skin == current
                val ink = if (active) palette.onPrimary else palette.text
                val option = LinearLayout(activity).apply {
                    orientation = LinearLayout.VERTICAL
                    isSelected = active
                    contentDescription = activity.getString(label)
                    gravity = Gravity.CENTER
                    setPadding(dp(6), dp(5), dp(6), dp(5))
                    tapFill(if (active) palette.primary else palette.raised, ink, 20)
                    addView(ImageView(activity).apply {
                        background = activity.roundFill(palette.background, 15)
                        clipToOutline = true
                        scaleType = ImageView.ScaleType.FIT_CENTER
                        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                        setImageBitmap(image)
                    }, MATCH_PARENT, previewHeight)
                    addView(TextView(activity).apply {
                        setText(caption(skin, label))
                        minimumHeight = captionHeight
                        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                        gravity = Gravity.CENTER
                        padType(17, if (active) 700 else 550, ink)
                    }, LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(3) })
                    silentAction {
                        dismiss()
                        select(skin)
                    }
                }
                row.addView(option, LayoutParams(0, MATCH_PARENT, 1f).apply {
                    if (row.childCount > 0) marginStart = gap
                })
            }
        }
        dialog.display(panel, dp(width), dp(height), palette.background)
    }
}
