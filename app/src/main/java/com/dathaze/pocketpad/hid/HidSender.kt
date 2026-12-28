package com.dathaze.pocketpad.hid

import java.util.concurrent.Executors
import java.util.concurrent.ScheduledFuture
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
    private var refresh: ScheduledFuture<*>? = null
    private var lastSentNs = 0L

    fun setKeepAlive(enabled: Boolean) {
        synchronized(lock) {
            if (closed || enabled == (refresh != null)) return
            refresh?.cancel(false)
            refresh = if (enabled) worker.scheduleWithFixedDelay(
                ::refreshIfIdle, REFRESH_MS, REFRESH_MS, TimeUnit.MILLISECONDS
            ) else null
        }
    }

    // Short gaps can put a classic Bluetooth host into sniff subrating. Use the same
    // worker as input, without queuing a repeat or spending a real input's retry budget.
    private fun refreshIfIdle() {
        if (System.nanoTime() - lastSentNs < QUIET_NS) return
        val snapshot = synchronized(lock) {
            if (closed || refresh == null || running || !policy.mayDrainNow()) return
            queue.idleReport() ?: return
        }
        send(HidConstants.REPORT_ID, snapshot)
    }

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

    private fun send(id: Int, data: ByteArray): Boolean {
        try {
            val accepted = transmit(id, data)
            if (accepted) lastSentNs = System.nanoTime()
            return accepted
        } catch (e: RuntimeException) {
            if (!synchronized(lock) { closed }) {
                close()
                failure(e)
            }
            return false
        }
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
            val sent = send(item.id, item.data)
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
            refresh?.cancel(false)
            refresh = null
            queue.reset()
            keyQueue.reset()
            keyboardQueue.reset()
            policy.reset()
        }
        worker.shutdownNow()
    }

    private companion object {
        // With a 100 ms idle timeout, leave 25 ms for scheduling and radio jitter.
        const val REFRESH_MS = 50L
        val QUIET_NS = TimeUnit.MILLISECONDS.toNanos(25)
    }
}
