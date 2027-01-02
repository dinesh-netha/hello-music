package com.music.hellomusic.ui.tv.screens

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.music.hellomusic.data.model.HomeShelf
import com.music.hellomusic.data.model.Song
import com.music.hellomusic.data.model.UiState
import com.music.hellomusic.ui.icons.HelloMusicIcons
import com.music.hellomusic.ui.tv.LocalTvActions
import com.music.hellomusic.ui.tv.components.ProvideTvComfortScrolling
import com.music.hellomusic.ui.tv.components.TvActivityIndicator
import com.music.hellomusic.ui.tv.components.TvArtwork
import com.music.hellomusic.ui.tv.components.TvButton
import com.music.hellomusic.ui.tv.components.TvChromeScrollEffect
import com.music.hellomusic.ui.tv.components.TvEmptyState
import com.music.hellomusic.ui.tv.components.TvErrorState
import com.music.hellomusic.ui.tv.components.TvLockup
import com.music.hellomusic.ui.tv.components.TvRow
import com.music.hellomusic.ui.tv.components.TvSongRow
import com.music.hellomusic.ui.tv.components.tvArtPx
import com.music.hellomusic.ui.tv.components.tvInitialFocus
import com.music.hellomusic.ui.tv.components.tvPlatter
import com.music.hellomusic.ui.tv.focus.tvClick
import com.music.hellomusic.ui.tv.focus.tvLift
import com.music.hellomusic.ui.tv.theme.TvDimensions
import com.music.hellomusic.ui.tv.theme.TvGlass
import com.music.hellomusic.ui.tv.theme.TvType

/** What an album, playlist or mix page shows, whichever of them it is. */
internal data class TvCollection(
    val title: String,
    /** The artist, or whoever made the playlist. */
    val byline: String,
    /** Genre and year, or when it was updated; and how long it runs. */
    val facts: List<String>,
    val description: String?,
    val songs: UiState<List<Song>>,
    val artworkUrl: String?,
    /** An album numbers its tracks; a playlist shows each one's own cover. */
    val numbered: Boolean,
    val suggested: List<Song> = emptyList(),
    val sections: List<HomeShelf> = emptyList(),
    /** Whether it's in the library, or null where it can't be put there. */
    val saved: Boolean? = null,
)

private val ArtSize = 316.dp
private val ListInset = 12.dp

/**
 * An album, playlist or mix in two columns: what it is and its tracks on the left,
 * its cover and actions on the right. The cover stays where it is while the tracks
 * scroll. Right from any track goes to the actions; Left goes back to the track.
 */
