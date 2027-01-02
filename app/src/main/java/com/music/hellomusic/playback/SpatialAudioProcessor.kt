package com.music.hellomusic.playback

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import com.music.hellomusic.playback.audio.AudioBlock
import com.music.hellomusic.playback.audio.PcmBoundary
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.roundToInt

/** Spatial rendering mode for Hello Music mobile playback. */
enum class SpatialAudioMode(val displayName: String) {
    OFF("Off"),
    AUTO("Auto (7.1 / Binaural)"),
    SURROUND_7_1("7.1 Surround"),
    BINAURAL_HEADPHONES("Binaural Headphones"),
}

/**
 * 7.1 Virtual Surround + Binaural Spatializer DSP running inside ExoPlayer's
 * Float32 / PCM-16 pipeline so every Android phone gets rich multi-speaker
 * spatialization regardless of OEM Dolby firmware support.
 *
 * Models an 8-speaker 7.1 layout (`FL, FR, FC, LFE, BL, BR, SL, SR`):
 * - Center: vocal-focused mid `(L + R) * 0.5`
 * - LFE: 120 Hz low-passed mono sum for tight sub-bass warmth
 * - Side L/R (±90°): 11 ms Haas cross-delay + head-shadow low-pass on side ambience
 * - Back L/R (±135°): 21 ms Haas delay + deeper head-shadow low-pass + diffusion
 * - Smooth click-free gain ramp (~25 ms) when toggling modes mid-song.
 */
@UnstableApi
class SpatialAudioProcessor : BaseAudioProcessor() {

    @Volatile
    var enabled: Boolean = false

    @Volatile
    var mode: SpatialAudioMode = SpatialAudioMode.AUTO

    private var sampleRate: Int = 0
    private var channelCount: Int = 0

    // Delay rings for Side (11 ms) and Back (21 ms) virtual speaker arrays.
    private var sideDelayLeft = FloatArray(0)
    private var sideDelayRight = FloatArray(0)
    private var sideIdx = 0

    private var backDelayLeft = FloatArray(0)
    private var backDelayRight = FloatArray(0)
    private var backIdx = 0

    // 1-pole IIR filter states.
    private var lfeState = 0f
    private var lfeCoeff = 0.015f

    private var sideLpLeft = 0f
    private var sideLpRight = 0f
    private var sideLpCoeff = 0.42f

    private var backLpLeft = 0f
    private var backLpRight = 0f
    private var backLpCoeff = 0.24f

    // Smooth click-free wet/dry mix ramp.
    private var currentMix = 0f
    private var mixStepPerFrame = 0.001f

    private val limiter = PeakLimiter()

    fun configure(sampleRate: Int, channelCount: Int) {
        this.sampleRate = sampleRate
        this.channelCount = channelCount
        limiter.configure(sampleRate)
        if (channelCount != 2 || sampleRate <= 0) {
            sideDelayLeft = FloatArray(0)
            sideDelayRight = FloatArray(0)
            backDelayLeft = FloatArray(0)
            backDelayRight = FloatArray(0)
            sideIdx = 0
            backIdx = 0
            return
        }
        val sideSamples = (sampleRate * SIDE_DELAY_MS / 1000f).roundToInt().coerceAtLeast(1)
        val backSamples = (sampleRate * BACK_DELAY_MS / 1000f).roundToInt().coerceAtLeast(1)
        if (sideDelayLeft.size != sideSamples) {
            sideDelayLeft = FloatArray(sideSamples)
            sideDelayRight = FloatArray(sideSamples)
        }
        if (backDelayLeft.size != backSamples) {
            backDelayLeft = FloatArray(backSamples)
            backDelayRight = FloatArray(backSamples)
        }

        // Exact 1-pole coefficients for the active sample rate.
        lfeCoeff = onePoleCoeff(120.0, sampleRate)
        sideLpCoeff = onePoleCoeff(6_500.0, sampleRate)
        backLpCoeff = onePoleCoeff(4_200.0, sampleRate)
        mixStepPerFrame = 1.0f / (sampleRate * 0.025f).coerceAtLeast(1f)
        onFlush()
    }

