package com.dathaze.pocketpad.ui

import android.content.Context
import android.graphics.Typeface
import android.util.TypedValue
import com.dathaze.pocketpad.R
import java.io.File

data class PadPalette(
    val background: Int, val surface: Int, val raised: Int, val highest: Int,
    val primary: Int, val onPrimary: Int, val secondary: Int, val onSecondary: Int,
    val tertiary: Int, val onTertiary: Int, val text: Int, val muted: Int,
    val outline: Int, val success: Int, val danger: Int,
    val monochrome: Boolean = false
) {
    fun buttonTint(color: Int?): Int? = if (monochrome) null else color
}

private fun colors(vararg rgb: Int): PadPalette {
    val c = rgb.map { it or 0xFF000000.toInt() }
    return PadPalette(c[0],c[1],c[2],c[3],c[4],c[5],c[6],c[7],c[8],c[9],c[10],c[11],c[12],c[13],c[14])
}

enum class PadTone(val title: Int, val palette: PadPalette) {
    IRIS(R.string.tone_iris, colors(
        0x14131B, 0x201E29, 0x2C2937, 0x413B52, 0xC8B6FF, 0x29174F,
        0x8DE2C4, 0x003829, 0xFFB59E, 0x4D1C0F, 0xF4F0FD, 0xC8C2D8, 0x736D85, 0x92EDCA, 0xFFABAC)),
    TIDE(R.string.tone_tide, colors(
        0x081720, 0x0F2634, 0x183646, 0x26495D, 0x86D5FF, 0x002F46,
        0xBCD2FF, 0x152D56, 0xF5DC98, 0x412F00, 0xEBF7FF, 0xB7D2E1, 0x5F8396, 0x76EBC2, 0xFFB4AB)),
    FERN(R.string.tone_fern, colors(
        0x0D1713, 0x182720, 0x23372C, 0x304C3B, 0xADDF88, 0x1C370A,
        0x85DFCA, 0x00392E, 0xF9CE7D, 0x492D00, 0xF0F9EC, 0xBDCFBD, 0x688672, 0x89EAC5, 0xFFB4A5)),
    PEACH(R.string.tone_peach, colors(
        0x211315, 0x301F21, 0x422C2B, 0x603B36, 0xFFAE8A, 0x51240C,
        0xFFD886, 0x453001, 0xE1B7F5, 0x442150, 0xFFF0E9, 0xE1C3B9, 0x9E7368, 0x92E8BF, 0xFFB4BE)),
    LINEN(R.string.tone_linen, colors(
        0xF7F2E7, 0xFFFAF0, 0xEDE7D9, 0xDCD4BD, 0x9D391F, 0xFFFFFF,
        0x30644B, 0xFFFFFF, 0x615093, 0xFFFFFF, 0x272219, 0x5E5546, 0x928671, 0x176541, 0xA51D29)),
    MIST(R.string.tone_mist, colors(
        0xE8F4F3, 0xF6FCFB, 0xD9EAE8, 0xC2DCD9, 0x006964, 0xFFFFFF,
        0x4F54A3, 0xFFFFFF, 0x96405B, 0xFFFFFF, 0x122526, 0x435D5F, 0x648584, 0x006047, 0xAA2242)),
    PURE_BLACK(R.string.tone_pure_black, colors(
        0x000000, 0x111111, 0x222222, 0x363636, 0xFFFFFF, 0x000000,
        0xD0D0D0, 0x000000, 0x9E9E9E, 0x000000, 0xFFFFFF, 0xCECECE, 0x858585, 0xF4F4F4, 0xE0E0E0
    ).copy(monochrome = true));

    // Pure Black opens on black without replacing a previous theme's picture or background.
    internal val backdropKey get() = if (this == PURE_BLACK) "pure_black_backdrop" else "backdrop"
    internal val initialBackdrop get() = if (this == PURE_BLACK) Backdrop.BLACK else null

    companion object {
        fun named(name: String?): PadTone = entries.firstOrNull { it.name == name } ?: IRIS
    }
}

enum class Backdrop(val title: Int) {
    SOLID(R.string.pattern_solid), BLACK(R.string.pattern_black), GRAY(R.string.pattern_gray),
    WHITE(R.string.pattern_white), PHOTO(R.string.action_background);

    fun color(palette: PadPalette): Int = when (this) {
        BLACK -> 0xFF000000.toInt()
        GRAY -> if (palette.monochrome) 0xFF292929.toInt() else 0xFF27292E.toInt()
        WHITE -> 0xFFFAFAFA.toInt()
        SOLID, PHOTO -> palette.background
    }

    companion object {
        fun named(name: String?, hasPhoto: Boolean): Backdrop {
            if (name == null && hasPhoto) return PHOTO
            val choice = entries.firstOrNull { it.name == name } ?: SOLID
            return if (choice == PHOTO && !hasPhoto) SOLID else choice
        }
    }
}

object PadTheme {
    private const val STORE = "pad_design"
    private val faces = mutableMapOf<Int, Typeface>()
    private fun store(context: Context) = context.getSharedPreferences(STORE, Context.MODE_PRIVATE)
    fun tone(context: Context) = PadTone.named(store(context).getString("tone", null))
    fun current(context: Context) = tone(context).palette
    fun setTone(context: Context, tone: PadTone) {
        val editor = store(context).edit().putString("tone", tone.name)
        tone.initialBackdrop?.let { editor.putString(tone.backdropKey, it.name) }
        editor.apply()
    }

    fun backdrop(context: Context): Backdrop {
        val theme = tone(context)
        val name = store(context).getString(theme.backdropKey, theme.initialBackdrop?.name)
        return Backdrop.named(name, File(context.filesDir, "controller_bg.jpg").isFile)
    }

    fun setBackdrop(context: Context, style: Backdrop) {
        store(context).edit().putString(tone(context).backdropKey, style.name).apply()
    }

    fun dim(context: Context): Int = store(context).getInt("dim", 45).coerceIn(0, 85)
    fun setDim(context: Context, value: Int) {
        store(context).edit().putInt("dim", value.coerceIn(0, 85)).apply()
    }

    fun font(context: Context, weight: Int): Typeface {
        val w = weight.coerceIn(400, 700)
        return faces.getOrPut(w) {
            Typeface.create(context.resources.getFont(R.font.google_sans), w, false)
        }
    }

    /** Respect large system text, and avoid a second reduction on compact displays. */
    fun size(context: Context, sp: Float): Float {
        val metrics = context.resources.displayMetrics
        return maxOf(sp * metrics.density, TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, sp, metrics))
    }
}
