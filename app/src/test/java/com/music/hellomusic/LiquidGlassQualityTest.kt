package com.music.hellomusic

import android.os.Build
import com.music.hellomusic.ui.components.DeviceRenderSignals
import com.music.hellomusic.ui.components.LiquidGlassQualityResolver
import com.music.hellomusic.ui.components.LiquidGlassQualityTier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LiquidGlassQualityTest {

    @Test
    fun `auto tier resolves to ULTRA on Android 13+ healthy device`() {
        val policy = LiquidGlassQualityResolver.resolve(
            requestedTier = LiquidGlassQualityTier.AUTO,
            signals = DeviceRenderSignals(sdkInt = Build.VERSION_CODES.TIRAMISU),
        )
        assertEquals(LiquidGlassQualityTier.ULTRA, policy.effectiveTier)
        assertEquals(1.0f, policy.blurScale, 0.001f)
        assertTrue(policy.enableRefraction)
        assertFalse(policy.pauseIdleMotion)
    }

    @Test
    fun `power save or thermal throttling degrades auto tier to POWER_SAVING`() {
        val policy = LiquidGlassQualityResolver.resolve(
            requestedTier = LiquidGlassQualityTier.AUTO,
            signals = DeviceRenderSignals(sdkInt = Build.VERSION_CODES.TIRAMISU, isThermalThrottled = true),
        )
        assertEquals(LiquidGlassQualityTier.POWER_SAVING, policy.effectiveTier)
        assertFalse(policy.enableRefraction)
        assertTrue(policy.pauseIdleMotion)
    }

    @Test
    fun `low ram or reduceDynamicBlur forces LOW_END even when ULTRA requested`() {
        val policy = LiquidGlassQualityResolver.resolve(
            requestedTier = LiquidGlassQualityTier.ULTRA,
            signals = DeviceRenderSignals(sdkInt = Build.VERSION_CODES.TIRAMISU, isLowRamDevice = true),
        )
        assertEquals(LiquidGlassQualityTier.LOW_END, policy.effectiveTier)
        assertEquals(0f, policy.blurScale, 0.001f)
        assertFalse(policy.enableSpecularHighlight)
    }
}
