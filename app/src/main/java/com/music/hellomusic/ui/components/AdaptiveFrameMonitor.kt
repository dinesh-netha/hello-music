package com.music.hellomusic.ui.components

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.view.Choreographer
import android.view.WindowManager
import com.music.hellomusic.platform.AdaptiveFrameConfig
import com.music.hellomusic.platform.AdaptiveFrameRateGovernor
import com.music.hellomusic.platform.AdaptiveFrameSnapshot
import com.music.hellomusic.platform.AdaptiveRenderTier
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Lifecycle-aware Android bridge for [AdaptiveFrameRateGovernor].
 * Samples short 30-frame bursts while the UI is foregrounded and interactive,
 * avoiding a continuous Choreographer loop when the UI is static or backgrounded.
 */
object AdaptiveFrameMonitor {
    private val governor = AdaptiveFrameRateGovernor(
        config = AdaptiveFrameConfig(),
        initialTier = AdaptiveRenderTier.ULTRA,
    )

    private val _snapshot = MutableStateFlow(governor.snapshot())
    val snapshot: StateFlow<AdaptiveFrameSnapshot> = _snapshot.asStateFlow()

    private val handler = Handler(Looper.getMainLooper())
    private var appContext: Context? = null
    private var isForeground = false
    private var isSamplingBurst = false
    private var burstFramesRemaining = 0
    private var lastFrameNanos = 0L

    private val burstRunnable = Runnable {
        if (isForeground && !isSamplingBurst) {
            startBurst()
        }
    }

    private val frameCallback = object : Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
            if (!isForeground || !isSamplingBurst) return
            if (lastFrameNanos != 0L && frameTimeNanos > lastFrameNanos) {
                val deltaMs = (frameTimeNanos - lastFrameNanos) / 1_000_000f
                val updated = governor.recordFrameDurationMs(deltaMs)
                if (updated != _snapshot.value) {
                    _snapshot.value = updated
                }
            }
            lastFrameNanos = frameTimeNanos
            burstFramesRemaining--
            if (burstFramesRemaining > 0) {
                Choreographer.getInstance().postFrameCallback(this)
            } else {
                isSamplingBurst = false
                lastFrameNanos = 0L
                handler.postDelayed(burstRunnable, 4_000L)
            }
        }
    }

    fun onForegroundChanged(context: Context, foreground: Boolean) {
        appContext = context.applicationContext
        isForeground = foreground
        refreshEnvironmentSignals(context.applicationContext)
        if (foreground) {
            startBurst()
        } else {
            stopBurst()
        }
    }

    fun refreshEnvironmentSignals(context: Context) {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
        val refreshHz = readDisplayRefreshHz(context)
        governor.updateDisplayRefreshHz(refreshHz)
        val thermal = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            (pm?.currentThermalStatus ?: PowerManager.THERMAL_STATUS_NONE) >= PowerManager.THERMAL_STATUS_MODERATE
        } else {
            false
        }
        governor.updateEnvironment(
            appForeground = isForeground,
            screenInteractive = pm?.isInteractive ?: true,
            surfaceVisible = isForeground,
            batterySaver = pm?.isPowerSaveMode == true,
            thermalThrottled = thermal,
            lowMemory = am?.isLowRamDevice == true,
        )
        _snapshot.value = governor.snapshot()
    }

    private fun startBurst() {
        if (!isForeground || isSamplingBurst) return
        appContext?.let { refreshEnvironmentSignals(it) }
        isSamplingBurst = true
        burstFramesRemaining = 30
        lastFrameNanos = 0L
        Choreographer.getInstance().postFrameCallback(frameCallback)
    }

    private fun stopBurst() {
        isSamplingBurst = false
        burstFramesRemaining = 0
        lastFrameNanos = 0L
        handler.removeCallbacks(burstRunnable)
        Choreographer.getInstance().removeFrameCallback(frameCallback)
    }

    @Suppress("DEPRECATION")
    private fun readDisplayRefreshHz(context: Context): Float {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                context.display?.refreshRate ?: 60f
            } else {
                val wm = context.getSystemService(Context.WINDOW_SERVICE) as? WindowManager
                wm?.defaultDisplay?.refreshRate ?: 60f
            }
        } catch (_: Throwable) {
            60f
        }
    }
}
