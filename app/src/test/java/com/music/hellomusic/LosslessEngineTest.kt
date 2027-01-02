package com.music.hellomusic

import com.music.hellomusic.data.settings.AppSettings
import com.music.hellomusic.data.settings.AudioQuality
import com.music.hellomusic.data.sources.SourceResolver
import com.music.hellomusic.data.sources.StreamFormat
import com.music.hellomusic.playback.QualityLock
import com.music.hellomusic.playback.audio.LosslessFormatVerifier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

class LosslessEngineTest {

    private fun flacHeader(sampleRateHz: Int, channels: Int, bitDepth: Int, totalSamples: Long = 44100L * 180): ByteArray {
        val out = ByteArray(42)
        val buf = ByteBuffer.wrap(out).order(ByteOrder.BIG_ENDIAN)
        buf.put('f'.code.toByte()).put('L'.code.toByte()).put('a'.code.toByte()).put('C'.code.toByte())
        // Last metadata block flag = 0x80, type = 0 (STREAMINFO), length = 34
        buf.putInt((0x80 shl 24) or 34)
        // Skip min/max block size (4) and frame size (6) -> offset 18
        val packed = ((sampleRateHz.toLong() and 0xFFFFFL) shl 44) or
            (((channels - 1).toLong() and 0x7L) shl 41) or
            (((bitDepth - 1).toLong() and 0x1FL) shl 36) or
            (totalSamples and 0x000F_FFFF_FFFFL)
        buf.putLong(18, packed)
        return out
    }

    private fun wavHeader(audioFormat: Int, channels: Int, sampleRateHz: Int, bitDepth: Int): ByteArray {
        val out = ByteArray(44)
        val buf = ByteBuffer.wrap(out).order(ByteOrder.LITTLE_ENDIAN)
        buf.put("RIFF".toByteArray(Charsets.US_ASCII))
        buf.putInt(36)
        buf.put("WAVE".toByteArray(Charsets.US_ASCII))
        buf.put("fmt ".toByteArray(Charsets.US_ASCII))
        buf.putInt(16)
        buf.putShort(audioFormat.toShort())
        buf.putShort(channels.toShort())
        buf.putInt(sampleRateHz)
        buf.putInt(sampleRateHz * channels * (bitDepth / 8))
        buf.putShort((channels * (bitDepth / 8)).toShort())
        buf.putShort(bitDepth.toShort())
        buf.put("data".toByteArray(Charsets.US_ASCII))
        buf.putInt(0)
        return out
    }

    @Test
    fun `detects genuine Hi-Res and CD-quality FLAC headers`() {
        val hiRes = LosslessFormatVerifier.inspect(flacHeader(192_000, 2, 24))
        assertNotNull(hiRes)
        assertEquals("flac", hiRes!!.codec)
        assertTrue(hiRes.isLossless)
        assertEquals(24, hiRes.bitDepth)
        assertEquals(192_000, hiRes.sampleRateHz)
        assertEquals(2, hiRes.channels)
        assertEquals(LosslessFormatVerifier.Tier.HI_RES_LOSSLESS, hiRes.tier)

        val cd = LosslessFormatVerifier.inspect(flacHeader(44_100, 2, 16))
        assertNotNull(cd)
        assertEquals(16, cd!!.bitDepth)
        assertEquals(44_100, cd.sampleRateHz)
        assertEquals(LosslessFormatVerifier.Tier.LOSSLESS, cd.tier)
    }

    @Test
    fun `detects genuine PCM WAV and rejects compressed WAV`() {
        val pcm = LosslessFormatVerifier.inspect(wavHeader(audioFormat = 1, channels = 2, sampleRateHz = 48_000, bitDepth = 24))
        assertNotNull(pcm)
        assertEquals("wav", pcm!!.codec)
        assertTrue(pcm.isLossless)
        assertEquals(24, pcm.bitDepth)
        assertEquals(48_000, pcm.sampleRateHz)

        val nonPcm = LosslessFormatVerifier.inspect(wavHeader(audioFormat = 0x0055, channels = 2, sampleRateHz = 44_100, bitDepth = 16))
        assertNull(nonPcm)
    }

    @Test
    fun `detects ALAC vs fake-lossless AAC inside MP4 container`() {
        val alac = "0000ftypM4A 0000alac0000".toByteArray(Charsets.US_ASCII)
        val inspectedAlac = LosslessFormatVerifier.inspect(alac)
        assertNotNull(inspectedAlac)
        assertEquals("alac", inspectedAlac!!.codec)
        assertTrue(inspectedAlac.isLossless)

        val fakeMp4 = "0000ftypM4A 0000mp4a0000".toByteArray(Charsets.US_ASCII)
        val inspectedAac = LosslessFormatVerifier.inspect(fakeMp4)
        assertNotNull(inspectedAac)
        assertEquals("aac", inspectedAac!!.codec)
        assertFalse(inspectedAac.isLossless)
    }

