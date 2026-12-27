package com.music.hellomusic.data.mood

import android.content.Context
import android.util.Log
import com.music.hellomusic.data.LikeState
import com.music.hellomusic.data.intelligence.ListeningModeStore
import com.music.hellomusic.data.model.LikeStatus
import com.music.hellomusic.data.model.Song
import com.music.hellomusic.data.model.TopPickMood
import com.music.hellomusic.data.model.durationMillis
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.time.LocalTime

/** How one listen of a song went. */
enum class ListenOutcome {
    FINISHED,

    /** Left part-way, too far in to call a skip. */
    PARTIAL,
    SKIPPED,
    ;

    companion object {
        /** Under this share of a song heard, leaving it was skipping it. */
        private const val SKIP_SHARE = 0.35f
        private const val FINISH_SHARE = 0.8f
        private const val SKIP_MS_UNKNOWN_LENGTH = 30_000L

        fun of(heardMs: Long, lengthMs: Long, ended: Boolean): ListenOutcome = when {
            // A track that ran to its end but was seeked through was still not
            // skipped: it was let play out.
            ended -> FINISHED
            lengthMs <= 0L -> if (heardMs < SKIP_MS_UNKNOWN_LENGTH) SKIPPED else PARTIAL
            heardMs >= lengthMs * FINISH_SHARE -> FINISHED
            heardMs < lengthMs * SKIP_SHARE -> SKIPPED
            else -> PARTIAL
        }
    }
}

/** What this phone has noticed about one song, on top of the plays [ListeningStats][com.music.hellomusic.data.stats.ListeningStats] counts. */
@Serializable
data class TasteEntry(
    val id: String,
    val starts: Int = 0,
    val skips: Int = 0,
    /** Shares of the song heard, added up over [starts]. */
    val heard: Float = 0f,
    /** Listens by quarter of the day, skips left out. */
    val quarters: List<Int> = listOf(0, 0, 0, 0),
    /** Mood name → listens heard through on that mood's page, and skipped there. */
    val finishedIn: Map<String, Int> = emptyMap(),
    val skippedIn: Map<String, Int> = emptyMap(),
    val last: Long = 0L,
) {
    fun plus(outcome: ListenOutcome, share: Float, quarter: Int, mood: String?, at: Long): TasteEntry = copy(
        starts = starts + 1,
        skips = skips + if (outcome == ListenOutcome.SKIPPED) 1 else 0,
        heard = heard + share.coerceIn(0f, 1f),
        quarters = if (outcome == ListenOutcome.SKIPPED) quarters
        else quarters.mapIndexed { index, count -> if (index == quarter) count + 1 else count },
        finishedIn = if (mood != null && outcome == ListenOutcome.FINISHED) finishedIn.plusOne(mood) else finishedIn,
        skippedIn = if (mood != null && outcome == ListenOutcome.SKIPPED) skippedIn.plusOne(mood) else skippedIn,
        last = at,
    )

    private fun Map<String, Int>.plusOne(key: String) = this + (key to (this[key] ?: 0) + 1)
}

/**
 * Skips, how much of a song gets heard, when, and in which mood: the parts of
 * a listener's taste the play counts can't answer for. One small entry per
 * song, updated as each listen ends, so nothing is ever worked out again from
 * the beginning.
 *
 * It stays in this app's own files on this device, and private listening
 * records nothing.
 */
object TasteStore {

    private const val TAG = "HelloMusicTaste"
    private const val FILE_NAME = "taste.json"
    private const val MAX_SONGS = 2_000
    private const val SAVE_DELAY_MS = 4_000L

    /** Queue source id of a song played from a mood's page. */
    const val MOOD_SOURCE_PREFIX = "mood:"

    @Serializable
    private data class Stored(
        val version: Int = 1,
        val songs: List<TasteEntry> = emptyList(),
        val disliked: Set<String> = emptySet(),
    )

    private val json = Json { ignoreUnknownKeys = true }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val lock = Any()
    private val songs = LinkedHashMap<String, TasteEntry>()
    private var disliked: Set<String> = emptySet()
    private var file: File? = null
    private var loading: Job? = null
    private var saving: Job? = null

    /** Bumped by every listen and dislike, so a page can tell whether its order is still the answer. */
    @Volatile
    var revision = 0
        private set

    fun init(context: Context) {
        if (file != null) return
        val target = File(context.filesDir, FILE_NAME)
        file = target
        loading = scope.launch {
            val stored = runCatching {
                target.takeIf { it.exists() }?.readText()?.let { json.decodeFromString(Stored.serializer(), it) }
            }.onFailure { Log.w(TAG, "Discarding unreadable taste file", it) }.getOrNull() ?: return@launch
            synchronized(lock) {
                // Anything heard while this was loading is newer than the file.
                stored.songs.forEach { songs.putIfAbsent(it.id, it) }
                disliked = disliked + stored.disliked
                revision++
            }
        }
        scope.launch {
            // Ratings are only held for the session, and the library lists likes
            // but not dislikes, so a dislike is kept here once it is seen.
            LikeState.overrides.collect { ratings ->
                if (ratings.isEmpty()) return@collect
                val down = ratings.filterValues { it == LikeStatus.DISLIKE }.keys
                synchronized(lock) {
                    val next = disliked - (ratings.keys - down) + down
                    if (next != disliked) {
                        disliked = next
                        changedLocked()
                    }
                }
            }
        }
    }

