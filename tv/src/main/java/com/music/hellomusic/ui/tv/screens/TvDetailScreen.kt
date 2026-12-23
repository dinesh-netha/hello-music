package com.music.hellomusic.ui.tv.screens

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.media3.session.MediaController
import com.music.hellomusic.data.model.BrowseType
import com.music.hellomusic.data.model.Song
import com.music.hellomusic.data.model.UiState
import com.music.hellomusic.data.settings.AppSettings
import com.music.hellomusic.playback.PlayerState
import com.music.hellomusic.ui.MainViewModel
import com.music.hellomusic.ui.tv.LocalTvActions
import com.music.hellomusic.ui.tv.TvDetailRoute
import com.music.hellomusic.ui.tv.dialogs.TvAddToPlaylistDialog
import com.music.hellomusic.ui.tv.dialogs.TvCollectionMenu
import com.music.hellomusic.ui.tv.mix.TvMix
import com.music.hellomusic.ui.tv.mix.TvMixKind

/** A pushed page: an artist, or anything that is a list of songs with a cover. */
@Composable
fun TvDetailScreen(
    route: TvDetailRoute,
    viewModel: MainViewModel,
    mediaController: MediaController?,
    playerState: PlayerState,
    modifier: Modifier = Modifier,
) {
    val actions = LocalTvActions.current
    val browseId = route.browseId
    val detailStack by viewModel.detailStack.collectAsState()
    val page = detailStack.lastOrNull { it.browseId == browseId }

    val permissions = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        arrayOf(Manifest.permission.READ_MEDIA_AUDIO)
    } else {
        arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
    }
    val reopen = { viewModel.openDetail(browseId, route.title, route.subtitle, route.thumbnailUrl, route.type) }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        reopen()
    }
    LaunchedEffect(browseId) { if (page == null) reopen() }

    val type = page?.type ?: route.type
    val title = page?.title ?: route.title
    val play: (List<Song>, Int) -> Unit = { songs, index -> actions.play(songs, index, title) }
    val shuffle: (List<Song>) -> Unit = { songs -> actions.play(songs.shuffled(), 0, title) }

    if (type == BrowseType.ARTIST) {
        TvArtistContent(
            page = page,
            title = title,
            artworkUrl = page?.thumbnailUrl ?: route.thumbnailUrl,
            playingId = playerState.song?.videoId,
            isPlaying = playerState.isPlaying,
            onPlay = play,
            onShuffle = shuffle,
            onToggleSubscription = { viewModel.toggleSubscription(browseId) },
            onRetry = reopen,
            modifier = modifier,
        )
        return
    }

    val songsState = page?.songs ?: UiState.Loading
    val songs = (songsState as? UiState.Success)?.data.orEmpty()
    val collection = remember(page, route) {
        val (byline, facts) = splitSubtitle(page?.subtitle ?: route.subtitle)
        TvCollection(
            title = title,
            byline = byline,
            facts = facts,
            description = page?.description,
            songs = songsState,
            artworkUrl = page?.thumbnailUrl ?: route.thumbnailUrl,
            numbered = type == BrowseType.ALBUM,
            suggested = page?.suggestedSongs.orEmpty(),
            sections = page?.sections.orEmpty(),
            saved = page?.library?.saved,
        )
    }
    val artist = songs.firstOrNull { it.artistId != null }?.takeIf { type == BrowseType.ALBUM }
    val openArtist: (() -> Unit)? = artist?.let { song ->
        { actions.openDetail(song.artistId.orEmpty(), song.artists.firstOrNull()?.name ?: song.artist, "", null) }
    }
    var menuOpen by remember { mutableStateOf(false) }
    var adding by remember { mutableStateOf(false) }
    TvCollectionScreen(
        collection = collection,
        playingId = playerState.song?.videoId,
        isPlaying = playerState.isPlaying,
        onPlay = play,
        onShuffle = shuffle,
        onSongMenu = actions::songMenu,
        // Saved to the library where YouTube Music allows it; anything else (a
        // mix, music on this device) can still be added to a playlist.
        onAdd = { if (collection.saved != null) viewModel.toggleLibrary(browseId) else adding = true },
        onMore = { menuOpen = true },
        onRetry = reopen,
        onOpenArtist = openArtist,
        onRequestPermission = { permissionLauncher.launch(permissions) },
        modifier = modifier,
    )
    if (adding) {
        TvAddToPlaylistDialog(songs = songs, viewModel = viewModel, label = title, suggestedName = title, onDismiss = { adding = false })
    }
    if (menuOpen) {
        TvCollectionMenu(title, collection.byline, songs, viewModel, mediaController, openArtist, onDismiss = { menuOpen = false })
    }
}

/** One of the TV's own Made For You playlists; its songs are gathered as the page opens. */
@Composable
internal fun TvMixScreen(
    mix: TvMix,
    viewModel: MainViewModel,
    mediaController: MediaController?,
    playerState: PlayerState,
    modifier: Modifier = Modifier,
) {
    val actions = LocalTvActions.current
    var attempt by remember { mutableIntStateOf(0) }
    val songsState by produceState<UiState<List<Song>>>(UiState.Loading, mix.kind, attempt) {
        value = UiState.Loading
        value = mix.load().fold(
            onSuccess = { UiState.Success(it) },
            onFailure = { UiState.Error(it.message ?: "Check your connection and try again.") },
        )
    }
    val songs = (songsState as? UiState.Success)?.data.orEmpty()
    val account by viewModel.account.collectAsState()
    var menuOpen by remember { mutableStateOf(false) }
    var adding by remember { mutableStateOf(false) }
    val play: (List<Song>, Int) -> Unit = { list, index ->
        // The AutoMix mix is what it says: playing it turns AutoMix on.
        if (mix.kind == TvMixKind.AUTOMIX) AppSettings.setSmartFadeEnabled(true)
        actions.play(list, index, mix.title)
    }
    TvCollectionScreen(
        collection = TvCollection(
            title = mix.title,
            byline = account?.name?.takeIf { it.isNotBlank() }?.let { "Made for $it" } ?: "Made for you",
            facts = listOf("Updated Today"),
            description = mix.kind.description,
            songs = songsState,
            artworkUrl = null,
            numbered = false,
        ),
        playingId = playerState.song?.videoId,
        isPlaying = playerState.isPlaying,
        onPlay = play,
        onShuffle = { play(it.shuffled(), 0) },
        onSongMenu = actions::songMenu,
        onAdd = { adding = true },
        onMore = { menuOpen = true },
        onRetry = { attempt++ },
        art = { TvMixCover(mix) },
        modifier = modifier,
    )
    if (adding) {
        TvAddToPlaylistDialog(songs = songs, viewModel = viewModel, label = mix.title, suggestedName = mix.title, onDismiss = { adding = false })
    }
    if (menuOpen) {
        TvCollectionMenu(mix.title, "", songs, viewModel, mediaController, null, onDismiss = { menuOpen = false })
    }
}
