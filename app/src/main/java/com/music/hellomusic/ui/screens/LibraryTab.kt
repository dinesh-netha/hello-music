package com.music.hellomusic.ui.screens

import android.content.Intent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.IosShare
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.music.hellomusic.R
import com.music.hellomusic.data.LikeState
import com.music.hellomusic.data.YtMusicRepository
import com.music.hellomusic.data.library.PinKind
import com.music.hellomusic.data.library.PinnedItem
import com.music.hellomusic.data.library.RecentItem
import com.music.hellomusic.data.library.toSong
import com.music.hellomusic.data.OfflinePlaylists
import com.music.hellomusic.data.model.BrowseType
import com.music.hellomusic.data.model.HomeShelf
import com.music.hellomusic.data.model.LikeStatus
import com.music.hellomusic.data.model.ShelfItem
import com.music.hellomusic.data.model.Song
import com.music.hellomusic.data.model.UiState
import com.music.hellomusic.data.settings.AppSettings
import com.music.hellomusic.data.settings.LibraryPins
import com.music.hellomusic.data.settings.LibrarySort
import com.music.hellomusic.data.spotify.LocalPlaylistStore
import com.music.hellomusic.download.Downloads
import com.music.hellomusic.sharedui.resources.Res
import com.music.hellomusic.sharedui.resources.favorite_songs
import com.music.hellomusic.sharedui.resources.library_nothing_here
import com.music.hellomusic.ui.MainViewModel
import com.music.hellomusic.ui.components.IosMenuPopover
import com.music.hellomusic.ui.components.IosMenuRow
import com.music.hellomusic.ui.components.IosMenuSeparator
import com.music.hellomusic.ui.components.MenuAnchor
import com.music.hellomusic.ui.components.MessageState
import com.music.hellomusic.ui.components.TopBarCircleButton
import com.music.hellomusic.ui.components.backdrop.Backdrop
import com.music.hellomusic.ui.components.menuAnchor
import com.music.hellomusic.ui.icons.SfIcons
import com.music.hellomusic.ui.navigation.AppNavigator
import com.music.hellomusic.ui.navigation.AppRoute
import com.music.hellomusic.ui.theme.stableStatusBarInsets
import dev.chrisbanes.haze.HazeState
import org.jetbrains.compose.resources.stringResource as sharedString

// The Library tab as the phone has it: the shared page, what fills it, and its
// menus. The root holds one [LibraryTabState] and hands it to each part, since
// they are drawn at different depths: the page under the bars' blur, the
// heading and buttons in the top bar, the menus over everything.

/** What the Library's own menu is open on. */
internal sealed interface LibraryMenu {
    data object More : LibraryMenu
    data class Pin(val item: PinnedItem) : LibraryMenu
}

@Stable
class LibraryTabState internal constructor(internal val grid: LazyGridState) {
    internal val scroll = LibraryScrollState(grid)
    internal var menu by mutableStateOf<LibraryMenu?>(null)
    internal var menuAnchor by mutableStateOf<Rect?>(null)
    internal var editingCategories by mutableStateOf(false)

    val gridState: LazyGridState get() = grid
    val menuOpen: Boolean get() = menu != null
}

@Composable
fun rememberLibraryTabState(): LibraryTabState {
    val grid = rememberLazyGridState()
    return remember(grid) { LibraryTabState(grid) }
}

