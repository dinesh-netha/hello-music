package com.music.hellomusic.ui.tv.screens

import androidx.collection.LruCache
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.music.hellomusic.data.YtMusicRepository
import com.music.hellomusic.data.model.DetailPage
import com.music.hellomusic.data.model.HomeShelf
import com.music.hellomusic.data.model.ShelfItem
import com.music.hellomusic.data.model.Song
import com.music.hellomusic.data.model.UiState
import com.music.hellomusic.ui.icons.HelloMusicIcons
import com.music.hellomusic.ui.tv.LocalTvActions
import com.music.hellomusic.ui.tv.components.ProvideTvComfortScrolling
import com.music.hellomusic.ui.tv.components.TvActivityIndicator
import com.music.hellomusic.ui.tv.components.TvArtwork
import com.music.hellomusic.ui.tv.components.TvChromeScrollEffect
import com.music.hellomusic.ui.tv.components.TvErrorState
import com.music.hellomusic.ui.tv.components.TvExplicitBadge
import com.music.hellomusic.ui.tv.components.TvLockup
import com.music.hellomusic.ui.tv.components.TvMarqueeText
import com.music.hellomusic.ui.tv.components.TvMiniEqualizer
import com.music.hellomusic.ui.tv.components.TvRow
import com.music.hellomusic.ui.tv.components.TvShelf
import com.music.hellomusic.ui.tv.components.TvShelfTitle
import com.music.hellomusic.ui.tv.components.tvArtPx
import com.music.hellomusic.ui.tv.components.tvInitialFocus
import com.music.hellomusic.ui.tv.components.tvPlatter
import com.music.hellomusic.ui.tv.focus.tvClick
import com.music.hellomusic.ui.tv.focus.tvLift
import com.music.hellomusic.ui.tv.theme.TvDimensions
import com.music.hellomusic.ui.tv.theme.TvGlass
import com.music.hellomusic.ui.tv.theme.TvType
import kotlinx.coroutines.launch

/** Top Songs stops here, as on the phone: past twenty the list would bury the releases. */
private const val MaxTopSongs = 20

/** Top Songs is two rows high, beside the latest release, and pages sideways. */
private const val SongsPerColumn = 2
private val TopSongWidth = 262.dp
private val TopSongHeight = 88.dp
private val LatestWidth = 252.dp
private const val MaxEssentials = 6

/**
 * An artist: the name with its Play button, the newest release beside the top
 * songs, the albums those songs come from as editorial cards, then every shelf
 * YouTube Music has — albums, singles, videos, playlists, similar artists — and
 * what's known about them.
 */
