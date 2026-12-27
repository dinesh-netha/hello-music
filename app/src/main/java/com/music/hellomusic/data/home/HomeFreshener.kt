package com.music.hellomusic.data.home

import android.content.Context
import android.util.Log
import com.music.hellomusic.data.SuggestionFilter
import com.music.hellomusic.data.YtMusicRepository
import com.music.hellomusic.data.model.BrowseType
import com.music.hellomusic.data.model.SearchFilter
import com.music.hellomusic.data.model.SearchResult
import com.music.hellomusic.data.model.ShelfItem
import com.music.hellomusic.data.model.Song
import com.music.hellomusic.data.mood.MoodLibrary
import com.music.hellomusic.data.mood.MoodMixes
import com.music.hellomusic.data.mood.SongIdentity
import com.music.hellomusic.data.mood.StoredMoodSong
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File

/**
 * What Home needs to be new each time the app is opened: which items the last
 * few openings showed, and songs found from the listening history to put in.
 *
 * The finds are kept on disk, so a cold start has them at once and looks for
 * the next opening's afterwards, instead of holding Home up.
 */
object HomeFreshener {

    private const val TAG = "HelloMusicHome"
    private const val FILE_NAME = "home_fresh.json"

    @Serializable
    private data class StoredCard(val id: String, val title: String, val subtitle: String, val art: String? = null)

    @Serializable
    private data class Stored(
        val listener: String? = null,
        val opening: Int = 0,
        val shown: Map<String, Int> = emptyMap(),
        val songs: List<StoredMoodSong> = emptyList(),
        val covers: List<StoredMoodSong> = emptyList(),
        val playlists: List<StoredCard> = emptyList(),
    )

    private val json = Json { ignoreUnknownKeys = true }
    private val lock = Mutex()

