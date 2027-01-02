package com.music.hellomusic.ui.screens

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateIntOffsetAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.round
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import coil3.compose.AsyncImage
import com.music.hellomusic.data.library.PinKind
import com.music.hellomusic.data.library.PinnedItem
import com.music.hellomusic.data.library.withMoved
import com.music.hellomusic.data.model.CARD_ART_PX
import com.music.hellomusic.data.model.artworkAt
import com.music.hellomusic.sharedui.resources.Res
import com.music.hellomusic.sharedui.resources.close
import com.music.hellomusic.sharedui.resources.move_earlier
import com.music.hellomusic.sharedui.resources.move_later
import com.music.hellomusic.sharedui.resources.pin_card_body
import com.music.hellomusic.sharedui.resources.pin_card_title
import com.music.hellomusic.sharedui.resources.unpin
import com.music.hellomusic.ui.components.LIBRARY_GRID_SPACING
import com.music.hellomusic.ui.components.thumbnailBorder
import com.music.hellomusic.ui.haptics.Haptic
import com.music.hellomusic.ui.haptics.rememberHaptics
import com.music.hellomusic.ui.icons.HelloMusicIcons
import org.jetbrains.compose.resources.stringResource
import kotlin.math.roundToInt

/** What stands where the pins will be, until there is one or it is put away. */
@Composable
internal fun PinInfoCard(onDismiss: () -> Unit, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(12.dp)
    val light = MaterialTheme.colorScheme.background.luminance() > 0.5f
    Row(
        modifier
            .fillMaxWidth()
            .shadow(
                elevation = if (light) 7.dp else 0.dp,
                shape = shape,
                ambientColor = Color.Black.copy(alpha = 0.5f),
                spotColor = Color.Black.copy(alpha = 0.5f),
            )
            .background(if (light) Color.White else MaterialTheme.colorScheme.surfaceVariant, shape)
            .border(0.5.dp, if (light) Color.Black.copy(alpha = 0.05f) else Color.White.copy(alpha = 0.10f), shape)
            .padding(start = 14.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            HelloMusicIcons.Pushpin,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(34.dp),
        )
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = stringResource(Res.string.pin_card_title),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.W700,
                letterSpacing = 0.sp,
                color = MaterialTheme.colorScheme.onBackground,
            )
            Text(
                text = stringResource(Res.string.pin_card_body),
                style = MaterialTheme.typography.bodyMedium,
                letterSpacing = 0.sp,
                lineHeight = 18.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        IconButton(onClick = onDismiss) {
            Icon(
                Icons.Rounded.Close,
                contentDescription = stringResource(Res.string.close),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

private const val PIN_COLUMNS = 3

/**
 * The pins, three to a row.
 *
 * Holding one lifts it: moved, it takes the place it is let go over and the
 * others close up around it; let go where it was, it opens its menu.
 */
@Composable
internal fun PinnedGrid(
    pins: List<PinnedItem>,
    onClick: (PinnedItem) -> Unit,
    onMenu: (PinnedItem, Rect) -> Unit,
    onUnpin: (PinnedItem) -> Unit,
    onMove: (from: Int, to: Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptics = rememberHaptics()
    val density = LocalDensity.current
    val mirrored = LocalLayoutDirection.current == LayoutDirection.Rtl
    var dragged by remember { mutableStateOf<String?>(null) }
    var drag by remember { mutableStateOf(Offset.Zero) }
    /** Where the lifted pin would land, while there is one. */
    var landing by remember { mutableStateOf(0) }
    val current by rememberUpdatedState(pins)
    val move by rememberUpdatedState(onMove)
    val menu by rememberUpdatedState(onMenu)

    BoxWithConstraints(modifier.fillMaxWidth()) {
        val cell = (maxWidth - LIBRARY_GRID_SPACING * (PIN_COLUMNS - 1)) / PIN_COLUMNS
        val label = with(density) { PIN_LABEL_LINE.toDp() } + 6.dp
        val rowHeight = cell + label + 12.dp
        val stepX = with(density) { (cell + LIBRARY_GRID_SPACING).toPx() }
        val stepY = with(density) { rowHeight.toPx() }
        fun place(index: Int) = Offset(index % PIN_COLUMNS * stepX, index / PIN_COLUMNS * stepY)

        val from = pins.indexOfFirst { it.id == dragged }
        val order = if (from < 0) pins else pins.withMoved(from, landing)
        Box(Modifier.fillMaxWidth().height(rowHeight * ((pins.size + PIN_COLUMNS - 1) / PIN_COLUMNS)))
        pins.forEachIndexed { index, pin ->
            key(pin.id) {
                val lifted = pin.id == dragged
                val slot = place(if (from < 0) index else order.indexOfFirst { it.id == pin.id }).round()
                val settled by animateIntOffsetAsState(
                    slot,
                    spring(dampingRatio = 0.86f, stiffness = Spring.StiffnessMediumLow, visibilityThreshold = IntOffset(1, 1)),
                    label = "pinSlot",
                )
                val lift by animateFloatAsState(if (lifted) 1.07f else 1f, spring(stiffness = 700f), label = "pinLift")
                var coordinates by remember { mutableStateOf<LayoutCoordinates?>(null) }
                val earlier = stringResource(Res.string.move_earlier)
                val later = stringResource(Res.string.move_later)
                val unpin = stringResource(Res.string.unpin)
                PinTile(
                    pin = pin,
                    modifier = Modifier
                        .zIndex(if (lifted) 1f else 0f)
                        .offset { if (lifted) (place(index) + drag).round() else settled }
                        .width(cell)
                        .onPlaced { coordinates = it }
                        .graphicsLayer {
                            scaleX = lift
                            scaleY = lift
                        }
                        .semantics {
                            customActions = buildList {
                                if (index > 0) add(CustomAccessibilityAction(earlier) { onMove(index, index - 1); true })
                                if (index < pins.lastIndex) add(CustomAccessibilityAction(later) { onMove(index, index + 1); true })
                                add(CustomAccessibilityAction(unpin) { onUnpin(pin); true })
                            }
                        }
                        .clickable(remember { MutableInteractionSource() }, indication = null) { onClick(pin) }
                        .pointerInput(pin.id, stepX, stepY, mirrored) {
                            detectDragGesturesAfterLongPress(
                                onDragStart = {
                                    drag = Offset.Zero
                                    landing = current.indexOfFirst { it.id == pin.id }
                                    dragged = pin.id
                                    haptics.play(Haptic.Tap)
                                },
                                onDrag = { change, amount ->
                                    change.consume()
                                    // Slots are counted from the reading edge.
                                    drag += if (mirrored) Offset(-amount.x, amount.y) else amount
                                    val start = place(current.indexOfFirst { it.id == pin.id })
                                    val column = ((start.x + drag.x) / stepX).roundToInt().coerceIn(0, PIN_COLUMNS - 1)
                                    val row = ((start.y + drag.y) / stepY).roundToInt().coerceAtLeast(0)
                                    val over = (row * PIN_COLUMNS + column).coerceAtMost(current.lastIndex)
                                    if (over != landing) {
                                        landing = over
                                        haptics.play(Haptic.Tick)
                                    }
                                },
                                onDragEnd = {
                                    val index = current.indexOfFirst { it.id == pin.id }
                                    val still = drag.getDistance() < viewConfiguration.touchSlop
                                    dragged = null
                                    if (still) {
                                        coordinates?.takeIf { it.isAttached }?.let { menu(pin, it.boundsInWindow()) }
                                    } else if (index >= 0 && index != landing) {
                                        move(index, landing)
                                    }
                                },
                                onDragCancel = { dragged = null },
                            )
                        },
                )
            }
        }
    }
}

private val PIN_LABEL_LINE = 18.sp

@Composable
private fun PinTile(pin: PinnedItem, modifier: Modifier) {
    // An artist is a face in a circle everywhere else in the app.
    val shape = if (pin.kind == PinKind.ARTIST) CircleShape else RoundedCornerShape(9.dp)
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        AsyncImage(
            model = pin.thumbnailUrl.artworkAt(CARD_ART_PX),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .clip(shape)
                .background(MaterialTheme.colorScheme.surfaceVariant)
                .thumbnailBorder(shape),
        )
        Text(
            text = pin.title,
            fontSize = 13.sp,
            lineHeight = PIN_LABEL_LINE,
            style = MaterialTheme.typography.bodyMedium,
            letterSpacing = 0.sp,
            color = MaterialTheme.colorScheme.onBackground,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 6.dp).fillMaxWidth(),
        )
    }
}
