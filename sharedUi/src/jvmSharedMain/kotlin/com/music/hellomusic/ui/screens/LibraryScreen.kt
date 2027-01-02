package com.music.hellomusic.ui.screens

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.music.hellomusic.data.innertube.InnertubeParser
import com.music.hellomusic.data.library.PinnedItem
import com.music.hellomusic.data.library.RecentItem
import com.music.hellomusic.data.library.RecentSource
import com.music.hellomusic.data.model.CARD_ART_PX
import com.music.hellomusic.data.model.HomeShelf
import com.music.hellomusic.data.model.ShelfItem
import com.music.hellomusic.data.model.artworkAt
import com.music.hellomusic.data.settings.LibrarySort
import com.music.hellomusic.sharedui.resources.*
import com.music.hellomusic.ui.AppUi
import com.music.hellomusic.ui.components.LIBRARY_GRID_SPACING
import com.music.hellomusic.ui.components.MessageState
import com.music.hellomusic.ui.components.PAGE_GUTTER
import com.music.hellomusic.ui.components.PullToRefresh
import com.music.hellomusic.ui.components.ShimmerBox
import com.music.hellomusic.ui.components.contextClick
import com.music.hellomusic.ui.components.libraryGrid
import com.music.hellomusic.ui.components.longPressMenuClickable
import com.music.hellomusic.ui.components.thumbnailBorder
import com.music.hellomusic.ui.icons.HelloMusicIcons
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import kotlin.math.abs

/** The Library's screen margin, a touch wider than [PAGE_GUTTER]. */
val LIBRARY_GUTTER = 18.dp

/** One row of the Library's list of places. */
@Immutable
data class LibraryCategory(
    /** Stable, for remembering which are hidden and in what order. */
    val id: String,
    val title: String,
    val icon: ImageVector,
    /** Drawn in place of [icon]: a service's own mark. */
    val logo: DrawableResource? = null,
    val onClick: () -> Unit,
)

/** What the Recently Added grid has to show. */
sealed interface LibraryRecents {
    data object Loading : LibraryRecents
    /** Nothing can be listed; [actionLabel] is the way out of it. [items] are what the device has regardless. */
    data class Message(
        val text: String,
        val actionLabel: String,
        val onAction: () -> Unit,
        val items: List<RecentItem>,
    ) : LibraryRecents
    data class Ready(val items: List<RecentItem>) : LibraryRecents
}

/**
 * The Library's scroll, and where its Recently Added heading sits in it.
 *
 * Shared by the page and the heading over it ([LibraryHeading]), which is drawn
 * with the top bar: above the blur the page passes under, so out of the page.
 */
class LibraryScrollState(val grid: LazyGridState) {
    /** The Recently Added heading's place in the grid. */
    internal var headingIndex by mutableIntStateOf(Int.MAX_VALUE)

    /**
     * How far, in pixels, the Recently Added heading is below the top bar's own
     * row: zero or less once it belongs there. Null while it is further down
     * than the screen shows. [barTop] is where that row starts.
     */
    internal fun headingOffset(barTop: Float): Float? {
        val info = grid.layoutInfo
        val heading = info.visibleItemsInfo.firstOrNull { it.index == headingIndex }
        return when {
            heading != null -> heading.offset.y + info.beforeContentPadding - barTop
            grid.firstVisibleItemIndex > headingIndex -> 0f
            else -> null
        }
    }

    /** How far the page has been scrolled, counted no further than its first item. */
    internal val scrolled: Float
        get() = if (grid.firstVisibleItemIndex > 0) Float.MAX_VALUE else grid.firstVisibleItemScrollOffset.toFloat()
}

