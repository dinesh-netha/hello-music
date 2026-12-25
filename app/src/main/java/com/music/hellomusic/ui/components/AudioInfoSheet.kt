package com.music.hellomusic.ui.components

import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.music.hellomusic.R
import com.music.hellomusic.data.NerdStats
import com.music.hellomusic.data.QualityBadge
import com.music.hellomusic.data.QualityKind
import com.music.hellomusic.data.settings.AppSettings
import com.music.hellomusic.playback.AudioOutputStatus
import com.music.hellomusic.playback.audio.bitperfect.BitPerfectOutput

/**
 * What is playing and how it reaches the output, from the quality badge under
 * the seek bar. The plain-language counterpart of [AudioPipelineDialog]: the
 * same live readings, only the ones a listener would ask about, and each left
 * out while nobody has reported it.
 */
@Composable
internal fun AudioInfoSheet(open: Boolean, onDismiss: () -> Unit, onOpenSettings: () -> Unit) {
    val context = LocalContext.current
    val reduceAnimation by AppSettings.reduceAnimation.collectAsStateWithLifecycle()
    val systemAnimationsOff = remember(context) {
        Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    }
    BottomRiseSheet(
        item = Unit.takeIf { open },
        onDismiss = onDismiss,
        containerColor = MaterialTheme.colorScheme.background,
        reduceMotion = reduceAnimation || systemAnimationsOff,
        title = stringResource(R.string.audio_info),
        // Tall enough that most phones show every row without a scroll.
        maxHeightFraction = 0.9f,
    ) {
        // Collected in here, so that nothing is while the sheet is away.
        val stats by NerdStats.current.collectAsStateWithLifecycle()
        val output by AudioOutputStatus.current.collectAsStateWithLifecycle()
        val bitPerfect by BitPerfectOutput.status.collectAsStateWithLifecycle()
        val loudness by AppSettings.loudnessNormalization.collectAsStateWithLifecycle()
        val equalizer by AppSettings.equalizerEnabled.collectAsStateWithLifecycle()
        val spatial by AppSettings.spatialAudio.collectAsStateWithLifecycle()
        val mixing by AppSettings.smartMixInProgress.collectAsStateWithLifecycle()
        AudioInfoContent(
            info = AudioInfo.of(
                stats = stats,
                output = output,
                bitPerfect = bitPerfect,
                enabled = buildList {
                    if (loudness && output.loudnessGainDb != null) add(AudioProcessing.LOUDNESS)
                    if (equalizer) add(AudioProcessing.EQUALIZER)
                    if (spatial) add(AudioProcessing.SPATIAL)
                    if (mixing) add(AudioProcessing.AUTOMIX)
                },
            ),
            onOpenSettings = onOpenSettings,
        )
    }
}

