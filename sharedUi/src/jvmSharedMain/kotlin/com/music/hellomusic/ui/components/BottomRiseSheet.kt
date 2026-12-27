package com.music.hellomusic.ui.components

import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.dismiss
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.offset
import com.music.hellomusic.ui.haptics.Haptic
import com.music.hellomusic.ui.haptics.rememberHaptics
import com.music.hellomusic.ui.player.PlayerBackHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * A sheet that rises from below the bottom edge of whatever it is drawn over,
 * whichever button asked for it.
 *
 * The only thing that moves is the sheet's vertical place: it starts exactly
 * its own height below the edge, decelerates into position and settles. It is
 * never scaled, and nothing behind it moves; that only dims. It leaves the way
 * it came: down, on a swipe, a tap outside it or a back press.
 *
 * Drawn in place rather than in a window of its own, so it sits over a player
 * that is already a dialog. Put it last in a [Box] that fills the screen. Not
 * composed at all while [item] is null and the exit has finished.
 *
 * @param item What the sheet is about, or null to close it. The last one is
 *   kept drawn while the sheet goes down.
 * @param surface What the sheet is made of, painted under its content: plain
 *   [containerColor] unless the caller has a material of its own.
 * @param title Names the sheet to a screen reader.
 * @param maxHeightFraction How much of the container the sheet may cover
 *   before its content has to scroll. Make the scrolling part yourself, with
 *   `Modifier.weight(1f, fill = false).verticalScroll(…)`: pulling down on it
 *   from its top pulls the sheet.
 * @param content Laid out above the navigation bar, on [surface].
 */
@Composable
fun <T : Any> BottomRiseSheet(
    item: T?,
    onDismiss: () -> Unit,
    containerColor: Color,
    reduceMotion: Boolean,
    modifier: Modifier = Modifier,
    surface: Modifier = Modifier.background(containerColor),
    title: String? = null,
    maxHeightFraction: Float = 0.72f,
    maxWidth: Dp = 640.dp,
    content: @Composable ColumnScope.(T) -> Unit,
) {
    var last by remember { mutableStateOf<T?>(null) }
    if (item != null && item != last) SideEffect { last = item }
    val shown = item ?: last ?: return
    val open = item != null

    val scope = rememberCoroutineScope()
    val haptics = rememberHaptics()
    val currentOnDismiss by rememberUpdatedState(onDismiss)
    val motion = remember { BottomRiseMotion(scope) }
    SideEffect {
        motion.reduceMotion = reduceMotion
        motion.onDismiss = { currentOnDismiss() }
        motion.onPastThreshold = { haptics.play(Haptic.Tick) }
    }
    val flingThreshold = with(LocalDensity.current) { DISMISS_VELOCITY.toPx() }
    SideEffect { motion.flingThreshold = flingThreshold }

    LaunchedEffect(open) {
        if (open) {
            motion.open()
        } else {
            motion.close()
            last = null
        }
    }
    PlayerBackHandler(enabled = open) { currentOnDismiss() }

    BoxWithConstraints(modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
        val short = maxHeight < SHORT_WINDOW
        val heightCap = maxHeight * (if (short) SHORT_WINDOW_FRACTION else maxHeightFraction)
        Box(
            Modifier
                .fillMaxSize()
                // Read while drawing, so the dim costs no recomposition.
                .drawBehind { drawRect(Color.Black, alpha = motion.scrimAlpha()) }
                // Every touch outside the sheet ends here: a tap closes it,
                // and a drag must not reach the player behind and move that.
                .then(
                    if (!open) Modifier else Modifier.pointerInput(Unit) {
                        awaitEachGesture {
                            val down = awaitFirstDown()
                            down.consume()
                            var moved = false
                            while (true) {
                                val event = awaitPointerEvent()
                                event.changes.forEach { it.consume() }
                                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                if ((change.position - down.position).getDistance() > viewConfiguration.touchSlop) {
                                    moved = true
                                }
                                if (!change.pressed) {
                                    if (!moved) currentOnDismiss()
                                    break
                                }
                            }
                        }
                    },
                ),
        )
        val navigationBar = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        Column(
            Modifier
                .widthIn(max = maxWidth)
                .fillMaxWidth()
                .heightIn(max = heightCap)
                // Placed by its own measured height, in the pass that measures
                // it: there is no frame on which the sheet has been laid out
                // but does not yet know how far down it has to wait.
                //
                // Measured an apron taller than it says it is, which hangs
                // below the edge: the settle rises past its resting place
                // without showing what is behind the sheet, and the apron is
                // the same surface, frosted or plain, as the rest of it.
                .layout { measurable, constraints ->
                    val apron = OVERSHOOT_APRON.roundToPx()
                    val placeable = measurable.measure(constraints.offset(vertical = apron))
                    val height = (placeable.height - apron).coerceAtLeast(0)
                    motion.sheetHeight = height
                    layout(placeable.width, height) {
                        placeable.placeWithLayer(0, motion.offsetPx(height)) {
                            alpha = motion.fade
                        }
                    }
                }
                .then(surface)
                .semantics {
                    isTraversalGroup = true
                    if (title != null) paneTitle = title
                    dismiss { currentOnDismiss(); true }
                }
                .nestedScroll(motion.nestedScroll)
                .draggable(
                    state = rememberDraggableState { motion.dragBy(it) },
                    orientation = Orientation.Vertical,
                    enabled = open,
                    onDragStopped = { motion.release(it) },
                )
                // The gaps between rows are the sheet's, not the player's.
                .pointerInput(Unit) {
                    awaitEachGesture { awaitFirstDown().consume() }
                }
                .padding(bottom = navigationBar + OVERSHOOT_APRON),
        ) {
            content(shown)
        }
    }
}

