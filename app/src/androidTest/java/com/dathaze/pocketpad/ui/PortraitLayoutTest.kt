package com.dathaze.pocketpad.ui

import android.content.ContextWrapper
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import kotlin.math.roundToInt
import org.junit.Assert.assertTrue
import org.junit.Test

class PortraitLayoutTest {
    private val runner = InstrumentationRegistry.getInstrumentation()
    private val context = object : ContextWrapper(runner.targetContext) {
        override fun getSharedPreferences(name: String, mode: Int) =
            super.getSharedPreferences(if (name == "pocketpad_layouts") "portrait_test_defaults" else name, mode)
    }
    private val primary = setOf("dpad", "lstick", "rstick", "ftop", "fleft", "fright", "fbottom",
        "tmove", "tfire", "taim", "tjump", "tcrouch")
    private val failures = mutableListOf<String>()

    @Test fun defaultPortraitControls() {
        val capture = InstrumentationRegistry.getArguments().getString("capture").toBoolean()
        val sizes = listOf(420 to 910, 320 to 568, 360 to 800, 344 to 882,
            600 to 960, 720 to 768, 640 to 640)
        val density = context.resources.displayMetrics.density
        for ((w, h) in sizes) for (skin in ControllerView.Skin.entries) {
            var shot: Bitmap? = null
            runner.runOnMainSync {
                val pad = ControllerView(context).apply { this.skin = skin }
                pad.layout(0, 0, (w * density).roundToInt(), (h * density).roundToInt())
                if (capture && w == 420) {
                    shot = Bitmap.createBitmap(pad.width, pad.height, Bitmap.Config.ARGB_8888)
                        .also { pad.draw(Canvas(it)) }
                }
                inspect(pad, w, h)
            }
            shot?.let { bitmap ->
                try {
                    File(context.cacheDir, "portrait-${skin.name}.png").outputStream().use {
                        assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it))
                    }
                } finally {
                    bitmap.recycle()
                }
            }
        }
        assertTrue(failures.joinToString("\n"), failures.isEmpty())
    }

    private fun inspect(pad: ControllerView, w: Int, h: Int) {
        fun field(name: String) = ControllerView::class.java.getDeclaredField(name)
            .apply { isAccessible = true }.get(pad)
        val active = field("activeControls") as List<*>
        // Only named controls have a painted shape. The camera owns all leftover space.
        val keys = (field("controlKeys") as Map<*, *>).filterValues { it in active }
        val label = "${pad.skin} ${w}x$h"
        if ("gear" !in keys || keys.keys.none { it.toString() in primary }) failures += "$label missing controls"

        // Rasterize separately at 2 dp/pixel to compare visible shapes, not expanded touch areas.
        val layer = Bitmap.createBitmap(w / 2, h / 2, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(layer).apply {
            scale(layer.width.toFloat() / pad.width, layer.height.toFloat() / pad.height)
        }
        val pixels = IntArray(layer.width * layer.height)
        val owners = arrayOfNulls<String>(pixels.size)
        var bottom = 0
        try {
            for ((key, value) in keys) {
                val control = requireNotNull(value)
                val name = key.toString()
                val cy = control.javaClass.getMethod("getCy").apply { isAccessible = true }.invoke(control) as Float
                val y = cy / pad.height
                if (name == "gear" && y !in 0f..0.33f) failures += "$label gear y=$y"
                if (h >= 1.9f * w && name in primary && y < .5f) failures += "$label $name y=$y"

                layer.eraseColor(0)
                control.javaClass.getMethod("draw", Canvas::class.java)
                    .apply { isAccessible = true }.invoke(control, canvas)
                layer.getPixels(pixels, 0, layer.width, 0, 0, layer.width, layer.height)
                var visible = false
                var overlap = 0
                for (i in pixels.indices) {
                    if (pixels[i] >= 0) continue // ignore pixels below 50% opacity
                    visible = true
                    bottom = maxOf(bottom, i)
                    if (owners[i] != null && ++overlap == 5) failures += "$label $name overlaps ${owners[i]}"
                    owners[i] = name
                }
                if (!visible) failures += "$label $name missing"
            }
            val margin = (layer.height - 1 - bottom / layer.width) * 2
            if (margin < 4 || margin > h * .16f) failures += "$label bottom margin ${margin}dp"
        } finally {
            layer.recycle()
        }
    }
}
