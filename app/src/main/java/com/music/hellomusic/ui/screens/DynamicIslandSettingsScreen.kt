package com.music.hellomusic.ui.screens

import android.graphics.Bitmap
import android.os.Build
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.res.ResourcesCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.music.hellomusic.R
import com.music.hellomusic.data.settings.AppSettings
import com.music.hellomusic.data.settings.IslandCardStyle
import com.music.hellomusic.data.settings.IslandOpeningStyle
import com.music.hellomusic.data.settings.IslandWaveColor
import com.music.hellomusic.data.settings.IslandWaveStyle
import com.music.hellomusic.island.IslandArt
import com.music.hellomusic.island.IslandConfig
import com.music.hellomusic.island.IslandGeometry
import com.music.hellomusic.island.IslandPermission
import com.music.hellomusic.island.IslandRect
import com.music.hellomusic.island.IslandScene
import com.music.hellomusic.island.IslandScreen
import com.music.hellomusic.ui.components.IosSwitch
import com.music.hellomusic.ui.components.SettingsSlider
import com.music.hellomusic.ui.icons.SfIcons
import kotlin.math.roundToInt

@Composable
fun DynamicIslandSettingsScreen(
    contentPadding: PaddingValues,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val dynamicIsland by AppSettings.dynamicIsland.collectAsStateWithLifecycle()
    val dynamicIslandInApp by AppSettings.dynamicIslandInApp.collectAsStateWithLifecycle()
    val dynamicIslandBelowBar by AppSettings.dynamicIslandBelowBar.collectAsStateWithLifecycle()
    val islandAllowed by IslandPermission.granted.collectAsStateWithLifecycle()
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { IslandPermission.refresh(context) }

    val cardStyle by AppSettings.dynamicIslandCardStyle.collectAsStateWithLifecycle()
    val glassBlurDp by AppSettings.dynamicIslandGlassBlurDp.collectAsStateWithLifecycle()
    val refraction by AppSettings.dynamicIslandRefraction.collectAsStateWithLifecycle()
    val brightness by AppSettings.dynamicIslandBrightness.collectAsStateWithLifecycle()
    val colourStrength by AppSettings.dynamicIslandColourStrength.collectAsStateWithLifecycle()
    val cornerRoundness by AppSettings.dynamicIslandCornerRoundness.collectAsStateWithLifecycle()

    val bgAnimation by AppSettings.dynamicIslandBgAnimation.collectAsStateWithLifecycle()
    val bgSpeed by AppSettings.dynamicIslandBgSpeed.collectAsStateWithLifecycle()
    val bassReact by AppSettings.dynamicIslandBassReact.collectAsStateWithLifecycle()
    val openingStyle by AppSettings.dynamicIslandOpeningStyle.collectAsStateWithLifecycle()

    val pillLength by AppSettings.dynamicIslandPillLength.collectAsStateWithLifecycle()
    val pillHeight by AppSettings.dynamicIslandPillHeight.collectAsStateWithLifecycle()
    val cardWidth by AppSettings.dynamicIslandCardWidth.collectAsStateWithLifecycle()
    val verticalOffsetDp by AppSettings.dynamicIslandVerticalOffsetDp.collectAsStateWithLifecycle()

    val showLike by AppSettings.dynamicIslandShowLike.collectAsStateWithLifecycle()
    val showShuffle by AppSettings.dynamicIslandShowShuffle.collectAsStateWithLifecycle()
    val showRepeat by AppSettings.dynamicIslandShowRepeat.collectAsStateWithLifecycle()
    val showLyrics by AppSettings.dynamicIslandShowLyrics.collectAsStateWithLifecycle()
    val marqueeTitle by AppSettings.dynamicIslandMarqueeTitle.collectAsStateWithLifecycle()
    val waveColor by AppSettings.dynamicIslandWaveColor.collectAsStateWithLifecycle()
    val waveStyle by AppSettings.dynamicIslandWaveStyle.collectAsStateWithLifecycle()
    val doubleTap by AppSettings.dynamicIslandDoubleTap.collectAsStateWithLifecycle()
    val swipeTrack by AppSettings.dynamicIslandSwipeTrack.collectAsStateWithLifecycle()
    val autoCloseSec by AppSettings.dynamicIslandAutoCloseSec.collectAsStateWithLifecycle()
    val pauseLingerMin by AppSettings.dynamicIslandPauseLingerMin.collectAsStateWithLifecycle()

    val config = IslandConfig(
        cardStyle = cardStyle,
        glassBlurDp = glassBlurDp,
        refraction = refraction,
        brightness = brightness,
        colourStrength = colourStrength,
        cornerRoundness = cornerRoundness,
        bgAnimation = bgAnimation,
        bgSpeed = bgSpeed,
        bassReact = bassReact,
        openingStyle = openingStyle,
        pillLength = pillLength,
        pillHeight = pillHeight,
        cardWidth = cardWidth,
        verticalOffsetDp = verticalOffsetDp,
        showLike = showLike,
        showShuffle = showShuffle,
        showRepeat = showRepeat,
        showLyrics = showLyrics,
        marqueeTitle = marqueeTitle,
        waveColor = waveColor,
        waveStyle = waveStyle,
        doubleTap = doubleTap,
        swipeTrack = swipeTrack,
        autoCloseSec = autoCloseSec,
        pauseLingerMin = pauseLingerMin,
    )

    Column(
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(contentPadding),
    ) {
        // ---- Live Preview ----
        DynamicIslandLivePreview(
            config = config,
            belowStatusBar = dynamicIslandBelowBar,
        )

        // ---- General ----
        val shown = dynamicIsland && islandAllowed
        val toggleIsland = { on: Boolean ->
            AppSettings.setDynamicIsland(on)
            if (on && !IslandPermission.refresh(context)) IslandPermission.request(context)
        }
        SettingsGroup(header = stringResource(R.string.dynamic_island_section_general)) {
            SettingsRow(
                icon = SfIcons.Phone,
                title = stringResource(R.string.dynamic_island),
                subtitle = stringResource(
                    if (islandAllowed) R.string.dynamic_island_subtitle else R.string.dynamic_island_needs_permission,
                ),
                trailing = { IosSwitch(checked = shown, onCheckedChange = toggleIsland) },
                onClick = { toggleIsland(!shown) },
            )
            RowDivider()
            SettingsSubRow(
                title = stringResource(R.string.dynamic_island_in_app),
                checked = dynamicIslandInApp,
                onCheckedChange = AppSettings::setDynamicIslandInApp,
            )
            RowDivider()
            SettingsSubRow(
                title = stringResource(R.string.dynamic_island_below_bar),
                subtitle = stringResource(R.string.dynamic_island_below_bar_subtitle),
                checked = dynamicIslandBelowBar,
                onCheckedChange = AppSettings::setDynamicIslandBelowBar,
            )
        }

        // ---- Look ----
        SettingsGroup(header = stringResource(R.string.dynamic_island_section_look)) {
            IslandChoiceRow(
                title = stringResource(R.string.dynamic_island_card_style),
                options = listOf(
                    IslandCardStyle.ALBUM_COLOURS to stringResource(R.string.dynamic_island_style_album),
                    IslandCardStyle.DARK_GLASS to stringResource(R.string.dynamic_island_style_dark_glass),
                    IslandCardStyle.CLEAR_GLASS to stringResource(R.string.dynamic_island_style_clear_glass),
                    IslandCardStyle.SOLID_BLACK to stringResource(R.string.dynamic_island_style_solid_black),
                ),
                selected = cardStyle,
                onSelect = AppSettings::setDynamicIslandCardStyle,
            )
            RowDivider()
            IslandSliderRow(
                title = stringResource(R.string.dynamic_island_glass_blur),
                value = glassBlurDp,
                valueRange = 0f..24f,
                valueLabel = "${glassBlurDp.roundToInt()} dp",
                onValueChange = AppSettings::setDynamicIslandGlassBlurDp,
            )
            RowDivider()
            IslandSliderRow(
                title = stringResource(R.string.dynamic_island_refraction),
                value = refraction,
                valueRange = 0f..1f,
                valueLabel = "${(refraction * 100f).roundToInt()}%",
                onValueChange = AppSettings::setDynamicIslandRefraction,
            )
            RowDivider()
            IslandSliderRow(
                title = stringResource(R.string.dynamic_island_brightness),
                value = brightness,
                valueRange = 0f..1f,
                valueLabel = "${(brightness * 100f).roundToInt()}%",
                onValueChange = AppSettings::setDynamicIslandBrightness,
            )
            RowDivider()
            IslandSliderRow(
                title = stringResource(R.string.dynamic_island_colour_strength),
                value = colourStrength,
                valueRange = 0f..1.5f,
                valueLabel = "${(colourStrength * 100f).roundToInt()}%",
                onValueChange = AppSettings::setDynamicIslandColourStrength,
            )
            RowDivider()
            IslandSliderRow(
                title = stringResource(R.string.dynamic_island_corner_roundness),
                value = cornerRoundness,
                valueRange = 0.5f..1.35f,
                valueLabel = "${(cornerRoundness * 100f).roundToInt()}%",
                onValueChange = AppSettings::setDynamicIslandCornerRoundness,
            )
        }

        // ---- Background Animation ----
        SettingsGroup(header = stringResource(R.string.dynamic_island_section_motion)) {
            SettingsSubRow(
                title = stringResource(R.string.dynamic_island_bg_animation),
                checked = bgAnimation,
                onCheckedChange = AppSettings::setDynamicIslandBgAnimation,
            )
            RowDivider()
            IslandSliderRow(
                title = stringResource(R.string.dynamic_island_bg_speed),
                value = bgSpeed,
                valueRange = 0.25f..2f,
                valueLabel = "${String.format("%.2f", bgSpeed)}x",
                enabled = bgAnimation,
                onValueChange = AppSettings::setDynamicIslandBgSpeed,
            )
            RowDivider()
            SettingsSubRow(
                title = stringResource(R.string.dynamic_island_bass_react),
                checked = bassReact,
                enabled = bgAnimation,
                onCheckedChange = AppSettings::setDynamicIslandBassReact,
            )
            RowDivider()
            IslandChoiceRow(
                title = stringResource(R.string.dynamic_island_opening_style),
                options = listOf(
                    IslandOpeningStyle.SMOOTH to stringResource(R.string.dynamic_island_opening_smooth),
                    IslandOpeningStyle.BOUNCY to stringResource(R.string.dynamic_island_opening_bouncy),
                ),
                selected = openingStyle,
                onSelect = AppSettings::setDynamicIslandOpeningStyle,
            )
        }

        // ---- Size & Position ----
        SettingsGroup(header = stringResource(R.string.dynamic_island_section_size)) {
            IslandSliderRow(
                title = stringResource(R.string.dynamic_island_pill_length),
                value = pillLength,
                valueRange = IslandGeometry.MIN_PILL_LENGTH..IslandGeometry.MAX_PILL_LENGTH,
                valueLabel = "${(pillLength * 100f).roundToInt()}%",
                onValueChange = AppSettings::setDynamicIslandPillLength,
            )
            RowDivider()
            IslandSliderRow(
                title = stringResource(R.string.dynamic_island_pill_height),
                value = pillHeight,
                valueRange = IslandGeometry.MIN_PILL_HEIGHT..IslandGeometry.MAX_PILL_HEIGHT,
                valueLabel = "${(pillHeight * 100f).roundToInt()}%",
                onValueChange = AppSettings::setDynamicIslandPillHeight,
            )
            RowDivider()
            IslandSliderRow(
                title = stringResource(R.string.dynamic_island_card_width),
                value = cardWidth,
                valueRange = IslandGeometry.MIN_CARD_WIDTH_SCALE..IslandGeometry.MAX_CARD_WIDTH_SCALE,
                valueLabel = "${(cardWidth * 100f).roundToInt()}%",
                onValueChange = AppSettings::setDynamicIslandCardWidth,
            )
            RowDivider()
            IslandSliderRow(
                title = stringResource(R.string.dynamic_island_vertical_offset),
                value = verticalOffsetDp,
                valueRange = IslandGeometry.MIN_VERTICAL_OFFSET_DP..IslandGeometry.MAX_VERTICAL_OFFSET_DP,
                valueLabel = "${verticalOffsetDp.roundToInt()} dp",
                onValueChange = AppSettings::setDynamicIslandVerticalOffsetDp,
            )
        }

        // ---- Content & Controls ----
        SettingsGroup(header = stringResource(R.string.dynamic_island_section_controls)) {
            SettingsSubRow(
                title = stringResource(R.string.dynamic_island_show_like),
                checked = showLike,
                onCheckedChange = AppSettings::setDynamicIslandShowLike,
            )
            RowDivider()
            SettingsSubRow(
                title = stringResource(R.string.dynamic_island_show_shuffle),
                checked = showShuffle,
                onCheckedChange = AppSettings::setDynamicIslandShowShuffle,
            )
            RowDivider()
            SettingsSubRow(
                title = stringResource(R.string.dynamic_island_show_repeat),
                checked = showRepeat,
                onCheckedChange = AppSettings::setDynamicIslandShowRepeat,
            )
            RowDivider()
            SettingsSubRow(
                title = stringResource(R.string.dynamic_island_show_lyrics),
                checked = showLyrics,
                onCheckedChange = AppSettings::setDynamicIslandShowLyrics,
            )
            RowDivider()
            SettingsSubRow(
                title = stringResource(R.string.dynamic_island_marquee_title),
                checked = marqueeTitle,
                onCheckedChange = AppSettings::setDynamicIslandMarqueeTitle,
            )
            RowDivider()
            IslandChoiceRow(
                title = stringResource(R.string.dynamic_island_wave_colour),
                options = listOf(
                    IslandWaveColor.ALBUM to stringResource(R.string.dynamic_island_wave_album),
                    IslandWaveColor.WHITE to stringResource(R.string.dynamic_island_wave_white),
                ),
                selected = waveColor,
                onSelect = AppSettings::setDynamicIslandWaveColor,
            )
            RowDivider()
            IslandChoiceRow(
                title = stringResource(R.string.dynamic_island_wave_style),
                options = listOf(
                    IslandWaveStyle.BARS to stringResource(R.string.dynamic_island_wave_bars),
                    IslandWaveStyle.DOTS to stringResource(R.string.dynamic_island_wave_dots),
                ),
                selected = waveStyle,
                onSelect = AppSettings::setDynamicIslandWaveStyle,
            )
            RowDivider()
            SettingsSubRow(
                title = stringResource(R.string.dynamic_island_double_tap),
                checked = doubleTap,
                onCheckedChange = AppSettings::setDynamicIslandDoubleTap,
            )
            RowDivider()
            SettingsSubRow(
                title = stringResource(R.string.dynamic_island_swipe_track),
                checked = swipeTrack,
                onCheckedChange = AppSettings::setDynamicIslandSwipeTrack,
            )
            RowDivider()
            IslandSliderRow(
                title = stringResource(R.string.dynamic_island_auto_close),
                value = autoCloseSec.toFloat(),
                valueRange = 0f..15f,
                valueLabel = if (autoCloseSec == 0) {
                    stringResource(R.string.dynamic_island_never)
                } else {
                    "${autoCloseSec}s"
                },
                onValueChange = { raw ->
                    val rounded = raw.roundToInt()
                    AppSettings.setDynamicIslandAutoCloseSec(if (rounded < 3) 0 else rounded)
                },
            )
            RowDivider()
            IslandSliderRow(
                title = stringResource(R.string.dynamic_island_pause_linger),
                value = pauseLingerMin.toFloat(),
                valueRange = 0f..15f,
                valueLabel = if (pauseLingerMin == 0) {
                    stringResource(R.string.dynamic_island_immediate)
                } else {
                    "${pauseLingerMin}m"
                },
                onValueChange = { AppSettings.setDynamicIslandPauseLingerMin(it.roundToInt()) },
            )
        }

        // ---- Reset to default ----
        SettingsGroup {
            DestructiveRow(
                label = stringResource(R.string.dynamic_island_reset),
                onClick = AppSettings::resetDynamicIslandDefaults,
            )
        }
    }
}

