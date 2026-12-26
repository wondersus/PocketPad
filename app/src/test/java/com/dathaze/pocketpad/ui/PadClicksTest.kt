package com.dathaze.pocketpad.ui

import com.dathaze.pocketpad.R
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PadClicksTest {
    @Test
    fun repeatedClicksUseEachCuesMinimumInterval() {
        val intervals = mapOf(
            PadClick.TICK to 42L, PadClick.KEY to 27L, PadClick.STOP to 58L
        )
        for ((cue, interval) in intervals) {
            val rhythm = ClickRhythm()
            assertTrue(cue.name, rhythm.accept(cue, 0))
            assertFalse(cue.name, rhythm.accept(cue, interval - 1))
            assertTrue(cue.name, rhythm.accept(cue, interval))
        }
    }

    @Test
    fun changingCuesRequires24msAndRejectedClicksDoNotChangeTheClockOrCue() {
        val rhythm = ClickRhythm()
        assertTrue(rhythm.accept(PadClick.STOP, 100))
        assertFalse(rhythm.accept(PadClick.KEY, 123))
        assertFalse(rhythm.accept(PadClick.STOP, 124))
        assertTrue(rhythm.accept(PadClick.KEY, 124))
        assertFalse(rhythm.accept(PadClick.TICK, 147))
        assertTrue(rhythm.accept(PadClick.TICK, 148))
    }

    private fun StickClicks.turnTo(degrees: Int): Boolean {
        val angle = Math.toRadians(degrees.toDouble())
        return move(100f * cos(angle).toFloat(), 100f * sin(angle).toFloat(), 100f)
    }

    @Test
    fun stickTicksTwelveTimesPerRevolutionInEitherDirection() {
        for (direction in listOf(1, -1)) {
            val stick = StickClicks()
            assertFalse(stick.turnTo(0))
            val ticks = (1..360).count { stick.turnTo(it * direction) }
            assertEquals("direction=$direction", 12, ticks)
        }
    }

    @Test
    fun stickIgnoresJitterAroundTheLastTickAndKeepsTheNextStep() {
        val stick = StickClicks()
        assertFalse(stick.turnTo(0))
        assertFalse(stick.turnTo(29))
        assertTrue(stick.turnTo(31))
        for (angle in listOf(29, 31, 28, 32, 30, 59)) {
            assertFalse("angle=$angle", stick.turnTo(angle))
        }
        assertTrue(stick.turnTo(61))
    }

    @Test
    fun stickCrossesTheSignedAngleBoundaryWithoutAnExtraTick() {
        for (direction in listOf(1, -1)) {
            val stick = StickClicks()
            assertFalse(stick.turnTo(170 * direction))
            assertFalse(stick.turnTo(-179 * direction))
            assertFalse(stick.turnTo(-161 * direction))
            assertTrue(stick.turnTo(-159 * direction))
        }
    }

    @Test
    fun stickSkipsIntermediateTicksOnLargeJumps() {
        val stick = StickClicks()
        assertFalse(stick.turnTo(0))
        assertTrue(stick.turnTo(124))
        repeat(4) { assertFalse(stick.turnTo(124)) }
        assertFalse(stick.turnTo(120))
        assertTrue(stick.turnTo(155))
    }

    @Test
    fun stickReanchorsAfterEnteringTheCenterOrResetting() {
        val stick = StickClicks()
        assertFalse(stick.move(35f, 0f, 100f))
        assertTrue(stick.turnTo(31))
        assertFalse(stick.move(-34.9f, 0f, 100f))
        assertFalse(stick.turnTo(-90))
        assertTrue(stick.turnTo(-121))
        assertFalse(stick.move(0f, 0f, 100f))
        assertFalse(stick.turnTo(90))
        stick.reset()
        assertFalse(stick.turnTo(0))
        assertTrue(stick.turnTo(31))
    }

    @Test
    fun invalidStickTravelIsSilent() {
        val stick = StickClicks()
        assertFalse(stick.turnTo(0))
        assertFalse(stick.move(0f, 100f, 0f))
        assertFalse(stick.move(-100f, 0f, -10f))
    }

    @Test
    fun volumeLevelsRoundTripAndMissingOrUnknownValuesDefaultToNormal() {
        val gains = mapOf(
            ClickVolume.OFF to 0f, ClickVolume.SOFT to .32f,
            ClickVolume.NORMAL to .62f, ClickVolume.LOUD to .94f
        )
        assertEquals(gains.keys, ClickVolume.entries.toSet())
        for ((volume, gain) in gains) {
            assertEquals(volume, ClickVolume.saved(volume.name))
            assertEquals(volume.name, gain, volume.gain, 0f)
            for (cue in PadClick.entries) {
                val level = volume.gain * cue.gain
                if (volume == ClickVolume.OFF) assertEquals(0f, level, 0f)
                else assertTrue("$volume / $cue", level > 0f && level <= 1f)
            }
        }
        assertEquals(ClickVolume.NORMAL, ClickVolume.saved(null))
        assertEquals(ClickVolume.NORMAL, ClickVolume.saved("invalid"))
    }

    @Test
    fun threeSoundsAreShortMonoPcmWavesWithNoClippedSamples() {
        val sounds = mapOf(
            PadClick.TICK to (R.raw.click_tick to 14),
            PadClick.KEY to (R.raw.click_key to 21),
            PadClick.STOP to (R.raw.click_stop to 30)
        )
        assertEquals(sounds.keys, PadClick.entries.toSet())
        for ((cue, sound) in sounds) {
            val (rawId, durationMs) = sound
            assertEquals(cue.name, rawId, cue.raw)
            val name = "click_${cue.name.lowercase()}.wav"
            val file = listOf("src/main", "app/src/main", "../app/src/main")
                .map { File(it, "res/raw/$name") }.firstOrNull { it.isFile }
            val bytes = requireNotNull(file) { "Missing $name" }.readBytes()
            val wave = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
            fun tag() = String(ByteArray(4).also { wave.get(it) }, Charsets.US_ASCII)

            assertEquals(name, "RIFF", tag())
            assertEquals(name, bytes.size - 8, wave.int)
            assertEquals(name, "WAVE", tag())
            assertEquals(name, "fmt ", tag())
            assertEquals(name, 16, wave.int)
            assertEquals(name, 1, wave.short.toInt()) // PCM
            assertEquals(name, 1, wave.short.toInt()) // mono
            assertEquals(name, 48000, wave.int)
            assertEquals(name, 96000, wave.int)
            assertEquals(name, 2, wave.short.toInt())
            assertEquals(name, 16, wave.short.toInt())
            assertEquals(name, "data", tag())
            val size = wave.int
            assertEquals(name, durationMs * 48 * 2, size)
            assertEquals(name, size, wave.remaining())
            var peak = 0
            while (wave.hasRemaining()) peak = maxOf(peak, abs(wave.short.toInt()))
            assertTrue("$name peak=$peak", peak in 1 until Short.MAX_VALUE.toInt())
        }
    }
}
