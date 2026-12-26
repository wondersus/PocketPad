package com.dathaze.pocketpad.ui

import java.io.File
import java.nio.ByteBuffer
import kotlin.math.pow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsAppearanceTest {
    @Test
    fun sevenDistinctThemesSurviveSavingAndUnknownNamesUseTheDefault() {
        assertEquals(7, PadTone.entries.size)
        assertEquals(7, PadTone.entries.map { it.palette.primary }.distinct().size)
        PadTone.entries.forEach { assertEquals(it, PadTone.named(it.name)) }
        listOf(null, "", "UNKNOWN").forEach { assertEquals(PadTone.IRIS, PadTone.named(it)) }
    }

    @Test
    fun pureBlackUsesOnlyNeutralInkAndDropsSkinColorsWithoutChangingOtherThemes() {
        val sample = 0xff90c3ff.toInt()
        val palette = PadTone.PURE_BLACK.palette
        assertEquals(0xff000000.toInt(), palette.background)
        assertEquals(0xffffffff.toInt(), palette.text)
        assertTrue(palette.monochrome)
        assertEquals(null, palette.buttonTint(sample))
        with(palette) {
            val hues = listOf(background, surface, raised, highest, primary, onPrimary, secondary,
                onSecondary, tertiary, onTertiary, text, muted, outline, success, danger)
            for (color in hues + Backdrop.entries.map { it.color(this) }) {
                assertEquals((color ushr 16) and 255, (color ushr 8) and 255)
                assertEquals((color ushr 8) and 255, color and 255)
            }
        }
        for (tone in PadTone.entries.filter { it != PadTone.PURE_BLACK }) {
            assertEquals(sample, tone.palette.buttonTint(sample))
        }
    }

    @Test
    fun choosingPureBlackLeavesThePreviouslySelectedPhotoOrColorAlone() {
        val black = PadTone.PURE_BLACK
        assertEquals(Backdrop.BLACK, black.initialBackdrop)
        assertTrue(black.backdropKey != "backdrop")
        for (tone in PadTone.entries.filter { it != black }) {
            assertEquals("backdrop", tone.backdropKey)
            assertEquals(null, tone.initialBackdrop)
        }
    }

    @Test
    fun bodyTextLabelsAndConnectionStatesRemainReadableAcrossAllFourSurfaces() {
        for (tone in PadTone.entries) with(tone.palette) {
            val surfaces = mapOf("background" to background, "surface" to surface,
                "raised" to raised, "highest" to highest)
            val labels = mapOf("text" to text, "muted" to muted, "primary" to primary,
                "success" to success, "danger" to danger)
            for ((layer, bg) in surfaces) for ((label, fg) in labels) {
                assertReadable("$tone: $label on $layer", fg, bg)
            }
        }
    }

    @Test
    fun eachButtonUsesAContrastingForeground() {
        for (tone in PadTone.entries) with(tone.palette) {
            assertReadable("$tone: primary button", onPrimary, primary)
            assertReadable("$tone: secondary button", onSecondary, secondary)
            assertReadable("$tone: tertiary button", onTertiary, tertiary)
        }
    }

    @Test
    fun plainBackdropsKeepTheirColorWhenTheThemeChanges() {
        val fixed = mapOf(Backdrop.BLACK to 0xff000000.toInt(), Backdrop.GRAY to 0xff27292e.toInt(),
            Backdrop.WHITE to 0xfffafafa.toInt())
        assertEquals(fixed.keys + Backdrop.SOLID + Backdrop.PHOTO, Backdrop.entries.toSet())
        for (tone in PadTone.entries) {
            assertEquals(tone.palette.background, Backdrop.SOLID.color(tone.palette))
            assertEquals(tone.palette.background, Backdrop.PHOTO.color(tone.palette))
            fixed.forEach { (choice, color) ->
                val target = if (tone == PadTone.PURE_BLACK && choice == Backdrop.GRAY) 0xff292929.toInt() else color
                assertEquals(target, choice.color(tone.palette))
            }
        }
    }

    @Test
    fun obsoletePatternsAndMissingPhotosRevertToPlainColor() {
        for (hasPhoto in listOf(false, true)) {
            for (choice in Backdrop.entries.filterNot { it == Backdrop.PHOTO }) {
                assertEquals(choice, Backdrop.named(choice.name, hasPhoto))
            }
            for (key in listOf("WAVES", "DOTS", "PLAY", "", "UNKNOWN")) {
                assertEquals(Backdrop.SOLID, Backdrop.named(key, hasPhoto))
            }
        }
        assertEquals(Backdrop.SOLID, Backdrop.named(null, false))
        assertEquals(Backdrop.SOLID, Backdrop.named("PHOTO", false))
        assertEquals(Backdrop.PHOTO, Backdrop.named(null, true))
        assertEquals(Backdrop.PHOTO, Backdrop.named("PHOTO", true))
    }

    @Test
    fun bundledGoogleSansIncludesRegularThroughBoldWeightsAndItsLicense() {
        val path = "res/font/google_sans.ttf"
        val font = listOf("src/main", "app/src/main", "../app/src/main")
            .map { File(it, path) }.first { it.isFile }
        val data = ByteBuffer.wrap(font.readBytes())
        assertEquals("TrueType header", 0x00010000, data.getInt(0))
        fun tag(at: Int) = String(data.array(), at, 4, Charsets.US_ASCII)
        val tables = (0 until data.getShort(4).toInt()).associate {
            val record = 12 + 16 * it
            tag(record) to data.getInt(record + 8)
        }
        val names = tables.getValue("name")
        val family = (0 until data.getShort(names + 2).toInt())
            .map { names + 6 + 12 * it }
            .first { data.getShort(it + 6).toInt() == 1 && data.getShort(it).toInt() == 3 }
        val start = names + data.getShort(names + 4) + data.getShort(family + 10)
        assertEquals("Google Sans", String(data.array(), start, data.getShort(family + 8).toInt(), Charsets.UTF_16BE))

        val variation = tables.getValue("fvar")
        val axes = variation + data.getShort(variation + 4)
        val weight = (0 until data.getShort(variation + 8).toInt())
            .map { axes + it * data.getShort(variation + 10) }.first { tag(it) == "wght" }
        assertTrue(data.getInt(weight + 4) <= (400 shl 16))
        assertTrue(data.getInt(weight + 12) >= (700 shl 16))
        val license = TestSources.read("assets/licenses/GoogleSans-OFL.txt")
        assertTrue(license.contains("The Google Sans Project Authors"))
        assertTrue(license.contains("SIL OPEN FONT LICENSE Version 1.1"))
        assertTrue(license.contains("DISCLAIMER"))
    }

    private fun assertReadable(label: String, foreground: Int, background: Int) {
        assertEquals(label, 255, foreground ushr 24)
        assertEquals(label, 255, background ushr 24)
        val fg = luminance(foreground)
        val bg = luminance(background)
        val ratio = (maxOf(fg, bg) + .05) / (minOf(fg, bg) + .05)
        assertTrue("$label has contrast $ratio, expected at least 4.5", ratio >= 4.5)
    }

    private fun luminance(color: Int): Double {
        fun linear(shift: Int): Double {
            val channel = ((color ushr shift) and 255) / 255.0
            return if (channel <= .04045) channel / 12.92 else ((channel + .055) / 1.055).pow(2.4)
        }
        return .2126 * linear(16) + .7152 * linear(8) + .0722 * linear(0)
    }
}
