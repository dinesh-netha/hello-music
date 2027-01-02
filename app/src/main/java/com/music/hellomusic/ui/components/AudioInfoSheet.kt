package com.music.hellomusic.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.music.hellomusic.R
import com.music.hellomusic.data.NerdStats
import com.music.hellomusic.data.QualityBadge
import com.music.hellomusic.data.QualityLevel
import com.music.hellomusic.sharedui.resources.Res
import com.music.hellomusic.sharedui.resources.ic_dolby_atmos
import com.music.hellomusic.sharedui.resources.ic_lossless
import org.jetbrains.compose.resources.painterResource

/**
 * The quality of the track that is playing, from the badge under the seek bar:
 * its level, a line of format when it is lossless, and the way to the quality settings. The full
 * list of readings is [AudioPipelineDialog]'s.
 */
@Composable
internal fun AudioInfoSheet(open: Boolean, onDismiss: () -> Unit, onOpenSettings: () -> Unit) {
    if (!open) return
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        val window = (LocalView.current.parent as? DialogWindowProvider)?.window
        SideEffect { window?.setDimAmount(DIM) }
        val stats by NerdStats.current.collectAsStateWithLifecycle()
        AudioInfoCard(stats, onDismiss, onOpenSettings)
    }
}

@Composable
private fun AudioInfoCard(stats: NerdStats.Snapshot?, onDismiss: () -> Unit, onOpenSettings: () -> Unit) {
    val level = QualityBadge.levelOf(stats)
    val colors = MaterialTheme.colorScheme
    // Plain white by day; by night a step up from black, to stand off the player.
    val container = if (colors.background.luminance() > 0.5f) colors.background else colors.surfaceVariant
    Column(
        modifier = Modifier
            .padding(horizontal = 24.dp)
            .widthIn(max = 400.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(container)
            .padding(top = 30.dp, bottom = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(
            painter = painterResource(
                if (level == QualityLevel.DOLBY_ATMOS) Res.drawable.ic_dolby_atmos else Res.drawable.ic_lossless,
            ),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.size(width = 74.dp, height = 48.dp),
        )
        Spacer(Modifier.height(20.dp))
        Text(
            text = stringResource(level?.label ?: R.string.audio_info_unknown),
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 20.dp),
        )
        audioFormatLine(stats)?.let {
            Text(
                text = it,
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 3.dp),
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 16.dp, top = 12.dp),
            horizontalArrangement = Arrangement.End,
        ) {
            TextButton(onClick = onOpenSettings) {
                Text(stringResource(R.string.settings), fontSize = 15.sp, color = SettingsBlue)
            }
            TextButton(onClick = onDismiss) {
                Text(
                    stringResource(android.R.string.ok),
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = SettingsBlue,
                )
            }
        }
    }
}

/**
 * "16-bit/44.1 kHz ALAC", or null for compressed audio, which goes by its level
 * alone. Whatever hasn't been measured is left out.
 */
internal fun audioFormatLine(stats: NerdStats.Snapshot?): String? {
    if (stats == null || !stats.isLossless) return null
    val shape = listOfNotNull(
        stats.bitDepth?.takeIf { it > 0 }?.let { "$it-bit" },
        stats.sampleRateHz?.takeIf { it > 0 }?.let(::rateText),
    ).joinToString("/")
    return listOfNotNull(shape.ifEmpty { null }, NerdStats.codecLabel(stats.mimeType))
        .joinToString(" ")
        .ifEmpty { null }
}

private const val DIM = 0.7f

private val QualityLevel.label: Int
    get() = when (this) {
        QualityLevel.HIGH_EFFICIENCY -> R.string.high_efficiency
        QualityLevel.HIGH_QUALITY -> R.string.high_quality
        QualityLevel.LOSSLESS -> R.string.lossless
        QualityLevel.HI_RES_LOSSLESS -> R.string.hi_res_lossless
        QualityLevel.DOLBY_ATMOS -> R.string.dolby_atmos
    }
