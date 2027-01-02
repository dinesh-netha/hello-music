package com.music.hellomusic.ui.components

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import android.os.PowerManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.music.hellomusic.data.settings.AppSettings
import com.music.hellomusic.platform.AdaptiveRenderTier

/**
 * Device-aware rendering quality tiers for Hello Music's Liquid Glass & motion systems.
 */
enum class LiquidGlassQualityTier {
    AUTO,
    ULTRA,
    BALANCED,
    POWER_SAVING,
    LOW_END,
}

data class LiquidGlassRenderPolicy(
    val effectiveTier: LiquidGlassQualityTier,
    val blurScale: Float,
    val enableRefraction: Boolean,
    val enableSpecularHighlight: Boolean,
    val animationFpsScale: Float,
    val pauseIdleMotion: Boolean,
)

data class DeviceRenderSignals(
    val sdkInt: Int = Build.VERSION.SDK_INT,
    val isLowRamDevice: Boolean = false,
    val isPowerSaveMode: Boolean = false,
    val isThermalThrottled: Boolean = false,
    val reduceDynamicBlur: Boolean = false,
    val reduceAnimation: Boolean = false,
    val adaptiveTier: AdaptiveRenderTier? = null,
)

object LiquidGlassQualityResolver {

    fun resolve(
        requestedTier: LiquidGlassQualityTier,
        signals: DeviceRenderSignals,
    ): LiquidGlassRenderPolicy {
        val effective = when {
            signals.reduceDynamicBlur || signals.isLowRamDevice || signals.sdkInt < Build.VERSION_CODES.S ->
                LiquidGlassQualityTier.LOW_END
            requestedTier != LiquidGlassQualityTier.AUTO -> requestedTier
            signals.isPowerSaveMode || signals.isThermalThrottled -> LiquidGlassQualityTier.POWER_SAVING
            signals.adaptiveTier == AdaptiveRenderTier.POWER_SAVER -> LiquidGlassQualityTier.POWER_SAVING
            signals.adaptiveTier == AdaptiveRenderTier.BALANCED -> LiquidGlassQualityTier.BALANCED
            signals.adaptiveTier == AdaptiveRenderTier.HIGH -> LiquidGlassQualityTier.BALANCED
            signals.sdkInt >= Build.VERSION_CODES.TIRAMISU -> LiquidGlassQualityTier.ULTRA
            else -> LiquidGlassQualityTier.BALANCED
        }

        val base = when (effective) {
            LiquidGlassQualityTier.ULTRA -> LiquidGlassRenderPolicy(
                effectiveTier = effective,
                blurScale = 1.0f,
                enableRefraction = true,
                enableSpecularHighlight = true,
                animationFpsScale = 1.0f,
                pauseIdleMotion = false,
            )
            LiquidGlassQualityTier.BALANCED -> LiquidGlassRenderPolicy(
                effectiveTier = effective,
                blurScale = 0.72f,
                enableRefraction = true,
                enableSpecularHighlight = true,
                animationFpsScale = 1.0f,
                pauseIdleMotion = false,
            )
            LiquidGlassQualityTier.POWER_SAVING -> LiquidGlassRenderPolicy(
                effectiveTier = effective,
                blurScale = 0.45f,
                enableRefraction = false,
                enableSpecularHighlight = true,
                animationFpsScale = 0.5f,
                pauseIdleMotion = true,
            )
            LiquidGlassQualityTier.LOW_END,
            LiquidGlassQualityTier.AUTO,
            -> LiquidGlassRenderPolicy(
                effectiveTier = LiquidGlassQualityTier.LOW_END,
                blurScale = 0f,
                enableRefraction = false,
                enableSpecularHighlight = false,
                animationFpsScale = 0.5f,
                pauseIdleMotion = true,
            )
        }

        return if (signals.reduceAnimation) {
            base.copy(animationFpsScale = 0f, pauseIdleMotion = true)
        } else {
            base
        }
    }
}

@Composable
fun rememberLiquidGlassPolicy(): LiquidGlassRenderPolicy {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val tier by AppSettings.liquidGlassQualityTier.collectAsStateWithLifecycle()
    val reduceDynamicBlur by AppSettings.reduceDynamicBlur.collectAsStateWithLifecycle()
    val reduceAnimation by AppSettings.reduceAnimation.collectAsStateWithLifecycle()
    val adaptiveSnapshot by AdaptiveFrameMonitor.snapshot.collectAsStateWithLifecycle()

    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> AdaptiveFrameMonitor.onForegroundChanged(context, true)
                Lifecycle.Event.ON_PAUSE -> AdaptiveFrameMonitor.onForegroundChanged(context, false)
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    val deviceFlags = remember(context) {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
        val lowRam = am?.isLowRamDevice == true
        val powerSave = pm?.isPowerSaveMode == true
        val thermal = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            (pm?.currentThermalStatus ?: PowerManager.THERMAL_STATUS_NONE) >= PowerManager.THERMAL_STATUS_MODERATE
        } else {
            false
        }
        Triple(lowRam, powerSave, thermal)
    }

    return remember(tier, reduceDynamicBlur, reduceAnimation, deviceFlags, adaptiveSnapshot.tier) {
        LiquidGlassQualityResolver.resolve(
            requestedTier = tier,
            signals = DeviceRenderSignals(
                sdkInt = Build.VERSION.SDK_INT,
                isLowRamDevice = deviceFlags.first,
                isPowerSaveMode = deviceFlags.second,
                isThermalThrottled = deviceFlags.third,
                reduceDynamicBlur = reduceDynamicBlur,
                reduceAnimation = reduceAnimation,
                adaptiveTier = adaptiveSnapshot.tier,
            ),
        )
    }
}
