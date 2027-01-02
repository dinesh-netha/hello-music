package com.music.hellomusic.ui.screens

import android.content.Context
import android.widget.Toast
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.music.hellomusic.R
import com.music.hellomusic.data.LikeState
import com.music.hellomusic.data.YtMusicRepository
import com.music.hellomusic.data.library.MAX_PINS
import com.music.hellomusic.data.library.PinnedItem
import com.music.hellomusic.data.library.RecentItem
import com.music.hellomusic.data.library.RecentSource
import com.music.hellomusic.data.model.HomeShelf
import com.music.hellomusic.data.model.LibraryPage
import com.music.hellomusic.data.model.LikeStatus
import com.music.hellomusic.data.model.ShelfItem
import com.music.hellomusic.data.settings.AppSettings
import com.music.hellomusic.data.settings.LibraryPins
import com.music.hellomusic.data.settings.LibrarySeen
import com.music.hellomusic.download.Downloads
import com.music.hellomusic.download.SavedCollection
import com.music.hellomusic.sharedui.resources.Res
import com.music.hellomusic.sharedui.resources.spotify_logo
import com.music.hellomusic.ui.icons.SfIcons
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

// The phone's halves of the shared Library page: the places it lists, what is
// kept on the device, and what joined it last.

/** The Hello Moments row, which opens its own overlay rather than a page. */
const val MOMENTS_BROWSE_ID = "local:moments"

/**
 * Every place the phone's Library can open, in the order it first shows them.
 *
 * [LibraryPins] has the listener's own order and what they have hidden; see
 * [arranged]. Those that are only there sometimes (a feed with nothing in it,
 * a service not signed in to) are left out while they lead nowhere.
 */
@Composable
fun libraryCategories(
    shelves: List<HomeShelf>,
    deviceItems: List<ShelfItem>,
    onOpenShelf: (title: String) -> Unit,
    onOpenSongs: () -> Unit,
    onOpenReplay: () -> Unit,
    onOpen: (ShelfItem) -> Unit,
): List<LibraryCategory> {
    val showCacheFolder by AppSettings.showCacheFolder.collectAsStateWithLifecycle()
    val spotifyConnected by AppSettings.spotifySpdcToken.collectAsStateWithLifecycle()

    fun place(browseId: String, title: String, subtitle: String, icon: ImageVector, name: String = title) =
        LibraryCategory(
            id = browseId,
            title = name,
            icon = icon,
            onClick = { onOpen(ShelfItem(title, subtitle, thumbnailUrl = null, videoId = null, browseId = browseId)) },
        )

    @Composable
    fun shelf(title: String, icon: ImageVector) =
        LibraryCategory(title.lowercase(Locale.ROOT), localizeShelfTitle(title), icon, onClick = { onOpenShelf(title) })

    return listOfNotNull(
        shelf(YtMusicRepository.PLAYLISTS_SHELF, SfIcons.PlaylistPlay),
        shelf(YtMusicRepository.ARTISTS_SHELF, SfIcons.Artist),
        shelf(YtMusicRepository.ALBUMS_SHELF, SfIcons.Album),
        LibraryCategory("songs", stringResource(R.string.songs), SfIcons.MusicNote, onClick = onOpenSongs),
        place(
            "local:downloads",
            title = stringResource(R.string.downloads),
            subtitle = stringResource(R.string.downloaded_songs),
            icon = SfIcons.Download,
            name = stringResource(R.string.downloaded_music),
        ),
        place(
            "local:all",
            title = stringResource(R.string.local_music),
            subtitle = stringResource(R.string.audio_files_on_device),
            icon = SfIcons.Folder,
        ),
        // The releases kept on this device whole, and the playlists that live only here.
        LibraryCategory(
            id = ON_DEVICE,
            title = localizeShelfTitle(ON_DEVICE),
            icon = SfIcons.Phone,
            onClick = { onOpenShelf(ON_DEVICE) },
        ).takeIf { deviceItems.isNotEmpty() },
        // Opt-in from Settings → Storage: what the song cache is holding from
        // YouTube and JioSaavn. See [com.music.hellomusic.playback.AudioCache.cachedSongs].
        place(
            CACHE_FOLDER_BROWSE_ID,
            title = stringResource(R.string.cached_songs),
            subtitle = stringResource(R.string.cached_songs_subtitle),
            icon = SfIcons.Storage,
        ).takeIf { showCacheFolder },
        // Only while signed in to Spotify in Settings → Accounts; it opens that
        // account's playlists rather than a browse page.
        place(
            SPOTIFY_BROWSE_ID,
            title = stringResource(R.string.spotify),
            subtitle = stringResource(R.string.spotify_library_subtitle),
            icon = SfIcons.Cloud,
        ).takeIf { spotifyConnected.isNotBlank() }?.copy(logo = Res.drawable.spotify_logo),
        shelf(YtMusicRepository.SUBSCRIPTIONS_SHELF, SfIcons.Groups)
            .takeIf { shelves.any { it.title == YtMusicRepository.SUBSCRIPTIONS_SHELF } },
        shelf(YtMusicRepository.PODCASTS_SHELF, SfIcons.Radio)
            .takeIf { shelves.any { it.title == YtMusicRepository.PODCASTS_SHELF } },
        place(MOMENTS_BROWSE_ID, title = "Hello Moments", subtitle = "", icon = SfIcons.Star),
        LibraryCategory("replay", stringResource(R.string.replay), SfIcons.BarChart, onClick = onOpenReplay),
    )
}

