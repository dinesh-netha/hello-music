package com.music.hellomusic.ui.tv.screens

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import com.music.hellomusic.data.model.HomeShelf
import com.music.hellomusic.data.model.MoodGenreSection
import com.music.hellomusic.data.model.TopPickMood
import com.music.hellomusic.data.model.UiState
import com.music.hellomusic.data.settings.AppSettings
import com.music.hellomusic.ui.MainViewModel
import com.music.hellomusic.ui.tv.TvCatalog
import com.music.hellomusic.ui.tv.components.TvErrorState
import com.music.hellomusic.ui.tv.onlyVideos

/**
 * Browse: what's new, what's charting, hits by language, then every mood and genre.
 * Choosing a genre opens its shelves in place; Back returns to the card it was on.
 */
@Composable
fun TvBrowseScreen(viewModel: MainViewModel, catalog: TvCatalog, modifier: Modifier = Modifier) {
    val selected by viewModel.selectedMoodGenre.collectAsState()
    val languages by AppSettings.musicLanguages.collectAsState()
    LaunchedEffect(languages) { catalog.showBrowse() }
    LaunchedEffect(Unit) { viewModel.onExploreShown() }

    val mood = selected
    if (mood != null) {
        val shelves by viewModel.moodGenreShelves.collectAsState()
        BackHandler { viewModel.closeMoodGenre() }
        key(mood) {
            when (val state = shelves) {
                UiState.Loading -> TvFeedLoading(modifier)
                is UiState.Error -> TvErrorState(state.message, onRetry = { viewModel.openMoodGenre(mood) }, modifier = modifier)
                is UiState.Success -> TvFeed(
                    rows = remember(state.data) { state.data.filter { it.items.isNotEmpty() }.map { TvFeedRow.Shelf(it) } },
                    heading = mood.title,
                    modifier = modifier,
                )
            }
        }
        return
    }

    val browse by catalog.browse.collectAsState()
    val explore by viewModel.explore.collectAsState()
    val genres = (explore as? UiState.Success)?.data.orEmpty()
    when (val state = browse) {
        UiState.Loading -> TvFeedLoading(modifier)
        is UiState.Error -> if (genres.isEmpty()) {
            TvErrorState(state.message, onRetry = { catalog.showBrowse(force = true); viewModel.loadExplore() }, modifier = modifier)
        } else {
            TvFeed(rows = remember(genres) { genreRows(genres) }, onGenre = viewModel::openMoodGenre, modifier = modifier)
        }
        is UiState.Success -> TvFeed(
            rows = remember(state.data, genres) { state.data.map { TvFeedRow.Shelf(it) } + genreRows(genres) },
            onGenre = viewModel::openMoodGenre,
            modifier = modifier,
        )
    }
}

private fun genreRows(sections: List<MoodGenreSection>): List<TvFeedRow> =
    sections.filter { it.items.isNotEmpty() }.map { TvFeedRow.Genres(it.title, it.items) }

/** Videos: the ones on the listener's own feed first, then new and by language. */
@Composable
fun TvVideosScreen(viewModel: MainViewModel, catalog: TvCatalog, modifier: Modifier = Modifier) {
    val languages by AppSettings.musicLanguages.collectAsState()
    LaunchedEffect(languages) { catalog.showVideos() }
    val home by viewModel.home.collectAsState()
    val videos by catalog.videos.collectAsState()
    val mine = remember(home) { videoShelves((home as? UiState.Success)?.data.orEmpty()) }
    when (val state = videos) {
        UiState.Loading -> if (mine.isEmpty()) TvFeedLoading(modifier) else TvFeed(mine, modifier, loadingMore = true)
        is UiState.Error -> if (mine.isEmpty()) {
            TvErrorState(state.message, onRetry = { catalog.showVideos(force = true) }, modifier = modifier)
        } else {
            TvFeed(mine, modifier)
        }
        is UiState.Success -> TvFeed(
            rows = remember(mine, state.data) { mine + state.data.map { TvFeedRow.Shelf(it) } },
            modifier = modifier,
        )
    }
}

private fun videoShelves(home: List<HomeShelf>): List<TvFeedRow> = home.onlyVideos().map { TvFeedRow.Shelf(it) }

/** Radio: the listener's stations as featured cards, then moods, activities and mixes. */
@Composable
fun TvRadioScreen(viewModel: MainViewModel, modifier: Modifier = Modifier) {
    val listener = rememberTvListener(viewModel)
    val rows = remember(listener) { radioRows(listener) }
    TvFeed(rows = rows, modifier = modifier)
}

internal fun radioRows(listener: TvListener): List<TvFeedRow> = buildList {
    val stations = listener.picks.filter { it.browseId == null }
    if (stations.isNotEmpty()) add(TvFeedRow.Picks("Your Stations", stations, listener.name))
    val (moods, activities) = TopPickMood.entries.partition { it.isCoreMood }
    add(TvFeedRow.Moods("Mood Stations", moods, listener.moodHints))
    add(TvFeedRow.Moods("Stations for Every Moment", activities, listener.moodHints))
    if (listener.mixes.isNotEmpty() || listener.youTubeMixes.isNotEmpty()) {
        add(TvFeedRow.Mixes("Mixes", listener.mixes, listener.youTubeMixes))
    }
}
