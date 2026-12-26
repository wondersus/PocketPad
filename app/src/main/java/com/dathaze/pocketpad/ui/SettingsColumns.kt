package com.dathaze.pocketpad.ui

/** Sizing is in dp. Let the two panes scroll independently instead of shrinking text. */
internal object SettingsColumns {
    data class Panel(val wide: Boolean, val width: Int, val height: Int, val rail: Int) {
        val compact get() = height < 366 || width < 332
        val edge get() = if (compact) 8 else if (wide) 16 else 12
        val gap get() = if (compact) 8 else if (wide) 16 else 12
        val content get() = (width - 2 * edge - if (wide) rail + gap else 0).coerceAtLeast(1)
    }

    fun panel(width: Int, height: Int, columns: Int, scale: Float): Panel {
        val wide = width >= 760 || (columns > 1 && width >= 520)
        val w = (width - 16).coerceIn(1, if (wide) 944 else 584)
        val growth = ((scale - 1f).coerceIn(0f, 1f) * 180).toInt()
        val h = (height - 16).coerceIn(1, (if (wide) 500 else 590) + growth)
        val rail = if (wide) (w * .24f).toInt().coerceIn(124, if (scale > 1.2f) 246 else 204) else 0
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