    @Test
    fun `detects fake lossless MP3 Ogg Opus and ADTS AAC`() {
        val id3 = byteArrayOf('I'.code.toByte(), 'D'.code.toByte(), '3'.code.toByte(), 3, 0, 0, 0, 0, 0, 0)
        assertFalse(LosslessFormatVerifier.inspect(id3)!!.isLossless)
        assertEquals("mp3", LosslessFormatVerifier.inspect(id3)!!.codec)

        val opus = "OggS\u0000\u0002\u0000\u0000\u0000\u0000\u0000\u0000OpusHead".toByteArray(Charsets.ISO_8859_1)
        assertFalse(LosslessFormatVerifier.inspect(opus)!!.isLossless)
        assertEquals("opus", LosslessFormatVerifier.inspect(opus)!!.codec)

        val adts = byteArrayOf(0xFF.toByte(), 0xF1.toByte(), 0x50, 0x80.toByte())
        assertFalse(LosslessFormatVerifier.inspect(adts)!!.isLossless)
        assertEquals("aac", LosslessFormatVerifier.inspect(adts)!!.codec)
    }

    @Test
    fun `enforces strict Hi-Res over Lossless over High Quality priority ladder`() {
        val ordered = listOf(
            StreamFormat(codec = "flac", bitDepth = 24, sampleRateHz = 192_000),
            StreamFormat(codec = "flac", bitDepth = 24, sampleRateHz = 176_400),
            StreamFormat(codec = "flac", bitDepth = 24, sampleRateHz = 96_000),
            StreamFormat(codec = "flac", bitDepth = 24, sampleRateHz = 88_200),
            StreamFormat(codec = "flac", bitDepth = 24, sampleRateHz = 48_000),
            StreamFormat(codec = "flac", bitDepth = 24, sampleRateHz = 44_100),
            StreamFormat(codec = "flac", bitDepth = 16, sampleRateHz = 48_000),
            StreamFormat(codec = "flac", bitDepth = 16, sampleRateHz = 44_100),
            StreamFormat(codec = "mp4", kbps = 320),
            StreamFormat(codec = "opus", kbps = 160),
            StreamFormat(codec = "aac", kbps = 48),
        )
        for (i in 0 until ordered.lastIndex) {
            assertTrue(
                "${ordered[i]} must outrank ${ordered[i + 1]}",
                LosslessFormatVerifier.comparePriority(ordered[i], ordered[i + 1]) > 0,
            )
            if (i < ordered.lastIndex - 2) {
                assertTrue(
                    "SourceResolver.isBetter(${ordered[i]}, ${ordered[i + 1]}) must be true",
                    SourceResolver.isBetter(ordered[i], ordered[i + 1]),
                )
            }
        }
    }

    @Test
    fun `QualityLock is strictly immutable after playback starts`() {
        val prevWifi = AppSettings.audioQualityWifi.value
        val prevCell = AppSettings.audioQualityCellular.value
        try {
            AppSettings.audioQualityWifi.value = AudioQuality.HI_RES_LOSSLESS
            AppSettings.audioQualityCellular.value = AudioQuality.HI_RES_LOSSLESS

            val trackA = "lossless-lock-test-a"
            QualityLock.onPlaying(setOf(trackA))
            val firstSession = QualityLock.sessionOf(trackA)
            assertNotNull(firstSession)
            assertEquals(AudioQuality.HI_RES_LOSSLESS, firstSession!!.lockedQuality)

            assertTrue(
                QualityLock.recordResolvedFormat(
                    mediaId = trackA,
                    verifiedLossless = true,
                    codec = "flac",
                    bitDepth = 24,
                    sampleRateHz = 96_000,
                ),
            )
            QualityLock.onStarted(trackA)

            // Once playback started, nothing may downgrade or mutate the session lock.
            assertFalse(QualityLock.settleForHighQuality(trackA))
            assertFalse(QualityLock.recordResolvedFormat(trackA, verifiedLossless = false, codec = "mp3"))
            assertEquals(AudioQuality.HI_RES_LOSSLESS, QualityLock.qualityFor(trackA))
            assertTrue(QualityLock.sessionOf(trackA)!!.verifiedLossless)

            // Leaving the track releases it so the next play gets a brand-new immutable session.
            QualityLock.onPlaying(setOf("other-track"))
            QualityLock.onPlaying(setOf(trackA))
            val secondSession = QualityLock.sessionOf(trackA)
            assertNotNull(secondSession)
            assertNotEquals(firstSession.sessionId, secondSession!!.sessionId)
        } finally {
            AppSettings.audioQualityWifi.value = prevWifi
            AppSettings.audioQualityCellular.value = prevCell
            QualityLock.releaseExcept(emptySet())
        }
    }
}
