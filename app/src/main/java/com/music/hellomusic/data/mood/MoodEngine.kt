package com.music.hellomusic.data.mood

import com.music.hellomusic.data.cinema.CinemaLanguage
import com.music.hellomusic.data.model.Song
import com.music.hellomusic.data.model.TopPickMood
import com.music.hellomusic.data.model.durationMillis
import kotlin.math.exp
import kotlin.math.ln

/** What the listener has done with one song. */
data class SongSignals(
    val plays: Int = 0,
    /** Milliseconds since 1970, or 0 when never. */
    val lastPlayed: Long = 0L,
    /** How much of the song is usually heard, 0..1, or null before anything measured it. */
    val completion: Float? = null,
    val starts: Int = 0,
    val skips: Int = 0,
    /** Plays by quarter of the day — see [quarterOf]. Empty when not known. */
    val quarters: List<Int> = emptyList(),
    val liked: Boolean = false,
    /** How many playlists it is saved in. */
    val saves: Int = 0,
    /** Moods it was heard through in, and moods it was skipped in, when played from a mood page. */
    val finishedIn: Map<TopPickMood, Int> = emptyMap(),
    val skippedIn: Map<TopPickMood, Int> = emptyMap(),
) {
    /** Known to the listener, rather than a discovery. */
    val familiar: Boolean get() = plays > 0 || liked || saves > 0
}

/** Everything known about the listener's taste, normalised so the best of each is 1. */
class TasteProfile(
    known: List<Pair<Song, SongSignals>>,
    dislikedIds: Set<String> = emptySet(),
    /** Languages the listener picked in the app; those they simply listen to are worked out. */
    chosenLanguages: Set<CinemaLanguage> = emptySet(),
    val genresOf: (artist: String) -> List<String> = { emptyList() },
    val now: Long = System.currentTimeMillis(),
    val quarter: Int = 0,
) {
    val known: List<Pair<Song, SongSignals>> = known.filterNot { it.first.videoId in dislikedIds }

    private val index = SongIndex(known)
    private val disliked = SongIndex(
        known.filter { it.first.videoId in dislikedIds }.map { it.first to true } +
            dislikedIds.map { Song(videoId = it, title = it, artist = "", thumbnailUrl = null) to true },
    )

    fun signals(song: Song): SongSignals = index[song] ?: NONE
    fun isDisliked(song: Song): Boolean = disliked[song] == true

    /** The exact rows that have been played, whichever version of a song they are. */
    val playedIds: Set<String> = this.known.filter { it.second.plays > 0 }.mapTo(HashSet()) { it.first.videoId }

    val maxPlays: Int = this.known.maxOfOrNull { it.second.plays } ?: 0

    /** Whether there are plays to rank by, rather than only a library. */
    val hasHistory: Boolean = this.known.count { it.second.plays > 0 } >= MIN_HISTORY
    val isEmpty: Boolean = this.known.none { it.second.familiar }

    /** Every credited artist and composer → how much of the listening is theirs, the top one 1. */
    val artists: Map<String, Float>

    /** Language → its share of what is listened to, the shares adding up to 1. */
    val languages: Map<CinemaLanguage, Float>

    /** Genre → how much it is listened to, the top one 1. Empty without genre data. */
    val genres: Map<String, Float>

    /** Artist names as credited, best first, for searching by. */
    val topArtistNames: List<String>

    init {
        val artistWeight = HashMap<String, Float>()
        val artistName = HashMap<String, String>()
        val languageWeight = HashMap<CinemaLanguage, Float>()
        val genreWeight = HashMap<String, Float>()
        val undecided = ArrayList<Pair<Set<CinemaLanguage>, Float>>()
        this.known.forEach { (song, signals) ->
            // Plays count on a curve, so one song on repeat for a week does not
            // make its singer the whole of someone's taste.
            val weight = (
                ln(1f + signals.plays) * (signals.completion ?: 0.7f) +
                    (if (signals.liked) 1f else 0f) +
                    0.5f * minOf(signals.saves, 2) -
                    0.4f * minOf(signals.skips, 5)
                )
            if (weight <= 0f) return@forEach
            val names = song.artists.map { it.name }.ifEmpty { song.artist.split(CREDIT_SPLIT) }
            names.forEach { name ->
                val key = SongIdentity.artists(song.copy(artist = name, artists = emptyList())).firstOrNull()
                    ?: return@forEach
                artistWeight.merge(key, weight, Float::plus)
                artistName.putIfAbsent(key, name.trim())
            }
            val spoken = SongLanguage.of(song)
            if (spoken.size == 1) languageWeight.merge(spoken.first(), weight, Float::plus)
            else if (spoken.isNotEmpty()) undecided += spoken to weight
            names.firstOrNull()?.let { lead ->
                genresOf(lead.trim()).forEach { genreWeight.merge(it.lowercase(), weight, Float::plus) }
            }
        }
        // A song only its composer places, and he works in three languages, goes to
        // whichever of them the rest of the listening is in: Thaman played beside
        // Telugu songs is no sign of a taste for Tamil.
        val certain = languageWeight.toMap()
        undecided.forEach { (options, weight) ->
            val sum = options.sumOf { (certain[it] ?: 0f).toDouble() }.toFloat()
            options.forEach { option ->
                val share = if (sum > 0f) (certain[option] ?: 0f) / sum else 1f / options.size
                if (share > 0f) languageWeight.merge(option, weight * share, Float::plus)
            }
        }
        artists = artistWeight.normalisedByMax()
        genres = genreWeight.normalisedByMax()
        topArtistNames = artistWeight.entries.sortedByDescending { it.value }
            .filter { it.value >= MIN_ARTIST_WEIGHT }
            .mapNotNull { artistName[it.key] }
        val total = languageWeight.values.sum()
        val shares = languageWeight.mapValuesTo(HashMap()) { it.value / total.coerceAtLeast(1f) }
        // A language asked for by name counts even before anything is played in it.
        chosenLanguages.forEach { shares.merge(it, CHOSEN_LANGUAGE_SHARE, ::maxOf) }
        languages = shares.entries.sortedByDescending { it.value }.associate { it.key to it.value }
    }

    /** The languages recommendations keep to; empty when nothing says. */
    val preferredLanguages: Set<CinemaLanguage> =
        languages.filterValues { it >= MIN_LANGUAGE_SHARE }.keys

    fun artistAffinity(song: Song): Float = SongIdentity.artists(song).maxOfOrNull { artists[it] ?: 0f } ?: 0f

    private fun <K> Map<K, Float>.normalisedByMax(): Map<K, Float> {
        val max = values.maxOrNull()?.takeIf { it > 0f } ?: return emptyMap()
        return mapValues { it.value / max }
    }

    companion object {
        private val NONE = SongSignals()
        private val CREDIT_SPLIT = Regex("""\s*[,;&]\s*|\s+(?:x|feat\.?|ft\.?|featuring)\s+""", RegexOption.IGNORE_CASE)
        private const val MIN_HISTORY = 5
        private const val MIN_ARTIST_WEIGHT = 1.2f
        private const val CHOSEN_LANGUAGE_SHARE = 0.3f

        /** Under this share, a language is a stray song rather than a preference. */
        private const val MIN_LANGUAGE_SHARE = 0.08f

        /** Night, morning, afternoon, evening: 0..3. */
        fun quarterOf(hour: Int): Int = (hour.coerceIn(0, 23)) / 6
    }
}

