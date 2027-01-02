package com.music.hellomusic.ui.lockscreen

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.music.hellomusic.data.settings.AppSettings
import com.music.hellomusic.data.wallpaper.LockScreenGlasses
import com.music.hellomusic.data.wallpaper.LockWallpaper
import com.music.hellomusic.data.wallpaper.LockWallpaperImage
import kotlin.math.max
import kotlin.math.roundToInt

/** How much larger the photo has grown by the time the music has covered it. */
internal const val PHOTO_GROWTH = 0.04f

/**
 * The listener's photo, full screen. As the music comes it grows a touch and
 * goes soft. The softness is a second, finished picture faded in over the
 * first, so that no frame of it costs a blur.
 */
@Composable
internal fun LockScreenPhoto(image: LockWallpaperImage?, softness: () -> Float, grown: () -> Float) {
    // Only seen where the picture was not ready in time: it comes up out of the dark.
    val there by animateFloatAsState(if (image != null) 1f else 0f, tween(220), label = "lockPhoto")
    if (image == null) return
    Canvas(
        Modifier.fillMaxSize().graphicsLayer {
            alpha = there
            val scale = 1f + PHOTO_GROWTH * grown()
            scaleX = scale
            scaleY = scale
        },
    ) {
        val soft = softness().coerceIn(0f, 1f)
        if (soft < 1f) drawCovering(image.sharp)
        if (soft > 0f) drawCovering(image.soft, soft)
    }
}

/** [image] over the whole of this, in its own proportions, whatever does not fit cut off evenly. */
internal fun DrawScope.drawCovering(image: ImageBitmap, alpha: Float = 1f) {
    val scale = max(size.width / image.width, size.height / image.height)
    val w = (image.width * scale).roundToInt()
    val h = (image.height * scale).roundToInt()
    drawImage(
        image = image,
        dstOffset = IntOffset(((size.width - w) / 2).roundToInt(), ((size.height - h) / 2).roundToInt()),
        dstSize = IntSize(w, h),
        alpha = alpha,
        filterQuality = FilterQuality.Low,
    )
}

/** The glass chosen for every part of the lock screen. */
@Composable
internal fun rememberLockScreenGlasses(): LockScreenGlasses {
    val config by LockWallpaper.config.collectAsStateWithLifecycle()
    val time by AppSettings.lockScreenTimeGlass.collectAsStateWithLifecycle()
    val card by AppSettings.lockScreenCardGlass.collectAsStateWithLifecycle()
    return remember(config, time, card) { LockScreenGlasses.of(config, time, card) }
}
