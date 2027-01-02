package com.music.hellomusic.ui.lockscreen

import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.music.hellomusic.R
import com.music.hellomusic.data.settings.GlassChoice
import com.music.hellomusic.data.settings.GlassLook
import com.music.hellomusic.data.settings.LockScreenGlass
import com.music.hellomusic.data.wallpaper.GlassSurface
import com.music.hellomusic.data.wallpaper.WALLPAPER_MAX_ZOOM
import com.music.hellomusic.data.wallpaper.WallpaperAdjustments
import com.music.hellomusic.data.wallpaper.WallpaperFraming
import com.music.hellomusic.data.wallpaper.WallpaperGeometry
import com.music.hellomusic.ui.components.IosSwitch
import com.music.hellomusic.ui.components.SettingsSlider
import com.music.hellomusic.ui.components.backdrop.backdrops.LayerBackdrop
import com.music.hellomusic.ui.icons.SfIcons
import com.music.hellomusic.ui.screens.SegmentedControl
import dev.chrisbanes.haze.HazeState
import kotlin.math.roundToInt


/** The panel's glass: dark and quiet, so that what is being chosen stands out and the words can be read. */
private val PanelLook = LockScreenGlass.FROSTED.look.copy(tint = 0.62f, tintColour = 0x15151A, reflection = 0.16f, colour = 1.2f)
private val ButtonLook = PanelLook.copy(tint = 0.45f)

/** The colours a glass can be tinted with. */
private val TINTS = listOf(0xFFFFFF, 0xFFD9A8, 0xFFB3C4, 0xB9D4FF, 0xB8F0D2, 0xD3C2FF, 0x101014)