/** What the Library asks of the app around it. */
class LibraryActions(
    private val viewModel: MainViewModel,
    private val navigator: AppNavigator,
    /** Opens an album, playlist or folder card. */
    val openItem: (ShelfItem) -> Unit,
    /** Opens the menu of a card that was held: a song's, or a collection's. */
    val holdItem: (ShelfItem) -> Unit,
    val playSong: (Song) -> Unit,
    val newPlaylist: () -> Unit,
    val importSpotify: () -> Unit,
    val signIn: () -> Unit,
    val openReplay: () -> Unit,
    /** Shows the account switcher, hung off where the menu that asked for it was. */
    val openAccounts: (Rect?) -> Unit,
) {
    fun openShelf(title: String) = navigator.push(AppRoute.LibraryShowAll(HomeShelf(title, emptyList())))

    fun openSettings() = navigator.push(AppRoute.Settings)

    fun openHistory() {
        navigator.push(AppRoute.History)
        viewModel.loadHistory()
    }

    fun openPlaylist(browseId: String, title: String, subtitle: String = "") =
        viewModel.openDetail(browseId, title, subtitle, type = BrowseType.PLAYLIST)

    fun openPin(pin: PinnedItem) {
        val type = when (pin.kind) {
            PinKind.SONG -> return playSong(pin.toSong())
            PinKind.ALBUM -> BrowseType.ALBUM
            PinKind.ARTIST -> BrowseType.ARTIST
            PinKind.PLAYLIST -> BrowseType.PLAYLIST
        }
        viewModel.openDetail(pin.id, pin.title, pin.subtitle, pin.thumbnailUrl, type)
    }
}

/** The releases kept on this device whole, and the playlists that live only here. */
@Composable
private fun rememberDeviceItems(): List<ShelfItem> {
    val collections by Downloads.collections.collectAsStateWithLifecycle()
    val saved by Downloads.saved.collectAsStateWithLifecycle()
    val releases = remember(collections, saved) { Downloads.savedReleases() }
    return libraryDeviceItems(releases) + rememberLocalPlaylistItems()
}

/** Playlists imported without (or instead of) a YouTube Music account, from the app's own store. */
@Composable
private fun rememberLocalPlaylistItems(): List<ShelfItem> {
    val playlists by LocalPlaylistStore.playlists.collectAsStateWithLifecycle()
    return playlists.map { playlist ->
        ShelfItem(
            title = playlist.title,
            subtitle = stringResource(R.string.local_playlist_subtitle, playlist.songs.size),
            thumbnailUrl = playlist.songs.firstOrNull { !it.thumbnailUrl.isNullOrBlank() }?.thumbnailUrl,
            videoId = null,
            browseId = playlist.browseId,
        )
    }
}

/** Every category there is just now, in the listener's order, hidden ones included. */
@Composable
private fun rememberCategories(
    signedIn: Boolean,
    shelves: List<HomeShelf>,
    deviceItems: List<ShelfItem>,
    actions: LibraryActions,
): List<LibraryCategory> {
    val order by LibraryPins.categoryOrder.collectAsStateWithLifecycle()
    val songs = stringResource(R.string.songs)
    val songsSubtitle = stringResource(R.string.library_songs_subtitle)
    val localMusic = stringResource(R.string.local_music)
    val localSubtitle = stringResource(R.string.audio_files_on_device)
    return libraryCategories(
        shelves = shelves,
        deviceItems = deviceItems,
        onOpenShelf = actions::openShelf,
        onOpenSongs = {
            if (signedIn) {
                actions.openPlaylist(YtMusicRepository.LIBRARY_SONGS, songs, songsSubtitle)
            } else {
                // With no account, the songs there are are the device's.
                actions.openItem(ShelfItem(localMusic, localSubtitle, thumbnailUrl = null, videoId = null, browseId = "local:all"))
            }
        },
        onOpenReplay = actions.openReplay,
        onOpen = actions.openItem,
    ).arranged(order)
}

