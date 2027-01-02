package com.music.hellomusic.ui.tv.mix

import androidx.compose.runtime.Immutable
import com.music.hellomusic.data.TopPicks
import com.music.hellomusic.data.model.KeyedMix
import com.music.hellomusic.data.model.Song
import com.music.hellomusic.data.model.TopPick
import com.music.hellomusic.data.model.TopPickKind
import com.music.hellomusic.data.model.TopPickMood
import com.music.hellomusic.data.stats.ListeningStats
import com.music.hellomusic.data.stats.ReplayPeriod
import java.time.LocalDate
import kotlin.random.Random

/** The Made For You playlists the TV puts together, each from something the listener really did. */
enum class TvMixKind(val title: String, val description: String) {
    FAVORITES("Favorites Mix", "The songs you’ve loved, in a new order every day."),
    GET_UP("Get Up! Mix", "Upbeat songs to get you moving, steered by the music around you."),
    CHILL("Chill Mix", "Songs to help you unwind, whenever you need to."),
    DISCOVERY("Discovery Mix", "Music you haven’t played yet, chosen from what you have."),
    REPLAY("Replay Mix", "The songs you’ve played most this year on Hello Music."),
    AUTOMIX("AutoMix", "Your station with AutoMix on: each song blended into the next, beat to beat."),
}

/**
 * One of those playlists, and where its songs come from. Only made when its source
 * exists — no liked songs, no Favorites Mix — so a card never opens on nothing it
 * could have known about.
 */
@Immutable
class TvMix(
    val kind: TvMixKind,
    /** Covers from the source, for art that takes its colour from them. */
    val covers: List<String> = emptyList(),
    private val source: suspend () -> List<Song>,
) {
    val title: String get() = kind.title
    suspend fun load(): Result<List<Song>> = runCatching { source().distinctBy { it.videoId } }
}

/** Everything available to build Made For You from, gathered by the caller from the app's own state. */
class TvMixSources(
    val signedIn: Boolean,
    val likedSongs: List<Song>,
    val picks: List<TopPick>,
    val yearSongs: List<Song>,
)

internal fun buildTvMixes(from: TvMixSources, today: LocalDate = LocalDate.now()): List<TvMix> = buildList {
    val hints = from.picks.firstOrNull { it.kind == TopPickKind.MOOD }?.hints
    fun mood(mood: TopPickMood): suspend () -> List<Song> = {
        TopPicks.queue(if (hints != null) TopPicks.moodStation(mood, hints) else TopPicks.moodStation(mood)).getOrThrow()
    }
    if (from.likedSongs.size >= 5) {
        add(
            TvMix(TvMixKind.FAVORITES, from.likedSongs.mapNotNull { it.thumbnailUrl }.take(4)) {
                from.likedSongs.shuffled(Random(today.toEpochDay())).take(50)
            },
        )
    }
    add(TvMix(TvMixKind.GET_UP, source = mood(TopPickMood.ENERGY)))
    add(TvMix(TvMixKind.CHILL, source = mood(TopPickMood.CHILL)))
    from.picks.firstOrNull { it.kind == TopPickKind.DISCOVERY_STATION }?.let { pick ->
        add(TvMix(TvMixKind.DISCOVERY, pick.images) { TopPicks.queue(pick).getOrThrow() })
    }
    if (from.yearSongs.size >= 5) {
        add(TvMix(TvMixKind.REPLAY, from.yearSongs.mapNotNull { it.thumbnailUrl }.take(4)) { from.yearSongs })
    }
    val station = from.picks.firstOrNull { it.kind == TopPickKind.PERSONAL_STATION }
        ?: from.picks.firstOrNull { it.kind == TopPickKind.ARTIST_AND_SIMILAR }
    if (station != null) {
        add(TvMix(TvMixKind.AUTOMIX, station.images + from.picks.flatMap { it.images }) { TopPicks.queue(station).getOrThrow() })
    }
}

/** This year's most played, from the listening history kept on this device. */
internal suspend fun mostPlayedThisYear(): List<Song> =
    runCatching { ListeningStats.summary(ReplayPeriod.THIS_YEAR).songs.map { it.song }.take(50) }.getOrDefault(emptyList())

/** YouTube Music's own mixes the TV doesn't already have a card for. */
internal fun List<KeyedMix>.besides(mixes: List<TvMix>): List<KeyedMix> {
    val kinds = mixes.map { it.kind }.toSet()
    return filterNot { mix ->
        (TvMixKind.DISCOVERY in kinds && mix.englishTitle.contains("Discover", ignoreCase = true)) ||
            (TvMixKind.REPLAY in kinds && mix.englishTitle.contains("Replay", ignoreCase = true))
    }
}
