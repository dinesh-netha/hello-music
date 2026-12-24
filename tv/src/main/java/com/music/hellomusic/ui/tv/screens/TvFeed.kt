package com.music.hellomusic.ui.tv.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.music.hellomusic.data.TopPicks
import com.music.hellomusic.data.model.BrowseType
import com.music.hellomusic.data.model.HomeShelf
import com.music.hellomusic.data.model.KeyedMix
import com.music.hellomusic.data.model.MoodGenre
import com.music.hellomusic.data.model.ShelfItem
import com.music.hellomusic.data.model.ShelfLayout
import com.music.hellomusic.data.model.Song
import com.music.hellomusic.data.model.TopPick
import com.music.hellomusic.data.model.TopPickKind
import com.music.hellomusic.data.model.TopPickMood
import com.music.hellomusic.ui.icons.HelloMusicIcons
import com.music.hellomusic.ui.tv.LocalTvActions
import com.music.hellomusic.ui.tv.components.ProvideTvFeedScrolling
import com.music.hellomusic.ui.tv.components.TvActivityIndicator
import com.music.hellomusic.ui.tv.components.TvChromeScrollEffect
import com.music.hellomusic.ui.tv.components.TvFeaturedCard
import com.music.hellomusic.ui.tv.components.TvLockup
import com.music.hellomusic.ui.tv.components.TvMoodCard
import com.music.hellomusic.ui.tv.components.TvShelf
import com.music.hellomusic.ui.tv.components.TvShelfPlaceholder
import com.music.hellomusic.ui.tv.mix.PersonalStationStyle
import com.music.hellomusic.ui.tv.mix.TvArtStyle
import com.music.hellomusic.ui.tv.mix.TvGeneratedArt
import com.music.hellomusic.ui.tv.mix.TvMix
import com.music.hellomusic.ui.tv.mix.TvMixKind
import com.music.hellomusic.ui.tv.mix.style
import com.music.hellomusic.ui.tv.theme.TvDimensions
import com.music.hellomusic.ui.tv.theme.TvGlass
import com.music.hellomusic.ui.tv.theme.TvType
import com.music.hellomusic.ui.tv.tvText
import com.music.hellomusic.ui.tv.tvTitle

/** One row of a page. Every page that is a run of rows is a list of these. */
@Immutable
internal sealed interface TvFeedRow {
    val title: String

    /** The large portrait cards. */
    data class Picks(override val title: String, val picks: List<TopPick>, val listener: String?) : TvFeedRow

    /** The TV's own playlists, then YouTube Music's. */
    data class Mixes(override val title: String, val mixes: List<TvMix>, val more: List<KeyedMix>) : TvFeedRow

    data class Moods(override val title: String, val moods: List<TopPickMood>, val hints: List<String>?) : TvFeedRow

    data class Genres(override val title: String, val genres: List<MoodGenre>) : TvFeedRow

    data class Shelf(val shelf: HomeShelf) : TvFeedRow {
        override val title: String get() = shelf.title
    }
}

private val TitleLine = 23.dp
private val RowTop = 11.dp
private val CategoryLine = 21.dp

/** Four across. */
private val GenreWidth = 205.dp

/**
 * A page of rows under the navigation bar. Rows and cards are composed as they
 * come near the screen; the focused row always comes to rest on one line, with the
 * next row showing at the foot of the screen.
 */
