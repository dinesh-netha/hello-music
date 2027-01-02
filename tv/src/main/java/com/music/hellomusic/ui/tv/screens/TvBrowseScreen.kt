package com.music.hellomusic.ui.tv.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.music.hellomusic.data.YtMusicRepository
import com.music.hellomusic.data.model.HomeShelf
import com.music.hellomusic.data.model.MoodGenreSection
import com.music.hellomusic.data.model.SearchFilter
import com.music.hellomusic.data.model.SearchResult
import com.music.hellomusic.data.model.ShelfLayout
import com.music.hellomusic.data.model.TopPickMood
import com.music.hellomusic.data.model.UiState
import com.music.hellomusic.data.settings.AppSettings
import com.music.hellomusic.ui.MainViewModel
import com.music.hellomusic.ui.tv.TvCatalog
import com.music.hellomusic.ui.tv.components.TvEmptyState
import com.music.hellomusic.ui.tv.components.TvErrorState
import com.music.hellomusic.ui.tv.components.TvTextField
import com.music.hellomusic.ui.tv.focus.tvClick
import com.music.hellomusic.ui.tv.focus.tvLift
import com.music.hellomusic.ui.tv.onlyVideos
import com.music.hellomusic.ui.tv.theme.TvDimensions
import com.music.hellomusic.ui.tv.theme.TvGlass
import kotlinx.coroutines.delay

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

/** Videos: search bar at top + the listener's own feed first, then new and by language. */
@Composable
fun TvVideosScreen(viewModel: MainViewModel, catalog: TvCatalog, modifier: Modifier = Modifier) {
    val languages by AppSettings.musicLanguages.collectAsState()
    LaunchedEffect(languages) { catalog.showVideos() }

    var query by remember { mutableStateOf("") }
    var submittedQuery by remember { mutableStateOf("") }
    var searchState by remember { mutableStateOf<UiState<List<HomeShelf>>?>(null) }
    val keyboard = LocalSoftwareKeyboardController.current

    LaunchedEffect(query) {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) {
            submittedQuery = ""
            searchState = null
            return@LaunchedEffect
        }
        delay(300)
        submittedQuery = trimmed
    }

    LaunchedEffect(submittedQuery) {
        if (submittedQuery.isBlank()) return@LaunchedEffect
        searchState = UiState.Loading
        searchState = YtMusicRepository.search(submittedQuery, SearchFilter.VIDEOS).fold(
            onSuccess = { rows ->
                val items = rows.mapNotNull { row ->
                    when (row) {
                        is SearchResult.TopTrack -> row.song.copy(isVideo = true).toShelfItem()
                        is SearchResult.Track -> row.song.copy(isVideo = true).toShelfItem()
                        is SearchResult.Browse -> null
                    }
                }
                val shelf = if (items.isEmpty()) emptyList()
                else listOf(HomeShelf(title = "Video Results for \"$submittedQuery\"", items = items, layout = ShelfLayout.VIDEO))
                UiState.Success(shelf)
            },
            onFailure = { UiState.Error(it.message ?: "Could not search videos") },
        )
    }

    val home by viewModel.home.collectAsState()
    val videos by catalog.videos.collectAsState()
    val mine = remember(home) { videoShelves((home as? UiState.Success)?.data.orEmpty()) }

    Column(modifier = modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = TvDimensions.ContentTop, start = TvDimensions.SafeMarginHorizontal, end = TvDimensions.SafeMarginHorizontal),
            contentAlignment = Alignment.Center,
        ) {
            Box(modifier = Modifier.widthIn(max = 576.dp).fillMaxWidth()) {
                TvTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = "Search video songs...",
                    leadingIcon = Icons.Rounded.Search,
                    imeAction = ImeAction.Search,
                    onImeAction = {
                        keyboard?.hide()
                        submittedQuery = query.trim()
                    },
                    trailingPadding = if (query.isNotEmpty()) 40.dp else 0.dp,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (query.isNotEmpty()) {
                    val clearInteraction = remember { MutableInteractionSource() }
                    Box(
                        modifier = Modifier
                            .align(Alignment.CenterEnd)
                            .padding(end = 6.dp)
                            .size(30.dp)
                            .tvLift(clearInteraction, CircleShape, focusedScale = 1.12f, elevation = 6.dp)
                            .tvClick(clearInteraction) {
                                query = ""
                                submittedQuery = ""
                                searchState = null
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Clear video search",
                            tint = TvGlass.TextSecondary,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            }
        }

        val activeSearch = searchState
        if (query.isNotBlank() && activeSearch != null) {
            when (activeSearch) {
                UiState.Loading -> TvFeedLoading(Modifier.weight(1f))
                is UiState.Error -> TvErrorState(
                    message = activeSearch.message,
                    onRetry = { submittedQuery = query.trim() },
                    modifier = Modifier.weight(1f),
                )
                is UiState.Success -> {
                    if (activeSearch.data.isEmpty()) {
                        TvEmptyState(
                            title = "No Video Songs Found",
                            message = "Try another song, artist, or movie title.",
                            modifier = Modifier.weight(1f),
                        )
                    } else {
                        TvFeed(
                            rows = remember(activeSearch.data) { activeSearch.data.map { TvFeedRow.Shelf(it) } },
                            topContentPadding = 16.dp,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        } else {
            when (val state = videos) {
                UiState.Loading -> if (mine.isEmpty()) TvFeedLoading(Modifier.weight(1f)) else TvFeed(mine, Modifier.weight(1f), loadingMore = true, topContentPadding = 16.dp)
                is UiState.Error -> if (mine.isEmpty()) {
                    TvErrorState(state.message, onRetry = { catalog.showVideos(force = true) }, modifier = Modifier.weight(1f))
                } else {
                    TvFeed(mine, Modifier.weight(1f), topContentPadding = 16.dp)
                }
                is UiState.Success -> TvFeed(
                    rows = remember(mine, state.data) { mine + state.data.map { TvFeedRow.Shelf(it) } },
                    topContentPadding = 16.dp,
                    modifier = Modifier.weight(1f),
                )
            }
        }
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
