package com.music.hellomusic.ui.components

import android.graphics.RenderEffect
import android.graphics.Shader
import android.os.Build
import android.provider.Settings
import com.music.hellomusic.ui.player.PlayerBackHandler
import com.music.hellomusic.ui.player.additiveChrome
import com.music.hellomusic.ui.utils.containSheetGestures
import com.music.hellomusic.ui.components.backdrop.Backdrop
import com.music.hellomusic.ui.components.backdrop.drawBackdrop
import com.music.hellomusic.ui.components.backdrop.effects.blur
import com.music.hellomusic.ui.components.backdrop.effects.colorControls
import com.music.hellomusic.ui.components.backdrop.effects.lens
import com.music.hellomusic.ui.components.backdrop.highlight.Highlight
import com.music.hellomusic.ui.components.backdrop.highlight.HighlightStyle
import com.music.hellomusic.ui.components.backdrop.shadow.Shadow
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.translate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.music.hellomusic.data.settings.AppSettings
import com.music.hellomusic.ui.components.backdrop.backdrops.SnapshotBackdrop
import dev.chrisbanes.haze.HazeState
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.roundToInt

/**
 * The colours of an iOS-style menu panel: a charcoal or frost slab with its
 * own label greys, rather than the theme's surface roles — the panel floats
 * over artwork as often as over a page, and the theme's containers were tuned
 * for neither.
 */
@Immutable
data class IosMenuColors(
    val dark: Boolean,
    val fill: Color,
    val rim: Color,
    val label: Color,
    val secondaryLabel: Color,
    val separator: Color,
    /** The rounded fill under the row a finger is on. */
    val pressed: Color,
)

private val DarkMenu = IosMenuColors(
    dark = true,
    fill = Color(0xFF1C1C1E),
    rim = Color.White.copy(alpha = 0.10f),
    // Below full strength for [additiveChrome], which both panels draw their
    // rows through here: solid white would stay solid white under it.
    label = Color.White.copy(alpha = 0.75f),
    secondaryLabel = Color.White.copy(alpha = 0.60f),
    separator = Color.White.copy(alpha = 0.10f),
    pressed = Color.White.copy(alpha = 0.10f),
)

/** [DarkMenu] with "Disable blend effects" on: the rows laid over the frost at full strength again. */
private val PlainDarkMenu = DarkMenu.copy(
    label = Color.White,
    secondaryLabel = Color.White.copy(alpha = 0.70f),
)

private val LightMenu = IosMenuColors(
    dark = false,
    fill = Color(0xFFF6F6F7),
    rim = Color.Black.copy(alpha = 0.06f),
    label = Color(0xFF1A1A1A),
    secondaryLabel = Color(0xFF1A1A1A).copy(alpha = 0.55f),
    separator = Color.Black.copy(alpha = 0.09f),
    pressed = Color.Black.copy(alpha = 0.07f),
)

/** [LightMenu] on the Now Playing sheet, which is opaque: plain white, black, and the system greys. */
private val LightSheet = LightMenu.copy(
    fill = Color.White,
    label = Color.Black,
    secondaryLabel = Color(0xFF8E8E93),
    separator = Color(0xFFE5E5EA),
)

/** [DarkMenu] on the same sheet. Nothing blends it, so its label is full white. */
private val DarkSheet = PlainDarkMenu.copy(secondaryLabel = Color(0xFF98989F))

/**
 * [LightSheet] and [DarkSheet] while the sheet is frosted. The system greys
 * were picked against solid white and charcoal; over a sleeve of any brightness
 * showing through, the album line needs more ink than that to stay readable.
 */
private val FrostedLightSheet = LightSheet.copy(
    secondaryLabel = Color.Black.copy(alpha = 0.66f),
    separator = Color.Black.copy(alpha = 0.12f),
)
private val FrostedDarkSheet = DarkSheet.copy(
    secondaryLabel = Color.White.copy(alpha = 0.75f),
    separator = Color.White.copy(alpha = 0.14f),
)

/** Set on a surface that is not a frosted panel, whose rows [iosMenuColors] then colours for it. */
internal val LocalIosMenuColors = staticCompositionLocalOf<IosMenuColors?> { null }

/** The Now Playing sheet's colours for the theme in force. */
@Composable
internal fun songSheetColors(frosted: Boolean = false): IosMenuColors {
    val light = MaterialTheme.colorScheme.background.luminance() >= 0.5f
    return when {
        frosted -> if (light) FrostedLightSheet else FrostedDarkSheet
        else -> if (light) LightSheet else DarkSheet
    }
}

/** The panel colours for the theme in force. */
@Composable
fun iosMenuColors(): IosMenuColors {
    LocalIosMenuColors.current?.let { return it }
    val plain by AppSettings.disableBlendEffects.collectAsStateWithLifecycle()
    return when {
        MaterialTheme.colorScheme.background.luminance() >= 0.5f -> LightMenu
        plain -> PlainDarkMenu
        else -> DarkMenu
    }
}

/** The panel's silhouette: a large, continuously curved corner (28dp). */
val IosMenuShape: Shape = RoundedCornerShape(LIQUID_FINAL_CORNER_RADIUS).continuous()

/** Wide enough for "Remove from listening history" on one line or two. */
val IosMenuWidth = 256.dp

/**
 * Shadow, slab and rim — the menu's material, without its contents.
 *
 * [translucent] lets what is behind show through the slab, as iOS menus do.
 * Something behind has to be blurred for that to read as frost rather than as
 * a page seen through tinted glass, so it is only translucent when it can blur
 * what is under it, under the slab only and for as long as the panel is up:
 * [backdrop] — the player recorded live, blurred with the page's hue drawn up —
 * or else [hazeState], the page's own haze, which every page is a source of.
 *
 * "Reduce dynamic blur" turns the frost off and the slab opaque: an unblurred
 * page seen through it is exactly what the frost was there to prevent.
 */
