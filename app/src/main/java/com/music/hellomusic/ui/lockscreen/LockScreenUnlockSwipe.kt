// The unlock swipe of the lock screen player from BitChord
// (https://github.com/TeamBitChord/BitChord), GPL-3.0, commit 7709344.
// Reworked for Hello Music, January 2027.

package com.music.hellomusic.ui.lockscreen

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChangeIgnoreConsumed
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * The strip along the foot of the screen an unlocking swipe has to start in:
 * the home indicator and the round buttons, up to the edge of the media card.
 */
internal val UNLOCK_EDGE_HEIGHT = 96.dp

/** How far up the screen has to be carried for letting go to unlock. */
private val UNLOCK_DISTANCE = 110.dp

/** A flick upward this fast unlocks however short it was, in dp per second. */
private const val UNLOCK_FLING_DP_S = 500f

/** Moving back down this fast on letting go means it was thought better of. */
private const val CANCEL_FLING_DP_S = 250f

/**
 * How long an unlock may go unanswered while this window still has the focus
 * (no PIN pad over it) before the player comes back. Some ROMs never say that
 * an unlock failed, and the clock and the card would otherwise stay away.
 */
private const val UNANSWERED_MS = 2500L

/** Where the swipe has carried the lock screen, and whether it has asked to unlock. */
@Stable
internal class LockScreenUnlockSwipe(private val scope: CoroutineScope) {
    private val offset = Animatable(0f)

    /** How far the screen has moved, in px: 0 at rest, negative upward. */
    val lift: Float get() = offset.value

    /** An unlock has been asked for and not yet called off. */
    var unlocking by mutableStateOf(false)
        private set

    /**
     * The phone is open already, so the whole lock screen moves as one sheet and
     * uncovers what is behind it. Otherwise only the clock and the card move, and
     * the cover blurs for the PIN pad that comes next. As on an iPhone.
     */
    var sheet by mutableStateOf(false)
        private set

    /** A finger has taken hold; [opens] says whether letting go opens the phone at once. */
    fun grab(opens: Boolean) {
        // Never changed half way: one that is still dropping back stays as it was.
        if (offset.value > -1f) sheet = opens
    }

    fun dragTo(y: Float) {
        scope.launch { offset.snapTo(y.coerceAtMost(0f)) }
    }

    /** Back into place, carrying on at the finger's [velocity]. */
    fun settle(velocity: Float = 0f) {
        unlocking = false
        scope.launch {
            offset.animateTo(0f, spring(dampingRatio = 0.86f, stiffness = 380f), initialVelocity = velocity)
        }
    }

    /** Off the top of a screen [height] px tall, carrying on at the finger's [velocity]. */
    fun leave(height: Float, velocity: Float) {
        unlocking = true
        scope.launch { away(height, velocity) }
    }

    /** The phone has opened without a swipe: the sheet goes up by itself. */
    suspend fun open(height: Float) {
        unlocking = true
        if (offset.value > -1f) sheet = true
        away(height, 0f)
    }

    private suspend fun away(height: Float, velocity: Float) {
        offset.animateTo(
            -height * LEAVE_SHARE,
            spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = LEAVE_STIFFNESS, visibilityThreshold = 2f),
            initialVelocity = velocity.coerceAtMost(0f),
        )
    }
}

/** A little past the top edge, so that the spring's slow end is out of sight. */
private const val LEAVE_SHARE = 1.06f

/** Gone in a little under half a second. */
private const val LEAVE_STIFFNESS = 210f

/**
 * [unlockCancels] is bumped each time an unlock is called off (Cancel on the PIN pad).
 * Once [unlocked], the answer has come and the player is only waiting to close.
 */
@Composable
internal fun rememberLockScreenUnlockSwipe(unlockCancels: Int, unlocked: Boolean): LockScreenUnlockSwipe {
    val scope = rememberCoroutineScope()
    val swipe = remember(scope) { LockScreenUnlockSwipe(scope) }
    LaunchedEffect(unlockCancels) { if (unlockCancels > 0) swipe.settle() }
    val focused = LocalWindowInfo.current.isWindowFocused
    LaunchedEffect(swipe.unlocking, focused, unlocked) {
        if (swipe.unlocking && focused && !unlocked) {
            delay(UNANSWERED_MS)
            swipe.settle()
        }
    }
    return swipe
}

/**
 * The swipe up from the foot of the screen, as on an iPhone: the lock screen
 * goes with the finger, then either leaves or drops back when it is let go.
 * A drag that starts above [UNLOCK_EDGE_HEIGHT] does nothing here.
 */
internal fun Modifier.lockScreenUnlockSwipe(
    swipe: LockScreenUnlockSwipe,
    /** The phone is open already, so the swipe goes straight through. */
    opens: () -> Boolean,
    onUnlock: () -> Unit,
): Modifier = pointerInput(swipe) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        if (swipe.unlocking || down.position.y < size.height - UNLOCK_EDGE_HEIGHT.toPx()) return@awaitEachGesture
        val velocity = VelocityTracker()
        velocity.addPosition(down.uptimeMillis, down.position)
        var dx = 0f
        var dy = 0f
        var claimed = false
        // What the finger's travel is measured from once claimed, so the
        // screen starts moving from where it is rather than jumping the slop.
        var origin = 0f
        var carried = 0f
        while (true) {
            val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
            if (!change.pressed) break
            if (!claimed && change.isConsumed) return@awaitEachGesture
            val delta = change.positionChangeIgnoreConsumed()
            dx += delta.x
            dy += delta.y
            velocity.addPosition(change.uptimeMillis, change.position)
            if (!claimed && -dy > viewConfiguration.touchSlop && abs(dy) > abs(dx) * 1.2f) {
                claimed = true
                swipe.grab(opens())
                origin = -viewConfiguration.touchSlop - swipe.lift
            }
            if (claimed) {
                change.consume()
                carried = (dy - origin).coerceAtMost(0f)
                swipe.dragTo(carried)
            }
        }
        if (!claimed) return@awaitEachGesture
        val speed = velocity.calculateVelocity().y
        val dpPerSecond = speed / density
        val unlock = dpPerSecond < -UNLOCK_FLING_DP_S ||
            (-carried >= UNLOCK_DISTANCE.toPx() && dpPerSecond < CANCEL_FLING_DP_S)
        if (unlock) {
            swipe.leave(size.height.toFloat(), speed)
            onUnlock()
        } else {
            swipe.settle(speed)
        }
    }
}