/** The page. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryTab(
    state: LibraryTabState,
    viewModel: MainViewModel,
    signedIn: Boolean,
    actions: LibraryActions,
    pullState: PullToRefreshState,
    contentPadding: PaddingValues,
) {
    val library by viewModel.library.collectAsStateWithLifecycle()
    val account by viewModel.activeAccountId.collectAsStateWithLifecycle()
    val profile by viewModel.activeProfileId.collectAsStateWithLifecycle()
    val refreshing by viewModel.refreshing.collectAsStateWithLifecycle()
    val pins by LibraryPins.pins.collectAsStateWithLifecycle()
    val cardDismissed by LibraryPins.cardDismissed.collectAsStateWithLifecycle()
    val hidden by LibraryPins.hiddenCategories.collectAsStateWithLifecycle()
    val page = (library as? UiState.Success)?.data?.takeIf { signedIn }
    val deviceItems = rememberDeviceItems()

    // A pin is drawn from what it was when it was made, so it has a name and a
    // cover with no network; the library's own cards then keep it current.
    LaunchedEffect(page, deviceItems) {
        LibraryPins.refreshDetails(page?.shelves.orEmpty().flatMap { it.items } + deviceItems)
    }

    val favorites = sharedString(Res.string.favorite_songs)
    LibraryScreen(
        scroll = state.scroll,
        pins = pins,
        showPinCard = !cardDismissed,
        onDismissPinCard = LibraryPins::dismissCard,
        onPinClick = actions::openPin,
        onPinMenu = { pin, bounds ->
            state.menuAnchor = bounds
            state.menu = LibraryMenu.Pin(pin)
        },
        onUnpin = { LibraryPins.unpin(it.id) },
        onMovePin = LibraryPins::move,
        categories = rememberCategories(signedIn, page?.shelves.orEmpty(), deviceItems, actions)
            .filter { it.id !in hidden },
        recents = libraryRecents(
            items = rememberRecentlyAdded("${account ?: "device"}/${profile.orEmpty()}", page, deviceItems),
            signedIn = signedIn,
            library = library,
            onSignIn = actions.signIn,
            onRetry = viewModel::loadLibrary,
        ),
        favoriteCount = favoriteCount(signedIn),
        onFavoritesClick = {
            actions.openPlaylist(
                if (signedIn) YtMusicRepository.LIKED_MUSIC else OfflinePlaylists.PREFIX + OfflinePlaylists.LIKED_ID,
                favorites,
            )
        },
        onItemClick = { recent ->
            val item = recent.item
            val videoId = item.videoId
            if (videoId != null) {
                actions.playSong(
                    Song(
                        videoId = videoId,
                        title = item.title,
                        artist = item.subtitle,
                        thumbnailUrl = item.thumbnailUrl,
                        isVideo = item.isVideo,
                    ),
                )
            } else {
                actions.openItem(item)
            }
        },
        onItemLongPress = { actions.holdItem(it.item) },
        refreshing = MainViewModel.Feed.LIBRARY in refreshing,
        onRefresh = { viewModel.refresh(MainViewModel.Feed.LIBRARY) },
        pullState = pullState,
        contentPadding = contentPadding,
        barTop = libraryBarTop(),
    )
}

/** Where the top bar's row starts, in pixels. */
@Composable
private fun libraryBarTop(): Float = stableStatusBarInsets().getTop(LocalDensity.current).toFloat()

@Composable
private fun favoriteCount(signedIn: Boolean): Int {
    val ratings by LikeState.overrides.collectAsStateWithLifecycle()
    val offline by OfflinePlaylists.liked.collectAsStateWithLifecycle()
    return if (signedIn) remember(ratings) { ratings.values.count { it == LikeStatus.LIKE } } else offline.size
}

@Composable
private fun libraryRecents(
    items: List<RecentItem>?,
    signedIn: Boolean,
    library: UiState<*>,
    onSignIn: () -> Unit,
    onRetry: () -> Unit,
): LibraryRecents = when {
    items == null -> LibraryRecents.Loading
    !signedIn -> LibraryRecents.Message(
        text = stringResource(R.string.library_sign_in_description),
        actionLabel = stringResource(R.string.sign_in),
        onAction = onSignIn,
        items = items,
    )
    library is UiState.Loading -> LibraryRecents.Loading
    library is UiState.Error -> LibraryRecents.Message(
        text = library.message,
        actionLabel = stringResource(R.string.retry),
        onAction = onRetry,
        items = items,
    )
    else -> LibraryRecents.Ready(items)
}