/**
 * The Library: what is pinned, the places it is divided into, and a grid of
 * what joined it last.
 *
 * Its large heading and its two buttons are not here but in the top bar, where
 * they stay within reach however far down the grid goes; see [LibraryHeading].
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryScreen(
    scroll: LibraryScrollState,
    pins: List<PinnedItem>,
    /** Whether to explain pins while there are none. */
    showPinCard: Boolean,
    onDismissPinCard: () -> Unit,
    onPinClick: (PinnedItem) -> Unit,
    /** A pin held and let go without being moved, and where it is in the window. */
    onPinMenu: (PinnedItem, Rect) -> Unit,
    onUnpin: (PinnedItem) -> Unit,
    onMovePin: (from: Int, to: Int) -> Unit,
    categories: List<LibraryCategory>,
    recents: LibraryRecents,
    /** How many songs are liked; the star answers a change to it. */
    favoriteCount: Int,
    onFavoritesClick: () -> Unit,
    onItemClick: (RecentItem) -> Unit,
    onItemLongPress: (RecentItem) -> Unit,
    refreshing: Boolean,
    onRefresh: () -> Unit,
    pullState: PullToRefreshState,
    contentPadding: PaddingValues,
    /** The top bar's row, whose height the Recently Added heading takes so the two line up. */
    barTop: Float,
    modifier: Modifier = Modifier,
) {
    val showPins = pins.isNotEmpty() || showPinCard
    val headingIndex = (if (showPins) 1 else 0) + categories.size
    SideEffect { scroll.headingIndex = headingIndex }
    PullToRefresh(refreshing = refreshing, onRefresh = onRefresh, state = pullState, modifier = modifier) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val columns = libraryGrid(maxWidth - LIBRARY_GUTTER * 2).columns
            LazyVerticalGrid(
                columns = GridCells.Fixed(columns),
                state = scroll.grid,
                contentPadding = PaddingValues(
                    start = LIBRARY_GUTTER,
                    end = LIBRARY_GUTTER,
                    top = contentPadding.calculateTopPadding(),
                    bottom = contentPadding.calculateBottomPadding(),
                ),
                horizontalArrangement = Arrangement.spacedBy(LIBRARY_GRID_SPACING),
                modifier = Modifier.fillMaxSize(),
            ) {
                if (showPins) {
                    fullWidth("pins") {
                        if (pins.isEmpty()) {
                            PinInfoCard(onDismiss = onDismissPinCard, modifier = Modifier.padding(bottom = 14.dp))
                        } else {
                            PinnedGrid(
                                pins = pins,
                                onClick = onPinClick,
                                onMenu = onPinMenu,
                                onUnpin = onUnpin,
                                onMove = onMovePin,
                                modifier = Modifier.padding(bottom = 10.dp),
                            )
                        }
                    }
                }
                categories.forEach { category ->
                    fullWidth("category:${category.id}", type = "category") {
                        CategoryRow(category, Modifier.animateItem())
                    }
                }
                fullWidth("recents") { RecentsHeading(scroll, barTop) }
                recentCards(recents, favoriteCount, onFavoritesClick, onItemClick, onItemLongPress)
            }
        }
    }
}

private fun LazyGridScope.fullWidth(
    key: String,
    type: String = key,
    content: @Composable androidx.compose.foundation.lazy.grid.LazyGridItemScope.() -> Unit,
) = item(key = key, span = { GridItemSpan(maxLineSpan) }, contentType = type) { content() }

private fun LazyGridScope.recentCards(
    recents: LibraryRecents,
    favoriteCount: Int,
    onFavoritesClick: () -> Unit,
    onItemClick: (RecentItem) -> Unit,
    onItemLongPress: (RecentItem) -> Unit,
) {
    val cards = when (recents) {
        LibraryRecents.Loading -> emptyList()
        is LibraryRecents.Message -> recents.items
        is LibraryRecents.Ready -> recents.items
    }
    // Second, beside the newest thing there is, or first with nothing to be beside.
    val lead = cards.take(1)
    if (recents == LibraryRecents.Loading) item(key = "loading:lead", contentType = "loading") { RecentSkeleton() }
    items(lead.size, key = { lead[it].key }, contentType = { "card" }) {
        RecentCard(lead[it], onItemClick, onItemLongPress, Modifier.animateItem())
    }
    item(key = "favorites", contentType = "favorites") {
        FavoriteSongsCard(favoriteCount, onFavoritesClick, Modifier.animateItem())
    }
    if (recents == LibraryRecents.Loading) {
        items(4, key = { "loading:$it" }, contentType = { "loading" }) { RecentSkeleton() }
    }
    val rest = cards.drop(1)
    items(rest.size, key = { rest[it].key }, contentType = { "card" }) {
        RecentCard(rest[it], onItemClick, onItemLongPress, Modifier.animateItem())
    }
    if (recents is LibraryRecents.Message) {
        fullWidth("message") { MessageState(recents.text, actionLabel = recents.actionLabel, onAction = recents.onAction) }
    }
}

