package com.music.hellomusic.data.mood

import android.content.Context
import android.util.Log
import com.music.hellomusic.data.OfflinePlaylists
import com.music.hellomusic.data.TopPicks
import com.music.hellomusic.data.YtMusicRepository
import com.music.hellomusic.data.model.Song
import com.music.hellomusic.data.model.TopPickMood
import com.music.hellomusic.data.settings.AppSettings
import com.music.hellomusic.data.spotify.LocalPlaylistStore
import com.music.hellomusic.data.stats.ArtistFacts
import com.music.hellomusic.data.stats.ListeningStats
import com.music.hellomusic.data.stats.TrackEntry
import com.music.hellomusic.playback.smart.AnalysisStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.time.LocalTime

/** What a mood page's songs were chosen by, which is what the page says under its title. */
enum class MoodBasis { HISTORY, LIBRARY, MOOD_ONLY }

data class MoodMix(
    val songs: List<Song>,
    val basis: MoodBasis,
    /** Whether more may still be on its way to the end of [songs]. */
    val loading: Boolean,
)

/** What the account knows and the device's own records don't. */
class MoodLibrary(
    /** Whose library it is; saved playlists are remembered per listener. */
    val listener: String?,
    val likedSongs: List<Song> = emptyList(),
    /** Every liked id, past the songs [likedSongs] holds. */
    val likedIds: Set<String> = emptySet(),
    val librarySongs: List<Song> = emptyList(),
    /** The account's playlists, as `VL…` pages. */
    val playlistIds: List<String> = emptyList(),
)

/**
 * A mood page's songs, from everything this phone knows about its listener.
 *
 * The listener's side — plays, skips, likes, playlists — is read and ranked
 * here on the device and never sent anywhere. All that goes out is the same
 * kind of request the Search page makes: "Telugu relaxing songs", say, and
 * only when the pool on disk hasn't got it.
 */
object MoodMixes {

    private const val TAG = "HelloMusicMood"
    private const val DIRECTORY = "moods"

    private lateinit var directory: File
    private lateinit var pool: MoodPool
    private lateinit var analyses: AnalysisStore

    fun init(context: Context) {
        if (this::directory.isInitialized) return
        val app = context.applicationContext
        TasteStore.init(app)
        analyses = AnalysisStore { app.filesDir }
        pool = MoodPool(File(app.filesDir, DIRECTORY))
        directory = File(app.filesDir, DIRECTORY)
    }

    /**
     * [mood]'s songs, first from what is already on the device and then again
     * as each missing source arrives. Later answers only add to the end of
     * earlier ones, so nothing moves under a finger. Ends with
     * [MoodMix.loading] off; an empty list there means nothing fits. [order]
     * has the last word on the order of the songs picked.
     */
    fun open(
        mood: TopPickMood,
        library: MoodLibrary,
        order: (List<Song>) -> List<Song> = { it },
    ): Flow<MoodMix> = flow {
        val saved = savedSongs(library)
        val taste = taste(library, saved.songs)
        val basis = when {
            taste.hasHistory -> MoodBasis.HISTORY
            !taste.isEmpty -> MoodBasis.LIBRARY
            else -> MoodBasis.MOOD_ONLY
        }
        val opposite = oppositeSongs(mood)
        val sources = LinkedHashMap<String, StoredMoodSource>()
        pool.load(mood).forEach { sources[it.key] = it }

        val batches = plan(taste)
        val wanted = batches.flatten().mapTo(HashSet()) { it.key }
        fun missing(source: MoodSource) = sources[source.key]?.let(pool::isFresh) != true

        var shown = emptyList<Song>()
        fun rank(): List<Song> {
            val lists = sources.values.filter { it.key in wanted }.flatMap { it.lists }
            val listed = MoodPool.candidates(lists, opposite)
            val index = SongIndex(listed.map { it.song to true })
            // The listener's own songs that no playlist here holds still get a
            // hearing: a measured tempo and a genre, or this mood's own page,
            // can speak for them.
            val own = taste.known.map { it.first }.filter { it.artist.isNotBlank() && index[it] == null }
                .map { MoodCandidate(it, inOppositeMood = it.videoId in opposite) }
            val candidates = (listed + own).map { it.copy(sound = soundOf(it.song, taste)) }
            return order(MoodEngine.recommend(mood, candidates, taste).map { it.song })
        }

        val steps = batches.map { batch -> batch.filter(::missing) }.filter { it.isNotEmpty() }
        shown = rank()
        if (shown.isNotEmpty() || steps.isEmpty()) emit(MoodMix(shown, basis, loading = steps.isNotEmpty()))

        val hints = hints(taste)
        steps.forEachIndexed { index, batch ->
            var changed = false
            batch.forEach { source ->
                pool.fetch(mood, source, hints)?.let {
                    sources[source.key] = it
                    changed = true
                }
            }
            if (changed) {
                pool.save(mood, sources.values.toList())
                shown = MoodEngine.append(shown, rank()).take(MoodEngine.MAX_SONGS)
            }
            val last = index == steps.lastIndex
            if (last || shown.isNotEmpty()) emit(MoodMix(shown, basis, loading = !last))
        }
        // Read last, for the next page to use: this one doesn't wait on it.
        refreshSaved(library, saved)
    }.flowOn(Dispatchers.IO)

