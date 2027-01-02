package com.music.hellomusic.playback.audio

/**
 * Lightweight Float32 mid-channel vocal reducer for Hello Karaoke.
 *
 * Self-bypasses with a single volatile read when [enabled] is false so
 * normal / bit-perfect playback is completely untouched. When enabled on
 * stereo audio, attenuates center-panned mid vocal frequencies while keeping
 * stereo instruments (side signal) and low-frequency bass energy intact.
 */
object KaraokeVocalReducer {
    @Volatile
    var enabled: Boolean = false

    /** Attenuation factor for center-panned mid/high vocal energy (0 = full cancel, 1 = dry). */
    private const val MID_KEEP = 0.22f
    private const val BASS_KEEP = 0.78f

    private var lpState = 0f

    fun reset() {
        lpState = 0f
    }

    fun process(block: AudioBlock, sampleRate: Int) {
        if (!enabled || block.channelCount < 2 || block.frameCount <= 0) return
        val data = block.samples
        val ch = block.channelCount
        val frames = block.frameCount
        // Simple 1-pole low-pass around ~180 Hz to preserve center-panned kick/bass.
        val sr = if (sampleRate > 0) sampleRate.toFloat() else 48_000f
        val alpha = (2f * kotlin.math.PI.toFloat() * 180f / sr).coerceIn(0.005f, 0.25f)
        var lp = lpState

        var idx = 0
        for (i in 0 until frames) {
            val l = data[idx]
            val r = data[idx + 1]
            val mid = 0.5f * (l + r)
            val side = 0.5f * (l - r)
            lp += alpha * (mid - lp)
            val midHigh = mid - lp
            val shapedMid = lp * BASS_KEEP + midHigh * MID_KEEP
            data[idx] = (shapedMid + side).coerceIn(-1.5f, 1.5f)
            data[idx + 1] = (shapedMid - side).coerceIn(-1.5f, 1.5f)
            idx += ch
        }
        lpState = lp
    }
}