    // ── Listening ───────────────────────────────────────────────────────────

    private class Session(val song: Song, var lengthMs: Long, val startedAt: Long) {
        var heardMs = 0L
    }

    private var session: Session? = null

    /** [heardMs] more of [song] came out of the speaker. Fed by [com.music.hellomusic.data.stats.ListeningRecorder]. */
    fun onHeard(song: Song, lengthMs: Long, heardMs: Long) {
        synchronized(lock) {
            val open = session?.takeIf { it.song.videoId == song.videoId }
                ?: Session(song, lengthMs, System.currentTimeMillis()).also { session = it }
            if (lengthMs > 0L) open.lengthMs = lengthMs
            open.heardMs += heardMs
        }
    }

    /**
     * The player moved to [next]. [ended] says the last song played out rather
     * than being left; [audible] that something was playing, without which a
     * queue being put back at launch would count as a run of skips.
     */
    fun onTrackChanged(next: Song?, ended: Boolean, audible: Boolean, skipsCount: Boolean = true) {
        val now = System.currentTimeMillis()
        synchronized(lock) {
            val last = session
            // The same song from another source, its video swapped for its audio,
            // or a stream picked up again after an error: one listen carrying on.
            if (last != null && next != null && !ended && SongIdentity.same(last.song, next)) {
                session = Session(next, last.lengthMs, last.startedAt).also { it.heardMs = last.heardMs }
                return
            }
            session = next?.let { Session(it, it.durationMillis(), now) }
            last ?: return
            // The sampler ticks every few seconds, so a song skipped sooner has
            // nothing heard; the clock stands in for it.
            val heard = maxOf(last.heardMs, if (audible) minOf(now - last.startedAt, SAMPLE_GAP_MS) else 0L)
            if (heard < MIN_HEARD_MS && !ended) return
            if (ListeningModeStore.privateListening.value) return
            val outcome = ListenOutcome.of(heard, last.lengthMs, ended)
            // A guest in a party didn't choose to move on.
            if (outcome == ListenOutcome.SKIPPED && !skipsCount) return
            val share = when {
                outcome == ListenOutcome.FINISHED -> 1f
                last.lengthMs > 0L -> heard.toFloat() / last.lengthMs
                else -> 0.2f
            }
            val id = last.song.videoId
            val mood = last.song.playbackSourceId?.takeIf { it.startsWith(MOOD_SOURCE_PREFIX) }
                ?.removePrefix(MOOD_SOURCE_PREFIX)
            // Taken out and put back, so the map stays in order of last heard.
            val entry = songs.remove(id) ?: TasteEntry(id)
            songs[id] = entry.plus(outcome, share, TasteProfile.quarterOf(LocalTime.now().hour), mood, now)
            while (songs.size > MAX_SONGS) songs.remove(songs.keys.first())
            changedLocked()
        }
    }

    /** The queue ran out, so no track change will close the last song. */
    fun onQueueEnded() = onTrackChanged(next = null, ended = true, audible = true)

    private const val SAMPLE_GAP_MS = 6_000L

    /** Less than this is a queue being flicked past, not a song being turned down. */
    private const val MIN_HEARD_MS = 1_500L

    // ── Reading ─────────────────────────────────────────────────────────────

    class Snapshot(val songs: Map<String, TasteEntry>, val disliked: Set<String>)

    suspend fun snapshot(): Snapshot {
        loading?.join()
        return synchronized(lock) { Snapshot(songs.toMap(), disliked) }
    }

    fun moodsOf(counts: Map<String, Int>): Map<TopPickMood, Int> =
        counts.mapNotNull { (name, count) -> TopPickMood.entries.firstOrNull { it.name == name }?.let { it to count } }
            .toMap()

    // ── Disk ────────────────────────────────────────────────────────────────

    private fun changedLocked() {
        revision++
        if (saving?.isActive == true) return
        saving = scope.launch {
            delay(SAVE_DELAY_MS)
            // Not before the old file is read, or its songs would be written over.
            loading?.join()
            val (target, stored) = synchronized(lock) {
                saving = null
                file to Stored(songs = songs.entries.sortedBy { it.value.last }.map { it.value }, disliked = disliked)
            }
            target ?: return@launch
            runCatching {
                val temporary = File(target.path + ".tmp")
                temporary.writeText(json.encodeToString(Stored.serializer(), stored))
                if (!temporary.renameTo(target)) {
                    target.delete()
                    temporary.renameTo(target)
                }
            }.onFailure { Log.w(TAG, "Could not write taste file", it) }
        }
    }
}
