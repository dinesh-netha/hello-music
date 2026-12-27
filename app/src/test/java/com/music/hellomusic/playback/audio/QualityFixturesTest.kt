package com.music.hellomusic.playback.audio

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.DataReader
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.ParsableByteArray
import androidx.media3.common.util.UnstableApi
import androidx.media3.extractor.DefaultExtractorInput
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.extractor.Extractor
import androidx.media3.extractor.ExtractorOutput
import androidx.media3.extractor.PositionHolder
import androidx.media3.extractor.SeekMap
import androidx.media3.extractor.TrackOutput
import com.music.hellomusic.data.NerdStats
import com.music.hellomusic.data.QualityBadge
import com.music.hellomusic.data.QualityLevel
import com.music.hellomusic.playback.AlacConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Real files, opened by the extractors playback uses: a quarter second of tone
 * each, encoded by FFmpeg. What a file is must come out of the file.
 */
@androidx.annotation.OptIn(UnstableApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class QualityFixturesTest {

    @Test
    fun `alac depth and rate are read from the file`() {
        for ((file, depth, rate) in listOf(
            Triple("alac_16_44.m4a", 16, 44_100),
            Triple("alac_24_48.m4a", 24, 48_000),
            Triple("alac_24_96.m4a", 24, 96_000),
            Triple("alac_24_192.m4a", 24, 192_000),
        )) {
            val format = open(file)
            assertEquals(file, MimeTypes.AUDIO_ALAC, format.sampleMimeType)
            assertEquals(file, rate, format.sampleRate)
            assertEquals(file, AlacConfig(depth, 2, rate), AlacConfig.parse(format.initializationData.first()))
        }
    }

    @Test
    fun `each file is named the level it is`() {
        val expected = mapOf(
            "alac_16_44.m4a" to QualityLevel.LOSSLESS,
            "alac_24_48.m4a" to QualityLevel.LOSSLESS,
            "alac_24_96.m4a" to QualityLevel.HI_RES_LOSSLESS,
            "alac_24_192.m4a" to QualityLevel.HI_RES_LOSSLESS,
            "flac_16_44.flac" to QualityLevel.LOSSLESS,
            "flac_24_96.flac" to QualityLevel.HI_RES_LOSSLESS,
        )
        for ((file, level) in expected) {
            val format = open(file)
            assertEquals(file, level, levelOf(format))
        }
        val aac = open("aac_256.m4a")
        assertEquals(MimeTypes.AUDIO_AAC, aac.sampleMimeType)
        assertTrue("AAC is never lossless", !NerdStats.isLosslessMime(aac.sampleMimeType))
    }

    @Test
    fun `a config that names no alac depth is not believed`() {
        assertNull(AlacConfig.parse(null))
        assertNull(AlacConfig.parse(ByteArray(8)))
        assertNull(AlacConfig.parse(ByteArray(24)))
    }

    private fun levelOf(format: Format) = QualityBadge.levelOf(
        NerdStats.Snapshot(
            mimeType = format.sampleMimeType,
            sampleRateHz = format.sampleRate,
            bitrateKbps = null,
            channels = format.channelCount,
        ),
    )

    private fun open(name: String): Format {
        val bytes = javaClass.getResourceAsStream("/audio/$name")!!.readBytes()
        var at = 0
        val reader = DataReader { buffer, offset, length ->
            val n = minOf(length, bytes.size - at)
            if (n <= 0) {
                C.RESULT_END_OF_INPUT
            } else {
                bytes.copyInto(buffer, offset, at, at + n)
                at += n
                n
            }
        }
        var found: Format? = null
        val track = object : TrackOutput {
            override fun format(format: Format) {
                found = format
            }

            override fun sampleData(input: DataReader, length: Int, end: Boolean, part: Int): Int =
                input.read(ByteArray(length), 0, length)

            override fun sampleData(data: ParsableByteArray, length: Int, part: Int) = data.skipBytes(length)

            override fun sampleMetadata(
                timeUs: Long,
                flags: Int,
                size: Int,
                offset: Int,
                cryptoData: TrackOutput.CryptoData?,
            ) = Unit
        }
        val output = object : ExtractorOutput {
            override fun track(id: Int, type: Int): TrackOutput = track
            override fun endTracks() = Unit
            override fun seekMap(seekMap: SeekMap) = Unit
        }
        val position = PositionHolder()
        for (candidate in DefaultExtractorsFactory().createExtractors(Uri.parse("file:///$name"), emptyMap())) {
            at = 0
            var input = DefaultExtractorInput(reader, 0, bytes.size.toLong())
            val fits = runCatching { candidate.sniff(input) }.getOrDefault(false)
            if (!fits) continue
            at = 0
            input = DefaultExtractorInput(reader, 0, bytes.size.toLong())
            candidate.init(output)
            repeat(MAX_READS) {
                if (found != null) return found!!
                when (candidate.read(input, position)) {
                    Extractor.RESULT_SEEK -> {
                        at = position.position.toInt()
                        input = DefaultExtractorInput(reader, position.position, bytes.size.toLong())
                    }
                    Extractor.RESULT_END_OF_INPUT -> return@repeat
                }
            }
        }
        return found ?: error("no audio track in $name")
    }

    private companion object {
        const val MAX_READS = 2_000
    }
}
