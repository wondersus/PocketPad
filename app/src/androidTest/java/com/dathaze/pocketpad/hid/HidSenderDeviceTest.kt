package com.dathaze.pocketpad.hid

import android.os.Looper
import androidx.test.platform.app.InstrumentationRegistry
import java.util.concurrent.CountDownLatch
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HidSenderDeviceTest {
    @Test fun burstDrainsWhileMainThreadIsBusy() {
        val reports = List(30) { index ->
            GamepadState().apply {
                buttons = if (index % 2 == 0) 1 shl HidConstants.BTN_CROSS else 0
                lx = 99 + index
            }.toReport()
        }
        val submitted = CountDownLatch(1)
        val delivered = CountDownLatch(reports.size)
        val received = LinkedBlockingQueue<Pair<Int, List<Byte>>>()
        val error = AtomicReference<RuntimeException>()
        val sender = HidSender(
            transmit = { id, frame ->
                check(Looper.myLooper() !== Looper.getMainLooper())
                check(submitted.await(1, TimeUnit.SECONDS))
                received.add(id to frame.toList())
                delivered.countDown()
                true
            },
            failure = error::set
        )
        var finished = false
        try {
            InstrumentationRegistry.getInstrumentation().runOnMainSync {
                val buffer = ByteArray(HidConstants.GAMEPAD_REPORT_SIZE)
                for (report in reports) sender.offerGamepad(report.copyInto(buffer))
                submitted.countDown()
                finished = delivered.await(1, TimeUnit.SECONDS)
            }
        } finally {
            submitted.countDown()
            sender.close()
        }
        error.get()?.let { throw it }
        assertTrue("Delivered ${received.size} of ${reports.size} without UI callbacks", finished)
        assertEquals(reports.map { HidConstants.REPORT_ID to it.toList() }, received.toList())
    }
}
