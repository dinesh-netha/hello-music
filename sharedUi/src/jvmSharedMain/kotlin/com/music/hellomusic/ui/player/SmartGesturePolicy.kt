package com.music.hellomusic.ui.player

/**
 * Configurable Smart Gesture settings for Now Playing and Music Video playback.
 * Shared across JVM/Android UI without bloating [NowPlayingScreen].
 */
data class SmartGestureConfig(
    val swipeArtworkToSkip: Boolean = true,
    val doubleTapArtworkToLike: Boolean = true,
    val longPressArtworkForInfo: Boolean = true,
    val swipeUpForQueue: Boolean = true,
    val swipeDownToMinimize: Boolean = true,
    val doubleTapVideoToSeek: Boolean = true,
    val singleTapVideoTogglesControls: Boolean = true,
    val longPressProgressForMoment: Boolean = true,
    val pinchArtworkForImmersive: Boolean = true,
)

enum class VideoSeekZone {
    REWIND_10S,
    CENTER_NONE,
    FORWARD_10S,
}

object SmartGesturePolicy {
    const val VIDEO_SEEK_STEP_MS: Long = 10_000L

    /**
     * Splits video surface horizontally into left 35% (rewind), center 30% (no seek),
     * and right 35% (forward) so double-tap seeking never steals center taps.
     */
    fun classifyVideoDoubleTap(tapX: Float, widthPx: Float): VideoSeekZone {
        if (widthPx <= 0f) return VideoSeekZone.CENTER_NONE
        val ratio = (tapX / widthPx).coerceIn(0f, 1f)
        return when {
            ratio < 0.35f -> VideoSeekZone.REWIND_10S
            ratio > 0.65f -> VideoSeekZone.FORWARD_10S
            else -> VideoSeekZone.CENTER_NONE
        }
    }

    fun computeVideoSeekTargetMs(
        currentPositionMs: Long,
        durationMs: Long,
        zone: VideoSeekZone,
    ): Long? {
        val delta = when (zone) {
            VideoSeekZone.REWIND_10S -> -VIDEO_SEEK_STEP_MS
            VideoSeekZone.FORWARD_10S -> VIDEO_SEEK_STEP_MS
            VideoSeekZone.CENTER_NONE -> return null
        }
        val upper = if (durationMs > 0L) durationMs else Long.MAX_VALUE
        return (currentPositionMs + delta).coerceIn(0L, upper)
    }
}
