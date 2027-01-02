package com.music.hellomusic.playback

import android.net.Uri
import com.music.hellomusic.data.NerdStats
import com.music.hellomusic.data.TrackLog
import com.music.hellomusic.data.innertube.StreamResolver
import com.music.hellomusic.data.settings.AudioQuality
import kotlinx.coroutines.delay
import java.io.IOException

/**
 * YouTube's best audio for a song no better source has, and never its low
 * renditions unless the listener picked High Efficiency.
 */
internal object HighQualityYouTube {

    /** Only a low rendition of the song could be found, so it was not started. */
    class LowQualityOnlyException(videoId: String) :
        IOException("Only a low quality stream was found for $videoId")

    suspend fun resolve(videoId: String, quality: AudioQuality): String {
        val url = StreamResolver.resolve(videoId)
        if (quality == AudioQuality.LOW || !isLow(url, NerdStats.pickedBitrateKbps(videoId))) return url
        TrackLog.w(TAG, "YouTube offered only a low rendition of $videoId; asking again", about = videoId)
        // Usually one client's answer rather than all the song has.
        StreamResolver.forget(videoId)
        delay(RETRY_DELAY_MS)
        val again = StreamResolver.resolve(videoId)
        if (!isLow(again, NerdStats.pickedBitrateKbps(videoId))) return again
        StreamResolver.forget(videoId)
        throw LowQualityOnlyException(videoId)
    }

    private fun isLow(url: String, kbps: Int?): Boolean =
        isLow(runCatching { Uri.parse(url).getQueryParameter("itag") }.getOrNull()?.toIntOrNull(), kbps)

    /**
     * The format id decides where there is one. Bitrate cannot: a quiet
     * recording in YouTube's best Opus can average less than a busy one in its
     * second best.
     */
    internal fun isLow(itag: Int?, kbps: Int?): Boolean =
        if (itag != null) itag in LOW_ITAGS else kbps != null && kbps in 1..NerdStats.LOW_QUALITY_MAX_KBPS

    /** HE-AAC 48 kbps, Opus 50 and 70 kbps, and the two ultra-low formats. */
    private val LOW_ITAGS = setOf(139, 249, 250, 599, 600)

    private const val RETRY_DELAY_MS = 500L
    private const val TAG = "HelloMusic"
}
