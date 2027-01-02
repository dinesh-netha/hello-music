package com.music.hellomusic.data.mood

import android.util.Log
import com.music.hellomusic.data.SuggestionFilter
import com.music.hellomusic.data.YtMusicRepository
import com.music.hellomusic.data.cinema.CinemaLanguage
import com.music.hellomusic.data.model.SearchFilter
import com.music.hellomusic.data.model.SearchResult
import com.music.hellomusic.data.model.ShelfItem
import com.music.hellomusic.data.model.Song
import com.music.hellomusic.data.model.TopPickMood
import com.music.hellomusic.data.model.normalizedArtistName
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File

/** Somewhere a mood's songs come from. [key] names it on disk. */
sealed interface MoodSource {
    val key: String

    /** YouTube Music's own page for the mood. [language] keeps to one language's playlists there. */
    data class Editorial(val language: CinemaLanguage?) : MoodSource {
        override val key get() = "page:${language?.name ?: "any"}"
    }

    /** Playlists for the mood in one language. */
    data class ByLanguage(val language: CinemaLanguage) : MoodSource {
        override val key get() = "language:${language.name}"
    }

    /** Playlists for the mood by one artist or composer. */
    data class ByArtist(val name: String) : MoodSource {
        override val key get() = "artist:${normalizedArtistName(name)}"
    }
}

@Serializable
data class StoredMoodSong(
    val id: String,
    val title: String,
    val artist: String,
    val art: String? = null,
    val length: String? = null,
    val artistId: String? = null,
    val albumId: String? = null,
    val album: String? = null,
    val video: Boolean = false,
    val explicit: Boolean? = null,
) {
    fun toSong() = Song(
        videoId = id, title = title, artist = artist, thumbnailUrl = art, durationText = length,
        artistId = artistId, albumId = albumId, albumName = album, isVideo = video, isExplicit = explicit,
    )

    companion object {
        fun of(song: Song) = StoredMoodSong(
            song.videoId, song.title, song.artist, song.thumbnailUrl, song.durationText,
            song.artistId, song.albumId, song.albumName, song.isVideo, song.isExplicit,
        )
    }
}

/** One playlist, as it was when it was read. */
@Serializable
data class StoredMoodList(
    val id: String,
    val editorial: Boolean,
    val languages: Set<CinemaLanguage> = emptySet(),
    val songs: List<StoredMoodSong> = emptyList(),
)

@Serializable
data class StoredMoodSource(val key: String, val at: Long, val lists: List<StoredMoodList>)

/**
 * The songs people have already sorted by mood, kept on disk per mood.
 *
 * Each source is fetched once a week at most, and a change of taste fetches
 * only the sources it adds: opening a mood again costs no requests at all.
 *
 * Searches go out one at a time with a second between them. YouTube Music
 * turns away a whole connection that searches faster than that, and it takes
 * playback's own lookups down with it.
 */
