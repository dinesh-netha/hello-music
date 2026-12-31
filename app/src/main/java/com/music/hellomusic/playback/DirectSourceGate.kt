package com.music.hellomusic.playback

import com.music.hellomusic.data.TrackLog
import com.music.hellomusic.data.YtMusicRepository
import com.music.hellomusic.data.listentogether.ListenTogether
import com.music.hellomusic.data.settings.AppSettings
import com.music.hellomusic.data.settings.AudioQuality
import com.music.hellomusic.data.sources.SourceResolver
import com.music.hellomusic.data.sources.SourceStream
import com.music.hellomusic.data.sources.TrackMatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.ConcurrentHashMap

/**
 * The search for a song's best copy, and Direct Source Stream's hold on when
 * it may run.
 *
 * [lookup] is how every YouTube-queued track is chosen, whatever the setting:
 * the sources above YouTube are asked, the caller waits for the answer, and
 * the song plays to its end on it.
 *
 * Direct Source Stream adds that nothing is fetched early:
 *
 *  1. A track that is neither playing nor next within [WINDOW_MS] of its
 *     transition is held at the resolver — see [awaitOpen]. That covers
 *     ExoPlayer's own gapless preparation of the next item as well as
 *     read-ahead, because both open through the same resolver. A skip
 *     interrupts the loader thread, which cancels the wait.
 *  2. **The window opens on playback alone.** [PlaybackService] opens it from
 *     a tick, only while playing and only once the playhead has run on its own
 *     past the last seek. Skipping or scrubbing never triggers a fetch for the
 *     track after.
 *
 * Automix analysis is outside all of this: its `automix_opus` reads resolve
 * to YouTube before this gate is consulted, so it keeps measuring the Opus
 * copy it always has.
 */
object DirectSourceGate {

    private const val TAG = "HelloMusic"

    /** How far ahead of a transition the next track may be resolved and read ahead. */
    const val WINDOW_MS = 25_000L

    /**
     * How long a song waits for its best copy to be found before it starts.
     *
     * Shorter than [WINDOW_MS] on purpose: a lookup started when the window
     * opens is answered or given up on with ten seconds still to go, which is
     * time for the fallback to resolve and buffer before the blend. At the
     * limit the best copy found so far is taken.
     */
    const val LOOKUP_TIMEOUT_MS = 15_000L

    /**
     * Whether Direct Source Stream is on *and* has an addon to stream from.
     *
     * Never during a Listen Together party: a party seeks every member to the
     * host's position and expects the track to be there, and a fetch held
     * until the window opens would leave this phone behind the others.
     */
    fun isActive(): Boolean =
        AppSettings.directSourceStream.value && !ListenTogether.state.value.inParty &&
            SourceResolver.directAddons().isNotEmpty()

    private data class Open(val playing: Set<String>, val next: String?)

    private val open = MutableStateFlow(Open(emptySet(), null))

    /**
     * What is audible right now: the session's track and, mid-crossfade, the
     * other player's. Main thread. A change closes the window on whatever was
     * next, so a skip never inherits the previous track's read-ahead.
     *
     * @return whether anything changed.
     */
    fun onPlaying(mediaIds: Set<String>): Boolean {
        val now = open.value
        if (now.playing == mediaIds) return false
        open.value = Open(mediaIds, now.next?.takeIf { it in mediaIds })
        return true
    }

    /** Opens the window on [mediaId]. Returns false when it was already open. */
    fun openNext(mediaId: String): Boolean {
        val now = open.value
        if (now.next == mediaId || mediaId in now.playing) return false
        open.value = now.copy(next = mediaId)
        return true
    }

    /** Shuts the window, so the next track is opened, and read ahead, again. */
    fun closeNext() {
        open.value = open.value.copy(next = null)
    }

    private fun Open.admits(mediaId: String) = mediaId in playing || mediaId == next