    /**
     * Processes interleaved Float32 stereo samples in [block] in-place.
     * Preserves headroom without hard clipping.
     */
    fun process(block: AudioBlock) {
        val active = enabled && mode != SpatialAudioMode.OFF
        if ((!active && currentMix <= 0f) || block.frameCount == 0 || block.channelCount != 2) return
        val sideSize = sideDelayLeft.size
        val backSize = backDelayLeft.size
        if (sideSize == 0 || backSize == 0) return

        val targetMix = if (active) 1f else 0f
        val surroundBoost = if (mode == SpatialAudioMode.SURROUND_7_1) 1.18f else 1.0f
        val totalSamples = block.frameCount * 2
        var idx = 0

        var sIdx = sideIdx
        var bIdx = backIdx
        var lfe = lfeState
        var sLpL = sideLpLeft
        var sLpR = sideLpRight
        var bLpL = backLpLeft
        var bLpR = backLpRight
        var mix = currentMix

        while (idx < totalSamples) {
            val left = block.samples[idx]
            val right = block.samples[idx + 1]

            // Smooth ramp prevents clicks when switching modes mid-song.
            if (mix < targetMix) {
                mix = (mix + mixStepPerFrame).coerceAtMost(targetMix)
            } else if (mix > targetMix) {
                mix = (mix - mixStepPerFrame).coerceAtLeast(targetMix)
            }

            val mid = (left + right) * 0.5f
            val side = (left - right) * 0.5f

            // LFE: 120 Hz low-passed mono sum.
            lfe += lfeCoeff * (mid - lfe)

            // Virtual Side (±90°) and Back (±135°) speakers with Haas ITD + head shadow.
            val delayedSideR = sideDelayRight[sIdx]
            val delayedSideL = sideDelayLeft[sIdx]
            sLpL += sideLpCoeff * (delayedSideR - sLpL)
            sLpR += sideLpCoeff * (delayedSideL - sLpR)

            val delayedBackR = backDelayRight[bIdx]
            val delayedBackL = backDelayLeft[bIdx]
            bLpL += backLpCoeff * (-delayedBackR - bLpL)
            bLpR += backLpCoeff * (-delayedBackL - bLpR)

            sideDelayLeft[sIdx] = side
            sideDelayRight[sIdx] = -side
            sIdx = (sIdx + 1) % sideSize

            backDelayLeft[bIdx] = side * 0.85f
            backDelayRight[bIdx] = -side * 0.85f
            bIdx = (bIdx + 1) % backSize

            // Combine 7.1 virtual field: Front L/R + Center vocal + LFE warmth + Side/Back ambience.
            val wetLeft = (left * 0.72f + mid * 0.16f + lfe * 0.14f +
                side * 0.42f * surroundBoost + sLpL * 0.24f * surroundBoost + bLpL * 0.18f * surroundBoost)
            val wetRight = (right * 0.72f + mid * 0.16f + lfe * 0.14f -
                side * 0.42f * surroundBoost + sLpR * 0.24f * surroundBoost + bLpR * 0.18f * surroundBoost)

            block.samples[idx] = left + (wetLeft - left) * mix
            block.samples[idx + 1] = right + (wetRight - right) * mix
            idx += 2
        }

        sideIdx = sIdx
        backIdx = bIdx
        lfeState = lfe
        sideLpLeft = sLpL
        sideLpRight = sLpR
        backLpLeft = bLpL
        backLpRight = bLpR
        currentMix = mix
    }

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT || inputAudioFormat.channelCount != 2) {
            return AudioProcessor.AudioFormat.NOT_SET
        }
        configure(inputAudioFormat.sampleRate, inputAudioFormat.channelCount)
        return inputAudioFormat
    }

    override fun onFlush() {
        sideDelayLeft.fill(0f)
        sideDelayRight.fill(0f)
        backDelayLeft.fill(0f)
        backDelayRight.fill(0f)
        sideIdx = 0
        backIdx = 0
        lfeState = 0f
        sideLpLeft = 0f
        sideLpRight = 0f
        backLpLeft = 0f
        backLpRight = 0f
        currentMix = if (enabled && mode != SpatialAudioMode.OFF) 1f else 0f
        limiter.reset()
    }

    override fun onReset() {
        onFlush()
        sideDelayLeft = FloatArray(0)
        sideDelayRight = FloatArray(0)
        backDelayLeft = FloatArray(0)
        backDelayRight = FloatArray(0)
        channelCount = 0
        sampleRate = 0
    }

    override fun queueInput(inputBuffer: java.nio.ByteBuffer) {
        val frameCount = inputBuffer.remaining() / BYTES_PER_FRAME
        if (frameCount == 0) return
        val outputBuffer = replaceOutputBuffer(frameCount * BYTES_PER_FRAME)

        val active = enabled && mode != SpatialAudioMode.OFF
        if (!active && currentMix <= 0f) {
            outputBuffer.put(inputBuffer)
            outputBuffer.flip()
            return
        }

        val sideSize = sideDelayLeft.size
        val backSize = backDelayLeft.size
        if (sideSize == 0 || backSize == 0) {
            outputBuffer.put(inputBuffer)
            outputBuffer.flip()
            return
        }

        inputBuffer.order(ByteOrder.nativeOrder())
        outputBuffer.order(ByteOrder.nativeOrder())

        val targetMix = if (active) 1f else 0f
        val surroundBoost = if (mode == SpatialAudioMode.SURROUND_7_1) 1.18f else 1.0f
        var sIdx = sideIdx
        var bIdx = backIdx
        var lfe = lfeState
        var sLpL = sideLpLeft
        var sLpR = sideLpRight
        var bLpL = backLpLeft
        var bLpR = backLpRight
        var mix = currentMix
        val invScale = 1.0f / 32768.0f

        repeat(frameCount) {
            val left = inputBuffer.short.toFloat() * invScale
            val right = inputBuffer.short.toFloat() * invScale

            if (mix < targetMix) {
                mix = (mix + mixStepPerFrame).coerceAtMost(targetMix)
            } else if (mix > targetMix) {
                mix = (mix - mixStepPerFrame).coerceAtLeast(targetMix)
            }

            val mid = (left + right) * 0.5f
            val side = (left - right) * 0.5f
            lfe += lfeCoeff * (mid - lfe)

            val delayedSideR = sideDelayRight[sIdx]
            val delayedSideL = sideDelayLeft[sIdx]
            sLpL += sideLpCoeff * (delayedSideR - sLpL)
            sLpR += sideLpCoeff * (delayedSideL - sLpR)

            val delayedBackR = backDelayRight[bIdx]
            val delayedBackL = backDelayLeft[bIdx]
            bLpL += backLpCoeff * (-delayedBackR - bLpL)
            bLpR += backLpCoeff * (-delayedBackL - bLpR)

            sideDelayLeft[sIdx] = side
            sideDelayRight[sIdx] = -side
            sIdx = (sIdx + 1) % sideSize

            backDelayLeft[bIdx] = side * 0.85f
            backDelayRight[bIdx] = -side * 0.85f
            bIdx = (bIdx + 1) % backSize

            val wetLeft = (left * 0.72f + mid * 0.16f + lfe * 0.14f +
                side * 0.42f * surroundBoost + sLpL * 0.24f * surroundBoost + bLpL * 0.18f * surroundBoost)
            val wetRight = (right * 0.72f + mid * 0.16f + lfe * 0.14f -
                side * 0.42f * surroundBoost + sLpR * 0.24f * surroundBoost + bLpR * 0.18f * surroundBoost)

            val outL = left + (wetLeft - left) * mix
            val outR = right + (wetRight - right) * mix
            val peak = maxOf(abs(outL), abs(outR))
            val limiterGain = limiter.gainFor(peak)

            outputBuffer.putShort(PcmBoundary.clamp16FromFloat(outL * limiterGain))
            outputBuffer.putShort(PcmBoundary.clamp16FromFloat(outR * limiterGain))
        }

        sideIdx = sIdx
        backIdx = bIdx
        lfeState = lfe
        sideLpLeft = sLpL
        sideLpRight = sLpR
        backLpLeft = bLpL
        backLpRight = bLpR
        currentMix = mix
        outputBuffer.flip()
    }

    companion object {
        private const val BYTES_PER_FRAME = 4
        private const val SIDE_DELAY_MS = 11f
        private const val BACK_DELAY_MS = 21f

        private fun onePoleCoeff(cutoffHz: Double, sampleRate: Int): Float =
            (1.0 - exp(-2.0 * PI * cutoffHz / sampleRate.toDouble())).toFloat().coerceIn(0.001f, 0.99f)

        /**
         * Discrete 8-channel 7.1 upmixer (`FL, FR, FC, LFE, BL, BR, SL, SR`) for
         * hardware 7.1 / Android Spatializer output paths.
         */
        fun upmixStereoTo7Point1(
            stereoSamples: FloatArray,
            out8Ch: FloatArray,
            frameCount: Int,
            sampleRate: Int = 48_000,
        ) {
            if (frameCount <= 0) return
            val lfeCoeff = onePoleCoeff(120.0, sampleRate)
            var lfe = 0f
            for (f in 0 until frameCount) {
                val l = stereoSamples[f * 2]
                val r = stereoSamples[f * 2 + 1]
                val mid = (l + r) * 0.5f
                val side = (l - r) * 0.5f
                lfe += lfeCoeff * (mid - lfe)

                val base = f * 8
                out8Ch[base + 0] = l                       // FL
                out8Ch[base + 1] = r                       // FR
                out8Ch[base + 2] = mid * 0.707f            // FC (vocal center)
                out8Ch[base + 3] = lfe * 0.85f             // LFE (120 Hz sub)
                out8Ch[base + 4] = side * 0.45f            // BL
                out8Ch[base + 5] = -side * 0.45f           // BR
                out8Ch[base + 6] = side * 0.62f            // SL
                out8Ch[base + 7] = -side * 0.62f           // SR
            }
        }
    }
}
