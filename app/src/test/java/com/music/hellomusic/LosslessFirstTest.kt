package com.music.hellomusic

import com.music.hellomusic.data.sources.StreamLengthProbe
import com.music.hellomusic.playback.HighQualityYouTube
import com.music.hellomusic.playback.flacSampleRate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** What decides, before a song starts, that a stream is good enough to start it on. */
class LosslessFirstTest {

    @Test
    fun `youtube's low formats are refused and its best are not`() {
        listOf(139, 249, 250, 599, 600).forEach { assertTrue("itag $it", HighQualityYouTube.isLow(it, null)) }
        listOf(251, 140, 141).forEach { assertFalse("itag $it", HighQualityYouTube.isLow(it, null)) }
    }

    @Test
    fun `a quiet song in the best format is not mistaken for a low one`() {
        assertFalse(HighQualityYouTube.isLow(251, 72))
        assertTrue(HighQualityYouTube.isLow(null, 64))
        assertFalse(HighQualityYouTube.isLow(null, 130))
        assertFalse(HighQualityYouTube.isLow(null, null))
    }

    /** A real STREAMINFO layout: 20 bits of sample rate from byte 18. */
    private fun flac(rate: Int) = ByteArray(21).apply {
        "fLaC".toByteArray().copyInto(this)
        this[18] = (rate shr 12).toByte()
        this[19] = (rate shr 4).toByte()
        this[20] = ((rate and 0xF) shl 4).toByte()
    }

    @Test
    fun `a flac file states its sample rate`() {
        listOf(44_100, 48_000, 96_000, 192_000).forEach { assertEquals(it, flacSampleRate(flac(it))) }
        assertNull(flacSampleRate(ByteArray(21)))
        assertNull(flacSampleRate(ByteArray(4)))
    }

    @Test
    fun `an mp3 served as lossless is recognised and a flac is not`() {
        fun head(vararg b: Int) = ByteArray(16).also { a -> b.forEachIndexed { i, v -> a[i] = v.toByte() } }
        assertEquals("mp3", StreamLengthProbe.lossyCodecOf(head(0xFF, 0xFB, 0x90, 0)))
        assertEquals("aac", StreamLengthProbe.lossyCodecOf(head(0xFF, 0xF1, 0x50, 0)))
        // An ID3 tag can sit in front of a FLAC as well.
        assertNull(StreamLengthProbe.lossyCodecOf(head('I'.code, 'D'.code, '3'.code, 4)))
        assertNull(StreamLengthProbe.lossyCodecOf(flac(44_100)))
    }
}