    /**
     * Blocks a resolve for [mediaId] until it is playing or next inside the
     * window. Returns at once when the gate is off, the track is already
     * admitted, or the calling thread is inside [ungated].
     *
     * Runs on a loader thread under `runBlocking`. A released media period
     * interrupts that thread, which cancels the wait, so a skipped track never
     * leaves a loader parked here.
     */
    suspend fun awaitOpen(mediaId: String) {
        if (bypass.get() == true || !isActive() || open.value.admits(mediaId)) return
        TrackLog.d(TAG, "holding $mediaId until it is within ${WINDOW_MS / 1000}s of playing", about = mediaId)
        combine(open, AppSettings.directSourceStream, ListenTogether.state) { state, on, party ->
            !on || party.inParty || state.admits(mediaId)
        }
            .first { it }
        TrackLog.d(TAG, "released $mediaId", about = mediaId)
    }

    /** How much of the next track has to be on disk before it counts as ready to blend into. */
    private const val READY_BYTES = 512L * 1024

    /** How often [isStreamReady] may look at the cache for a track that isn't ready yet. */
    private const val READY_RECHECK_MS = 1_000L

    /** The last track asked about, whether it was ready, and when the cache was last asked. */
    private var readyCheck: Triple<String, Boolean, Long>? = null

    /**
     * Whether [item]'s audio is on disk far enough to start playing it, for
     * the Automix marker on the seek bar. Main thread.
     *
     * A file on the device is always ready. A streamed track needs its opening
     * [READY_BYTES] cached — written by [AudioCache.prefetchDirect] or by the
     * player's own preparation, or left over from an earlier play.
     *
     * Asked every crossfade tick, so the cache is read at most once a
     * [READY_RECHECK_MS] per track, and a yes is kept: bytes on disk do not
     * stop being there mid-song.
     */
    fun isStreamReady(item: androidx.media3.common.MediaItem): Boolean {
        val uri = item.localConfiguration?.uri ?: return true
        if (uri.scheme != "hellomusic") return true
        val now = android.os.SystemClock.elapsedRealtime()
        readyCheck?.let { (id, ready, at) ->
            if (id == item.mediaId && (ready || now - at < READY_RECHECK_MS)) return ready
        }
        // Or the whole file, for a track shorter than the threshold.
        val ready = AudioCache.cachedPrefixBytes(uri) >= READY_BYTES || AudioCache.isFullyCached(uri)
        readyCheck = Triple(item.mediaId, ready, now)
        return ready
    }

    private val bypass = ThreadLocal<Boolean>()

