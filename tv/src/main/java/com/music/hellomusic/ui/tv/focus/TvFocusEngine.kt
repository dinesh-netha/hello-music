package com.music.hellomusic.ui.tv.focus

import android.app.ActivityManager
import android.content.Context
import android.os.SystemClock
import android.view.KeyEvent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.music.hellomusic.data.settings.AppSettings
import com.music.hellomusic.ui.tv.components.LocalTvChrome
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow

/**
 * What the focus engine may spend on a focused element. Reduced motion is the
 * listener's own setting; [lowPower] is the television's: Android's low-RAM
 * class, where many of the cheap sticks sit.
 */
data class TvMotionPolicy(val reduced: Boolean, val lowPower: Boolean) {
    /** The tilt and the travelling highlight, on top of the lift itself. */
    val parallax: Boolean get() = !reduced && !lowPower
}

val LocalTvMotion = staticCompositionLocalOf { TvMotionPolicy(reduced = false, lowPower = false) }

/**
 * The remote, as focused elements feel it. The screen's root feeds it every
 * directional press; the focused element leans the way it was pushed and settles
 * back — the remote's stand-in for a finger resting on a touch surface.
 */
@Stable
class TvFocusEngine {
    private val _pushes = MutableSharedFlow<Offset>(extraBufferCapacity = 4)
    val pushes: SharedFlow<Offset> = _pushes.asSharedFlow()

    /** The last direction pressed, which is the direction focus is travelling in. */
    var travel: Offset by mutableStateOf(Offset.Zero)
        private set

    fun push(keyCode: Int) {
        val direction = when (keyCode) {
            KeyEvent.KEYCODE_DPAD_LEFT -> Offset(-1f, 0f)
            KeyEvent.KEYCODE_DPAD_RIGHT -> Offset(1f, 0f)
            KeyEvent.KEYCODE_DPAD_UP -> Offset(0f, -1f)
            KeyEvent.KEYCODE_DPAD_DOWN -> Offset(0f, 1f)
            else -> return
        }
        travel = direction
        _pushes.tryEmit(direction)
    }
}

val LocalTvFocusEngine = staticCompositionLocalOf { TvFocusEngine() }

/** Watches the remote for [engine] without consuming anything. */
fun Modifier.tvFocusInput(engine: TvFocusEngine): Modifier = onPreviewKeyEvent { event ->
    if (event.type == KeyEventType.KeyDown) engine.push(event.nativeKeyEvent.keyCode)
    false
}

@Composable
fun ProvideTvFocusEngine(engine: TvFocusEngine, content: @Composable () -> Unit) {
    val context = LocalContext.current
    val lowPower = remember(context) {
        (context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager)?.isLowRamDevice == true
    }
    val reduced by AppSettings.reduceAnimation.collectAsState()
    CompositionLocalProvider(
        LocalTvFocusEngine provides engine,
        LocalTvMotion provides TvMotionPolicy(reduced = reduced, lowPower = lowPower),
        content = content,
    )
}

// A lift that arrives in about a quarter of a second with the least hint of give.
private val LiftSpring = spring<Float>(dampingRatio = 0.78f, stiffness = 480f)
private val LiftDpSpring = spring<Dp>(dampingRatio = 1f, stiffness = 480f)
private val TiltSpring = spring<Offset>(dampingRatio = 0.62f, stiffness = 170f)
private const val TILT_DEGREES = 5f

/**
 * tvOS focus: the focused element lifts towards the viewer — it grows, brightens
 * and casts a soft shadow — and is never outlined. With [parallax] (artwork) it
 * also tips towards the direction focus arrived from, and a soft highlight
 * crosses it as it settles.
 *
 * Everything lives on one render layer and is read in the draw phase, so focus
 * moves recompose nothing beneath this modifier and move no neighbour.
 */