/** Icon, name and an inset hairline, with the whole width of the screen to press. */
@Composable
private fun CategoryRow(category: LibraryCategory, modifier: Modifier = Modifier) {
    Box(
        modifier
            .bleed(LIBRARY_GUTTER)
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = category.onClick),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(horizontal = LIBRARY_GUTTER),
        ) {
            Box(Modifier.width(CATEGORY_ICON_SLOT), contentAlignment = Alignment.Center) {
                val tint = MaterialTheme.colorScheme.onBackground
                if (category.logo != null) {
                    Icon(painterResource(category.logo), null, Modifier.size(24.dp), tint)
                } else {
                    Icon(category.icon, null, Modifier.size(24.dp), tint)
                }
            }
            Spacer(Modifier.width(CATEGORY_ICON_GAP))
            Text(
                text = category.title,
                style = MaterialTheme.typography.bodyLarge,
                fontSize = 18.sp,
                letterSpacing = 0.sp,
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        HorizontalDivider(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(start = LIBRARY_GUTTER + CATEGORY_ICON_SLOT + CATEGORY_ICON_GAP, end = LIBRARY_GUTTER),
            thickness = 0.5.dp,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f),
        )
    }
}

private val CATEGORY_ICON_SLOT = 32.dp
private val CATEGORY_ICON_GAP = 10.dp

/**
 * The page's own Recently Added heading. Gives way to [LibraryHeading]'s as it
 * comes up to the top bar, at the same spot, so the blur there never reaches it.
 */
@Composable
private fun RecentsHeading(scroll: LibraryScrollState, barTop: Float) {
    Box(Modifier.fillMaxWidth().height(LIBRARY_BAR_HEIGHT), contentAlignment = Alignment.CenterStart) {
        RecentsTitle(
            Modifier
                .semantics { heading() }
                .graphicsLayer {
                    val offset = scroll.headingOffset(barTop)
                    alpha = if (offset != null && offset <= HANDOVER.toPx()) 0f else 1f
                },
        )
    }
}

@Composable
internal fun RecentsTitle(modifier: Modifier = Modifier) {
    Text(
        text = stringResource(Res.string.recently_added),
        style = MaterialTheme.typography.headlineMedium,
        fontWeight = FontWeight.W800,
        color = MaterialTheme.colorScheme.onBackground,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier,
    )
}

/** A release, playlist or song: its cover, its name, and whose it is. No plate behind it. */
@Composable
private fun RecentCard(
    recent: RecentItem,
    onClick: (RecentItem) -> Unit,
    onLongPress: (RecentItem) -> Unit,
    modifier: Modifier = Modifier,
) {
    val item = recent.item
    val artist = remember(recent) {
        when (recent.source) {
            RecentSource.ALBUM, RecentSource.SONG -> InnertubeParser.artistFromSubtitle(item.subtitle)
            // A playlist is the listener's own, or named for what it is.
            RecentSource.PLAYLIST -> ""
            RecentSource.DEVICE -> item.subtitle
        }
    }
    Column(
        modifier
            .fillMaxWidth()
            .longPressMenuClickable(onClick = { onClick(recent) }, onLongClick = { onLongPress(recent) })
            .contextClick { onLongPress(recent) }
            .padding(bottom = CARD_GAP),
    ) {
        AsyncImage(
            model = item.thumbnailUrl.artworkAt(CARD_ART_PX),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .clip(CardShape)
                .background(MaterialTheme.colorScheme.surfaceVariant)
                .thumbnailBorder(CardShape),
        )
        CardTitle(item.title, favorite = recent.favorite, downloaded = recent.downloaded)
        CardSubtitle(artist)
    }
}