@Composable
fun Modifier.iosMenuPanel(
    colors: IosMenuColors = iosMenuColors(),
    translucent: Boolean = false,
    backdrop: Backdrop? = null,
    hazeState: HazeState? = null,
    /** Paints the slab in this instead, as the held-item menu does to match its item's plate. */
    fillOverride: Color? = null,
    rimOverride: Color? = null,
    /** False where the caller casts [iosMenuShadow] itself, apart from the panel. */
    castsShadow: Boolean = true,
): Modifier {
    val reduceDynamicBlur by AppSettings.reduceDynamicBlur.collectAsStateWithLifecycle()
    val plain by AppSettings.disableBlendEffects.collectAsStateWithLifecycle()
    val blurs = translucent && !reduceDynamicBlur
    val backdropFrost = blurs && backdrop != null && isGlassSupported()
    val hazeFrost = blurs && !backdropFrost && hazeState != null
    val fill = fillOverride ?: if (backdropFrost || hazeFrost) {
        // Thinner on a dark panel while its rows are blended, which takes them
        // further into the colour behind; plain rows want the denser slab back.
        colors.fill.copy(alpha = if (!colors.dark) 0.72f else if (plain) 0.80f else 0.60f)
    } else {
        colors.fill
    }
    val shadowed = if (castsShadow) iosMenuShadow() else this
    val surface = if (hazeFrost) {
        val style = remember(colors, fill) { menuFrost(colors.fill, alpha = fill.alpha) }
        shadowed.clip(IosMenuShape).optimizedHazeEffect(state = hazeState, style = style)
    } else if (backdropFrost) {
        shadowed.menuBackdropFrost(backdrop, IosMenuShape, fill)
    } else {
        shadowed.clip(IosMenuShape).background(fill)
    }
    return surface
        .clip(IosMenuShape)
        .border(0.5.dp, rimOverride ?: colors.rim, IosMenuShape)
}

/** The shadow the menu panel casts. */
fun Modifier.iosMenuShadow(shape: Shape = IosMenuShape): Modifier = shadow(
    elevation = 24.dp,
    shape = shape,
    ambientColor = Color.Black.copy(alpha = 0.30f),
    spotColor = Color.Black.copy(alpha = 0.30f),
)

/**
 * The menu panel's frost drawn from a recorded [backdrop], in [shape] under
 * [fill] — the panel's own, and the player's drawers' and popups', so the two
 * are one material (see [com.music.hellomusic.ui.player.PlayerFrost]).
 */
fun Modifier.menuBackdropFrost(backdrop: Backdrop, shape: Shape, fill: Color): Modifier {
    val isLightFrost = fill.luminance() > 0.5f
    return drawBackdrop(
        backdrop = backdrop,
        shape = { shape },
        effects = {
            // iOS menus carry the page's hue through more strongly than the page
            // has it.
            colorControls(saturation = 1.85f)
            blur(LIQUID_GLASS_BACKDROP_BLUR.toPx() * MENU_BACKDROP_SCALE)
            if (isLightFrost && shape is CornerBasedShape && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                val edgePx = minOf(LIQUID_RIM_WIDTH_DP.dp.toPx(), size.minDimension * 0.46f) * MENU_BACKDROP_SCALE
                val amountPx = minOf(20.dp.toPx(), size.minDimension * 0.48f) * MENU_BACKDROP_SCALE
                lens(
                    refractionHeight = edgePx,
                    refractionAmount = amountPx,
                    depthEffect = true,
                    chromaticAberration = true,
                )
            }
        },
        highlight = if (isLightFrost) ({ Highlight.Default }) else null,
        shadow = null,
        onDrawSurface = { drawRect(fill) },
        // Sampled small: the blur hides the upscale, and the effect then runs over
        // a fraction of the pixels.
        backdropScale = MENU_BACKDROP_SCALE,
    )
}

/**
 * Exact white frosted Liquid Glass surface used by the 3-dots menu bar:
 * `colorControls(1.85f)` + `28.dp` blur + `lens` refraction + `Highlight.Default`
 * + `LIQUID_GLASS_LIGHT_FILL` (`#FFFBF9` at `72%` alpha), with Haze & solid fallbacks.
 */
@Composable
fun Modifier.menuBarWhiteGlass(
    shape: CornerBasedShape,
    backdrop: Backdrop?,
    hazeState: HazeState?,
): Modifier {
    val reduceDynamicBlur by AppSettings.reduceDynamicBlur.collectAsStateWithLifecycle()
    val glassPerformance by AppSettings.glassPerformance.collectAsStateWithLifecycle()
    val blurs = !reduceDynamicBlur
    val backdropFrost = blurs && backdrop != null && isGlassSupported()
    val hazeFrost = blurs && !backdropFrost && hazeState != null
    val fill = if (backdropFrost || hazeFrost) LIQUID_GLASS_LIGHT_FILL else Color(0xFFF6F6F7)

    if (backdropFrost) {
        return drawBackdrop(
            backdrop = backdrop,
            shape = { shape },
            effects = {
                colorControls(saturation = 1.85f)
                blur(LIQUID_GLASS_BACKDROP_BLUR.toPx() * MENU_BACKDROP_SCALE)
                if (!glassPerformance && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    val edgePx = minOf(LIQUID_RIM_WIDTH_DP.dp.toPx(), size.minDimension * 0.46f) * MENU_BACKDROP_SCALE
                    val amountPx = minOf(20.dp.toPx(), size.minDimension * 0.48f) * MENU_BACKDROP_SCALE
                    lens(
                        refractionHeight = edgePx,
                        refractionAmount = amountPx,
                        depthEffect = true,
                        chromaticAberration = true,
                    )
                }
            },
            highlight = { Highlight.Default },
            shadow = {
                Shadow(
                    radius = 28.dp,
                    offset = DpOffset(0.dp, 8.dp),
                    color = Color.Black.copy(alpha = 0.28f),
                )
            },
            onDrawSurface = {
                val snapshotPending = (backdrop as? SnapshotBackdrop)?.hasStill == false
                drawRect(if (snapshotPending) Color(0xFFF6F6F7).copy(alpha = 0.88f) else fill)
            },
            backdropScale = MENU_BACKDROP_SCALE,
        )
    }

    val shadowed = shadow(
        elevation = 24.dp,
        shape = shape,
        ambientColor = Color.Black.copy(alpha = 0.26f),
        spotColor = Color.Black.copy(alpha = 0.26f),
    )
    val surface = if (hazeFrost) {
        val style = remember(fill) { menuFrost(Color(0xFFF6F6F7), alpha = fill.alpha) }
        shadowed.clip(shape).optimizedHazeEffect(state = hazeState, style = style)
    } else {
        shadowed.clip(shape).background(fill, shape)
    }
    return surface
        .clip(shape)
        .border(0.75.dp, LIQUID_GLASS_RIM_BORDER_LIGHT, shape)
}