class MoodPool(
    private val directory: File,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    @Serializable
    private data class Stored(val version: Int = 1, val sources: List<StoredMoodSource> = emptyList())

    private val json = Json { ignoreUnknownKeys = true }

    private fun fileOf(mood: TopPickMood) = File(directory, "${mood.name.lowercase()}.json")

    suspend fun load(mood: TopPickMood): List<StoredMoodSource> = withContext(Dispatchers.IO) {
        runCatching {
            fileOf(mood).takeIf { it.exists() }?.readText()
                ?.let { json.decodeFromString(Stored.serializer(), it).sources }
        }.onFailure { Log.w(TAG, "Discarding unreadable pool for $mood", it) }.getOrNull().orEmpty()
    }

    suspend fun save(mood: TopPickMood, sources: List<StoredMoodSource>) = withContext(Dispatchers.IO) {
        runCatching {
            directory.mkdirs()
            val target = fileOf(mood)
            val temporary = File(directory, target.name + ".tmp")
            // The newest few: an artist from two months ago is no longer asked for.
            val kept = sources.sortedByDescending { it.at }.take(MAX_SOURCES)
            temporary.writeText(json.encodeToString(Stored.serializer(), Stored(sources = kept)))
            if (!temporary.renameTo(target)) {
                target.delete()
                temporary.renameTo(target)
            }
        }.onFailure { Log.w(TAG, "Could not write pool for $mood", it) }
        Unit
    }

    fun isFresh(source: StoredMoodSource): Boolean =
        clock() - source.at < if (source.lists.isEmpty()) EMPTY_FRESH_MS else FRESH_MS

    /** Reads [source] off YouTube Music, or null when it couldn't be reached. */
    suspend fun fetch(mood: TopPickMood, source: MoodSource, hints: List<String>): StoredMoodSource? {
        val lists = when (source) {
            is MoodSource.Editorial -> editorial(mood, source.language, hints)
            is MoodSource.ByLanguage -> search(
                mood,
                query = "${source.language.displayName} ${mood.feel.rule.searchWord} songs",
                languages = setOf(source.language),
            ) { title ->
                // A playlist that names another language and not this one isn't it.
                SongLanguage.namedIn(title).let { it.isEmpty() || source.language in it }
            }
            is MoodSource.ByArtist -> {
                val name = source.name.lowercase().split(' ', '.').filter { it.length > 2 }
                search(mood, "${source.name} ${mood.feel.rule.searchWord} songs", emptySet()) { title ->
                    val lower = title.lowercase()
                    name.any { it in lower }
                }
            }
        } ?: return null
        return StoredMoodSource(source.key, clock(), lists)
    }

    private suspend fun editorial(
        mood: TopPickMood,
        language: CinemaLanguage?,
        hints: List<String>,
    ): List<StoredMoodList>? {
        val shelves = YtMusicRepository.moodGenreShelves(TopPickMood.CATEGORY_BROWSE_ID, mood.params)
            .getOrElse { return null }
        val chosen = shelves
            .flatMapIndexed { index, shelf ->
                // Tiles that share a YouTube page keep to their own part of it.
                val shelfFits = mood.shelfWords.any { it in shelf.title.lowercase() }
                shelf.items.filter { it.browseId?.startsWith("VL") == true }
                    .map { Triple(it, shelfFits, index) }
            }
            .distinctBy { it.first.browseId }
            .filter { (item) ->
                val named = SongLanguage.namedIn(item.title + " " + item.subtitle)
                when {
                    language != null && language != CinemaLanguage.ENGLISH -> language in named
                    else -> !SongLanguage.namesOtherScene(item.title) &&
                        (named.isEmpty() || hints.any { it in item.title.lowercase() })
                }
            }
            .sortedWith(
                compareByDescending<Triple<ShelfItem, Boolean, Int>> { (item) ->
                    hints.any { it in item.title.lowercase() }
                }.thenByDescending { it.second }.thenBy { it.third },
            )
            .take(EDITORIAL_LISTS)
            .map { it.first }
        return read(chosen.map { it.browseId!! }, editorial = true, languages = setOfNotNull(language))
    }

    private suspend fun search(
        mood: TopPickMood,
        query: String,
        languages: Set<CinemaLanguage>,
        accept: (String) -> Boolean,
    ): List<StoredMoodList>? {
        val results = paced { YtMusicRepository.search(query, SearchFilter.PLAYLISTS) } ?: return null
        val rule = mood.feel.rule
        val chosen = results.filterIsInstance<SearchResult.Browse>()
            .map { it.item }
            .filter { it.browseId.startsWith("VL") && rule.fitsPlaylist(it.title) && accept(it.title) }
            .distinctBy { it.browseId }
            .take(SEARCH_LISTS)
        return read(chosen.map { it.browseId }, editorial = false, languages = languages)
    }

    /** Null only when there were playlists and not one of them could be read. */
    private suspend fun read(
        browseIds: List<String>,
        editorial: Boolean,
        languages: Set<CinemaLanguage>,
    ): List<StoredMoodList>? {
        val lists = browseIds.mapNotNull { browseId ->
            val id = browseId.removePrefix("VL")
            val songs = YtMusicRepository.playlistAsAudio(id).getOrElse { failure ->
                if (failure is CancellationException) throw failure
                null
            } ?: return@mapNotNull null
            // Songs when there are enough of them; a playlist of nothing but
            // official videos still says which songs fit.
            val audio = songs.filterNot { it.isVideo }
            val kept = SuggestionFilter.filterSongs(if (audio.size >= MIN_AUDIO) audio else songs)
            StoredMoodList(id, editorial, languages, kept.take(MAX_LIST).map(StoredMoodSong::of))
        }
        return lists.takeUnless { it.isEmpty() && browseIds.isNotEmpty() }
    }

    private suspend fun <T> paced(request: suspend () -> Result<T>): T? = searchLock.withLock {
        if (clock() < searchesOffUntil) return null
        val wait = lastSearchAt + SEARCH_GAP_MS - clock()
        if (wait > 0L) delay(wait)
        val result = request()
        lastSearchAt = clock()
        result.getOrElse { failure ->
            if (failure is CancellationException) throw failure
            if (REFUSED.containsMatchIn(failure.message.orEmpty())) searchesOffUntil = clock() + SEARCH_REST_MS
            null
        }
    }

    companion object {
        private const val TAG = "HelloMusicMood"
        private const val EDITORIAL_LISTS = 3
        private const val SEARCH_LISTS = 2
        private const val MIN_AUDIO = 10
        private const val MAX_LIST = 100
        private const val MAX_SOURCES = 12
        private const val FRESH_MS = 7 * 86_400_000L

        /** A source with nothing in it is asked again sooner, in case it was a bad day. */
        private const val EMPTY_FRESH_MS = 86_400_000L
        private const val SEARCH_GAP_MS = 1_200L

        /** How long to leave searching alone once YouTube Music has refused one. */
        private const val SEARCH_REST_MS = 30 * 60_000L
        private val REFUSED = Regex("""\b(?:403|429)\b""")

        // Shared by every pool: the limit is the connection's, not the page's.
        private val searchLock = Mutex()
        private var lastSearchAt = 0L
        private var searchesOffUntil = 0L

        /** The songs of [lists] once each, with who vouches for them. */
        fun candidates(
            lists: List<StoredMoodList>,
            opposite: Set<String> = emptySet(),
        ): List<MoodCandidate> {
            val found = LinkedHashMap<String, MoodCandidate>()
            // One playlist can turn up through two sources and is still one say.
            lists.distinctBy { it.id }.forEach { list ->
                list.songs.distinctBy { it.id }.forEach { stored ->
                    val before = found[stored.id] ?: MoodCandidate(stored.toSong(), inOppositeMood = stored.id in opposite)
                    found[stored.id] = before.copy(
                        editorial = before.editorial + if (list.editorial) 1 else 0,
                        community = before.community + if (list.editorial) 0 else 1,
                        playlistLanguages = before.playlistLanguages + list.languages,
                    )
                }
            }
            return found.values.toList()
        }
    }
}
