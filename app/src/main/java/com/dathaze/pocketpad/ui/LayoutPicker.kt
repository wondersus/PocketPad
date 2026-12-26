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

    private fun render() {
        val config = activity.resources.configuration
        val landscape = config.screenWidthDp > config.screenHeightDp
        val wide = landscape && config.screenWidthDp >= 660
        val columns = if (wide && config.fontScale <= 1.25f) 3 else 2
        val shortNames = !wide || config.fontScale > 1.12f
        val width = minOf(if (wide) 920 else 584, config.screenWidthDp - 18).coerceAtLeast(1)
        val height = minOf(if (wide) 520 else 660, config.screenHeightDp - 18).coerceAtLeast(1)
        val tileHeight = ((height - 92) / (6 / columns) - 8).coerceAtLeast(106)
        val panel = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            background = activity.roundFill(palette.surface, 28)
            setPadding(dp(12), dp(10), dp(12), dp(12))
        }
        val header = LinearLayout(activity).apply { gravity = Gravity.CENTER_VERTICAL }
        header.addView(TuningGlyph(activity, TuningGlyph.BACK, palette.text).apply {
            contentDescription = activity.getString(R.string.tuning_back)
            setPadding(dp(11), dp(11), dp(11), dp(11))
            tapFill(palette.raised, palette.text, 24)
            silentAction { dialog.cancel() }
        }, dp(48), dp(48))
        header.addView(TextView(activity).apply {
            padType(24, 700, palette.text)
            setText(R.string.action_skin)
        }, LayoutParams(0, WRAP_CONTENT, 1f).apply { marginStart = dp(12) })
        panel.addView(header)
        val grid = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        panel.addView(ScrollView(activity).apply { addView(grid, MATCH_PARENT, WRAP_CONTENT) },
            LayoutParams(MATCH_PARENT, 0, 1f).apply { topMargin = dp(8) })

        // Only the off-screen renderer switches skins. No taps or input can reach the live pad.
        val renderer = ControllerView(activity).apply {
            palette = this@LayoutPicker.palette
            backdrop = Backdrop.SOLID
            layout(0, 0, dp(config.screenWidthDp), dp(config.screenHeightDp))
        }
        val scale = minOf(1f, 450f / maxOf(renderer.width, renderer.height).coerceAtLeast(1))
        for (group in choices.chunked(columns)) {
            val row = LinearLayout(activity).apply { isBaselineAligned = false }
            grid.addView(row, LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply {
                if (grid.childCount > 0) topMargin = dp(8)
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
                    gravity = Gravity.CENTER
                    setPadding(dp(6), dp(5), dp(6), dp(5))
                    tapFill(if (active) palette.primary else palette.raised, ink, 20)
                    addView(ImageView(activity).apply {
                        background = activity.roundFill(palette.background, 15)
                        clipToOutline = true
                        scaleType = ImageView.ScaleType.FIT_CENTER
                        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                        setImageBitmap(image)
                    }, MATCH_PARENT, dp(tileHeight - 35))
                    addView(TextView(activity).apply {
                        setText(if (shortNames) when (skin) {
                            Skin.PS -> R.string.sheet_style_ps
                            Skin.TOUCH -> R.string.sheet_style_touch
                            Skin.SNES -> R.string.sheet_style_snes
                            Skin.NES -> R.string.sheet_style_nes
                            else -> label
                        } else label)
                        gravity = Gravity.CENTER
                        padType(17, if (active) 700 else 550, ink)
                    }, LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(3) })
                    silentAction {
                        dismiss()
                        select(skin)
                    }
                }
                row.addView(option, LayoutParams(0, MATCH_PARENT, 1f).apply {
                    if (row.childCount > 0) marginStart = dp(8)
                })
            }
        }
        dialog.display(panel, dp(width), dp(height), palette.background)
    }
}
