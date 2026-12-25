package com.music.hellomusic.ui.components

import com.music.hellomusic.data.NerdStats
import com.music.hellomusic.data.QualityBadge
import com.music.hellomusic.data.TelemetryProvenance
import com.music.hellomusic.playback.AudioOutputStatus
import com.music.hellomusic.playback.AudioRouting
import com.music.hellomusic.playback.audio.LosslessOutput
import com.music.hellomusic.playback.audio.bitperfect.BitPerfectOutput
import com.music.hellomusic.playback.dsd.DsdFormat

/** A stage of Hello Music's own that is changing the samples on their way out. */
internal enum class AudioProcessing { LOUDNESS, EQUALIZER, SPATIAL, AUTOMIX }

internal enum class BitPerfectState {
    /** The exclusive output has the DAC and every sample is reaching it unchanged. */
    ACTIVE,

    /** Asked of Android's mixer, which gives no way to read back whether it obliged. */
    UNVERIFIED,
    INACTIVE,
}

/** What happens to the sample rate between the decoder and the output. */
internal sealed interface Resampling {
    /** The exclusive output runs at the track's own rate. */
    data object None : Resampling

    /** The AudioTrack matches the track; what Android's mixer does after it isn't reported. */
    data object NoneInApp : Resampling
    data class Converted(val fromHz: Int, val toHz: Int) : Resampling
}

/** The one thing most worth knowing about why this isn't bit-perfect. */
internal sealed interface AudioInfoNote {
    data object DacLimited : AudioInfoNote
    data object LossySource : AudioInfoNote
    data class Processed(val by: List<AudioProcessing>) : AudioInfoNote
    data object LossyBluetooth : AudioInfoNote
    data class DepthCut(val sourceBits: Int) : AudioInfoNote
    data object BitPerfectOff : AudioInfoNote
}

/**
 * What the badge's sheet says about the track that is playing. A null is
 * something nobody has reported, and its row is left out rather than filled in.
 */
internal data class AudioInfo(
    val badge: QualityBadge,
    val codec: String?,
    val container: String?,
    val bitrateKbps: Int?,
    val sampleRateHz: Int?,
    /** The source's own depth. Null for a lossy codec, which has none; the decoder's PCM isn't it. */
    val bitDepth: Int?,
    val channels: Int?,
    val source: String?,
    val device: String?,
    val outputRateHz: Int?,
    val bitPerfect: BitPerfectState,
    val resampling: Resampling?,
    val processing: List<AudioProcessing>,
    val bluetoothCodec: String?,
    val note: AudioInfoNote?,
) {
    companion object {
        fun of(
            stats: NerdStats.Snapshot?,
            output: AudioOutputStatus.Snapshot,
            bitPerfect: BitPerfectOutput.Status,
            /** Stages switched on, before the exclusive output's bypass is taken into account. */
            enabled: List<AudioProcessing>,
        ): AudioInfo {
            val lossless = stats?.isLossless == true
            val dsd = stats?.mimeType?.startsWith("audio/dsd") == true
            // DSD is turned into PCM before the renderer sees it, so what it is
            // compared with further down is that PCM's rate.
            val decodedRate = if (dsd) DsdFormat.PCM_RATE else stats?.sampleRateHz
            val outputRate = if (bitPerfect.active) bitPerfect.sampleRateHz.takeIf { it > 0 } else output.actualSampleRateHz
            val processing = if (bitPerfect.active) emptyList() else enabled
            val bluetooth = output.routeKind == AudioRouting.Kind.BLUETOOTH
            val bluetoothCodec = output.bluetoothTelemetry
                ?.takeIf { bluetooth && it.isConnected && it.hasNamedCodec }
                ?.codecName
            val state = when {
                !bitPerfect.active || !bitPerfect.exact || bitPerfect.dacLimited || !lossless || dsd ->
                    BitPerfectState.INACTIVE
                bitPerfect.verified -> BitPerfectState.ACTIVE
                else -> BitPerfectState.UNVERIFIED
            }
            val depth = stats?.bitDepth?.takeIf { lossless }
            val outputBits = when (output.actualEncoding) {
                android.media.AudioFormat.ENCODING_PCM_16BIT -> 16
                else -> null
            }
            val note = when {
                stats == null || state == BitPerfectState.ACTIVE -> null
                bitPerfect.active && bitPerfect.dacLimited -> AudioInfoNote.DacLimited
                !lossless -> AudioInfoNote.LossySource.takeIf { stats.mimeType != null }
                processing.isNotEmpty() -> AudioInfoNote.Processed(processing)
                bluetooth && bluetoothCodec?.let(LosslessOutput::isBitExactBluetoothCodec) != true ->
                    AudioInfoNote.LossyBluetooth
                bitPerfect.active -> null
                depth != null && depth > 16 && outputBits == 16 -> AudioInfoNote.DepthCut(depth)
                else -> AudioInfoNote.BitPerfectOff
            }
            return AudioInfo(
                badge = QualityBadge.of(stats),
                codec = NerdStats.codecLabel(stats?.mimeType),
                container = stats?.container,
                bitrateKbps = stats?.bitrateKbps
                    ?.takeIf { it > 0 && stats.bitrateProvenance != TelemetryProvenance.DERIVED },
                sampleRateHz = stats?.sampleRateHz,
                bitDepth = depth,
                channels = stats?.channels?.takeIf { it > 0 },
                source = stats?.sourceName?.takeIf { it.isNotBlank() },
                device = (bitPerfect.deviceName.takeIf { bitPerfect.active } ?: output.deviceName)
                    .takeIf { it.isNotBlank() },
                outputRateHz = outputRate,
                bitPerfect = state,
                resampling = when {
                    decodedRate == null || outputRate == null -> null
                    decodedRate != outputRate -> Resampling.Converted(decodedRate, outputRate)
                    bitPerfect.active -> Resampling.None
                    else -> Resampling.NoneInApp
                },
                processing = processing,
                bluetoothCodec = bluetoothCodec,
                note = note,
            )
        }
    }
}
