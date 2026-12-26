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

    /** Balance complete rows rather than leaving a single swatch on the last line. */
    fun swatches(width: Int, scale: Float, labelWidth: Int = 0): List<Int> {
        val count = PadTone.entries.size
        val cell = maxOf(70f * scale.coerceAtLeast(1f), labelWidth + 8f)
        val capacity = (width / cell).toInt().coerceIn(3, count)
        val rows = (count + capacity - 1) / capacity
        return List(rows) { count / rows + if (it < count % rows) 1 else 0 }
    }
}
