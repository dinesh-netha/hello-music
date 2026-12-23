package com.music.hellomusic.ui.tv.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

private val Still = floatArrayOf(0.40f, 0.70f, 0.40f)

/**
 * The three bars beside the song that's playing. They move only while it plays,
 * and only in the draw phase, so a list with one in it recomposes nothing for it.
 */
@Composable
fun TvMiniEqualizer(
    isPlaying: Boolean,
    modifier: Modifier = Modifier,
    barColor: Color = Color.White,
    maxHeight: Dp = 10.dp,
    barWidth: Dp = 2.dp,
    barSpacing: Dp = 2.dp,
) {
    val moving = if (isPlaying) {
        val transition = rememberInfiniteTransition(label = "miniEq")
        listOf(Triple(0.35f, 0.95f, 420), Triple(0.85f, 0.25f, 350), Triple(0.40f, 1f, 480)).map { (from, to, ms) ->
            transition.animateFloat(from, to, infiniteRepeatable(tween(ms, easing = LinearEasing), RepeatMode.Reverse), label = "bar")
        }
    } else {
        null
    }
    Spacer(
        modifier = modifier
            .size(width = barWidth * 3 + barSpacing * 2, height = maxHeight)
            .drawBehind {
                val w = barWidth.toPx()
                repeat(3) { i ->
                    val h = size.height * (moving?.get(i)?.value ?: Still[i])
                    drawRoundRect(
                        color = barColor,
                        topLeft = Offset(i * (w + barSpacing.toPx()), size.height - h),
                        size = Size(w, h),
                        cornerRadius = CornerRadius(w * 0.6f),
                    )
                }
            },
    )
}
