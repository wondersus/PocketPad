package com.dathaze.pocketpad.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertTrue
import org.junit.Test

class BlackThemeTest {
    @Test fun pureBlackHasBlackPixelsAndNoColoredControls() {
        val runner = InstrumentationRegistry.getInstrumentation()
        val context = runner.targetContext
        val bitmap = Bitmap.createBitmap(1800, 840, Bitmap.Config.ARGB_8888)
        val pixels = IntArray(bitmap.width * bitmap.height)
        try {
            for (style in ControllerView.Skin.entries) {
                runner.runOnMainSync {
                    val pad = ControllerView(context).apply {
                        palette = PadTone.PURE_BLACK.palette
                        backdrop = Backdrop.SOLID
                        skin = style
                    }
                    pad.layout(0, 0, bitmap.width, bitmap.height)
                    pad.draw(Canvas(bitmap))
                }
                bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
                assertTrue(style.name, pixels.count { it == Color.BLACK } > pixels.size / 3)
                assertTrue(style.name, pixels.any { Color.red(it) > 210 })
                assertTrue(style.name, pixels.all { Color.red(it) == Color.green(it) && Color.green(it) == Color.blue(it) })
            }
        } finally {
            bitmap.recycle()
        }
    }
}
