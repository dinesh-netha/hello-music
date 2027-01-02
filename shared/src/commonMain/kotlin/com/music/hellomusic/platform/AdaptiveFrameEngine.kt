package com.music.hellomusic.platform

import kotlin.math.roundToInt

/**
 * Adaptive rendering tiers for Hello Music's 60/90/120/144 Hz motion and glass engine.
 */
enum class AdaptiveRenderTier {
    ULTRA,
    HIGH,
    BALANCED,
    POWER_SAVER,
}

data class AdaptiveFrameConfig(
    val displayRefreshHz: Float = 60f,
    val downgradeSlowFrameRatio: Float = 0.25f,
    val downgradeWindowsRequired: Int = 2,
    val upgradeHealthyWindowsRequired: Int = 5,
    val windowSizeFrames: Int = 30,
) {
    val frameBudgetMs: Float
        get() = 1000f / displayRefreshHz.coerceIn(30f, 240f)
}

data class AdaptiveFrameSnapshot(
    val tier: AdaptiveRenderTier,
    val displayRefreshHz: Float,
    val frameBudgetMs: Float,
    val averageFrameMs: Float,
    val droppedFrameRatio: Float,
    val shouldPauseIdleAnimations: Boolean,
)

/**
 * Pure frame-time & hysteresis governor that keeps UI quality smooth without rapid oscillation.
 * Audio playback runs on its own service/threads and is never throttled by UI tier changes.
 */
class AdaptiveFrameRateGovernor(
    private var config: AdaptiveFrameConfig = AdaptiveFrameConfig(),
    initialTier: AdaptiveRenderTier = AdaptiveRenderTier.ULTRA,
) {
    private var currentTier: AdaptiveRenderTier = initialTier
    private val windowDurationsMs = ArrayDeque<Float>(config.windowSizeFrames)
    private var consecutiveSlowWindows = 0
    private var consecutiveHealthyWindows = 0
    private var lastAvgFrameMs = config.frameBudgetMs
    private var lastDroppedRatio = 0f

    private var appForeground = true
    private var screenInteractive = true
    private var surfaceVisible = true
    private var batterySaver = false
    private var thermalThrottled = false
    private var lowMemory = false

    fun updateDisplayRefreshHz(refreshHz: Float) {
        if (refreshHz in 30f..240f && refreshHz != config.displayRefreshHz) {
            config = config.copy(displayRefreshHz = refreshHz)
        }
    }

    fun updateEnvironment(
        appForeground: Boolean = this.appForeground,
        screenInteractive: Boolean = this.screenInteractive,
        surfaceVisible: Boolean = this.surfaceVisible,
        batterySaver: Boolean = this.batterySaver,
        thermalThrottled: Boolean = this.thermalThrottled,
        lowMemory: Boolean = this.lowMemory,
    ) {
        this.appForeground = appForeground
        this.screenInteractive = screenInteractive
        this.surfaceVisible = surfaceVisible
        this.batterySaver = batterySaver
        this.thermalThrottled = thermalThrottled
        this.lowMemory = lowMemory
    }

    /**
     * Records a single rendered frame duration in milliseconds and evaluates hysteresis transitions
     * once a full sampling window completes.
     */
    fun recordFrameDurationMs(frameDurationMs: Float): AdaptiveFrameSnapshot {
        val clamped = frameDurationMs.coerceIn(0.5f, 250f)
        windowDurationsMs.addLast(clamped)
        if (windowDurationsMs.size >= config.windowSizeFrames) {
            evaluateWindow()
            windowDurationsMs.clear()
        }
        return snapshot()
    }

    private fun evaluateWindow() {
        val count = windowDurationsMs.size
        if (count == 0) return
        val budget = config.frameBudgetMs
        // Allow 15% scheduling slack before counting a frame as dropped.
        val slowThresholdMs = budget * 1.15f
        var sum = 0f
        var slowCount = 0
        for (d in windowDurationsMs) {
            sum += d
            if (d > slowThresholdMs) slowCount++
        }
        lastAvgFrameMs = sum / count
        lastDroppedRatio = slowCount.toFloat() / count

        if (lastDroppedRatio >= config.downgradeSlowFrameRatio) {
            consecutiveSlowWindows++
            consecutiveHealthyWindows = 0
            if (consecutiveSlowWindows >= config.downgradeWindowsRequired) {
                currentTier = stepDown(currentTier)
                consecutiveSlowWindows = 0
            }
        } else if (lastDroppedRatio <= 0.05f && lastAvgFrameMs <= budget * 0.95f) {
            consecutiveHealthyWindows++
            consecutiveSlowWindows = 0
            if (consecutiveHealthyWindows >= config.upgradeHealthyWindowsRequired) {
                currentTier = stepUp(currentTier)
                consecutiveHealthyWindows = 0
            }
        } else {
            // Neutral band: reset streaks so borderline frames don't cause oscillation.
            consecutiveSlowWindows = 0
            consecutiveHealthyWindows = 0
        }
    }

    fun snapshot(): AdaptiveFrameSnapshot {
        val effectiveTier = when {
            batterySaver || thermalThrottled -> AdaptiveRenderTier.POWER_SAVER
            lowMemory -> minOfTier(currentTier, AdaptiveRenderTier.BALANCED)
            else -> currentTier
        }
        val pauseIdle = !appForeground || !screenInteractive || !surfaceVisible ||
            effectiveTier == AdaptiveRenderTier.POWER_SAVER
        return AdaptiveFrameSnapshot(
            tier = effectiveTier,
            displayRefreshHz = (config.displayRefreshHz * 10f).roundToInt() / 10f,
            frameBudgetMs = config.frameBudgetMs,
            averageFrameMs = lastAvgFrameMs,
            droppedFrameRatio = lastDroppedRatio,
            shouldPauseIdleAnimations = pauseIdle,
        )
    }

    private fun stepDown(tier: AdaptiveRenderTier): AdaptiveRenderTier = when (tier) {
        AdaptiveRenderTier.ULTRA -> AdaptiveRenderTier.HIGH
        AdaptiveRenderTier.HIGH -> AdaptiveRenderTier.BALANCED
        AdaptiveRenderTier.BALANCED -> AdaptiveRenderTier.POWER_SAVER
        AdaptiveRenderTier.POWER_SAVER -> AdaptiveRenderTier.POWER_SAVER
    }

    private fun stepUp(tier: AdaptiveRenderTier): AdaptiveRenderTier = when (tier) {
        AdaptiveRenderTier.POWER_SAVER -> AdaptiveRenderTier.BALANCED
        AdaptiveRenderTier.BALANCED -> AdaptiveRenderTier.HIGH
        AdaptiveRenderTier.HIGH -> AdaptiveRenderTier.ULTRA
        AdaptiveRenderTier.ULTRA -> AdaptiveRenderTier.ULTRA
    }

    private fun minOfTier(a: AdaptiveRenderTier, b: AdaptiveRenderTier): AdaptiveRenderTier =
        if (a.ordinal >= b.ordinal) a else b
}