/**
 * The Now Playing sheet's frost: [menuBackdropFrost]'s blur and colour under
 * [fill], without the lens or the lit rim. Those are for a floating panel; this
 * one runs off three edges of the screen.
 */
internal fun Modifier.songSheetFrost(backdrop: Backdrop, fill: Color): Modifier = drawBackdrop(
    backdrop = backdrop,
    shape = { RectangleShape },
    effects = {
        colorControls(saturation = 1.85f)
        blur(LIQUID_GLASS_BACKDROP_BLUR.toPx() * MENU_BACKDROP_SCALE)
    },
    highlight = null,
    shadow = null,
    onDrawSurface = {
        // Nearly solid until the still is in, so the player is never seen
        // sharp through the sheet.
        val pending = (backdrop as? SnapshotBackdrop)?.hasStill == false
        drawRect(fill.copy(alpha = if (pending) 0.94f else SONG_SHEET_FROST_ALPHA))
    },
    backdropScale = MENU_BACKDROP_SCALE,
)

/** How much of the sheet is its own colour. Any thinner and its rows get hard to read over busy art. */
private const val SONG_SHEET_FROST_ALPHA = 0.72f

private val MENU_BLUR = 24.dp
private const val MENU_BACKDROP_SCALE = 0.25f

/** The longest a menu waits for its frost's still before growing without it. */
private const val STILL_WAIT_MS = 150L

/** The break between groups: a hairline inset from the panel's edges, with air either side. */
@Composable
fun IosMenuSeparator(colors: IosMenuColors = iosMenuColors()) {
    Box(
        Modifier
            .fillMaxWidth()
            .height(17.dp)
            .padding(horizontal = 18.dp),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(colors.separator),
        )
    }
}

/** The tiles across the top of a menu: the actions reached for most, side by side. */
@Composable
fun IosMenuQuickActions(content: @Composable RowScope.() -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(66.dp)
            .padding(horizontal = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        content = content,
    )
}