/** What AutoMix has measured of a track on this phone. */
data class MeasuredSound(
    val bpm: Double,
    /** How far the tempo can be trusted, 0..1. */
    val confidence: Double,
    /** How likely the track is sung, 0..1, or null when not measured. */
    val vocals: Double? = null,
)

/** A song that might be of a mood, and who says so. */
data class MoodCandidate(
    val song: Song,
    /** YouTube Music's own playlists for the mood that hold it. */
    val editorial: Int = 0,
    /** Mood playlists found by searching that hold it. */
    val community: Int = 0,
    /** Languages named by the playlists it came from. */
    val playlistLanguages: Set<CinemaLanguage> = emptySet(),
    /** Whether it is also held as a song of a mood that sounds like the opposite. */
    val inOppositeMood: Boolean = false,
    val sound: MeasuredSound? = null,
)

/** One recommendation: the song, how sure the mood is and how much it is the listener's. */
data class MoodPick(val song: Song, val moodConfidence: Float, val score: Float, val familiar: Boolean)

/**
 * Picks and orders a listener's songs for a mood.
 *
 * Two steps that never mix. First the mood: a song is out unless there is
 * enough evidence it fits, however much it is loved. Then the listener: what
 * is left is ordered by [score], out of 1, minus what skipping costs.
 *
 * Pure and deterministic — no clock, disk or network — so the same history and
 * the same candidates always give the same page.
 */
object MoodEngine {

    /** How many songs in a row [blend] and [spaceArtists] keep varied. */
    private const val RUN = 5
    const val MAX_SONGS = 100

