package com.music.hellomusic.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.IndicationNodeFactory
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.layout
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch

/** The blue every control in Settings is set in: switches, radio marks, sliders. */
val SettingsBlue = Color(0xFF008AFF)

/**
 * The palette and type of Settings and every page opened from it: a plain
 * white or black page, soft grey groups, and one blue for whatever is on.
 *
 * Put round the page rather than passed to each part of it, so a page asks
 * [MaterialTheme] for its colours as any other does and comes out in these.
 * Presses are answered by [RowHighlight] in place of the ripple.
 */
@Composable
fun SettingsTheme(content: @Composable () -> Unit) {
    val base = MaterialTheme.colorScheme
    val dark = base.background.luminance() < 0.5f
    val colors = remember(base, dark) {
        base.copy(
            primary = SettingsBlue,
            onPrimary = Color.White,
            background = if (dark) Color.Black else Color.White,
            surfaceVariant = if (dark) Color(0xFF1C1C1E) else Color(0xFFF2F2F7),
            onSurfaceVariant = if (dark) Color(0xFF98989F) else Color(0xFF8E8E93),
            outline = if (dark) Color(0xFF38383A) else Color(0xFFE5E5EA),
            error = if (dark) Color(0xFFFF453A) else Color(0xFFFF3B30),
            // Dialogs, and the unselected chips on Dynamic Island's page.
            surfaceContainerHigh = if (dark) Color(0xFF1C1C1E) else Color.White,
            surfaceContainerHighest = if (dark) Color(0xFF38383A) else Color(0xFFE5E5EA),
        )
    }
    val type = MaterialTheme.typography
    val typography = remember(type) {
        type.copy(
            bodyLarge = type.bodyLarge.copy(fontSize = 17.sp, lineHeight = 22.sp),
            bodyMedium = type.bodyMedium.copy(fontSize = 14.sp, lineHeight = 19.sp),
        )
    }
    MaterialTheme(colorScheme = colors, typography = typography) {
        val highlight = remember(dark) { RowHighlight(if (dark) Color.White else Color.Black) }
        CompositionLocalProvider(LocalIndication provides highlight, content = content)
    }
}

/** A pressed row: a faint wash over it, in quickly and out gently. */
private data class RowHighlight(private val color: Color) : IndicationNodeFactory {
    override fun create(interactionSource: InteractionSource): DelegatableNode = Node(interactionSource, color)

    private class Node(
        private val interactions: InteractionSource,
        private val color: Color,
    ) : Modifier.Node(), DrawModifierNode {
        private val strength = Animatable(0f)

        override fun onAttach() {
            coroutineScope.launch {
                interactions.interactions.collect { interaction ->
                    when (interaction) {
                        is PressInteraction.Press -> fadeTo(PRESSED_ALPHA, 90)
                        is PressInteraction.Release, is PressInteraction.Cancel -> fadeTo(0f, 260)
                    }
                }
            }
        }

        private fun fadeTo(target: Float, millis: Int) {
            coroutineScope.launch { strength.animateTo(target, tween(millis)) { invalidateDraw() } }
        }

        override fun ContentDrawScope.draw() {
            drawContent()
            if (strength.value > 0f) drawRect(color, alpha = strength.value)
        }
    }

    private companion object {
        const val PRESSED_ALPHA = 0.07f
    }
}

/**
 * The mark on a list of options: an open ring, or a blue one around a dot for
 * the option in force. Drawing only — the row it sits in owns the tap and says
 * which option is selected.
 */
@Composable
fun SettingsRadio(selected: Boolean, modifier: Modifier = Modifier) {
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val fill by animateFloatAsState(
        targetValue = if (selected) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.7f, stiffness = 600f),
        label = "settingsRadioDot",
    )
    val ring by animateColorAsState(
        targetValue = when {
            selected -> MaterialTheme.colorScheme.primary
            dark -> Color(0xFF48484A)
            else -> Color(0xFFD9D9DE)
        },
        animationSpec = tween(200),
        label = "settingsRadioRing",
    )
    Canvas(modifier.size(20.dp)) {
        val stroke = 2.dp.toPx()
        drawCircle(ring, radius = (size.minDimension - stroke) / 2f, style = Stroke(stroke))
        if (fill > 0f) drawCircle(ring, radius = size.minDimension * 0.26f * fill)
    }
}

/** Settings' slider: a thin blue track and the switch's white thumb, which grows a little while held. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    valueRange: ClosedFloatingPointRange<Float>,
    modifier: Modifier = Modifier,
    steps: Int = 0,
    enabled: Boolean = true,
) {
    val interaction = remember { MutableInteractionSource() }
    val dragged by interaction.collectIsDraggedAsState()
    val pressed by interaction.collectIsPressedAsState()
    val grip by animateFloatAsState(
        targetValue = if (dragged || pressed) 1.12f else 1f,
        animationSpec = spring(dampingRatio = 0.7f, stiffness = 700f),
        label = "settingsSliderThumb",
    )
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val inactive = if (dark) Color(0xFF48484A) else Color(0xFFD9D9DE)
    val colors = SliderDefaults.colors(
        activeTrackColor = MaterialTheme.colorScheme.primary,
        inactiveTrackColor = inactive,
        disabledActiveTrackColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.4f),
        disabledInactiveTrackColor = inactive.copy(alpha = 0.5f),
    )
    Slider(
        value = value,
        onValueChange = onValueChange,
        valueRange = valueRange,
        steps = steps,
        enabled = enabled,
        interactionSource = interaction,
        thumb = {
            Box(
                Modifier
                    .graphicsLayer {
                        scaleX = grip
                        scaleY = grip
                    }
                    .size(24.dp)
                    .shadow(3.dp, CircleShape)
                    .background(Color.White, CircleShape),
            )
        },
        // Bare track: the step ticks and the end-stop dot are noise when the
        // value is already spelled out on the line above.
        track = { state ->
            SliderDefaults.Track(
                sliderState = state,
                modifier = Modifier.height(4.dp),
                enabled = enabled,
                colors = colors,
                drawStopIndicator = null,
                drawTick = { _, _ -> },
                thumbTrackGapSize = 0.dp,
            )
        },
        // Material insets the track by half a thumb; widened by as much, it
        // starts and ends on the line of the text above it.
        modifier = modifier.layout { measurable, constraints ->
            val overhang = 12.dp.roundToPx()
            val placeable = measurable.measure(
                constraints.copy(
                    minWidth = constraints.maxWidth + overhang * 2,
                    maxWidth = constraints.maxWidth + overhang * 2,
                ),
            )
            layout(constraints.maxWidth, placeable.height) { placeable.placeRelative(-overhang, 0) }
        },
    )
}

/**
 * Lays the content out no taller than [max], centred, letting the rest of it
 * overhang: a switch keeps its full 48dp touch target without a one-line row
 * growing to the height of that target.
 */
internal fun Modifier.overhang(max: Dp): Modifier = layout { measurable, constraints ->
    val placeable = measurable.measure(constraints.copy(minHeight = 0))
    val height = placeable.height.coerceAtMost(max.roundToPx())
    layout(placeable.width, height) { placeable.placeRelative(0, (height - placeable.height) / 2) }
}
