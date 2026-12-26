package com.dathaze.pocketpad.ui

/** A finger owns exactly one control until release, even if it crosses another control. */
internal class TouchContacts {
    interface Target {
        var pointerId: Int
        fun onDown(x: Float, y: Float)
        fun onMove(x: Float, y: Float)
        fun onUp()
        fun onCancel() = onUp()
    }

    // Android pointer IDs range from 0 to 31. Event pointer indices can change at each lift.
    private val held = arrayOfNulls<Target>(32)
    var count = 0
        private set

    inline fun down(id: Int, x: Float, y: Float, pick: (Float, Float) -> Target?) {
        up(id, cancelled = true)
        val target = pick(x, y) ?: return
        if (target.pointerId != -1 || id !in held.indices) return
        held[id] = target
        target.pointerId = id
        count++
        target.onDown(x, y)
    }

    inline fun update(indexOf: (Int) -> Int, move: (Target, Int) -> Unit) {
        for (id in held.indices) {
            val target = held[id] ?: continue
            val index = indexOf(id)
            if (index < 0) up(id, cancelled = true) else move(target, index)
        }
    }

    fun up(id: Int, cancelled: Boolean = false) {
        val target = held.getOrNull(id) ?: return
        held[id] = null
        target.pointerId = -1
        count--
        if (cancelled) target.onCancel() else target.onUp()
    }

    fun clear() {
        for (id in held.indices) up(id, cancelled = true)
    }
}