/**
 * What a category opens onto. Read live rather than from when it was opened:
 * what it holds changes under it, as a playlist is made, renamed or deleted.
 */
@Composable
fun LibraryShelfPage(
    title: String,
    gridState: LazyGridState,
    viewModel: MainViewModel,
    signedIn: Boolean,
    actions: LibraryActions,
    contentPadding: PaddingValues,
) {
    val library by viewModel.library.collectAsStateWithLifecycle()
    val playlists = title == YtMusicRepository.PLAYLISTS_SHELF
    val listed = (library as? UiState.Success)?.data?.takeIf { signedIn }
        ?.shelves?.firstOrNull { it.title == title }?.items.orEmpty()
    LibraryGridPage(
        shelf = HomeShelf(
            title = title,
            items = when {
                title == ON_DEVICE -> rememberDeviceItems()
                playlists -> listed + rememberLocalPlaylistItems()
                else -> listed
            },
        ),
        gridState = gridState,
        onItemClick = actions.openItem,
        onItemLongPress = actions.holdItem,
        // Only the Playlists shelf can grow one.
        onNewPlaylist = actions.newPlaylist.takeIf { playlists },
        onImportSpotifyPlaylist = actions.importSpotify.takeIf { playlists },
        empty = {
            val state = library
            when {
                title == ON_DEVICE -> MessageState(sharedString(Res.string.library_nothing_here))
                !signedIn -> MessageState(
                    stringResource(R.string.library_sign_in_description),
                    actionLabel = stringResource(R.string.sign_in),
                    onAction = actions.signIn,
                )
                state is UiState.Error -> MessageState(
                    state.message,
                    actionLabel = stringResource(R.string.retry),
                    onAction = viewModel::loadLibrary,
                )
                state is UiState.Loading -> Box(
                    Modifier.fillMaxWidth().padding(48.dp),
                    contentAlignment = Alignment.Center,
                ) { CircularProgressIndicator() }
                // The tiles that make a playlist say enough.
                !playlists -> MessageState(sharedString(Res.string.library_nothing_here))
            }
        },
        contentPadding = contentPadding,
    )
}

/** The heading in the top bar. */
@Composable
fun LibraryTabHeading(state: LibraryTabState) = LibraryHeading(state.scroll, libraryBarTop())

/** The two circles in the top bar. */
@Composable
fun LibraryTabButtons(state: LibraryTabState, actions: LibraryActions, hazeState: HazeState) {
    TopBarCircleButton(
        icon = SfIcons.AddToPlaylist,
        contentDescription = stringResource(R.string.create_playlist),
        hazeState = hazeState,
        onClick = actions.newPlaylist,
    )
    TopBarCircleButton(
        icon = Icons.Rounded.MoreVert,
        contentDescription = stringResource(R.string.more),
        hazeState = hazeState,
        onClick = {
            state.menuAnchor = MenuAnchor.consume()
            state.menu = LibraryMenu.More
        },
        modifier = Modifier.menuAnchor(),
    )
}