    /**
     * Runs [block] with the gate open, for a resolve made on behalf of
     * something other than this device's player. A Cast receiver is handed
     * URLs for items the phone is not playing.
     */
    fun <T> ungated(block: () -> T): T {
        val was = bypass.get()
        bypass.set(true)
        try {
            return block()
        } finally {
            bypass.set(was)
        }
    }

    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())

    private class Lookup(val work: Deferred<SourceStream?>, val startedAtMs: Long)

    private val lookups = ConcurrentHashMap<String, Lookup>()

    /**
     * The best copy of [videoId] any source above YouTube has, with Direct
     * Source Stream on or off — see [SourceResolver.bestForStart]. Shared
     * between whoever asks for it at once: read-ahead and the player's own
     * resolve arrive together, and should cost one search, not two.
     *
     * The wait is bounded by [LOOKUP_TIMEOUT_MS] from when the lookup started,
     * however late the caller joined it. Null means nothing above YouTube has
     * the song, and the caller plays YouTube's best audio.
     */
    suspend fun lookup(videoId: String, target: TrackMatcher.Target): SourceStream? {
        val quality = QualityLock.hold(videoId)
        // The quality is part of the key: a search begun under the old setting
        // must not answer for the new one.
        val key = "$videoId@${quality.name}"
        // Whoever asked a moment ago waited for this already. Settling the
        // cache and opening the stream both ask, and one song should not be
        // searched for twice over.
        emptyAt[key]?.let { at ->
            if (android.os.SystemClock.elapsedRealtime() - at < EMPTY_ANSWER_MS) return null
            emptyAt.remove(key, at)
        }
        val fresh = Lookup(
            work = scope.async(TrackLog.about(videoId), start = CoroutineStart.LAZY) { search(videoId, target, quality) },
            startedAtMs = android.os.SystemClock.elapsedRealtime(),
        )
        val running = lookups.putIfAbsent(key, fresh)
        if (running != null) {
            fresh.work.cancel()
        } else {
            fresh.work.invokeOnCompletion { lookups.remove(key, fresh) }
            fresh.work.start()
        }
        val lookup = running ?: fresh
        val waited = android.os.SystemClock.elapsedRealtime() - lookup.startedAtMs
        val found = withTimeoutOrNull(LOOKUP_TIMEOUT_MS + ANSWER_MARGIN_MS - waited) { lookup.work.await() }
        if (found == null && !AudioCache.isOffline()) {
            if (emptyAt.size > LENGTHS_KEPT) emptyAt.clear()
            emptyAt[key] = android.os.SystemClock.elapsedRealtime()
        }
        return found
    }

    /** When a search last ended with nothing, by the same key as [lookups]. */
    private val emptyAt = ConcurrentHashMap<String, Long>()

    /** How long nothing found is taken as the answer. A later play asks again. */
    private const val EMPTY_ANSWER_MS = 60_000L

    /**
     * One search, and a second when the first came back with nothing quickly: a
     * dropped request and a catalogue without the song look the same from here.
     */
    private suspend fun search(videoId: String, target: TrackMatcher.Target, quality: AudioQuality): SourceStream? {
        if (!SourceResolver.canSubstituteForYouTube(quality) || target.title.isBlank() || target.isVideo) return null
        val started = android.os.SystemClock.elapsedRealtime()
        suspend fun ask(budgetMs: Long) = SourceResolver.bestForStart(
            target = target,
            quality = quality,
            timeoutMs = budgetMs,
            lengthOf = { youTubeLength(videoId) },
        )
        ask(LOOKUP_TIMEOUT_MS)?.let { return it }
        val left = LOOKUP_TIMEOUT_MS - (android.os.SystemClock.elapsedRealtime() - started) - RETRY_DELAY_MS
        if (left < RETRY_MIN_MS) return null
        delay(RETRY_DELAY_MS)
        return ask(minOf(left, RETRY_MAX_MS))
    }

    /** Lets a search that ended on its own limit hand its answer over. */
    private const val ANSWER_MARGIN_MS = 500L
    private const val RETRY_DELAY_MS = 400L
    private const val RETRY_MIN_MS = 2_000L
    private const val RETRY_MAX_MS = 5_000L

    /**
     * YouTube's runtimes for tracks queued without one, looked up for the
     * addon match and kept so playback's decoded-length check measures against
     * the same figure. Bounded: a long session queues a lot of tracks.
     */
    private val lengths = object : LinkedHashMap<String, Int>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Int>?) = size > LENGTHS_KEPT
    }

    /** YouTube's runtime for [videoId], when [youTubeLength] has looked it up. */
    fun knownLength(videoId: String): Int? = synchronized(lengths) { lengths[videoId] }

    /**
     * YouTube's runtime for [videoId], from its watch-queue entry: metadata
     * only, one `next` call, no audio. Asked only for a track whose queue row
     * carried no duration — nearly every row in the app shows one, and that
     * figure rides in the playback URI already — and only alongside the addon
     * search, so it costs no time of its own. See [SourceResolver.bestForStart].
     */
    private suspend fun youTubeLength(videoId: String): Int? {
        knownLength(videoId)?.let { return it }
        val seconds = withTimeoutOrNull(LENGTH_TIMEOUT_MS) {
            YtMusicRepository.trackLinks(videoId).getOrNull()
                ?.durationText
                ?.let(TrackMatcher::secondsOf)
        }
        if (seconds == null) {
            TrackLog.d(TAG, "no YouTube runtime for $videoId; matching addons on title and artist", about = videoId)
            return null
        }
        synchronized(lengths) { lengths[videoId] = seconds }
        TrackLog.d(TAG, "YouTube runtime for $videoId is ${seconds}s; matching addons against it", about = videoId)
        return seconds
    }

    private const val LENGTHS_KEPT = 256

    /** Well inside an addon search's time, which is what it runs beside. */
    private const val LENGTH_TIMEOUT_MS = 5_000L
}
