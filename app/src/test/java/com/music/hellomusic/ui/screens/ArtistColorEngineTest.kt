package com.music.hellomusic.ui.screens

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ArtistColorEngineTest {

    private fun solidArgb(r: Int, g: Int, b: Int): Int =
        (0xFF shl 24) or ((r and 0xFF) shl 16) or ((g and 0xFF) shl 8) or (b and 0xFF)

    /** Synthesizes a 64x64 portrait-like fixture with upper background and lower clothing/scene. */
    private fun syntheticPortrait(
        upper: Int,
        lower: Int,
        side: Int = lower,
        face: Int? = null,
    ): IntArray {
        val w = 64
        val h = 64
        val pixels = IntArray(w * h)
        for (y in 0 until h) {
            val ny = y / h.toFloat()
            for (x in 0 until w) {
                val nx = x / w.toFloat()
                pixels[y * w + x] = when {
                    face != null && nx in 0.32f..0.68f && ny in 0.20f..0.52f -> face
                    ny < 0.35f -> upper
                    ny >= 0.65f -> lower
                    nx < 0.22f || nx > 0.78f -> side
                    else -> upper
                }
            }
        }
        return pixels
    }

    @Test
    fun `oklab round trip stays perceptually exact`() {
        val samples = listOf(
            Color(0xFF000000), Color(0xFFFFFFFF), Color(0xFF6F6F6F),
            Color(0xFF031114), Color(0xFF050505), Color(0xFFCC4422),
            Color(0xFF2266AA), Color(0xFF88AA44),
        )
        for (c in samples) {
            val rt = ArtistColorEngine.oklabToColor(ArtistColorEngine.colorToOklab(c))
            assertTrue("deltaE for $c", ArtistColorEngine.deltaE2000(c, rt) < 0.5f)
        }
    }

    @Test
    fun `yuvan calibration medium grey monochrome stays smoky grey and neutral`() {
        val pixels = syntheticPortrait(
            upper = solidArgb(0xC0, 0xC0, 0xC0),
            lower = solidArgb(0x80, 0x80, 0x80),
            side = solidArgb(0xB8, 0xB8, 0xB8),
        )
        val atmos = ArtistColorEngine.analyzePixels(pixels, 64, 64)
        assertTrue("detected monochrome", atmos.isMonochrome)
        assertEquals(atmos.background.red, atmos.background.green, 0.005f)
        assertEquals(atmos.background.green, atmos.background.blue, 0.005f)
        val target = Color(0xFF6F6F6F)
        val de = ArtistColorEngine.deltaE2000(atmos.background, target)
        assertTrue("expected ~#6F6F6F, got ${atmos.background} (dE=$de)", de < 5.0f)
    }

    @Test
    fun `ar rahman calibration dark petroleum teal preserves hue without cyan washout`() {
        val pixels = syntheticPortrait(
            upper = solidArgb(0xB5, 0xB4, 0xAE),
            lower = solidArgb(0x11, 0x1D, 0x22),
            side = solidArgb(0x18, 0x24, 0x28),
            face = solidArgb(0xC8, 0x9C, 0x7A),
        )
        val atmos = ArtistColorEngine.analyzePixels(pixels, 64, 64)
        assertFalse("detected chromatic", atmos.isMonochrome)
        // Cool petroleum teal: blue >= green > red, deep luminance (never pastel cyan #C7F6FE).
        assertTrue("blue >= green: ${atmos.background}", atmos.background.blue >= atmos.background.green)
        assertTrue("green >= red: ${atmos.background}", atmos.background.green >= atmos.background.red)
        assertTrue("deep luminance: ${atmos.background.luminance()}", atmos.background.luminance() < 0.04f)
    }

    @Test
    fun `anuv jain calibration dark monochrome stays deep neutral charcoal`() {
        val pixels = syntheticPortrait(
            upper = solidArgb(0x28, 0x28, 0x28),
            lower = solidArgb(0x18, 0x18, 0x18),
            side = solidArgb(0x20, 0x20, 0x20),
        )
        val atmos = ArtistColorEngine.analyzePixels(pixels, 64, 64)
        assertTrue("detected monochrome", atmos.isMonochrome)
        assertEquals(atmos.background.red, atmos.background.green, 0.005f)
        assertEquals(atmos.background.green, atmos.background.blue, 0.005f)
        assertTrue("deep charcoal: ${atmos.background.luminance()}", atmos.background.luminance() < 0.02f)
    }

    @Test
    fun `diverse lighting scenes produce distinct non-washed atmospheres`() {
        val warmConcert = ArtistColorEngine.analyzePixels(
            syntheticPortrait(solidArgb(0x50, 0x28, 0x10), solidArgb(0x6E, 0x35, 0x14)),
            64, 64,
        )
        val purpleStage = ArtistColorEngine.analyzePixels(
            syntheticPortrait(solidArgb(0x28, 0x10, 0x45), solidArgb(0x3D, 0x19, 0x66)),
            64, 64,
        )
        val blueNight = ArtistColorEngine.analyzePixels(
            syntheticPortrait(solidArgb(0x10, 0x24, 0x48), solidArgb(0x16, 0x34, 0x62)),
            64, 64,
        )

        assertTrue("warm red > blue", warmConcert.background.red > warmConcert.background.blue)
        assertTrue("purple blue > green", purpleStage.background.blue > purpleStage.background.green)
        assertTrue("blue night blue > red", blueNight.background.blue > blueNight.background.red)
        // Distinct artist scenes produce distinct page colors.
        assertTrue(ArtistColorEngine.deltaE2000(warmConcert.background, purpleStage.background) > 4f)
        assertTrue(ArtistColorEngine.deltaE2000(purpleStage.background, blueNight.background) > 4f)
    }

    @Test
    fun `max artist face zoom stays conservative at 1_15x`() {
        assertEquals(1.15f, MAX_ARTIST_FACE_ZOOM, 0.0001f)
    }

    @Test
    fun `single color fallback matches monochrome neutral invariant`() {
        val midGrey = ArtistColorEngine.gradeSingleColor(Color(0xFF808080))
        assertEquals(midGrey.red, midGrey.green, 0.005f)
        assertEquals(midGrey.green, midGrey.blue, 0.005f)
        assertTrue("mid grey stays visible, not crushed to black", midGrey.luminance() > 0.12f)
    }
}
