package com.dathaze.pocketpad.ui

import kotlin.math.abs

/** One stroke per trigger. The pressure calculation never waits for the key animation. */
internal class TriggerStroke {
    private var origin = 0f
    private var startY = 0f
    private var lastY = 0f
    private var travel = 1f
    private var tolerance = 0f
    private var pull = false
    private var level = 0

    fun start(y: Float, radius: Float, density: Float, room: Float, pull: Boolean): Int {
        this.pull = pull
        origin = y
        startY = y
        lastY = y
        val reach = if (pull) pullDistance(radius, density) else radius * ControlGeometry.TRIGGER_TRAVEL
        // Leave a little space for the system gesture area, even with a custom layout.
        val usable = room - minOf(8f * density, room * .15f)
        travel = minOf(reach, usable).coerceAtLeast(1f)
        tolerance = minOf(.55f * density, travel * .005f)
        level = if (pull) 0 else 255
        return level
    }

    fun turningPoint(y: Float, nextY: Float): Boolean =
        (y > lastY && y > nextY) || (y < lastY && y < nextY)

    fun move(y: Float, sensitivity: Int, deadZone: Int): Int {
        if (pull) {
            // Slide the usable interval past full travel, then follow it back to the
            // original resting point. Reversing never has to undo a long overshoot.
            origin = origin.coerceIn(y - travel, maxOf(startY, y))
        }
        val distance = if (pull) y - origin else origin - y
        if (distance > 0f && distance < travel && abs(y - lastY) < tolerance) return level
        lastY = y
        level = ControlGeometry.triggerLevel(distance / travel, pull, sensitivity, deadZone)
        return level
    }

    companion object {
        fun pullDistance(radius: Float, density: Float): Float =
            (radius * ControlGeometry.PULL_TRAVEL).coerceIn(88f * density, 128f * density)
    }
}
