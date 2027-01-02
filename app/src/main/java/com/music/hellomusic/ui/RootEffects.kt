package com.music.hellomusic.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.music.hellomusic.data.LocalGroups
import com.music.hellomusic.data.OfflinePlaylists
import com.music.hellomusic.data.model.DetailPage
import com.music.hellomusic.data.model.UiState
import com.music.hellomusic.data.model.durationMillis
import com.music.hellomusic.data.settings.AppSettings
import com.music.hellomusic.data.smb.SmbConfig
import com.music.hellomusic.data.spotify.LocalPlaylistStore
import com.music.hellomusic.data.stats.ImportedHistoryStore
import com.music.hellomusic.data.webdav.WebDavConfig
import com.music.hellomusic.download.Downloads
import com.music.hellomusic.playback.PlayerState
import com.music.hellomusic.ui.screens.CACHE_FOLDER_BROWSE_ID
import kotlinx.coroutines.delay

// What the app's root keeps going for as long as it is up and draws nothing
// for. Apart from it because that one function is as large as the JVM allows a
// method to be, and because a change to any of these need not run it again.

/** Lists an open page of the device's own music again whenever what it was listed from changes. */
@Composable
internal fun LocalPagesFollowTheirSources(viewModel: MainViewModel, topDetail: DetailPage?) {
    // Saving a track or deleting one while it is on screen changes what belongs
    // on it — and now that the page groups by artist and album, a stale list is
    // stale counts and a missing row in three places rather than one. So it is
    // taken again whenever the record of what's on disk changes.
    val savedDownloads by Downloads.saved.collectAsStateWithLifecycle()
    val localMusicFolderUri by AppSettings.localMusicFolderUri.collectAsStateWithLifecycle()
    val filterNonMusicAudio by AppSettings.filterNonMusicAudio.collectAsStateWithLifecycle()
    val savedCollections by Downloads.collections.collectAsStateWithLifecycle()
    val webdavUrl by AppSettings.webdavUrl.collectAsStateWithLifecycle()
    val smbHost by AppSettings.smbHost.collectAsStateWithLifecycle()
    val offlinePlaylists by OfflinePlaylists.playlists.collectAsStateWithLifecycle()
    LaunchedEffect(savedDownloads, savedCollections, topDetail?.browseId) {
        val openPage = topDetail ?: return@LaunchedEffect
        val open = openPage.browseId
        // A downloaded playlist's page is a snapshot of the same folder and goes
        // stale for the same reasons — and it is the one page a delete can empty
        // out entirely, which is worth saying rather than leaving rows behind
        // that play nothing.
        // An album or artist out of one of those folders goes stale with it.
        val folder = LocalGroups.folderOf(open) ?: open
        if (openPage.songs !is UiState.Loading &&
            (folder == "local:downloads" || folder == CACHE_FOLDER_BROWSE_ID || Downloads.recordIdOf(open) != null ||
                LocalPlaylistStore.getPlaylist(open) != null)
        ) {
            viewModel.reloadLocalDetail(open)
        }
    }
    // An offline playlist's page is the store's, and follows it: a track
    // removed from its menu, or a like from the player, leaves no stale row.
    // Apart from the effect above so a like never re-lists the Downloads folder.
    LaunchedEffect(topDetail?.browseId, offlinePlaylists) {
        val openPage = topDetail ?: return@LaunchedEffect
        if (openPage.songs !is UiState.Loading && OfflinePlaylists.isOfflinePlaylist(openPage.browseId)) {
            viewModel.reloadLocalDetail(openPage.browseId)
        }
    }
    LaunchedEffect(localMusicFolderUri, filterNonMusicAudio) {
        val open = topDetail?.browseId
        if (open == "local:all" || LocalGroups.folderOf(open) == "local:all") {
            viewModel.reloadLocalDetail(open!!)
        }
    }
    LaunchedEffect(webdavUrl) {
        if (topDetail?.browseId == WebDavConfig.BROWSE_ID) {
            viewModel.reloadLocalDetail(WebDavConfig.BROWSE_ID)
        }
    }
    LaunchedEffect(smbHost) {
        if (topDetail?.browseId == SmbConfig.BROWSE_ID) {
            viewModel.reloadLocalDetail(SmbConfig.BROWSE_ID)
        }
    }
}

/** Loads the lyrics of whatever is playing. */
@Composable
internal fun LyricsFollowPlayer(viewModel: MainViewModel, player: PlayerState) {
    // Lyrics follow whatever is playing; duration lands a beat after the track.
    // Keyed on the lyric settings too, so turning a source on or off, reordering
    // them or changing the syllable preference applies to the track already
    // playing rather than only the next one.
    val syncedLyricsEnabled by AppSettings.syncedLyrics.collectAsStateWithLifecycle()
    val lyricsSources by AppSettings.lyricsSources.collectAsStateWithLifecycle()
    val lyricsSourceOrder by AppSettings.lyricsSourceOrder.collectAsStateWithLifecycle()
    val prioritizeSyllableSync by AppSettings.prioritizeSyllableSync.collectAsStateWithLifecycle()
    LaunchedEffect(
        player.song?.videoId, player.durationMs, syncedLyricsEnabled, lyricsSources,
        lyricsSourceOrder, prioritizeSyllableSync,
    ) {
        player.song?.let {
            viewModel.loadLyrics(
                it.videoId,
                it.title,
                it.artist,
                // The player's own length, and the catalogue's where it has
                // none yet. Paused, ExoPlayer never finishes preparing the
                // track it was skipped to, so it reports no duration at all —
                // and a lookup that waits for one waits for ever, which left
                // the lyrics of a paused track loading until it was played.
                player.durationMs.takeIf { ms -> ms > 0L } ?: it.durationMillis(),
                it.albumName,
                it.localUri,
            )
        }
    }
}

/** Reads in the listening history kept by the services signed in to, every quarter of an hour. */
@Composable
internal fun ImportedHistoryRefresh(signedIn: Boolean, activeAccountId: String?) {
    val spotifyToken by AppSettings.spotifySpdcToken.collectAsStateWithLifecycle()
    LaunchedEffect(signedIn, activeAccountId, spotifyToken) {
        if (!signedIn && spotifyToken.isBlank()) return@LaunchedEffect
        while (true) {
            if (signedIn) {
                ImportedHistoryStore.refreshYtmHistory(
                    activeAccountId ?: "ytm",
                )
            }
            if (spotifyToken.isNotBlank()) {
                ImportedHistoryStore.refreshSpotifyHistory()
            }
            delay(15L * 60_000L)
        }
    }
}