@Composable
fun Modifier.tvLift(
    interactionSource: MutableInteractionSource,
    shape: Shape,
    focusedScale: Float = 1.08f,
    elevation: Dp = 14.dp,
    parallax: Boolean = false,
): Modifier {
    val focused by interactionSource.collectIsFocusedAsState()
    val pressed by interactionSource.collectIsPressedAsState()
    val motion = LocalTvMotion.current
    val chrome = LocalTvChrome.current
    val requester = remember { FocusRequester() }
    LaunchedEffect(focused) { if (focused) chrome.lastFocused = requester }

    fun <T> spec(moving: AnimationSpec<T>): AnimationSpec<T> = if (motion.reduced) snap() else moving
    val scale = animateFloatAsState(
        targetValue = when {
            pressed -> 1f + (focusedScale - 1f) * 0.35f
            focused -> focusedScale
            else -> 1f
        },
        animationSpec = spec(LiftSpring),
        label = "tvLiftScale",
    )
    val shadow = animateDpAsState(
        targetValue = if (focused && !pressed) elevation else 0.dp,
        animationSpec = spec(LiftDpSpring),
        label = "tvLiftShadow",
    )
    val tilts = parallax && motion.parallax
    val glow = animateFloatAsState(
        targetValue = if (focused && parallax) 1f else 0f,
        animationSpec = spec(tween(200)),
        label = "tvLiftGlow",
    )
    val tilt = remember { Animatable(Offset.Zero, Offset.VectorConverter) }
    if (tilts) {
        val engine = LocalTvFocusEngine.current
        LaunchedEffect(focused) {
            if (!focused) {
                tilt.animateTo(Offset.Zero, TiltSpring)
                return@LaunchedEffect
            }
            tilt.snapTo(engine.travel * -1f)
            tilt.animateTo(Offset.Zero, TiltSpring)
            // A push that leaves focus where it is (the end of a row) leans the card.
            engine.pushes.collect { push ->
                tilt.animateTo(push * 0.9f, spring(stiffness = Spring.StiffnessMedium))
                tilt.animateTo(Offset.Zero, TiltSpring)
            }
        }
    }

    return this
        .focusRequester(requester)
        .zIndex(if (focused) 1f else 0f)
        .graphicsLayer {
            scaleX = scale.value
            scaleY = scale.value
            if (tilts) {
                rotationY = tilt.value.x * TILT_DEGREES
                rotationX = -tilt.value.y * TILT_DEGREES
                cameraDistance = 14f
            }
            shadowElevation = shadow.value.toPx()
            this.shape = shape
            clip = true
            ambientShadowColor = Color.Black
            spotShadowColor = Color.Black
        }
        .then(
            if (!parallax) {
                Modifier
            } else {
                Modifier.drawWithContent {
                    drawContent()
                    val g = glow.value
                    if (g <= 0f) return@drawWithContent
                    // Rests just inside the top-left corner, as if lit from above,
                    // and rides the tilt across the artwork.
                    val at = tilt.value
                    drawRect(
                        brush = Brush.radialGradient(
                            0f to Color.White.copy(alpha = 0.24f * g),
                            0.45f to Color.White.copy(alpha = 0.09f * g),
                            1f to Color.White.copy(alpha = 0.03f * g),
                            center = Offset(
                                size.width * (0.24f + at.x * 0.55f),
                                size.height * (0.06f + at.y * 0.55f),
                            ),
                            radius = size.maxDimension * 0.85f,
                        ),
                        blendMode = BlendMode.SrcOver,
                    )
                }
            },
        )
}

/**
 * One select, one action: a second press inside this window is the remote's
 * bounce (or an impatient thumb on a page that's still arriving), not a request.
 */
internal object TvSelectGuard {
    private const val WINDOW_MS = 220L
    internal var clock: () -> Long = SystemClock::uptimeMillis
    private var last = -WINDOW_MS

    fun accept(): Boolean {
        val now = clock()
        if (now - last in 0 until WINDOW_MS) return false
        last = now
        return true
    }
}

/** Click (and optional long-press) with no ripple; on TV this is also the focus target. */
@OptIn(ExperimentalFoundationApi::class)
fun Modifier.tvClick(
    interactionSource: MutableInteractionSource,
    enabled: Boolean = true,
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit,
): Modifier = combinedClickable(
    interactionSource = interactionSource,
    indication = null,
    enabled = enabled,
    onLongClick = onLongClick,
    onClick = { if (TvSelectGuard.accept()) onClick() },
)
