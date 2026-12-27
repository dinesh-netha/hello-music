package com.music.hellomusic.playback

import com.music.hellomusic.data.model.Song
import com.music.hellomusic.data.settings.AudioQuality
import com.music.hellomusic.data.settings.LOSSLESS_MAX_RATE_HZ
import com.music.hellomusic.data.sources.TrackMatcher
import java.io.DataInputStream
import java.io.EOFException
import java.io.InputStream
import java.text.Normalizer
import java.util.Locale
import kotlin.math.abs

/** Native FLAC STREAMINFO. A filename or a high bitrate is not evidence of lossless encoding. */
internal data class FlacInfo(val rateHz: Int, val durationMs: Long) {
    companion object {
        fun read(input: InputStream): FlacInfo? {
            val header = ByteArray(42)
            try {
                DataInputStream(input).readFully(header)
            } catch (_: EOFException) {
                return null
            }
            val data = java.nio.ByteBuffer.wrap(header)
            if (data.int != 0x664C6143 || (data.int and Int.MAX_VALUE) != 34) return null
            // Skip block and frame sizes. The next eight bytes pack sample rate,
            // channels, bit depth and the 36-bit total sample count.
            val packed = data.getLong(18)
            val rate = (packed ushr 44).toInt()
            val samples = packed and 0xFFFFFFFFFL
            if (rate !in 8_000..384_000 || samples == 0L) return null
            return FlacInfo(rate, samples * 1_000 / rate)
        }
    }
}

/** Read-only snapshot. Queue creation does no file or database I/O. */
internal class LocalFlacIndex(files: List<Entry>) {
    data class Entry(val song: Song, val info: FlacInfo)

    private val byTitle = files.groupBy { key(it.song.title) }

    fun match(track: Song, quality: AudioQuality): String? {
        if (!quality.wantsLossless || track.localUri != null || track.isVideo || track.isVideoOrigin ||
            !youtubeId.matches(track.videoId) || track.title.isBlank() || !knownArtist(track.artist)
        ) return null
        val candidates = byTitle[key(track.title)] ?: return null
        val target = TrackMatcher.targetOf(track)
        val duration = target.durationSec?.takeIf { it > 0 } ?: return null
        // Reject ambiguous editions. Even a perfect title match can be a live
        // take, a cover, or a different master with a different timeline.
        return candidates.singleOrNull { (file, info) ->
            (quality == AudioQuality.HI_RES_LOSSLESS || info.rateHz <= LOSSLESS_MAX_RATE_HZ) &&
                abs(info.durationMs - duration * 1_000L) <= 2_000L &&
                knownArtist(file.artist) && TrackMatcher.sharesArtist(track.artist, file.artist) &&
                (track.albumName.isNullOrBlank() || file.albumName.isNullOrBlank() ||
                    key(track.albumName.orEmpty()) == key(file.albumName.orEmpty())) &&
                TrackMatcher.score(file, target) != null
        }?.song?.localUri
    }

    private companion object {
        val youtubeId = Regex("[A-Za-z0-9_-]{11}")
        val whitespace = Regex("\\s+")
        fun key(value: String) =
            Normalizer.normalize(value, Normalizer.Form.NFKC).trim().lowercase(Locale.ROOT).replace(whitespace, " ")

        fun knownArtist(artist: String) = artist.isNotBlank() &&
            !artist.equals("Unknown Artist", ignoreCase = true) && !artist.equals("<unknown>", ignoreCase = true)
    }
}