@Composable
private fun DynamicIslandLivePreview(
    config: IslandConfig,
    belowStatusBar: Boolean,
) {
    val context = LocalContext.current
    val density = LocalDensity.current.density
    var previewExpanded by remember { mutableStateOf(true) }
    var frameTick by remember { mutableIntStateOf(0) }

    val scene = remember(density) {
        val titleFace = runCatching { ResourcesCompat.getFont(context, R.font.sf_pro_display_semibold) }.getOrNull()
        val bodyFace = runCatching { ResourcesCompat.getFont(context, R.font.sf_pro_display_medium) }.getOrNull()
        IslandScene(density, 1f, titleFace, bodyFace).apply {
            val cover = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888).apply {
                eraseColor(android.graphics.Color.rgb(92, 62, 168))
            }
            val backdrop = Bitmap.createBitmap(32, 32, Bitmap.Config.ARGB_8888).apply {
                for (y in 0 until 32) {
                    for (x in 0 until 32) {
                        val r = (80 + x * 4).coerceAtMost(240)
                        val g = (40 + y * 5).coerceAtMost(200)
                        val b = (140 + ((x + y) * 2)).coerceAtMost(250)
                        setPixel(x, y, android.graphics.Color.rgb(r, g, b))
                    }
                }
            }
            setArt(IslandArt(cover, backdrop, android.graphics.Color.rgb(174, 140, 255)))
            setTrack("Hello Music — Liquid Glass Preview", "Anirudh Ravichander")
            setLyric("Drifting through the midnight frequencies")
            playing = true
            sounding = true
            canLike = true
            liked = true
            shuffled = false
            durationMs = 214_000L
            positionMs = 82_000L
            show()
        }
    }

    LaunchedEffect(config, belowStatusBar, previewExpanded) {
        scene.config = config
        scene.glass = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
        scene.clearBlurActive = config.cardStyle == IslandCardStyle.CLEAR_GLASS &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
        if (previewExpanded) scene.open() else scene.close()
    }

    LaunchedEffect(Unit) {
        var last = -1L
        while (true) {
            val now = withFrameNanos { it }
            val dt = if (last < 0L) 1f / 60f else ((now - last) / 1e9f).coerceAtMost(0.05f)
            last = now
            scene.step(dt)
            frameTick++
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = GROUP_INSET)
            .clip(GroupShape)
            .background(
                Brush.linearGradient(
                    listOf(
                        Color(0xFF1E293B),
                        Color(0xFF312E81),
                        Color(0xFF0F172A),
                    ),
                ),
            )
            .border(1.dp, Color.White.copy(alpha = 0.12f), GroupShape)
            .padding(14.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.dynamic_island_live_preview),
                color = Color.White.copy(alpha = 0.78f),
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                PreviewModeChip(
                    label = stringResource(R.string.dynamic_island_preview_pill),
                    selected = !previewExpanded,
                    onClick = { previewExpanded = false },
                )
                PreviewModeChip(
                    label = stringResource(R.string.dynamic_island_preview_card),
                    selected = previewExpanded,
                    onClick = { previewExpanded = true },
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(if (previewExpanded) 236.dp else 72.dp),
        ) {
            @Suppress("UNUSED_EXPRESSION")
            frameTick
            val w = size.width.roundToInt().coerceAtLeast(1)
            val statusBarH = (32f * density).roundToInt()
            val camSize = 22f * density
            val screen = IslandScreen(
                width = w,
                height = (size.height * 3f).roundToInt().coerceAtLeast(1000),
                density = density,
                statusBarHeight = statusBarH,
                camera = IslandRect(
                    left = (w - camSize) / 2f,
                    top = (statusBarH - camSize) / 2f,
                    width = camSize,
                    height = camSize,
                ),
            )
            val layout = IslandGeometry.layout(screen, belowStatusBar, config)
            scene.layout = layout
            val targetRect = if (previewExpanded) layout.expanded else layout.compact
            val desiredTop = ((size.height - targetRect.height) / 2f).coerceAtLeast(4f * density)
            val windowTop = targetRect.top - desiredTop
            scene.draw(drawContext.canvas.nativeCanvas, 0f, windowTop, pillOnly = false)
        }
    }
}

