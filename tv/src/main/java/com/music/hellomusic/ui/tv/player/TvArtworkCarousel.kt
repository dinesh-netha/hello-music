package com.music.hellomusic.ui.tv.player

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import com.music.hellomusic.data.model.Song
import com.music.hellomusic.playback.AutoMixVisualFeed
import com.music.hellomusic.playback.AutoMixVisualState
import com.music.hellomusic.ui.tv.components.TvArtwork
import com.music.hellomusic.ui.tv.components.tvArtPx
import com.music.hellomusic.ui.tv.focus.LocalTvMotion
import com.music.hellomusic.ui.tv.theme.TvType
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sign
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/** The stage's measurements, on the 960 × 540 dp canvas. */
internal object TvStage {
    val Current = 300.dp
    val Neighbour = 268.dp
    val Gap = 20.dp
    val CentreX = 480.dp
    val CentreY = 236.dp

    /** Everything else away: the cover, a little smaller, a little lower. */
    val Immersive = 276.dp
    val ImmersiveCentreY = 246.dp

    /** With lyrics or the queue beside it, vertically centred with its title & artist on 540 dp. */
    val Side = 272.dp
    val SideCentreX = 206.dp
    val SideCentreY = 245.dp
}

/**
 * Where the carousel is: a position in the queue that slides from one song to the
 * next. Everything that belongs to a song on the stage — its cover, its name — is
 * placed by its distance from [position], so they cannot come apart in motion.
 */
@Stable
internal class TvCarouselState(initial: Int) {
    val position = Animatable(initial.toFloat())

    /** The song under the stage's centre at this moment. */
    val centred: Int by derivedStateOf { position.value.roundToInt() }

    suspend fun goTo(index: Int, reduced: Boolean) {
        val far = index - position.value
        if (abs(far) < 0.001f) return
        // A jump down the queue arrives from one song away; nobody needs to watch forty go by.
        if (abs(far) > 2f) position.snapTo(index - sign(far))
        position.animateTo(index.toFloat(), if (reduced) snap() else TransitionSpring)
    }

    private companion object {
        val TransitionSpring = spring<Float>(dampingRatio = 0.92f, stiffness = Spring.StiffnessLow * 0.62f)
    }
}

/**
 * Keeps [state] on the playing song. While AutoMix is blending two songs the covers
 * move with the blend itself; otherwise a change of song springs across. A change to
 * the queue around an unchanged song moves nothing.
 */
@Composable
internal fun TvCarouselSync(state: TvCarouselState, queue: List<Song>, target: Int) {
    val reduced = LocalTvMotion.current.reduced
    val blending by remember {
        AutoMixVisualFeed.state.map { it != null && it.mixActive && it.artworkWindow != null }.distinctUntilChanged()
    }.collectAsState(false)
    val here = queue.getOrNull(target)
    val seen = remember { SeenSong() }
    LaunchedEffect(target, here?.queueEntryId ?: here?.videoId, blending) {
        val id = here?.queueEntryId ?: here?.videoId
        val sameSong = id != null && id == seen.id && target != seen.index
        seen.id = id
        seen.index = target
        when {
            sameSong -> state.position.snapTo(target.toFloat())
            blending && !reduced -> while (true) {
                val frame = withFrameNanos { it }
                val mix = AutoMixVisualFeed.state.value?.takeIf { it.leadsInto(target) }
                if (mix != null) {
                    state.position.snapTo(mix.outgoing.armedIndex + mix.artworkProgressAt(frame))
                } else {
                    state.goTo(target, reduced)
                }
            }
            else -> state.goTo(target, reduced)
        }
    }
}

private class SeenSong(var id: String? = null, var index: Int = -1)

/** Whether this mix's covers are the pair on the stage: neighbours, one of them the song playing. */
private fun AutoMixVisualState.leadsInto(target: Int): Boolean {
    val from = outgoing.armedIndex
    return mixActive && artworkWindow != null && incoming.armedIndex == from + 1 && (target == from || target == from + 1)
}

/**
 * The covers: the playing one in the middle, its neighbours either side, the edges of
 * the next pair at the screen's edges. All of them are full-size layers moved and
 * scaled as they are drawn, so a song change lays nothing out.
 *
 * [side] slides the playing cover left to make room for a panel; [immersive] sends
 * the neighbours away; [lifted] is focus on the cover.
 */
