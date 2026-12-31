package com.music.hellomusic.playback.audio

import com.music.hellomusic.data.NerdStats
import com.music.hellomusic.data.sources.StreamFormat
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Verifies real audio containers and formats directly from header bytes so
 * Hello Music never labels a lossy or upsampled/fake stream as Lossless or
 * Hi-Res Lossless.
 */
object LosslessFormatVerifier {

    /** Strict quality priority order for source selection before playback starts. */
    enum class Tier(val rank: Int) {
        LOW_QUALITY(0),
        HIGH_QUALITY(1),
        LOSSLESS(2),
        HI_RES_LOSSLESS(3),
    }

    data class InspectedFormat(
        val codec: String,
        val isLossless: Boolean,
        val bitDepth: Int? = null,
        val sampleRateHz: Int? = null,
        val channels: Int? = null,
        val totalSamples: Long? = null,
    ) {
        val tier: Tier
            get() = when {
                !isLossless -> Tier.HIGH_QUALITY
                (sampleRateHz ?: 0) > 48_000 || (bitDepth ?: 0) > 24 -> Tier.HI_RES_LOSSLESS
                else -> Tier.LOSSLESS
            }

        val durationMs: Long?
            get() {
                val sr = sampleRateHz ?: return null
                val samples = totalSamples ?: return null
                if (sr <= 0 || samples <= 0L) return null
                return (samples * 1_000L) / sr
            }
    }

    /**
     * Inspects the opening bytes of an audio stream or file. Returns null when
     * the container cannot be identified from [head].
     */
    fun inspect(head: ByteArray): InspectedFormat? {
        if (head.size < 4) return null
        parseFlac(head)?.let { return it }
        parseWav(head)?.let { return it }
        parseAiff(head)?.let { return it }
        parseMp4(head)?.let { return it }
        parseLossySignature(head)?.let { return it }
        return null
    }

    /**
     * Classifies a [StreamFormat] into the strict playback priority tier.
     * Unknown compressed streams without a low bitrate remain [Tier.HIGH_QUALITY].
     */
    fun tierOf(format: StreamFormat): Tier = when {
        format.isLossless == true -> {
            if ((format.sampleRateHz ?: 0) > 48_000 || (format.bitDepth ?: 0) > 24) {
                Tier.HI_RES_LOSSLESS
            } else {
                Tier.LOSSLESS
            }
        }
        format.kbps != null && format.kbps in 1..NerdStats.LOW_QUALITY_MAX_KBPS -> Tier.LOW_QUALITY
        else -> Tier.HIGH_QUALITY
    }

    /**
     * Compares two formats under the strict priority ladder:
     * 1. Hi-Res Lossless (24/192 > 24/176.4 > 24/96 > 24/88.2)
     * 2. Lossless (24/48 > 24/44.1 > 16/48 > 16/44.1)
     * 3. High Quality (highest bitrate AAC / Opus)
     * 4. Low Quality
     *
     * Returns positive when [a] strictly outranks [b], negative when [b] wins,
     * and 0 on a tie.
     */
    fun comparePriority(a: StreamFormat, b: StreamFormat): Int {
        val tierCmp = tierOf(a).rank.compareTo(tierOf(b).rank)
        if (tierCmp != 0) return tierCmp
        if (a.isLossless == true && b.isLossless == true) {
            val depthCmp = (a.bitDepth ?: 0).compareTo(b.bitDepth ?: 0)
            if (depthCmp != 0) return depthCmp
            val rateCmp = (a.sampleRateHz ?: 0).compareTo(b.sampleRateHz ?: 0)
            if (rateCmp != 0) return rateCmp
            return 0
        }
        return (a.kbps ?: 0).compareTo(b.kbps ?: 0)
    }

    private fun parseFlac(head: ByteArray): InspectedFormat? {
        if (head.size < 42) return null
        if (head[0] != 'f'.code.toByte() || head[1] != 'L'.code.toByte() ||
            head[2] != 'a'.code.toByte() || head[3] != 'C'.code.toByte()
        ) return null
        val buf = ByteBuffer.wrap(head).order(ByteOrder.BIG_ENDIAN)
        val blockHeader = buf.getInt(4)
        val blockType = (blockHeader ushr 24) and 0x7F
        val blockLen = blockHeader and 0x00FF_FFFF
        if (blockType != 0 || blockLen < 34) return null

        val packed = buf.getLong(18)
        val sampleRateHz = ((packed ushr 44) and 0xFFFFFL).toInt()
        val channels = (((packed ushr 41) and 0x7L).toInt()) + 1
        val bitDepth = (((packed ushr 36) and 0x1FL).toInt()) + 1
        val totalSamples = packed and 0x000F_FFFF_FFFFL
        if (sampleRateHz !in 8_000..768_000 || channels !in 1..8 || bitDepth !in 4..32) return null

        return InspectedFormat(
            codec = "flac",
            isLossless = true,
            bitDepth = bitDepth,
            sampleRateHz = sampleRateHz,
            channels = channels,
            totalSamples = totalSamples.takeIf { it > 0L },
        )
    }

