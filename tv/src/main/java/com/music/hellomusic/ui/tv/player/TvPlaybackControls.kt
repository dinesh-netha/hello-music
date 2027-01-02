package com.music.hellomusic.ui.tv.player

import android.view.KeyEvent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import com.music.hellomusic.playback.PlaybackPosition
import com.music.hellomusic.ui.tv.components.TvActivityIndicator
import com.music.hellomusic.ui.tv.components.tvPlatter
import com.music.hellomusic.ui.tv.focus.tvClick
import com.music.hellomusic.ui.tv.focus.tvLift
import com.music.hellomusic.ui.tv.theme.TvGlass
import com.music.hellomusic.ui.tv.theme.TvType
import kotlinx.coroutines.delay

/**
 * A round control on the player. [active] fills it while its feature is on. Its
 * name appears under it on focus, since a glyph alone has to be guessed at.
 */
@Composable
internal fun TvPlayerButton(
    icon: ImageVector?,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    active: Boolean = false,
    enabled: Boolean = true,
    busy: Boolean = false,
    size: Dp = 34.dp,
    badge: String? = null,
    state: String? = null,
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val named by animateFloatAsState(if (focused) 1f else 0f, tween(160), label = "controlName")
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        Box(
            modifier = Modifier
                .size(size)
                .graphicsLayer { alpha = if (enabled) 1f else 0.4f }
                .tvLift(interaction, CircleShape, focusedScale = 1.12f, elevation = 10.dp)
                .tvPlatter(interaction, resting = if (active) Color.White.copy(alpha = 0.42f) else Color.White.copy(alpha = 0.16f))
                .tvClick(interaction, enabled = enabled, onClick = onClick)
                .semantics {
                    contentDescription = label
                    if (state != null) stateDescription = state
                },
            contentAlignment = Alignment.Center,
        ) {
            val tint = if (focused) TvGlass.OnPlatter else Color.White
            when {
                busy -> TvActivityIndicator(size = size * 0.42f, color = tint)
                icon != null -> Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(size * 0.46f))
                badge != null -> Text(badge, style = TvType.Body.copy(fontWeight = FontWeight.W700), color = tint)
            }
        }
        Text(
            text = label,
            style = TvType.Caption.copy(fontSize = 10.sp, lineHeight = 12.sp),
            color = Color.White.copy(alpha = 0.85f),
            maxLines = 1,
            softWrap = false,
            modifier = Modifier
                // Hangs below without taking part in the row's spacing.
                .layout { measurable, constraints ->
                    val placeable = measurable.measure(constraints.copy(minWidth = 0, maxWidth = 160.dp.roundToPx()))
                    layout(0, 0) { placeable.place(-placeable.width / 2, (size / 2 + 7.dp).roundToPx()) }
                }
                .graphicsLayer { alpha = named },
        )
    }
}

/** What the seek line needs to know about the song; the playhead is read as it draws. */
internal class TvSeekModel(
    val position: PlaybackPosition,
    val durationMs: Long,
    val isPlaying: Boolean,
    /** Where a scrub in progress will land. */
    val scrubTarget: Long?,
)

/**
 * The thin line along the foot of the player: elapsed time riding under the
 * playhead, time remaining at the end, and — while scrubbing — the moment it will
 * land on, in a white tag above the line.
 */
