package com.music.hellomusic.ui.tv.audio

import android.media.audiofx.Equalizer
import android.media.audiofx.LoudnessEnhancer
import android.media.audiofx.Virtualizer
import com.music.hellomusic.data.DebugLog as Log
import kotlin.math.roundToInt

/**
 * Spatial Audio & Sound Clarity DSP Engine for Android TV speakers, soundbars, and headphones.
 * Combines 3D stereo widening (Virtualizer) with a balanced TV Clarity EQ curve
 * (clean low-end, reduced boxy low-mids, crisp vocal presence, and airy highs)
 * plus subtle loudness clarity enhancement.
 */
object TvSpatialAudioEngine {
    private const val TAG = "TvSpatialAudioEngine"
    private var virtualizer: Virtualizer? = null
    private var equalizer: Equalizer? = null
    private var loudnessEnhancer: LoudnessEnhancer? = null
    private var isEnabled = true

    fun attach(audioSessionId: Int) {
        if (audioSessionId == 0) return
        try {
            release()
            virtualizer = Virtualizer(0, audioSessionId).apply {
                if (strengthSupported) {
                    setStrength(850.toShort())
                }
                enabled = isEnabled
            }
            equalizer = Equalizer(0, audioSessionId).apply {
                applyClarityCurve(this)
                enabled = isEnabled
            }
            loudnessEnhancer = runCatching {
                LoudnessEnhancer(audioSessionId).apply {
                    setTargetGain(150) // +1.5 dB gentle clarity lift
                    enabled = isEnabled
                }
            }.getOrNull()
            Log.d(TAG, "Attached TV Spatial + Sound Clarity DSP to session $audioSessionId (enabled=$isEnabled)")
        } catch (e: Exception) {
            Log.w(TAG, "Failed to attach TV Sound Clarity DSP: ${e.message}")
        }
    }

    private fun applyClarityCurve(eq: Equalizer) {
        val bands = eq.numberOfBands.toInt()
        if (bands <= 0) return
        val range = eq.bandLevelRange
        val minMb = range[0].toInt()
        val maxMb = range[1].toInt()
        for (band in 0 until bands) {
            val centerHz = eq.getCenterFreq(band.toShort()) / 1000
            val targetMb = when {
                centerHz < 120 -> 150    // +1.5 dB controlled bass warmth
                centerHz < 450 -> -80    // -0.8 dB trim TV cabinet boxiness
                centerHz < 1800 -> 60    // +0.6 dB natural midrange
                centerHz < 5500 -> 220   // +2.2 dB vocal & instrument clarity
                else -> 200              // +2.0 dB air & sparkle
            }.coerceIn(minMb, maxMb)
            eq.setBandLevel(band.toShort(), targetMb.toShort())
        }
    }

    fun setEnabled(enabled: Boolean) {
        isEnabled = enabled
        try {
            virtualizer?.enabled = enabled
            equalizer?.enabled = enabled
            loudnessEnhancer?.enabled = enabled
            Log.d(TAG, "TV Sound Clarity & Spatial Audio enabled set to: $enabled")
        } catch (e: Exception) {
            Log.w(TAG, "Failed to set TV Sound Clarity state: ${e.message}")
        }
    }

    fun release() {
        runCatching { virtualizer?.release() }
        virtualizer = null
        runCatching { equalizer?.release() }
        equalizer = null
        runCatching { loudnessEnhancer?.release() }
        loudnessEnhancer = null
    }
}
