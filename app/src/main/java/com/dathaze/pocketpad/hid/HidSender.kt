package com.dathaze.pocketpad.hid

import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/** One bounded sender per connection. Only queue operations take the lock, never Bluetooth I/O. */
internal class HidSender(
    private val transmit: (Int, ByteArray) -> Boolean,
    private val failure: (RuntimeException) -> Unit
) : AutoCloseable {
    private val lock = Any()
    private val worker = Executors.newSingleThreadScheduledExecutor { task ->
        Thread(task, "PocketPad-HID").apply { isDaemon = true }
    }
    private val queue = ReportQueue(capacity = 32)
    private val keyQueue = KeyReportQueue()
    private val keyboardQueue = KeyboardReportQueue()
    private val policy = DrainPolicy()
    private var running = false
    private var closed = false
    private var preferKeyboard = false

    fun offerGamepad(report: ByteArray) = enqueue { queue.offer(report) }
    fun offerKey(key: Byte) = enqueue { keyQueue.offer(key) }
    fun offerKeyboard(report: ByteArray) = enqueue { keyboardQueue.offer(report) }
    fun releaseKeys(neutral: ByteArray) = enqueue {
        keyQueue.offer(HidConstants.KEY_NONE)
        keyboardQueue.offer(neutral)
    }

    private inline fun enqueue(offer: () -> Unit) {
        synchronized(lock) {
            if (closed) return
            offer()
            if (running || !policy.mayDrainNow()) return
            if (queue.isEmpty && keyQueue.isEmpty && keyboardQueue.isEmpty) return
            running = true
            worker.execute(::drain)
        }
    }

    private class Pending(val id: Int, val data: ByteArray, val key: Byte? = null)

    private fun next(): Pending? {
        val pad = queue.peek()
        if (pad != null && (!preferKeyboard || keyQueue.isEmpty && keyboardQueue.isEmpty)) {
            return Pending(HidConstants.REPORT_ID, pad)
        }
        keyQueue.peek()?.let {
            return Pending(HidConstants.REPORT_ID_KEYBOARD, HidConstants.keyboardReport(it), it)
        }
        return keyboardQueue.peek()?.let { Pending(HidConstants.REPORT_ID_KEYBOARD, it) }
    }

    private fun complete(item: Pending, sent: Boolean): Boolean {
        preferKeyboard = item.id == HidConstants.REPORT_ID
        if (preferKeyboard) return queue.complete(item.data, sent)
        if (item.key != null) {
            if (keyQueue.peek() != item.key) return !sent
            if (!sent) return keyQueue.onFailed() == KeyReportQueue.Outcome.RETRY
            keyQueue.onSent()
        } else {
            if (keyboardQueue.peek() !== item.data) return !sent
            if (!sent) return keyboardQueue.onFailed() == KeyboardReportQueue.Outcome.RETRY
            keyboardQueue.onSent()
        }
        return false
    }

    private fun drain() {
        while (true) {
            val item = synchronized(lock) {
                if (closed) return
                next() ?: run {
                    running = false
                    return
                }
            }
            val sent = try {
                transmit(item.id, item.data)
            } catch (e: RuntimeException) {
                if (synchronized(lock) { closed }) return
                close()
                failure(e)
                return
            }
            synchronized(lock) {
                if (closed) return
                if (complete(item, sent)) {
                    running = false
                    if (policy.onRetryNeeded()) worker.schedule(::retry, 6L, TimeUnit.MILLISECONDS)
                    return
                }
            }
        }
    }

    private fun retry() {
        synchronized(lock) {
            if (closed) return
            policy.onRetryFired()
            running = true
        }
        drain()
    }

    override fun close() {
        synchronized(lock) {
            if (closed) return
            closed = true
            queue.reset()
            keyQueue.reset()
            keyboardQueue.reset()
            policy.reset()
        }
        worker.shutdownNow()
    }
}
