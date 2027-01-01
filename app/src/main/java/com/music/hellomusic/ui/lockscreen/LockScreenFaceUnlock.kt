// Draws "Face ID" from LottieFiles (https://lottiefiles.com/free-animation/face-id-PMErkbyvGy),
// Lottie Simple License, kept in assets/face_unlock.json. Opacities its exporter left
// as null after the rings have faded are 0 there, or Lottie for Android refuses the file.
// The blurs' two drop-down settings are typed as such, or it takes them for the blur itself.

package com.music.hellomusic.ui.lockscreen

import android.content.Context
import android.hardware.biometrics.BiometricManager
import android.os.Build
import androidx.annotation.VisibleForTesting
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.airbnb.lottie.LottieComposition
import com.airbnb.lottie.LottieCompositionFactory
import com.airbnb.lottie.LottieDrawable
import com.music.hellomusic.island.IslandDisplay
import kotlin.math.max
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val ASSET = "face_unlock.json"

/** The part of the animation that is played: it holds still before and after. */
private const val FIRST_FRAME = 8f
private const val LAST_FRAME = 128f

/** How long that takes: one and a half times as fast as it was drawn, so that nobody waits for it. */
internal const val FACE_UNLOCK_MS = 1330L

/** From here on it only shrinks back into the camera, and the screen can start to leave. */
private const val CLOSING_SHARE = 0.84f

// Where the black pill lies in the animation's own 440 x 370 frame.
private const val PILL_X = 219f
private const val PILL_Y = 76f
private const val PILL_HEIGHT = 73f

/**
 * The face unlock animation: a black pill round the front camera that grows
 * into a square, where green rings close into a tick, and shrinks back. Runs
 * once each time [play] turns true, tells [onClosing] when it has shown its tick, and draws nothing the rest of the time.
 */
@Composable
internal fun LockScreenFaceUnlock(play: Boolean, modifier: Modifier = Modifier, onClosing: () -> Unit = {}) {
    val context = LocalContext.current
    val composition by produceState<LottieComposition?>(null) {
        value = withContext(Dispatchers.IO) { LottieCompositionFactory.fromAssetSync(context, ASSET).value }
    }
    val share = remember { Animatable(0f) }
    val closing by rememberUpdatedState(onClosing)
    LaunchedEffect(play, composition != null) {
        share.snapTo(0f)
        if (play && composition != null) {
            share.animateTo(CLOSING_SHARE, tween((FACE_UNLOCK_MS * CLOSING_SHARE).toInt(), easing = LinearEasing))
            closing()
            share.animateTo(1f, tween((FACE_UNLOCK_MS * (1f - CLOSING_SHARE)).toInt(), easing = LinearEasing))
        }
    }
    FaceUnlockDrawing(composition, { share.value }, modifier)
}

/** [composition] at [share] of what is played of it, over the front camera. */
@VisibleForTesting
@Composable
internal fun FaceUnlockDrawing(composition: LottieComposition?, share: () -> Float, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val screen = remember(context) { IslandDisplay.read(context) }
    val drawable = remember(composition) {
        composition?.let { LottieDrawable().apply { setComposition(it) } }
    }
    Canvas(modifier.fillMaxSize()) {
        val at = share()
        if (drawable == null || at <= 0f || at >= 1f) return@Canvas
        val camera = screen.camera
        val pill = max((camera?.height ?: 0f) + 10.dp.toPx(), 34.dp.toPx())
        val scale = pill / PILL_HEIGHT
        val x = camera?.centerX ?: (size.width / 2)
        // Never so high that the pill runs off the top of the screen.
        val y = max(camera?.centerY ?: (screen.statusBarHeight / 2f), pill / 2 + 2.dp.toPx())
        drawable.setBounds(0, 0, drawable.intrinsicWidth, drawable.intrinsicHeight)
        drawable.progress = (FIRST_FRAME + (LAST_FRAME - FIRST_FRAME) * at) / composition!!.endFrame
        // Grows out of the camera at the start and back into it at the end.
        val shown = (at / 0.08f).coerceAtMost(1f) * ((1f - at) / 0.06f).coerceAtMost(1f)
        drawIntoCanvas {
            val canvas = it.nativeCanvas
            canvas.save()
            canvas.translate(x, y)
            canvas.scale(scale * shown, scale * shown)
            // The drawable works in its own pixels, which are the frame's times its size over the frame's.
            val own = drawable.intrinsicWidth / FRAME_WIDTH
            canvas.scale(1f / own, 1f / own)
            canvas.translate(-PILL_X * own, -PILL_Y * own)
            drawable.draw(canvas)
            canvas.restore()
        }
    }
}

private const val FRAME_WIDTH = 440f

/**
 * Whether the phone was opened just now by a face or a fingerprint rather than
 * by a PIN, pattern or password. [since] is when the lock screen came up, in
 * elapsed real time.
 *
 * Android 15 and later say when each of the two kinds was last accepted, which
 * is as near as an app can get: none is told a face from a fingerprint. Before
 * that nothing is known, and the answer is no.
 */
internal fun openedByBiometric(context: Context, since: Long): Boolean {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.VANILLA_ICE_CREAM) return false
    return runCatching {
        val manager = context.getSystemService(BiometricManager::class.java)
        val biometric = manager.getLastAuthenticationTime(BiometricManager.Authenticators.BIOMETRIC_STRONG)
        val credential = manager.getLastAuthenticationTime(BiometricManager.Authenticators.DEVICE_CREDENTIAL)
        biometric >= since && biometric > credential
    }.getOrDefault(false)
}
