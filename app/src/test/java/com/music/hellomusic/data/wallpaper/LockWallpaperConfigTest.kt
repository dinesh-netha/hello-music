package com.music.hellomusic.data.wallpaper

import com.music.hellomusic.data.settings.GlassChoice
import com.music.hellomusic.data.settings.LockScreenGlass
import kotlin.math.abs
import kotlin.math.max
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The wallpaper's settings and the arithmetic of its framing. */
class LockWallpaperConfigTest {
    private val w = 1080
    private val h = 2400

    @Test fun `a photo of any shape covers the screen and is never stretched`() {
        for ((pw, ph) in listOf(4000 to 3000, 3000 to 4000, 1080 to 2400, 500 to 9000, 9000 to 500, 40 to 40)) {
            for (zoom in listOf(1f, 2.5f, 40f, 0.1f, Float.NaN)) for (at in listOf(0f, 0.5f, 1f, -3f, Float.NaN)) {
                val area = WallpaperGeometry.area(WallpaperFraming(zoom, at, at), pw, ph, w, h)
                assertEquals("$pw x $ph", w / area.width, h / area.height, h / area.height * 0.001f)
                val slack = max(pw, ph) * 0.0005f
                assertTrue("$area in $pw x $ph", area.left >= -slack && area.top >= -slack)
                assertTrue("$area in $pw x $ph", area.left + area.width <= pw + slack && area.top + area.height <= ph + slack)
            }
        }
    }

    @Test fun `what is under the fingers stays under them`() {
        val before = WallpaperFraming(2f, 0.45f, 0.55f)
        val after = WallpaperGeometry.pinch(before, 4000, 3000, w, h, fingerX = 300f, fingerY = 900f, panX = 40f, panY = -25f, pinch = 1.3f)
        fun under(framing: WallpaperFraming, x: Float, y: Float): Pair<Float, Float> {
            val a = WallpaperGeometry.area(framing, 4000, 3000, w, h)
            return a.left + x / w * a.width to a.top + y / h * a.height
        }
        val (x0, y0) = under(before, 300f, 900f)
        val (x1, y1) = under(after, 340f, 875f)
        assertTrue("$x0,$y0 $x1,$y1", abs(x0 - x1) < 0.6f && abs(y0 - y1) < 0.6f)
        assertEquals(2.6f, after.zoom, 0.001f)
    }

    @Test fun `settings come back as they were kept`() {
        val config = LockWallpaperConfig(
            enabled = true,
            photo = "photo-1",
            framing = WallpaperFraming(1.4f, 0.3f, 0.6f),
            adjustments = WallpaperAdjustments(0.2f, 6f, 1.3f, 0.25f),
            wallpaperClock = GlassChoice(LockScreenGlass.MIRROR).tuned { copy(frost = 0.4f, tintColour = 0xFFD9A8) },
            quickActions = GlassChoice(LockScreenGlass.WAFER),
            musicCardTuning = LockScreenGlass.CRYSTAL.look.copy(transparency = 0.5f),
            sameGlass = true,
            glassDate = false,
        )
        assertEquals(config, LockWallpaper.decode(LockWallpaper.encode(config)))
        assertEquals(LockWallpaperConfig(), LockWallpaper.decode(null))
        assertEquals(LockWallpaperConfig(), LockWallpaper.decode("{not json"))
        assertFalse(LockWallpaperConfig(enabled = true).active)
    }

    @Test fun `each surface has its own glass until one is used everywhere`() {
        val card = LockScreenGlass.LIQUID.look.copy(blur = 11f)
        val config = LockWallpaperConfig(wallpaperClock = GlassChoice(LockScreenGlass.CRYSTAL), musicCardTuning = card)
        val apart = LockScreenGlasses.of(config, LockScreenGlass.WAFER, LockScreenGlass.LIQUID)
        assertEquals(LockScreenGlass.CRYSTAL.look, apart.wallpaperClock)
        assertEquals(LockScreenGlass.WAFER.look, apart.musicClock)
        assertEquals(card, apart.card)
        assertNull(apart.quickActions)
        val same = LockScreenGlasses.of(config.copy(sameGlass = true), LockScreenGlass.WAFER, LockScreenGlass.LIQUID)
        assertEquals(setOf(LockScreenGlass.CRYSTAL.look), setOf(same.wallpaperClock, same.musicClock, same.card, same.quickActions))
    }

    @Test fun `one glass turns into another without a jump`() {
        val from = LockScreenGlass.LIQUID.look
        val to = LockScreenGlass.FROSTED.look.copy(tintColour = 0x204060, frost = 1f)
        assertEquals(from, from.towards(to, 0f))
        assertEquals(to, from.towards(to, 1f))
        val half = from.towards(to, 0.5f)
        assertEquals((from.blur + to.blur) / 2, half.blur, 0.001f)
        assertEquals(0.5f, half.frost, 0.001f)
        assertEquals(0x8F9FAF, half.tintColour)
    }

    @Test fun `a change undone is the plain preset again`() {
        val choice = GlassChoice(LockScreenGlass.LIQUID).tuned { copy(blur = 9f) }
        assertEquals(9f, choice.look.blur)
        assertNull(choice.tuned { copy(blur = LockScreenGlass.LIQUID.blur) }.custom)
    }
}