/** The menus and the sheet, over everything. */
@Composable
fun LibraryTabMenus(
    state: LibraryTabState,
    viewModel: MainViewModel,
    signedIn: Boolean,
    actions: LibraryActions,
    backdrop: Backdrop?,
    hazeState: HazeState,
) {
    IosMenuPopover(
        item = state.menu,
        anchor = state.menuAnchor,
        onDismiss = { state.menu = null },
        backdrop = backdrop,
        hazeState = hazeState,
    ) { menu ->
        fun then(act: () -> Unit): () -> Unit = {
            state.menu = null
            act()
        }
        when (menu) {
            LibraryMenu.More -> {
                IosMenuRow(stringResource(R.string.edit_categories), SfIcons.Reorder, then { state.editingCategories = true })
                IosMenuSeparator()
                IosMenuRow(stringResource(R.string.listening_history), SfIcons.History, then(actions::openHistory))
                IosMenuRow(stringResource(R.string.import_spotify), SfIcons.FileDownload, then(actions.importSpotify))
                IosMenuSeparator()
                IosMenuRow(stringResource(R.string.settings), SfIcons.Settings, then(actions::openSettings))
                IosMenuRow(
                    stringResource(R.string.accounts),
                    SfIcons.Person,
                    then { actions.openAccounts(state.menuAnchor) },
                )
            }
            is LibraryMenu.Pin -> {
                val song = menu.item.kind == PinKind.SONG
                IosMenuRow(
                    stringResource(if (song) R.string.play else R.string.open),
                    if (song) SfIcons.Play else SfIcons.Open,
                    then { actions.openPin(menu.item) },
                )
                IosMenuRow(stringResource(R.string.unpin), SfIcons.Pin, then { LibraryPins.unpin(menu.item.id) })
            }
        }
    }
    if (state.editingCategories) {
        val library by viewModel.library.collectAsStateWithLifecycle()
        val shelves = (library as? UiState.Success)?.data?.takeIf { signedIn }?.shelves.orEmpty()
        LibraryCategoriesSheet(
            categories = rememberCategories(signedIn, shelves, rememberDeviceItems(), actions),
            onDismiss = { state.editingCategories = false },
        )
    }
}

/** The order of a category's page, in the top bar over it. */
@Composable
fun LibrarySortButton() {
    val sort by AppSettings.librarySort.collectAsStateWithLifecycle()
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }) {
            Icon(
                Icons.AutoMirrored.Rounded.Sort,
                contentDescription = stringResource(R.string.sort_library),
                tint = MaterialTheme.colorScheme.onSurface,
            )
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            LibrarySort.entries.forEach { option ->
                DropdownMenuItem(
                    text = { Text(option.localizedLabel()) },
                    trailingIcon = if (option == sort) {
                        { Icon(Icons.Rounded.Check, contentDescription = null) }
                    } else null,
                    onClick = {
                        AppSettings.setLibrarySort(option)
                        open = false
                    },
                )
            }
        }
    }
}

@Composable
private fun LibrarySort.localizedLabel(): String = when (this) {
    LibrarySort.DEFAULT -> stringResource(R.string.sort_default)
    LibrarySort.TITLE_ASC -> stringResource(R.string.sort_title_ascending)
    LibrarySort.TITLE_DESC -> stringResource(R.string.sort_title_descending)
}

/**
 * An artist page's own actions in the top bar: share their channel, and pin
 * them to the Library. [onNotice] is given what to tell the listener after a pin.
 */
@Composable
fun ArtistPageButtons(browseId: String, name: String, thumbnailUrl: String?, onNotice: (String) -> Unit) {
    val context = LocalContext.current
    IconButton(
        onClick = {
            val send = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, "https://music.youtube.com/channel/$browseId")
            }
            context.startActivity(Intent.createChooser(send, name))
        },
    ) {
        Icon(
            Icons.Rounded.IosShare,
            contentDescription = stringResource(R.string.share),
            tint = MaterialTheme.colorScheme.onSurface,
        )
    }
    val ids by LibraryPins.ids.collectAsStateWithLifecycle()
    val pinned = browseId in ids
    val pinnedNotice = stringResource(R.string.artist_pinned_notice)
    val unpinnedNotice = stringResource(R.string.artist_unpinned_notice)
    IconButton(
        onClick = {
            if (togglePin(context, PinnedItem(PinKind.ARTIST, browseId, name, thumbnailUrl = thumbnailUrl))) {
                onNotice(if (LibraryPins.isPinned(browseId)) pinnedNotice else unpinnedNotice)
            }
        },
    ) {
        // Told apart by shape: the theme's primary and onSurface are the same
        // black or white, so a change of tint alone could not be seen.
        Icon(
            if (pinned) SfIcons.PinFill else SfIcons.Pin,
            contentDescription = stringResource(if (pinned) R.string.unpin else R.string.pin),
            tint = MaterialTheme.colorScheme.onSurface,
        )
    }
}