    /** Below this, there isn't enough to call a song the mood's. */
    const val MIN_CONFIDENCE = 0.5f

    private const val MIN_LENGTH_MS = 45_000L

    /** Longer than this is a jukebox or a full album in one upload. */
    private const val MAX_LENGTH_MS = 12 * 60_000L

    // The score's six parts. They add up to 1.
    const val WEIGHT_REPLAY = 0.30f
    const val WEIGHT_COMPLETION = 0.20f
    const val WEIGHT_ARTIST = 0.15f
    const val WEIGHT_SAVED = 0.15f
    const val WEIGHT_LANGUAGE_GENRE = 0.10f
    const val WEIGHT_RECENT = 0.10f

    private const val VIDEO_WAIT = 1f

    /** The most that skipping a song every time takes off it. */
    private const val SKIP_PENALTY = 0.45f

    fun recommend(
        mood: TopPickMood,
        candidates: List<MoodCandidate>,
        taste: TasteProfile,
        limit: Int = MAX_SONGS,
    ): List<MoodPick> {
        // How much of the mood each artist makes up: somebody who fills the
        // mood's playlists probably fits it elsewhere too.
        val artistCounts = HashMap<String, Int>()
        candidates.forEach { candidate ->
            if (candidate.editorial + candidate.community > 0) {
                SongIdentity.artists(candidate.song).forEach { artistCounts.merge(it, 1, Int::plus) }
            }
        }
        val picks = candidates.mapNotNull { candidate ->
            val song = candidate.song
            val signals = taste.signals(song)
            if (!playable(song) || taste.isDisliked(song)) return@mapNotNull null
            if (SongIdentity.versionRank(song.title) == 3 && signals.plays == 0) return@mapNotNull null
            val confidence = moodConfidence(mood, candidate, taste, artistCounts)
            if (confidence < MIN_CONFIDENCE) return@mapNotNull null
            if (!signals.familiar && !relevant(mood, candidate, taste)) return@mapNotNull null
            // A music video nobody here has played waits behind every song: its
            // title and picture are the video's, not the song's.
            val wait = if (song.isVideo && !signals.familiar) VIDEO_WAIT else 0f
            MoodPick(song, confidence, score(candidate, taste) + 0.05f * confidence - wait, signals.familiar)
        }
        val ordered = withoutRepeats(picks, taste)
            .sortedWith(compareByDescending<MoodPick> { it.score }.thenBy { it.song.videoId })
        return spaceArtists(blend(ordered)).take(limit)
    }

    /**
     * [fresh] after [shown], without moving anything already on the page: what
     * arrives while a page is open goes on the end of it.
     */
    fun append(shown: List<Song>, fresh: List<Song>): List<Song> {
        val index = SongIndex(shown.map { it to true })
        return shown + fresh.filter { index[it] == null }
    }

    private fun playable(song: Song): Boolean {
        if (song.videoId.isBlank() || song.title.isBlank()) return false
        val length = song.durationMillis()
        return length <= 0L || length in MIN_LENGTH_MS..MAX_LENGTH_MS
    }

    // ── The mood ────────────────────────────────────────────────────────────

    internal fun moodConfidence(
        mood: TopPickMood,
        candidate: MoodCandidate,
        taste: TasteProfile,
        artistCounts: Map<String, Int> = emptyMap(),
    ): Float {
        val rule = mood.feel.rule
        val song = candidate.song
        // Each playlist is another person's say that the song fits; ones YouTube
        // Music's editors made say it louder.
        var missed = 1f
        repeat(candidate.editorial.coerceAtMost(4)) { missed *= 0.3f }
        repeat(candidate.community.coerceAtMost(4)) { missed *= 0.45f }
        val listed = 1f - missed

        val genre = genreFit(rule, taste.genresOf(song.artist.substringBefore(",").substringBefore(" & ").trim()))
        val sound = soundFit(rule, candidate.sound)
        val title = (song.title + " " + song.albumName.orEmpty()).lowercase().let { text ->
            when {
                rule.titleAgainst.any { it.asWordIn(text) } -> -1f
                rule.titleFor.any { it.asWordIn(text) } -> 1f
                else -> 0f
            }
        }
        val artist = if (SongIdentity.artists(song).any { (artistCounts[it] ?: 0) >= 3 }) 1f else 0f
        // A song in none of the mood's playlists needs its genre and its sound to
        // agree. Its title alone can never carry it over the line.
        val scale = if (listed > 0f) 0.5f else 1f
        var confidence = listed + scale * (0.3f * genre + 0.3f * sound + 0.1f * artist) + 0.1f * title

        if (title < 0f) confidence -= 0.1f
        if (candidate.inOppositeMood) confidence -= 0.3f
        val signals = taste.signals(song)
        // Heard through, or skipped, on this mood's own page: the listener's own
        // verdict on whether it fits.
        confidence += 0.15f * (signals.finishedIn[mood] ?: 0).coerceAtMost(2)
        confidence -= 0.2f * (signals.skippedIn[mood] ?: 0).coerceAtMost(3)
        return confidence.coerceIn(0f, 1f)
    }