/** The id and shelf name of the "On Device" category. */
const val ON_DEVICE = "On Device"

/** In [order], with anything it doesn't mention after, as it came. */
fun List<LibraryCategory>.arranged(order: List<String>): List<LibraryCategory> =
    if (order.isEmpty()) this else sortedBy { order.indexOf(it.id).let { at -> if (at < 0) Int.MAX_VALUE else at } }

/**
 * What the Recently Added grid shows, newest first; null until it is worked
 * out the first time. See [LibrarySeen] for how the app knows.
 */
@Composable
fun rememberRecentlyAdded(listener: String, library: LibraryPage?, deviceItems: List<ShelfItem>): List<RecentItem>? {
    val context = LocalContext.current.applicationContext
    val collections by Downloads.collections.collectAsStateWithLifecycle()
    val saved by Downloads.saved.collectAsStateWithLifecycle()
    val ratings by LikeState.overrides.collectAsStateWithLifecycle()
    var recents by remember(listener) { mutableStateOf<List<RecentItem>?>(null) }
    LaunchedEffect(listener, library, deviceItems, collections, saved, ratings) {
        recents = withContext(Dispatchers.IO) {
            val items = recentCandidates(library, deviceItems, collections.keys, saved.keys) {
                ratings[it] == LikeStatus.LIKE
            }
            LibrarySeen.arrange(context, listener, items)
        }
    }
    return recents
}

/** Everything that can stand in Recently Added, each marked with what is true of it. */
internal fun recentCandidates(
    library: LibraryPage?,
    deviceItems: List<ShelfItem>,
    downloadedReleases: Set<String>,
    downloadedSongs: Set<String>,
    isLiked: (String) -> Boolean,
): List<RecentItem> {
    fun shelf(title: String, source: RecentSource) = library?.shelves
        ?.firstOrNull { it.title == title }?.items.orEmpty()
        // Liked Music has a card of its own.
        .filter { it.browseId != null && it.browseId != YtMusicRepository.LIKED_MUSIC }
        .map { RecentItem(it, source, downloaded = it.browseId in downloadedReleases) }

    val saved = shelf(YtMusicRepository.PLAYLISTS_SHELF, RecentSource.PLAYLIST) +
        shelf(YtMusicRepository.ALBUMS_SHELF, RecentSource.ALBUM)
    val listed = saved.mapNotNullTo(HashSet()) { it.item.browseId }
    val songs = library?.librarySongs.orEmpty().map { song ->
        RecentItem(
            item = ShelfItem(song.title, song.artist, song.thumbnailUrl, song.videoId, browseId = null, isVideo = song.isVideo),
            source = RecentSource.SONG,
            downloaded = song.videoId in downloadedSongs,
            favorite = isLiked(song.videoId),
        )
    }
    // A downloaded release that is in the library too is that card, marked.
    val device = deviceItems
        .filter { item -> item.browseId?.let { Downloads.recordIdOf(it) } !in listed }
        .map { RecentItem(it, RecentSource.DEVICE, downloaded = it.browseId?.let(Downloads::recordIdOf) != null) }
    return saved + songs + device
}

/**
 * The phone's "On device" shelf: the playlists and albums downloaded whole —
 * the same promise the folders above it make, here, now, without a network.
 * Nothing is truncated: the shelf is a row that scrolls, so "all of them"
 * costs nothing.
 */
@Composable
fun libraryDeviceItems(downloadedReleases: List<SavedCollection>): List<ShelfItem> {
    val downloadedPlaylist = stringResource(R.string.downloaded_playlist)
    return downloadedReleases.map { release ->
        ShelfItem(
            title = release.title,
            // The credit the release was downloaded with, because this is also
            // what the page it opens bills itself by — see `headerLines`, which
            // reads the kind and the owner back out of it. Saying "Downloaded
            // playlist" here instead would make that header read "Downloaded
            // playlist" over "PLAYLIST • 12 SONGS", and the shelf this card is on
            // already says where it lives.
            subtitle = release.subtitle.ifBlank { if (release.playlist) downloadedPlaylist else "" },
            thumbnailUrl = release.thumbnailUrl,
            videoId = null,
            browseId = Downloads.pageIdFor(release.id),
        )
    }
}

/**
 * The glyph a device folder is drawn with — its row on the Library page, and
 * the placeholder cover its own page opens on. Null for anything that isn't
 * one of the folders.
 */
fun deviceFolderIcon(browseId: String): ImageVector? = when (browseId) {
    "local:downloads" -> Icons.Rounded.Download
    "local:all" -> Icons.Rounded.Folder
    CACHE_FOLDER_BROWSE_ID -> Icons.Rounded.Storage
    else -> null
}

/** The Library row that opens the connected Spotify account; handled by the app, not a browse page. */
const val SPOTIFY_BROWSE_ID = "app:spotify"

/** The Cached songs folder's page id — one of the `local:` device folders. */
const val CACHE_FOLDER_BROWSE_ID = "local:cache"

/**
 * Pins [item] to the top of the Library, or unpins it, and says so when there
 * is no room left. What every menu's Pin row does. False when it was refused.
 */
fun togglePin(context: Context, item: PinnedItem): Boolean {
    val changed = LibraryPins.toggle(item)
    if (!changed) {
        Toast.makeText(context, context.getString(R.string.library_pin_limit, MAX_PINS), Toast.LENGTH_SHORT).show()
    }
    return changed
}
