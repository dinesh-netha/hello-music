package com.music.hellomusic

import com.music.hellomusic.ui.player.StoryBackdrop
import com.music.hellomusic.ui.player.accentOf
import com.music.hellomusic.ui.player.usesTallScript
import com.music.hellomusic.ui.player.wrapLyric
import java.text.BreakIterator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The parts of the lyrics story that are plain arithmetic: where rows break, and its colours. */
class LyricsShareTextTest {
    private fun rows(text: String, width: Int) =
        wrapLyric(text, width.toFloat()) { from, to -> (to - from).toFloat() }.map { text.substring(it) }

    @Test fun breaksBetweenWords() {
        assertEquals(listOf("never gonna", "give you up"), rows("never gonna give you up", 12))
    }

    @Test fun keepsTheLineBreaksItWasGiven() {
        assertEquals(listOf("one", "two", "three"), rows("one\ntwo\r\n\nthree", 40))
    }

    @Test fun splitsAWordWiderThanTheRow() {
        assertEquals(listOf("aaaa", "aaaa", "aa"), rows("a".repeat(10), 4))
    }

    @Test fun breaksJapaneseWithoutSpaces() {
        val text = "君の名前を呼ぶ声が聞こえる"
        val rows = rows(text, 5)
        assertTrue(rows.size > 1)
        assertEquals(text, rows.joinToString(""))
    }

    @Test fun losesNothingAndNeverCutsInsideACharacter() {
        val verses = listOf(
            "நீ கவிதைகளா கனவுகளா கயல்விழியே",
            "నీ కళ్ళలో నా స్వప్నం క్షణక్షణం",
            "तेरी आँखों में क्षितिज की रोशनी",
            "ನಿನ್ನ ಕಣ್ಣಲ್ಲಿ ಸ್ವಪ್ನ", "എന്റെ സ്വപ്നങ്ങളിൽ നക്ഷത്രം", "Family 👨‍👩‍👧 forever, (don't) stop—now!",
        )
        for (text in verses) for (width in 1..text.length) {
            val ranges = wrapLyric(text, width.toFloat()) { from, to -> (to - from).toFloat() }
            assertEquals(text.filterNot(Char::isWhitespace), ranges.joinToString("") { text.substring(it) }.filterNot(Char::isWhitespace))
            val characters = BreakIterator.getCharacterInstance().apply { setText(text) }
            ranges.forEach { assertTrue("$text at ${it.first}", characters.isBoundary(it.first)) }
        }
    }

    @Test fun anEmptyLineHasNoRows() = assertEquals(emptyList<String>(), rows("  ", 10))

    @Test fun knowsWhichScriptsStackMarks() {
        listOf("தமிழ்", "తెలుగు", "हिन्दी", "ಕನ್ನಡ", "മലയാളം", "ไทย", "العربية", "mixed தமிழ்").forEach {
            assertTrue(it, usesTallScript(it))
        }
        listOf("English", "Español", "Русский", "日本語", "한국어").forEach { assertFalse(it, usesTallScript(it)) }
    }

    // ── Colours ─────────────────────────────────────────────────────────────

    private fun story(vararg colours: Int): List<IntArray> {
        // The colours in stripes across a small cover.
        val side = 24
        val backdrop = StoryBackdrop(IntArray(side * side) { colours[it % side * colours.size / side] }, side)
        return (0 until 160).map { y -> IntArray(90).also { backdrop.fillRow(it, y, 90, 160) } }
    }

    private fun mean(rows: List<IntArray>): Triple<Double, Double, Double> {
        val all = rows.flatMap { it.asList() }
        return Triple(
            all.map { it shr 16 and 0xFF }.average(), all.map { it shr 8 and 0xFF }.average(), all.map { it and 0xFF }.average(),
        )
    }

    @Test fun takesItsColourFromTheCover() {
        val (rr, rg, rb) = mean(story(0xFFC01818.toInt(), 0xFF555555.toInt()))
        assertTrue(rr > rg * 1.5 && rr > rb * 1.5)
        val (br, bg, bb) = mean(story(0xFF1840C0.toInt(), 0xFF18A0C0.toInt()))
        assertTrue(bb > br * 1.5 && bb > bg)
        val (pr, pg, pb) = mean(story(0xFF7020B0.toInt(), 0xFF401080.toInt()))
        assertTrue(pb > pg * 1.5 && pr > pg * 1.3)
        val (gr, gg, gb) = mean(story(0xFFE0A020.toInt(), 0xFF805010.toInt()))
        assertTrue(gr > gg && gg > gb * 1.3)
    }

    @Test fun aGreyCoverStaysGrey() {
        assertNull(accentOf(IntArray(100) { 0xFF808080.toInt() }))
        for (row in story(0xFF202020.toInt(), 0xFFE0E0E0.toInt())) for (pixel in row) {
            val r = pixel shr 16 and 0xFF
            assertTrue(kotlin.math.abs(r - (pixel shr 8 and 0xFF)) <= 2 && kotlin.math.abs(r - (pixel and 0xFF)) <= 2)
        }
    }

    /** WCAG's 3:1 for large bold type, over the card's 30% veil, on the palest covers there are. */
    @Test fun whiteTypeReadsOverEveryCover() {
        val covers = listOf(0xFFFFFFFF, 0xFFFFFF00, 0xFF00FFFF, 0xFFFFC0CB, 0xFF80FF80, 0xFFFF0000, 0xFF000000)
        for (cover in covers) for (row in story(cover.toInt())) for (pixel in row) {
            fun channel(shift: Int): Double {
                val v = (pixel shr shift and 0xFF) / 255.0 * (1 - 0x4D / 255.0)
                return if (v <= 0.04045) v / 12.92 else Math.pow((v + 0.055) / 1.055, 2.4)
            }
            val light = 0.2126 * channel(16) + 0.7152 * channel(8) + 0.0722 * channel(0)
            assertTrue("%x".format(cover), 1.05 / (light + 0.05) >= 4.5)
        }
    }
}
