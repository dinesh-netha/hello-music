package com.music.hellomusic.data.innertube

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Which rung of YouTube's ladder High Efficiency lands on. */
class HighEfficiencyPickTest {

    private fun pick(vararg ladder: Pair<Int, String>, ceiling: Int = 64) =
        StreamResolver.underCeiling(ladder.toList(), ceiling) { it.startsWith("aac") }

    @Test
    fun `low-bitrate AAC goes ahead of the Opus beside it`() {
        assertEquals("aac48", pick(48 to "aac48", 50 to "opus50", 70 to "opus70", 128 to "aac128", 160 to "opus160"))
    }

    @Test
    fun `lean Opus stands in where the only AAC is a 128`() {
        assertEquals("opus50", pick(50 to "opus50", 70 to "opus70", 128 to "aac128", 160 to "opus160"))
    }

    @Test
    fun `above that rung the best within the ceiling still wins, whatever its codec`() {
        assertEquals("opus160", pick(48 to "aac48", 128 to "aac128", 160 to "opus160", ceiling = Int.MAX_VALUE))
        assertEquals("aac128", pick(48 to "aac48", 128 to "aac128", 160 to "opus160", ceiling = 128))
    }

    @Test
    fun `only a stream well past the ceiling is worth a second look`() {
        assertTrue(StreamResolver.overspends(130, 64))
        assertFalse(StreamResolver.overspends(70, 64))
        assertFalse(StreamResolver.overspends(160, Int.MAX_VALUE))
    }
}
