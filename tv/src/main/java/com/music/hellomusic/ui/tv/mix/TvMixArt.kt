package com.music.hellomusic.ui.tv.mix

import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.sp
import com.music.hellomusic.R
import com.music.hellomusic.data.model.TopPickMood
import com.music.hellomusic.ui.tv.components.rememberDominantCardColor
import com.music.hellomusic.ui.tv.theme.TvType
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** Three colours and a shape: enough for every station and mix to look like itself. */
@Immutable
data class TvArtStyle(
    val deep: Color,
    val mid: Color,
    val light: Color,
    val motif: Motif,
    val seed: Float = 0f,
) {
    enum class Motif { WAVES, BLOOM, RAYS, ORBITS }

    /** The panel under a featured card wearing this art. */
    val panel: Color get() = lerp(deep, Color.Black, 0.22f)
}

internal fun TvMixKind.style(): TvArtStyle = when (this) {
    TvMixKind.FAVORITES -> TvArtStyle(Color(0xFF5B2BD9), Color(0xFFD83FBF), Color(0xFFFFA3C9), TvArtStyle.Motif.BLOOM, 0.1f)
    TvMixKind.GET_UP -> TvArtStyle(Color(0xFFE2511A), Color(0xFFFF9A1F), Color(0xFFFFE36B), TvArtStyle.Motif.RAYS, 0.2f)
    TvMixKind.CHILL -> TvArtStyle(Color(0xFF0B6E78), Color(0xFF20B3A9), Color(0xFFA6F2E0), TvArtStyle.Motif.WAVES, 0.35f)
    TvMixKind.DISCOVERY -> TvArtStyle(Color(0xFF1B3FAF), Color(0xFF5B7BFF), Color(0xFF9BF0C8), TvArtStyle.Motif.ORBITS, 0.5f)
    TvMixKind.REPLAY -> TvArtStyle(Color(0xFF8E1440), Color(0xFFE8385B), Color(0xFFFFB38A), TvArtStyle.Motif.ORBITS, 0.8f)
    TvMixKind.AUTOMIX -> TvArtStyle(Color(0xFF2A2F6B), Color(0xFF7A5CE0), Color(0xFF7FD8F5), TvArtStyle.Motif.WAVES, 0.65f)
}

internal val PersonalStationStyle =
    TvArtStyle(Color(0xFFB4123F), Color(0xFFFA2D48), Color(0xFFFFB199), TvArtStyle.Motif.BLOOM, 0.4f)

internal fun TopPickMood.style(): TvArtStyle {
    val motifs = TvArtStyle.Motif.entries
    val (deep, mid, light) = when (this) {
        TopPickMood.ENERGY, TopPickMood.FITNESS, TopPickMood.OUTDOORS, TopPickMood.GAMING ->
            Triple(Color(0xFF1C7A2E), Color(0xFF63C132), Color(0xFFF0F59A))
        TopPickMood.RELAX, TopPickMood.COMMUTING, TopPickMood.SPORTS ->
            Triple(Color(0xFF1261A8), Color(0xFF36A9EB), Color(0xFFBDEBFF))
        TopPickMood.FEELING_BLUE, TopPickMood.EVENING, TopPickMood.SLEEP, TopPickMood.WORK ->
            Triple(Color(0xFF1B2A7A), Color(0xFF4C6BE0), Color(0xFFB5CBFF))
        TopPickMood.FEEL_GOOD, TopPickMood.MORNING, TopPickMood.SUMMERTIME ->
            Triple(Color(0xFFC96A00), Color(0xFFFFB100), Color(0xFFFFF0A3))
        TopPickMood.FOCUS, TopPickMood.EATING_COOKING -> Triple(Color(0xFFB44A0B), Color(0xFFF38B2A), Color(0xFFFFDDB0))
        TopPickMood.HEARTBREAK, TopPickMood.HOLIDAY, TopPickMood.MOTIVATION ->
            Triple(Color(0xFF99141F), Color(0xFFEB4637), Color(0xFFFFC2A8))
        TopPickMood.LOVE, TopPickMood.PARTY, TopPickMood.SOCIAL ->
            Triple(Color(0xFFA3155F), Color(0xFFF24B9A), Color(0xFFFFC7E1))
        TopPickMood.AFTER_HOURS, TopPickMood.WEEKEND -> Triple(Color(0xFF34186E), Color(0xFF8A4FD6), Color(0xFFE0C5FF))
        TopPickMood.ALONE_TIME, TopPickMood.CHILL, TopPickMood.HOME, TopPickMood.WELLBEING ->
            Triple(Color(0xFF0C6660), Color(0xFF2FAE9B), Color(0xFFC1F5E2))
    }
    return TvArtStyle(deep, mid, light, motifs[ordinal % motifs.size], seed = (ordinal * 0.137f) % 1f)
}

/**
 * Cover art drawn on the spot: large soft fields of colour under one repeated
 * figure, the name set in it and the Hello Music mark in the corner. Built once per
 * size and kept, so a row of these costs no more to scroll than a row of pictures.
 * With [covers], the colours are taken from the first of them.
 */