@Composable
private fun PreviewModeChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Text(
        text = label,
        color = if (selected) Color.Black else Color.White.copy(alpha = 0.85f),
        fontSize = 11.sp,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier
            .clip(CircleShape)
            .background(if (selected) Color.White else Color.White.copy(alpha = 0.14f))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 4.dp),
    )
}

@Composable
private fun <T> IslandChoiceRow(
    title: String,
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 15.dp, bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(horizontal = ROW_INSET),
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                // Inside the scroll, so the options run off at the card's edge.
                .padding(horizontal = ROW_INSET),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            options.forEach { (value, label) ->
                val active = value == selected
                Text(
                    text = label,
                    fontSize = 13.sp,
                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                    color = if (active) {
                        MaterialTheme.colorScheme.onPrimary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(
                            if (active) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerHighest
                            },
                        )
                        .clickable { onSelect(value) }
                        .padding(horizontal = 14.dp, vertical = 7.dp),
                )
            }
        }
    }
}

@Composable
private fun IslandSliderRow(
    title: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    valueLabel: String,
    enabled: Boolean = true,
    onValueChange: (Float) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = ROW_INSET, end = ROW_INSET, top = 15.dp, bottom = 6.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = if (enabled) 1f else 0.45f),
                modifier = Modifier.weight(1f).padding(end = 12.dp),
            )
            Text(
                text = valueLabel,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = if (enabled) 1f else 0.45f),
            )
        }
        SettingsSlider(
            value = value.coerceIn(valueRange.start, valueRange.endInclusive),
            onValueChange = onValueChange,
            valueRange = valueRange,
            enabled = enabled,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}