@Composable
internal fun LockWallpaperEditor(
    draft: LockWallpaperDraft,
    firstTab: WallpaperEditorTab,
    loading: Boolean,
    /** Something differs from what the lock screen has. */
    changed: Boolean,
    onChange: (LockWallpaperDraft) -> Unit,
    onPick: () -> Unit,
    onBrowse: () -> Unit,
    onApply: () -> Unit,
    onClose: () -> Unit,
) {
    var tab by rememberSaveable { mutableStateOf(firstTab) }
    var surface by rememberSaveable { mutableStateOf(GlassSurface.WALLPAPER_CLOCK) }
    var music by rememberSaveable { mutableStateOf(firstTab == WallpaperEditorTab.MUSIC) }
    var controls by rememberSaveable { mutableStateOf(true) }
    var leaving by remember { mutableStateOf(false) }
    val close = { if (changed) leaving = true else onClose() }
    BackHandler { if (controls) close() else controls = true }

    val window = LocalWindowInfo.current.containerSize
    val photo = rememberPreviewPhoto(draft.config.photo, window.width, window.height)
    val live by rememberUpdatedState(draft)
    val change by rememberUpdatedState(onChange)
    val frame: (WallpaperFraming) -> Unit = { change(live.copy(config = live.config.copy(framing = it))) }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        LockWallpaperScene(draft, photo, music) { haze, backdrop ->
            // Over the lock screen, so that nothing on it can be pressed from here.
            Box(
                Modifier.fillMaxSize().pointerInput(photo) {
                    detectTransformGestures { centroid, pan, zoom, _ ->
                        if (photo == null || music) return@detectTransformGestures
                        frame(
                            WallpaperGeometry.pinch(
                                live.config.framing, photo.width, photo.height, size.width, size.height,
                                centroid.x - pan.x, centroid.y - pan.y, pan.x, pan.y, zoom,
                            ),
                        )
                    }
                },
            )
            Box(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    if (controls) RoundGlass(SfIcons.Close, stringResource(R.string.close), haze, backdrop, close) else Spacer(Modifier.size(44.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        RoundGlass(
                            if (controls) SfIcons.VisibilityOff else SfIcons.Sliders,
                            stringResource(if (controls) R.string.wallpaper_hide_controls else R.string.wallpaper_show_controls),
                            haze,
                            backdrop,
                        ) { controls = !controls }
                        if (controls) {
                            val can = draft.config.photo != null && !loading
                            Box(
                                Modifier
                                    .height(44.dp)
                                    .clip(CircleShape)
                                    .background(Color.White.copy(alpha = if (can) 1f else 0.35f))
                                    .clickable(enabled = can, role = Role.Button, onClick = onApply)
                                    .padding(horizontal = 20.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(stringResource(R.string.wallpaper_apply), color = Color.Black, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }

                if (loading || (draft.config.photo == null && !controls)) {
                    Box(Modifier.align(Alignment.Center)) { if (loading) CircularProgressIndicator(color = Color.White) }
                }

                // Out of the way of what is being changed: the card and the buttons are at the foot of the screen.
                val above = tab == WallpaperEditorTab.MUSIC ||
                    (tab == WallpaperEditorTab.GLASS && (surface == GlassSurface.MUSIC_CARD || surface == GlassSurface.QUICK_ACTIONS))
                val place by animateFloatAsState(if (above) -1f else 1f, tween(360, easing = FastOutSlowInEasing), label = "wallpaperPanel")
                AnimatedVisibility(
                    visible = controls,
                    enter = fadeIn() + slideInVertically { it / 3 },
                    exit = fadeOut() + slideOutVertically { it / 3 },
                    modifier = Modifier.padding(top = 56.dp).align(BiasAlignment(0f, place)),
                ) {
                    Column(
                        Modifier
                            .padding(10.dp)
                            .widthIn(max = 560.dp)
                            .fillMaxWidth()
                            .glass(haze, backdrop, PanelLook, 30.dp)
                            // Its own touches: a finger on the panel does not move the photo.
                            .pointerInput(Unit) { detectTransformGestures { _, _, _, _ -> } }
                            .padding(top = 12.dp, bottom = 10.dp),
                    ) {
                        Chips(
                            WallpaperEditorTab.entries.map { stringResource(it.title) },
                            tab.ordinal,
                        ) {
                            tab = WallpaperEditorTab.entries[it]
                            music = when (tab) {
                                WallpaperEditorTab.GLASS -> surface.ofMusic
                                WallpaperEditorTab.MUSIC -> true
                                else -> false
                            }
                        }
                        Column(
                            Modifier
                                .heightIn(max = with(androidx.compose.ui.platform.LocalDensity.current) { (window.height * 0.34f).toDp() })
                                .verticalScroll(rememberScrollState())
                                .padding(horizontal = 18.dp, vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            when (tab) {
                                WallpaperEditorTab.PHOTO -> PhotoPage(draft, photo != null, frame, onPick, onBrowse)
                                WallpaperEditorTab.ADJUST -> AdjustPage(draft.config.adjustments) {
                                    onChange(draft.copy(config = draft.config.copy(adjustments = it)))
                                }
                                WallpaperEditorTab.CLOCK -> ClockPage(draft, onChange)
                                WallpaperEditorTab.GLASS -> GlassPage(draft, surface, onChange) {
                                    surface = it
                                    music = it.ofMusic
                                }
                                WallpaperEditorTab.MUSIC -> MusicPage(draft, music, { music = it }, onChange)
                            }
                        }
                    }
                }
            }
        }
    }

    if (leaving) AlertDialog(
        onDismissRequest = { leaving = false },
        title = { Text(stringResource(R.string.wallpaper_discard_title)) },
        confirmButton = { TextButton(onClose) { Text(stringResource(R.string.wallpaper_discard)) } },
        dismissButton = { TextButton({ leaving = false }) { Text(stringResource(R.string.wallpaper_keep_editing)) } },
    )
}

/** It is on screen only with the music. */
private val GlassSurface.ofMusic: Boolean get() = this == GlassSurface.MUSIC_CLOCK || this == GlassSurface.MUSIC_CARD

@Composable
private fun PhotoPage(draft: LockWallpaperDraft, there: Boolean, onFrame: (WallpaperFraming) -> Unit, onPick: () -> Unit, onBrowse: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        WideButton(stringResource(R.string.wallpaper_from_photos), Modifier.weight(1f), onPick)
        WideButton(stringResource(R.string.wallpaper_from_files), Modifier.weight(1f), onBrowse)
    }
    if (!there) return
    Hint(stringResource(R.string.wallpaper_pinch_hint))
    val framing = draft.config.framing
    SliderRow(stringResource(R.string.wallpaper_zoom), framing.zoom, 1f..WALLPAPER_MAX_ZOOM, "%.1fx".format(framing.zoom)) {
        onFrame(framing.copy(zoom = it))
    }
    ResetRow(stringResource(R.string.wallpaper_reset_position), framing != WallpaperFraming()) { onFrame(WallpaperFraming()) }
}

@Composable
private fun AdjustPage(adjustments: WallpaperAdjustments, onChange: (WallpaperAdjustments) -> Unit) {
    SliderRow(stringResource(R.string.wallpaper_brightness), adjustments.brightness, -1f..1f, signed(adjustments.brightness)) {
        onChange(adjustments.copy(brightness = it.nearly(0f, 0.04f)))
    }
    SliderRow(stringResource(R.string.wallpaper_blur), adjustments.blur, 0f..40f, "${adjustments.blur.roundToInt()}") {
        onChange(adjustments.copy(blur = it))
    }
    SliderRow(stringResource(R.string.wallpaper_saturation), adjustments.saturation, 0f..2f, percent(adjustments.saturation)) {
        onChange(adjustments.copy(saturation = it.nearly(1f, 0.04f)))
    }
    SliderRow(stringResource(R.string.wallpaper_dim), adjustments.dim, 0f..0.8f, percent(adjustments.dim)) {
        onChange(adjustments.copy(dim = it))
    }
    ResetRow(stringResource(R.string.wallpaper_reset_adjustments), adjustments != WallpaperAdjustments()) { onChange(WallpaperAdjustments()) }
}

@Composable
private fun ClockPage(draft: LockWallpaperDraft, onChange: (LockWallpaperDraft) -> Unit) {
    SegmentedControl(
        options = listOf(stringResource(R.string.lock_screen_clock_large), stringResource(R.string.lock_screen_clock_compact)),
        selectedIndex = if (draft.largeClock) 0 else 1,
        onSelect = { onChange(draft.copy(largeClock = it == 0)) },
        modifier = Modifier.padding(vertical = 6.dp),
    )
    SwitchRow(stringResource(R.string.wallpaper_glass_date), draft.config.glassDate, enabled = draft.largeClock) {
        onChange(draft.copy(config = draft.config.copy(glassDate = it)))
    }
    Hint(stringResource(R.string.wallpaper_clock_hint))
}

@Composable
private fun GlassPage(
    draft: LockWallpaperDraft,
    surface: GlassSurface,
    onChange: (LockWallpaperDraft) -> Unit,
    onSurface: (GlassSurface) -> Unit,
) {
    val same = draft.config.sameGlass
    SwitchRow(stringResource(R.string.wallpaper_same_glass), same) {
        onChange(draft.copy(config = draft.config.copy(sameGlass = it)))
    }
    Chips(GlassSurface.entries.map { it.label() }, surface.ordinal, inset = 0.dp) { onSurface(GlassSurface.entries[it]) }
    // With one glass everywhere, it is that one glass that is changed, wherever it is looked at.
    val edited = if (same) GlassSurface.WALLPAPER_CLOCK else surface
    val choice = draft.glass(edited)
    val presets = LockScreenGlass.entries
    val own = edited == GlassSurface.QUICK_ACTIONS
    val names = (if (own) listOf(stringResource(R.string.wallpaper_glass_original)) else emptyList()) + presets.map { it.label() }
    Chips(names, if (choice == null) 0 else presets.indexOf(choice.preset) + if (own) 1 else 0, inset = 0.dp) {
        val picked = presets.getOrNull(if (own) it - 1 else it)
        onChange(draft.with(edited, picked?.let { preset -> GlassChoice(preset) }))
    }
    if (choice == null) return
    val look = choice.look
    fun tune(change: GlassLook.() -> GlassLook) = onChange(draft.with(edited, choice.tuned(change)))

    SliderRow(stringResource(R.string.wallpaper_glass_transparency), look.transparency, 0f..0.9f, percent(look.transparency)) { tune { copy(transparency = it) } }
    SliderRow(stringResource(R.string.wallpaper_glass_blur), look.blur, 0f..30f, "${look.blur.roundToInt()}") { tune { copy(blur = it) } }
    SliderRow(stringResource(R.string.wallpaper_glass_reflection), look.reflection, 0f..1f, percent(look.reflection)) { tune { copy(reflection = it) } }
    SliderRow(stringResource(R.string.wallpaper_glass_spread), look.spread, 0.1f..1f, percent(look.spread)) { tune { copy(spread = it) } }
    SliderRow(stringResource(R.string.wallpaper_glass_refraction), look.refraction, 0f..90f, percent(look.refraction / 90f)) { tune { copy(refraction = it) } }
    SliderRow(stringResource(R.string.wallpaper_glass_distortion), look.bezel, 4f..60f, percent((look.bezel - 4f) / 56f)) { tune { copy(bezel = it) } }
    SliderRow(stringResource(R.string.wallpaper_glass_edges), look.rim, 0f..1f, percent(look.rim)) { tune { copy(rim = it) } }
    SliderRow(stringResource(R.string.wallpaper_glass_shine), look.sheen, 0f..1f, percent(look.sheen)) { tune { copy(sheen = it) } }
    SliderRow(stringResource(R.string.wallpaper_glass_dispersion), look.fringe, 0f..12f, percent(look.fringe / 12f)) { tune { copy(fringe = it) } }
    SliderRow(stringResource(R.string.wallpaper_glass_frost), look.frost, 0f..1f, percent(look.frost)) { tune { copy(frost = it) } }
    SliderRow(stringResource(R.string.wallpaper_glass_adaptive), look.adaptive, 0f..1f, percent(look.adaptive)) { tune { copy(adaptive = it) } }
    SliderRow(stringResource(R.string.wallpaper_glass_tint), look.tint, 0f..0.8f, percent(look.tint)) { tune { copy(tint = it) } }
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        val name = stringResource(R.string.wallpaper_glass_tint)
        TINTS.forEachIndexed { index, colour ->
            val on = look.tintColour == colour
            Box(
                Modifier
                    .size(32.dp)
                    .border(2.dp, if (on) Color.White else Color.Transparent, CircleShape)
                    .padding(4.dp)
                    .clip(CircleShape)
                    .background(Color(0xFF000000.toInt() or colour))
                    .border(0.5.dp, Color.White.copy(alpha = 0.4f), CircleShape)
                    .semantics {
                        selected = on
                        contentDescription = "$name ${index + 1}"
                    }
                    // A colour nobody can see is not a choice: it brings some of itself along.
                    .clickable(role = Role.RadioButton) { tune { copy(tintColour = colour, tint = tint.coerceAtLeast(if (colour == 0xFFFFFF) 0f else 0.3f)) } },
            )
        }
    }
    ResetRow(stringResource(R.string.wallpaper_reset_glass), choice.custom != null) { onChange(draft.with(edited, GlassChoice(choice.preset))) }
}

@Composable
private fun MusicPage(draft: LockWallpaperDraft, music: Boolean, onMusic: (Boolean) -> Unit, onChange: (LockWallpaperDraft) -> Unit) {
    SegmentedControl(
        options = listOf(stringResource(R.string.wallpaper_preview_photo), stringResource(R.string.wallpaper_preview_music)),
        selectedIndex = if (music) 1 else 0,
        onSelect = { onMusic(it == 1) },
        modifier = Modifier.padding(vertical = 6.dp),
    )
    SwitchRow(stringResource(R.string.wallpaper_show_player), draft.player) { onChange(draft.copy(player = it)) }
    SwitchRow(stringResource(R.string.lock_screen_animated_artwork), draft.animatedArtwork, enabled = draft.player) {
        onChange(draft.copy(animatedArtwork = it))
    }
    SwitchRow(stringResource(R.string.lock_screen_tall_artwork), draft.tallArtwork, enabled = draft.player) { onChange(draft.copy(tallArtwork = it)) }
    Hint(stringResource(R.string.wallpaper_music_hint))
}

// ---- Parts --------------------------------------------------------------------

/** [look] behind this, or the blur that stands in for it. */
@Composable
private fun Modifier.glass(haze: HazeState, backdrop: LayerBackdrop, look: GlassLook, corner: Dp): Modifier =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && liquidGlassDraws) {
        liquidGlassSlab(backdrop, { look }, corner).clip(RoundedCornerShape(corner))
    } else {
        clip(RoundedCornerShape(corner)).lockGlass(haze, frostStyle(look, 0f))
    }

@Composable
private fun RoundGlass(icon: ImageVector, name: String, haze: HazeState, backdrop: LayerBackdrop, onClick: () -> Unit) {
    Box(
        Modifier.size(44.dp).glass(haze, backdrop, ButtonLook, 22.dp).clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, name, tint = Color.White, modifier = Modifier.size(20.dp))
    }
}

/** A row of names to pick one of, scrolling sideways where they do not fit. */
@Composable
private fun Chips(names: List<String>, selected: Int, inset: Dp = 14.dp, onSelect: (Int) -> Unit) {
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = inset, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        names.forEachIndexed { index, name ->
            val on = index == selected
            Text(
                text = name,
                fontSize = 14.sp,
                fontWeight = if (on) FontWeight.SemiBold else FontWeight.Medium,
                color = if (on) Color.Black else Color.White,
                maxLines = 1,
                modifier = Modifier
                    .clip(CircleShape)
                    .background(if (on) Color.White else Color.White.copy(alpha = 0.14f))
                    .semantics { this.selected = on }
                    .clickable(role = Role.Tab) { onSelect(index) }
                    .padding(horizontal = 15.dp, vertical = 9.dp),
            )
        }
    }
}

