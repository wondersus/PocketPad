package com.dathaze.pocketpad.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsColumnsTest {
    @Test
    fun rotatingThePhoneMovesNavigationOutOfTheContentColumn() {
        val portrait = SettingsColumns.panel(420, 910, 1, .8f)
        assertFalse(portrait.wide)
        assertEquals(0, portrait.rail)
        assertEquals(380, portrait.content)
        assertEquals(590, portrait.height)

        val landscape = SettingsColumns.panel(910, 420, 2, .8f)
        assertTrue(landscape.wide)
        assertEquals(204, landscape.rail)
        assertEquals(642, landscape.content)
        assertEquals(404, landscape.height)
    }

    @Test
    fun aNarrowLandscapeWindowFallsBackToOneColumn() {
        val narrow = SettingsColumns.panel(519, 350, 2, 1f)
        assertFalse(narrow.wide)
        assertEquals(0, narrow.rail)
        val wide = SettingsColumns.panel(520, 350, 2, 1f)
        assertTrue(wide.wide)
        assertEquals(124, wide.rail)
        assertEquals(356, wide.content)
        assertTrue(SettingsColumns.panel(800, 1200, 1, 1f).wide)
    }

    @Test
    fun tabletPanelsStayBoundedAndAllowMoreSpaceForLargeNavigationText() {
        val normal = SettingsColumns.panel(1366, 1024, 2, 1f)
        val large = SettingsColumns.panel(1366, 1024, 2, 1.5f)
        assertEquals(944, normal.width)
        assertEquals(500, normal.height)
        assertTrue(large.rail > normal.rail)
        assertEquals(normal.content + normal.rail, large.content + large.rail)
        val portrait = SettingsColumns.panel(1024, 1366, 1, 1.5f)
        assertEquals(944, portrait.width)
        assertEquals(590, portrait.height)
    }

    @Test
    fun thePanelAndEveryColorChoiceFitTheAvailableWindow() {
        val windows = listOf(280 to 360, 320 to 568, 360 to 740, 420 to 910, 768 to 1024)
        for ((width, height) in windows + windows.map { (w, h) -> h to w }) {
            for (scale in listOf(.8f, 1f, 1.2f, 1.5f, 2f)) {
                val panel = SettingsColumns.panel(width, height, if (width > height) 2 else 1, scale)
                val label = "${width}x$height, font scale $scale: $panel"
                assertTrue(label, panel.width in 1 until width)
                assertTrue(label, panel.height in 1 until height)
                assertTrue(label, panel.content + panel.rail < panel.width)
                val rows = SettingsColumns.swatches(panel.content, scale)
                assertEquals(label, PadTone.entries.size, rows.sum())
                assertTrue(label, rows.all { it >= 2 && panel.content / it >= 60 })
                assertTrue(label, rows.max() - rows.min() <= 1)
            }
        }
    }

    @Test
    fun smallerSystemFontsNeverShrinkColorChoicesAndLargerOnesWrapEarlier() {
        for ((scale, minimum) in listOf(.8f to 490, 1f to 490, 1.25f to 613, 1.5f to 735, 2f to 980)) {
            assertEquals("scale $scale", listOf(4, 3), SettingsColumns.swatches(minimum - 1, scale))
            assertEquals("scale $scale", listOf(7), SettingsColumns.swatches(minimum, scale))
        }
        assertEquals(listOf(3, 2, 2), SettingsColumns.swatches(270, 1f))
        assertEquals(listOf(4, 3), SettingsColumns.swatches(535, 1f, labelWidth = 76))
        assertEquals(listOf(7), SettingsColumns.swatches(588, 1f, labelWidth = 76))
    }

    @Test
    fun sizingTracksUsableWindowAndTextScaleRatherThanTheDeviceModel() {
        for (width in listOf(280, 320, 360, 390, 412, 500, 520, 560, 720, 760, 810, 1080)) {
            for (height in listOf(270, 320, 375, 640, 850, 1280)) {
                val columns = if (width > height) 2 else 1
                val base = SettingsColumns.panel(width, height, columns, 1f)
                val big = SettingsColumns.panel(width, height, columns, 1.8f)
                assertTrue(base.content >= 230)
                assertTrue(big.height >= base.height && big.height <= height - 16)
                assertTrue(big.width <= width - 16)
                assertEquals(base.width, base.edge * 2 + base.content + base.rail +
                    (if (base.wide) base.gap else 0))
            }
        }
    }

    @Test
    fun anUnmeasuredWindowNeverRequestsMatchParentOrWrapContentByAccident() {
        val panel = SettingsColumns.panel(0, 0, 2, 1f)
        assertTrue(panel.width > 0 && panel.height > 0)
        assertEquals(0, panel.rail)
    }
}