/** Liked Music, as the star every favorite wears. */
@Composable
private fun FavoriteSongsCard(count: Int, onClick: () -> Unit, modifier: Modifier = Modifier) {
    // A song joining or leaving is answered by the star, once: not on arrival,
    // nor for the likes being read in a page at a time.
    val scale = remember { Animatable(1f) }
    var shown by remember { mutableIntStateOf(count) }
    LaunchedEffect(count) {
        val before = shown
        shown = count
        if (abs(count - before) != 1) return@LaunchedEffect
        scale.animateTo(1.16f, spring(stiffness = Spring.StiffnessMedium))
        scale.animateTo(1f, spring(dampingRatio = 0.42f, stiffness = Spring.StiffnessMediumLow))
    }
    Column(modifier.fillMaxWidth().clickable(onClick = onClick).padding(bottom = CARD_GAP)) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .clip(CardShape)
                .background(MaterialTheme.colorScheme.surfaceVariant)
                .border(0.5.dp, MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.25f), CardShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = HelloMusicIcons.StarFilled,
                contentDescription = null,
                tint = FavoriteRed,
                modifier = Modifier.fillMaxSize(0.7f).graphicsLayer {
                    scaleX = scale.value
                    scaleY = scale.value
                },
            )
        }
        CardTitle(stringResource(Res.string.favorite_songs), favorite = true, downloaded = false)
        CardSubtitle("")
    }
}

