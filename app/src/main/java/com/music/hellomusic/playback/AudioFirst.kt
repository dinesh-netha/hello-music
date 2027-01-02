package com.music.hellomusic.playback

import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import com.music.hellomusic.data.model.VersionTimeMap

/** One play of a track: the same song twice in a queue is two of these. */
internal data class PlayingEntry(val videoId: String, val queueEntryId: String?)

internal val MediaItem.playingEntry: PlayingEntry get() = PlayingEntry(mediaId, queueEntryId)

/**
 * Whether the playing track shows its video. Every track starts as audio; only
 * the listener turns video on, and only for the track it was turned on for.
 *
 * Held in memory and never written down, so a restart or a restored queue
 * starts as audio too. Main thread.
 */
internal class AudioFirst {

    private var entry: PlayingEntry? = null

    /** The playing track shows its video. */
    var videoOn = false
        private set

    /**
     * [next] is playing now. [reason] is Media3's own for the change: a repeat,
     * or a row replaced under the same track by a quality upgrade, is still the
     * play the choice was made for. Returns whether this is a different play.
     */
    fun onEntry(next: PlayingEntry?, reason: Int): Boolean {
        val previous = entry
        entry = next
        val same = next != null && previous != null && next.videoId == previous.videoId && when (reason) {
            Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT -> true
            Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED ->
                next.queueEntryId == previous.queueEntryId || next.queueEntryId == null || previous.queueEntryId == null
            else -> next.queueEntryId != null && next.queueEntryId == previous.queueEntryId
        }
        if (!same) videoOn = false
        return !same
    }

    /** The listener's own choice, for the playing track alone. */
    fun choose(video: Boolean) {
        videoOn = video && entry != null
    }
}

/** Where the picture belongs for a moment of the audio, and whether it waits there. */
internal data class PictureTarget(val positionMs: Long, val hold: Boolean)

/**
 * The moment of the video that goes with [audioMs] of the song.
 *
 * [map] is YouTube's own pairing of the two and wins. Without one, [measuredMs]
 * is how much later the song starts in the video, measured by ear; without
 * either the two are taken to start together. [nudgeMs] is the listener's own
 * correction, on top. The picture holds still where the video has no matching
 * moment: before the song starts in it, between shared stretches, and past its end.
 */
internal fun pictureTarget(
    audioMs: Long,
    map: VersionTimeMap?,
    measuredMs: Long?,
    nudgeMs: Long,
    videoDurationMs: Long,
): PictureTarget {
    val matched = map == null || map.segments.any { audioMs >= it.fromStartMs && audioMs - it.fromStartMs < it.durationMs }
    val position = (map?.map(audioMs) ?: (audioMs + (measuredMs ?: 0L))) + nudgeMs
    val ended = videoDurationMs > 0L && position >= videoDurationMs - END_MARGIN_MS
    val end = if (videoDurationMs > 0L) (videoDurationMs - END_MARGIN_MS).coerceAtLeast(0L) else Long.MAX_VALUE
    return PictureTarget(position.coerceIn(0L, end), hold = !matched || position < 0L || ended)
}

private const val END_MARGIN_MS = 150L

/**
 * A video player that exists only while a video is wanted: made on first use,
 * and let go whole — decoder, buffers and threads — when it isn't.
 */
internal class VideoDeck<P : Any>(private val release: (P) -> Unit) {
    var player: P? = null
        private set

    fun obtain(create: () -> P): P = player ?: create().also { player = it }

    fun letGo() {
        val held = player ?: return
        player = null
        release(held)
    }
}
