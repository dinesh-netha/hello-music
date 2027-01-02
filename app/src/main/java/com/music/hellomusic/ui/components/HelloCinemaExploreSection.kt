package com.music.hellomusic.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.music.hellomusic.data.cinema.CinemaLanguage
import com.music.hellomusic.data.model.SearchResult
import com.music.hellomusic.data.model.Song
import com.music.hellomusic.data.model.UiState

/**
 * Reusable search launcher helper preserved for callers in MainActivity.
 */
@Composable
fun rememberCinemaSearchLauncher(
    query: String,
    results: UiState<List<SearchResult>>?,
    onNavigateAndSearch: (String) -> Unit,
    onPlayFirstSong: (Song) -> Unit,
): (String, Boolean) -> Unit {
    var pendingAutoPlayQuery by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(results, pendingAutoPlayQuery) {
        val target = pendingAutoPlayQuery ?: return@LaunchedEffect
        val items = (results as? UiState.Success)?.data ?: return@LaunchedEffect
        if (query != target) return@LaunchedEffect
        pendingAutoPlayQuery = null
        val firstSong = items.firstNotNullOfOrNull {
            when (it) {
                is SearchResult.TopTrack -> it.song
                is SearchResult.Track -> it.song
                else -> null
            }
        }
        if (firstSong != null) onPlayFirstSong(firstSong)
    }
    return { cinemaQuery, autoPlay ->
        pendingAutoPlayQuery = if (autoPlay) cinemaQuery else null
        onNavigateAndSearch(cinemaQuery)
    }
}

/**
 * Explore screen gateway into the upgraded manual-selection Hello Cinema sheet,
 * with individual language cards (no predefined actor-composer combinations).
 */
@Composable
fun HelloCinemaExploreSection(
    onCinemaSearch: (query: String, autoPlay: Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = PAGE_GUTTER, vertical = 10.dp),
    ) {
        Text(
            text = "Hello Cinema",
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
            color = MaterialTheme.colorScheme.onBackground,
        )
        Text(
            text = "Tap a language to choose Actor, Composer & BGM",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(10.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            CinemaLanguage.entries.forEach { lang ->
                Box(
                    modifier = Modifier
                        .width(156.dp)
                        .height(84.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(
                            Brush.linearGradient(
                                listOf(Color(lang.gradientStartArgb), Color(lang.gradientEndArgb)),
                            ),
                        )
                        .clickable { HelloCinemaSheetBus.open(lang) }
                        .padding(12.dp),
                    contentAlignment = Alignment.BottomStart,
                ) {
                    Column {
                        Text(
                            text = "Hello Cinema",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color(lang.eyebrowArgb),
                        )
                        Text(
                            text = lang.cardTitle,
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}