@Composable
internal fun TvArtworkCarousel(
    queue: List<Song>,
    state: TvCarouselState,
    side: () -> Float,
    immersive: () -> Float,
    lifted: () -> Float,
    alone: Boolean,
    modifier: Modifier = Modifier,
    playingArtwork: (@Composable () -> Unit)? = null,
    playingIndex: Int = -1,
) {
    val px = tvArtPx(TvStage.Current)
    val centred = state.centred
    val reach = if (alone) 1 else 2
    Box(modifier = modifier.fillMaxSize()) {
        // Furthest first, so the playing cover's shadow falls on its neighbours.
        ((centred - reach)..(centred + reach))
            .filter { it in queue.indices }
            .sortedByDescending { abs(it - centred) }
            .forEach { index ->
                val song = queue[index]
                key(song.queueEntryId ?: "${song.videoId}#$index") {
                    Box(
                        modifier = Modifier
                            .size(TvStage.Current)
                            .graphicsLayer {
                                val away = index - state.position.value
                                val near = 1f - abs(away).coerceAtMost(1f)
                                val sideways = side()
                                val still = immersive()
                                val rest = lerp(TvStage.Neighbour.toPx(), TvStage.Current.toPx(), near)
                                val single = lerp(
                                    lerp(rest, TvStage.Immersive.toPx() * lerp(0.9f, 1f, near), still),
                                    TvStage.Side.toPx() * lerp(0.9f, 1f, near),
                                    sideways,
                                )
                                val centreX = coverCentreX(away, sideways, still)
                                val centreY = lerp(
                                    lerp(TvStage.CentreY.toPx(), TvStage.ImmersiveCentreY.toPx(), still),
                                    TvStage.SideCentreY.toPx(),
                                    sideways,
                                )
                                val lift = 1f + 0.035f * lifted() * near
                                scaleX = single / size.width * lift
                                scaleY = scaleX
                                translationX = centreX - size.width / 2f
                                translationY = centreY - size.height / 2f
                                val hidden = maxOf(sideways, still, if (alone) 1f else 0f)
                                alpha = lerp(1f, near, hidden)
                                shadowElevation = lerp(9.dp.toPx(), 26.dp.toPx(), near)
                                shape = RoundedCornerShape(CoverRadius)
                                clip = true
                                ambientShadowColor = Color.Black
                                spotShadowColor = Color.Black
                            },
                    ) {
                        TvArtwork(url = song.thumbnailUrl, px = px, shape = RectangleShape, modifier = Modifier.fillMaxSize())
                        if (index == playingIndex) playingArtwork?.invoke()
                    }
                    if (!alone) {
                        NeighbourCaption(
                            song = song,
                            modifier = Modifier.width(TvStage.Neighbour).graphicsLayer {
                                val away = index - state.position.value
                                // The playing song's own caption takes over as it nears the middle.
                                alpha = ((abs(away) - 0.5f) * 2f).coerceIn(0f, 1f) * (1f - maxOf(side(), immersive()))
                                translationX = coverCentreX(away, side(), immersive()) - size.width / 2f
                                translationY = (TvStage.CentreY + TvStage.Neighbour / 2).toPx() + 8.dp.toPx()
                            },
                        )
                    }
                }
            }
    }
}

/** How far across the screen a cover [away] songs from the middle sits. */
private fun Density.coverCentreX(away: Float, sideways: Float, still: Float): Float {
    val step = (TvStage.Current + TvStage.Neighbour).toPx() / 2f + TvStage.Gap.toPx()
    val nextStep = (TvStage.Neighbour + TvStage.Gap).toPx()
    val reach = abs(away).let { d -> if (d <= 1f) d * step else step + (d - 1f) * nextStep }
    val spread = 1f + 0.10f * still
    return lerp(TvStage.CentreX.toPx(), TvStage.SideCentreX.toPx(), sideways) + sign(away) * reach * spread
}

/** What the songs either side are, said quietly under their covers. */
@Composable
private fun NeighbourCaption(song: Song, modifier: Modifier) {
    Column(modifier = modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(song.title, style = TvType.Callout, color = Color.White.copy(alpha = 0.62f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(song.artist, style = TvType.Caption, color = Color.White.copy(alpha = 0.45f), maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

private val CoverRadius: Dp = 8.dp

/** Something that belongs to the playing song, kept centred under its cover as the cover moves aside. */
internal fun Modifier.underCover(width: Dp, side: () -> Float, immersive: () -> Float): Modifier = layout { measurable, constraints ->
    val w = width.roundToPx()
    val placeable = measurable.measure(constraints.copy(minWidth = w, maxWidth = w, minHeight = 0))
    layout(constraints.maxWidth, constraints.maxHeight) {
        placeable.placeWithLayer(0, 0) {
            val s = side()
            val still = immersive()
            translationX = lerp(TvStage.CentreX.toPx(), TvStage.SideCentreX.toPx(), s) - w / 2f
            val foot = lerp(
                lerp((TvStage.CentreY + TvStage.Current / 2).toPx(), (TvStage.ImmersiveCentreY + TvStage.Immersive / 2).toPx(), still),
                (TvStage.SideCentreY + TvStage.Side / 2).toPx(),
                s,
            )
            translationY = foot
        }
    }
}