/** One tile of [IosMenuQuickActions]: the glyph over a short label. */
@Composable
fun RowScope.IosMenuQuickAction(
    icon: ImageVector,
    label: String,
    tint: Color? = null,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val colors = iosMenuColors()
    val menuHost = LocalIosMenuInteraction.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    DisposableEffect(pressed, menuHost) {
        if (pressed) menuHost?.setItemPressed(true)
        onDispose { if (pressed) menuHost?.setItemPressed(false) }
    }
    val color = if (enabled) colors.label else colors.secondaryLabel
    Column(
        modifier = Modifier
            .weight(1f)
            .fillMaxHeight()
            .clip(RoundedCornerShape(16.dp))
            .background(if (pressed) colors.pressed else Color.Transparent)
            .clickable(
                interactionSource = interaction,
                indication = null,
                enabled = enabled,
                role = Role.Button,
                onClick = {
                    menuHost?.markItemSelected()
                    onClick()
                },
            )
            .padding(horizontal = 4.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint ?: color,
            modifier = Modifier.size(23.dp),
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = label,
            color = color,
            fontSize = 12.sp,
            lineHeight = 15.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * One line of an iOS-style menu: the glyph leading in a fixed column, so the
 * labels line up whether a row has one or not, then the label with an
 * optional dimmer line under it, and an optional value at the far end.
 *
 * Pressing paints a rounded fill under the row rather than a ripple, the way
 * the panel's own platform does it.
 */
@Composable
fun IosMenuRow(
    label: String,
    icon: ImageVector?,
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
    description: String? = null,
    value: String? = null,
    iconTint: Color? = null,
    labelColor: Color? = null,
    valueColor: Color? = null,
    enabled: Boolean = true,
    trailing: (@Composable () -> Unit)? = null,
) {
    val colors = iosMenuColors()
    val menuHost = LocalIosMenuInteraction.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    DisposableEffect(pressed, menuHost) {
        if (pressed) menuHost?.setItemPressed(true)
        onDispose { if (pressed) menuHost?.setItemPressed(false) }
    }
    val alpha = if (enabled) 1f else 0.4f
    val foreground = labelColor ?: colors.label
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(if (pressed) colors.pressed else Color.Transparent)
            .then(
                if (onClick != null) {
                    Modifier.clickable(
                        interactionSource = interaction,
                        indication = null,
                        enabled = enabled,
                        role = Role.Button,
                        onClick = {
                            menuHost?.markItemSelected()
                            onClick()
                        },
                    )
                } else {
                    Modifier
                },
            )
            .heightIn(min = 40.dp)
            .padding(start = 12.dp, end = 14.dp, top = 9.dp, bottom = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(28.dp), contentAlignment = Alignment.Center) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = (iconTint ?: foreground).let { it.copy(alpha = it.alpha * alpha) },
                    modifier = Modifier.size(21.dp),
                )
            }
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(
                text = label,
                color = foreground.copy(alpha = foreground.alpha * alpha),
                style = MaterialTheme.typography.bodyLarge.copy(
                    fontSize = 17.sp,
                    lineHeight = 21.sp,
                    letterSpacing = (-0.3).sp,
                ),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (description != null) {
                Text(
                    text = description,
                    color = colors.secondaryLabel.copy(alpha = colors.secondaryLabel.alpha * alpha),
                    fontSize = 14.sp,
                    lineHeight = 17.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (value != null) {
            Spacer(Modifier.width(10.dp))
            Text(
                text = value,
                color = (valueColor ?: colors.secondaryLabel).let { it.copy(alpha = it.alpha * alpha) },
                fontSize = 15.sp,
                maxLines = 1,
            )
        }
        trailing?.invoke()
    }
}

/**
 * Liquid Glass button-to-menu morph popover ("With Peak" physics & SDF silhouette).
 *
 * One continuous Liquid Glass shape morphs directly from the tapped button
 * (`⋮`, `⋯`, or Account avatar) into the floating glass menu:
 * - Liquid metaball neck (`smin`) stretches from the button (`0–112ms`) and snaps cleanly.
 * - Droplet elongates along its velocity vector and swells at the `140ms` peak,
 *   pushing a subtle `84ms` light ripple ring across the page while sweeping a
 *   directional specular rim flare + chromatic lens refraction.
 * - Leading-edge jelly belly (`[1150, 21]`) keeps moving forward when the body
 *   brakes past target, then recoils smoothly into a `28.dp` superellipse panel.
 * - Item tapped: panel brightens while pressed, then lifts `15.dp`, blurs to
 *   `12.dp`, and dissolves in `105ms`.
 * - Outside tap / Back / Escape: reverses the morph (`[900, 58]`) back into the button.
 */
@Composable
fun <T : Any> IosMenuPopover(
    item: T?,
    anchor: Rect?,
    onDismiss: () -> Unit,
    backdrop: Backdrop? = null,
    hazeState: HazeState? = null,
    panelWidth: Dp = IosMenuWidth,
    useNavBarGlass: Boolean = false,
    hideAnchorWhileOpen: Boolean = true,
    collapsedTrigger: (@Composable () -> Unit)? = null,
    content: @Composable (T) -> Unit,
) {
    var last by remember { mutableStateOf<MenuSession<T>?>(null) }
    val requested = item?.let { currentItem ->
        val existing = last
        if (existing != null && existing.anchor == anchor) {
            existing.copy(item = currentItem)
        } else {
            val matched = anchor != null && anchor == MenuAnchor.lastConsumedBounds
            MenuSession(
                item = currentItem,
                anchor = anchor,
                anchorId = if (matched) MenuAnchor.lastConsumedId else 0,
                anchorVertical = if (matched) MenuAnchor.lastConsumedVertical else false,
            )
        }
    }
    if (requested != null && requested != last) {
        SideEffect { last = requested }
    }
    val shown = requested ?: last ?: return
    val menuItem = shown.item
    val menuAnchor = shown.anchor
    val open = item != null

    val context = LocalContext.current
    val appReduceAnimation by AppSettings.reduceAnimation.collectAsStateWithLifecycle()
    val glassPerformance by AppSettings.glassPerformance.collectAsStateWithLifecycle()
    val menuSpeed by AppSettings.liquidMenuSpeed.collectAsStateWithLifecycle()
    val menuPeakStrength by AppSettings.liquidMenuSmoothness.collectAsStateWithLifecycle()
    val liveSpeed by rememberUpdatedState(menuSpeed)
    val livePeakStrength by rememberUpdatedState(menuPeakStrength)
    val systemAnimationsOff = remember(context) {
        runCatching {
            Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
        }.getOrDefault(false)
    }
    val reduceMotion = appReduceAnimation || systemAnimationsOff

    val morphState = remember { LiquidGlassMorphState() }
    val interactionHost = remember { IosMenuInteractionHost() }
    val contentRimShader = remember { createContentRimShader() }
    val focusRequester = remember { FocusRequester() }

    // Hide the static ⋯ / ⋮ trigger the instant the morph owns the glass shape,
    // unless the caller keeps the anchor visible (e.g. top-right Account avatar).
    val morphOwnsButton = hideAnchorWhileOpen &&
        !reduceMotion &&
        shown.anchorId != 0 &&
        (morphState.phase != LiquidMorphPhase.IDLE)
    val activeAnchorId = if (morphOwnsButton) shown.anchorId else 0
    SideEffect {
        if (activeAnchorId != 0) MenuAnchor.setActive(activeAnchorId)
    }
    DisposableEffect(shown.anchorId) {
        onDispose {
            if (shown.anchorId != 0) MenuAnchor.clearActive(shown.anchorId)
        }
    }

    var animatedAnchor by remember { mutableStateOf<Rect?>(null) }

    LaunchedEffect(open, menuAnchor) {
        if (open) {
            val freshAnchor = animatedAnchor != menuAnchor
            if (freshAnchor && morphState.phase != LiquidMorphPhase.IDLE) {
                morphState.resetClosed()
            }
            animatedAnchor = menuAnchor
            interactionHost.reset()

            if (morphState.phase == LiquidMorphPhase.IDLE) {
                val startNanos = System.nanoTime()
                withFrameNanos { }
                (backdrop as? SnapshotBackdrop)?.takeIf {
                    isGlassSupported() && !AppSettings.reduceDynamicBlur.value
                }?.let { still ->
                    withTimeoutOrNull(STILL_WAIT_MS) { snapshotFlow { still.hasStill }.first { it } }
                }
                if (!reduceMotion) {
                    val waitedMs = (System.nanoTime() - startNanos) / 1_000_000L
                    val remainingHold = (LIQUID_PRESS_HOLD_MS - waitedMs).coerceAtLeast(0L)
                    if (remainingHold > 0L) delay(remainingHold)
                }
            }

            if (hideAnchorWhileOpen && shown.anchorId != 0 && !reduceMotion) {
                MenuAnchor.setActive(shown.anchorId)
            }
            morphState.startOpening(reduceMotion = reduceMotion)
            runCatching { focusRequester.requestFocus() }

            var prevNanos = withFrameNanos { it }
            while (true) {
                val nowNanos = withFrameNanos { it }
                val dtSec = (nowNanos - prevNanos) / 1_000_000_000f
                prevNanos = nowNanos
                val running = morphState.stepFrame(
                    rawDtSeconds = dtSec,
                    speed = liveSpeed,
                    peakStrength = livePeakStrength,
                    reduceMotion = reduceMotion,
                )
                if (!running) break
            }
        } else {
            val bySelection = interactionHost.selectedForClose
            morphState.startClosing(bySelection = bySelection, reduceMotion = reduceMotion)
            var prevNanos = withFrameNanos { it }
            while (true) {
                val nowNanos = withFrameNanos { it }
                val dtSec = (nowNanos - prevNanos) / 1_000_000_000f
                prevNanos = nowNanos
                val running = morphState.stepFrame(
                    rawDtSeconds = dtSec,
                    speed = liveSpeed,
                    peakStrength = livePeakStrength,
                    reduceMotion = reduceMotion,
                )
                if (!running) break
            }
            if (shown.anchorId != 0) MenuAnchor.clearActive(shown.anchorId)
            interactionHost.reset()
            animatedAnchor = null
            last = null
        }
    }

    PlayerBackHandler(enabled = open, onBack = onDismiss)

    val colors = iosMenuColors()
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val plain by AppSettings.disableBlendEffects.collectAsStateWithLifecycle()
    val scrim = Color.Black.copy(alpha = if (dark) 0.24f else 0.11f)
    val insets = WindowInsets.safeDrawing
    var overlayOffset by remember { mutableStateOf(Offset.Zero) }
    val showDebugHud = menuSpeed <= 0.26f && morphState.phase != LiquidMorphPhase.IDLE

    CompositionLocalProvider(LocalIosMenuInteraction provides interactionHost) {
        Layout(
            modifier = Modifier
                .fillMaxSize()
                .onGloballyPositioned { overlayOffset = it.positionInWindow() }
                .focusRequester(focusRequester)
                .focusable()
                .onPreviewKeyEvent { event ->
                    if (open && event.type == KeyEventType.KeyDown && event.key == Key.Escape) {
                        onDismiss()
                        true
                    } else {
                        false
                    }
                }
                .containSheetGestures(),
            content = {
                // 0: Dimming backdrop scrim
                Box(
                    Modifier
                        .fillMaxSize()
                        .drawBehind {
                            drawRect(scrim.copy(alpha = scrim.alpha * morphState.scrimAlpha))
                        }
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            enabled = open,
                            onClick = onDismiss,
                        ),
                )
                // 1: Unified Liquid Glass container (droplet + liquid neck + peak swell)
                Box(
                    Modifier.morphingGlassSurface(
                        morphState = morphState,
                        interactionHost = interactionHost,
                        colors = colors,
                        backdrop = backdrop,
                        hazeState = hazeState,
                        useNavBarGlass = useNavBarGlass,
                    ),
                )
                // 2: Expanded menu content (measured ONCE at final size, clipped to SDF contour)
                Box(
                    Modifier
                        .semantics { isTraversalGroup = true }
                        .pointerInput(open) {
                            if (!open) {
                                awaitEachGesture {
                                    val event = awaitPointerEvent(PointerEventPass.Initial)
                                    event.changes.forEach { it.consume() }
                                }
                            } else {
                                awaitEachGesture { awaitPointerEvent() }
                            }
                        },
                    propagateMinConstraints = true,
                ) {
                    Column(
                        Modifier
                            .then(
                                if (dark && !plain && collapsedTrigger == null) {
                                    Modifier.additiveChrome(true)
                                } else {
                                    Modifier
                                },
                            )
                            .graphicsLayer {
                                val s = morphState.contentScale
                                scaleX = s
                                scaleY = s
                                transformOrigin = TransformOrigin.Center
                                if (!dark || plain || collapsedTrigger != null) {
                                    compositingStrategy = CompositingStrategy.Offscreen
                                }
                            }
                            .padding(vertical = 8.dp),
                    ) {
                        content(menuItem)
                    }
                }
                // 3: Trigger glyph / Account avatar inside the morphing glass droplet
                Box(
                    modifier = Modifier
                        .then(
                            if (dark && !plain && collapsedTrigger == null) {
                                Modifier.additiveChrome(true)
                            } else {
                                Modifier
                            },
                        )
                        .graphicsLayer {
                            val a = if (reduceMotion) 0f else morphState.buttonAlpha
                            alpha = a
                            val s = lerp(0.75f, 1f, a)
                            scaleX = s
                            scaleY = s
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    if (collapsedTrigger != null) {
                        collapsedTrigger()
                    } else {
                        Icon(
                            imageVector = if (shown.anchorVertical) Icons.Rounded.MoreVert else Icons.Rounded.MoreHoriz,
                            contentDescription = null,
                            tint = colors.label,
                            modifier = Modifier.size(if (shown.anchorVertical) 20.dp else 21.dp),
                        )
                    }
                }
                // 4: Slow-motion (0.1x / 0.25x) debug telemetry pill
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(Color.Black.copy(alpha = 0.78f))
                        .border(0.5.dp, Color.White.copy(alpha = 0.22f), RoundedCornerShape(999.dp))
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                ) {
                    val ms = if (morphState.phase == LiquidMorphPhase.CLOSING_DISMISS ||
                        morphState.phase == LiquidMorphPhase.CLOSING_SELECT
                    ) {
                        morphState.closeElapsedMs.roundToInt()
                    } else {
                        morphState.elapsedMs.roundToInt()
                    }
                    val posPct = (morphState.posAlong.value * 100f).roundToInt()
                    val wPct = (morphState.actualWidthFraction * 100f).roundToInt()
                    val hPct = (morphState.actualHeightFraction * 100f).roundToInt()
                    Text(
                        text = "+${ms}ms  travel:${posPct}%  w:${wPct}%  h:${hPct}%  (${String.format("%.2f", menuSpeed)}x)",
                        color = Color.White,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                    )
                }
            },
        ) { measurables, constraints ->
            val width = constraints.maxWidth
            val height = constraints.maxHeight
            val margin = 14.dp.roundToPx()
            val top = insets.getTop(this) + 8.dp.roundToPx()
            val bottom = height - insets.getBottom(this) - 12.dp.roundToPx()
            val gapPx = LIQUID_PANEL_GAP.toPx()

            val scrimPlaceable = measurables[0].measure(Constraints.fixed(width, height))
            val targetPanelW = panelWidth.roundToPx().coerceAtMost((width - margin * 2).coerceAtLeast(1))
            val contentPlaceable = measurables[2].measure(
                Constraints(minWidth = targetPanelW, maxWidth = targetPanelW, maxHeight = (bottom - top).coerceAtLeast(0)),
            )
            val panelW = contentPlaceable.width
            val panelH = contentPlaceable.height

            val anchorBounds = menuAnchor?.translate(-overlayOffset)
            val right = anchorBounds?.right?.roundToInt() ?: (width - margin)
            val panelX = (right - panelW)
                .coerceIn(margin, (width - margin - panelW).coerceAtLeast(margin))
            val lowest = (bottom - panelH).coerceAtLeast(top)

            val panelY: Int
            val openUpward: Boolean
            val buttonCenterX: Float
            val buttonCenterY: Float
            val buttonW: Float
            val buttonH: Float

            if (anchorBounds == null) {
                panelY = lowest
                openUpward = true
                val defSize = LIQUID_BUTTON_DEFAULT_SIZE.toPx()
                buttonW = defSize
                buttonH = defSize
                buttonCenterX = (panelX + panelW) - defSize * 0.5f
                buttonCenterY = (panelY + panelH) + gapPx + defSize * 0.5f
            } else {
                val downY = (anchorBounds.bottom + gapPx).roundToInt()
                val upY = (anchorBounds.top - gapPx).roundToInt() - panelH
                val fitsBelow = downY + panelH <= bottom
                val fitsAbove = upY >= top
                openUpward = !fitsBelow && fitsAbove
                panelY = when {
                    !openUpward && fitsBelow -> downY.coerceAtLeast(top)
                    openUpward && fitsAbove -> upY.coerceAtMost(lowest)
                    anchorBounds.center.y > (top + bottom) * 0.5f -> upY.coerceIn(top, lowest)
                    else -> downY.coerceIn(top, lowest)
                }
                val diameter = minOf(anchorBounds.width, anchorBounds.height)
                    .coerceIn(32.dp.toPx(), 56.dp.toPx())
                buttonW = diameter
                buttonH = diameter
                buttonCenterX = anchorBounds.center.x
                buttonCenterY = anchorBounds.center.y
            }

            val panelCenterX = panelX + panelW * 0.5f
            val panelCenterY = panelY + panelH * 0.5f
            val openDir = if (openUpward) -1f else 1f

            // Feed exact dp travel geometry back to the physics engine
            morphState.travelDxDp = (panelCenterX - buttonCenterX) / density
            morphState.travelDyDp = (panelCenterY - buttonCenterY) / density
            morphState.openDirection = openDir
            morphState.startWidthFrac = if (panelW > 0) (buttonW / panelW.toFloat()).coerceIn(0.10f, 0.90f) else 0.2f

            val curCenterX: Float
            val curCenterY: Float
            val rawW: Float
            val rawH: Float
            val sw: Float
            val neckCx: Float
            val neckCy: Float
            val neckRadiusPx: Float
            val neckSmoothKPx = LIQUID_NECK_SMOOTH_K_DP.dp.toPx()
            val targetCornerPx = LIQUID_FINAL_CORNER_RADIUS.toPx()
            val liftPx = morphState.selectLiftDp.dp.toPx()

            if (reduceMotion) {
                curCenterX = panelCenterX
                curCenterY = panelCenterY
                rawW = panelW.toFloat()
                rawH = panelH.toFloat()
                sw = 1f
                neckCx = panelCenterX
                neckCy = panelCenterY
                neckRadiusPx = 0f
            } else {
                rawW = lerp(buttonW, panelW.toFloat(), morphState.width.value).coerceAtLeast(1f)
                rawH = lerp(buttonH, panelH.toFloat(), morphState.height.value).coerceAtLeast(1f)
                sw = morphState.swellFactor + if (interactionHost.isAnyItemPressed) LIQUID_PRESS_SWELL * 0.5f else 0f
                curCenterY = lerp(buttonCenterY, panelCenterY, morphState.posAlong.value) - liftPx
                curCenterX = lerp(buttonCenterX, panelCenterX, morphState.posSide.value)
                neckCx = lerp(buttonCenterX, curCenterX, morphState.neckFollowFrac)
                neckCy = lerp(buttonCenterY, curCenterY, morphState.neckFollowFrac)
                neckRadiusPx = morphState.neckRadiusDp.dp.toPx()
            }

            val halfW = (rawW * 0.5f * sw).coerceAtLeast(1f)
            val halfH = (rawH * 0.5f * sw).coerceAtLeast(1f)
            val mx = if (reduceMotion) 1f else morphState.cornerMix.value.coerceIn(0f, 1f)
            val curRadiusPx = lerp(minOf(halfW, halfH), minOf(targetCornerPx, minOf(halfW, halfH)), mx)

            // Unified bounding box enclosing swollen body + velocity stretch + liquid metaball neck
            val stretchPad = (kotlin.math.hypot(morphState.stretchX, morphState.stretchY) * maxOf(halfW, halfH) * 0.7f)
            var boxLeft = curCenterX - halfW - stretchPad
            var boxRight = curCenterX + halfW + stretchPad
            var boxTop = curCenterY - halfH - stretchPad
            var boxBottom = curCenterY + halfH + stretchPad
            if (neckRadiusPx > 0.4f) {
                val neckReach = neckRadiusPx + neckSmoothKPx * 0.5f
                boxLeft = minOf(boxLeft, neckCx - neckReach)
                boxRight = maxOf(boxRight, neckCx + neckReach)
                boxTop = minOf(boxTop, neckCy - neckReach)
                boxBottom = maxOf(boxBottom, neckCy + neckReach)
            }

            val glassX = boxLeft.roundToInt()
            val glassY = boxTop.roundToInt()
            val glassW = (boxRight.roundToInt() - glassX).coerceAtLeast(2)
            val glassH = (boxBottom.roundToInt() - glassY).coerceAtLeast(2)

            val glassShape = LiquidPeakMorphShape(
                bodyCenterX = curCenterX - glassX,
                bodyCenterY = curCenterY - glassY,
                halfW = halfW,
                halfH = halfH,
                cornerMix = mx,
                targetCornerPx = targetCornerPx,
                stretchX = if (reduceMotion) 0f else morphState.stretchX,
                stretchY = if (reduceMotion) 0f else morphState.stretchY,
                bellyPx = 0f,
                openDir = openDir,
                neckCenterX = neckCx - glassX,
                neckCenterY = neckCy - glassY,
                neckRadiusPx = neckRadiusPx,
                neckSmoothKPx = neckSmoothKPx,
            )

            morphState.currentRadiusPx = curRadiusPx
            morphState.currentShape = glassShape
            morphState.actualWidthFraction = if (panelW > 0) rawW / panelW.toFloat() else 1f
            morphState.actualHeightFraction = if (panelH > 0) rawH / panelH.toFloat() else 1f
            morphState.openUpward = openUpward

            val glassPlaceable = measurables[1].measure(Constraints.fixed(glassW, glassH))

            val triggerSize = minOf(buttonW, buttonH).roundToInt().coerceAtLeast(1)
            val triggerPlaceable = measurables[3].measure(Constraints.fixed(triggerSize, triggerSize))
            val triggerCenterX = if (morphState.phase == LiquidMorphPhase.OPENING) {
                lerp(buttonCenterX, curCenterX, 0.5f)
            } else {
                curCenterX
            }
            val triggerCenterY = if (morphState.phase == LiquidMorphPhase.OPENING) {
                lerp(buttonCenterY, curCenterY, 0.5f)
            } else {
                curCenterY
            }
            val triggerX = (triggerCenterX - triggerSize * 0.5f).roundToInt()
            val triggerY = (triggerCenterY - triggerSize * 0.5f).roundToInt()

            val debugPlaceable = if (showDebugHud) {
                measurables[4].measure(Constraints(maxWidth = width - margin * 2, maxHeight = height))
            } else {
                null
            }

            val contentX = (curCenterX - panelW * 0.5f).roundToInt()
            val contentY = (curCenterY - panelH * 0.5f).roundToInt()
            val contentClipShape = LiquidPeakMorphShape(
                bodyCenterX = curCenterX - contentX,
                bodyCenterY = curCenterY - contentY,
                halfW = halfW,
                halfH = halfH,
                cornerMix = mx,
                targetCornerPx = targetCornerPx,
                stretchX = if (reduceMotion) 0f else morphState.stretchX,
                stretchY = if (reduceMotion) 0f else morphState.stretchY,
                bellyPx = 0f,
                openDir = openDir,
                neckCenterX = neckCx - contentX,
                neckCenterY = neckCy - contentY,
                neckRadiusPx = neckRadiusPx,
                neckSmoothKPx = neckSmoothKPx,
            )

            val blurPx = morphState.contentBlurDp.dp.toPx()
            val rimWidthPx = LIQUID_RIM_WIDTH_DP.dp.toPx()
            val chromaticPx = (morphState.contentChromatic * 9f).dp.toPx()
            val selectCloseBlurPx = if (morphState.phase == LiquidMorphPhase.CLOSING_SELECT) blurPx else 0f

            layout(width, height) {
                if (morphState.phase == LiquidMorphPhase.IDLE) return@layout

                scrimPlaceable.place(0, 0)

                glassPlaceable.placeWithLayer(glassX, glassY) {
                    alpha = morphState.panelAlpha
                    if (selectCloseBlurPx > 0.35f && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        renderEffect = RenderEffect
                            .createBlurEffect(selectCloseBlurPx, selectCloseBlurPx, Shader.TileMode.CLAMP)
                            .asComposeRenderEffect()
                    } else {
                        renderEffect = null
                    }
                }

                contentPlaceable.placeWithLayer(contentX, contentY) {
                    alpha = morphState.contentAlpha
                    if (!reduceMotion) {
                        clip = true
                        shape = contentClipShape
                        renderEffect = buildLiquidContentRenderEffect(
                            blurPx = blurPx,
                            refractionFactor = morphState.contentRefraction,
                            chromaticPx = chromaticPx,
                            panelCenterX = curCenterX - contentX,
                            panelCenterY = curCenterY - contentY,
                            halfWidthPx = halfW,
                            halfHeightPx = halfH,
                            cornerRadiusPx = curRadiusPx,
                            rimWidthPx = rimWidthPx,
                            allowRimShader = !glassPerformance,
                            shaderCache = { contentRimShader },
                        )
                    } else {
                        renderEffect = null
                    }
                }

                if (!reduceMotion &&
                    morphState.buttonAlpha > 0.005f &&
                    (hideAnchorWhileOpen || collapsedTrigger != null)
                ) {
                    triggerPlaceable.place(triggerX, triggerY)
                }

                debugPlaceable?.place((width - debugPlaceable.width) / 2, top + 6.dp.roundToPx())
            }
        }
    }
}

private data class MenuSession<T : Any>(
    val item: T,
    val anchor: Rect?,
    val anchorId: Int,
    val anchorVertical: Boolean,
)

/**
 * Dynamic Liquid Glass surface for the unified morphing SDF container:
 * - Translucent fill, deep background blur, and peak-boosted outer lens refraction
 * - Sweeping directional specular rim highlight (`HighlightStyle.Default`) flaring at the `140ms` peak
 * - Unclipped ambient shadow + press brightening wash
 */
@Composable
private fun Modifier.morphingGlassSurface(
    morphState: LiquidGlassMorphState,
    interactionHost: IosMenuInteractionHost,
    colors: IosMenuColors,
    backdrop: Backdrop?,
    hazeState: HazeState?,
    useNavBarGlass: Boolean = false,
): Modifier {
    val dynamicShape: () -> CornerBasedShape = remember(morphState) {
        { morphState.currentShape }
    }

    if (useNavBarGlass && LocalLiquidGlassEnabled.current && isGlassSupported()) {
        // Single source of truth: reuse the exact navigation bar Liquid Glass
        // shader, backdrop blur, lens refraction, tint, highlight, and shadow.
        return this.liquidGlass(
            shapeProvider = dynamicShape,
            onDrawInvalidate = {
                morphState.currentShape
                morphState.panelProgress
                morphState.lightPeakBoost
                interactionHost.pressedCount
            },
        )
    }

    val reduceDynamicBlur by AppSettings.reduceDynamicBlur.collectAsStateWithLifecycle()
    val glassPerformance by AppSettings.glassPerformance.collectAsStateWithLifecycle()
    val blurs = !reduceDynamicBlur
    val backdropFrost = blurs && backdrop != null && isGlassSupported()
    val hazeFrost = blurs && !backdropFrost && hazeState != null
    val baseFill = if (backdropFrost || hazeFrost) {
        if (colors.dark) LIQUID_GLASS_DARK_FILL else LIQUID_GLASS_LIGHT_FILL
    } else {
        colors.fill
    }
    val rimBorder = if (colors.dark) LIQUID_GLASS_RIM_BORDER_DARK else LIQUID_GLASS_RIM_BORDER_LIGHT
    val pressWash = if (colors.dark) LIQUID_GLASS_PRESS_BRIGHTEN_DARK else LIQUID_GLASS_PRESS_BRIGHTEN_LIGHT

    if (backdropFrost) {
        return this
            .drawBehind {
                morphState.currentShape
                morphState.panelProgress
                morphState.lightPeakBoost
                interactionHost.pressedCount
            }
            .drawBackdrop(
                backdrop = backdrop,
                shape = dynamicShape,
                effects = {
                    colorControls(saturation = 1.85f)
                    blur(LIQUID_GLASS_BACKDROP_BLUR.toPx() * MENU_BACKDROP_SCALE)
                    if (!glassPerformance && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        val peakBoost = 1f + 0.55f * morphState.lightPeakBoost
                        val edgePx = minOf(LIQUID_RIM_WIDTH_DP.dp.toPx(), size.minDimension * 0.46f) * MENU_BACKDROP_SCALE
                        val amountPx = minOf((20f * peakBoost).dp.toPx(), size.minDimension * 0.48f) * MENU_BACKDROP_SCALE
                        lens(
                            refractionHeight = edgePx,
                            refractionAmount = amountPx,
                            depthEffect = true,
                            chromaticAberration = true,
                        )
                    }
                },
                highlight = {
                    val boost = morphState.lightPeakBoost
                    Highlight(
                        width = (0.65f + 1.15f * boost).dp,
                        style = HighlightStyle.Default(
                            color = Color.White.copy(alpha = (0.52f + 0.44f * boost).coerceIn(0f, 1f)),
                            angle = morphState.lightAngleDeg,
                        ),
                    )
                },
                shadow = {
                    Shadow(
                        radius = 28.dp,
                        offset = DpOffset(0.dp, (4f + 7f * morphState.panelProgress).dp),
                        color = Color.Black.copy(alpha = lerp(0.12f, 0.30f, morphState.panelProgress)),
                    )
                },
                onDrawSurface = {
                    val snapshotPending = (backdrop as? SnapshotBackdrop)?.hasStill == false
                    val surfaceColor = if (snapshotPending) colors.fill.copy(alpha = 0.88f) else baseFill
                    drawRect(surfaceColor)
                    if (interactionHost.isAnyItemPressed || morphState.pressGlow > 0.02f) {
                        val glowAlpha = maxOf(
                            if (interactionHost.isAnyItemPressed) pressWash.alpha else 0f,
                            pressWash.alpha * morphState.pressGlow,
                        )
                        drawRect(Color.White.copy(alpha = glowAlpha))
                    }
                },
                backdropScale = MENU_BACKDROP_SCALE,
            )
    }

    val currentShape = dynamicShape()
    val shadowed = shadow(
        elevation = 26.dp,
        shape = currentShape,
        ambientColor = Color.Black.copy(alpha = 0.30f),
        spotColor = Color.Black.copy(alpha = 0.30f),
    )
    val surface = if (hazeFrost) {
        val style = remember(colors, baseFill) { menuFrost(baseFill, alpha = baseFill.alpha) }
        shadowed.clip(currentShape).optimizedHazeEffect(state = hazeState, style = style)
    } else {
        shadowed.clip(currentShape).background(baseFill, currentShape)
    }
    val activeBorder = if (morphState.lightPeakBoost > 0.05f) {
        Color.White.copy(alpha = (rimBorder.alpha + 0.35f * morphState.lightPeakBoost).coerceIn(0f, 0.95f))
    } else {
        rimBorder
    }
    return surface
        .clip(currentShape)
        .then(if (interactionHost.isAnyItemPressed) Modifier.background(pressWash) else Modifier)
        .border((0.75f + 0.6f * morphState.lightPeakBoost).dp, activeBorder, currentShape)
}