/** Where a [BottomRiseSheet] is, and everything that moves it. */
@Stable
internal class BottomRiseMotion(private val scope: CoroutineScope) {
    /** How far down the sheet is, in its own heights: 1 is wholly below the edge, 0 is in place. */
    var hidden by mutableFloatStateOf(1f)
        private set

    /** Only ever moves with [reduceMotion] on, when the sheet fades in place instead of travelling. */
    var fade by mutableFloatStateOf(1f)
        private set

    var reduceMotion = false
    var sheetHeight = 0
    var flingThreshold = Float.MAX_VALUE
    var onDismiss: () -> Unit = {}
    var onPastThreshold: () -> Unit = {}

    /** Whatever is moving the sheet into place, for a finger to take it over from. */
    private var settling: Job? = null

    /** On its way out, which a finger does not stop: the sheet has already been let go of. */
    private var leaving = false

    /** The finger's speed as it let go, in sheet heights a second, for the exit to carry on at. */
    private var exitVelocity = 0f
    private var pastThreshold = false

    fun offsetPx(height: Int): Int = (hidden * height).roundToInt()

    fun scrimAlpha(): Float = SCRIM_ALPHA * (1f - hidden).coerceIn(0f, 1f) * fade

    suspend fun open() {
        settling?.cancel()
        settling = currentCoroutineContext().job
        leaving = false
        exitVelocity = 0f
        pastThreshold = false
        if (reduceMotion) {
            if (hidden >= 1f) fade = 0f
            hidden = 0f
            animate(fade, 1f, animationSpec = tween(REDUCED_MS, easing = LinearEasing)) { value, _ -> fade = value }
        } else {
            fade = 1f
            animate(hidden, 0f, animationSpec = OPEN_SPEC) { value, _ -> hidden = value }
        }
    }

    suspend fun close() {
        settling?.cancel()
        settling = null
        leaving = true
        if (reduceMotion) {
            animate(fade, 0f, animationSpec = tween(REDUCED_MS, easing = LinearEasing)) { value, _ -> fade = value }
            hidden = 1f
            fade = 1f
        } else {
            animate(hidden, 1f, animationSpec = closeSpec(1f - hidden, exitVelocity)) { value, _ -> hidden = value }
            hidden = 1f
        }
        exitVelocity = 0f
    }

