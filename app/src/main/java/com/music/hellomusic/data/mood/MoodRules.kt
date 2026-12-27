package com.music.hellomusic.data.mood

import com.music.hellomusic.data.model.TopPickMood

/** The sound a mood asks for. Several of Find Your Mood's tiles ask for the same one. */
enum class MoodFeel { UPBEAT, WORKOUT, PARTY, HAPPY, CALM, SLEEP, FOCUS, SAD, HEARTBREAK, ROMANCE }

val TopPickMood.feel: MoodFeel
    get() = when (this) {
        TopPickMood.ENERGY, TopPickMood.MOTIVATION, TopPickMood.SPORTS, TopPickMood.GAMING -> MoodFeel.UPBEAT
        TopPickMood.FITNESS, TopPickMood.OUTDOORS -> MoodFeel.WORKOUT
        TopPickMood.PARTY, TopPickMood.SOCIAL, TopPickMood.WEEKEND -> MoodFeel.PARTY
        TopPickMood.FEEL_GOOD, TopPickMood.MORNING, TopPickMood.SUMMERTIME, TopPickMood.HOLIDAY,
        TopPickMood.COMMUTING,
        -> MoodFeel.HAPPY
        TopPickMood.RELAX, TopPickMood.CHILL, TopPickMood.ALONE_TIME, TopPickMood.EVENING, TopPickMood.HOME,
        TopPickMood.AFTER_HOURS, TopPickMood.EATING_COOKING, TopPickMood.WELLBEING,
        -> MoodFeel.CALM
        TopPickMood.SLEEP -> MoodFeel.SLEEP
        TopPickMood.FOCUS, TopPickMood.WORK -> MoodFeel.FOCUS
        TopPickMood.FEELING_BLUE -> MoodFeel.SAD
        TopPickMood.HEARTBREAK -> MoodFeel.HEARTBREAK
        TopPickMood.LOVE -> MoodFeel.ROMANCE
    }

/**
 * How a feel is recognised.
 *
 * The strongest evidence is a song sitting in playlists people made *for* the
 * mood: YouTube Music's own mood pages, and playlists found by searching for
 * the mood in the listener's languages and by their artists. [playlistWords]
 * and [playlistConflicts] decide which of those searches' playlists really are
 * about the mood. The rest here is supporting evidence: neither YouTube Music
 * nor JioSaavn states a tempo or an energy for a song, so those are only known
 * for tracks AutoMix has measured on this phone.
 */
class MoodRule(
    /** Completes "Telugu … songs" and "Anirudh Ravichander … songs". */
    val searchWord: String,
    val playlistWords: List<String>,
    val playlistConflicts: List<String>,
    /** Artist genres, as [com.music.hellomusic.data.stats.ArtistFacts] spells them, lowercased. */
    val genresFor: Set<String>,
    val genresAgainst: Set<String>,
    val titleFor: List<String>,
    val titleAgainst: List<String>,
    /** The tempo the feel sits at, or null where tempo says nothing about it. */
    val tempo: ClosedFloatingPointRange<Double>? = null,
    /** Whether a track without singing suits it better. */
    val prefersInstrumental: Boolean = false,
    /** Feels a song of this one is very unlikely to also have. */
    val opposites: Set<MoodFeel> = emptySet(),
)

private val LOUD_WORDS = listOf("dance", "party", "dj", "mass", "remix", "workout", "gym", "beat", "item song", "folk dance")
private val SOFT_WORDS = listOf("sad", "sleep", "lofi", "lo-fi", "lullab", "relax", "calm", "slow", "soothing", "meditat", "peaceful")
private val LOUD_GENRES = setOf("metal", "heavy metal", "death metal", "black metal", "thrash metal", "metalcore", "hardcore", "punk", "punk rock", "techno", "dubstep", "drum & bass", "edm", "trance", "trap", "drill", "phonk", "hard rock", "hyperpop", "grime")
private val SOFT_GENRES = setOf("ambient", "classical", "lo-fi", "acoustic", "chillout", "downtempo", "folk", "singer-songwriter", "bossa nova", "jazz", "instrumental", "soul", "dream pop", "ghazal", "sufi")
private val DANCE_GENRES = setOf("edm", "house", "electronic", "disco", "techno", "trance", "dancehall", "reggaeton", "funk", "bhangra", "afrobeats", "hip-hop", "latin")
private val LOUD_TITLES = listOf("remix", "dj", "mass", "party", "dance mix", "club mix", "bass boosted", "teaser", "anthem")
private val SOFT_TITLES = listOf("unplugged", "acoustic", "lofi", "lo-fi", "lullaby", "reprise", "piano", "slowed", "sleep")