@Composable
private fun SliderRow(title: String, value: Float, range: ClosedFloatingPointRange<Float>, shown: String, onChange: (Float) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(top = 8.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(title, style = MaterialTheme.typography.bodyLarge, color = Color.White, modifier = Modifier.weight(1f))
            Text(shown, style = MaterialTheme.typography.bodyMedium, color = Color.White.copy(alpha = 0.66f))
        }
        SettingsSlider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onChange,
            valueRange = range,
            modifier = Modifier.fillMaxWidth().semantics { contentDescription = title },
        )
    }
}

@Composable
private fun SwitchRow(title: String, checked: Boolean, enabled: Boolean = true, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(enabled = enabled, role = Role.Switch) { onChange(!checked) }.padding(vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            title,
            style = MaterialTheme.typography.bodyLarge,
            color = Color.White.copy(alpha = if (enabled) 1f else 0.45f),
            modifier = Modifier.weight(1f).padding(end = 12.dp),
        )
        IosSwitch(checked = checked, onCheckedChange = onChange, enabled = enabled)
    }
}

@Composable
private fun WideButton(title: String, modifier: Modifier, onClick: () -> Unit) {
    Text(
        text = title,
        color = Color.White,
        fontSize = 15.sp,
        fontWeight = FontWeight.SemiBold,
        textAlign = TextAlign.Center,
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(Color.White.copy(alpha = 0.16f))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 14.dp),
    )
}