@Composable
internal fun TvArtistContent(
    page: DetailPage?,
    title: String,
    artworkUrl: String?,
    playingId: String?,
    isPlaying: Boolean,
    onPlay: (List<Song>, Int) -> Unit,
    onShuffle: (List<Song>) -> Unit,
    onToggleSubscription: () -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val actions = LocalTvActions.current
    val songs = (page?.songs as? UiState.Success)?.data.orEmpty()
    val sections = page?.sections.orEmpty()
    val latest = remember(sections) { sections.topRelease() }
    val essentials = remember(sections, songs) { essentialAlbums(sections, songs) }
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    TvChromeScrollEffect(listState)
    val toTop: () -> Unit = { scope.launch { listState.animateScrollToItem(0) } }

    ProvideTvComfortScrolling(top = 96.dp, bottom = 77.dp) {
        LazyColumn(
            state = listState,
            modifier = modifier.fillMaxSize(),
            contentPadding = PaddingValues(top = TvDimensions.ContentTop, bottom = 60.dp),
            verticalArrangement = Arrangement.spacedBy(TvDimensions.ShelfSpacing - 8.dp),
        ) {
            item(key = "name", contentType = "name") {
                ArtistHeader(
                    name = title,
                    artworkUrl = artworkUrl,
                    stats = listOfNotNull(page?.monthlyListenerCount, page?.subscriberCountText).joinToString(" · "),
                    canPlay = songs.isNotEmpty(),
                    subscribed = page?.subscription?.subscribed,
                    onPlay = { onPlay(songs, 0) },
                    onShuffle = { onShuffle(songs) },
                    onToggleSubscription = onToggleSubscription,
                    onFocused = toTop,
                )
            }

            when (val state = page?.songs) {
                null, UiState.Loading -> item(key = "loading") {
                    Box(Modifier.fillMaxWidth().padding(48.dp), contentAlignment = Alignment.Center) {
                        TvActivityIndicator()
                    }
                }
                is UiState.Error -> item(key = "error") {
                    TvErrorState(message = state.message, onRetry = onRetry, modifier = Modifier.height(208.dp))
                }
                is UiState.Success -> Unit
            }

            if (latest != null || songs.isNotEmpty()) {
                item(key = "lead", contentType = "lead") {
                    Row(modifier = Modifier.fillMaxWidth().onFocusChanged { if (it.hasFocus) toTop() }) {
                        if (latest != null) {
                            Column(modifier = Modifier.padding(start = TvDimensions.SafeMarginHorizontal)) {
                                LeadTitle("Latest Release")
                                LatestRelease(
                                    item = latest,
                                    onClick = { actions.openItem(latest) },
                                    modifier = Modifier.padding(top = 11.dp, bottom = 8.dp),
                                )
                            }
                        }
                        if (songs.isNotEmpty()) {
                            val top = remember(songs) { songs.take(MaxTopSongs) }
                            val columns = remember(top) { top.chunked(SongsPerColumn) }
                            val lead = if (latest != null) 32.dp else TvDimensions.SafeMarginHorizontal
                            Column(modifier = Modifier.weight(1f)) {
                                LeadTitle("Top Songs", Modifier.padding(start = lead))
                                TvRow(
                                    items = columns,
                                    key = { it.first().videoId },
                                    leading = lead,
                                    spacing = 14.dp,
                                    top = 11.dp,
                                    bottom = 8.dp,
                                ) { _, column ->
                                    Column(
                                        modifier = Modifier.width(TopSongWidth),
                                        verticalArrangement = Arrangement.spacedBy(12.dp),
                                    ) {
                                        column.forEach { song ->
                                            TopSong(
                                                song = song,
                                                isCurrent = song.videoId == playingId,
                                                isPlaying = isPlaying,
                                                onClick = { onPlay(top, top.indexOf(song)) },
                                                onLongClick = { actions.songMenu(song) },
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (essentials.isNotEmpty()) {
                item(key = "essentials", contentType = "essentials") {
                    TvShelf(title = "Essential Albums", items = essentials, key = { it.itemKey() }) { album ->
                        EssentialAlbum(album, onClick = { actions.openItem(album) })
                    }
                }
            }

            sections.forEachIndexed { index, shelf ->
                if (shelf.items.isEmpty()) return@forEachIndexed
                item(key = "section#$index", contentType = shelf.cardShape()) {
                    if (shelf.isPlaylists()) {
                        TvShelf(title = shelf.title, items = shelf.items, key = { it.itemKey() }) { item ->
                            TvLockup(
                                title = item.title,
                                subtitle = item.subtitle,
                                artworkUrl = item.thumbnailUrl,
                                width = TvDimensions.FeaturedWidth,
                                onClick = { actions.openItem(item) },
                            )
                        }
                    } else {
                        ShelfRow(if (shelf.cardShape() == TvCardShape.ARTIST) shelf.copy(title = "Similar Artists") else shelf)
                    }
                }
            }

            val about = page?.description?.takeIf { it.isNotBlank() }
            if (about != null) {
                item(key = "about", contentType = "about") {
                    Column {
                        TvShelfTitle(title = "About $title")
                        TvAbout(
                            text = about,
                            stats = listOfNotNull(page.monthlyListenerCount, page.subscriberCountText),
                            modifier = Modifier.padding(
                                start = TvDimensions.SafeMarginHorizontal - 13.dp,
                                end = TvDimensions.SafeMarginHorizontal,
                                top = 8.dp,
                            ),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LeadTitle(text: String, modifier: Modifier = Modifier) {
    Text(text = text, style = TvType.Headline, color = TvGlass.TextPrimary, maxLines = 1, modifier = modifier)
}

@Composable
private fun ArtistHeader(
    name: String,
    artworkUrl: String?,
    stats: String,
    canPlay: Boolean,
    subscribed: Boolean?,
    onPlay: () -> Unit,
    onShuffle: () -> Unit,
    onToggleSubscription: () -> Unit,
    onFocused: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = TvDimensions.SafeMarginHorizontal)
            .onFocusChanged { if (it.hasFocus) onFocused() }
            .focusGroup(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        RoundAction(
            icon = HelloMusicIcons.Play,
            description = "Play",
            size = 46.dp,
            dimmed = !canPlay,
            onClick = { if (canPlay) onPlay() },
            modifier = Modifier.tvInitialFocus(),
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = name,
                style = TvType.LargeTitle.copy(fontSize = 34.sp, lineHeight = 39.sp, fontWeight = FontWeight.W800),
                color = TvGlass.TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (stats.isNotBlank()) {
                Text(text = stats, style = TvType.Caption, color = TvGlass.TextSecondary, maxLines = 1)
            }
        }
        RoundAction(HelloMusicIcons.Shuffle, "Shuffle", size = 36.dp, dimmed = !canPlay, onClick = { if (canPlay) onShuffle() })
        if (subscribed != null) {
            RoundAction(
                icon = if (subscribed) HelloMusicIcons.StarFilled else HelloMusicIcons.Star,
                description = if (subscribed) "Unsubscribe" else "Subscribe",
                size = 36.dp,
                onClick = onToggleSubscription,
            )
        }
        TvArtwork(url = artworkUrl, shape = CircleShape, px = tvArtPx(56.dp), modifier = Modifier.size(56.dp))
    }
}

@Composable
private fun RoundAction(
    icon: ImageVector,
    description: String,
    size: Dp,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    dimmed: Boolean = false,
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    Box(
        modifier = modifier
            .size(size)
            .tvLift(interaction, CircleShape, focusedScale = 1.12f, elevation = 13.dp)
            .tvPlatter(interaction, resting = TvGlass.Fill)
            .tvClick(interaction, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = description,
            tint = if (focused) TvGlass.OnPlatter else TvGlass.OnFill,
            modifier = Modifier.size(size * 0.42f).graphicsLayer { alpha = if (dimmed) 0.5f else 1f },
        )
    }
}

/** The newest release: its cover beside what it is, as tall as the two rows of songs next to it. */
@Composable
private fun LatestRelease(item: ShelfItem, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    Column(
        modifier = modifier
            .width(LatestWidth)
            .height(TopSongHeight * 2 + 12.dp)
            .tvLift(interaction, RoundedCornerShape(10.dp), focusedScale = 1.05f, elevation = 16.dp, parallax = true)
            .tvPlatter(interaction, resting = TvGlass.Wash)
            .tvClick(interaction, onClick = onClick)
            .padding(12.dp),
    ) {
        TvArtwork(url = item.thumbnailUrl, px = tvArtPx(116.dp), shape = RoundedCornerShape(6.dp), modifier = Modifier.size(116.dp))
        Spacer(Modifier.weight(1f))
        TvMarqueeText(
            text = item.title,
            style = TvType.CardTitle.copy(fontWeight = FontWeight.W600),
            color = if (focused) TvGlass.OnPlatter else TvGlass.TextPrimary,
            focused = focused,
            textAlign = androidx.compose.ui.text.style.TextAlign.Start,
        )
        Text(
            text = item.subtitle,
            style = TvType.Caption,
            color = if (focused) TvGlass.OnPlatterSecondary else TvGlass.TextSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun TopSong(song: Song, isCurrent: Boolean, isPlaying: Boolean, onClick: () -> Unit, onLongClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val secondary = if (focused) TvGlass.OnPlatterSecondary else TvGlass.TextSecondary
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(TopSongHeight)
            .tvLift(interaction, RoundedCornerShape(10.dp), focusedScale = 1.05f, elevation = 14.dp)
            .tvPlatter(interaction, resting = TvGlass.Wash)
            .tvClick(interaction, onLongClick = onLongClick, onClick = onClick)
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(modifier = Modifier.size(68.dp), contentAlignment = Alignment.Center) {
            TvArtwork(url = song.thumbnailUrl, px = tvArtPx(68.dp), shape = RoundedCornerShape(5.dp), modifier = Modifier.fillMaxSize())
            if (isCurrent) TvMiniEqualizer(isPlaying = isPlaying, barColor = Color.White)
        }
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                TvMarqueeText(
                    text = song.title,
                    style = TvType.CardTitle,
                    color = if (focused) TvGlass.OnPlatter else TvGlass.TextPrimary,
                    focused = focused,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Start,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (song.isExplicit == true) TvExplicitBadge(color = secondary)
            }
            Text(
                text = song.albumName?.takeIf { it.isNotBlank() } ?: song.artist,
                style = TvType.Caption,
                color = secondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** An album worth a paragraph: its cover, its name, and what YouTube Music's editors wrote about it. */
@Composable
private fun EssentialAlbum(item: ShelfItem, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val blurb by produceState(item.browseId?.let(AlbumBlurbs::cached), item.browseId) {
        value = item.browseId?.let { AlbumBlurbs.of(it) }
    }
    Row(
        modifier = Modifier
            .width(430.dp)
            .height(172.dp)
            .tvLift(interaction, RoundedCornerShape(10.dp), focusedScale = 1.05f, elevation = 18.dp, parallax = true)
            .tvPlatter(interaction, resting = TvGlass.Wash)
            .tvClick(interaction, onClick = onClick),
    ) {
        TvArtwork(url = item.thumbnailUrl, px = tvArtPx(172.dp), shape = RoundedCornerShape(0.dp), modifier = Modifier.size(172.dp))
        Column(
            modifier = Modifier.weight(1f).fillMaxHeight().padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.Center,
        ) {
            Text(
                text = item.title,
                style = TvType.Headline.copy(fontSize = 16.sp, lineHeight = 20.sp),
                color = if (focused) TvGlass.OnPlatter else TvGlass.TextPrimary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = item.subtitle,
                style = TvType.Caption,
                color = if (focused) TvGlass.OnPlatterSecondary else TvGlass.TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 2.dp),
            )
            blurb?.takeIf { it.isNotBlank() }?.let { text ->
                Text(
                    text = text,
                    style = TvType.Caption.copy(lineHeight = 15.5.sp),
                    color = if (focused) TvGlass.OnPlatterSecondary else TvGlass.TextSecondary,
                    maxLines = 5,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
        }
    }
}

/** Album descriptions, asked for as each card comes on screen and kept for the session. */
private object AlbumBlurbs {
    private val seen = LruCache<String, String>(64)
    fun cached(browseId: String): String? = seen.get(browseId)

    suspend fun of(browseId: String): String? = seen.get(browseId)
        ?: YtMusicRepository.browseSongs(browseId).getOrNull()?.let { page ->
            page.description.orEmpty().also { seen.put(browseId, it) }
        }
}

/**
 * The albums the artist's top songs are on, most-represented first — the closest
 * thing to "essential" that comes from listening rather than from opinion. Topped
 * up in YouTube Music's own order when there are fewer than three.
 */
internal fun essentialAlbums(sections: List<HomeShelf>, songs: List<Song>): List<ShelfItem> {
    val albums = sections.filter { it.cardShape() == TvCardShape.SQUARE }
        .flatMap { it.items }
        .filter { it.browseId?.startsWith("MPRE") == true }
        .distinctBy { it.browseId }
    if (albums.size < 3) return emptyList()
    val weight = songs.groupingBy { it.albumId }.eachCount()
    val ranked = albums.filter { it.browseId in weight }.sortedByDescending { weight[it.browseId] }
    return (ranked + albums).distinctBy { it.browseId }.take(maxOf(3, ranked.size).coerceAtMost(MaxEssentials))
}

private fun HomeShelf.isPlaylists(): Boolean =
    items.isNotEmpty() && items.all { it.videoId == null && it.browseId?.startsWith("VL") == true }

/**
 * The blurb and the counts. Focusable, so the remote can reach the foot of the
 * page at all; select opens the whole text.
 */
@Composable
private fun TvAbout(text: String?, stats: List<String>, modifier: Modifier = Modifier) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    var expanded by remember { mutableStateOf(false) }
    Column(
        modifier = modifier
            .widthIn(max = 656.dp)
            .heightIn(min = 42.dp)
            .tvLift(interaction, RoundedCornerShape(13.dp), focusedScale = 1.02f, elevation = 11.dp)
            .tvPlatter(interaction, resting = Color.Transparent)
            .tvClick(interaction, onClick = { expanded = !expanded })
            .padding(13.dp),
    ) {
        if (text != null) {
            Text(
                text = text,
                style = TvType.Callout,
                color = if (focused) TvGlass.OnPlatter else TvGlass.TextSecondary,
                maxLines = if (expanded) Int.MAX_VALUE else 5,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (stats.isNotEmpty()) {
            if (text != null) Spacer(Modifier.height(10.dp))
            Text(
                text = stats.joinToString(" · "),
                style = TvType.Callout.copy(fontWeight = FontWeight.W600),
                color = if (focused) TvGlass.OnPlatter else TvGlass.TextPrimary,
            )
        }
    }
}

/**
 * The newest release on an artist's shelves — the phone's rule: only an `MPRE…`
 * id is a release, newest by the year in its subtitle, ties in YouTube's order.
 */
private fun List<HomeShelf>.topRelease(): ShelfItem? =
    asSequence()
        .flatMap { it.items.asSequence() }
        .filter { it.browseId?.startsWith("MPRE") == true }
        .withIndex()
        .maxWithOrNull(
            compareBy<IndexedValue<ShelfItem>> { it.value.releaseYear() ?: 0 }
                .thenByDescending { it.index },
        )?.value

private val ReleaseYear = Regex("""\b(19|20)\d{2}\b""")

private fun ShelfItem.releaseYear(): Int? =
    ReleaseYear.findAll(subtitle).lastOrNull()?.value?.toIntOrNull()
