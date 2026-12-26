package com.dathaze.pocketpad.usb

import android.net.LocalServerSocket
import android.net.LocalSocket
import android.system.Os
import android.system.OsConstants
import com.dathaze.pocketpad.hid.GamepadState
import com.dathaze.pocketpad.hid.ReportQueue
import java.io.DataInputStream
import java.io.IOException
import java.util.concurrent.TimeUnit
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.thread
import kotlin.concurrent.withLock

/** Only the explicitly selected USB session may emit input. No IP listener on the phone. */
internal class UsbGamepad(
    packageName: String,
    private val changed: (UsbGamepad, State) -> Unit
) {
    enum class State { WAITING, CONNECTED, MONITOR, ERROR }
    private val sockets = LocalServerSocket("$packageName.usb.v1")
    private val frames = UsbFrames()
    @Volatile private var running = true
    @Volatile private var peer: LocalSocket? = null

    fun start() {
        thread(name = "PocketPad-USB", isDaemon = true) {
            try {
                while (running) {
                    val socket = sockets.accept()
                    peer = socket
                    try {
                        socket.use { if (running) serve(it) }
                    } catch (_: IOException) {
                        // Disconnects and malformed handshakes leave the listener ready for a retry.
                    } finally {
                        peer = null
                        frames.reset()
                        if (running) changed(this, State.WAITING)
                    }
                }
            } catch (_: IOException) {
                if (running) changed(this, State.ERROR)
            } finally {
                runCatching { sockets.close() }
            }
        }
    }

    private fun serve(socket: LocalSocket) {
        // The ADB daemon connects as shell on a retail phone, or root on an engineering build.
        val uid = socket.peerCredentials.uid
        if (uid != 2000 && uid != 0) return
        socket.soTimeout = 1500
        val hello = ByteArray(8)
        DataInputStream(socket.inputStream).readFully(hello)
        val state = when (hello.toString(Charsets.US_ASCII)) {
            "PPADUSB1" -> State.CONNECTED
            "PPADMON1" -> State.MONITOR
            else -> return
        }
        val output = socket.outputStream
        output.write(hello)
        frames.begin()
        changed(this, state)
        while (running) {
            val report = frames.next() ?: break
            output.write(report)
        }
    }

    fun send(state: GamepadState) = frames.offer(state)

    fun close() {
        running = false
        frames.reset()
        runCatching { peer?.close() }
        // Closing a descriptor alone need not wake accept() on another thread.
        runCatching { Os.shutdown(sockets.fileDescriptor, OsConstants.SHUT_RDWR) }
        runCatching { sockets.close() }
    }
}

/** Transitions stay ordered. Analog samples can replace one another before the next write. */
internal class UsbFrames {
    private val lock = ReentrantLock()
    private val ready = lock.newCondition()
    private val queue = ReportQueue(capacity = 32)
    private val snapshot = GamepadState().toReport()
    private var active = false

    fun begin() = lock.withLock {
        queue.reset()
        GamepadState().writeReport(snapshot)
        active = true
        queue.offer(snapshot)
        ready.signal()
    }

    fun reset() = lock.withLock {
        active = false
        queue.reset()
        ready.signal()
    }

    fun offer(state: GamepadState) = lock.withLock {
        if (active) {
            state.writeReport(snapshot)
            queue.offer(snapshot)
            if (!queue.isEmpty) ready.signal()
        }
    }

    fun next(timeoutMs: Long = 250): ByteArray? = lock.withLock {
        var wait = TimeUnit.MILLISECONDS.toNanos(timeoutMs)
        while (active && queue.isEmpty && wait > 0) wait = ready.awaitNanos(wait)
        if (!active) return null
        // Repeat a held state as a heartbeat, so a stalled transport cannot stick a button.
        queue.peek()?.also { queue.onSent() } ?: snapshot.copyOf()
    }
}