@Composable
private fun ResetRow(title: String, enabled: Boolean, onClick: () -> Unit) {
    Text(
        text = title,
        color = Color.White.copy(alpha = if (enabled) 0.9f else 0.35f),
        fontSize = 15.sp,
        fontWeight = FontWeight.Medium,
        modifier = Modifier.clip(CircleShape).clickable(enabled = enabled, role = Role.Button, onClick = onClick).padding(vertical = 10.dp),
    )
}

@Composable
private fun Hint(text: String) =
    Text(text, style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.66f), modifier = Modifier.padding(vertical = 4.dp))

@Composable
private fun GlassSurface.label(): String = stringResource(
    when (this) {
        GlassSurface.WALLPAPER_CLOCK -> R.string.wallpaper_surface_photo_clock
        GlassSurface.MUSIC_CLOCK -> R.string.wallpaper_surface_music_clock
        GlassSurface.MUSIC_CARD -> R.string.wallpaper_surface_card
        GlassSurface.QUICK_ACTIONS -> R.string.wallpaper_surface_buttons
    },
)

@Composable
private fun LockScreenGlass.label(): String = stringResource(
    when (this) {
        LockScreenGlass.LIQUID -> R.string.lock_screen_glass_liquid
        LockScreenGlass.CRYSTAL -> R.string.lock_screen_glass_crystal
        LockScreenGlass.WAFER -> R.string.lock_screen_glass_wafer
        LockScreenGlass.MIRROR -> R.string.lock_screen_glass_mirror
        LockScreenGlass.FROSTED -> R.string.lock_screen_glass_frosted
    },
)

private fun percent(share: Float) = "${(share * 100).roundToInt()}%"
private fun signed(share: Float) = (share * 100).roundToInt().let { if (it > 0) "+$it" else "$it" }

/** Settles on [rest] when within [reach] of it, so that the middle can be found again. */
private fun Float.nearly(rest: Float, reach: Float) = if (kotlin.math.abs(this - rest) < reach) rest else this
