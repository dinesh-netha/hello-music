package com.music.hellomusic.ui.lockscreen

import androidx.media3.common.Player
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/** What the lock screen is showing. */
enum class LockScreenMode {
    /** The listener's photo, the clock and the buttons. */
    WALLPAPER,
    /** The player, playing (or buffering, or between two songs). */
    MUSIC_PLAYING,
    /** The player, paused: its card goes by itself in a moment, or can be swiped away at once. */
    MUSIC_PAUSED,
    /** A finger is carrying the paused card off. */
    MUSIC_DISMISSING,
    /** On the way from one of the others to another. */
    TRANSITIONING,
}

/** What the lock screen needs to know of the Media3 player, which is the only place it is known from. */
internal data class LockPlayback(
    val hasTrack: Boolean,
    val playWhenReady: Boolean,
    @param:Player.State val state: Int,
    val hasNext: Boolean,
) {
    /**
     * Sound is wanted and on its way or here. Buffering, seeking, a change of
     * track and losing the speaker for a moment to another app all leave
     * [playWhenReady] on, so none of them counts as stopping.
     */
    val playing: Boolean get() = hasTrack && playWhenReady && state != Player.STATE_ENDED && state != Player.STATE_IDLE

    /** Nothing is left to play. */
    val over: Boolean get() = !hasTrack || (state == Player.STATE_ENDED && !hasNext)

    companion object {
        val NONE = LockPlayback(hasTrack = false, playWhenReady = false, state = Player.STATE_IDLE, hasNext = false)

        fun of(player: Player) = LockPlayback(
            hasTrack = player.mediaItemCount > 0,
            playWhenReady = player.playWhenReady,
            state = player.playbackState,
            hasNext = player.hasNextMediaItem(),
        )
    }
}

/**
 * Turns what the player does into what the lock screen shows: always one of
 * [LockScreenMode.WALLPAPER], [LockScreenMode.MUSIC_PLAYING] and
 * [LockScreenMode.MUSIC_PAUSED], the other two being the screen's own business
 * ([LockScreenBlend]).
 *
 * It outlives the lock screen, so a card swiped away stays away through the
 * screen going off and on, until something plays again.
 */
internal class LockScreenModes(
    private val scope: CoroutineScope,
    private val settleMs: Long = END_SETTLE_MS,
    private val pausedMs: Long = PAUSED_STAY_MS,
) {
    private val _mode = MutableStateFlow(LockScreenMode.WALLPAPER)
    val mode: StateFlow<LockScreenMode> = _mode

    private val _attached = MutableStateFlow(false)

    /** There is a playback service to control. Without one, asking for a controller would start it. */
    val attached: StateFlow<Boolean> = _attached

    private var ending: Job? = null

    /** Counts down a paused card. */
    private var leaving: Job? = null

    /** The player changed, or a new one is there. */
    fun report(playback: LockPlayback) {
        _attached.value = true
        when {
            playback.playing -> show(LockScreenMode.MUSIC_PLAYING)
            playback.over -> end()
            // A queue put back after a restart, never played here, is no reason
            // for a card on an everyday lock screen; nor is one swiped away.
            // Anything done to a paused song, such as a seek, gives its card the full time again.
            _mode.value != LockScreenMode.WALLPAPER -> {
                show(LockScreenMode.MUSIC_PAUSED)
                leaving = scope.launch {
                    delay(pausedMs)
                    leaving = null
                    dismiss()
                }
            }
        }
    }

    /** The playback service has gone, and the player with it. */
    fun detach() {
        _attached.value = false
        end()
    }

    /**
     * The paused card was swiped away. Nothing else changes: not the song, its
     * place, or the queue. False if the song is no longer paused.
     */
    fun dismiss(): Boolean {
        if (_mode.value != LockScreenMode.MUSIC_PAUSED) return _mode.value == LockScreenMode.WALLPAPER
        show(LockScreenMode.WALLPAPER)
        return true
    }

    private fun show(mode: LockScreenMode) {
        ending?.cancel()
        ending = null
        leaving?.cancel()
        leaving = null
        _mode.value = mode
    }

    /**
     * Waits a little before believing it: one song can be over a moment before
     * the next is added to the queue.
     */
    private fun end() {
        if (_mode.value == LockScreenMode.WALLPAPER || ending?.isActive == true) return
        ending = scope.launch {
            delay(settleMs)
            ending = null
            _mode.value = LockScreenMode.WALLPAPER
        }
    }
}

/** How long the music has to have been over for the wallpaper to come back. */
internal const val END_SETTLE_MS = 2500L

/** How long a paused card stays before the photo takes over: time enough to press play again. */
internal const val PAUSED_STAY_MS = 3000L

/** What to show when the screen goes off or on, given the settings. Null for the system's own lock screen. */
internal fun lockScreenToShow(
    mode: LockScreenMode,
    /** A photo is set and wanted. */
    wallpaper: Boolean,
    /** The player is wanted over the lock screen. */
    player: Boolean,
    /** A paused track brings the player up even without a wallpaper. */
    playerWhenPaused: Boolean,
    /** A track is loaded, played here or not. */
    hasTrack: Boolean,
): LockScreenMode? = when {
    mode == LockScreenMode.MUSIC_PLAYING -> if (player) mode else null
    wallpaper -> if (player) mode else LockScreenMode.WALLPAPER
    player && playerWhenPaused && hasTrack -> LockScreenMode.MUSIC_PAUSED
    else -> null
}
