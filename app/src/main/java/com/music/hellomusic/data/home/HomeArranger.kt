package com.music.hellomusic.data.home

import com.music.hellomusic.data.cinema.CinemaLanguage
import com.music.hellomusic.data.innertube.InnertubeParser
import com.music.hellomusic.data.model.HomeSectionKind
import com.music.hellomusic.data.model.HomeShelf
import com.music.hellomusic.data.model.ShelfItem
import com.music.hellomusic.data.model.Song
import com.music.hellomusic.data.model.TopPickMood
import com.music.hellomusic.data.model.homeSectionKindOf
import com.music.hellomusic.data.mood.MoodCandidate
import com.music.hellomusic.data.mood.MoodEngine
import com.music.hellomusic.data.mood.SongIdentity
import com.music.hellomusic.data.mood.SongLanguage
import com.music.hellomusic.data.mood.TasteProfile
import kotlin.random.Random

/** Songs and playlists found for this listener, to go into the shelves they fit. */
data class HomeFinds(
    /** Songs like the ones listened to, none of them heard yet. */
    val songs: List<Song> = emptyList(),
    /** Covers and remixes by, or of, the artists listened to. */
    val covers: List<Song> = emptyList(),
    /** Playlists other listeners made around those artists. */
    val playlists: List<ShelfItem> = emptyList(),
) {
    val isEmpty: Boolean get() = songs.isEmpty() && covers.isEmpty() && playlists.isEmpty()
}

/**
 * Puts Home's shelves together for one opening of the app.
 *
 * YouTube Music answers with much the same shelves whenever it is asked, so
 * each one is put in order here: what fits the listening history first, and
 * what the last few openings already showed last. A shelf keeps its meaning.
 * Recents stays the history it is, Forgotten favorites only ever gains songs
 * the listener has left alone, and nothing but covers and remixes joins
 * Covers and remixes.
 *
 * Each shelf is arranged once, as it arrives, so nothing moves afterwards.
 */
