package com.music.hellomusic.ui.screens

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.music.hellomusic.R
import com.music.hellomusic.data.model.PlaybackSourceType
import com.music.hellomusic.data.model.Song
import com.music.hellomusic.data.model.TopPickMood
import com.music.hellomusic.data.model.UiState
import com.music.hellomusic.data.model.playingRowMatcher
import com.music.hellomusic.data.mood.MoodBasis
import com.music.hellomusic.data.mood.MoodMix
import com.music.hellomusic.data.mood.SongIdentity
import com.music.hellomusic.data.mood.TasteStore
import com.music.hellomusic.playback.QueueShuffle
import com.music.hellomusic.playback.QueueSource
import com.music.hellomusic.ui.MainViewModel
import com.music.hellomusic.ui.components.MessageState
import com.music.hellomusic.ui.components.PAGE_GUTTER
import com.music.hellomusic.ui.components.SongRow
import com.music.hellomusic.ui.components.SongSwipe
import com.music.hellomusic.ui.components.liquidGlassRim
import com.music.hellomusic.ui.components.songListSkeleton
import com.music.hellomusic.ui.haptics.Haptic
import com.music.hellomusic.ui.haptics.rememberHaptics
import com.music.hellomusic.ui.icons.HelloMusicIcons
import com.music.hellomusic.ui.navigation.AppRoute
import com.music.hellomusic.ui.utils.rememberStretchOverscroll

/** How far down the page a mood's colour reaches. Gone by the first song: its row paints the page's own colour. */
private val WASH_HEIGHT = 330.dp
private val EMBLEM_SIZE = 104.dp

/** How much a pull of the emblem's own height grows it, and the most any pull does. */
private const val EMBLEM_STRETCH = 0.10f
private const val EMBLEM_STRETCH_MAX = 0.15f

/** Where a mood's page is scrolled to. */
@Stable
class MoodMixListStates {
    val page = LazyListState()

    /** Whether the page's own large title has gone up under the bar. */
    val scrolled: Boolean by derivedStateOf { page.firstVisibleItemIndex > 0 || page.firstVisibleItemScrollOffset > 160 }
}

/** The mood a queue was started from, by the id its songs carry, or null for any other. */
fun moodOfSource(sourceId: String?): TopPickMood? =
    sourceId?.takeIf { it.startsWith(TasteStore.MOOD_SOURCE_PREFIX) }
        ?.removePrefix(TasteStore.MOOD_SOURCE_PREFIX)
        ?.let { name -> TopPickMood.entries.firstOrNull { it.name == name } }

/**
 * A mood route's page. Its own composable, and not a branch written out in the
 * app's root, because that one is at the size limit a method can be.
 */
@Composable
fun MoodMixHost(
    route: AppRoute,
    viewModel: MainViewModel,
    listStates: MoodMixListStates,
    currentSong: Song?,
    isPlaying: Boolean,
    onPlay: (List<Song>, Int, QueueSource) -> Unit,
    onSongMenu: (Song) -> Unit,
    onSongSwipe: (Song, SongSwipe) -> Unit,
    contentPadding: PaddingValues,
) {
    val state by viewModel.moodMix.collectAsStateWithLifecycle()
    fun source(mood: TopPickMood, title: String) =
        QueueSource(title, PlaybackSourceType.HOME, TasteStore.MOOD_SOURCE_PREFIX + mood.name)
    when (route) {
        is AppRoute.MoodMix -> MoodMixPage(
            mood = route.mood,
            title = route.title,
            state = state,
            listState = listStates.page,
            currentSong = currentSong,
            isPlaying = isPlaying,
            onPlayAll = { songs ->
                // The page's order, so a shuffle left on from the last queue
                // goes off before this one is built.
                QueueShuffle.disableForNextQueue()
                onPlay(songs, 0, source(route.mood, route.title))
            },
            onShuffle = { songs ->
                QueueShuffle.enableForNextQueue()
                onPlay(songs, songs.indices.random(), source(route.mood, route.title))
            },
            onSongClick = { songs, index -> onPlay(songs, index, source(route.mood, route.title)) },
            onSongMenu = onSongMenu,
            onSongSwipe = onSongSwipe,
            onRetry = { viewModel.openMoodMix(route.mood, retry = true) },
            contentPadding = contentPadding,
        )
        else -> Unit
    }
}

