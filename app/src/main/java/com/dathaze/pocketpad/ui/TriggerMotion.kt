package com.dathaze.pocketpad.ui

import kotlin.math.abs
import kotlin.math.exp

/** Visual travel only. The game always receives the current input, including release. */
internal class TriggerMotion {
    private var position = 0f
    private var lastFrame = 0L
    var moving = false
        private set

    fun step(level: Float, now: Long, animate: Boolean): Float {
        // Firm up toward the end of the stroke, independently of the input curve.
        val target = 1.6f * level / (1f + 0.6f * level)
        if (animate && position != target) {
            val dt = if (moving) (now - lastFrame).coerceIn(0L, 50L).toFloat() else 12f
            val decay = if (target < position) 26f else 14f
            position += (target - position) * (1f - exp(-dt / decay))
            moving = abs(position - target) > 0.004f
        } else {
            moving = false
        }
        if (!moving) position = target
        lastFrame = now
        return position
    }
}