@Composable
internal fun ColumnScope.AudioInfoContent(info: AudioInfo, onOpenSettings: () -> Unit) {
    Column(
        Modifier
            .weight(1f, fill = false)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp),
    ) {
        Text(
            text = info.badge.name(),
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.padding(start = 4.dp, top = 22.dp, bottom = 14.dp),
        )
        InfoCard(
            listOf(
                R.string.audio_info_source_quality to info.badge.name(unknown = R.string.audio_info_unknown),
                R.string.pipeline_format to info.codec,
                R.string.audio_info_container to info.container?.takeIf { it != info.codec },
                R.string.pipeline_bitrate to info.bitrateKbps?.let { "$it kbps" },
                R.string.pipeline_bit_depth to info.bitDepth?.let { "$it-bit" },
                R.string.pipeline_sample_rate to info.sampleRateHz?.let(::rateText),
                R.string.pipeline_channels to when (info.channels) {
                    null -> null
                    1 -> stringResource(R.string.mono)
                    2 -> stringResource(R.string.stereo)
                    6 -> "5.1"
                    8 -> "7.1"
                    else -> info.channels.toString()
                },
                R.string.pipeline_source to info.source,
            ),
        )
        Spacer(Modifier.padding(top = 14.dp))
        InfoCard(
            listOf(
                R.string.pipeline_output_device to info.device,
                R.string.audio_info_bluetooth_codec to info.bluetoothCodec,
                R.string.audio_info_output_rate to info.outputRateHz?.let(::rateText),
                R.string.audio_info_bit_perfect to stringResource(
                    when (info.bitPerfect) {
                        BitPerfectState.ACTIVE -> R.string.audio_info_active
                        BitPerfectState.UNVERIFIED -> R.string.audio_info_unverified
                        BitPerfectState.INACTIVE -> R.string.audio_info_inactive
                    },
                ),
                R.string.audio_info_resampling to when (val it = info.resampling) {
                    null -> null
                    Resampling.None -> stringResource(R.string.audio_info_none)
                    Resampling.NoneInApp -> stringResource(R.string.audio_info_none_in_app)
                    is Resampling.Converted -> "${rateText(it.fromHz)} → ${rateText(it.toHz)}"
                },
                R.string.audio_info_processing to
                    if (info.processing.isEmpty()) stringResource(R.string.audio_info_none) else info.processing.names(),
            ),
        )
        info.note?.let {
            Text(
                text = it.text(),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 4.dp, end = 4.dp, top = 10.dp),
            )
        }
        Spacer(Modifier.padding(top = 8.dp))
    }
    Box(
        modifier = Modifier
            .padding(horizontal = 20.dp)
            .padding(top = 10.dp, bottom = 16.dp)
            .fillMaxWidth()
            .heightIn(min = 50.dp)
            .clip(CardShape)
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .clickable(role = Role.Button, onClick = onOpenSettings)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = stringResource(R.string.audio_quality_settings),
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.primary,
            textAlign = TextAlign.Center,
        )
    }
}

private val CardShape = RoundedCornerShape(14.dp)

/** One card of label and value pairs, without the ones that have no value. */
@Composable
private fun InfoCard(rows: List<Pair<Int, String?>>) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(CardShape)
            .background(MaterialTheme.colorScheme.surfaceVariant),
    ) {
        rows.filter { it.second != null }.forEachIndexed { index, (label, value) ->
            if (index > 0) {
                HorizontalDivider(
                    modifier = Modifier.padding(start = 16.dp),
                    thickness = 0.5.dp,
                    color = MaterialTheme.colorScheme.outline,
                )
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 38.dp)
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(label),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.width(16.dp))
                Text(
                    text = value.orEmpty(),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onBackground,
                    textAlign = TextAlign.End,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun QualityBadge.name(unknown: Int = R.string.audio_info): String = when (kind) {
    QualityKind.UNKNOWN -> stringResource(unknown)
    QualityKind.COMPRESSED -> text.orEmpty()
    QualityKind.HIGH_QUALITY -> stringResource(R.string.high_quality)
    QualityKind.LOSSLESS -> stringResource(R.string.lossless)
    QualityKind.HI_RES_LOSSLESS -> stringResource(R.string.hi_res_lossless)
    QualityKind.DOLBY_ATMOS -> stringResource(R.string.dolby_atmos)
}

@Composable
private fun List<AudioProcessing>.names(): String {
    val names = map {
        stringResource(
            when (it) {
                AudioProcessing.LOUDNESS -> R.string.loudness_normalization
                AudioProcessing.EQUALIZER -> R.string.equalizer
                AudioProcessing.SPATIAL -> R.string.spatial_audio
                AudioProcessing.AUTOMIX -> R.string.automix
            },
        )
    }
    return names.joinToString()
}

@Composable
private fun AudioInfoNote.text(): String = when (this) {
    AudioInfoNote.DacLimited -> stringResource(R.string.audio_info_note_dac)
    AudioInfoNote.LossySource -> stringResource(R.string.audio_info_note_lossy)
    is AudioInfoNote.Processed -> stringResource(R.string.audio_info_note_processed, by.names())
    AudioInfoNote.LossyBluetooth -> stringResource(R.string.audio_info_note_bluetooth)
    is AudioInfoNote.DepthCut -> stringResource(R.string.audio_info_note_depth, sourceBits, stringResource(R.string.output_precision))
    AudioInfoNote.BitPerfectOff -> stringResource(R.string.audio_info_note_off, stringResource(R.string.bit_perfect_output))
}