/**
 * One mood's songs, picked for whoever is listening, one under another down the
 * whole page. The mood's colour washes down from the top
 * and fills Play All; everything else is the app's own.
 */
@Composable
fun MoodMixPage(
    mood: TopPickMood,
    title: String,
    state: UiState<MoodMix>,
    listState: LazyListState,
    currentSong: Song?,
    isPlaying: Boolean,
    onPlayAll: (List<Song>) -> Unit,
    onShuffle: (List<Song>) -> Unit,
    onSongClick: (List<Song>, Int) -> Unit,
    onSongMenu: (Song) -> Unit,
    onSongSwipe: (Song, SongSwipe) -> Unit,
    onRetry: () -> Unit,
    contentPadding: PaddingValues,
) {
    val mix = (state as? UiState.Success)?.data
    val songs = mix?.songs.orEmpty()
    val isCurrent = remember(songs, currentSong) { moodRowMatcher(songs, currentSong) }
    // Pulled down past its top, the page hangs the way an artist's does: the
    // mood's colour stretches to fill the space above it, and springs back.
    val stretch = rememberStretchOverscroll()
    LazyColumn(
        state = listState,
        modifier = Modifier
            .fillMaxSize()
            .moodWash(mood.accent, listState, pullPx = { stretch.pullPx }),
        contentPadding = PaddingValues(bottom = contentPadding.calculateBottomPadding()),
        overscrollEffect = stretch,
    ) {
        item(key = "head") {
            MoodHead(
                mood = mood,
                title = title,
                basis = mix?.basis,
                enabled = songs.isNotEmpty(),
                onPlayAll = { onPlayAll(songs) },
                onShuffle = { onShuffle(songs) },
                pullPx = { stretch.pullPx },
                modifier = Modifier.padding(top = contentPadding.calculateTopPadding()),
            )
        }
        when (state) {
            is UiState.Error -> item(key = "message") {
                MessageState(state.message, actionLabel = stringResource(R.string.retry), onAction = onRetry)
            }
            is UiState.Loading -> {
                item(key = "section") { SectionRow() }
                songListSkeleton(count = 8, keyPrefix = "skeleton:mood")
            }
            is UiState.Success -> {
                item(key = "section") { SectionRow() }
                items(songs.size, key = { songs[it].videoId }) { index ->
                    val song = songs[index]
                    SongRow(
                        // Drawn square like every other row, whatever the upload is.
                        song = remember(song) { song.copy(thumbnailUrl = song.squareArt(), isVideo = false) },
                        onClick = { onSongClick(songs, index) },
                        onLongPress = { onSongMenu(song) },
                        onSwipe = { onSongSwipe(song, it) },
                        isCurrent = isCurrent(song),
                        isPlaying = isCurrent(song) && isPlaying,
                        searchPlayingStyle = true,
                    )
                    if (index < songs.lastIndex) {
                        HorizontalDivider(
                            modifier = Modifier.padding(start = 82.dp),
                            thickness = 0.5.dp,
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                        )
                    }
                }
                if (mix?.loading == true) songListSkeleton(count = 3, keyPrefix = "skeleton:mood-more")
            }
        }
    }
}

/**
 * Which row is the one playing. A music video on the page plays as its song,
 * which has another id and often a longer credit, so where no row is the very
 * track, the one that is the same song is marked.
 */
internal fun moodRowMatcher(songs: List<Song>, current: Song?): (Song) -> Boolean {
    val exact = playingRowMatcher(songs, current)
    if (current == null || songs.any(exact)) return exact
    val row = songs.firstOrNull { SongIdentity.same(it, current) }
    return { it === row }
}

/**
 * A picture that fills a square. YouTube's stock still of a video is 4:3 with
 * black bars above and below; its 16:9 one has none to crop into.
 */
internal fun Song.squareArt(): String? =
    thumbnailUrl?.let { url -> if ("ytimg.com/vi" in url) url.replace(STILL, "/mqdefault.jpg") else url }

private val STILL = Regex("""/(?:[a-z]*default|hq720)\.(?:jpg|webp).*$""")

/**
 * The mood's colour falling away down the page. Drawn behind the list rather
 * than on its first item, so a pull can stretch it: its top stays at the top of
 * the screen while its foot goes down with the page. Scroll and pull are read
 * while drawing, so neither recomposes anything.
 */