    /** Moves the sheet with the finger, and says how much of [delta] it took. Never above its place. */
    fun dragBy(delta: Float): Float {
        val height = sheetHeight
        if (height <= 0 || leaving) return 0f
        settling?.cancel()
        val before = hidden
        hidden = (before + delta / height).coerceIn(0f, 1f)
        val past = hidden > DISMISS_FRACTION
        if (past && !pastThreshold) onPastThreshold()
        pastThreshold = past
        return (hidden - before) * height
    }

    /** The finger let go at [velocity] pixels a second: down and out, or back into place. */
    fun release(velocity: Float) {
        val height = sheetHeight
        if (height <= 0 || leaving) return
        if (dismisses(hidden, velocity, flingThreshold)) {
            exitVelocity = (velocity / height).coerceAtLeast(0f)
            onDismiss()
        } else if (hidden != 0f) {
            settling = scope.launch {
                animate(hidden, 0f, velocity / height, OPEN_SPEC) { value, _ -> hidden = value }
            }
        }
    }

    /** Hands a list's pull past its own top to the sheet, and takes it back first on the way up. */
    val nestedScroll = object : NestedScrollConnection {
        override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset =
            if (source == NestedScrollSource.UserInput && available.y < 0f && hidden > 0f) {
                Offset(0f, dragBy(available.y))
            } else {
                Offset.Zero
            }

        // All of what is left, taken or not: past the sheet is the player's
        // own sheet, which would start closing on it.
        override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
            if (source == NestedScrollSource.UserInput && available.y > 0f) dragBy(available.y)
            return Offset(0f, available.y)
        }

        override suspend fun onPreFling(available: Velocity): Velocity {
            if (hidden <= 0f) return Velocity.Zero
            release(available.y)
            return available
        }

        override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity = available
    }
}

/** Whether letting go here closes the sheet. A flick upwards never does, however far down it is. */
internal fun dismisses(hidden: Float, velocity: Float, flingThreshold: Float): Boolean = when {
    velocity >= flingThreshold -> hidden > 0f
    velocity <= -flingThreshold -> false
    else -> hidden > DISMISS_FRACTION
}

/**
 * The exit over the [remaining] part of the sheet's height. At the finger's
 * own speed when it was thrown, else a plain acceleration out of rest.
 */
internal fun closeSpec(remaining: Float, velocity: Float): AnimationSpec<Float> {
    if (velocity > 0f && remaining > 0f) {
        val coasting = remaining / velocity * 1000f
        if (coasting <= CLOSE_MS) {
            return tween(coasting.roundToInt().coerceAtLeast(MIN_CLOSE_MS), easing = LinearEasing)
        }
        return tween(CLOSE_MS, easing = LinearOutSlowInEasing)
    }
    return tween(CLOSE_MS, easing = CloseEasing)
}

/**
 * In place a little before 300 ms, at rest by 400, passing its place by about
 * a third of a percent of its height on the way: enough to feel it land.
 */
internal val OPEN_SPEC: SpringSpec<Float> = spring(
    dampingRatio = 0.88f,
    stiffness = 400f,
    visibilityThreshold = 0.002f,
)

internal const val CLOSE_MS = 260
private const val MIN_CLOSE_MS = 90
private const val REDUCED_MS = 140
private val CloseEasing = CubicBezierEasing(0.4f, 0f, 0.8f, 0.6f)

internal const val SCRIM_ALPHA = 0.5f
internal const val DISMISS_FRACTION = 0.28f
private val DISMISS_VELOCITY = 800.dp
private val OVERSHOOT_APRON = 48.dp

/** A phone on its side: too short to give a quarter of itself away. */
private val SHORT_WINDOW = 480.dp
private const val SHORT_WINDOW_FRACTION = 0.92f
