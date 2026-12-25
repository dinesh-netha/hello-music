package com.music.hellomusic.ui.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import com.music.hellomusic.sharedui.resources.Res
import com.music.hellomusic.sharedui.resources.library
import org.jetbrains.compose.resources.stringResource

/** The top bar's row, and so the Recently Added heading's own height in the page. */
val LIBRARY_BAR_HEIGHT = 52.dp

/** Below the top bar's row, where its blur has run out and the page's own heading can take over. */
internal val HANDOVER = LIBRARY_BAR_HEIGHT + 20.dp

/** The scroll over which the large heading shrinks to the size of the one that replaces it. */
private val COLLAPSE = 72.dp

/** headlineMedium over displayLarge: the two headings' sizes. */
private const val COLLAPSED_SCALE = 22f / 34f

/**
 * The Library's heading, in the top bar's row.
 *
 * "Library" at full size at rest, shrinking over the first of the scroll. When
 * Recently Added comes up the page it is carried on from here, into the row and
 * no further, pushing "Library" out ahead of it. Everything is a function of
 * where the page is, so it runs the same backwards and has no state to jump.
 *
 * All of it is read while drawing: a scroll recomposes nothing.
 */
@Composable
fun LibraryHeading(scroll: LibraryScrollState, barTop: Float, modifier: Modifier = Modifier) {
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val page = MaterialTheme.colorScheme.background
    Box(
        modifier
            .fillMaxWidth()
            .height(LIBRARY_BAR_HEIGHT)
            // Over the bar's blur, which alone leaves the rows passing under
            // the heading strong enough to read through it. Drawn past this
            // box, to the edges of the screen.
            .drawWithCache {
                val bottom = size.height + 14.dp.toPx()
                val frost = Brush.verticalGradient(
                    0f to page.copy(alpha = 0.92f),
                    0.72f to page.copy(alpha = 0.84f),
                    1f to page.copy(alpha = 0f),
                    startY = -barTop,
                    endY = bottom,
                )
                onDrawBehind {
                    val shown = (scroll.scrolled / COLLAPSE.toPx()).coerceIn(0f, 1f)
                    drawRect(
                        brush = frost,
                        topLeft = Offset(-size.width, -barTop),
                        size = Size(size.width * 3, bottom + barTop),
                        alpha = shown,
                    )
                }
            },
        contentAlignment = Alignment.CenterStart,
    ) {
        Text(
            text = stringResource(Res.string.library),
            style = MaterialTheme.typography.displayLarge,
            color = MaterialTheme.colorScheme.onBackground,
            maxLines = 1,
            modifier = Modifier
                .semantics { heading() }
                .graphicsLayer {
                    val collapsed = (scroll.scrolled / COLLAPSE.toPx()).coerceIn(0f, 1f)
                    val scale = lerp(1f, COLLAPSED_SCALE, collapsed)
                    transformOrigin = TransformOrigin(if (rtl) 1f else 0f, 0.5f)
                    scaleX = scale
                    scaleY = scale
                    val row = LIBRARY_BAR_HEIGHT.toPx()
                    val pushed = scroll.headingOffset(barTop)?.let { (row - it).coerceIn(0f, row) } ?: 0f
                    translationY = -pushed
                    alpha = 1f - (pushed / row * 1.5f).coerceAtMost(1f)
                },
        )
        RecentsTitle(
            Modifier
                // The page's own heading is the one announced.
                .clearAndSetSemantics { }
                .graphicsLayer {
                    val offset = scroll.headingOffset(barTop)
                    val here = offset != null && offset <= HANDOVER.toPx()
                    alpha = if (here) 1f else 0f
                    translationY = offset?.coerceAtLeast(0f) ?: 0f
                },
        )
    }
}

/** Draws this [gutter] past its place on either side, to reach the screen's edges from inside a margin. */
internal fun Modifier.bleed(gutter: Dp): Modifier = layout { measurable, constraints ->
    val extra = gutter.roundToPx()
    val placeable = measurable.measure(
        constraints.copy(minWidth = constraints.minWidth + extra * 2, maxWidth = constraints.maxWidth + extra * 2),
    )
    layout(placeable.width - extra * 2, placeable.height) { placeable.place(-extra, 0) }
}
