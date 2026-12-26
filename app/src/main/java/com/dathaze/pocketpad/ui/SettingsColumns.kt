package com.dathaze.pocketpad.ui

/** Sizing is in dp. Let the two panes scroll independently instead of shrinking text. */
internal object SettingsColumns {
    data class Panel(val wide: Boolean, val width: Int, val height: Int, val rail: Int) {
        val content: Int get() = width - if (wide) rail + 48 else 24
    }

    fun panel(width: Int, height: Int, columns: Int, scale: Float): Panel {
        val wide = columns > 1 && width >= 600
        val w = (width - if (wide) 28 else 18).coerceIn(1, if (wide) 920 else 584)
        val h = (height - 20).coerceIn(1, if (wide) 556 else 620)
        val rail = if (wide) (w * .25f).toInt().coerceIn(154, if (scale > 1.2f) 246 else 216) else 0
        return Panel(wide, w, h, rail)
    }

    fun swatches(width: Int, scale: Float) = if (width >= 6 * (70 * scale.coerceAtLeast(1f)).toInt()) 6 else 3
}
