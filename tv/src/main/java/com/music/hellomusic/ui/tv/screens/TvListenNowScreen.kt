package com.music.hellomusic.ui.tv.screens

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import com.music.hellomusic.data.model.HomeShelf
import com.music.hellomusic.data.model.KeyedMix
import com.music.hellomusic.data.model.LibraryPage
import com.music.hellomusic.data.model.ShelfItem
import com.music.hellomusic.data.model.Song
import com.music.hellomusic.data.model.TopPick
import com.music.hellomusic.data.model.TopPickKind
import com.music.hellomusic.data.model.TopPickMood
import com.music.hellomusic.data.model.UiState
import com.music.hellomusic.ui.MainViewModel
import com.music.hellomusic.ui.tv.components.TvEmptyState
import com.music.hellomusic.ui.tv.components.TvErrorState
import com.music.hellomusic.ui.tv.mix.TvMix
import com.music.hellomusic.ui.tv.mix.TvMixSources
import com.music.hellomusic.ui.tv.mix.besides
import com.music.hellomusic.ui.tv.mix.buildTvMixes
import com.music.hellomusic.ui.tv.mix.mostPlayedThisYear

/** What the listener's own pages are made from, read once and shared by Listen Now and Radio. */
internal class TvListener(
    val name: String?,
    val picks: List<TopPick>,
    val mixes: List<TvMix>,
    val youTubeMixes: List<KeyedMix>,
    val library: LibraryPage?,
    val history: List<Song>,
) {
    val moodHints: List<String>? = picks.firstOrNull { it.kind == TopPickKind.MOOD }?.hints
}

@Composable
internal fun rememberTvListener(viewModel: MainViewModel): TvListener {
    val signedIn by viewModel.signedIn.collectAsState()
    val account by viewModel.account.collectAsState()
    val topPicks by viewModel.topPicks.collectAsState()
    val keyedMixes by viewModel.mixes.collectAsState()
    val library by viewModel.library.collectAsState()
    val history by viewModel.history.collectAsState()
    val yearSongs by produceState(emptyList<Song>()) { value = mostPlayedThisYear() }

    LaunchedEffect(signedIn) {
        if (!signedIn) return@LaunchedEffect
        viewModel.onMixesShown()
        viewModel.onLibraryShown()
        viewModel.loadHistory()
    }
    return remember(signedIn, account, topPicks, keyedMixes, library, history, yearSongs) {
        val page = (library as? UiState.Success)?.data.takeIf { signedIn }
        // Hello Cinema's cards open a page only the phone has.
        val picks = topPicks.orEmpty().filter { it.kind != TopPickKind.HELLO_CINEMA }
        val mixes = buildTvMixes(
            TvMixSources(
                signedIn = signedIn,
                likedSongs = page?.likedSongs.orEmpty(),
                picks = picks,
                yearSongs = yearSongs,
            ),
        )
        TvListener(
            name = account?.name,
            picks = picks,
            mixes = mixes,
            youTubeMixes = (keyedMixes as? UiState.Success)?.data.orEmpty().takeIf { signedIn }.orEmpty().besides(mixes),
            library = page,
            history = (history as? UiState.Success)?.data.orEmpty().takeIf { signedIn }.orEmpty(),
        )
    }
}

/** Listen Now: the featured picks, what was played last, what was made for the listener, then the feed. */
@Composable
fun TvListenNowScreen(viewModel: MainViewModel, modifier: Modifier = Modifier) {
    val homeState by viewModel.home.collectAsState()
    val loadingMore by viewModel.homeLoadingMore.collectAsState()
    val listener = rememberTvListener(viewModel)
    LaunchedEffect(Unit) {
        viewModel.onHomeShown()
        viewModel.refreshTopPicksIfStale()
    }

    when (val state = homeState) {
        is UiState.Loading -> TvFeedLoading(modifier, featured = true)
        is UiState.Error -> TvErrorState(
            message = state.message,
            onRetry = { viewModel.refresh(MainViewModel.Feed.HOME) },
            modifier = modifier,
        )
        is UiState.Success -> {
            val rows = remember(state.data, listener) { listenNowRows(state.data, listener) }
            if (rows.isEmpty()) {
                TvEmptyState(
                    title = "Nothing Here Yet",
                    message = "Sign in from your profile, or check your connection, to see your recommendations.",
                    modifier = modifier,
                )
            } else {
                TvFeed(rows = rows, loadingMore = loadingMore, onNearEnd = { viewModel.loadMoreHome() }, modifier = modifier)
            }
        }
    }
}

private val RecentsTitle = Regex("recent|listen again", RegexOption.IGNORE_CASE)

/**
 * The page's order. Rows without anything real behind them are left out rather
 * than filled: no picks, no Top Picks; no play history, no Recently Played.
 */
internal fun listenNowRows(shelves: List<HomeShelf>, listener: TvListener): List<TvFeedRow> = buildList {
    val feed = shelves.filter { it.items.isNotEmpty() }.toMutableList()
    if (listener.picks.isNotEmpty()) add(TvFeedRow.Picks("Top Picks", listener.picks, listener.name))

    val recents = feed.firstOrNull { RecentsTitle.containsMatchIn(it.title) }?.also(feed::remove)
        ?: listener.history.take(20).takeIf { it.isNotEmpty() }?.let { songs ->
            HomeShelf("Recently Played", songs.map(Song::toShelfItem))
        }
    recents?.let { add(TvFeedRow.Shelf(it.copy(title = "Recently Played"))) }
    if (listener.mixes.isNotEmpty() || listener.youTubeMixes.isNotEmpty()) {
        add(TvFeedRow.Mixes("Made For You", listener.mixes, listener.youTubeMixes))
    }

    val lead = feed.take(3)
    lead.forEach { add(TvFeedRow.Shelf(it)) }
    listener.library?.shelves
        ?.firstOrNull { it.cardShape() == TvCardShape.ARTIST }
        ?.let { add(TvFeedRow.Shelf(it.copy(title = "Favorite Artists", items = it.items.take(20)))) }
    if (feed.isNotEmpty()) {
        add(TvFeedRow.Moods("Stations For You", TopPickMood.entries.filter { it.isCoreMood }, listener.moodHints))
    }
    feed.drop(3).forEach { add(TvFeedRow.Shelf(it)) }
}

internal fun Song.toShelfItem(): ShelfItem = ShelfItem(
    title = title,
    subtitle = artist,
    thumbnailUrl = thumbnailUrl,
    videoId = videoId,
    browseId = null,
    isVideo = isVideo,
)
