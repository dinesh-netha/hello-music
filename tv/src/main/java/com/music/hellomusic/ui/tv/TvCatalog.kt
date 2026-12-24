package com.music.hellomusic.ui.tv

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import com.music.hellomusic.data.YtMusicRepository
import com.music.hellomusic.data.model.HomeShelf
import com.music.hellomusic.data.model.SearchFilter
import com.music.hellomusic.data.model.SearchResult
import com.music.hellomusic.data.model.ShelfItem
import com.music.hellomusic.data.model.ShelfLayout
import com.music.hellomusic.data.model.UiState
import com.music.hellomusic.data.settings.AppSettings
import com.music.hellomusic.ui.tv.screens.toShelfItem
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/** The languages Browse and Videos lead with until the listener has chosen their own. */
internal val DefaultLanguages = listOf("Telugu", "Hindi", "English")

/** Every language offered in the profile menu's Music Languages. */
internal val OfferedLanguages = listOf(
    "Telugu", "Hindi", "English", "Tamil", "Malayalam", "Kannada", "Punjabi", "Marathi",
    "Bengali", "Gujarati", "Urdu", "Spanish", "Korean", "Japanese", "French", "Arabic",
)

internal fun activeLanguages(chosen: Set<String>): List<String> =
    (OfferedLanguages.filter { it in chosen } + chosen.filter { it !in OfferedLanguages })
        .ifEmpty { DefaultLanguages }

/**
 * The shelves Browse and Videos are made of, which the phone has no single page
 * for: the same repository calls it makes, gathered per page and kept while the
 * app is open so a tab opens at once the second time.
 */
@Stable
class TvCatalog(private val scope: CoroutineScope) {
    private val _browse = MutableStateFlow<UiState<List<HomeShelf>>>(UiState.Loading)
    val browse: StateFlow<UiState<List<HomeShelf>>> = _browse

    private val _videos = MutableStateFlow<UiState<List<HomeShelf>>>(UiState.Loading)
    val videos: StateFlow<UiState<List<HomeShelf>>> = _videos

    private var browseFor: List<String>? = null
    private var videosFor: List<String>? = null
    private var browseJob: Job? = null
    private var videosJob: Job? = null

    fun showBrowse(force: Boolean = false) {
        val languages = activeLanguages(AppSettings.musicLanguages.value)
        if (!force && browseFor == languages && _browse.value !is UiState.Error) return
        browseFor = languages
        browseJob?.cancel()
        _browse.value = UiState.Loading
        browseJob = scope.launch {
            _browse.value = gather(
                shelves = {
                    listOf(NEW_RELEASES, EXPLORE).map { id -> { YtMusicRepository.homeSupplement(id) } }
                },
                searches = languages.flatMap { language ->
                    listOf(
                        HitsSearch("$language Hits", "$language hit songs", SearchFilter.SONGS),
                        HitsSearch("Latest in $language", "$language new songs", SearchFilter.SONGS),
                    )
                },
                searchesFirst = true,
            )
        }
    }

    fun showVideos(force: Boolean = false) {
        val languages = activeLanguages(AppSettings.musicLanguages.value)
        if (!force && videosFor == languages && _videos.value !is UiState.Error) return
        videosFor = languages
        videosJob?.cancel()
        _videos.value = UiState.Loading
        videosJob = scope.launch {
            _videos.value = gather(
                shelves = { listOf({ YtMusicRepository.homeSupplement(EXPLORE).map { it.onlyVideos() } }) },
                searches = languages.map { language ->
                    HitsSearch("$language Music Videos", "$language official music video", SearchFilter.VIDEOS)
                } + HitsSearch("Live Performances", "live performance concert", SearchFilter.VIDEOS),
            )
        }
    }

    private class HitsSearch(val title: String, val query: String, val filter: SearchFilter)

    /** Asks for everything at once and keeps what answers; an error only when nothing does. */
    private suspend fun gather(
        shelves: () -> List<suspend () -> Result<List<HomeShelf>>>,
        searches: List<HitsSearch>,
        searchesFirst: Boolean = false,
    ): UiState<List<HomeShelf>> = coroutineScope {
        val fromPages = shelves().map { load -> async { load() } }
        val fromSearch = searches.map { search ->
            async {
                YtMusicRepository.search(search.query, search.filter).map { rows ->
                    val items = rows.mapNotNull { it.asShelfItem() }.distinctBy { it.videoId }.take(20)
                    val layout = if (search.filter == SearchFilter.VIDEOS) ShelfLayout.VIDEO else ShelfLayout.CARDS
                    if (items.isEmpty()) emptyList() else listOf(HomeShelf(search.title, items, layout = layout))
                }
            }
        }
        val ordered = if (searchesFirst) fromSearch + fromPages else fromPages + fromSearch
        val answers = ordered.awaitAll()
        val found = answers.flatMap { it.getOrDefault(emptyList()) }.filter { it.items.isNotEmpty() }
        if (found.isNotEmpty()) {
            UiState.Success(found)
        } else {
            UiState.Error(
                answers.firstNotNullOfOrNull { it.exceptionOrNull()?.message } ?: "Check your connection and try again.",
            )
        }
    }

    private companion object {
        const val NEW_RELEASES = "FEmusic_new_releases"
        const val EXPLORE = "FEmusic_explore"
    }
}

@Composable
fun rememberTvCatalog(): TvCatalog {
    val scope = rememberCoroutineScope()
    return remember { TvCatalog(scope) }
}

private fun SearchResult.asShelfItem(): ShelfItem? = when (this) {
    is SearchResult.Track -> song.toShelfItem()
    is SearchResult.TopTrack -> song.toShelfItem()
    else -> null
}

/** The videos on a run of shelves, each shelf kept under its own name. */
internal fun List<HomeShelf>.onlyVideos(): List<HomeShelf> = mapNotNull { shelf ->
    val items = if (shelf.layout == ShelfLayout.VIDEO) shelf.items.filter { it.videoId != null } else shelf.items.filter { it.isVideo }
    if (items.isEmpty()) null else shelf.copy(items = items.map { it.copy(isVideo = true) }, layout = ShelfLayout.VIDEO)
}