    private fun parseWav(head: ByteArray): InspectedFormat? {
        if (head.size < 36) return null
        if (!matchesAscii(head, 0, "RIFF") || !matchesAscii(head, 8, "WAVE")) return null
        val buf = ByteBuffer.wrap(head).order(ByteOrder.LITTLE_ENDIAN)
        var offset = 12
        while (offset + 8 <= head.size) {
            val chunkSize = buf.getInt(offset + 4)
            if (matchesAscii(head, offset, "fmt ")) {
                if (offset + 24 > head.size || chunkSize < 16) return null
                val audioFormat = buf.getShort(offset + 8).toInt() and 0xFFFF
                val channels = buf.getShort(offset + 10).toInt() and 0xFFFF
                val sampleRateHz = buf.getInt(offset + 12)
                val bitDepth = buf.getShort(offset + 22).toInt() and 0xFFFF
                val isPcm = audioFormat == 1 || audioFormat == 3 || audioFormat == 0xFFFE
                if (!isPcm || sampleRateHz !in 8_000..768_000 || channels !in 1..8 || bitDepth !in 8..64) {
                    return null
                }
                return InspectedFormat(
                    codec = "wav",
                    isLossless = true,
                    bitDepth = bitDepth,
                    sampleRateHz = sampleRateHz,
                    channels = channels,
                )
            }
            if (chunkSize < 0) break
            val step = 8 + chunkSize + (chunkSize and 1)
            if (step <= 8 || offset + step <= offset) break
            offset += step
        }
        return null
    }

    private fun parseAiff(head: ByteArray): InspectedFormat? {
        if (head.size < 30) return null
        if (!matchesAscii(head, 0, "FORM")) return null
        val isAiff = matchesAscii(head, 8, "AIFF")
        val isAifc = matchesAscii(head, 8, "AIFC")
        if (!isAiff && !isAifc) return null
        val buf = ByteBuffer.wrap(head).order(ByteOrder.BIG_ENDIAN)
        var offset = 12
        while (offset + 8 <= head.size) {
            val chunkSize = buf.getInt(offset + 4)
            if (matchesAscii(head, offset, "COMM")) {
                if (offset + 26 > head.size || chunkSize < 18) return null
                val channels = buf.getShort(offset + 8).toInt() and 0xFFFF
                val numFrames = buf.getInt(offset + 10).toLong() and 0xFFFF_FFFFL
                val bitDepth = buf.getShort(offset + 14).toInt() and 0xFFFF
                val sampleRateHz = decodeIeee80(head, offset + 16)
                if (sampleRateHz !in 8_000..768_000 || channels !in 1..8 || bitDepth !in 8..64) return null
                return InspectedFormat(
                    codec = "aiff",
                    isLossless = true,
                    bitDepth = bitDepth,
                    sampleRateHz = sampleRateHz,
                    channels = channels,
                    totalSamples = numFrames.takeIf { it > 0L },
                )
            }
            if (chunkSize < 0) break
            val step = 8 + chunkSize + (chunkSize and 1)
            if (step <= 8 || offset + step <= offset) break
            offset += step
        }
        return null
    }

    private fun parseMp4(head: ByteArray): InspectedFormat? {
        if (head.size < 12 || !matchesAscii(head, 4, "ftyp")) return null
        val hasAlac = containsAscii(head, "alac")
        val hasMp4a = containsAscii(head, "mp4a")
        return when {
            hasAlac -> InspectedFormat(codec = "alac", isLossless = true)
            hasMp4a -> InspectedFormat(codec = "aac", isLossless = false)
            else -> null
        }
    }

    private fun parseLossySignature(head: ByteArray): InspectedFormat? {
        if (matchesAscii(head, 0, "OggS")) {
            return if (containsAscii(head, "OpusHead")) {
                InspectedFormat(codec = "opus", isLossless = false)
            } else {
                InspectedFormat(codec = "vorbis", isLossless = false)
            }
        }
        if (matchesAscii(head, 0, "ID3")) {
            return InspectedFormat(codec = "mp3", isLossless = false)
        }
        val b0 = head[0].toInt() and 0xFF
        val b1 = head[1].toInt() and 0xFF
        if (b0 == 0xFF && (b1 and 0xF6) == 0xF0) {
            return InspectedFormat(codec = "aac", isLossless = false)
        }
        if (b0 == 0xFF && (b1 and 0xE0) == 0xE0) {
            return InspectedFormat(codec = "mp3", isLossless = false)
        }
        return null
    }

    private fun decodeIeee80(bytes: ByteArray, offset: Int): Int {
        val exponent = ((bytes[offset].toInt() and 0x7F) shl 8) or (bytes[offset + 1].toInt() and 0xFF)
        var mantissa = 0L
        for (i in 0 until 8) {
            mantissa = (mantissa shl 8) or (bytes[offset + 2 + i].toLong() and 0xFF)
        }
        if (exponent == 0 && mantissa == 0L) return 0
        val shift = exponent - 16383 - 63
        val value = if (shift >= 0) {
            if (shift > 30) return 0
            mantissa shl shift
        } else {
            val rshift = -shift
            if (rshift > 63) return 0
            mantissa ushr rshift
        }
        return value.toInt()
    }

    private fun matchesAscii(bytes: ByteArray, offset: Int, token: String): Boolean {
        if (offset < 0 || offset + token.length > bytes.size) return false
        for (i in token.indices) {
            if (bytes[offset + i] != token[i].code.toByte()) return false
        }
        return true
    }

    private fun containsAscii(bytes: ByteArray, token: String): Boolean {
        val limit = bytes.size - token.length
        for (i in 0..limit) {
            if (matchesAscii(bytes, i, token)) return true
        }
        return false
    }
}