@Composable
internal fun TvFeed(
    rows: List<TvFeedRow>,
    modifier: Modifier = Modifier,
    loadingMore: Boolean = false,
    onNearEnd: (() -> Unit)? = null,
    onGenre: (MoodGenre) -> Unit = {},
    heading: String? = null,
    topContentPadding: Dp = TvDimensions.ContentTop,
) {
    val listState = rememberLazyListState()
    TvChromeScrollEffect(listState)

    if (onNearEnd != null) {
        val nearEnd by remember(listState) {
            derivedStateOf {
                val last = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
                last >= listState.layoutInfo.totalItemsCount - 3
            }
        }
        LaunchedEffect(nearEnd, rows.size) { if (nearEnd) onNearEnd() }
    }

    val picksLead = rows.firstOrNull() is TvFeedRow.Picks
    val anchor = topContentPadding + TitleLine + RowTop + if (picksLead) CategoryLine else 0.dp
    ProvideTvFeedScrolling(anchor = anchor) {
        LazyColumn(
            state = listState,
            modifier = modifier.fillMaxSize(),
            contentPadding = PaddingValues(top = topContentPadding, bottom = 150.dp),
            verticalArrangement = Arrangement.spacedBy(TvDimensions.ShelfSpacing - RowTop),
        ) {
            if (heading != null) {
                item(key = "heading", contentType = "heading") {
                    Text(
                        text = heading,
                        style = TvType.LargeTitle,
                        color = TvGlass.TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = TvDimensions.SafeMarginHorizontal),
                    )
                }
            }
            itemsIndexed(
                items = rows,
                // Two feeds can bring a shelf of the same name; its place tells them apart.
                key = { index, row -> "${row.title}#${rows.take(index).count { it.title == row.title }}" },
                contentType = { _, row ->
                    when (row) {
                        is TvFeedRow.Picks -> "picks"
                        is TvFeedRow.Shelf -> row.shelf.cardShape()
                        is TvFeedRow.Genres -> "genres"
                        else -> "lockups"
                    }
                },
            ) { _, row ->
                when (row) {
                    is TvFeedRow.Picks -> PicksRow(row)
                    is TvFeedRow.Mixes -> MixesRow(row)
                    is TvFeedRow.Moods -> MoodsRow(row)
                    is TvFeedRow.Shelf -> ShelfRow(row.shelf)
                    is TvFeedRow.Genres -> TvShelf(
                        title = row.title,
                        items = row.genres,
                        key = { "${it.browseId}|${it.params}" },
                    ) { genre ->
                        TvMoodCard(item = genre, onClick = { onGenre(genre) }, modifier = Modifier.width(GenreWidth))
                    }
                }
            }
            if (loadingMore) {
                item(key = "more", contentType = "more") {
                    Box(modifier = Modifier.fillMaxWidth().padding(19.dp), contentAlignment = Alignment.Center) {
                        TvActivityIndicator()
                    }
                }
            }
        }
    }
}

@Composable
private fun PicksRow(row: TvFeedRow.Picks) {
    val actions = LocalTvActions.current
    TvShelf(title = row.title, items = row.picks, key = { "${it.kind}:${it.title}:${it.mood}" }) { pick ->
        val text = remember(pick, row.listener) { pick.tvText(row.listener) }
        val style = pick.artStyle()
        TvFeaturedCard(
            title = text.title,
            subtitle = text.subtitle,
            category = text.category,
            artworkUrl = pick.images.firstOrNull(),
            panelColor = style?.panel,
            art = style?.let { { TvGeneratedArt(title = text.title, style = it) } },
            onClick = { actions.openPick(pick, text.title) },
        )
    }
}

/** A station named by a mood, or by the listener, has no picture of its own: it gets drawn one. */
private fun TopPick.artStyle(): TvArtStyle? = when {
    kind == TopPickKind.MOOD -> mood?.style()
    images.isNotEmpty() -> null
    kind == TopPickKind.DISCOVERY_STATION -> TvMixKind.DISCOVERY.style()
    else -> PersonalStationStyle
}

@Composable
private fun MixesRow(row: TvFeedRow.Mixes) {
    val actions = LocalTvActions.current
    val cards = remember(row) { row.mixes.map { MixCard.Own(it) } + row.more.map { MixCard.YouTube(it) } }
    TvShelf(title = row.title, items = cards, key = { it.key }) { card ->
        when (card) {
            is MixCard.Own -> TvLockup(
                title = card.mix.title,
                subtitle = null,
                artworkUrl = null,
                art = { TvMixCover(card.mix) },
                onClick = { actions.openMix(card.mix) },
            )
            is MixCard.YouTube -> TvLockup(
                title = card.mix.item.title,
                subtitle = null,
                artworkUrl = card.mix.item.thumbnailUrl,
                onClick = { actions.openItem(card.mix.item) },
            )
        }
    }
}

private sealed interface MixCard {
    val key: String

    data class Own(val mix: TvMix) : MixCard {
        override val key get() = mix.kind.name
    }

    data class YouTube(val mix: KeyedMix) : MixCard {
        override val key get() = mix.item.itemKey()
    }
}

/** A mix's cover: its own art, with AutoMix taking its colours from what it will play. */
@Composable
internal fun TvMixCover(mix: TvMix, modifier: Modifier = Modifier) {
    TvGeneratedArt(
        title = mix.title,
        style = mix.kind.style(),
        covers = if (mix.kind == TvMixKind.AUTOMIX) mix.covers else emptyList(),
        modifier = modifier,
    )
}

