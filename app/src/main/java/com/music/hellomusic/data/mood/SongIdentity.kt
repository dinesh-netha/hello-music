package com.music.hellomusic.data.mood

import com.music.hellomusic.data.model.Song
import com.music.hellomusic.data.model.normalizedArtistName

/**
 * What makes two rows the same song.
 *
 * A video id is not it: the video, the album track and the single of one
 * recording are three ids, and a listener's history can hold any of them while
 * a mood playlist holds another. A song is its bare title plus somebody in
 * common on the credit — or, for a film song billed once to its composer and
 * once to its singer, the album.
 */
object SongIdentity {

    private val BRACKETS = Regex("""[(\[{][^)\]}]*[)\]}]""")
    private val TAIL = Regex("""\s+(?:[-–—|]|feat\.?|ft\.?|featuring)\s+.*$""", RegexOption.IGNORE_CASE)
    private val PACKAGING = Regex(
        """\b(?:official|full|lyrical|lyrics?|video|audio|song|hd|4k)\b""",
        RegexOption.IGNORE_CASE,
    )
    private val NOT_WORD = Regex("""[^\p{L}\p{N}\p{M}]+""")
    private val CREDIT = Regex("""\s*[,;&•/]\s*|\s+(?:x|and|feat\.?|ft\.?|featuring|with)\s+""", RegexOption.IGNORE_CASE)

    /** The title with its film, language, version and "Official Video" taken off. */
    fun baseTitle(title: String): String {
        fun words(text: String) = text.replace(NOT_WORD, " ").trim().lowercase()
        val bare = words(title.replace(BRACKETS, " ").replace(TAIL, " ").replace(PACKAGING, " "))
        return bare.ifEmpty { words(title) }
    }

    /** Everyone credited, singers and composers alike, spelled the way they compare. */
    fun artists(song: Song): Set<String> =
        (song.artists.map { it.name } + song.artist.split(CREDIT))
            .map { normalizedArtistName(it).replace(".", "").replace(" ", "") }
            .filterTo(LinkedHashSet()) { it.length > 1 && it != "variousartists" }

    /** The first name on the credit: who a row reads as being by. */
    fun leadArtist(song: Song): String = artists(song).firstOrNull().orEmpty()

    fun same(a: Song, b: Song): Boolean {
        if (a.videoId == b.videoId) return true
        if (baseTitle(a.title) != baseTitle(b.title)) return false
        val first = artists(a)
        val second = artists(b)
        if (first.isEmpty() || second.isEmpty() || first.any { it in second }) return true
        val album = a.albumName?.let(::baseTitle)
        return !album.isNullOrEmpty() && album == b.albumName?.let(::baseTitle)
    }

    /** How far a row is from the song as released: 0 the song, 1 a version of it, 2 a rework, 3 not worth offering. */
    fun versionRank(title: String): Int {
        val text = title.lowercase()
        return when {
            JUNK.containsMatchIn(text) -> 3
            REWORK.containsMatchIn(text) -> 2
            VERSION.containsMatchIn(text) -> 1
            else -> 0
        }
    }

    private val JUNK = Regex("""\b(?:karaoke|8d|16d|3d audio|nightcore|sped up|speed up|slowed|ringtone|whatsapp|status|jukebox|cover|reaction|teaser|promo|trailer|non[- ]?stop)\b""")
    private val REWORK = Regex("""\b(?:remix|mashup|lo-?fi|dj|club mix|bass boosted)\b""")
    private val VERSION = Regex("""\b(?:acoustic|unplugged|reprise|live|instrumental|version|edit|extended)\b""")
}

/**
 * Songs looked up by what they are rather than by id — see [SongIdentity].
 * Building it is one pass; a lookup touches only the songs sharing a title.
 */
class SongIndex<T>(entries: Iterable<Pair<Song, T>>) {
    private val byId = HashMap<String, T>()
    private val byTitle = HashMap<String, MutableList<Pair<Song, T>>>()

    init {
        entries.forEach { (song, value) ->
            byId.putIfAbsent(song.videoId, value)
            byTitle.getOrPut(SongIdentity.baseTitle(song.title)) { ArrayList(1) }.add(song to value)
        }
    }

    operator fun get(song: Song): T? =
        byId[song.videoId]
            ?: byTitle[SongIdentity.baseTitle(song.title)]?.firstOrNull { SongIdentity.same(it.first, song) }?.second
}
