package com.music.hellomusic.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.music.hellomusic.ui.icons.SfIcons
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale

/**
 * Live tunable parameters for the artist page progressive blur and dissolve scrim.
 * Defaults match the calibrated Apple Music artist profile values.
 */
@Immutable
internal data class ArtistBlurTuning(
    /** Vertical shift (px at 738h) moving the blur & fade UP (negative) or DOWN (positive). */
    val verticalShiftPx: Float = 37f,
    /** Optional blur sigma (px at 720w) descending from the very top edge. */
    val topBlurSigmaPx: Float = 0f,
    /** How far down the photo height the top blur extends. */
    val topBlurEndFrac: Float = 0.06f,
    /** Vertical position (in photo heights) where shoulder blur begins. */
    val blurStartY: Float = 505f / 738f,
    /** Gentle blur sigma (px at 720w) on shoulders right before the artist title. */
    val shoulderSigmaPx: Float = 4.5f,
    /** Mid blur sigma (px at 720w) at 70% of the full hero region. */
    val midSigmaPx: Float = 16f,
    /** End blur sigma (px at 720w) at [ARTIST_FOOT_END]. */
    val endSigmaPx: Float = 15f,
    /** Where the colour scrim starts fading in (fraction of [ARTIST_FOOT_END]). */
    val scrimStartFrac: Float = 0.32f,
    /** Opacity exponent / strength multiplier for the colour fade. */
    val scrimCurve: Float = 0.96f,
) {
    fun toSummaryText(): String = String.format(
        Locale.US,
        "verticalShift=%.0fpx\ntopBlur=%.1fpx (height=%.0f%%)\nblurStart=%.0f/738 (%.3f)\nshoulderSigma=%.1fpx\nmidSigma=%.1fpx\nendSigma=%.1fpx\nscrimStart=%.2f\nscrimCurve=%.2f",
        verticalShiftPx,
        topBlurSigmaPx,
        topBlurEndFrac * 100f,
        blurStartY * 738f,
        blurStartY,
        shoulderSigmaPx,
        midSigmaPx,
        endSigmaPx,
        scrimStartFrac,
        scrimCurve,
    )

    companion object {
        val DEFAULT = ArtistBlurTuning()
    }
}

/** Shared live state so sliders update the open artist page immediately. */
internal object ArtistBlurTunerState {
    private val _tuning = MutableStateFlow(ArtistBlurTuning.DEFAULT)
    val tuning: StateFlow<ArtistBlurTuning> = _tuning.asStateFlow()

    fun update(transform: (ArtistBlurTuning) -> ArtistBlurTuning) {
        _tuning.value = transform(_tuning.value)
    }

    fun reset() {
        _tuning.value = ArtistBlurTuning.DEFAULT
    }
}

/**
 * Separate, collapsible Liquid Glass floating controller for live manual
 * adjustment of the artist page progressive blur and dissolve fade.
 */
