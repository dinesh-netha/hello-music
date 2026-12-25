package com.music.hellomusic.ui.player

import java.text.BreakIterator

/**
 * [text] broken into rows no wider than [width], as the range of characters
 * each row holds.
 *
 * Breaks fall where the language allows them, which the platform's own rules
 * decide: between words, after a hyphen, and between the characters of Japanese
 * or Chinese, which have no spaces at all. A single word wider than the row is
 * split between whole characters, never inside one, so a vowel sign or a
 * conjunct is not torn off its letter. Line breaks already in the text are kept.
 *
 * Every character that isn't white space at a row's edge is in exactly one row.
 *
 * @param measure The drawn width of the characters from the first index up to,
 * and not including, the second.
 */
internal fun wrapLyric(text: String, width: Float, measure: (Int, Int) -> Float): List<IntRange> {
    val rows = mutableListOf<IntRange>()

    fun trimmedEnd(from: Int, to: Int): Int {
        var end = to
        while (end > from && text[end - 1].isWhitespace()) end--
        return end
    }

    fun fits(from: Int, to: Int) = measure(from, trimmedEnd(from, to)) <= width

    fun wrapParagraph(paragraphStart: Int, paragraphEnd: Int) {
        val words = BreakIterator.getLineInstance().apply { setText(text) }
        val characters = BreakIterator.getCharacterInstance().apply { setText(text) }

        /** The furthest of [breaks] the row starting at [from] reaches, or [from] when none fits. */
        fun reach(breaks: BreakIterator, from: Int): Int {
            var end = from
            while (end < paragraphEnd) {
                val next = breaks.following(end).let {
                    if (it == BreakIterator.DONE) paragraphEnd else minOf(it, paragraphEnd)
                }
                if (!fits(from, next)) break
                end = next
            }
            return end
        }

        var start = paragraphStart
        while (true) {
            while (start < paragraphEnd && text[start].isWhitespace()) start++
            if (start >= paragraphEnd) return
            var end = reach(words, start)
            if (end == start) end = reach(characters, start)
            // Not even one character fits: it goes on a row of its own anyway.
            if (end == start) {
                end = characters.following(start).takeIf { it != BreakIterator.DONE } ?: paragraphEnd
            }
            rows += start until trimmedEnd(start, end)
            start = end
        }
    }

    var from = 0
    while (from <= text.length) {
        val to = text.indexOfAny(charArrayOf('\n', '\r'), from).let { if (it < 0) text.length else it }
        wrapParagraph(from, to)
        from = to + 1
    }
    return rows
}

/**
 * Whether [text] has letters from a script that joins them or stacks marks on
 * them — Hindi, Telugu, Tamil, Kannada, Malayalam and the other Indic scripts,
 * Arabic and Hebrew, Thai, Lao, Tibetan, Burmese, Khmer — and so needs taller
 * rows than Latin and no tracking.
 */
internal fun usesTallScript(text: String): Boolean = text.any { it in TALL_SCRIPTS || it in KHMER }

/** Hebrew through Burmese, which Unicode keeps side by side. */
private val TALL_SCRIPTS = '\u0590'..'\u109F'
private val KHMER = '\u1780'..'\u17FF'
