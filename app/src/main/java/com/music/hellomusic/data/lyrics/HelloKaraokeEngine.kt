package com.music.hellomusic.data.lyrics

enum class LyricDisplayMode {
    ORIGINAL,
    ROMANIZED,
    TRANSLATED,
    SIMULTANEOUS_BILINGUAL,
}

data class LyricLoopRange(
    val startMs: Long,
    val endMs: Long,
    val label: String = "Verse Loop",
) {
    val isValid: Boolean get() = endMs > startMs
}

data class BilingualLyricRow(
    val timestampMs: Long,
    val primaryText: String,
    val secondaryText: String? = null,
)

/**
 * Karaoke & intelligent lyrics coordinator (Phase 8).
 * Supports bilingual display, verse/chorus looping, speed adjustment, and
 * honest pitch comparison (returns null when reference pitch is unavailable).
 */
object HelloKaraokeEngine {
    const val MIN_SPEED = 0.5f
    const val MAX_SPEED = 1.5f

    fun clampPlaybackSpeed(speed: Float): Float = speed.coerceIn(MIN_SPEED, MAX_SPEED)

    fun formatBilingualRow(
        timestampMs: Long,
        original: String,
        romanized: String?,
        translated: String?,
        mode: LyricDisplayMode,
    ): BilingualLyricRow = when (mode) {
        LyricDisplayMode.ORIGINAL -> BilingualLyricRow(timestampMs, original, null)
        LyricDisplayMode.ROMANIZED -> BilingualLyricRow(
            timestampMs = timestampMs,
            primaryText = romanized?.takeIf { it.isNotBlank() } ?: original,
            secondaryText = null,
        )
        LyricDisplayMode.TRANSLATED -> BilingualLyricRow(
            timestampMs = timestampMs,
            primaryText = translated?.takeIf { it.isNotBlank() } ?: original,
            secondaryText = null,
        )
        LyricDisplayMode.SIMULTANEOUS_BILINGUAL -> BilingualLyricRow(
            timestampMs = timestampMs,
            primaryText = original,
            secondaryText = translated?.takeIf { it.isNotBlank() }
                ?: romanized?.takeIf { it.isNotBlank() },
        )
    }

    /** Returns true when playback should loop back to [loopRange.startMs]. */
    fun shouldLoopBack(positionMs: Long, loopRange: LyricLoopRange?): Boolean =
        loopRange != null && loopRange.isValid && positionMs >= loopRange.endMs

    /**
     * Computes singing pitch accuracy in [0, 100] only when both measured and
     * reference fundamental frequencies (Hz) are positive and valid; returns null
     * otherwise so scores are never fabricated.
     */
    fun computePitchAccuracyOrNull(measuredHz: Float?, referenceHz: Float?): Int? {
        if (measuredHz == null || referenceHz == null) return null
        if (measuredHz <= 0f || referenceHz <= 0f) return null
        val ratio = measuredHz / referenceHz
        val semitoneDiff = kotlin.math.abs(12.0 * kotlin.math.ln(ratio.toDouble()) / kotlin.math.ln(2.0))
        return (100.0 - semitoneDiff * 18.0).toInt().coerceIn(0, 100)
    }
}