@Composable
internal fun TvCollectionScreen(
    collection: TvCollection,
    playingId: String?,
    isPlaying: Boolean,
    onPlay: (List<Song>, Int) -> Unit,
    onShuffle: (List<Song>) -> Unit,
    onSongMenu: (Song) -> Unit,
    onAdd: () -> Unit,
    onMore: () -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
    onOpenArtist: (() -> Unit)? = null,
    onRequestPermission: () -> Unit = {},
    art: (@Composable () -> Unit)? = null,
) {
    val songsState = collection.songs
    val songs = (songsState as? UiState.Success)?.data.orEmpty()
    val listState = rememberLazyListState()
    TvChromeScrollEffect(listState)

    val actionsFocus = remember { FocusRequester() }
    val listFocus = remember { FocusRequester() }
    val rowFocus = remember { FocusRequester() }
    val toActions = Modifier.focusProperties { right = actionsFocus }
    var lastRow by rememberSaveable { mutableIntStateOf(0) }
    // Play pressed while the tracks are still on their way starts as they land.
    var playPending by remember { mutableStateOf(false) }
    LaunchedEffect(songs.isNotEmpty(), playPending) {
        if (playPending && songs.isNotEmpty()) {
            playPending = false
            onPlay(songs, 0)
        }
    }

    Row(modifier = modifier.fillMaxSize()) {
        Box(modifier = Modifier.weight(0.58f).fillMaxHeight()) {
            ProvideTvComfortScrolling(top = 96.dp, bottom = 84.dp) {
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxSize()
                        .focusRequester(listFocus)
                        .focusProperties { onEnter = { if (songs.isNotEmpty()) runCatching { rowFocus.requestFocus() } } }
                        .focusGroup(),
                    contentPadding = PaddingValues(
                        start = TvDimensions.SafeMarginHorizontal - ListInset,
                        end = 20.dp,
                        top = TvDimensions.ContentTop + 6.dp,
                        bottom = 60.dp,
                    ),
                ) {
                    item(key = "header", contentType = "header") {
                        CollectionHeader(collection, songs, Modifier.padding(start = ListInset, end = ListInset, bottom = 16.dp))
                    }
                    when (songsState) {
                        UiState.Loading -> item(key = "loading") {
                            Box(Modifier.fillMaxWidth().padding(top = 48.dp), contentAlignment = Alignment.Center) {
                                TvActivityIndicator()
                            }
                        }
                        is UiState.Error -> item(key = "error") {
                            if (songsState.message.contains("permission", ignoreCase = true)) {
                                TvEmptyState(
                                    title = "Allow Access to Music",
                                    message = "Hello Music needs permission to read music on this TV and on connected USB drives.",
                                    modifier = Modifier.height(224.dp),
                                    action = { TvButton(text = "Allow Access", onClick = onRequestPermission) },
                                )
                            } else {
                                TvErrorState(message = songsState.message, onRetry = onRetry, modifier = Modifier.height(224.dp))
                            }
                        }
                        is UiState.Success -> if (songs.isEmpty()) {
                            item(key = "empty") {
                                TvEmptyState(
                                    title = "No Songs",
                                    message = "There’s nothing to play here yet.",
                                    modifier = Modifier.height(208.dp),
                                )
                            }
                        } else {
                            itemsIndexed(
                                songs,
                                key = { index, song -> "${song.videoId}#$index" },
                                contentType = { _, _ -> "track" },
                            ) { index, song ->
                                TvSongRow(
                                    song = song,
                                    number = if (collection.numbered) song.trackNumber ?: (index + 1) else null,
                                    showArtwork = !collection.numbered,
                                    // An album's tracks are by the album's artist unless they say otherwise.
                                    showArtist = !collection.numbered || !collection.byline.contains(song.artist, ignoreCase = true),
                                    isCurrent = song.videoId == playingId,
                                    isPlaying = isPlaying,
                                    onClick = { onPlay(songs, index) },
                                    onLongClick = { onSongMenu(song) },
                                    modifier = toActions
                                        .then(if (index == lastRow.coerceAtMost(songs.lastIndex)) Modifier.focusRequester(rowFocus) else Modifier)
                                        .onFocusChanged { if (it.hasFocus) lastRow = index },
                                )
                            }
                        }
                    }
                    if (collection.suggested.isNotEmpty()) {
                        item(key = "suggestedTitle", contentType = "title") {
                            Text(
                                text = "Suggestions",
                                style = TvType.Headline,
                                color = TvGlass.TextPrimary,
                                modifier = Modifier.padding(start = ListInset, top = 24.dp, bottom = 6.dp),
                            )
                        }
                        itemsIndexed(
                            collection.suggested,
                            key = { index, song -> "s:${song.videoId}#$index" },
                            contentType = { _, _ -> "track" },
                        ) { index, song ->
                            TvSongRow(
                                song = song,
                                isCurrent = song.videoId == playingId,
                                isPlaying = isPlaying,
                                onClick = { onPlay(collection.suggested, index) },
                                onLongClick = { onSongMenu(song) },
                                modifier = toActions,
                            )
                        }
                    }
                    collection.sections.filter { it.items.isNotEmpty() }.forEachIndexed { index, shelf ->
                        item(key = "section#$index", contentType = "section") { CollectionShelf(shelf) }
                    }
                }
            }
        }

        Column(
            modifier = Modifier
                .weight(0.42f)
                .fillMaxHeight()
                .padding(end = TvDimensions.SafeMarginHorizontal, top = TvDimensions.ContentTop + 6.dp),
            horizontalAlignment = Alignment.End,
        ) {
            val shape = RoundedCornerShape(TvDimensions.FeaturedRadius)
            Box(modifier = Modifier.size(ArtSize).shadow(18.dp, shape)) {
                if (art != null) {
                    art()
                } else {
                    TvArtwork(
                        url = collection.artworkUrl,
                        px = tvArtPx(ArtSize),
                        shape = shape,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
            val playFocus = remember { FocusRequester() }
            Row(
                modifier = Modifier
                    .width(ArtSize)
                    .padding(top = 18.dp)
                    .focusRequester(actionsFocus)
                    .focusRestorer(playFocus)
                    .focusGroup(),
                horizontalArrangement = Arrangement.spacedBy(9.dp),
            ) {
                CollectionAction(
                    icon = if (collection.saved == true) HelloMusicIcons.Check else HelloMusicIcons.Plus,
                    label = if (collection.saved == true) "Added" else "Add",
                    onClick = onAdd,
                    enabled = collection.saved != null || songs.isNotEmpty(),
                    modifier = Modifier.weight(1f).focusProperties { left = listFocus },
                )
                CollectionAction(
                    icon = HelloMusicIcons.Shuffle,
                    label = "Shuffle",
                    onClick = { onShuffle(songs) },
                    enabled = songs.isNotEmpty(),
                    modifier = Modifier.weight(1f),
                )
                CollectionAction(
                    icon = HelloMusicIcons.Play,
                    label = "Play",
                    onClick = { if (songs.isEmpty()) playPending = songsState is UiState.Loading else onPlay(songs, 0) },
                    dimmed = songs.isEmpty(),
                    modifier = Modifier.weight(1f).focusRequester(playFocus).tvInitialFocus(),
                )
                if (onOpenArtist != null) {
                    CollectionAction(
                        icon = Icons.Rounded.Person,
                        label = "Artist",
                        description = "Go to Artist",
                        onClick = onOpenArtist,
                        modifier = Modifier.weight(1f),
                    )
                }
                CollectionAction(
                    icon = Icons.Rounded.MoreHoriz,
                    label = "More",
                    onClick = onMore,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

/** More by the artist, other versions: three across, in the width of the tracks. */
@Composable
private fun CollectionShelf(shelf: HomeShelf) {
    val actions = LocalTvActions.current
    Column(modifier = Modifier.padding(top = 22.dp)) {
        Text(
            text = shelf.title,
            style = TvType.Headline,
            color = TvGlass.TextPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = ListInset),
        )
        TvRow(items = shelf.items, key = { it.itemKey() }, leading = ListInset, trailing = 0.dp, spacing = 18.dp) { _, item ->
            TvLockup(
                title = item.title,
                subtitle = item.subtitle,
                artworkUrl = item.thumbnailUrl,
                circle = item.browseId?.startsWith("UC") == true,
                width = 140.dp,
                onClick = { actions.openItem(item) },
            )
        }
    }
}

@Composable
private fun CollectionHeader(collection: TvCollection, songs: List<Song>, modifier: Modifier) {
    Column(modifier = modifier.fillMaxWidth()) {
        Text(
            text = collection.title,
            style = TvType.LargeTitle.copy(fontSize = 27.sp, lineHeight = 31.sp),
            color = TvGlass.TextPrimary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        if (collection.byline.isNotBlank()) {
            Text(
                text = collection.byline,
                style = TvType.Body.copy(fontSize = 15.sp, lineHeight = 20.sp),
                color = TvGlass.TextPrimary.copy(alpha = 0.82f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 2.dp),
            )
        }
        // The service often counts the songs itself; said once is enough.
        val counted = collection.facts.any { fact -> fact.any(Char::isDigit) && !fact.trim().all(Char::isDigit) && !fact.startsWith("Updated") }
        val facts = collection.facts + listOfNotNull(songs.summary().takeUnless { counted })
        if (facts.isNotEmpty()) {
            Text(
                text = facts.joinToString(" · "),
                style = TvType.Caption,
                color = TvGlass.TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 3.dp),
            )
        }
        if (!collection.description.isNullOrBlank()) {
            Text(
                text = collection.description,
                style = TvType.Callout.copy(fontSize = 12.5.sp, lineHeight = 16.5.sp),
                color = TvGlass.TextSecondary,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 8.dp),
            )
        }
    }
}

/** A grey rectangular button with its name beneath, as wide as its share of the cover. */
@Composable
private fun CollectionAction(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    dimmed: Boolean = !enabled,
    description: String = label,
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    Column(modifier = modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(36.dp)
                .graphicsLayer { alpha = if (dimmed && !focused) 0.5f else 1f }
                .tvLift(interaction, RoundedCornerShape(7.dp), focusedScale = 1.10f, elevation = 12.dp)
                .tvPlatter(interaction, resting = TvGlass.Fill)
                .tvClick(interaction, enabled = enabled, onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = description,
                tint = if (focused) TvGlass.OnPlatter else TvGlass.OnFill,
                modifier = Modifier.size(16.dp).graphicsLayer { alpha = if (dimmed) 0.55f else 1f },
            )
        }
        Text(
            text = label,
            style = TvType.Caption.copy(fontSize = 10.5.sp, lineHeight = 13.sp),
            color = if (focused) TvGlass.TextPrimary else TvGlass.TextSecondary,
            textAlign = TextAlign.Center,
            maxLines = 1,
            modifier = Modifier.padding(top = 7.dp),
        )
    }
}

/** "12 songs, 45 minutes" — from the tracks' own durations. */
internal fun List<Song>.summary(): String? {
    if (isEmpty()) return null
    val totalSeconds = sumOf { song ->
        song.durationText
            ?.split(":")
            ?.mapNotNull { it.trim().toLongOrNull() }
            ?.fold(0L) { acc, part -> acc * 60 + part }
            ?: 0L
    }
    val count = if (size == 1) "1 song" else "$size songs"
    val minutes = totalSeconds / 60
    return when {
        totalSeconds <= 0 -> count
        minutes >= 60 -> "$count, ${minutes / 60} hr ${minutes % 60} min"
        else -> "$count, $minutes min"
    }
}

/** What kind of thing a subtitle names, dropped from the line: the page already says so. */
private val KindWords = setOf("album", "single", "ep", "playlist", "song", "video", "artist")

/** YouTube's "Album • Artist • 2024" taken apart into who made it and the rest. */
internal fun splitSubtitle(subtitle: String): Pair<String, List<String>> {
    val parts = subtitle.split('•', '·').map { it.trim() }.filter { it.isNotEmpty() && it.lowercase() !in KindWords }
    val byline = parts.firstOrNull { part -> part.none(Char::isDigit) } ?: parts.firstOrNull().orEmpty()
    return byline to (parts - byline)
}