    private fun String.asWordIn(text: String): Boolean {
        var from = text.indexOf(this)
        while (from >= 0) {
            val end = from + length
            val opens = from == 0 || !text[from - 1].isLetterOrDigit()
            val closes = end == text.length || !text[end].isLetterOrDigit()
            if (opens && closes) return true
            from = text.indexOf(this, from + 1)
        }
        return false
    }

    private fun genreFit(rule: MoodRule, genres: List<String>): Float {
        val lower = genres.map { it.lowercase() }
        return when {
            lower.any { it in rule.genresFor } && lower.none { it in rule.genresAgainst } -> 1f
            lower.any { it in rule.genresAgainst } && lower.none { it in rule.genresFor } -> -1f
            else -> 0f
        }
    }

    /** -1..1: how a measured tempo, and whether it is sung, sit with the mood. */
    private fun soundFit(rule: MoodRule, sound: MeasuredSound?): Float {
        sound ?: return 0f
        val tempo = rule.tempo?.takeIf { sound.bpm > 0 }?.let { range ->
            // A beat tracker can count a song at half or twice its tempo, so a
            // near miss that would fit counted the other way is no evidence.
            val exact = sound.bpm in range
            val counted = sound.bpm / 2 in range || sound.bpm * 2 in range
            (if (exact) 1f else if (counted) 0f else -1f) * sound.confidence.toFloat().coerceIn(0f, 1f)
        } ?: 0f
        val voice = sound.vocals?.takeIf { rule.prefersInstrumental }?.let { (0.5 - it).toFloat() * 2f } ?: return tempo
        return ((tempo + voice) / 2f).coerceIn(-1f, 1f)
    }

    // ── The listener ────────────────────────────────────────────────────────

    /**
     * Whether a song never heard before is worth offering: it has to share a
     * language or an artist with what is listened to. Nothing is offered for
     * being popular. Until there is a taste to share, the mood is enough.
     */
    private fun relevant(mood: TopPickMood, candidate: MoodCandidate, taste: TasteProfile): Boolean {
        if (taste.artistAffinity(candidate.song) >= 0.1f) return true
        val preferred = taste.preferredLanguages
        if (preferred.isEmpty()) return taste.isEmpty || genreShared(candidate.song, taste)
        val languages = languagesOf(candidate)
        if (languages.any { it in preferred }) return true
        // Music without words is in nobody's language.
        return languages.isEmpty() && mood.feel.rule.prefersInstrumental
    }

    private fun genreShared(song: Song, taste: TasteProfile): Boolean =
        taste.genres.isEmpty() ||
            taste.genresOf(song.artist.substringBefore(",").trim()).any { (taste.genres[it.lowercase()] ?: 0f) >= 0.1f }

    private fun languagesOf(candidate: MoodCandidate): Set<CinemaLanguage> {
        val own = SongLanguage.of(candidate.song)
        if (own.isEmpty()) return candidate.playlistLanguages
        // A composer of three languages, on a Telugu playlist: Telugu.
        return (own intersect candidate.playlistLanguages).ifEmpty { own }
    }