@Composable
internal fun TvSeekLine(
    model: TvSeekModel,
    focused: Boolean,
    modifier: Modifier = Modifier,
    isLoading: Boolean = false,
) {
    val tick = remember { mutableLongStateOf(0L) }
    // The line moves a few pixels a second. Ten looks a second is already smooth.
    LaunchedEffect(model.isPlaying) {
        while (model.isPlaying) {
            tick.longValue = System.nanoTime()
            delay(100)
        }
    }
    val second by remember(model.position) { derivedStateOf { model.position.positionMs / 1000L } }
    val shownMs = model.scrubTarget ?: (second * 1000L)
    val scrubbing = model.scrubTarget != null
    val thick by animateFloatAsState(if (focused || scrubbing) 1f else 0f, tween(160), label = "seekThick")
    fun fraction(ms: Long) = if (model.durationMs > 0) (ms.toFloat() / model.durationMs).coerceIn(0f, 1f) else 0f

    Column(modifier = modifier.fillMaxWidth()) {
        Box(Modifier.fillMaxWidth().height(22.dp)) {
            if (scrubbing) {
                Text(
                    text = formatClock(shownMs),
                    style = TvType.Caption.copy(fontWeight = FontWeight.W600, fontFeatureSettings = "tnum"),
                    color = TvGlass.OnPlatter,
                    modifier = Modifier
                        .ridingAt { fraction(shownMs) }
                        .drawBehind { drawRoundRect(Color.White, cornerRadius = CornerRadius(5.dp.toPx())) }
                        .padding(horizontal = 7.dp, vertical = 1.dp),
                )
            }
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(12.dp)
                .drawBehind {
                    val now = tick.longValue
                    val at = fraction(model.scrubTarget ?: livePosition(model.position, model.isPlaying, now, model.durationMs))
                    val h = lerp(2.dp.toPx(), 4.dp.toPx(), thick)
                    val top = (size.height - h) / 2f
                    val radius = CornerRadius(h / 2f)
                    drawRoundRect(Color.White.copy(alpha = 0.28f), Offset(0f, top), Size(size.width, h), radius)
                    drawRoundRect(Color.White.copy(alpha = 0.92f), Offset(0f, top), Size(size.width * at, h), radius)
                    if (thick > 0f) {
                        val r = h * 1.35f * thick
                        drawCircle(Color.White, r, Offset((size.width * at).coerceIn(r, size.width - r), size.height / 2f))
                    }
                },
        )
        Box(Modifier.fillMaxWidth().height(16.dp)) {
            val remaining = if (model.durationMs > 0) "-" + formatClock((model.durationMs - shownMs).coerceAtLeast(0L)) else ""
            val style = TvType.Caption.copy(fontSize = 10.5.sp, lineHeight = 13.sp, fontFeatureSettings = "tnum")
            Text(
                text = formatClock(second * 1000L),
                style = style,
                color = Color.White.copy(alpha = 0.78f),
                // Stops short of the time remaining rather than running into it.
                modifier = Modifier.ridingAt(endGap = 46.dp) { fraction(second * 1000L) },
            )
            Text(remaining, style = style, color = Color.White.copy(alpha = 0.78f), modifier = Modifier.align(Alignment.TopEnd))
            if (isLoading) TvActivityIndicator(size = 12.dp, color = Color.White, modifier = Modifier.align(Alignment.TopCenter))
        }
    }
}

/** Centres on a point along the line, held inside its ends. */
private fun Modifier.ridingAt(endGap: Dp = 0.dp, fraction: () -> Float): Modifier = layout { measurable, constraints ->
    val placeable = measurable.measure(constraints.copy(minWidth = 0, minHeight = 0))
    layout(constraints.maxWidth, placeable.height) {
        val last = (constraints.maxWidth - placeable.width - endGap.roundToPx()).coerceAtLeast(0)
        placeable.place((constraints.maxWidth * fraction() - placeable.width / 2f).toInt().coerceIn(0, last), 0)
    }
}

/** The seek line as a place focus can rest: Left and Right scrub, Select commits or plays and pauses. */
@Composable
internal fun TvScrubber(
    model: TvSeekModel,
    onScrub: (direction: Int, repeats: Int) -> Unit,
    onSelect: () -> Unit,
    modifier: Modifier = Modifier,
    isLoading: Boolean = false,
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    Box(
        modifier = modifier
            .onKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onKeyEvent false
                val native = event.nativeKeyEvent
                when (native.keyCode) {
                    KeyEvent.KEYCODE_DPAD_LEFT -> { onScrub(-1, native.repeatCount); true }
                    KeyEvent.KEYCODE_DPAD_RIGHT -> { onScrub(1, native.repeatCount); true }
                    KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> {
                        if (native.repeatCount == 0) onSelect()
                        true
                    }
                    else -> false
                }
            }
            .semantics { contentDescription = "Playback position" }
            .focusable(interactionSource = interaction),
    ) {
        TvSeekLine(model, focused = focused, isLoading = isLoading)
    }
}