    /** Starts a new opening for [library]'s listener. Null only when something here failed: Home then shows as it came. */
    suspend fun open(context: Context, library: MoodLibrary): HomeArranger? = withContext(Dispatchers.IO) {
        try {
            val history = withTimeoutOrNull(HISTORY_WAIT_MS) { YtMusicRepository.recentHistory().getOrNull() }.orEmpty()
            val taste = MoodMixes.profile(library, history)
            lock.withLock {
                val file = File(context.filesDir, FILE_NAME)
                val stored = read(file)?.takeIf { it.listener == library.listener } ?: Stored(library.listener)
                val next = stored.copy(opening = stored.opening + 1)
                write(file, next)
                HomeArranger(
                    opening = next.opening,
                    taste = taste,
                    history = history,
                    shown = next.shown,
                    finds = HomeFinds(
                        songs = next.songs.map { it.toSong() },
                        covers = next.covers.map { it.toSong() },
                        playlists = next.playlists.map { ShelfItem(it.title, it.subtitle, it.art, null, it.id) },
                    ),
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Home stays in YouTube's order: ${e.message}")
            null
        }
    }

    /** Remembers what [arranger] has put on screen, and its finds. */
    suspend fun save(context: Context, listener: String?, arranger: HomeArranger) = withContext(Dispatchers.IO) {
        lock.withLock {
            val file = File(context.filesDir, FILE_NAME)
            val stored = read(file)
            // A later opening, or another listener's, has the file now.
            if (stored != null && (stored.listener != listener || stored.opening != arranger.opening)) return@withLock
            val finds = arranger.finds
            write(
                file,
                Stored(
                    listener = listener,
                    opening = arranger.opening,
                    shown = arranger.shownSoFar(),
                    songs = finds.songs.map(StoredMoodSong::of),
                    covers = finds.covers.map(StoredMoodSong::of),
                    playlists = finds.playlists.mapNotNull { card ->
                        card.browseId?.let { StoredCard(it, card.title, card.subtitle, card.thumbnailUrl) }
                    },
                ),
            )
        }
    }

    /**
     * Finds more for [arranger]'s listener: the radios of a few songs they
     * play, and one search each for covers and for playlists. The searches go
     * one after the other, because YouTube Music turns away quick ones.
     * Whatever isn't answered leaves the earlier finds in place.
     */
    suspend fun find(arranger: HomeArranger) {
        try {
            look(arranger)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Home does without; it is never worth the app.
            Log.w(TAG, "Nothing new found: ${e.message}")
        }
    }

    private suspend fun look(arranger: HomeArranger) = withContext(Dispatchers.IO) {
        coroutineScope {
            val old = arranger.finds
            val taste = arranger.taste
            val songs = async { discoveries(arranger) }
            val artists = taste.topArtistNames.take(ARTISTS).shuffled()
            val covers = artists.firstOrNull()?.let { artist ->
                val word = listOf("cover", "remix").random()
                search("$artist $word", SearchFilter.SONGS)
                    .filterIsInstance<SearchResult.Track>().map { it.song }
                    .filter { song -> COVER.containsMatchIn(song.title) }
                    .let(SuggestionFilter::filterSongs)
            }.orEmpty()
            val around = artists.getOrNull(1) ?: artists.firstOrNull()
                ?: taste.preferredLanguages.firstOrNull()?.displayName
            val playlists = if (around == null) emptyList() else {
                delay(SEARCH_GAP_MS)
                search("$around songs", SearchFilter.PLAYLISTS)
                    .filterIsInstance<SearchResult.Browse>().map { it.item }
                    // YouTube Music's own playlists are not the community's.
                    .filter { it.type == BrowseType.PLAYLIST && !it.subtitle.contains("YouTube Music", ignoreCase = true) }
                    .map { ShelfItem(it.title, it.subtitle, it.thumbnailUrl, null, it.browseId) }
                    .let(SuggestionFilter::filterShelfItems)
            }
            arranger.finds = HomeFinds(
                songs = songs.await().ifEmpty { old.songs },
                covers = covers.ifEmpty { old.covers },
                playlists = playlists.ifEmpty { old.playlists },
            )
            Log.d(TAG, "found songs=${arranger.finds.songs.size} covers=${covers.size} playlists=${playlists.size}")
        }
    }

    private suspend fun discoveries(arranger: HomeArranger): List<Song> = coroutineScope {
        val radios = arranger.seeds(SEEDS).map { seed ->
            async { YtMusicRepository.radio(seed.videoId, preferAudio = true).getOrNull().orEmpty() }
        }.awaitAll()
        // One from each in turn, so no one seed fills the shelf.
        val mixed = (0 until (radios.maxOfOrNull { it.size } ?: 0)).flatMap { at -> radios.mapNotNull { it.getOrNull(at) } }
        mixed.filter { !it.isVideo && arranger.isNew(it) }
            .distinctBy { SongIdentity.baseTitle(it.title) + "|" + SongIdentity.leadArtist(it) }
            .take(MAX_SONGS)
    }

    private suspend fun search(query: String, filter: SearchFilter): List<SearchResult> =
        YtMusicRepository.search(query, filter).getOrNull().orEmpty()

    private fun read(file: File): Stored? = runCatching {
        file.takeIf { it.exists() }?.readText()?.let { json.decodeFromString(Stored.serializer(), it) }
    }.getOrNull()

    private fun write(file: File, stored: Stored) {
        runCatching {
            val temporary = File(file.path + ".tmp")
            temporary.writeText(json.encodeToString(Stored.serializer(), stored))
            if (!temporary.renameTo(file)) {
                file.delete()
                temporary.renameTo(file)
            }
        }.onFailure { Log.w(TAG, "Could not write $FILE_NAME", it) }
    }

    private val COVER = Regex("""\b(cover|remix|reprise|mashup|lo-?fi|unplugged|version)\b""", RegexOption.IGNORE_CASE)
    private const val HISTORY_WAIT_MS = 2_500L
    private const val SEARCH_GAP_MS = 1_200L
    private const val SEEDS = 3
    private const val ARTISTS = 6
    private const val MAX_SONGS = 60
}
