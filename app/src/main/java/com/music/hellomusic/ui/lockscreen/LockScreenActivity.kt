// Lock screen player from BitChord (https://github.com/TeamBitChord/BitChord),
// GPL-3.0, commit 7709344. Adapted for Hello Music, January 2027.

package com.music.hellomusic.ui.lockscreen

import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Color as AndroidColor
import android.graphics.PixelFormat
import android.graphics.drawable.ColorDrawable
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.view.Display
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.music.hellomusic.data.settings.AppSettings
import com.music.hellomusic.data.wallpaper.LockWallpaper
import com.music.hellomusic.data.wallpaper.LockWallpaperImages
import com.music.hellomusic.ui.theme.HelloMusicTheme
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * The lock screen player's window: drawn over the keyguard
 * (`showWhenLocked`), never in place of it.
 *
 * Its own task, out of Recents, and never a way into the rest of the app: the
 * library stays behind the lock. It closes itself the moment the phone is
 * unlocked by any route — the swipe, a fingerprint, a face — and Back puts the
 * system lock screen back on top for the rest of this lock.
 *
 * On a phone with face unlock it lets go of the keyguard while the screen is
 * off and takes its place a moment after it lights up ([stand]). That moment is
 * what the system needs to start looking for a face; once started, the search
 * carries on under the player.
 */
class LockScreenActivity : ComponentActivity() {

    /** Bumped when an unlock that was asked for is called off, so the player settles back down. */
    private var unlockCancels by mutableIntStateOf(0)

    /** The phone is open, whether or not its lock screen has gone yet. */
    private var unlocked by mutableStateOf(false)

    /** It was opened by a face or a fingerprint, and the animation for that is wanted. */
    private var faceUnlock by mutableStateOf(false)
    private var shownSince = 0L
    private var closing = false

    /** The keyguard has gone: the player moves off what is behind it, then closes. */
    private var opening by mutableStateOf(false)

    /** Another app is opened from here, which covers the player rather than being uncovered by it. */
    private var opensApp by mutableStateOf(false)

    /** What is behind this window can be seen through it. */
    private var seeThrough by mutableStateOf(false)

    /** Over the keyguard, rather than under it waiting for the screen to light up. */
    private var standing = true
    private var standJob: Job? = null
    private val waitsForFace by lazy { LockScreenController.faceUnlockPossible(this) }
    private val displayListener = object : DisplayManager.DisplayListener {
        override fun onDisplayAdded(displayId: Int) = Unit
        override fun onDisplayRemoved(displayId: Int) = Unit
        override fun onDisplayChanged(displayId: Int) {
            if (displayId == Display.DEFAULT_DISPLAY && !standing && awake()) stand()
        }
    }

    private var torchOn by mutableStateOf(false)
    private var torchCamera: String? = null
    private val cameraManager by lazy { getSystemService(CAMERA_SERVICE) as? CameraManager }
    private val torchCallback = object : CameraManager.TorchCallback() {
        override fun onTorchModeChanged(cameraId: String, enabled: Boolean) {
            if (cameraId == torchCamera) torchOn = enabled
        }
    }