class HomeArranger(
    /** Counts openings; what was shown is remembered by it. */
    val opening: Int,
    val taste: TasteProfile,
    /** The account's history, newest first. */
    private val history: List<Song> = emptyList(),
    /** Item → the opening it was last shown in. */
    shown: Map<String, Int> = emptyMap(),
    @Volatile var finds: HomeFinds = HomeFinds(),
    private val random: Random = Random.Default,
) {
    private val before = shown.toMap()
    private val shown = LinkedHashMap(shown)
    private val heard = history.mapTo(HashSet()) { it.videoId }

    /** What has been shown by now, the latest openings only. */
    @Synchronized
    fun shownSoFar(): Map<String, Int> = shown.filterValues { opening - it <= MEMORY }

    /**
     * [shelves] in order for this listener. Under a mood button ([mood] its
     * name) nothing is added to them: only YouTube Music knows which songs fit
     * it. What a mood has shown is remembered apart from Home itself.
     */
    @Synchronized
    fun arrange(shelves: List<HomeShelf>, mood: String? = null): List<HomeShelf> = shelves.map { arrange(it, mood) }

    private fun arrange(shelf: HomeShelf, mood: String?): HomeShelf {
        val prefix = mood?.let { "@$it:" }.orEmpty()
        val kind = homeSectionKindOf(shelf)
        if (kind == HomeSectionKind.RECENTS || shelf.items.isEmpty()) return shelf
        val title = shelf.title.trim().lowercase()
        val songs = shelf.items.all { it.videoId != null }
        val again = kind == HomeSectionKind.FORGOTTEN_FAVORITES || title == LISTEN_AGAIN
        val extras = when {
            mood != null -> emptyList()
            kind == HomeSectionKind.COMMUNITY -> finds.playlists
            !songs -> emptyList()
            kind == HomeSectionKind.FORGOTTEN_FAVORITES -> forgotten().map(::itemOf)
            kind == HomeSectionKind.COVERS_AND_REMIXES -> finds.covers.map(::itemOf)
            title == LISTEN_AGAIN -> favourites().map(::itemOf)
            title == QUICK_PICKS -> finds.songs.map(::itemOf)
            else -> emptyList()
        }
        val size = if (extras.isEmpty()) shelf.items.size else maxOf(shelf.items.size, minOf(FULL, shelf.items.size + extras.size))
        val scored = (ranked(shelf.items, again, prefix) + ranked(extras, again, prefix))
            .distinctBy { it.first.key() }
            .sortedByDescending { it.second }
            .map { it.first }
        if (scored.isEmpty()) return shelf
        val items = spaced(scored).take(size)
        items.take(if (songs) SEEN_SONGS else SEEN_CARDS).forEach { shown[prefix + it.key()] = opening }
        return shelf.copy(items = items)
    }

    private fun ranked(items: List<ShelfItem>, again: Boolean, prefix: String): List<Pair<ShelfItem, Float>> =
        items.mapIndexedNotNull { index, item ->
            val fit = fitOf(item, again) ?: return@mapIndexedNotNull null
            val place = PLACE * (1f - index.toFloat() / items.size)
            item to fit + place + JITTER * random.nextFloat() - staleness(shown[prefix + item.key()])
        }

    /** How well [item] suits the listener, 0..1, or null for what they have turned down. */
    private fun fitOf(item: ShelfItem, again: Boolean): Float? {
        val song = songOf(item)
        val id = item.videoId
        if (id == null) {
            val language = languageFit(SongLanguage.namedIn("${item.title} ${item.subtitle}"))
            return ARTIST * taste.artistAffinity(song) + LANGUAGE * language
        }
        if (taste.isDisliked(song)) return null
        val signals = taste.signals(song)
        if (signals.skips >= 3 && signals.skips >= signals.starts * SKIPPED_SHARE) return null
        if (again) return MoodEngine.score(MoodCandidate(song), taste)
        val known = if (id in heard || signals.plays > 0) KNOWN else 0f
        return ARTIST * taste.artistAffinity(song) + LANGUAGE * languageFit(SongLanguage.of(song)) - known
    }

    private fun languageFit(spoken: Set<CinemaLanguage>): Float {
        val top = taste.languages.values.maxOrNull()?.takeIf { it > 0f } ?: return 0f
        return (spoken.maxOfOrNull { taste.languages[it] ?: 0f } ?: 0f) / top
    }

    /** Songs to find others by, the likelier the more they are played, each by a different artist. */
    fun seeds(count: Int): List<Song> {
        val pool = (history.take(RECENT_SEEDS) + taste.known.filter { it.second.plays > 0 || it.second.liked }
            .sortedByDescending { it.second.plays }.take(POOL).map { it.first })
            .filter { it.videoId.length == 11 && it.artist.isNotBlank() && !taste.isDisliked(it) }
            .distinctBy { it.videoId }
        // Drawn once for each song: a sort that sees a new number at every
        // comparison contradicts itself, and throws.
        return pool.map { it to random.nextFloat() * (0.3f + taste.artistAffinity(it)) }
            .sortedByDescending { it.second }
            .map { it.first }
            .distinctBy(SongIdentity::leadArtist)
            .take(count)
    }

    /** Neither heard nor saved before, in any version. */
    fun isNew(song: Song): Boolean =
        song.videoId !in heard && !taste.isDisliked(song) && !taste.signals(song).familiar

    /** Played often once, and not for weeks. */
    private fun forgotten(): List<Song> {
        val lately = history.take(LATELY).mapTo(HashSet()) { it.videoId }
        return taste.known.filter { (song, signals) ->
            signals.plays >= 3 && signals.lastPlayed > 0L &&
                taste.now - signals.lastPlayed > FORGOTTEN_MS &&
                song.videoId !in lately && song.artist.isNotBlank()
        }.sortedByDescending { it.second.plays }.take(POOL).map { it.first }
    }

    /** Played more than once, though not just now: those are in Recents. */
    private fun favourites(): List<Song> {
        val justNow = history.take(JUST_NOW).mapTo(HashSet()) { it.videoId }
        return taste.known.filter { (song, signals) ->
            signals.plays >= 2 && song.videoId !in justNow && song.artist.isNotBlank()
        }.sortedByDescending { it.second.plays }.take(POOL).map { it.first }
    }

    /** No artist twice in a row while another is near enough to stand in. */
    private fun spaced(items: List<ShelfItem>): List<ShelfItem> {
        val waiting = ArrayList(items)
        val leads = items.associate { it.key() to if (it.videoId == null) "" else SongIdentity.leadArtist(songOf(it)) }
        val placed = ArrayList<ShelfItem>(items.size)
        while (waiting.isNotEmpty()) {
            val last = placed.lastOrNull()?.let { leads[it.key()] }
            val next = (0 until minOf(waiting.size, LOOK_AHEAD)).firstOrNull { at ->
                val lead = leads[waiting[at].key()]
                lead.isNullOrEmpty() || lead != last
            } ?: 0
            placed += waiting.removeAt(next)
        }
        return placed
    }

    /**
     * A mood page's [songs] with the ones that led it at the last few openings
     * moved down. They already fit the mood; only their order changes, and it
     * holds for the whole of this opening.
     */
    fun rotated(mood: TopPickMood, songs: List<Song>): List<Song> =
        songs.withIndex().sortedBy { (index, song) ->
            index + when (before[moodKey(mood, song)]?.let { opening - it }) {
                1 -> 15
                2 -> 10
                3 -> 5
                else -> 0
            }
        }.map { it.value }

    @Synchronized
    fun moodShown(mood: TopPickMood, songs: List<Song>) =
        songs.take(SEEN_SONGS).forEach { shown[moodKey(mood, it)] = opening }

    private fun moodKey(mood: TopPickMood, song: Song) = "${mood.name}:${song.videoId}"

    private fun staleness(last: Int?): Float = when (last?.let { opening - it }) {
        // Another shelf of this same page has it.
        0 -> 1f
        1 -> 0.8f
        2 -> 0.55f
        3 -> 0.3f
        else -> 0f
    }

    companion object {
        private const val LISTEN_AGAIN = "listen again"
        private const val QUICK_PICKS = "quick picks"

        private const val ARTIST = 0.5f
        private const val LANGUAGE = 0.3f
        private const val PLACE = 0.2f
        private const val JITTER = 0.15f
        private const val KNOWN = 0.35f
        private const val SKIPPED_SHARE = 0.6f

        /** Openings an item is remembered for. */
        private const val MEMORY = 6
        private const val FULL = 20
        private const val POOL = 40
        private const val LOOK_AHEAD = 12

        /** About what is seen of a shelf without scrolling far along it. */
        private const val SEEN_SONGS = 12
        private const val SEEN_CARDS = 4

        private const val RECENT_SEEDS = 20
        private const val LATELY = 60
        private const val JUST_NOW = 15
        private const val FORGOTTEN_MS = 21L * 86_400_000L

        private fun ShelfItem.key(): String = videoId ?: browseId ?: title

        private fun songOf(item: ShelfItem) = Song(
            videoId = item.videoId ?: item.browseId.orEmpty(),
            title = item.title,
            artist = InnertubeParser.artistFromSubtitle(item.subtitle),
            thumbnailUrl = item.thumbnailUrl,
        )

        fun itemOf(song: Song) = ShelfItem(
            title = song.title,
            subtitle = song.artist,
            thumbnailUrl = song.thumbnailUrl,
            videoId = song.videoId,
            browseId = null,
            isVideo = song.isVideo,
        )
    }
}