@Composable
internal fun ArtistBlurTunerOverlay(
    modifier: Modifier = Modifier,
) {
    val tuning by ArtistBlurTunerState.tuning.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var expanded by remember { mutableStateOf(false) }
    var copied by remember { mutableStateOf(false) }

    Box(modifier = modifier) {
        AnimatedVisibility(
            visible = !expanded,
            enter = fadeIn() + scaleIn(initialScale = 0.9f),
            exit = fadeOut() + scaleOut(targetScale = 0.9f),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier
                    .clip(CircleShape)
                    .background(Color(0xCC161618))
                    .border(0.75.dp, Color.White.copy(alpha = 0.18f), CircleShape)
                    .clickable {
                        copied = false
                        expanded = true
                    }
                    .padding(horizontal = 14.dp, vertical = 9.dp),
            ) {
                Icon(
                    imageVector = SfIcons.Tune,
                    contentDescription = "Adjust progressive blur",
                    tint = Color.White,
                    modifier = Modifier.size(16.dp),
                )
                Text(
                    text = "Blur Tuner",
                    color = Color.White,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }

        AnimatedVisibility(
            visible = expanded,
            enter = fadeIn() + scaleIn(initialScale = 0.94f),
            exit = fadeOut() + scaleOut(targetScale = 0.94f),
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 310.dp)
                    .clip(RoundedCornerShape(22.dp))
                    .background(Color(0xE0141416))
                    .border(0.75.dp, Color.White.copy(alpha = 0.18f), RoundedCornerShape(22.dp))
                    .padding(horizontal = 16.dp, vertical = 14.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "Progressive Blur Tuner",
                        color = Color.White,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = "Close",
                        color = Color.White.copy(alpha = 0.72f),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier
                            .clip(CircleShape)
                            .clickable { expanded = false }
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                }

                Spacer(Modifier.height(10.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = "Move",
                        color = Color.White.copy(alpha = 0.85f),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.weight(1f),
                    )
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.14f))
                            .clickable {
                                ArtistBlurTunerState.update {
                                    it.copy(verticalShiftPx = (it.verticalShiftPx - 12f).coerceIn(-180f, 180f))
                                }
                            }
                            .padding(horizontal = 12.dp, vertical = 5.dp),
                    ) {
                        Text("▲ Up", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                    }
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.14f))
                            .clickable {
                                ArtistBlurTunerState.update {
                                    it.copy(verticalShiftPx = (it.verticalShiftPx + 12f).coerceIn(-180f, 180f))
                                }
                            }
                            .padding(horizontal = 12.dp, vertical = 5.dp),
                    ) {
                        Text("▼ Down", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
                TunerSlider(
                    label = "Vertical Shift",
                    valueText = String.format(Locale.US, "%+.0f px", tuning.verticalShiftPx),
                    value = tuning.verticalShiftPx,
                    range = -180f..180f,
                    onChange = { v -> ArtistBlurTunerState.update { it.copy(verticalShiftPx = v) } },
                )
                TunerSlider(
                    label = "Top Blur",
                    valueText = String.format(Locale.US, "%.1f px", tuning.topBlurSigmaPx),
                    value = tuning.topBlurSigmaPx,
                    range = 0f..24f,
                    onChange = { v -> ArtistBlurTunerState.update { it.copy(topBlurSigmaPx = v) } },
                )
                TunerSlider(
                    label = "Top Blur Height",
                    valueText = String.format(Locale.US, "%.0f%%", tuning.topBlurEndFrac * 100f),
                    value = tuning.topBlurEndFrac,
                    range = 0.06f..0.40f,
                    onChange = { v -> ArtistBlurTunerState.update { it.copy(topBlurEndFrac = v) } },
                )
                TunerSlider(
                    label = "Blur Start",
                    valueText = String.format(Locale.US, "%.0f px", tuning.blurStartY * 738f),
                    value = tuning.blurStartY,
                    range = (380f / 738f)..(660f / 738f),
                    onChange = { v -> ArtistBlurTunerState.update { it.copy(blurStartY = v) } },
                )
                TunerSlider(
                    label = "Shoulder Blur",
                    valueText = String.format(Locale.US, "%.1f px", tuning.shoulderSigmaPx),
                    value = tuning.shoulderSigmaPx,
                    range = 0f..22f,
                    onChange = { v -> ArtistBlurTunerState.update { it.copy(shoulderSigmaPx = v) } },
                )
                TunerSlider(
                    label = "Mid Blur (70%)",
                    valueText = String.format(Locale.US, "%.1f px", tuning.midSigmaPx),
                    value = tuning.midSigmaPx,
                    range = 2f..45f,
                    onChange = { v -> ArtistBlurTunerState.update { it.copy(midSigmaPx = v) } },
                )
                TunerSlider(
                    label = "End Blur (100%)",
                    valueText = String.format(Locale.US, "%.1f px", tuning.endSigmaPx),
                    value = tuning.endSigmaPx,
                    range = 15f..100f,
                    onChange = { v -> ArtistBlurTunerState.update { it.copy(endSigmaPx = v) } },
                )
                TunerSlider(
                    label = "Fade Start",
                    valueText = String.format(Locale.US, "%.0f%%", tuning.scrimStartFrac * 100f),
                    value = tuning.scrimStartFrac,
                    range = 0.20f..0.78f,
                    onChange = { v -> ArtistBlurTunerState.update { it.copy(scrimStartFrac = v) } },
                )
                TunerSlider(
                    label = "Fade Curve",
                    valueText = String.format(Locale.US, "%.2fx", tuning.scrimCurve),
                    value = tuning.scrimCurve,
                    range = 0.45f..2.20f,
                    onChange = { v -> ArtistBlurTunerState.update { it.copy(scrimCurve = v) } },
                )

                Spacer(Modifier.height(10.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .weight(1f)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.12f))
                            .clickable {
                                copied = false
                                ArtistBlurTunerState.reset()
                            }
                            .padding(vertical = 8.dp),
                    ) {
                        Text("Reset", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .weight(1f)
                            .clip(CircleShape)
                            .background(Color.White)
                            .clickable {
                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                cm?.setPrimaryClip(ClipData.newPlainText("Artist Blur Tuning", tuning.toSummaryText()))
                                copied = true
                            }
                            .padding(vertical = 8.dp),
                    ) {
                        Text(
                            text = if (copied) "Copied!" else "Copy Values",
                            color = Color.Black,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TunerSlider(
    label: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onChange: (Float) -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(label, color = Color.White.copy(alpha = 0.85f), fontSize = 11.sp, fontWeight = FontWeight.Medium)
            Text(valueText, color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
        }
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onChange,
            valueRange = range,
            colors = SliderDefaults.colors(
                thumbColor = Color.White,
                activeTrackColor = Color.White,
                inactiveTrackColor = Color.White.copy(alpha = 0.22f),
            ),
            modifier = Modifier
                .fillMaxWidth()
                .height(26.dp),
        )
    }
}
