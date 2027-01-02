package com.music.hellomusic.platform

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AdaptiveFrameEngineTest {

    @Test
    fun `frame budgets match 60 90 120 144 Hz targets`() {
        assertEquals(16.666f, AdaptiveFrameConfig(displayRefreshHz = 60f).frameBudgetMs, 0.05f)
        assertEquals(11.111f, AdaptiveFrameConfig(displayRefreshHz = 90f).frameBudgetMs, 0.05f)
        assertEquals(8.333f, AdaptiveFrameConfig(displayRefreshHz = 120f).frameBudgetMs, 0.05f)
        assertEquals(6.944f, AdaptiveFrameConfig(displayRefreshHz = 144f).frameBudgetMs, 0.05f)
    }

    @Test
    fun `hysteresis prevents single slow window downgrade and steps down after sustained drops`() {
        val governor = AdaptiveFrameRateGovernor(
            config = AdaptiveFrameConfig(
                displayRefreshHz = 120f,
                windowSizeFrames = 10,
                downgradeSlowFrameRatio = 0.30f,
                downgradeWindowsRequired = 2,
                upgradeHealthyWindowsRequired = 3,
            ),
            initialTier = AdaptiveRenderTier.ULTRA,
        )

        // First slow window: should stay ULTRA
        repeat(10) { governor.recordFrameDurationMs(14f) }
        assertEquals(AdaptiveRenderTier.ULTRA, governor.snapshot().tier)

        // Second consecutive slow window: should step down to HIGH
        repeat(10) { governor.recordFrameDurationMs(14f) }
        assertEquals(AdaptiveRenderTier.HIGH, governor.snapshot().tier)

        // Three consecutive healthy windows: should recover to ULTRA
        repeat(30) { governor.recordFrameDurationMs(6.0f) }
        assertEquals(AdaptiveRenderTier.ULTRA, governor.snapshot().tier)
    }

    @Test
    fun `battery saver thermal and background visibility force power saver and idle pause`() {
        val governor = AdaptiveFrameRateGovernor(initialTier = AdaptiveRenderTier.ULTRA)
        assertFalse(governor.snapshot().shouldPauseIdleAnimations)

        governor.updateEnvironment(batterySaver = true)
        assertEquals(AdaptiveRenderTier.POWER_SAVER, governor.snapshot().tier)
        assertTrue(governor.snapshot().shouldPauseIdleAnimations)

        governor.updateEnvironment(batterySaver = false, appForeground = false)
        assertEquals(AdaptiveRenderTier.ULTRA, governor.snapshot().tier)
        assertTrue(governor.snapshot().shouldPauseIdleAnimations)
    }
}
