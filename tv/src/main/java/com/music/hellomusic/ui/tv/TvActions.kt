package com.music.hellomusic.ui.tv

import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalContext
import androidx.media3.session.MediaController
import com.music.hellomusic.R
import com.music.hellomusic.data.TopPicks
import com.music.hellomusic.data.model.PlaybackSourceType
import com.music.hellomusic.data.model.ShelfItem
import com.music.hellomusic.data.model.Song
import com.music.hellomusic.data.model.TopPick
import com.music.hellomusic.data.model.TopPickKind
import com.music.hellomusic.data.model.TopPickMood
import com.music.hellomusic.playback.MusicOnlyPlayback
import com.music.hellomusic.playback.beginRadioQueue
import com.music.hellomusic.playback.commitRadioQueue
import com.music.hellomusic.playback.playSongs
import com.music.hellomusic.ui.tv.mix.TvMix
import com.music.hellomusic.ui.tv.screens.openShelfItem
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** What the pages can ask for. Playback itself stays with the app's own [MediaController] helpers. */
interface TvActions {
    fun openDetail(browseId: String, title: String, subtitle: String, thumbnailUrl: String?)
    fun openMix(mix: TvMix)
    fun openNowPlaying()

    /** Plays a video chosen as one, with the player opening on its picture. */
    fun playVideo(song: Song)

    /** Replaces the queue with [songs], starting at [index]; [source] names what's playing them. */
    fun play(songs: List<Song>, index: Int = 0, source: String? = null)

    /** Starts a station — a mood, an artist's mix — and lets AutoPlay carry it on. */
    fun playStation(pick: TopPick, label: String)
    fun songMenu(song: Song)

    fun openPick(pick: TopPick, label: String) {
        val browseId = pick.browseId
        if (pick.kind == TopPickKind.LATEST_RELEASE && browseId != null) {
            openDetail(browseId, pick.title, pick.artistName.orEmpty(), pick.images.firstOrNull())
        } else {
            playStation(pick, label)
        }
    }

    /** Opens or plays [item]; [asVideo] when it was on a shelf of videos. */
    fun openItem(item: ShelfItem, asVideo: Boolean = false) = openShelfItem(
        item = item,
        onPlaySong = { if (asVideo) playVideo(it.copy(isVideo = true)) else play(listOf(it)) },
        onNavigateToDetail = { id, title, subtitle, thumb, _ -> openDetail(id, title, subtitle, thumb) },
    )
}

val LocalTvActions = staticCompositionLocalOf<TvActions> { error("No TvActions") }

@Composable
internal fun rememberTvActions(
    controller: MediaController?,
    openDetail: TvOpenDetail,
    openMix: (TvMix) -> Unit,
    openNowPlaying: (video: String?) -> Unit,
    songMenu: (Song) -> Unit,
): TvActions {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val player = rememberUpdatedState(controller)
    val detail = rememberUpdatedState(openDetail)
    val mix = rememberUpdatedState(openMix)
    val nowPlaying = rememberUpdatedState(openNowPlaying)
    val menu = rememberUpdatedState(songMenu)
    return remember(scope) {
        MediaTvActions(
            scope = scope,
            controller = { player.value },
            onOpenDetail = { id, title, subtitle, thumb ->
                detail.value(id, title, subtitle, thumb, com.music.hellomusic.ui.tv.screens.browseTypeOf(id))
            },
            onOpenMix = { mix.value(it) },
            onOpenNowPlaying = { nowPlaying.value(it) },
            onSongMenu = { menu.value(it) },
            onStationFailed = { Toast.makeText(context, R.string.couldnt_load_tracks, Toast.LENGTH_SHORT).show() },
        )
    }
}

@Stable
private class MediaTvActions(
    private val scope: CoroutineScope,
    private val controller: () -> MediaController?,
    private val onOpenDetail: (String, String, String, String?) -> Unit,
    private val onOpenMix: (TvMix) -> Unit,
    private val onOpenNowPlaying: (video: String?) -> Unit,
    private val onSongMenu: (Song) -> Unit,
    private val onStationFailed: () -> Unit,
) : TvActions {
    /** The one request to play in flight: a later choice replaces an earlier one still loading. */
    private var request: Job? = null

    override fun openDetail(browseId: String, title: String, subtitle: String, thumbnailUrl: String?) =
        onOpenDetail(browseId, title, subtitle, thumbnailUrl)

    override fun openMix(mix: TvMix) = onOpenMix(mix)
    override fun openNowPlaying() = onOpenNowPlaying(null)
    override fun songMenu(song: Song) = onSongMenu(song)

    override fun play(songs: List<Song>, index: Int, source: String?) {
        if (songs.isEmpty()) return
        val queue = if (source == null) songs else songs.map { it.copy(playbackSource = source) }
        request?.cancel()
        request = scope.launch { controller()?.playSongs(queue, index) }
        onOpenNowPlaying(null)
    }

    override fun playVideo(song: Song) {
        MusicOnlyPlayback.keep(song.videoId)
        request?.cancel()
        request = scope.launch { controller()?.playSongs(listOf(song), 0) }
        onOpenNowPlaying(song.videoId)
    }

    override fun playStation(pick: TopPick, label: String) {
        request?.cancel()
        request = scope.launch {
            // Loaded before the player is touched, so a failed request leaves
            // whatever is playing alone.
            val songs = TopPicks.queue(pick).getOrNull().orEmpty()
            val player = controller()
            if (songs.isEmpty() || player == null) {
                onStationFailed()
                return@launch
            }
            val sourceId = pick.watch?.playlistId ?: pick.mood?.name
            player.beginRadioQueue()
            player.playSongs(
                songs.map {
                    it.copy(
                        radioName = label,
                        playbackSource = label,
                        playbackSourceType = PlaybackSourceType.HOME,
                        playbackSourceId = sourceId,
                    )
                },
                0,
            )
            player.commitRadioQueue()
            onOpenNowPlaying(null)
        }
    }
}

/** What a pick's card says: the small line above it, its title, and the line under that. */
internal data class TvPickText(val category: String, val title: String, val subtitle: String)

internal fun TopPick.tvText(listener: String?): TvPickText {
    val artist = artistName.orEmpty()
    return when (kind) {
        TopPickKind.LATEST_RELEASE -> TvPickText("New Release", title, subtitle.ifBlank { artist })
        TopPickKind.PERSONAL_STATION -> TvPickText(
            "Made For You",
            listener?.substringBefore(' ')?.takeIf { it.isNotBlank() }?.let { "$it’s Station" } ?: "Your Station",
            subtitle,
        )
        TopPickKind.MOOD -> TvPickText("Mood For You", mood?.tvTitle.orEmpty(), "Station")
        TopPickKind.ARTIST_AND_SIMILAR -> TvPickText("Featuring $artist", "$artist & Similar Artists", subtitle)
        TopPickKind.FEATURED_ARTIST -> TvPickText("Featuring $artist", title.ifBlank { artist }, subtitle)
        TopPickKind.NEW_RELEASE_MIX -> TvPickText("New Music", title, subtitle)
        TopPickKind.DISCOVERY_STATION -> TvPickText("Discover", "Discovery Station", subtitle)
        TopPickKind.HELLO_CINEMA -> TvPickText("Hello Cinema", title, subtitle)
    }
}

internal val TopPickMood.tvTitle: String
    get() = when (this) {
        TopPickMood.FEEL_GOOD -> "Feel Good"
        TopPickMood.EATING_COOKING -> "Eating & Cooking"
        else -> name.lowercase().split('_').joinToString(" ") { word -> word.replaceFirstChar(Char::uppercase) }
    }