@Composable
private fun Modifier.moodWash(accent: Color, listState: LazyListState, pullPx: () -> Float): Modifier {
    val strength = if (MaterialTheme.colorScheme.background.luminance() > 0.5f) 0.30f else 0.42f
    return drawBehind {
        if (listState.firstVisibleItemIndex > 0) return@drawBehind
        val top = -listState.firstVisibleItemScrollOffset.toFloat()
        val height = WASH_HEIGHT.toPx() + pullPx()
        drawRect(
            brush = Brush.verticalGradient(
                0f to accent.copy(alpha = strength),
                0.45f to accent.copy(alpha = strength * 0.45f),
                1f to accent.copy(alpha = 0f),
                startY = top,
                endY = top + height,
            ),
            topLeft = Offset(0f, top),
            size = Size(size.width, height),
        )
    }
}

@Composable
private fun MoodHead(
    mood: TopPickMood,
    title: String,
    basis: MoodBasis?,
    enabled: Boolean,
    onPlayAll: () -> Unit,
    onShuffle: () -> Unit,
    pullPx: () -> Float,
    modifier: Modifier,
) {
    Column(modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.padding(horizontal = PAGE_GUTTER, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            MoodEmblem(
                mood,
                Modifier
                    .size(EMBLEM_SIZE)
                    // Grows a little with the pull, up and into the gap before the title.
                    .graphicsLayer {
                        val grown = 1f + (pullPx() / size.height * EMBLEM_STRETCH).coerceAtMost(EMBLEM_STRETCH_MAX)
                        scaleX = grown
                        scaleY = grown
                        transformOrigin = TransformOrigin(0f, 1f)
                    }
                    .clip(RoundedCornerShape(22.dp))
                    .liquidGlassRim(RoundedCornerShape(22.dp)),
            )
            Spacer(Modifier.width(18.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.displaySmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.semantics { heading() },
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = stringResource(
                        when (basis) {
                            MoodBasis.LIBRARY -> R.string.mood_mix_from_library
                            MoodBasis.MOOD_ONLY -> R.string.mood_mix_from_mood
                            MoodBasis.HISTORY, null -> R.string.mood_mix_from_history
                        },
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Row(
            modifier = Modifier
                .padding(horizontal = PAGE_GUTTER)
                .padding(top = 8.dp, bottom = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            MoodPill(
                icon = Icons.Rounded.PlayArrow,
                label = stringResource(R.string.play_all),
                fill = mood.accent,
                enabled = enabled,
                onClick = onPlayAll,
                modifier = Modifier.weight(1f),
            )
            MoodPill(
                icon = HelloMusicIcons.Shuffle,
                label = stringResource(R.string.shuffle),
                fill = null,
                enabled = enabled,
                onClick = onShuffle,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

/**
 * Play All in the mood's colour, Shuffle in the light veil and glass rim the
 * release page's buttons wear. Neither samples the backdrop: they are on the
 * page the bars' glass is made from.
 */
@Composable
private fun MoodPill(
    icon: ImageVector,
    label: String,
    fill: Color?,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier,
) {
    val haptics = rememberHaptics()
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.96f else 1f,
        animationSpec = spring(dampingRatio = 0.6f, stiffness = Spring.StiffnessMedium),
        label = "mood pill",
    )
    val onBackground = MaterialTheme.colorScheme.onBackground
    val content = when {
        fill == null -> onBackground
        // White on the yellows and the lime would not be readable.
        fill.luminance() > 0.40f -> Color.Black
        else -> Color.White
    }
    Row(
        modifier = modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                alpha = if (enabled) 1f else 0.5f
            }
            .height(50.dp)
            .clip(CircleShape)
            .then(
                if (fill != null) {
                    Modifier.background(fill)
                } else {
                    Modifier
                        .background(onBackground.copy(alpha = 0.07f))
                        .liquidGlassRim(CircleShape)
                        .border(1.dp, onBackground.copy(alpha = 0.08f), CircleShape)
                },
            )
            .clickable(
                interactionSource = interaction,
                indication = null,
                enabled = enabled,
                role = Role.Button,
            ) {
                haptics.play(Haptic.Resume)
                onClick()
            }
            .padding(horizontal = 12.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = content, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(8.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.titleMedium,
            color = content,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun SectionRow() {
    Text(
        text = stringResource(R.string.recommended_for_you),
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.onBackground,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier
            .padding(horizontal = PAGE_GUTTER, vertical = 10.dp)
            .semantics { heading() },
    )
}
