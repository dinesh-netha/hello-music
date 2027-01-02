package com.music.hellomusic.ui.components

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.max
import kotlin.math.roundToInt

private data class SingAlongWord(
    val text: String,
    val glow: Boolean,
    val startSec: Float,
    val durationSec: Float,
)

private data class SingAlongLine(
    val words: List<SingAlongWord>,
    val totalSec: Float,
)

private val DefaultLyrics = listOf(
    "*Hello *Music,",
    "Each *beat *feels *better",
    "every *tap, every *beat",
    "made to keep you *listening",
    "*HEAR *THE *WHOLE *PICTURE",
)

private const val SEC_PER_CHAR = 0.085f
private const val LINE_GAP_SEC = 0.6f
private const val ROW_HEIGHT_DP = 44f
private val ScrollEasing = CubicBezierEasing(0.2f, 0.8f, 0.2f, 1f)

/**
 * Animated Sing-Along version & developer card placed at the bottom of Settings.
 * Automatically displays [versionName] (from `BuildConfig.VERSION_NAME`).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SingAlongVersionCard(
    versionName: String,
    developer: String = "Dinesh",
    availableUpdateVersion: String? = null,
    checkingUpdates: Boolean = false,
    onBadgeClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val lines = remember {
        DefaultLyrics.map { rawLine ->
            var t = 0f
            val words = rawLine.trim().split(Regex("\\s+")).map { raw ->
                val glow = raw.startsWith("*")
                val word = raw.removePrefix("*")
                val dur = max(0.22f, word.length * SEC_PER_CHAR) * if (glow) 1.8f else 1f
                SingAlongWord(word, glow, t, dur).also { t += dur }
            }
            SingAlongLine(words = words, totalSec = t + LINE_GAP_SEC)
        }
    }
    val totalDuration = remember(lines) { lines.sumOf { it.totalSec.toDouble() }.toFloat().coerceAtLeast(1f) }

    // Continuous frame clock for smooth word-by-word wipe.
    var elapsedSec by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(totalDuration) {
        val startNanos = withFrameNanos { it }
        while (true) {
            withFrameNanos { now ->
                elapsedSec = ((now - startNanos) / 1_000_000_000.0 % totalDuration.toDouble()).toFloat()
            }
        }
    }

    // Active line index and seconds into that line.
    val (activeIndex, timeInLine) = remember(elapsedSec, lines) {
        var rem = elapsedSec
        var idx = 0
        while (idx < lines.lastIndex && rem >= lines[idx].totalSec) {
            rem -= lines[idx].totalSec
            idx++
        }
        idx to rem
    }

    // Drifting ambient glow matching the CSS radial-gradient drift animation.
    val infinite = rememberInfiniteTransition(label = "singAlongDrift")
    val drift by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 12_000, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "drift",
    )

    val shape = RoundedCornerShape(22.dp)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(
                Brush.linearGradient(
                    0f to Color(0xFF3A1D5C),
                    0.5f to Color(0xFF1B0F33),
                    1f to Color(0xFF120A22),
                ),
            ),
    ) {
        // Ambient drifting radial glows.
        Canvas(modifier = Modifier.matchParentSize()) {
            val w = size.width
            val h = size.height
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(Color(0x61FF8A3D), Color.Transparent),
                    center = Offset(w * (0.82f - 0.10f * drift), h * (0.14f + 0.08f * drift)),
                    radius = w * 0.65f,
                ),
                center = Offset(w * (0.82f - 0.10f * drift), h * (0.14f + 0.08f * drift)),
                radius = w * 0.65f,
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(Color(0x47FA2D48), Color.Transparent),
                    center = Offset(w * (0.10f + 0.08f * drift), h * (0.90f - 0.08f * drift)),
                    radius = w * 0.72f,
                ),
                center = Offset(w * (0.10f + 0.08f * drift), h * (0.90f - 0.08f * drift)),
                radius = w * 0.72f,
            )
        }

        Column(modifier = Modifier.fillMaxWidth()) {
            // Lyrics viewport with soft vertical fade mask.
            // Always shows past line above, active line centered, and next line below,
            // wrapping seamlessly across all 5 lyrics lines.
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(148.dp)
                    .padding(horizontal = 20.dp)
                    .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
                    .drawWithContent {
                        drawContent()
                        drawRect(
                            brush = Brush.verticalGradient(
                                0f to Color.Transparent,
                                0.14f to Color.Black,
                                0.86f to Color.Black,
                                1f to Color.Transparent,
                            ),
                            blendMode = BlendMode.DstIn,
                        )
                    },
            ) {
                lines.forEachIndexed { idx, line ->
                    val rawDist = (idx - activeIndex + lines.size) % lines.size
                    val isActive = rawDist == 0
                    val isNext1 = rawDist == 1
                    val isNext2 = rawDist == 2
                    val isPast = rawDist == lines.lastIndex && lines.size > 2
                    val relativeSlot = when {
                        isPast -> -1f
                        isActive -> 0f
                        isNext1 -> 1f
                        isNext2 -> 2f
                        else -> -2f
                    }
                    // Center active line at y = 50dp (past at 6dp, next1 at 94dp).
                    val targetYDp = 50f + relativeSlot * ROW_HEIGHT_DP
                    val slotY by animateFloatAsState(
                        targetValue = targetYDp,
                        animationSpec = tween(durationMillis = 600, easing = ScrollEasing),
                        label = "lineY$idx",
                    )

                    val targetAlpha = when {
                        isActive -> 1f
                        isNext1 -> 0.72f
                        isPast -> 0.45f
                        else -> 0f
                    }
                    val targetScale = if (isActive) 1f else 0.96f
                    val targetBlur = when {
                        isActive -> 0.dp
                        isNext1 -> 1.8.dp
                        else -> 2.8.dp
                    }

                    val lineAlpha by animateFloatAsState(targetAlpha, tween(500), label = "lineAlpha$idx")
                    val lineScale by animateFloatAsState(targetScale, tween(650, easing = ScrollEasing), label = "lineScale$idx")
                    val lineBlur by animateDpAsState(targetBlur, tween(500), label = "lineBlur$idx")

                    if (lineAlpha > 0.01f) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(ROW_HEIGHT_DP.dp)
                                .graphicsLayer {
                                    translationY = slotY * density
                                    alpha = lineAlpha
                                    scaleX = lineScale
                                    scaleY = lineScale
                                    transformOrigin = TransformOrigin(0f, 0.5f)
                                }
                                .then(
                                    if (lineBlur > 0.dp) Modifier.blur(lineBlur, BlurredEdgeTreatment.Unbounded)
                                    else Modifier,
                                ),
                            contentAlignment = Alignment.CenterStart,
                        ) {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                                verticalArrangement = Arrangement.Center,
                            ) {
                                line.words.forEach { word ->
                                    val progress = when {
                                        isActive -> ((timeInLine - word.startSec) / word.durationSec).coerceIn(0f, 1f)
                                        isPast -> 1f
                                        else -> 0f
                                    }
                                    val started = isActive && progress > 0f
                                    val riseDp by animateFloatAsState(
                                        targetValue = if (started) -2f else 0f,
                                        animationSpec = tween(durationMillis = 550),
                                        label = "wordRise",
                                    )

                                    Text(
                                        text = word.text,
                                        fontSize = 22.sp,
                                        lineHeight = 26.sp,
                                        fontWeight = FontWeight.Bold,
                                        letterSpacing = (-0.28).sp,
                                        color = Color.White,
                                        modifier = Modifier
                                            .offset { IntOffset(0, (riseDp * density).roundToInt()) }
                                            .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
                                            .drawWithContent {
                                                drawContent()
                                                // Feathered left-to-right white wipe clipped to the glyph alpha.
                                                val feather = 0.28f
                                                val edge = progress * (1f + feather)
                                                val c0 = (edge - feather).coerceIn(0f, 1f)
                                                val c1 = edge.coerceIn(0f, 1f)
                                                val wipeBrush = when {
                                                    progress >= 1f -> Brush.horizontalGradient(
                                                        listOf(Color.White, Color.White),
                                                    )
                                                    progress <= 0f -> Brush.horizontalGradient(
                                                        listOf(
                                                            Color.White.copy(alpha = 0.35f),
                                                            Color.White.copy(alpha = 0.35f),
                                                        ),
                                                    )
                                                    else -> Brush.horizontalGradient(
                                                        colorStops = arrayOf(
                                                            0f to Color.White,
                                                            c0 to Color.White,
                                                            c1 to Color.White.copy(alpha = 0.35f),
                                                            1f to Color.White.copy(alpha = 0.35f),
                                                        ),
                                                    )
                                                }
                                                drawRect(
                                                    brush = wipeBrush,
                                                    blendMode = BlendMode.SrcIn,
                                                )
                                            },
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Footer: Version pill, hairline divider, and developer credit.
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 16.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = buildAnnotatedString {
                            withStyle(SpanStyle(color = Color.White.copy(alpha = 0.6f), fontWeight = FontWeight.Medium)) {
                                append("Hello Music ")
                            }
                            withStyle(SpanStyle(color = Color.White, fontWeight = FontWeight.SemiBold)) {
                                append("Version $versionName")
                            }
                        },
                        fontSize = 13.sp,
                    )
                    Spacer(Modifier.weight(1f))
                    val pillText = when {
                        checkingUpdates -> "Checking…"
                        availableUpdateVersion != null -> "Update v$availableUpdateVersion"
                        else -> "Up to date"
                    }
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(
                                if (availableUpdateVersion != null) Color(0xFFFA2D48).copy(alpha = 0.85f)
                                else Color.White.copy(alpha = 0.12f),
                            )
                            .then(
                                if (onBadgeClick != null) Modifier.clickable(onClick = onBadgeClick)
                                else Modifier,
                            )
                            .padding(horizontal = 10.dp, vertical = 3.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = pillText,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.2.sp,
                            color = Color.White,
                        )
                    }
                }

                HorizontalDivider(
                    modifier = Modifier.padding(vertical = 12.dp),
                    thickness = 0.5.dp,
                    color = Color.White.copy(alpha = 0.16f),
                )

                Text(
                    text = buildAnnotatedString {
                        withStyle(SpanStyle(color = Color.White.copy(alpha = 0.6f), fontWeight = FontWeight.Medium)) {
                            append("Developer - ")
                        }
                        withStyle(SpanStyle(color = Color.White, fontWeight = FontWeight.Bold)) {
                            append(developer)
                        }
                    },
                    fontSize = 15.sp,
                )
            }
        }
    }
}
