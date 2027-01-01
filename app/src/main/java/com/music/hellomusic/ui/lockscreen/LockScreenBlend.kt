package com.music.hellomusic.ui.lockscreen

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChangeIgnoreConsumed
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.unit.dp
import com.music.hellomusic.ui.graphics.smootherStep
import kotlin.math.abs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** The photo giving way to the cover, or coming back. */
private const val GROUND_MS = 540

/** The card starts up a little after the cover does, and takes this long. */
private const val CARD_IN_MS = 420
private const val CARD_IN_DELAY_MS = 110

/** With animations reduced, everything fades where it stands. */
private const val REDUCED_MS = 180

/**
 * How long the cover may take to load before the card comes up without it. The
 * photo stays under it until then, so the wait is never spent looking at black.
 */
private const val ART_WAIT_MS = 1200L

/** How far down, as a share of its way out, the card has to be for letting go to send it off. */
private const val DISMISS_SHARE = 0.34f

/** Or how fast it has to be going, in dp per second. */
private const val DISMISS_FLING_DP_S = 620f

/** Going back up this fast on letting go means it was thought better of. */
private const val KEEP_FLING_DP_S = 200f

private val CardInEasing = CubicBezierEasing(0.16f, 1f, 0.3f, 1f)

/**
 * Where the lock screen is between the listener's photo and the music. Two
 * numbers, each picked up from wherever it is when something changes, so
 * nothing ever starts over or jumps.
 */
@Stable
internal class LockScreenBlend(
    private val scope: CoroutineScope,
    /** Starts out showing the music rather than the photo. */
    music: Boolean,
) {
    private val ground = Animatable(if (music) 1f else 0f)
    private val cardAway = Animatable(if (music) 0f else 1f)

    /** How much of the music is there: 0 is the photo alone, 1 the cover alone. */
    val music: Float get() = ground.value

    /** How far the card has gone: 0 in its place, 1 off the foot of the screen. */
    val away: Float get() = cardAway.value

    /** A finger has the card. */
    var held by mutableStateOf(false)
        private set

    /** It is moving by itself. */
    val moving: Boolean get() = ground.isRunning || cardAway.isRunning

    /** How far the card travels to be out of sight, in px. Measured as it is laid out. */
    var travel by mutableFloatStateOf(1f)

    /** The card is worth having on screen at all. */
    val cardThere: Boolean get() = cardAway.value < 1f || held

    val cardAlpha: Float get() = 1f - smootherStep(((away - 0.12f) / 0.8f).coerceIn(0f, 1f))

    private var flung = 0f

    /** Where [settle] was last sent: the music, or the photo. */
    private var toMusic = music

    /** To the music, or to the photo. [artReady] says when the cover can be drawn. */
    suspend fun settle(toMusic: Boolean, reduced: Boolean, artReady: () -> Boolean) = coroutineScope {
        this@LockScreenBlend.toMusic = toMusic
        val speed = flung
        flung = 0f
        if (toMusic) {
            if (ground.value < 1f && !artReady()) withTimeoutOrNull(ART_WAIT_MS) { snapshotFlow(artReady).first { it } }
            if (reduced) {
                launch { ground.animateTo(1f, tween(REDUCED_MS, easing = LinearEasing)) }
                launch { cardAway.animateTo(0f, tween(REDUCED_MS, easing = LinearEasing)) }
            } else {
                launch { ground.animateTo(1f, tween(GROUND_MS, easing = FastOutSlowInEasing)) }
                launch {
                    if (cardAway.value == 1f) delay(CARD_IN_DELAY_MS.toLong())
                    cardAway.animateTo(0f, tween(CARD_IN_MS, easing = CardInEasing))
                }
            }
        } else {
            val easing = if (reduced) LinearEasing else FastOutSlowInEasing
            launch { ground.animateTo(0f, tween(if (reduced) REDUCED_MS else GROUND_MS, easing = easing)) }
            launch {
                if (reduced) {
                    cardAway.animateTo(1f, tween(REDUCED_MS, easing = easing))
                } else {
                    // Out of sight in about a third of a second, sooner when thrown.
                    cardAway.animateTo(1f, spring(Spring.DampingRatioNoBouncy, 260f, 0.004f), speed / travel.coerceAtLeast(1f))
                }
            }
        }
    }

    internal fun grab(): Float {
        held = true
        return cardAway.value * travel
    }

    /** The card [px] below its place, and the photo showing by as much. */
    internal fun dragTo(px: Float) {
        val share = (px / travel.coerceAtLeast(1f)).coerceIn(0f, 1f)
        scope.launch {
            cardAway.snapTo(share)
            ground.snapTo(1f - share)
        }
    }

    /** Let go at [velocity] px a second. True if the card is to go; if not, it is on its way back. */
    internal fun release(velocity: Float, density: Float): Boolean {
        held = false
        val dpPerSecond = velocity / density
        val goes = dpPerSecond > DISMISS_FLING_DP_S || (away > DISMISS_SHARE && dpPerSecond > -KEEP_FLING_DP_S)
        if (goes) flung = velocity.coerceAtLeast(0f) else back(velocity)
        return goes
    }

    /** Let go without being sent off: back to its place, or on its way if the card left by itself meanwhile. */
    internal fun back(velocity: Float = 0f) {
        held = false
        val speed = velocity / travel.coerceAtLeast(1f)
        if (!toMusic) {
            scope.launch { cardAway.animateTo(1f, spring(Spring.DampingRatioNoBouncy, 260f, 0.004f)) }
            scope.launch { ground.animateTo(0f, tween(GROUND_MS, easing = FastOutSlowInEasing)) }
            return
        }
        scope.launch { cardAway.animateTo(0f, spring(0.82f, 380f, 0.001f), speed) }
        scope.launch { ground.animateTo(1f, spring(Spring.DampingRatioNoBouncy, 380f, 0.001f)) }
    }
}

