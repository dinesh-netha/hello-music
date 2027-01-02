package com.music.hellomusic.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.music.hellomusic.R
import com.music.hellomusic.data.settings.AppSettings
import com.music.hellomusic.data.settings.AudioQuality
import com.music.hellomusic.data.settings.DownloadQuality

/**
 * Wi-Fi Streaming and Mobile Data Streaming: the ceiling for one connection.
 *
 * Unlike the app's other choice pages a pick doesn't leave the page. What each
 * rung costs is on it too, and a choice is worth reading that against.
 */
@Composable
internal fun StreamingQualityPage(wifi: Boolean, onAbout: () -> Unit) {
    val quality by (if (wifi) AppSettings.audioQualityWifi else AppSettings.audioQualityCellular)
        .collectAsStateWithLifecycle()
    ChoiceGroup(
        options = AudioQuality.choices,
        selected = quality.shownAs,
        label = { it.localizedLabel() },
        detail = { it.localizedDetail() },
        footer = qualityFooter(
            keepsStandard = quality == AudioQuality.STANDARD,
            stringResource(R.string.quality_fallback_note),
        ),
    ) {
        // Writes the one ceiling being edited and nothing else — which sources
        // a rung consults is read per stream off the connection in force; see
        // [AudioQuality.permits].
        if (wifi) AppSettings.setAudioQualityWifi(it) else AppSettings.setAudioQualityCellular(it)
    }
    DataEstimate(AudioQuality.choices.map { it.localizedLabel() to it.estimatedMegabytes(ESTIMATE_SECONDS) })
    HardwareNoteAndAbout(onAbout)
}

/** Priced per song like streaming, but paid once: a download is not fetched again on every replay. */
@Composable
internal fun DownloadQualityPage(onAbout: () -> Unit) {
    val quality by AppSettings.downloadQuality.collectAsStateWithLifecycle()
    ChoiceGroup(
        options = DownloadQuality.choices,
        selected = quality.shownAs,
        label = { it.localizedLabel() },
        detail = { it.localizedDetail() },
        footer = qualityFooter(
            keepsStandard = quality == DownloadQuality.STANDARD,
            stringResource(R.string.download_quality_dialog_subtitle),
        ),
        onSelect = AppSettings::setDownloadQuality,
    )
    DataEstimate(DownloadQuality.choices.map { it.localizedLabel() to it.estimatedMegabytes(ESTIMATE_SECONDS) })
    HardwareNoteAndAbout(onAbout)
}

/**
 * [note], then what plays where no source holds the AAC or ALAC the options
 * name, then — for someone still on the retired Standard — why their High
 * Quality costs less than the option says and how to change that.
 */
@Composable
private fun qualityFooter(keepsStandard: Boolean, note: String): String = listOfNotNull(
    note,
    stringResource(R.string.quality_sources_note),
    if (keepsStandard) stringResource(R.string.quality_standard_note) else null,
).joinToString("\n\n")

