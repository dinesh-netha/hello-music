// Lock screen player from BitChord (https://github.com/TeamBitChord/BitChord),
// GPL-3.0, commit 7709344. Adapted for Hello Music, January 2027.

package com.music.hellomusic.ui.lockscreen

import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.util.Log
import androidx.core.content.ContextCompat
import androidx.media3.common.Player
import android.media.AudioManager
import com.music.hellomusic.data.settings.AppSettings
import com.music.hellomusic.data.wallpaper.LockWallpaper
import com.music.hellomusic.data.wallpaper.LockWallpaperImages
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * When the lock screen player comes up, driven by the playback service's
 * screen receiver.
 *
 * Android has no API for replacing the keyguard, so the player is an activity
 * that stands *over* it ([LockScreenActivity], `showWhenLocked`): the system
 * lock screen is still there underneath, still holding the PIN, the pattern and
 * the fingerprint, and swiping the player away hands over to it.
 *
 * Started on screen-off rather than screen-on so the player is already drawn
 * by the time the screen lights up, with no frame of the system lock screen
 * first, other than the moment its face unlock needs. Screen-on covers the cases screen-off missed: a keyguard that locks a
 * few seconds after the screen goes dark, or a start the system deferred.
 */
internal object LockScreenController {

    /** Whether the player is on screen. The Dynamic Island stays away while it is. */
    val visible = MutableStateFlow(false)

    var isVisible: Boolean
        get() = visible.value
        set(value) { visible.value = value }

    /**
     * The listener swiped the player away to the system lock screen and has
     * not unlocked since. Holds it down for the rest of this lock, so waking
     * the screen again doesn't put back what they just put away.
     */
    @Volatile
    var dismissedWhileLocked: Boolean = false

    /** The player is made and holds back for the phone's face unlock; it comes up by itself. */
    @Volatile
    var waiting: Boolean = false

    /** The lock screen player's lyrics were up when it last closed; they come back up with it. */
    @Volatile
    var lyricsOpen: Boolean = false

    /** What the player is doing, as the lock screen sees it. Fed by [LockScreenWatcher]. */
    val modes = LockScreenModes(CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate))

    /** What is on the lock screen this moment, transitions included. */
    val shown = MutableStateFlow(LockScreenMode.WALLPAPER)

    /** The playback service's player has a track, played here or not. */
    @Volatile
    private var hasTrack = false

    /** The player changed; null when it has gone. */
    fun report(playback: LockPlayback?) {
        hasTrack = playback?.hasTrack == true
        if (playback == null) modes.detach() else modes.report(playback)
    }

    private fun wanted(context: Context): Boolean = lockScreenToShow(
        mode = modes.mode.value,
        wallpaper = LockWallpaper.active,
        player = AppSettings.lockScreenPlayer.value,
        playerWhenPaused = AppSettings.lockScreenWhenPaused.value,
        hasTrack = hasTrack,
    ) != null && LockScreenAccess.granted(context) && !onCall(context)

    /** Ringing or talking: that screen is the phone's, and a photo has no place over it. */
    private fun onCall(context: Context): Boolean =
        LockWallpaper.active && (context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager)?.mode.let {
            it == AudioManager.MODE_RINGTONE || it == AudioManager.MODE_IN_CALL || it == AudioManager.MODE_IN_COMMUNICATION
        }

    fun onScreenOff(context: Context) {
        dismissedWhileLocked = false
        if (!wanted(context)) return
        LockWallpaperImages.warm(context)
        launch(context)
    }

    fun onScreenOn(context: Context) {
        if (dismissedWhileLocked || isVisible || waiting || !wanted(context)) return
        val keyguard = context.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
        if (keyguard?.isKeyguardLocked != true) return
        LockWallpaperImages.warm(context)
        launch(context)
    }

    fun onUserPresent() {
        dismissedWhileLocked = false
    }

    /**
     * Whether the phone may look for a face by itself as it wakes. It does that
     * only when its own lock screen comes up, never under a window that stands
     * over it from the start, so there the player waits a moment ([LockScreenActivity]).
     */
    fun faceUnlockPossible(context: Context): Boolean =
        context.packageManager.hasSystemFeature("android.hardware.biometrics.face") &&
            (context.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager)?.isDeviceSecure == true

    private fun launch(context: Context) {
        runCatching {
            context.startActivity(
                Intent(context, LockScreenActivity::class.java).addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_NO_ANIMATION or
                        Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS or
                        Intent.FLAG_ACTIVITY_SINGLE_TOP,
                ),
            )
        }.onFailure { Log.d(TAG, "Lock screen player start refused", it) }
    }

    private const val TAG = "LockScreenPlayer"
}

/**
 * Screen off, on and unlocked, and what the player is doing, for the lock
 * screen. Held by the playback service for as long as it has a [player], and by
 * [LockWallpaperService] without one. Both at once do no harm: the lock screen
 * is one activity, and starting it again changes nothing.
 */
internal class LockScreenWatcher(private val context: Context, private val player: Player? = null) {

    // Whatever asked for it (the app, the notification, a headset, a watch),
    // every change goes through the player and is heard of here.
    private val playerListener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            LockScreenController.report(LockPlayback.of(player))
        }
    }

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                Intent.ACTION_SCREEN_OFF -> LockScreenController.onScreenOff(context)
                Intent.ACTION_SCREEN_ON -> LockScreenController.onScreenOn(context)
                Intent.ACTION_USER_PRESENT -> LockScreenController.onUserPresent()
            }
        }
    }

    fun start() {
        player?.let {
            it.addListener(playerListener)
            LockScreenController.report(LockPlayback.of(it))
        }
        ContextCompat.registerReceiver(
            context,
            receiver,
            IntentFilter().apply {
                addAction(Intent.ACTION_SCREEN_OFF)
                addAction(Intent.ACTION_SCREEN_ON)
                addAction(Intent.ACTION_USER_PRESENT)
            },
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
    }

    fun release() {
        runCatching { context.unregisterReceiver(receiver) }
        player?.let {
            it.removeListener(playerListener)
            LockScreenController.report(null)
        }
    }
}