/**
 * The blend for [mode], which moves it: to the music while there is some, to
 * the photo when there is none or it was swiped away.
 */
@Composable
internal fun rememberLockScreenBlend(
    mode: LockScreenMode,
    /** There is a photo under the music. Without one the music is all there is. */
    hasPhoto: Boolean,
    reduced: Boolean,
    artReady: () -> Boolean,
): LockScreenBlend {
    val scope = rememberCoroutineScope()
    val music = !hasPhoto || mode != LockScreenMode.WALLPAPER
    val ready by rememberUpdatedState(artReady)
    val still by rememberUpdatedState(reduced)
    val blend = remember(scope) { LockScreenBlend(scope, !hasPhoto) }
    LaunchedEffect(music) { blend.settle(music, still) { ready() } }
    return blend
}

/** [mode] with what the screen itself is doing taken into account. */
internal fun LockScreenBlend.shown(mode: LockScreenMode): LockScreenMode = when {
    held -> LockScreenMode.MUSIC_DISMISSING
    moving -> LockScreenMode.TRANSITIONING
    else -> mode
}

/**
 * The swipe down that puts a paused card away. Takes hold only of a drag that
 * is clearly downward, and only while [enabled]: a sideways one is the track
 * swipe's or the scrubber's, an upward one is nobody's here, and the unlocking
 * swipe starts below the card.
 *
 * Goes on something that stays put while the card moves, or the finger would be
 * measured against the card it is moving.
 */
internal fun Modifier.lockScreenCardDismiss(
    blend: LockScreenBlend,
    enabled: () -> Boolean,
    /** False if there was nothing to put away after all, the song having just resumed. */
    onDismiss: () -> Boolean,
): Modifier = pointerInput(blend) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        if (!enabled()) return@awaitEachGesture
        val velocity = VelocityTracker()
        velocity.addPosition(down.uptimeMillis, down.position)
        var dx = 0f
        var dy = 0f
        // Where the card was when it was caught, less the travel that decided it.
        var origin: Float? = null
        var lifted = false
        while (true) {
            val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
            val delta = change.positionChangeIgnoreConsumed()
            if (!change.pressed) {
                // Taken away by the system rather than lifted, it arrives spent.
                lifted = !change.isConsumed
                break
            }
            // Something resumed the song, from the phone or a headset.
            if (!enabled()) break
            dx += delta.x
            dy += delta.y
            velocity.addPosition(change.uptimeMillis, Offset(dx, dy))
            val from = origin
            if (from == null) {
                if (change.isConsumed) return@awaitEachGesture
                val slop = viewConfiguration.touchSlop
                if (abs(dx) > slop || dy < -slop) return@awaitEachGesture
                if (dy > slop && dy > abs(dx) * 1.3f) {
                    origin = blend.grab() - slop
                    change.consume()
                }
            } else {
                change.consume()
                blend.dragTo((from + dy).coerceAtLeast(0f))
            }
        }
        if (origin == null) return@awaitEachGesture
        when {
            lifted && enabled() -> if (blend.release(velocity.calculateVelocity().y, density) && !onDismiss()) blend.back()
            else -> blend.back()
        }
    }
}