    /** The first batch is enough for a page; the rest widens it. */
    private fun plan(taste: TasteProfile): List<List<MoodSource>> {
        val languages = taste.preferredLanguages.take(2)
        val artists = taste.topArtistNames.take(2)
        val first = buildList {
            val language = languages.firstOrNull()
            add(MoodSource.Editorial(language))
            if (language != null) add(MoodSource.ByLanguage(language))
        }
        val rest = buildList {
            artists.forEach { add(MoodSource.ByArtist(it)) }
            languages.drop(1).forEach {
                add(MoodSource.Editorial(it))
                add(MoodSource.ByLanguage(it))
            }
            if (languages.isNotEmpty()) add(MoodSource.Editorial(null))
        }
        return listOf(first, rest)
    }

    /** Scene words that lead a mood page's playlists for somebody with no language to go by. */
    private fun hints(taste: TasteProfile): List<String> =
        if (taste.preferredLanguages.isEmpty()) TopPicks.regionHints() else emptyList()

    private suspend fun oppositeSongs(mood: TopPickMood): Set<String> {
        val opposites = mood.feel.rule.opposites
        val out = HashSet<String>()
        TopPickMood.entries.filter { it.feel in opposites }.forEach { other ->
            pool.load(other).forEach { source ->
                source.lists.forEach { list -> list.songs.mapTo(out) { it.id } }
            }
        }
        return out
    }

    /** Only for songs somebody here has played: AutoMix has measured no others. */
    private fun soundOf(song: Song, taste: TasteProfile): MeasuredSound? {
        if (song.videoId !in taste.playedIds) return null
        val analysis = analyses.load(song.videoId)?.takeIf { it.isUsable } ?: return null
        return MeasuredSound(
            bpm = analysis.bpm,
            confidence = analysis.beatConfidence,
            vocals = analysis.vocalProbability.takeIf { it > 0.0 },
        )
    }

    // ── The listener ────────────────────────────────────────────────────────

    /** The listener's taste as the mood pages see it, with the account's [history] beside what this phone recorded. */
    suspend fun profile(library: MoodLibrary, history: List<Song>): TasteProfile =
        taste(library, savedSongs(library).songs + history)

    private suspend fun taste(library: MoodLibrary, playlistSongs: List<Song>): TasteProfile {
        val noticed = TasteStore.snapshot()
        val saves = playlistSongs +
            LocalPlaylistStore.playlists.value.flatMap { it.songs } +
            OfflinePlaylists.playlists.value.flatMap { it.songs } +
            library.librarySongs
        return tasteOf(
            tracks = runCatching { ListeningStats.tracks() }
                .onFailure { Log.w(TAG, "No listening record", it) }.getOrDefault(emptyList()),
            noticed = noticed.songs,
            liked = library.likedSongs,
            likedIds = library.likedIds,
            saves = saves,
            disliked = noticed.disliked,
            languages = AppSettings.musicLanguages.value,
            genresOf = ArtistFacts::genresFor,
            now = System.currentTimeMillis(),
            hour = LocalTime.now().hour,
        )
    }

