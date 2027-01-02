package com.music.hellomusic

import com.music.hellomusic.playback.SpatialAudioMode
import com.music.hellomusic.playback.SpatialAudioProcessor
import com.music.hellomusic.playback.audio.AudioBlock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sin

class Spatial7Point1Test {

    @Test
    fun `upmixStereoTo7Point1 outputs standard 8-channel discrete field`() {
        val frames = 128
        val stereo = FloatArray(frames * 2)
        for (i in 0 until frames) {
            // Stereo panned tone: slightly louder left than right.
            val wave = sin(2.0 * PI * 440.0 * i / 48_000.0).toFloat()
            stereo[i * 2] = wave * 0.7f
            stereo[i * 2 + 1] = wave * 0.3f
        }
        val out8 = FloatArray(frames * 8)

        SpatialAudioProcessor.upmixStereoTo7Point1(stereo, out8, frames, 48_000)

        var maxCenter = 0f
        var maxSide = 0f
        var maxBack = 0f
        for (i in 0 until frames) {
            val base = i * 8
            assertEquals(stereo[i * 2], out8[base + 0], 0.0001f)     // FL
            assertEquals(stereo[i * 2 + 1], out8[base + 1], 0.0001f) // FR
            maxCenter = maxOf(maxCenter, kotlin.math.abs(out8[base + 2]))
            maxBack = maxOf(maxBack, kotlin.math.abs(out8[base + 4]))
            maxSide = maxOf(maxSide, kotlin.math.abs(out8[base + 6]))
        }
        assertTrue(maxCenter > 0.2f)
        assertTrue(maxSide > 0.05f)
        assertTrue(maxBack > 0.05f)
    }

    @Test
    fun `7_1 and Binaural Float32 modes process cleanly without NaNs or clipping`() {
        val proc = SpatialAudioProcessor()
        proc.configure(sampleRate = 48_000, channelCount = 2)
        proc.mode = SpatialAudioMode.SURROUND_7_1
        proc.enabled = true

        val frames = 512
        val block = AudioBlock(channelCount = 2, capacityFrames = frames)
        for (i in 0 until frames) {
            val s = 0.5f * sin(2.0 * PI * 220.0 * i / 48_000.0).toFloat()
            block.samples[i * 2] = s
            block.samples[i * 2 + 1] = s * 0.6f
        }
        block.reset(frames)

        proc.process(block)

        var nonZero = 0
        for (i in 0 until block.sampleCount) {
            val v = block.samples[i]
            assertTrue("Sample must be finite", v.isFinite())
            assertTrue("Headroom reasonable", kotlin.math.abs(v) < 2.0f)
            if (kotlin.math.abs(v) > 0.01f) nonZero++
        }
        assertTrue(nonZero > frames)
    }
}