/** What lossless is, what it asks of the source and the hardware, and what the badge promises. */
@Composable
internal fun AboutLosslessPage() {
    val sections = listOf(
        R.string.about_lossless_what_title to stringResource(R.string.about_lossless_what),
        R.string.about_lossless_tiers_title to stringResource(R.string.about_lossless_tiers),
        R.string.about_lossless_source_title to stringResource(R.string.about_lossless_source),
        R.string.about_lossless_hardware_title to stringResource(R.string.about_lossless_hardware),
        R.string.bit_perfect_output to stringResource(R.string.about_lossless_bit_perfect),
    )
    SettingsGroup(topSpacing = 0.dp) {
        sections.forEachIndexed { index, (title, body) ->
            if (index > 0) InsetDivider()
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = ROW_INSET, vertical = 14.dp)
                    .semantics(mergeDescendants = true) {},
            ) {
                Text(
                    text = stringResource(title),
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                Text(
                    text = body,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
        }
    }
    DataEstimate(AudioQuality.choices.map { it.localizedLabel() to it.estimatedMegabytes(ESTIMATE_SECONDS) })
}

/** What [rows] cost, name by name, for a song of [ESTIMATE_SECONDS]. */
@Composable
private fun DataEstimate(rows: List<Pair<String, Int>>) {
    SettingsGroup(
        header = stringResource(R.string.quality_data_header),
        footer = stringResource(R.string.quality_data_note),
    ) {
        rows.forEachIndexed { index, (name, megabytes) ->
            if (index > 0) InsetDivider()
            Row(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 44.dp)
                    .padding(horizontal = ROW_INSET, vertical = 10.dp)
                    .semantics(mergeDescendants = true) {},
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = name,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(12.dp))
                Text(
                    text = "≈ $megabytes MB",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/** The line [ChoiceGroup] draws between its options, starting under the text. */
@Composable
private fun InsetDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(start = ROW_INSET),
        thickness = 0.5.dp,
        color = MaterialTheme.colorScheme.outline,
    )
}

@Composable
private fun HardwareNoteAndAbout(onAbout: () -> Unit) {
    SettingsGroup(footer = stringResource(R.string.quality_hardware_note)) {
        Row(
            Modifier
                .fillMaxWidth()
                .clickable(role = Role.Button, onClick = onAbout)
                .heightIn(min = 52.dp)
                .padding(horizontal = ROW_INSET, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.about_lossless_audio),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

/** The song the data estimates are for. */
private const val ESTIMATE_SECONDS = 180

private const val HIGH_QUALITY_CODEC = "AAC"
private const val HIGH_QUALITY_KBPS = 256
private const val LOSSLESS_CODEC = "ALAC"

@Composable
internal fun AudioQuality.localizedLabel(): String = stringResource(
    when (this) {
        AudioQuality.LOW -> R.string.high_efficiency
        AudioQuality.STANDARD, AudioQuality.HIGH -> R.string.high_quality
        AudioQuality.LOSSLESS -> R.string.lossless
        AudioQuality.HI_RES_LOSSLESS -> R.string.hi_res_lossless
    },
)

@Composable
internal fun DownloadQuality.localizedLabel(): String = stringResource(
    when (this) {
        DownloadQuality.LOW -> R.string.high_efficiency
        DownloadQuality.STANDARD, DownloadQuality.HIGH -> R.string.high_quality
        DownloadQuality.LOSSLESS -> R.string.lossless
        DownloadQuality.HI_RES_LOSSLESS -> R.string.hi_res_lossless
    },
)

/** What a rung asks for first. What arrives is whatever the source has; the footer says so. */
@Composable
private fun AudioQuality.localizedDetail(): String = when (this) {
    AudioQuality.LOW -> stringResource(R.string.quality_low_data)
    AudioQuality.STANDARD, AudioQuality.HIGH ->
        stringResource(R.string.quality_kbps, HIGH_QUALITY_CODEC, HIGH_QUALITY_KBPS)
    AudioQuality.LOSSLESS -> stringResource(R.string.quality_up_to_lossless, LOSSLESS_CODEC, 24, 48)
    AudioQuality.HI_RES_LOSSLESS -> stringResource(R.string.quality_up_to_lossless, LOSSLESS_CODEC, 24, 192)
}

@Composable
private fun DownloadQuality.localizedDetail(): String = when (this) {
    DownloadQuality.LOW -> stringResource(R.string.quality_low_data)
    DownloadQuality.STANDARD, DownloadQuality.HIGH ->
        stringResource(R.string.quality_kbps, HIGH_QUALITY_CODEC, HIGH_QUALITY_KBPS)
    DownloadQuality.LOSSLESS -> stringResource(R.string.quality_up_to_lossless, LOSSLESS_CODEC, 24, 48)
    DownloadQuality.HI_RES_LOSSLESS -> stringResource(R.string.quality_up_to_lossless, LOSSLESS_CODEC, 24, 192)
}
