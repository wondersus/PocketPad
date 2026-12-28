package com.dathaze.pocketpad.hid

import java.util.concurrent.CountDownLatch
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HidSenderTest {
    private fun CountDownLatch.done() = assertTrue(await(2, TimeUnit.SECONDS))
    private fun pad(button: Int, axis: Int = 128) =
        GamepadState().apply { buttons = button; lx = axis }.toReport()

    @Test fun idleRefreshFollowsTheAcceptedStateAndStopsWithoutFocus() {
        val output = LinkedBlockingQueue<List<Byte>>()
        val held = pad(1, 212).apply { this[8] = 123 }
        val neutral = pad(0)
        HidSender({ id, bytes ->
            assertEquals(HidConstants.REPORT_ID, id)
            output.add(bytes.toList())
        }, { throw it }).use { link ->
            link.setKeepAlive(true)
            link.setKeepAlive(true)
            assertEquals(null, output.poll(130, TimeUnit.MILLISECONDS))
            link.offerGamepad(held.copyOf())
            repeat(2) { assertEquals(held.toList(), output.poll(2, TimeUnit.SECONDS)) }
            link.offerGamepad(neutral)
            repeat(2) { assertEquals(neutral.toList(), output.poll(2, TimeUnit.SECONDS)) }
            link.setKeepAlive(false)
            assertEquals(null, output.poll(160, TimeUnit.MILLISECONDS))
        }
    }

    @Test fun refusedIdleRefreshNeverReplaysAPressAheadOfItsRelease() {
        val blocked = CountDownLatch(1)
        val resume = CountDownLatch(1)
        val output = LinkedBlockingQueue<Int>()
        val calls = AtomicInteger()
        HidSender({ _, bytes ->
            output.add(bytes[0].toInt())
            if (calls.incrementAndGet() == 2) {
                blocked.countDown()
                resume.done()
                false
            } else true
        }, { throw it }).use { link ->
            link.offerGamepad(pad(1))
            link.setKeepAlive(true)
            blocked.done()
            link.offerGamepad(pad(0))
            resume.countDown()
            for (level in listOf(1, 1, 0, 0)) assertEquals(level, output.poll(2, TimeUnit.SECONDS))
        }
    }

    @Test fun busyUiAndBlockedFirstSendPreserveThirtyButtonEdges() {
        val submitted = CountDownLatch(1)
        val received = LinkedBlockingQueue<List<Byte>>()
        val expected = List(30) { pad((it + 1) % 2, 110 + it) }
        val problem = AtomicReference<RuntimeException>()
        HidSender({ _, bytes ->
            submitted.done()
            received.add(bytes.toList())
        }, problem::set).use { link ->
            val reused = ByteArray(9)
            for (bytes in expected) link.offerGamepad(bytes.copyInto(reused))
            reused.fill(0)
            submitted.countDown()
            for (bytes in expected) assertEquals(bytes.toList(), received.poll(2, TimeUnit.SECONDS))
            assertTrue(received.isEmpty())
            assertEquals(null, problem.get())
        }
    }

    @Test fun latestStickWinsDuringASlowSendAndBothKeysAreReleased() {
        val started = CountDownLatch(1)
        val resume = CountDownLatch(1)
        val output = LinkedBlockingQueue<Pair<Int, List<Byte>>>()
        val keyboard = HidConstants.keyboardReport(HidConstants.KEY_ENTER)
        HidSender({ id, bytes ->
            started.countDown()
            resume.done()
            output.add(id to bytes.toList())
        }, { throw it }).use { link ->
            link.offerGamepad(pad(1))
            started.done()
            for (x in 129..255) link.offerGamepad(pad(1, x))
            link.offerKeyboard(keyboard)
            link.offerGamepad(pad(0))
            link.releaseKeys(HidConstants.neutralKeyboardReport())
            resume.countDown()
            val expected = listOf(1 to pad(1), 2 to keyboard, 1 to pad(1, 255),
                2 to HidConstants.neutralKeyboardReport(), 1 to pad(0))
            for ((id, bytes) in expected) assertEquals(id to bytes.toList(), output.poll(2, TimeUnit.SECONDS))
        }
    }

    @Test fun stackRefusalRetriesWithoutAnotherTouchAndPreservesRelease() {
        val attempts = AtomicInteger()
        val output = LinkedBlockingQueue<Int>()
        HidSender({ _, bytes ->
            output.add(bytes[0].toInt())
            attempts.incrementAndGet() > 1
        }, { throw it }).use { link ->
            link.offerGamepad(pad(1))
            link.offerGamepad(pad(0))
            for (level in listOf(1, 1, 0)) assertEquals(level, output.poll(2, TimeUnit.SECONDS))
        }
    }

    @Test fun aClosedLinkCannotDrainIntoTheNextSession() {
        val started = CountDownLatch(1)
        val exited = CountDownLatch(1)
        val stop = CountDownLatch(1)
        val output = LinkedBlockingQueue<Int>()
        val link = HidSender({ _, bytes ->
            output.add(bytes[0].toInt())
            started.countDown()
            try { stop.await(2, TimeUnit.SECONDS) } catch (_: InterruptedException) {
                Thread.currentThread().interrupt()
            } finally { exited.countDown() }
            false
        }, { throw it })
        try {
            link.offerGamepad(pad(1))
            started.done()
            link.offerGamepad(pad(2))
            link.close()
            link.offerGamepad(pad(4))
        } finally {
            stop.countDown()
            link.close()
        }
        exited.done()
        assertEquals(listOf(1), output.toList())
    }

    @Test fun invalidProfileStopsWorkerAndSignalsOnce() {
        val errors = LinkedBlockingQueue<RuntimeException>()
        val calls = AtomicInteger()
        val denied = SecurityException()
        HidSender({ _, _ -> calls.incrementAndGet(); throw denied }, { errors.add(it) }).use { link ->
            link.offerKey(HidConstants.KEY_ENTER)
            assertEquals(denied, errors.poll(2, TimeUnit.SECONDS))
            link.offerKey(HidConstants.KEY_NONE)
            assertEquals(1, calls.get())
            assertTrue(errors.isEmpty())
        }
    }
}
