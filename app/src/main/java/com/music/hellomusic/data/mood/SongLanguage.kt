package com.music.hellomusic.data.mood

import com.music.hellomusic.data.cinema.CinemaLanguage
import com.music.hellomusic.data.cinema.CinemaRole
import com.music.hellomusic.data.cinema.HelloCinemaCatalog
import com.music.hellomusic.data.model.Song
import com.music.hellomusic.data.model.normalizedArtistName

/**
 * A song's language, worked out from what the song carries — no source states
 * it. Best evidence first: the row naming it ("(Telugu)"), the script it is
 * written in, then the composers and singers Hello Cinema knows the languages
 * of. A composer who works in three languages leaves three possibilities, and
 * a song nothing is known about answers with none.
 */
object SongLanguage {

    /** Words that name a language's music on a row or a playlist. */
    private val NAMES: Map<CinemaLanguage, List<String>> = mapOf(
        CinemaLanguage.TELUGU to listOf("telugu", "tollywood"),
        CinemaLanguage.HINDI to listOf("hindi", "bollywood"),
        CinemaLanguage.ENGLISH to listOf("english", "hollywood"),
        CinemaLanguage.TAMIL to listOf("tamil", "kollywood"),
        CinemaLanguage.MALAYALAM to listOf("malayalam", "mollywood"),
        CinemaLanguage.KANNADA to listOf("kannada", "sandalwood"),
        CinemaLanguage.PUNJABI to listOf("punjabi"),
        CinemaLanguage.BENGALI to listOf("bengali", "bangla"),
        CinemaLanguage.MARATHI to listOf("marathi"),
    )

    /**
     * Scenes this app has no language for. A mood page is worldwide, and "Mellow
     * Turkish Indie" is no use to somebody who listens to Telugu film songs.
     */
    private val OTHER_SCENES = listOf(
        "turkish", "arab", "latin", "latino", "brazil", "k-pop", "korean", "j-pop", "japan", "ukrain", "russian",
        "indo", "indonesia", "french", "german", "spanish", "italian", "polish", "thai", "viet", "pinoy", "opm",
        "mandarin", "cantopop", "chinese", "african", "afro", "nordic", "dutch", "greek", "persian", "hebrew",
        "reggaeton", "cumbia", "salsa", "perreo", "akustikan", "qahwa",
    )

    /** The languages named in [text], a title or a playlist's name. */
    fun namedIn(text: String): Set<CinemaLanguage> {
        val lower = text.lowercase()
        return NAMES.filterValues { words -> words.any { it in lower } }.keys
    }

    fun namesOtherScene(text: String): Boolean {
        val words = text.lowercase()
        return OTHER_SCENES.any { scene -> Regex("""\b${Regex.escape(scene)}""").containsMatchIn(words) } &&
            "indian" !in words
    }

    private val people: Map<String, Set<CinemaLanguage>> by lazy {
        buildMap {
            listOf(CinemaRole.COMPOSER, CinemaRole.INDEPENDENT_ARTIST).forEach { role ->
                HelloCinemaCatalog.peopleForRole(role, null).forEach { person ->
                    (person.aliases + person.name).forEach { name ->
                        put(normalizedArtistName(name).replace(".", "").replace(" ", ""), person.languages)
                    }
                }
            }
        }
    }

    fun of(song: Song): Set<CinemaLanguage> {
        val text = "${song.title} ${song.albumName.orEmpty()}"
        namedIn(text).takeIf { it.isNotEmpty() }?.let { return it }
        script(text + song.artist)?.let { return it }
        val known = SongIdentity.artists(song).mapNotNull { people[it] }
        if (known.isEmpty()) return emptySet()
        // Whoever narrows it most: a Telugu lyricist beside A.R. Rahman makes it Telugu.
        val shared = known.reduce { a, b -> a intersect b }
        return shared.ifEmpty { known.minBy { it.size } }
    }

    private fun script(text: String): Set<CinemaLanguage>? {
        text.forEach { ch ->
            when (ch.code) {
                in 0x0C00..0x0C7F -> return setOf(CinemaLanguage.TELUGU)
                in 0x0B80..0x0BFF -> return setOf(CinemaLanguage.TAMIL)
                in 0x0D00..0x0D7F -> return setOf(CinemaLanguage.MALAYALAM)
                in 0x0C80..0x0CFF -> return setOf(CinemaLanguage.KANNADA)
                in 0x0900..0x097F -> return setOf(CinemaLanguage.HINDI, CinemaLanguage.MARATHI)
                in 0x0A00..0x0A7F -> return setOf(CinemaLanguage.PUNJABI)
                in 0x0980..0x09FF -> return setOf(CinemaLanguage.BENGALI)
            }
        }
        return null
    }

    /** A language as the listener picked it in the app, e.g. "Telugu". */
    fun fromName(name: String): CinemaLanguage? =
        CinemaLanguage.entries.firstOrNull { it.displayName.equals(name.trim(), ignoreCase = true) }
}
