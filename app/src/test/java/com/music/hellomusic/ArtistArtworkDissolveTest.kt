package com.music.hellomusic

import com.music.hellomusic.ui.screens.ARTIST_FOOT_END
import com.music.hellomusic.ui.screens.DISSOLVE_END
import com.music.hellomusic.ui.screens.artistScrim
import com.music.hellomusic.ui.screens.artistStretch
import com.music.hellomusic.ui.screens.dissolveBlurDp
import com.music.hellomusic.ui.screens.dissolveOpacity
import com.music.hellomusic.ui.screens.dissolveProgress
import com.music.hellomusic.ui.screens.footSigma
import com.music.hellomusic.ui.screens.gaussianBlur
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class ArtistArtworkDissolveTest {

    /**
     * Read off Apple Music's artist page, held still at each point on a phone
     * 1080 pixels wide: pixels scrolled, the blur in dp, the opacity. The name
     * has 780 of those to go to the top bar.
     */
    private val measured = listOf(
        Triple(470, 0f, 1f), Triple(500, 1.6f, 0.89f), Triple(530, 3.6f, 0.785f), Triple(560, 5.6f, 0.69f),
        Triple(600, 8.0f, 0.56f), Triple(640, 10.2f, 0.455f), Triple(680, 13.2f, 0.357f), Triple(720, 15.5f, 0.267f),
        Triple(780, 18.1f, 0.152f),
    )

    @Test
    fun `the dissolve is the measured one`() {
        for ((scroll, blur, opacity) in measured) {
            val progress = dissolveProgress(0, scroll, 780f, 1100f)
            assertEquals("blur at $scroll", blur, dissolveBlurDp(progress), 1.5f)
            assertEquals("opacity at $scroll", opacity, dissolveOpacity(progress), 0.02f)
        }
        // Untouched for the first half of the way, and gone at the end of it.
        assertEquals(0f, dissolveBlurDp(0.5f), 0f)
        assertEquals(1f, dissolveOpacity(0.5f), 0f)
        assertEquals(0f, dissolveOpacity(DISSOLVE_END), 0f)
    }

    @Test
    fun `the foot is the measured one`() {
        // Pixels down the same page at rest, and how much of the photograph is left there.
        for ((row, left) in listOf(600 to 0.985f, 720 to 0.84f, 840 to 0.69f, 960 to 0.54f, 1080 to 0.39f, 1200 to 0.24f, 1400 to 0f)) {
            assertEquals("at $row", left, 1f - artistScrim(row / 1080f, 1f), 0.02f)
        }
        for ((row, sigma) in listOf(800 to 0f, 960 to 13f, 1080 to 32f, 1200 to 62f, 1320 to 110f)) {
            assertEquals("at $row", sigma, footSigma(row / 1080f) * 1080f, 6f)
        }
    }

    @Test
    fun `a pulled photograph grows as the measured one`() {
        // Pixels the page hangs down, and how much larger its 1080 pixel photograph is drawn.
        for ((pull, grown) in listOf(0 to 1f, 72 to 1.056f, 172 to 1.13f, 312 to 1.237f, 512 to 1.389f)) {
            assertEquals("at $pull", grown, artistStretch(pull.toFloat(), 1080f), 0.005f)
        }
        // Past the other end of the page there is nothing to stretch.
        assertEquals(1f, artistStretch(-200f, 1080f), 0f)
    }

    @Test
    fun `scrolling down only ever blurs and fades, with no step in either`() {
        for (i in 1..2000) {
            val before = (i - 1) / 2000f * DISSOLVE_END
            val now = i / 2000f * DISSOLVE_END
            val blurStep = dissolveBlurDp(now) - dissolveBlurDp(before)
            val fadeStep = dissolveOpacity(before) - dissolveOpacity(now)
            assertTrue("blur falls back at $now", blurStep >= -1e-4f)
            assertTrue("photo comes back at $now", fadeStep >= -1e-4f)
            assertTrue("blur jumps at $now", blurStep < 0.1f)
            assertTrue("opacity jumps at $now", fadeStep < 0.005f)
        }
    }

    @Test
    fun `progress follows the name past the top bar and stays put past both ends`() {
        assertEquals(0f, dissolveProgress(0, 0, 800f, 1100f), 0f)
        assertEquals(0.5f, dissolveProgress(0, 400, 800f, 1100f), 0.0001f)
        assertEquals(1f, dissolveProgress(0, 800, 800f, 1100f), 0.0001f)
        assertEquals(1.1f, dissolveProgress(0, 880, 800f, 1100f), 0.0001f)
        assertEquals(DISSOLVE_END, dissolveProgress(0, 5000, 800f, 1100f), 0f)
        // Scrolled past the header, whose offset then counts from another item.
        assertEquals(DISSOLVE_END, dissolveProgress(3, 0, 800f, 1100f), 0f)
        // The name not laid out yet.
        assertEquals(0f, dissolveProgress(0, 300, 0f, 0f), 0f)
    }

    @Test
    fun `a header that leaves early still takes the whole photograph with it`() {
        // Gone at 1.05 of the name's way, well before the dissolve would end by itself.
        assertEquals(1f, dissolveProgress(0, 1000, 1000f, 1050f), 0.0001f)
        assertEquals(DISSOLVE_END, dissolveProgress(0, 1050, 1000f, 1050f), 0.0001f)
    }

    @Test
    fun `the page's colour comes in over the foot without a step and ends whole`() {
        for (melted in listOf(0f, 0.5f, 1f)) {
            var before = artistScrim(0f, melted)
            assertEquals(0f, before, 0f)
            for (i in 1..1000) {
                val now = artistScrim(i / 1000f * ARTIST_FOOT_END, melted)
                assertTrue("back at $i", now >= before - 1e-4f)
                assertTrue("a step at $i", now - before < 0.01f)
                before = now
            }
            assertEquals(1f, before, 0.0001f)
        }
        // With nothing below the photograph's own edge, it has to be gone by there.
        assertEquals(1f, artistScrim(1f, 0f), 0.0001f)
    }

    @Test
    fun `blurring keeps a flat colour flat and spreads an edge evenly`() {
        val flat = IntArray(40 * 30) { 0xFF336699.toInt() }
        gaussianBlur(flat, 40, 30, 3f)
        assertTrue(flat.all { it == 0xFF336699.toInt() })

        val edge = IntArray(40 * 30) { if (it % 40 < 20) 0xFF000000.toInt() else 0xFFFFFFFF.toInt() }
        gaussianBlur(edge, 40, 30, 3f)
        val row = (0 until 40).map { edge[15 * 40 + it] and 0xFF }
        assertTrue(row.zipWithNext().all { (a, b) -> b >= a })
        assertEquals(0, row.first())
        assertEquals(255, row.last())
        assertTrue(abs(row[19] + row[20] - 255) <= 1)
    }
}