    /** Every record of a song, whichever id each was kept under, folded into one. */
    internal fun tasteOf(
        tracks: List<TrackEntry>,
        noticed: Map<String, TasteEntry> = emptyMap(),
        liked: List<Song> = emptyList(),
        likedIds: Set<String> = emptySet(),
        saves: List<Song> = emptyList(),
        disliked: Set<String> = emptySet(),
        languages: Set<String> = emptySet(),
        genresOf: (String) -> List<String> = { emptyList() },
        now: Long = System.currentTimeMillis(),
        hour: Int = 12,
    ): TasteProfile {
        class Fold(var song: Song, var signals: SongSignals, var heard: Float, var measured: Int)

        val byTitle = HashMap<String, MutableList<Fold>>()
        val folds = ArrayList<Fold>()
        fun foldOf(song: Song): Fold {
            val same = byTitle.getOrPut(SongIdentity.baseTitle(song.title)) { ArrayList(1) }
            return same.firstOrNull { SongIdentity.same(it.song, song) }
                ?: Fold(song, SongSignals(), 0f, 0).also { same += it; folds += it }
        }

        tracks.sortedByDescending { it.plays }.filter { playableId(it.id) && it.title.isNotBlank() }.forEach { track ->
            val song = Song(
                videoId = track.id, title = track.title, artist = track.artist, thumbnailUrl = track.art,
                artistId = track.artistId, albumId = track.albumId, albumName = track.album,
            )
            val fold = foldOf(song)
            val entry = noticed[track.id]
            fold.heard += entry?.heard ?: 0f
            fold.measured += entry?.starts ?: 0
            val before = fold.signals
            fold.signals = before.copy(
                plays = before.plays + track.plays,
                lastPlayed = maxOf(before.lastPlayed, track.last, entry?.last ?: 0L),
                starts = before.starts + maxOf(entry?.starts ?: 0, track.plays),
                skips = before.skips + (entry?.skips ?: 0),
                quarters = entry?.quarters?.mapIndexed { i, n -> n + before.quarters.getOrElse(i) { 0 } }
                    ?: before.quarters,
                liked = before.liked || track.id in likedIds,
                finishedIn = before.finishedIn + TasteStore.moodsOf(entry?.finishedIn.orEmpty()),
                skippedIn = before.skippedIn + TasteStore.moodsOf(entry?.skippedIn.orEmpty()),
            )
        }
        // Left within seconds, so never long enough to be a listen: only the skip
        // is known, and only by id.
        val counted = tracks.mapTo(HashSet()) { it.id }
        noticed.values.filter { it.id !in counted }.forEach { entry ->
            val fold = foldOf(Song(videoId = entry.id, title = entry.id, artist = "", thumbnailUrl = null))
            fold.signals = SongSignals(
                starts = entry.starts,
                skips = entry.skips,
                liked = entry.id in likedIds,
                finishedIn = TasteStore.moodsOf(entry.finishedIn),
                skippedIn = TasteStore.moodsOf(entry.skippedIn),
            )
        }
        liked.filter { playableId(it.videoId) }.forEach { song ->
            foldOf(song).let { fold ->
                fold.signals = fold.signals.copy(liked = true)
                fold.song = fold.song.filledFrom(song)
            }
        }
        saves.filter { playableId(it.videoId) }.forEach { song ->
            foldOf(song).let { fold ->
                fold.signals = fold.signals.copy(saves = fold.signals.saves + 1)
                fold.song = fold.song.filledFrom(song)
            }
        }
        val known = folds.map { fold ->
            val completion = if (fold.measured > 0) fold.heard / fold.measured else null
            fold.song to fold.signals.copy(completion = completion)
        }
        return TasteProfile(
            known = known,
            dislikedIds = disliked,
            chosenLanguages = languages.mapNotNullTo(LinkedHashSet(), SongLanguage::fromName),
            genresOf = genresOf,
            now = now,
            quarter = TasteProfile.quarterOf(hour),
        )
    }

    /** The row that is played, with what only a fuller copy of it knows: its length and everyone on it. */
    private fun Song.filledFrom(other: Song): Song = copy(
        thumbnailUrl = thumbnailUrl ?: other.thumbnailUrl,
        durationText = durationText ?: other.durationText,
        artists = artists.ifEmpty { other.artists },
        albumId = albumId ?: other.albumId,
        albumName = albumName ?: other.albumName,
    )

    /** A YouTube id: a file's address or another source's id can't be offered again from here. */
    private fun playableId(id: String) = id.length == 11

    // ── Playlists ───────────────────────────────────────────────────────────

    @Serializable
    private data class StoredSaves(
        val listener: String?,
        val at: Long,
        val songs: List<StoredMoodSong>,
    )

    private class Saves(val songs: List<Song>, val fresh: Boolean)

    private val json = Json { ignoreUnknownKeys = true }
    private val savesFile get() = File(directory, "playlists.json")

    private fun savedSongs(library: MoodLibrary): Saves {
        val stored = runCatching {
            savesFile.takeIf { it.exists() }?.readText()?.let { json.decodeFromString(StoredSaves.serializer(), it) }
        }.getOrNull()?.takeIf { it.listener == library.listener } ?: return Saves(emptyList(), fresh = false)
        return Saves(
            stored.songs.map { it.toSong() },
            fresh = System.currentTimeMillis() - stored.at < SAVES_FRESH_MS,
        )
    }

    /** The account's playlists, read once a day and one at a time. */
    private suspend fun refreshSaved(library: MoodLibrary, current: Saves) {
        if (current.fresh || library.playlistIds.isEmpty()) return
        val songs = library.playlistIds.take(MAX_PLAYLISTS).flatMap { id ->
            YtMusicRepository.browseSongs(id).getOrNull()?.songs.orEmpty().distinctBy { it.videoId }
        }
        if (songs.isEmpty()) return
        runCatching {
            directory.mkdirs()
            savesFile.writeText(
                json.encodeToString(
                    StoredSaves.serializer(),
                    StoredSaves(library.listener, System.currentTimeMillis(), songs.map(StoredMoodSong::of)),
                ),
            )
        }.onFailure { Log.w(TAG, "Could not write saved songs", it) }
    }

    private const val MAX_PLAYLISTS = 6
    private const val SAVES_FRESH_MS = 86_400_000L
}
