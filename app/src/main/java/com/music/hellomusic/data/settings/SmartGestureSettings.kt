package com.music.hellomusic.data.settings

import android.content.Context
import android.content.SharedPreferences
import com.music.hellomusic.ui.player.SmartGestureConfig
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Persistent preferences for Hello Music's Smart Gesture System (Phase 13),
 * kept in its own store rather than expanding [AppSettings.kt].
 */
object SmartGestureSettings {
    private const val PREFS_NAME = "hellomusic_smart_gestures"
    private const val KEY_SWIPE_SKIP = "swipe_artwork_skip"
    private const val KEY_DOUBLE_TAP_LIKE = "double_tap_like"
    private const val KEY_LONG_PRESS_INFO = "long_press_info"
    private const val KEY_SWIPE_QUEUE = "swipe_up_queue"
    private const val KEY_SWIPE_MINIMIZE = "swipe_down_minimize"
    private const val KEY_VIDEO_DOUBLE_TAP_SEEK = "video_double_tap_seek"
    private const val KEY_VIDEO_SINGLE_TAP = "video_single_tap"
    private const val KEY_LONG_PRESS_MOMENT = "long_press_moment"
    private const val KEY_PINCH_IMMERSIVE = "pinch_immersive"

    private val _config = MutableStateFlow(SmartGestureConfig())
    val config: StateFlow<SmartGestureConfig> = _config.asStateFlow()

    @Volatile
    private var prefs: SharedPreferences? = null

    fun init(context: Context) {
        val p = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs = p
        _config.value = SmartGestureConfig(
            swipeArtworkToSkip = p.getBoolean(KEY_SWIPE_SKIP, true),
            doubleTapArtworkToLike = p.getBoolean(KEY_DOUBLE_TAP_LIKE, true),
            longPressArtworkForInfo = p.getBoolean(KEY_LONG_PRESS_INFO, true),
            swipeUpForQueue = p.getBoolean(KEY_SWIPE_QUEUE, true),
            swipeDownToMinimize = p.getBoolean(KEY_SWIPE_MINIMIZE, true),
            doubleTapVideoToSeek = p.getBoolean(KEY_VIDEO_DOUBLE_TAP_SEEK, true),
            singleTapVideoTogglesControls = p.getBoolean(KEY_VIDEO_SINGLE_TAP, true),
            longPressProgressForMoment = p.getBoolean(KEY_LONG_PRESS_MOMENT, true),
            pinchArtworkForImmersive = p.getBoolean(KEY_PINCH_IMMERSIVE, true),
        )
    }

    fun update(transform: (SmartGestureConfig) -> SmartGestureConfig) {
        val next = transform(_config.value)
        _config.value = next
        prefs?.edit()
            ?.putBoolean(KEY_SWIPE_SKIP, next.swipeArtworkToSkip)
            ?.putBoolean(KEY_DOUBLE_TAP_LIKE, next.doubleTapArtworkToLike)
            ?.putBoolean(KEY_LONG_PRESS_INFO, next.longPressArtworkForInfo)
            ?.putBoolean(KEY_SWIPE_QUEUE, next.swipeUpForQueue)
            ?.putBoolean(KEY_SWIPE_MINIMIZE, next.swipeDownToMinimize)
            ?.putBoolean(KEY_VIDEO_DOUBLE_TAP_SEEK, next.doubleTapVideoToSeek)
            ?.putBoolean(KEY_VIDEO_SINGLE_TAP, next.singleTapVideoTogglesControls)
            ?.putBoolean(KEY_LONG_PRESS_MOMENT, next.longPressProgressForMoment)
            ?.putBoolean(KEY_PINCH_IMMERSIVE, next.pinchArtworkForImmersive)
            ?.apply()
    }
}
