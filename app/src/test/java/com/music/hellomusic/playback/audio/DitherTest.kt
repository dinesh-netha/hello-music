package com.music.hellomusic.playback.audio

import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.audio.AudioSink
import com.music.hellomusic.playback.EqualizerProcessor
import com.music.hellomusic.playback.LoudnessProcessor
import com.music.hellomusic.playback.SpatialAudioProcessor
import com.music.hellomusic.playback.TransitionFilterProcessor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

/**
 * 16-bit audio turned down by the loudness stage and written back as 16-bit.
 *
 * Rounded bare, a quiet tone picks up harmonics; with dither the error is
 * noise that has nothing to do with the tone. Measured at the third and fifth
 * harmonic, where bare rounding puts most of it.
 */
@androidx.annotation.OptIn(UnstableApi::class)
class DitherTest {

    @Test
    fun `a gain change on 16-bit audio leaves no harmonics behind`() {
        val out = through(gain = GAIN)
        val bare = tone().map { (it * GAIN).roundToInt() / 32768.0 }

        val tone = levelDb(out, 1)
        val dithered = maxOf(levelDb(out, 3), levelDb(out, 5)) - tone
        val undithered = maxOf(levelDb(bare, 3), levelDb(bare, 5)) - tone
        println("DITHER harmonics: bare %.1f dB, dithered %.1f dB below the tone".format(undithered, dithered))

        assertTrue("undithered rounding should distort here: $undithered dB", undithered > -40)
        // The dither is random, so the level left at a harmonic varies from run to run, by 33 dB
        // below the bare one on average. At 25 dB about one run in 300 failed by chance.
        assertTrue("dithered $dithered dB vs $undithered dB", dithered < undithered - 20)
    }

    /** A clean 16-bit tone: itself dithered, as a mastered file is, so any harmonic found was added here. */
    private fun tone(): List<Int> {
        val noise = Random(1)
        return List(FRAMES) {
            (PEAK * sin(2 * PI * CYCLES * it / FRAMES) + noise.nextDouble() - noise.nextDouble()).roundToInt()
        }
    }

    private fun through(gain: Float): List<Double> {
        val delegate = PrecisionAudioSinkTest.FakeAudioSink()
        val loudness = LoudnessProcessor().apply { gainFor = { gain } }
        val sink = PrecisionAudioSink(
            delegate = delegate,
            dspChain = DspChain(SpatialAudioProcessor(), EqualizerProcessor(), TransitionFilterProcessor(), loudness),
            enableFloatOutput = false,
        )
        sink.configure(
            AudioSink.AudioSinkConfig.Builder(
                Format.Builder()
                    .setSampleMimeType(MimeTypes.AUDIO_RAW)
                    .setPcmEncoding(C.ENCODING_PCM_16BIT)
                    .setChannelCount(2)
                    .setSampleRate(48_000)
                    .build(),
            ).build(),
        )
        loudness.track("a", null)
        val left = mutableListOf<Double>()
        for (chunk in tone().chunked(CHUNK)) {
            val input = ByteBuffer.allocateDirect(chunk.size * 4).order(ByteOrder.nativeOrder())
            chunk.forEach { input.putShort(it.toShort()).putShort(it.toShort()) }
            input.flip()
            sink.handleBuffer(input, 0L, 1)
            val written = delegate.lastHandledBuffer!!.duplicate().order(ByteOrder.LITTLE_ENDIAN)
            written.rewind()
            while (written.remaining() >= 4) {
                left += written.short / 32768.0
                written.short
            }
        }
        assertEquals(FRAMES, left.size)
        return left
    }

    /** Level of the [harmonic]th multiple of the tone, in dB. */
    private fun levelDb(samples: List<Double>, harmonic: Int): Double {
        var re = 0.0
        var im = 0.0
        samples.forEachIndexed { i, v ->
            val w = 2 * PI * CYCLES * harmonic * i / FRAMES
            re += v * cos(w)
            im += v * sin(w)
        }
        return 10 * log10((re * re + im * im) / (FRAMES.toDouble() * FRAMES) + 1e-30)
    }

    private companion object {
        const val FRAMES = 1 shl 17
        const val CHUNK = 1_024
        const val CYCLES = 1_201

        /** Quiet enough that, turned down by [GAIN], rounding is a large part of the signal. */
        const val GAIN = 0.12f
        const val PEAK = 20.0
    }
}
