package com.music.hellomusic

import com.music.hellomusic.playback.audio.AudioBlock
import com.music.hellomusic.playback.audio.DspChain
import com.music.hellomusic.playback.audio.dspNeedsLimiter
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AudioListeningModeTest {

    @Test
    fun `idle DspChain passes float samples byte-identical in Pure mode`() {
        val chain = DspChain()
        chain.configure(sampleRate = 48_000, channelCount = 2)
        val input = floatArrayOf(0.25f, -0.50f, 0.75f, -0.125f, 0.0f, 0.99f)
        val block = AudioBlock(channelCount = 2, capacityFrames = 3)
        input.copyInto(block.samples)
        block.reset(frames = 3)

        chain.process(block)

        assertArrayEquals(input, block.samples.copyOf(6), 0.0f)
    }

    @Test
    fun `dspNeedsLimiter engages whenever any shaping stage is active`() {
        assertFalse(
            dspNeedsLimiter(
                equalizerShaping = false,
                spatialEnabled = false,
                transitionFiltering = false,
                echoEngaged = false,
            ),
        )
        assertTrue(
            dspNeedsLimiter(
                equalizerShaping = true,
                spatialEnabled = false,
                transitionFiltering = false,
                echoEngaged = false,
            ),
        )
    }
}