@Composable
private fun MoodsRow(row: TvFeedRow.Moods) {
    val actions = LocalTvActions.current
    TvShelf(title = row.title, items = row.moods, key = { it.name }) { mood ->
        val name = mood.tvTitle
        TvLockup(
            title = name,
            subtitle = "Station",
            artworkUrl = null,
            art = { TvGeneratedArt(title = name, style = mood.style()) },
            onClick = {
                val pick = row.hints?.let { TopPicks.moodStation(mood, it) } ?: TopPicks.moodStation(mood)
                actions.playStation(pick, name)
            },
        )
    }
}

/** A shelf from the music service, in whichever card suits what's on it. */
@Composable
internal fun ShelfRow(shelf: HomeShelf, modifier: Modifier = Modifier) {
    val actions = LocalTvActions.current
    val shape = remember(shelf) { shelf.cardShape() }
    TvShelf(
        title = shelf.title,
        items = shelf.items,
        key = { it.itemKey() },
        modifier = modifier,
    ) { item ->
        TvLockup(
            title = item.title,
            subtitle = if (shape == TvCardShape.ARTIST) null else item.subtitle,
            artworkUrl = item.thumbnailUrl,
            circle = shape == TvCardShape.ARTIST,
            width = if (shape == TvCardShape.VIDEO) TvDimensions.WideCardWidth else TvDimensions.CardWidth,
            aspectRatio = if (shape == TvCardShape.VIDEO) 16f / 9f else 1f,
            overlay = if (shape == TvCardShape.VIDEO) null else item.takeIf { it.isVideo }?.let { { VideoMark(Modifier.align(Alignment.BottomEnd)) } },
            onClick = { actions.openItem(item, asVideo = shape == TvCardShape.VIDEO) },
            onLongClick = item.toSong()?.let { song -> { actions.songMenu(song) } },
        )
    }
}

/** Marks a video among songs. */
@Composable
private fun VideoMark(modifier: Modifier) {
    Box(
        modifier = modifier
            .padding(7.dp)
            .size(20.dp)
            .drawBehind { drawCircle(Color.Black.copy(alpha = 0.5f)) },
        contentAlignment = Alignment.Center,
    ) {
        Icon(HelloMusicIcons.Play, contentDescription = "Video", tint = Color.White, modifier = Modifier.size(9.dp))
    }
}

internal enum class TvCardShape { SQUARE, ARTIST, VIDEO }

internal fun HomeShelf.cardShape(): TvCardShape = when {
    layout == ShelfLayout.VIDEO || (items.isNotEmpty() && items.all { it.isVideo }) -> TvCardShape.VIDEO
    items.isNotEmpty() && items.count { it.browseId?.startsWith("UC") == true } * 2 > items.size -> TvCardShape.ARTIST
    else -> TvCardShape.SQUARE
}

/** Placeholder rows while a feed loads: the featured cards, then a row of squares. */
@Composable
internal fun TvFeedLoading(modifier: Modifier = Modifier, featured: Boolean = false) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(top = TvDimensions.ContentTop + 5.dp),
        verticalArrangement = Arrangement.spacedBy(TvDimensions.ShelfSpacing),
    ) {
        if (featured) {
            TvShelfPlaceholder(
                width = TvDimensions.FeaturedWidth,
                height = TvDimensions.FeaturedWidth + TvDimensions.FeaturedPanel + CategoryLine,
                count = 5,
            )
        } else {
            TvShelfPlaceholder()
        }
        TvShelfPlaceholder()
    }
}

internal fun ShelfItem.itemKey(): String = videoId ?: browseId ?: title

internal fun ShelfItem.toSong(): Song? = videoId?.let {
    Song(videoId = it, title = title, artist = subtitle, thumbnailUrl = thumbnailUrl, isVideo = isVideo)
}

internal fun browseTypeOf(browseId: String): BrowseType = when {
    browseId.startsWith("UC") || browseId.startsWith("FEmusic_artist") -> BrowseType.ARTIST
    browseId.startsWith("MPRE") || browseId.startsWith("FEmusic_album") -> BrowseType.ALBUM
    browseId.startsWith("VL") || browseId.startsWith("PL") || browseId.startsWith("RD") || browseId == "LM" -> BrowseType.PLAYLIST
    else -> BrowseType.OTHER
}

internal fun openShelfItem(
    item: ShelfItem,
    onPlaySong: (Song) -> Unit,
    onNavigateToDetail: (browseId: String, title: String, subtitle: String, thumbnailUrl: String?, type: BrowseType) -> Unit,
) {
    val song = item.toSong()
    val browseId = item.browseId
    when {
        song != null -> onPlaySong(song)
        browseId != null -> onNavigateToDetail(browseId, item.title, item.subtitle, item.thumbnailUrl, browseTypeOf(browseId))
    }
}