@Composable
fun TvGeneratedArt(
    title: String,
    style: TvArtStyle,
    modifier: Modifier = Modifier,
    covers: List<String> = emptyList(),
) {
    val sampled = rememberDominantCardColor(covers.firstOrNull(), defaultColor = style.deep)
    val shown = remember(style, sampled, covers.isEmpty()) {
        if (covers.isEmpty() || sampled == style.deep) {
            style
        } else {
            style.copy(deep = sampled, mid = lerp(sampled, style.mid, 0.45f), light = lerp(sampled, Color.White, 0.62f))
        }
    }
    ArtText(
        title = title,
        modifier = modifier
            .fillMaxSize()
            .drawWithCache {
                val field = Brush.linearGradient(
                    listOf(shown.mid, shown.deep),
                    start = Offset(size.width * shown.seed, 0f),
                    end = Offset(size.width * (1f - shown.seed), size.height),
                )
                fun glow(color: Color, alpha: Float, x: Float, y: Float, r: Float) = Brush.radialGradient(
                    0f to color.copy(alpha = alpha),
                    0.5f to color.copy(alpha = alpha * 0.45f),
                    1f to color.copy(alpha = 0f),
                    center = Offset(size.width * x, size.height * y),
                    radius = size.maxDimension * r,
                )
                val glows = listOf(
                    glow(shown.light, 0.85f, 0.86f - shown.seed * 0.3f, 0.12f, 0.75f),
                    glow(shown.mid, 0.9f, 0.10f, 0.42f, 0.7f),
                    glow(shown.deep, 0.95f, 0.18f, 1.02f, 0.8f),
                )
                val figure = figure(shown, size)
                val line = Stroke(width = size.minDimension * 0.012f)
                val ink = Brush.linearGradient(
                    listOf(shown.light.copy(alpha = 0.75f), shown.light.copy(alpha = 0.05f)),
                    start = Offset(size.width, 0f),
                    end = Offset(0f, size.height),
                )
                onDrawBehind {
                    drawRect(field)
                    glows.forEach { drawRect(it) }
                    figure.forEach { path -> drawPath(path, ink, style = line) }
                }
            },
    )
}

private fun figure(style: TvArtStyle, size: Size): List<Path> {
    val w = size.width
    val h = size.height
    return when (style.motif) {
        TvArtStyle.Motif.WAVES -> List(9) { i ->
            Path().apply {
                val base = h * (0.10f + i * 0.055f)
                moveTo(-0.05f * w, base)
                for (step in 0..40) {
                    val x = step / 40f
                    val swell = sin((x * 1.5f + style.seed + i * 0.045f) * 2f * PI.toFloat())
                    lineTo((x * 1.1f - 0.05f) * w, base + swell * h * 0.10f * (0.4f + x))
                }
            }
        }
        TvArtStyle.Motif.ORBITS -> List(8) { i ->
            Path().apply {
                val r = w * (0.10f + i * 0.085f)
                val c = Offset(w * 0.68f, h * 0.36f)
                addOval(Rect(c.x - r, c.y - r * 0.94f, c.x + r, c.y + r * 0.94f))
            }
        }
        TvArtStyle.Motif.RAYS -> List(22) { i ->
            Path().apply {
                val angle = (i / 22f + style.seed * 0.1f) * 2f * PI.toFloat()
                val c = Offset(w * 0.72f, h * 0.30f)
                val dx = cos(angle)
                val dy = sin(angle)
                moveTo(c.x + dx * w * 0.14f, c.y + dy * w * 0.14f)
                lineTo(c.x + dx * w * (0.34f + 0.12f * (i % 2)), c.y + dy * w * (0.34f + 0.12f * (i % 2)))
            }
        }
        TvArtStyle.Motif.BLOOM -> List(10) { i ->
            Path().apply {
                val c = Offset(w * 0.68f, h * 0.36f)
                val scale = 0.5f + i * 0.13f
                for (step in 0..72) {
                    val a = step / 72f * 2f * PI.toFloat()
                    val r = w * 0.24f * scale * (1f + 0.16f * sin(a * 5f + i * 0.22f))
                    val p = Offset(c.x + cos(a) * r, c.y + sin(a) * r)
                    if (step == 0) moveTo(p.x, p.y) else lineTo(p.x, p.y)
                }
                close()
            }
        }
    }
}

/** The name at the foot and the mark in the corner, both sized from the art itself. */
@Composable
private fun ArtText(title: String, modifier: Modifier) {
    Layout(
        modifier = modifier,
        content = {
            Icon(
                painter = painterResource(R.drawable.ic_logo),
                contentDescription = null,
                tint = Color.White.copy(alpha = 0.92f),
                modifier = Modifier.layoutId("mark").aspectRatio(730f / 484f),
            )
            Text(
                text = title,
                // Set for a 100-dp-wide cover and scaled with the art, like print.
                style = TvType.LargeTitle.copy(fontWeight = FontWeight.W800, fontSize = 15.sp, lineHeight = 16.5.sp, letterSpacing = (-0.3).sp),
                color = Color.White,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.layoutId("title"),
            )
        },
    ) { measurables, constraints ->
        val w = constraints.maxWidth
        val h = constraints.maxHeight
        val scale = w / 100.dpToPx(density)
        val inset = (w * 0.075f).toInt()
        val mark = measurables.first { it.layoutId == "mark" }
            .measure(Constraints.fixedHeight((h * 0.068f).toInt().coerceAtLeast(1)))
        val text = measurables.first { it.layoutId == "title" }
            .measure(Constraints(maxWidth = ((w - inset * 2) / scale).toInt().coerceAtLeast(1)))
        layout(w, h) {
            mark.place(w - inset - mark.width, inset)
            text.placeWithLayer(inset, h - inset - (text.height * scale).toInt()) {
                scaleX = scale
                scaleY = scale
                transformOrigin = TransformOrigin(0f, 0f)
            }
        }
    }
}

private fun Int.dpToPx(density: Float): Float = this * density
