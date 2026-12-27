package com.music.hellomusic.data

import com.music.hellomusic.data.model.Song
import com.music.hellomusic.data.sources.TrackMatcher
import kotlin.math.abs

/**
 * Picks the official recording a music video is a video of, out of what a
 * search of YouTube Music's songs came back with — or nothing, when none of
 * them is certainly it. A video with no match plays its own sound, which is
 * always the right song; a wrong match never is.
 *
 * [TrackMatcher] decides whether two titles, artists and runtimes are one
 * recording. This adds what only matters between a video and its song: labels
 * that upload under their own name, dubbed versions, and takes named in ways a
 * title alone doesn't give away.
 */
object OfficialAudioMatcher {

    fun select(video: Song, candidates: List<Song>): Song? {
        val eligible = candidates.filter { isEligible(video, it) }
        if (eligible.isEmpty()) return null
        val own = TrackMatcher.targetOf(video)
        // The same recording by runtime as well, then the looser contract for a
        // video with a long intro or outro.
        return pick(video, eligible) { listOfNotNull(own, creditedTarget(video, it, own)) }
    }

    private fun pick(video: Song, eligible: List<Song>, targets: (Song) -> List<TrackMatcher.Target>): Song? {
        val strict = eligible.mapNotNull { candidate ->
            targets(candidate)
                .filter { sameTitle(candidate, it) }
                .mapNotNull { TrackMatcher.score(candidate, it) }
                .maxOrNull()
                ?.let { candidate to it }
        }
        strict.maxByOrNull { (candidate, score) -> score + evidence(video, candidate) }?.let { return it.first }
        return eligible
            .filter { candidate -> targets(candidate).any { TrackMatcher.bestOfficialAudioForVideo(listOf(candidate), it) != null } }
            .maxByOrNull { evidence(video, it) - drift(video, it) }
    }

    /** What rules a song out before its title is even compared. */
    internal fun isEligible(video: Song, candidate: Song): Boolean {
        if (candidate.isVideo || candidate.videoId == video.videoId) return false
        val asked = "${video.title} ${video.albumName.orEmpty()}"
        val offered = "${candidate.title} ${candidate.albumName.orEmpty()}"
        // Both ways round: a cover, remix or live take that was picked on
        // purpose must not turn into the studio recording either.
        if (TAKES.any { it.containsMatchIn(asked) != it.containsMatchIn(offered) }) return false
        val core = OfficialMusicVideoMatcher.cleanCoreTitle(video.title)
        val wanted = OfficialMusicVideoMatcher.detectLanguageTag(asked, core)
        val got = OfficialMusicVideoMatcher.detectLanguageTag(offered, core)
        return wanted == null || got == null || wanted == got
    }

    /**
     * Labels and film studios upload videos under their own name, with the
     * singers, composer and film in the title. When one of them did, the
     * credits [candidate] shares with that title stand in for the artist.
     */
    private fun creditedTarget(video: Song, candidate: Song, own: TrackMatcher.Target): TrackMatcher.Target? {
        if (OfficialMusicVideoMatcher.classifyOfficialChannel(video.artist, "") == null) return null
        val title = OfficialMusicVideoMatcher.normalizeForMatch(video.title)
        val named = OfficialMusicVideoMatcher.splitArtistNames(candidate.artist)
            .filter { it.length >= MIN_NAME && OfficialMusicVideoMatcher.containsWholeTerm(title, it) }
        return if (named.isEmpty()) null else own.copy(artist = named.joinToString(", "))
    }

    /**
     * [TrackMatcher] lets one title contain another, which between a video and
     * a song is as likely two songs ("Love", "Love Story"). Here that needs
     * the runtimes to agree almost to the second.
     */
    private fun sameTitle(candidate: Song, target: TrackMatcher.Target): Boolean {
        val want = TrackMatcher.parseTitle(target.title, target.artist)
        val have = TrackMatcher.parseTitle(candidate.title, candidate.artist)
        return want.core == have.core ||
            TrackMatcher.romajiOf(want.core) == TrackMatcher.romajiOf(have.core) ||
            TrackMatcher.isTranslationMatch(want, have) ||
            TrackMatcher.withinSeconds(candidate, target, CONTAINED_TITLE_SEC)
    }

    /** Points for the video naming the song's album or film, or more of its credits. */
    private fun evidence(video: Song, candidate: Song): Int {
        val said = OfficialMusicVideoMatcher.normalizeForMatch("${video.title} ${video.albumName.orEmpty()}")
        val title = OfficialMusicVideoMatcher.normalizeForMatch(OfficialMusicVideoMatcher.cleanCoreTitle(candidate.title))
        val album = candidate.albumName
            ?.let { OfficialMusicVideoMatcher.normalizeForMatch(OfficialMusicVideoMatcher.cleanCoreTitle(it)) }
            .orEmpty()
        val albumNamed = album.length >= MIN_NAME && album != title &&
            OfficialMusicVideoMatcher.containsWholeTerm(said, album)
        val credits = OfficialMusicVideoMatcher.splitArtistNames(candidate.artist)
            .count { it.length >= MIN_NAME && OfficialMusicVideoMatcher.containsWholeTerm(said, it) }
        return (if (albumNamed) ALBUM_NAMED else 0) + credits.coerceAtMost(3) * CREDIT_NAMED
    }

    private fun drift(video: Song, candidate: Song): Int {
        val a = TrackMatcher.secondsOf(video.durationText) ?: return 0
        val b = TrackMatcher.secondsOf(candidate.durationText) ?: return UNKNOWN_DRIFT
        return abs(a - b)
    }

    private const val MIN_NAME = 3
    private const val CONTAINED_TITLE_SEC = 4
    private const val ALBUM_NAMED = 60
    private const val CREDIT_NAMED = 5
    private const val UNKNOWN_DRIFT = 120

    /**
     * Takes a listing can name anywhere in its title or album. Phrases rather
     * than single words where the word is also an ordinary title ("Live and
     * Let Die", "Take Cover"); [TrackMatcher] reads the bracketed ones.
     */
    private val TAKES = listOf(
        "karaoke",
        "instrumentals?",
        "slowed|reverb",
        "sped\\s*up|nightcore",
        "lo-?\\s?fi",
        "8d\\s+audio",
        "mashup",
        "remix(?:es|ed)?|dj\\s+mix",
        "unplugged|acoustic",
        "cover(?:ed)?\\s+(?:by|version|song)|[(\\[][^)\\]]*\\bcover\\b[^)\\]]*[)\\]]",
        "live\\s+(?:at|from|in|on|performance|session|version|concert)|in\\s+concert|[(\\[]\\s*live\\b[^)\\]]*[)\\]]",
        "coke\\s+studio|tiny\\s+desk|mtv\\s+unplugged",
        "reprise",
        "(?:female|male|sad)\\s+version",
    ).map { Regex("(?<![\\p{L}\\p{N}])(?:$it)(?![\\p{L}\\p{N}])", RegexOption.IGNORE_CASE) }
}
