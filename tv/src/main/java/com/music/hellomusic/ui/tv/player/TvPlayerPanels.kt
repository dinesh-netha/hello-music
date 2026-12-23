package com.music.hellomusic.ui.tv.player

import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.music.hellomusic.data.lyrics.LyricLine
import com.music.hellomusic.data.model.Song
import com.music.hellomusic.playback.AutoMixVisualFeed
import com.music.hellomusic.playback.AutoMixVisualPhase
import com.music.hellomusic.playback.PlaybackPosition
import com.music.hellomusic.ui.icons.HelloMusicIcons
import com.music.hellomusic.ui.player.SyncedLyricsPanel
import com.music.hellomusic.ui.tv.components.ProvideTvComfortScrolling
import com.music.hellomusic.ui.tv.components.TvEmptyState
import com.music.hellomusic.ui.tv.components.TvSongRow
import com.music.hellomusic.ui.tv.theme.TvGlass
import com.music.hellomusic.ui.tv.theme.TvType
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.sin

/** The phone's lyrics are set for arm's length; on the canvas they want a little less. */
private const val LYRIC_FONT_SCALE = 0.86f

/** The song's lyrics, following it line by line, in the phone's own lyrics view. */
@Composable
internal fun TvLyricsPanel(
    song: Song,
    lyrics: List<LyricLine>,
    looking: Boolean,
    isPlaying: Boolean,
    position: PlaybackPosition,
    onSeek: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (lyrics.isEmpty() && !looking) {
        TvEmptyState(title = "No Lyrics", message = "There are no lyrics for this song yet.", modifier = modifier)
        return
    }
    // Shrink only the glyphs: density stays whole, so the panel's dp geometry
    // still lands on pixels.
    val density = LocalDensity.current
    val lyricDensity = remember(density) {
        Density(density = density.density, fontScale = density.fontScale * LYRIC_FONT_SCALE)
    }
    CompositionLocalProvider(LocalDensity provides lyricDensity) {
        SyncedLyricsPanel(
            lines = lyrics,
            trackKey = song.videoId,
            position = position,
            looking = looking,
            isPlaying = isPlaying,
            onSeekToLine = onSeek,
            centerFocus = true,
            modifier = modifier.fillMaxSize().padding(horizontal = 14.dp),
        )
    }
}

/** What's playing next, top to bottom; choosing a song jumps to it. */
@Composable
internal fun TvQueuePanel(
    queue: List<Song>,
    currentIndex: Int,
    isPlaying: Boolean,
    autoplay: Boolean,
    onJump: (Int) -> Unit,
    onToggleAutoplay: () -> Unit,
    onSongMenu: (Song) -> Unit,
    modifier: Modifier = Modifier,
) {
    val current = remember { FocusRequester() }
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = (currentIndex - 1).coerceAtLeast(0))
    LaunchedEffect(Unit) {
        delay(60)
        runCatching { current.requestFocus() }
    }
    Column(modifier = modifier.fillMaxSize().focusGroup()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 26.dp, end = 26.dp, top = 12.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Playing Next", style = TvType.Headline, color = TvGlass.TextPrimary)
                Text(
                    text = if (autoplay) "Similar music follows the queue." else "Playback stops after the queue.",
                    style = TvType.Caption,
                    color = TvGlass.TextSecondary,
                )
            }
            TvPlayerButton(
                icon = HelloMusicIcons.Infinity,
                label = "Autoplay",
                active = autoplay,
                state = if (autoplay) "On" else "Off",
                onClick = onToggleAutoplay,
            )
        }
        ProvideTvComfortScrolling(top = 30.dp, bottom = 40.dp) {
            LazyColumn(
                state = listState,
                contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 6.dp, bottom = 40.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                itemsIndexed(queue, key = { index, song -> song.queueEntryId ?: "${song.videoId}#$index" }) { index, song ->
                    TvSongRow(
                        song = song,
                        isCurrent = index == currentIndex,
                        isPlaying = isPlaying,
                        onClick = { onJump(index) },
                        onLongClick = { onSongMenu(song) },
                        modifier = Modifier
                            .graphicsLayer { alpha = if (index < currentIndex) 0.55f else 1f }
                            .then(if (index == currentIndex) Modifier.focusRequester(current) else Modifier),
                    )
                }
            }
        }
    }
}

/**
 * AutoMix at work: two waves that start apart and run into one as the mix engine's
 * own progress says they have. Shown only while it is really blending.
 */
@Composable
internal fun TvAutoMixIndicator(modifier: Modifier = Modifier) {
    val mix by AutoMixVisualFeed.state.collectAsState()
    val now = mix?.takeIf { it.phase == AutoMixVisualPhase.MIXING } ?: return
    val progress = now.artworkProgress
    Row(
        modifier = modifier
            .drawBehind {
                drawRoundRect(Color.White.copy(alpha = 0.16f), cornerRadius = androidx.compose.ui.geometry.CornerRadius(size.height / 2f))
            }
            .padding(start = 8.dp, end = 11.dp, top = 3.dp, bottom = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        Box(
            modifier = Modifier
                .size(width = 24.dp, height = 11.dp)
                .drawBehind {
                    val apart = (1f - progress) * PI.toFloat()
                    for (wave in 0..1) {
                        var last: Offset? = null
                        for (i in 0..24) {
                            val x = i / 24f
                            val y = 0.5f + 0.36f * sin(x * 4f * PI.toFloat() + wave * apart)
                            val at = Offset(x * size.width, y * size.height)
                            last?.let { drawLine(Color.White.copy(alpha = if (wave == 0) 0.95f else 0.6f), it, at, 1.4.dp.toPx()) }
                            last = at
                        }
                    }
                },
        )
        Text("AutoMix", style = TvType.Caption, color = Color.White.copy(alpha = 0.92f), maxLines = 1)
    }
}