    private var receiverRegistered = false
    private val unlockReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                Intent.ACTION_USER_PRESENT -> {
                    LockScreenController.onUserPresent()
                    closeUnlocked()
                }
                Intent.ACTION_SCREEN_OFF -> if (waitsForFace && !closing) stepBack()
                Intent.ACTION_SCREEN_ON -> if (!standing) stand()
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        showOverKeyguard(true)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
        )
        window.setBackgroundDrawableResource(android.R.color.black)
        // For when it is seen through, as it leaves. Opaque until then.
        window.setFormat(PixelFormat.TRANSLUCENT)
        // The player draws its own home indicator, as the lock screen it is
        // modelled on does; the system's bar comes back with an edge swipe.
        WindowCompat.getInsetsController(window, window.decorView).apply {
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            hide(WindowInsetsCompat.Type.navigationBars())
        }

        // Already unlocked by the time it got here (a lock that waits a few
        // seconds, or a fast fingerprint): nothing to stand over.
        if (!keyguardLocked()) {
            finishQuietly()
            return
        }
        // Usually done already, when the screen went off.
        LockWallpaperImages.warm(this)

        ContextCompat.registerReceiver(
            this,
            unlockReceiver,
            IntentFilter().apply {
                addAction(Intent.ACTION_USER_PRESENT)
                addAction(Intent.ACTION_SCREEN_OFF)
                addAction(Intent.ACTION_SCREEN_ON)
            },
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        receiverRegistered = true
        shownSince = SystemClock.elapsedRealtime()
        if (waitsForFace) {
            displayManager?.registerDisplayListener(displayListener, Handler(Looper.getMainLooper()))
            // Left up just long enough to be drawn, so that it is ready when wanted.
            if (!awake()) {
                standJob = lifecycleScope.launch {
                    delay(FIRST_DRAW_MS)
                    if (!awake()) stepBack()
                }
            }
        }
        torchCamera = findTorchCamera()
        if (torchCamera != null) {
            cameraManager?.registerTorchCallback(torchCallback, Handler(Looper.getMainLooper()))
        }

        // A face can open the phone with its lock screen still up. Nothing is
        // broadcast for that, so it is asked about while the player shows.
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.RESUMED) {
                while (!closing) {
                    markUnlocked(!deviceLocked())
                    delay(UNLOCK_CHECK_MS)
                }
            }
        }

        setContent {
            val appFont by AppSettings.appFont.collectAsStateWithLifecycle()
            val enabled by AppSettings.lockScreenPlayer.collectAsStateWithLifecycle()
            val keepAwake by AppSettings.lockScreenKeepAwake.collectAsStateWithLifecycle()
            val quickActions by AppSettings.lockScreenQuickActions.collectAsStateWithLifecycle()
            val wallpaper by LockWallpaper.config.collectAsStateWithLifecycle()
            val playing by LockScreenController.modes.mode.collectAsStateWithLifecycle()
            val wanted = enabled || wallpaper.active
            LaunchedEffect(wanted) { if (!wanted) finishQuietly() }
            // The player may hold the screen on. The photo alone never does: it is
            // there all day, and the phone would never go dark.
            val holdsScreen = keepAwake && (!wallpaper.active || playing != LockScreenMode.WALLPAPER)
            DisposableEffect(holdsScreen) {
                if (holdsScreen) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                onDispose { window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
            }
            BackHandler { dismissToSystemLockScreen() }
            HelloMusicTheme(darkTheme = true, font = appFont) {
                LockScreenPlayer(
                    unlockCancels = unlockCancels,
                    unlocked = unlocked && secure,
                    faceUnlock = faceUnlock,
                    swipeOpens = unlocked || !secure,
                    opening = opening,
                    opensApp = opensApp,
                    seeThrough = seeThrough,
                    onOpened = ::finishOpened,
                    onUnlock = ::requestUnlock,
                    quickActions = quickActions,
                    torchAvailable = torchCamera != null,
                    torchOn = torchOn,
                    onToggleTorch = ::toggleTorch,
                    onOpenApp = ::openApp,
                )
            }
        }
    }

    override fun onStart() {
        super.onStart()
        LockWallpaperImages.inUse = true
        LockScreenController.isVisible = true
    }

    override fun onResume() {
        super.onResume()
        if (!keyguardLocked()) closeUnlocked()
    }

    override fun onStop() {
        LockScreenController.isVisible = false
        super.onStop()
    }

    override fun onDestroy() {
        LockScreenController.isVisible = false
        LockScreenController.waiting = false
        LockWallpaperImages.inUse = false
        if (waitsForFace) displayManager?.unregisterDisplayListener(displayListener)
        if (receiverRegistered) {
            runCatching { unregisterReceiver(unlockReceiver) }
            receiverRegistered = false
        }
        if (torchCamera != null) runCatching { cameraManager?.unregisterTorchCallback(torchCallback) }
        super.onDestroy()
    }

    private val displayManager by lazy { getSystemService(DISPLAY_SERVICE) as? DisplayManager }

    /** The screen is on for someone, not dark or showing its always-on clock. */
    private fun awake(): Boolean =
        (getSystemService(POWER_SERVICE) as? PowerManager)?.isInteractive == true &&
            displayManager?.getDisplay(Display.DEFAULT_DISPLAY)?.state == Display.STATE_ON

    private fun showOverKeyguard(show: Boolean) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(show)
        } else if (show) {
            @Suppress("DEPRECATION")
            window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED)
        }
    }

    /** With the screen off: under the keyguard, so that waking the phone looks for a face. */
    private fun stepBack() {
        standJob?.cancel()
        standJob = null
        standing = false
        LockScreenController.waiting = true
        shownSince = SystemClock.elapsedRealtime()
        markUnlocked(false)
        showOverKeyguard(false)
    }

    /** With the screen just on: back over the keyguard, once it has begun to look for a face. */
    private fun stand() {
        if (standJob?.isActive == true) return
        standJob = lifecycleScope.launch {
            delay(FACE_START_MS)
            if (!awake()) return@launch
            if (!keyguardLocked()) {
                finishQuietly()
                return@launch
            }
            standing = true
            LockScreenController.waiting = false
            // Asked afresh, so that a face found in the meantime is shown.
            markUnlocked(false)
            showOverKeyguard(true)
        }
    }

    private fun keyguardLocked(): Boolean =
        (getSystemService(KEYGUARD_SERVICE) as? KeyguardManager)?.isKeyguardLocked == true

    /**
     * The swipe up: asks the keyguard to step aside. A secure lock brings up
     * its own PIN, pattern or biometric prompt; a swipe lock just opens. The
     * player only goes once the keyguard says it has — called off, it settles
     * back into place and stays.
     */
    private fun requestUnlock() = requestUnlock(then = null)

    /**
     * The Hello Music button: unlocks as the swipe does, then opens the app.
     * Where the keyguard won't step aside for this window, the app is started
     * anyway — it waits behind the system lock screen until that is unlocked.
     */
    private fun openApp() {
        val launch = packageManager.getLaunchIntentForPackage(packageName)
            ?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
            ?: return
        requestUnlock(then = { runCatching { startActivity(launch) } })
    }

    private fun requestUnlock(then: (() -> Unit)?) {
        val keyguard = keyguard
        if (keyguard != null && !keyguard.isKeyguardLocked) {
            closeUnlocked(then)
            return
        }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O_MR1 || keyguard == null) {
            then?.invoke()
            dismissToSystemLockScreen()
            return
        }
        keyguard.requestDismissKeyguard(
            this,
            object : KeyguardManager.KeyguardDismissCallback() {
                override fun onDismissSucceeded() {
                    LockScreenController.onUserPresent()
                    closeUnlocked(then)
                }

                override fun onDismissCancelled() {
                    unlockCancels++
                }

                override fun onDismissError() {
                    // Some ROMs refuse to dismiss from an activity over the
                    // keyguard at all. Their own lock screen is the way in.
                    then?.invoke()
                    dismissToSystemLockScreen()
                }
            },
        )
    }

    private fun dismissToSystemLockScreen() {
        LockScreenController.dismissedWhileLocked = true
        finishQuietly()
    }

    private fun findTorchCamera(): String? = runCatching {
        val manager = cameraManager ?: return null
        manager.cameraIdList.firstOrNull { id ->
            val traits = manager.getCameraCharacteristics(id)
            traits.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true &&
                traits.get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_BACK
        }
    }.getOrNull()

    private fun toggleTorch() {
        val id = torchCamera ?: return
        runCatching { cameraManager?.setTorchMode(id, !torchOn) }
    }

    private val keyguard by lazy { getSystemService(KEYGUARD_SERVICE) as? KeyguardManager }

    /** A phone with no PIN, pattern or password has nothing to unlock. */
    private val secure by lazy { keyguard?.isDeviceSecure == true }

    private fun deviceLocked(): Boolean = secure && keyguard?.isDeviceLocked != false

    private fun markUnlocked(now: Boolean) {
        if (now && !unlocked) {
            val biometric = secure && openedByBiometric(this, shownSince)
            faceUnlock = biometric && !AppSettings.reduceAnimation.value
            unlocked = true
            // A face opens the phone but leaves its lock screen up. That is sent away
            // at once, and the player follows when the animation has been seen. Only
            // for a face or a finger: a phone kept open by a trusted place or watch
            // would otherwise never show the player at all.
            if (biometric && !closing && keyguardLocked()) requestUnlock()
        }
        if (!now) faceUnlock = false
        unlocked = now
    }

    /**
     * The keyguard has gone. The player plays the face unlock animation where
     * that is due, uncovers what is behind it and closes, then [then] is run.
     */
    private fun closeUnlocked(then: (() -> Unit)? = null) {
        // Word of one unlock can come twice, the second after the window has gone.
        if (isFinishing) {
            then?.invoke()
            return
        }
        if (then != null) {
            afterClose = then
            opensApp = true
        }
        if (closing) return
        closing = true
        markUnlocked(true)
        // Nobody has seen it, or nobody wants to see it move.
        if (!standing || !lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED) || AppSettings.reduceAnimation.value) {
            finishOpened()
            return
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            window.setBackgroundDrawable(ColorDrawable(AndroidColor.TRANSPARENT))
            seeThrough = runCatching { setTranslucent(true) }.getOrDefault(false)
        }
        opening = true
        // However the animations fare, an open phone is not kept waiting.
        lifecycleScope.launch {
            delay(OPENING_LIMIT_MS)
            finishOpened()
        }
    }

    private fun finishOpened() {
        if (isFinishing) return
        afterClose?.invoke()
        finishQuietly(fade = opening && !seeThrough && !opensApp)
    }

    private var afterClose: (() -> Unit)? = null

    private fun finishQuietly(fade: Boolean = false) {
        if (isFinishing || isDestroyed) return
        finish()
        val exit = if (fade) android.R.anim.fade_out else 0
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            overrideActivityTransition(OVERRIDE_TRANSITION_CLOSE, 0, exit)
        } else {
            @Suppress("DEPRECATION")
            overridePendingTransition(0, exit)
        }
    }
}

/** How often the player asks whether the phone has been opened while it shows. */
private const val UNLOCK_CHECK_MS = 120L

/**
 * From the screen lighting up to the player standing over the keyguard. SystemUI
 * settles on its lock screen, and starts the face search with it, about 50 ms
 * after waking; any sooner than that and it never starts.
 */
private const val FACE_START_MS = 180L

/** How long a player made with the screen off stays up to be drawn. */
private const val FIRST_DRAW_MS = 500L

/** The longest the player may take to leave an open phone. */
private const val OPENING_LIMIT_MS = 3500L
