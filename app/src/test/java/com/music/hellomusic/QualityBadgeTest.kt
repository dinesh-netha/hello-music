package com.music.hellomusic

import com.music.hellomusic.data.NerdStats
import com.music.hellomusic.data.QualityBadge
import com.music.hellomusic.data.QualityKind
import com.music.hellomusic.data.QualityLevel
import com.music.hellomusic.data.TelemetryProvenance
import com.music.hellomusic.data.sources.StreamFormat
import com.music.hellomusic.ui.components.audioFormatLine
import org.junit.Assert.assertEquals
import org.junit.Test

/** The badge under the seek bar names what is playing, and nothing it can't prove. */
class QualityBadgeTest {

    private fun badge(
        mime: String?,
        kbps: Int? = null,
        rate: Int? = null,
        bits: Int? = null,
        claimed: StreamFormat? = null,
        provenance: TelemetryProvenance = TelemetryProvenance.AUTHORITATIVE,
    ) = QualityBadge.of(snapshot(mime, kbps, rate, bits, claimed, provenance))

    private fun snapshot(
        mime: String?,
        kbps: Int? = null,
        rate: Int? = null,
        bits: Int? = null,
        claimed: StreamFormat? = null,
        provenance: TelemetryProvenance = TelemetryProvenance.AUTHORITATIVE,
    ) = NerdStats.Snapshot(
        mimeType = mime,
        bitrateKbps = kbps,
        sampleRateHz = rate,
        channels = 2,
        bitDepth = bits,
        claimed = claimed,
        bitrateProvenance = provenance,
    )

    @Test
    fun `compressed audio is named by codec and bitrate`() {
        assertEquals("AAC 256 kbps", badge("audio/mp4a-latm", 256).text)
        assertEquals("AAC 128 kbps", badge("audio/mp4a-latm", 128).text)
        assertEquals("Opus 160 kbps", badge("audio/opus", 160).text)
        assertEquals("MP3 320 kbps", badge("audio/mpeg", 320).text)
        assertEquals("Vorbis 192 kbps", badge("audio/vorbis", 192).text)
        assertEquals("E-AC-3 640 kbps", badge("audio/eac3", 640).text)
    }

    @Test
    fun `compressed audio is never lossless, whatever the source promised or the decoder puts out`() {
        val promised = badge("audio/opus", 160, 48_000, 24, claimed = StreamFormat(codec = "flac", bitDepth = 24))
        assertEquals(QualityKind.COMPRESSED, promised.kind)
        assertEquals("Opus 160 kbps", promised.text)
        assertEquals(QualityKind.COMPRESSED, badge("audio/mp4a-latm", 320, 96_000, 32).kind)
    }

    @Test
    fun `lossless and hi-res part at 48 kHz`() {
        for (mime in listOf("audio/flac", "audio/alac", "audio/raw")) {
            assertEquals(QualityKind.LOSSLESS, badge(mime, rate = 44_100, bits = 16).kind)
            assertEquals(QualityKind.LOSSLESS, badge(mime, rate = 48_000, bits = 24).kind)
            for (rate in listOf(88_200, 96_000, 176_400, 192_000)) {
                assertEquals("$mime $rate", QualityKind.HI_RES_LOSSLESS, badge(mime, rate = rate, bits = 24).kind)
            }
        }
        // A rate nobody has measured isn't a reason to claim the higher one.
        val claimed = StreamFormat(codec = "flac", sampleRateHz = 192_000, bitDepth = 24)
        assertEquals(QualityKind.LOSSLESS, badge("audio/flac", claimed = claimed).kind)
    }

    @Test
    fun `atmos only when the stream carries it`() {
        assertEquals(QualityKind.DOLBY_ATMOS, badge("audio/eac3-joc", 768).kind)
        assertEquals(QualityKind.COMPRESSED, badge("audio/eac3", 768).kind)
    }

    @Test
    fun `a guessed bitrate is left off`() {
        assertEquals("AAC", badge("audio/mp4a-latm", 320, provenance = TelemetryProvenance.DERIVED).text)
        assertEquals("Opus", badge("audio/opus").text)
    }

    @Test
    fun `nothing measured is unknown`() {
        assertEquals(QualityBadge.UNKNOWN, QualityBadge.of(null))
        assertEquals(QualityBadge.UNKNOWN, badge(null))
        assertEquals(QualityBadge.UNKNOWN, badge(null, claimed = StreamFormat(codec = "flac")))
        assertEquals(QualityKind.HIGH_QUALITY, badge(null, 320).kind)
    }

    @Test
    fun `the sheet names only the level`() {
        fun level(mime: String?, kbps: Int? = null, rate: Int? = null, claimed: StreamFormat? = null) =
            QualityBadge.levelOf(snapshot(mime, kbps, rate, claimed = claimed))
        assertEquals(QualityLevel.HIGH_EFFICIENCY, level("audio/opus", 64))
        assertEquals(QualityLevel.HIGH_EFFICIENCY, level("audio/mp4a-latm", 128))
        assertEquals(QualityLevel.HIGH_EFFICIENCY, level("audio/opus", 160))
        assertEquals(QualityLevel.HIGH_QUALITY, level("audio/mp4a-latm", 256))
        assertEquals(QualityLevel.HIGH_QUALITY, level("audio/mpeg", 320))
        assertEquals(QualityLevel.LOSSLESS, level("audio/flac", 900, 44_100))
        assertEquals(QualityLevel.HI_RES_LOSSLESS, level("audio/flac", 3200, 96_000))
        assertEquals(QualityLevel.DOLBY_ATMOS, level("audio/eac3-joc", 768))
        // A promise of lossless, however good, doesn't lift a compressed stream.
        assertEquals(QualityLevel.HIGH_EFFICIENCY, level("audio/opus", 160, claimed = StreamFormat(codec = "flac")))
    }

    @Test
    fun `no level without a measured bitrate`() {
        assertEquals(null, QualityBadge.levelOf(null))
        assertEquals(null, QualityBadge.levelOf(snapshot("audio/opus")))
        assertEquals(
            null,
            QualityBadge.levelOf(snapshot("audio/mp4a-latm", 320, provenance = TelemetryProvenance.DERIVED)),
        )
    }

    @Test
    fun `the format line has only what was measured`() {
        assertEquals("16-bit/44.1 kHz ALAC", audioFormatLine(snapshot("audio/alac", 900, 44_100, 16)))
        assertEquals("24-bit/96 kHz FLAC", audioFormatLine(snapshot("audio/flac", 3200, 96_000, 24)))
        assertEquals("FLAC", audioFormatLine(snapshot("audio/flac")))
        assertEquals(null, audioFormatLine(snapshot("audio/opus", 160, 48_000, 16)))
        assertEquals(null, audioFormatLine(null))
    }
}
