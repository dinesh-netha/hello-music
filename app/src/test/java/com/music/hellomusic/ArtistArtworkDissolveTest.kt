package com.music.hellomusic

import com.music.hellomusic.ui.screens.ARTIST_FOOT_END
import com.music.hellomusic.ui.screens.DISSOLVE_END
import com.music.hellomusic.ui.screens.artistPageColor
import com.music.hellomusic.ui.screens.artistScrim
import com.music.hellomusic.ui.screens.artistStretch
import com.music.hellomusic.ui.screens.dissolveBlurDp
import com.music.hellomusic.ui.screens.dissolveOpacity
import com.music.hellomusic.ui.screens.dissolveProgress
import com.music.hellomusic.ui.screens.footSigma
import com.music.hellomusic.ui.screens.gaussianBlur
import com.music.hellomusic.ui.screens.progressiveFoot
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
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
    fun `the foot follows the locked tuned progressive blur and scrim curves`() {
        // Locked defaults: verticalShift=37px, blurStart=505/738, shoulder=4.5, mid=16, end=15 (clamped monotonic to 16), scrimStart=0.32, scrimCurve=0.96.
        assertEquals(0f, artistScrim(0f, 1f), 0.001f)
        assertEquals(0f, artistScrim(37f / 738f + ARTIST_FOOT_END * 0.32f, 1f), 0.001f)
        assertEquals(1f, artistScrim(37f / 738f + ARTIST_FOOT_END, 1f), 0.001f)
        // Light page curve still ends opaque.
        assertEquals(1f, artistScrim(ARTIST_FOOT_END, 1f, light = true), 0f)
        // Progressive blur stays sharp through shifted blurStart (542px) and ramps smoothly to 16px.
        assertEquals(0f, footSigma(542f / 738f), 0f)
        assertEquals(4.5f, footSigma(592f / 738f) * 738f, 0.2f)
        assertEquals(16f, footSigma(ARTIST_FOOT_END) * 738f, 0.5f)
        var prev = footSigma(0f)
        for (i in 1..200) {
            val cur = footSigma(i / 200f * ARTIST_FOOT_END)
            assertTrue("blur monotonic at $i", cur >= prev - 1e-6f)
            prev = cur
        }
    }

    @Test
    fun `the actual blur overlay enters transparently and softens a high contrast edge progressively`() {
        for (h in listOf(80, 150, 225, 226, 301)) {
            val w = 180
            val source = IntArray(w * h) { if (it % w < w / 2) 0xFF000000.toInt() else -1 }
            val layer = progressiveFoot(source, w, h)
            val first = h - layer.size / w
            assertTrue("shifted shoulders at height $h", first * 902f / h in 515f..550f)
            assertEquals("transparent first row", 0, layer[0] ushr 24)
            assertEquals("opaque end", 255, layer.last() ushr 24)
            val edge = (first until h).map { row ->
                val p = layer[(row - first) * w + w / 2 - 1]
                (p and 255) * (p ushr 24) / 255f
            }
            for ((a, b) in edge.zipWithNext()) {
                assertTrue("softening reversed at height $h", b >= a - 1f)
                assertTrue("abrupt edge at height $h", b - a < 8000f / h)
            }
            assertTrue("first shoulder detail", edge.first() == 0f)
            assertTrue("soft behind the name", edge[670 * h / 902 - first] > 60f)
        }
    }

    @Test
    fun `the progressive layer preserves flat colors`() {
        for (rgb in listOf(0x707070, 0x031114, 0x070707, 0xB64212)) {
            val color = rgb or (255 shl 24)
            val layer = progressiveFoot(IntArray(40 * 226) { color }, 40, 226)
            assertTrue(layer.all { it == 0 || (it and 0xFFFFFF) == rgb })
        }
    }

    @Test
    fun `an artist's page follows Apple Music's adaptive OKLab color grade`() {
        // Dark monochrome portrait (e.g. Anuv Jain) stays strictly achromatic deep charcoal.
        val darkMono = artistPageColor(Color(46, 44, 45))
        assertEquals(darkMono.red, darkMono.green, 0.005f)
        assertEquals(darkMono.green, darkMono.blue, 0.005f)
        assertTrue("darkMono luminance ${darkMono.luminance()}", darkMono.luminance() <= 0.02f)

        // Medium grey monochrome portrait (e.g. Yuvan Shankar Raja) stays smoky neutral grey, not black.
        val midMono = artistPageColor(Color(128, 128, 128))
        assertEquals(midMono.red, midMono.green, 0.005f)
        assertEquals(midMono.green, midMono.blue, 0.005f)
        assertTrue("midMono luminance ${midMono.luminance()}", midMono.luminance() in 0.12f..0.28f)

        // Cool dark slate-teal suit (e.g. A. R. Rahman) preserves hue without blooming pastel blue.
        val slate = artistPageColor(Color(24, 42, 48))
        assertTrue("slate blue >= green", slate.blue >= slate.green)
        assertTrue("slate green > red", slate.green > slate.red)
        assertTrue("slate luminance ${slate.luminance()}", slate.luminance() <= 0.03f)

        // Every dark/mid hue keeps readable white-text contrast.
        for (hue in 0 until 360 step 15) {
            for (lightness in listOf(0.14f, 0.24f)) {
                val graded = artistPageColor(Color.hsl(hue.toFloat(), 0.58f, lightness))
                assertTrue("white contrast on $hue/$lightness", 1.05f / (graded.luminance() + 0.05f) >= 4.5f)
            }
        }
        assertEquals(Color.Black, artistPageColor(Color.Black))
    }

    @Test
    fun `a pulled photograph grows as the measured one`() {
        // Pixels the page hangs down, and how much larger its 1107 pixel photograph is drawn.
        for ((pull, grown) in listOf(0 to 1f, 72 to 1.056f, 172 to 1.13f, 312 to 1.237f, 512 to 1.389f)) {
            assertEquals("at $pull", grown, artistStretch(pull.toFloat(), 1107f), 0.005f)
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
                val now = artistScrim(i / 1000f * (ARTIST_FOOT_END + 37f / 738f), melted)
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
