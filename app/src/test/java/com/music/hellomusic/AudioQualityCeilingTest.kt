package com.music.hellomusic

import com.music.hellomusic.data.settings.AppSettings
import com.music.hellomusic.data.settings.AudioQuality
import com.music.hellomusic.data.sources.StreamRequest
import com.music.hellomusic.data.sources.StreamFormat
import com.music.hellomusic.data.settings.DownloadQuality
import com.music.hellomusic.data.settings.permits
import com.music.hellomusic.data.sources.SourceKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Which sources each streaming ceiling pays for — the rule every playback
 * walk filters on, and the one a lowered ceiling has to take back from
 * whatever was already pinned or found under the old one.
 */
class AudioQualityCeilingTest {

    private val lossless = SourceKind.entries.filter { it.canServeLossless }

    @Test
    fun `both lossless rungs ask every source`() {
        SourceKind.entries.forEach {
            assertTrue(it.name, AudioQuality.LOSSLESS.permits(it))
            assertTrue(it.name, AudioQuality.HI_RES_LOSSLESS.permits(it))
        }
    }

    @Test
    fun `lossless stops at 48 kHz and hi-res takes everything`() {
        val cd = StreamFormat(codec = "flac", sampleRateHz = 44_100, bitDepth = 16)
        val deep = StreamFormat(codec = "flac", sampleRateHz = 48_000, bitDepth = 24)
        val unstated = StreamFormat(codec = "flac")
        val aac = StreamFormat(codec = "aac", kbps = 320, sampleRateHz = 96_000)
        val over = listOf(88_200, 96_000, 176_400, 192_000)
            .map { StreamFormat(codec = "flac", sampleRateHz = it, bitDepth = 24) } +
            StreamFormat(codec = "alac", sampleRateHz = 96_000) + StreamFormat(codec = "dsf")

        for (format in listOf(cd, deep, unstated, aac)) {
            assertTrue(format.summary, AudioQuality.LOSSLESS.permits(format))
            assertTrue(format.summary, StreamRequest.Lossless.accepts(format))
        }
        for (format in over) {
            assertFalse(format.summary, AudioQuality.LOSSLESS.permits(format))
            assertFalse(format.summary, StreamRequest.Lossless.accepts(format))
            assertTrue(format.summary, AudioQuality.HI_RES_LOSSLESS.permits(format))
            assertTrue(format.summary, StreamRequest.HiResLossless.accepts(format))
        }
    }

    /** The old top rung was saved as "LOSSLESS" and was never capped. */
    @Test
    fun `a pick saved before hi-res had its own rung keeps what it allowed`() {
        assertEquals(AudioQuality.HI_RES_LOSSLESS, AudioQuality.fromStored("LOSSLESS"))
        assertEquals(DownloadQuality.HI_RES_LOSSLESS, DownloadQuality.fromStored("LOSSLESS"))
        assertEquals(AudioQuality.HIGH, AudioQuality.fromStored("HIGH"))
        assertEquals(AudioQuality.LOW, AudioQuality.fromStored("LOW"))
        assertEquals(null, AudioQuality.fromStored("nonsense"))
        AudioQuality.entries.forEach { assertEquals(it, AudioQuality.fromStored(it.stored)) }
        DownloadQuality.entries.forEach { assertEquals(it, DownloadQuality.fromStored(it.stored)) }
    }

    /**
     * Standard has no option of its own any more. Its listeners see High
     * Quality picked, and go on spending what they did until they pick one.
     */
    @Test
    fun `standard is shown as high quality and keeps its data use`() {
        val kept = AudioQuality.fromStored("MEDIUM")!!
        assertEquals(AudioQuality.HIGH, kept.shownAs)
        SourceKind.entries.forEach { assertEquals(it.name, it == SourceKind.YOUTUBE, kept.permits(it)) }
        assertFalse(kept.wantsLossless)

        val download = DownloadQuality.fromStored("STANDARD")!!
        assertEquals(DownloadQuality.HIGH, download.shownAs)
        assertEquals(128, download.maxKbps)
    }

    @Test
    fun `the four options, in order, are all that is offered`() {
        val names = listOf("High Efficiency", "High Quality", "Lossless", "Hi-Res Lossless")
        assertEquals(names, AudioQuality.choices.map { it.label })
        assertEquals(names, DownloadQuality.choices.map { it.label })
        assertEquals(64, AudioQuality.LOW.maxKbps)
        assertEquals(64, DownloadQuality.LOW.maxKbps)
    }

    @Test
    fun `each rung is estimated to cost at least as much as the one below`() {
        val megabytes = AudioQuality.entries.map { it.estimatedMegabytes(180) }
        assertEquals(megabytes.sorted(), megabytes)
        // The figures Apple Music gives for the same two tiers.
        assertEquals(36, AudioQuality.LOSSLESS.estimatedMegabytes(180))
        assertEquals(145, AudioQuality.HI_RES_LOSSLESS.estimatedMegabytes(180))
    }

    @Test
    fun `high skips every source that can serve lossless and keeps JioSaavn`() {
        lossless.forEach { assertFalse(it.name, AudioQuality.HIGH.permits(it)) }
        assertTrue(AudioQuality.HIGH.permits(SourceKind.JIOSAAVN))
        assertTrue(AudioQuality.HIGH.permits(SourceKind.YOUTUBE))
    }

    @Test
    fun `low leaves YouTube alone`() {
        SourceKind.entries.forEach { kind ->
            assertEquals(kind.name, kind == SourceKind.YOUTUBE, AudioQuality.LOW.permits(kind))
        }
    }

    @Test
    fun `a lower rung never permits a source a higher one skips`() {
        val rungs = AudioQuality.entries
        for (i in rungs.indices) for (j in i + 1 until rungs.size) {
            SourceKind.entries.forEach { kind ->
                if (rungs[i].permits(kind)) assertTrue("${rungs[j]} / $kind", rungs[j].permits(kind))
            }
        }
    }

    @Test
    fun `the watch override caps a lossless ceiling`() {
        val wifi = AppSettings.audioQualityWifi.value
        val metered = AppSettings.meteredConnection.value
        val override = AppSettings.streamCeilingOverride.value
        try {
            AppSettings.meteredConnection.value = false
            AppSettings.audioQualityWifi.value = AudioQuality.LOSSLESS
            AppSettings.streamCeilingOverride.value = AudioQuality.HIGH
            assertEquals(AudioQuality.HIGH, AppSettings.effectiveAudioQuality)
            AppSettings.audioQualityWifi.value = AudioQuality.LOW
            assertEquals(AudioQuality.LOW, AppSettings.effectiveAudioQuality)
        } finally {
            AppSettings.audioQualityWifi.value = wifi
            AppSettings.meteredConnection.value = metered
            AppSettings.streamCeilingOverride.value = override
        }
    }
}
