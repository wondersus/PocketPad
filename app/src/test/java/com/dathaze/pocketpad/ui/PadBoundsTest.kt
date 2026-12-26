package com.dathaze.pocketpad.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PadBoundsTest {
    @Test
    fun theMiddleOfThePadStaysUnderTheStatusPillWhenTheCutoutChangesSides() {
        for ((left, right) in listOf(28f to 0f, 0f to 28f, 28f to 6f, 12f to 12f)) {
            val width = 812f - left - right
            val balance = PadBounds.balance(width, 375f, left, right)
            val origin = left + if (left < right) balance else 0f
            assertEquals(406f, origin + (width - balance) / 2f, 0.001f)
            assertTrue(origin >= left)
            assertTrue(origin + (width - balance) <= 812f - right)
        }
    }

    @Test
    fun narrowerScreensKeepTheirUsableWidth() {
        assertEquals(0f, PadBounds.balance(393f, 800f, 22f, 0f), 0f)
        assertEquals(0f, PadBounds.balance(800f, 600f, 40f, 0f), 0f)
        assertEquals(10f, PadBounds.balance(670f, 400f, 40f, 0f), 0.001f)
    }

    @Test
    fun draggingScalingAndRestoringUseTheActualVisibleWidthOfTheButton() {
        val start = 24f
        val width = 720f
        for (multiplier in listOf(1f, ControlGeometry.PILL_HALF_WIDTH, PadBounds.LABEL_HALF_WIDTH)) {
            for (scale in listOf(ControlScale.MIN, ControlScale.DEFAULT, ControlScale.MAX)) {
                val extent = 32f * multiplier * scale
                assertEquals(start + extent, PadBounds.center(0f, start, width, extent), 0.001f)
                assertEquals(start + width - extent, PadBounds.center(800f, start, width, extent), 0.001f)
                assertEquals(244f, PadBounds.center(244f, start, width, extent), 0.001f)
            }
        }
        assertEquals(32f, PadBounds.center(20f, start, 16f, 38f), 0f)
    }

    @Test
    fun aLongLegendAcceptsItsVisibleRoundedEndsButNotTheEmptyCorners() {
        for (r in listOf(20f, 32f, 60f)) {
            val halfWidth = r * PadBounds.LABEL_HALF_WIDTH
            for (side in listOf(-1f, 1f)) {
                assertTrue(PadBounds.labelContains(halfWidth * side * 0.98f, 0f, r))
                assertFalse(PadBounds.labelContains(halfWidth * side, r, r))
                assertFalse(PadBounds.labelContains(halfWidth * side * 1.05f, 0f, r))
            }
        }
    }
}
