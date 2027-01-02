package com.music.hellomusic.ui.tv.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.music.hellomusic.ui.tv.TvDestination
import com.music.hellomusic.ui.tv.focus.LocalTvMotion
import com.music.hellomusic.ui.tv.focus.tvClick
import com.music.hellomusic.ui.tv.focus.tvLift
import com.music.hellomusic.ui.tv.theme.LocalTvTone
import com.music.hellomusic.ui.tv.theme.TvDimensions
import com.music.hellomusic.ui.tv.theme.TvGlass
import com.music.hellomusic.ui.tv.theme.TvType
import kotlinx.coroutines.delay

/** How long focus rests on a tab before its page opens, so running along the bar opens none of them. */
private const val TAB_SETTLE_MS = 140L

private val PillSpring = spring<Dp>(dampingRatio = 0.82f, stiffness = 520f)

/**
 * The floating navigation capsule, centred at the top of every page, with the
 * listener's picture on its own at the leading edge.
 *
 * One pill marks the place in it: white and raised under the focused tab, it
 * glides from tab to tab; when focus drops into the page it stays under the open
 * tab, dimmed to grey. A page tab opens as focus settles on it; Now Playing opens
 * the player, which takes the whole screen, so it waits for Select.
 */
@Composable
fun TvNavigationBar(
    destination: TvDestination,
    avatarUrl: String?,
    tabFocus: FocusRequester,
    contentFocus: FocusRequester,
    onSelect: (TvDestination) -> Unit,
    onOpenNowPlaying: () -> Unit,
    onOpenProfile: () -> Unit,
    onOpenSettings: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    // Pages fill the screen from its top edge so they can scroll under this bar,
    // which puts them outside a plain "below" search from a tab. Point Down at them.
    val downToContent = Modifier.focusProperties { down = contentFocus }
    var hasFocus by remember { mutableStateOf(false) }
    var focusedTab by remember { mutableStateOf<TvDestination?>(null) }
    // Settings isn't on the bar; while it's open the bar's way back in is the first tab.
    val home = if (destination in TvDestination.tabs) destination else TvDestination.LISTEN_NOW

    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = TvDimensions.NavTop, start = TvDimensions.SafeMarginHorizontal, end = TvDimensions.SafeMarginHorizontal),
    ) {
        TvAvatarButton(
            imageUrl = avatarUrl,
            onClick = onOpenProfile,
            modifier = Modifier.align(Alignment.CenterStart).then(downToContent),
        )
        val marked = focusedTab?.takeIf { hasFocus } ?: destination.takeIf { it in TvDestination.tabs }
        val bounds = remember { mutableStateMapOf<TvDestination, TabBounds>() }
        Box(modifier = Modifier.align(Alignment.Center).height(TvDimensions.NavHeight)) {
            TvNavCapsule(Modifier.matchParentSize())
            TvNavPill(bounds = marked?.let { bounds[it] }, focused = hasFocus)
            Row(
                modifier = Modifier
                    .fillMaxHeight()
                    .onFocusChanged {
                        hasFocus = it.hasFocus
                        if (!it.hasFocus) focusedTab = null
                    }
                    // However focus comes up here, it lands on the open tab.
                    .focusProperties { onEnter = { tabFocus.requestFocus() } }
                    .focusGroup(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val density = LocalDensity.current
                TvDestination.tabs.forEach { tab ->
                    val interaction = remember { MutableInteractionSource() }
                    val focused by interaction.collectIsFocusedAsState()
                    LaunchedEffect(focused) {
                        if (!focused) return@LaunchedEffect
                        focusedTab = tab
                        delay(TAB_SETTLE_MS)
                        if (tab.isPage && destination != tab) {
                            onSelect(tab)
                        }
                    }
                    val color = animateColorAsState(
                        targetValue = when {
                            marked != tab -> TvGlass.OnBar
                            hasFocus -> TvGlass.OnPlatter
                            else -> Color.White
                        },
                        animationSpec = tween(150),
                        label = "tabLabel",
                    )
                    Box(
                        modifier = downToContent
                            .then(if (tab == home) Modifier.focusRequester(tabFocus) else Modifier)
                            .fillMaxHeight()
                            .onPlaced { at ->
                                bounds[tab] = with(density) {
                                    TabBounds(at.positionInParent().x.toDp(), at.size.width.toDp())
                                }
                            }
                            .semantics {
                                role = Role.Tab
                                selected = destination == tab
                            }
                            .tvClick(interaction) { if (tab.isPage) onSelect(tab) else onOpenNowPlaying() }
                            .padding(horizontal = 17.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(text = tab.label, style = TvType.Tab, color = color.value, maxLines = 1)
                    }
                }
            }
        }
        TvSettingsButton(
            selected = destination == TvDestination.SETTINGS,
            onClick = onOpenSettings,
            modifier = Modifier.align(Alignment.CenterEnd).then(downToContent),
        )
    }
}

private data class TabBounds(val x: Dp, val width: Dp)

/** The frosted capsule itself: a translucent body, lit a little along its top. */
@Composable
private fun TvNavCapsule(modifier: Modifier) {
    val body = TvGlass.Bar
    val dark = LocalTvTone.current.isDark
    Box(
        modifier = modifier.drawBehind {
            val radius = CornerRadius(size.height / 2f)
            drawRoundRect(body, cornerRadius = radius)
            drawRoundRect(
                brush = Brush.verticalGradient(
                    0f to Color.White.copy(alpha = if (dark) 0.07f else 0.20f),
                    0.6f to Color.Transparent,
                ),
                cornerRadius = radius,
            )
        },
    )
}

/** The one selection pill, a touch taller than the capsule it rides in. */
@Composable
private fun TvNavPill(bounds: TabBounds?, focused: Boolean) {
    if (bounds == null) return
    val reduced = LocalTvMotion.current.reduced
    val x = animateDpAsState(bounds.x, if (reduced) snap() else PillSpring, label = "pillX")
    val width = animateDpAsState(bounds.width, if (reduced) snap() else PillSpring, label = "pillWidth")
    val lift by animateFloatAsState(if (focused) 1f else 0f, tween(180), label = "pillLift")
    val resting = TvGlass.FillSelected
    val color by animateColorAsState(if (focused) TvGlass.Platter else resting, tween(160), label = "pillColor")
    Box(
        modifier = Modifier
            .fillMaxHeight()
            .graphicsLayer {
                translationX = x.value.toPx()
                val grow = 1f + 0.09f * lift
                scaleY = grow
                scaleX = 1f + 0.03f * lift
            }
            .layoutWidth { width.value }
            .shadow(elevation = 10.dp * lift, shape = CircleShape, clip = false)
            .drawBehind { drawRoundRect(color, Offset.Zero, Size(size.width, size.height), CornerRadius(size.height / 2f)) },
    )
}

/** Sizes to a width read during layout, so the pill's spring never recomposes. */
private fun Modifier.layoutWidth(width: () -> Dp): Modifier = layout { measurable, constraints ->
    val px = width().roundToPx()
    val placeable = measurable.measure(constraints.copy(minWidth = px, maxWidth = px))
    layout(px, placeable.height) { placeable.place(0, 0) }
}

/** Settings button positioned directly to the left of Listen Now. */
@Composable
private fun TvSettingsButton(
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    Box(
        modifier = modifier
            .size(TvDimensions.NavHeight)
            .tvLift(interaction, CircleShape, focusedScale = 1.12f, elevation = 12.dp, parallax = true)
            .tvClick(interaction, onClick = onClick)
            .semantics { contentDescription = "Settings" }
            .background(if (focused) TvGlass.Platter else if (selected) TvGlass.FillSelected else TvGlass.Bar),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = Icons.Rounded.Settings,
            contentDescription = null,
            tint = if (focused) TvGlass.OnPlatter else if (selected) Color.White else TvGlass.OnBar,
            modifier = Modifier.size(18.dp),
        )
    }
}

/** The account's picture at the bar's leading edge; opens the profile menu. */
@Composable
private fun TvAvatarButton(
    imageUrl: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier = modifier
            .size(34.dp)
            .tvLift(interaction, CircleShape, focusedScale = 1.18f, elevation = 12.dp, parallax = true)
            .tvClick(interaction, onClick = onClick)
            .semantics { contentDescription = "Profile" }
            .background(TvGlass.Fill),
        contentAlignment = Alignment.Center,
    ) {
        if (imageUrl.isNullOrBlank()) {
            Icon(
                imageVector = Icons.Rounded.Person,
                contentDescription = null,
                tint = TvGlass.OnFill,
                modifier = Modifier.size(20.dp),
            )
        } else {
            TvArtwork(url = imageUrl, px = 320, shape = CircleShape, modifier = Modifier.fillMaxSize())
        }
    }
}