    /** How much a song is this listener's, 0..1, before [SKIP_PENALTY]. */
    internal fun score(candidate: MoodCandidate, taste: TasteProfile): Float {
        val song = candidate.song
        val signals = taste.signals(song)
        val replay = if (taste.maxPlays > 0) ln(1f + signals.plays) / ln(1f + taste.maxPlays) else 0f
        val completion = signals.completion ?: if (signals.plays > 0) 0.6f else 0f
        val artist = taste.artistAffinity(song)
        val saved = when {
            signals.liked && signals.saves > 0 -> 1f
            signals.liked -> 0.9f
            signals.saves > 1 -> 0.8f
            signals.saves == 1 -> 0.65f
            else -> 0f
        }
        val topLanguage = taste.languages.values.maxOrNull() ?: 0f
        val language = if (topLanguage > 0f) {
            (languagesOf(candidate).maxOfOrNull { taste.languages[it] ?: 0f } ?: 0f) / topLanguage
        } else {
            0f
        }
        val genre = taste.genresOf(song.artist.substringBefore(",").trim())
            .maxOfOrNull { taste.genres[it.lowercase()] ?: 0f }
        val languageGenre = if (genre == null) language else 0.6f * language + 0.4f * genre
        val sum = WEIGHT_REPLAY * replay +
            WEIGHT_COMPLETION * completion +
            WEIGHT_ARTIST * artist +
            WEIGHT_SAVED * saved +
            WEIGHT_LANGUAGE_GENRE * languageGenre +
            WEIGHT_RECENT * recent(signals, taste)
        // One skip is a mood; skipping it most times is an answer. The penalty
        // comes in over the first three.
        val skipRate = signals.skips.toFloat() / maxOf(signals.starts, signals.skips, 1)
        return sum - SKIP_PENALTY * skipRate * minOf(signals.skips, 3) / 3f
    }

    /** Played lately, and at this time of day. */
    private fun recent(signals: SongSignals, taste: TasteProfile): Float {
        if (signals.lastPlayed <= 0L) return 0f
        val days = (taste.now - signals.lastPlayed).coerceAtLeast(0L) / 86_400_000f
        val recency = exp(-days / 20f)
        val total = signals.quarters.sum()
        if (total == 0) return recency
        return 0.7f * recency + 0.3f * (signals.quarters.getOrElse(taste.quarter) { 0 }.toFloat() / total)
    }

    // ── The page ────────────────────────────────────────────────────────────

    /** One row per song: the version played most, else the song itself over versions of it. */
    private fun withoutRepeats(picks: List<MoodPick>, taste: TasteProfile): List<MoodPick> {
        val preferred = picks.sortedWith(
            compareBy<MoodPick> { SongIdentity.versionRank(it.song.title) }
                .thenBy { it.song.isVideo }
                .thenByDescending { it.score },
        ).let { sorted ->
            // The exact row somebody plays beats the plain one they never do.
            val (played, rest) = sorted.partition { it.song.videoId in taste.playedIds }
            played.sortedByDescending { it.score } + rest
        }
        val byTitle = HashMap<String, MutableList<MoodPick>>()
        return preferred.filter { pick ->
            val same = byTitle.getOrPut(SongIdentity.baseTitle(pick.song.title)) { ArrayList(1) }
            if (same.any { SongIdentity.same(it.song, pick.song) }) false else same.add(pick)
        }
    }

    /**
     * Three songs the listener knows, then two they don't, while there are both:
     * a page of only favourites is a playlist they already have, and one of
     * only discoveries isn't theirs.
     */
    private fun blend(ordered: List<MoodPick>): List<MoodPick> {
        val (known, fresh) = ordered.partition { it.familiar }
        if (known.isEmpty() || fresh.isEmpty()) return ordered
        val familiar = ArrayDeque(known)
        val discoveries = ArrayDeque(fresh)
        return buildList(ordered.size) {
            while (familiar.isNotEmpty() || discoveries.isNotEmpty()) {
                val wantsKnown = size % RUN != 2 && size % RUN != 4
                val from = if ((wantsKnown && familiar.isNotEmpty()) || discoveries.isEmpty()) familiar else discoveries
                add(from.removeFirst())
            }
        }
    }

    /**
     * At most two songs by one artist in every five, and never back to back, as
     * long as somebody else is near enough in the order to stand in.
     */
    private fun spaceArtists(ordered: List<MoodPick>): List<MoodPick> {
        val waiting = ArrayList(ordered)
        val placed = ArrayList<MoodPick>(ordered.size)
        val leads = HashMap<String, String>()
        fun lead(pick: MoodPick) = leads.getOrPut(pick.song.videoId) { SongIdentity.leadArtist(pick.song) }
        while (waiting.isNotEmpty()) {
            val run = placed.subList(placed.size - placed.size % RUN, placed.size)
            val next = (0 until minOf(waiting.size, LOOK_AHEAD)).firstOrNull { at ->
                val artist = lead(waiting[at])
                artist.isEmpty() || (
                    run.count { lead(it) == artist } < 2 && placed.lastOrNull()?.let(::lead) != artist
                    )
            } ?: 0
            placed += waiting.removeAt(next)
        }
        return placed
    }

    private const val LOOK_AHEAD = 20
}
