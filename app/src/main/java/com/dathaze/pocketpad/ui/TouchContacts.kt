package com.dathaze.pocketpad.ui

/** Sticks and other controls stay captured. Only face-button fingers can change targets. */
internal class TouchContacts {
    interface Target {
        var pointerId: Int
        val pressed: Boolean get() = pointerId != -1
        val slides: Boolean get() = false
        fun onDown(x: Float, y: Float)
        fun onMove(x: Float, y: Float)
        fun onUp()
        fun onCancel() = onUp()
    }

    // IDs are stable across index changes. A sliding finger may temporarily own no key.
    private val held = arrayOfNulls<Target>(32)
    private val sliding = BooleanArray(32)
    private val entering = arrayOfNulls<Target>(32)
    var count = 0
        private set
    var slideCount = 0
        private set

    inline fun down(id: Int, x: Float, y: Float, allowSlides: Boolean = false, pick: (Float, Float) -> Target?) {
        if (id !in held.indices) return
        up(id, cancelled = true)
        val target = pick(x, y)
        val slide = allowSlides && (target == null || target.slides)
        if (!slide && target?.slides == true && !target.pressed) up(target.pointerId, cancelled = true)
        if (!slide && (target == null || target.pointerId != -1)) return
        sliding[id] = slide
        if (sliding[id]) slideCount++
        count++
        if (target != null) press(id, target, x, y)
    }

    private fun press(id: Int, target: Target, x: Float, y: Float) {
        held[id] = target
        if (target.pointerId != -1) return
        target.pointerId = id
        target.onDown(x, y)
    }

    private fun release(id: Int, cancelled: Boolean) {
        val target = held[id] ?: return
        held[id] = null
        // Sliding fingers can meet on one key. Only the last one out releases it.
        if (target.pointerId != id) return
        if (target.slides) {
            val other = held.indexOfFirst { it === target }
            if (other != -1) {
                target.pointerId = other
                return
            }
        }
        target.pointerId = -1
        if (cancelled) target.onCancel() else target.onUp()
    }

    inline fun update(
        indexOf: (Int) -> Int, xAt: (Int) -> Float, yAt: (Int) -> Float,
        slidesOnly: Boolean = false, pickSlide: (Target?, Float, Float) -> Target?
    ) {
        // Release first so a simultaneous finger swap works regardless of pointer ID order.
        var hasEntries = false
        for (id in held.indices) {
            val target = held[id]
            if (!sliding[id] && (target == null || slidesOnly)) continue
            val index = indexOf(id)
            if (index < 0) {
                up(id, cancelled = true)
                continue
            }
            val x = xAt(index)
            val y = yAt(index)
            if (!sliding[id]) {
                target?.onMove(x, y)
                continue
            }
            val next = pickSlide(target, x, y)
            if (next === target) continue
            release(id, cancelled = false)
            if (next != null) {
                entering[id] = next
                hasEntries = true
            }
        }
        if (!hasEntries) return
        for (id in entering.indices) {
            val target = entering[id] ?: continue
            entering[id] = null
            val index = indexOf(id)
            press(id, target, xAt(index), yAt(index))
        }
    }

    inline fun finishSlide(id: Int, x: Float, y: Float, pickSlide: (Target?, Float, Float) -> Target?) {
        if (id !in sliding.indices || !sliding[id]) return
        val target = held[id]
        val next = pickSlide(target, x, y) ?: return
        if (next === target || next.pointerId != -1) return
        release(id, cancelled = false)
        press(id, next, x, y)
    }

    fun up(id: Int, cancelled: Boolean = false) {
        if (id !in held.indices || held[id] == null && !sliding[id]) return
        if (sliding[id]) slideCount--
        sliding[id] = false
        count--
        release(id, cancelled)
    }

    fun clear() {
        for (id in held.indices) up(id, cancelled = true)
    }
}