val MoodFeel.rule: MoodRule
    get() = RULES.getValue(this)

private val RULES: Map<MoodFeel, MoodRule> = mapOf(
    MoodFeel.UPBEAT to MoodRule(
        searchWord = "energetic",
        playlistWords = listOf("energ", "mass", "power", "motivat", "pump", "high voltage", "beast", "adrenaline", "goosebump", "upbeat", "anthem", "workout", "gym"),
        playlistConflicts = SOFT_WORDS,
        genresFor = LOUD_GENRES + DANCE_GENRES + setOf("rock", "rap", "alternative rock"),
        genresAgainst = SOFT_GENRES - setOf("folk", "soul"),
        titleFor = LOUD_TITLES,
        titleAgainst = SOFT_TITLES,
        tempo = 110.0..185.0,
        opposites = setOf(MoodFeel.SLEEP, MoodFeel.CALM, MoodFeel.SAD),
    ),
    MoodFeel.WORKOUT to MoodRule(
        searchWord = "workout",
        playlistWords = listOf("workout", "gym", "fitness", "running", "cardio", "motivat", "mass", "energ", "beast", "pump", "power"),
        playlistConflicts = SOFT_WORDS,
        genresFor = LOUD_GENRES + DANCE_GENRES + setOf("rock", "rap"),
        genresAgainst = SOFT_GENRES,
        titleFor = LOUD_TITLES,
        titleAgainst = SOFT_TITLES,
        tempo = 118.0..185.0,
        opposites = setOf(MoodFeel.SLEEP, MoodFeel.CALM, MoodFeel.SAD, MoodFeel.HEARTBREAK),
    ),
    MoodFeel.PARTY to MoodRule(
        searchWord = "party",
        playlistWords = listOf("party", "dance", "dj", "club", "celebrat", "item song", "wedding", "sangeet", "mass", "teenmaar", "dappankuthu", "kuthu", "bangers"),
        playlistConflicts = SOFT_WORDS,
        genresFor = DANCE_GENRES + setOf("pop", "rap", "trap"),
        genresAgainst = SOFT_GENRES,
        titleFor = LOUD_TITLES,
        titleAgainst = SOFT_TITLES,
        tempo = 98.0..160.0,
        opposites = setOf(MoodFeel.SLEEP, MoodFeel.CALM, MoodFeel.SAD, MoodFeel.HEARTBREAK, MoodFeel.FOCUS),
    ),
    MoodFeel.HAPPY to MoodRule(
        searchWord = "feel good",
        playlistWords = listOf("feel good", "feel-good", "feelgood", "happy", "cheer", "morning", "sunny", "summer", "road trip", "long drive", "driving", "travel", "joy", "fresh", "pleasant", "upbeat"),
        playlistConflicts = listOf("sad", "breakup", "heartbreak", "sleep", "emotional", "cry", "pain"),
        genresFor = setOf("pop", "funk", "disco", "indie pop", "soul", "motown", "reggae", "latin", "afrobeats", "synthpop"),
        genresAgainst = setOf("ambient", "doom metal", "black metal", "death metal", "emo", "gothic"),
        titleFor = emptyList(),
        titleAgainst = listOf("sad", "slowed", "sleep"),
        tempo = 90.0..150.0,
        opposites = setOf(MoodFeel.SAD, MoodFeel.HEARTBREAK, MoodFeel.SLEEP),
    ),
    MoodFeel.CALM to MoodRule(
        searchWord = "relaxing",
        playlistWords = listOf("relax", "calm", "soothing", "peace", "melody", "melodies", "melodious", "slow", "soft", "chill", "lofi", "lo-fi", "pleasant", "soulful", "unwind", "acoustic", "unplugged", "mellow", "stress", "evening", "laid"),
        playlistConflicts = LOUD_WORDS + listOf("energ", "breakup", "sad"),
        genresFor = SOFT_GENRES + setOf("r&b"),
        genresAgainst = LOUD_GENRES,
        titleFor = SOFT_TITLES,
        titleAgainst = LOUD_TITLES,
        tempo = 55.0..112.0,
        opposites = setOf(MoodFeel.PARTY, MoodFeel.WORKOUT, MoodFeel.UPBEAT),
    ),
    MoodFeel.SLEEP to MoodRule(
        searchWord = "sleep",
        playlistWords = listOf("sleep", "lullab", "night", "bedtime", "soothing", "calm", "peace", "soft", "slow", "meditat", "deep relax", "lofi", "lo-fi"),
        playlistConflicts = LOUD_WORDS + listOf("energ", "nightclub", "night out", "sad", "breakup", "drive"),
        genresFor = setOf("ambient", "classical", "lo-fi", "acoustic", "chillout", "downtempo", "instrumental"),
        genresAgainst = LOUD_GENRES + setOf("hip-hop", "rap", "rock", "house", "electronic"),
        titleFor = SOFT_TITLES,
        titleAgainst = LOUD_TITLES,
        tempo = 45.0..95.0,
        prefersInstrumental = true,
        opposites = setOf(MoodFeel.PARTY, MoodFeel.WORKOUT, MoodFeel.UPBEAT, MoodFeel.HAPPY),
    ),
    MoodFeel.FOCUS to MoodRule(
        searchWord = "focus instrumental",
        playlistWords = listOf("focus", "study", "concentrat", "instrumental", "bgm", "work", "reading", "lofi", "lo-fi", "flute", "piano", "veena", "violin", "ambient", "background music", "theme"),
        playlistConflicts = listOf("workout", "party", "dance", "dj", "mass", "remix", "sad", "breakup"),
        genresFor = setOf("ambient", "classical", "lo-fi", "instrumental", "chillout", "downtempo", "post-rock", "soundtrack", "jazz"),
        genresAgainst = LOUD_GENRES + setOf("hip-hop", "rap"),
        titleFor = listOf("instrumental", "theme", "bgm", "piano", "lofi", "lo-fi", "score", "flute", "violin", "veena"),
        titleAgainst = LOUD_TITLES,
        tempo = 55.0..125.0,
        prefersInstrumental = true,
        opposites = setOf(MoodFeel.PARTY),
    ),
    MoodFeel.SAD to MoodRule(
        searchWord = "sad",
        playlistWords = listOf("sad", "emotional", "melanchol", "cry", "tears", "lonely", "pain", "heart touching", "breakup", "heartbreak", "feel", "blue"),
        playlistConflicts = listOf("feel good", "feel-good", "happy", "party", "dance", "dj", "mass", "remix", "workout", "gym"),
        genresFor = setOf("singer-songwriter", "acoustic", "emo", "blues", "soul", "dream pop", "ghazal", "sufi", "folk"),
        genresAgainst = LOUD_GENRES + setOf("disco", "house", "funk"),
        titleFor = listOf("sad", "reprise", "unplugged", "pathos"),
        titleAgainst = LOUD_TITLES,
        tempo = 50.0..115.0,
        opposites = setOf(MoodFeel.PARTY, MoodFeel.WORKOUT, MoodFeel.HAPPY, MoodFeel.UPBEAT),
    ),
    MoodFeel.HEARTBREAK to MoodRule(
        searchWord = "breakup",
        playlistWords = listOf("breakup", "break up", "break-up", "heartbreak", "broken", "love failure", "sad", "pain", "cry", "emotional"),
        playlistConflicts = listOf("happy", "party", "dance", "dj", "mass", "remix", "workout", "gym", "feel good"),
        genresFor = setOf("singer-songwriter", "acoustic", "emo", "blues", "soul", "r&b", "ghazal"),
        genresAgainst = LOUD_GENRES + setOf("disco", "house", "funk"),
        titleFor = listOf("sad", "reprise", "breakup", "unplugged"),
        titleAgainst = LOUD_TITLES,
        tempo = 50.0..120.0,
        opposites = setOf(MoodFeel.PARTY, MoodFeel.WORKOUT, MoodFeel.HAPPY),
    ),
    MoodFeel.ROMANCE to MoodRule(
        searchWord = "romantic",
        playlistWords = listOf("romantic", "romance", "love", "valentine", "duet", "date night", "couple"),
        playlistConflicts = listOf("breakup", "break up", "love failure", "heartbreak", "sad", "party", "dj", "mass", "workout"),
        genresFor = setOf("r&b", "soul", "acoustic", "singer-songwriter", "bossa nova", "ghazal", "sufi"),
        genresAgainst = LOUD_GENRES,
        titleFor = listOf("unplugged", "acoustic", "reprise"),
        titleAgainst = LOUD_TITLES,
        tempo = 55.0..125.0,
        opposites = setOf(MoodFeel.WORKOUT, MoodFeel.HEARTBREAK),
    ),
)

/** Whether [this], a playlist's title, says it was put together for the mood. */
fun MoodRule.fitsPlaylist(title: String): Boolean {
    val text = title.lowercase()
    return playlistWords.any { it in text } && playlistConflicts.none { it in text }
}