@Composable
private fun CardTitle(title: String, favorite: Boolean, downloaded: Boolean) {
    Row(Modifier.padding(top = 7.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = title,
            style = MaterialTheme.typography.bodyLarge,
            letterSpacing = 0.sp,
            lineHeight = 20.sp,
            color = MaterialTheme.colorScheme.onBackground,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
        )
        if (favorite) {
            Spacer(Modifier.width(3.dp))
            Icon(HelloMusicIcons.StarFilled, null, Modifier.size(13.dp), FavoriteYellow)
        }
        if (downloaded) {
            Spacer(Modifier.width(4.dp))
            Icon(
                HelloMusicIcons.Download,
                stringResource(Res.string.downloaded),
                Modifier.size(14.dp),
                MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** Always a line tall, so a row of cards ends level whether or not each has one. */
@Composable
private fun CardSubtitle(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyLarge,
        fontSize = 15.sp,
        letterSpacing = 0.sp,
        lineHeight = 19.sp,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        minLines = 1,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

@Composable
private fun RecentSkeleton() {
    Column(Modifier.fillMaxWidth().padding(bottom = CARD_GAP).graphicsLayer { alpha = 0.6f }) {
        ShimmerBox(Modifier.fillMaxWidth().aspectRatio(1f), CardShape)
        Spacer(Modifier.height(11.dp))
        ShimmerBox(Modifier.fillMaxWidth(0.7f).height(14.dp))
        Spacer(Modifier.height(21.dp))
    }
}

private val CardShape = RoundedCornerShape(9.dp)
private val CARD_GAP = 18.dp
private val FavoriteRed = Color(0xFFFF2640)
private val FavoriteYellow = Color(0xFFFFC800)

/**
 * One key per card in a shelf row, unique however the cards repeat. A lazy row
 * throws on a key it has seen twice, and two cards can share a browse id (a
 * shelf that lists one twice) or, with none, a title. Prefixed so no card's
 * key can be the row's "leading" or "trailing" card's.
 */
internal fun shelfCardKeys(items: List<ShelfItem>): List<String> {
    val seen = HashMap<String, Int>()
    return items.map { item ->
        val base = "card:" + (item.browseId ?: item.videoId ?: item.title)
        val count = (seen[base] ?: 0) + 1
        seen[base] = count
        if (count == 1) base else "$base#$count"
    }
}

/**
 * What a Library category opens onto: all of its cards at [libraryGrid]'s
 * width, run down the screen.
 */
@Composable
fun LibraryGridPage(
    shelf: HomeShelf,
    gridState: LazyGridState,
    onItemClick: (ShelfItem) -> Unit,
    onItemLongPress: (ShelfItem) -> Unit,
    contentPadding: PaddingValues,
    modifier: Modifier = Modifier,
    onNewPlaylist: (() -> Unit)? = null,
    onImportSpotifyPlaylist: (() -> Unit)? = null,
    /** Stands in for the cards while there are none: still loading, signed out, or simply empty. */
    empty: (@Composable () -> Unit)? = null,
) {
    // Re-read live rather than trusting [shelf] to already be sorted: this page
    // is opened from a snapshot (see `AppRoute.LibraryShowAll`), and a
    // pin toggled from this page's own long-press menu must move the card
    // immediately rather than waiting for the row underneath to be revisited.
    val pinnedPlaylists by AppUi.host.pinnedPlaylists.collectAsStateWithLifecycle()
    val librarySort by AppUi.host.librarySort.collectAsStateWithLifecycle()
    // Pinning wins over the default order, but an explicit sort is a stronger,
    // more deliberate signal than a pin and is left to reorder the whole grid,
    // pinned cards included.
    val sortedShelf = shelf.pinnedFirst(pinnedPlaylists).sortedForLibrary(librarySort)
    val cardKeys = remember(sortedShelf) { shelfCardKeys(sortedShelf.items) }
    BoxWithConstraints(modifier.fillMaxSize()) {
        val grid = libraryGrid(maxWidth - PAGE_GUTTER * 2)
        LazyVerticalGrid(
            columns = GridCells.Fixed(grid.columns),
            state = gridState,
            contentPadding = contentPadding,
            horizontalArrangement = Arrangement.spacedBy(LIBRARY_GRID_SPACING),
            verticalArrangement = Arrangement.spacedBy(20.dp),
            modifier = Modifier.padding(horizontal = PAGE_GUTTER),
        ) {
            item(key = "title", span = { GridItemSpan(maxLineSpan) }) {
                Text(
                    text = localizeShelfTitle(shelf.title),
                    style = MaterialTheme.typography.displayLarge,
                    color = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.semantics { heading() },
                )
            }
            if (onNewPlaylist != null) {
                item(key = "leading") {
                    NewShelfCard(
                        icon = HelloMusicIcons.Plus,
                        label = stringResource(Res.string.new_playlist),
                        subtitle = stringResource(Res.string.saved_to_youtube_music),
                        onClick = onNewPlaylist,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
            if (onImportSpotifyPlaylist != null) {
                item(key = "import") {
                    NewShelfCard(
                        icon = HelloMusicIcons.Download,
                        label = stringResource(Res.string.import_spotify),
                        subtitle = stringResource(Res.string.import_spotify_subtitle),
                        onClick = onImportSpotifyPlaylist,
                        logo = Res.drawable.spotify_logo,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
            if (sortedShelf.items.isEmpty() && empty != null) {
                item(key = "empty", span = { GridItemSpan(maxLineSpan) }) { empty() }
            }
            items(sortedShelf.items.size, key = { cardKeys[it] }) { index ->
                val item = sortedShelf.items[index]
                ShelfCard(
                    item = item,
                    onClick = { onItemClick(item) },
                    onLongPress = { onItemLongPress(item) },
                    modifier = Modifier.fillMaxWidth(),
                    isPinned = item.browseId != null && item.browseId in pinnedPlaylists,
                )
            }
        }
    }
}

/**
 * Moves whichever of this shelf's cards are in [pinned] to the front, in the
 * order they were pinned, leaving everything else in its existing order behind
 * them.
 */
private fun HomeShelf.pinnedFirst(pinned: List<String>): HomeShelf {
    if (pinned.isEmpty()) return this
    val byId = items.filter { it.browseId != null }.associateBy { it.browseId }
    val pinnedItems = pinned.mapNotNull { byId[it] }
    if (pinnedItems.isEmpty()) return this
    val pinnedSet = pinnedItems.toSet()
    return copy(items = pinnedItems + items.filter { it !in pinnedSet })
}

/**
 * A card's title is all a Library shelf carries, so [LibrarySort.DEFAULT] is
 * the only option that isn't alphabetical — everything else sorts on it.
 */
private fun HomeShelf.sortedForLibrary(sort: LibrarySort): HomeShelf = when (sort) {
    LibrarySort.DEFAULT -> this
    LibrarySort.TITLE_ASC -> copy(items = items.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.title }))
    LibrarySort.TITLE_DESC -> copy(
        items = items.sortedWith(compareByDescending(String.CASE_INSENSITIVE_ORDER) { it.title }),
    )
}
