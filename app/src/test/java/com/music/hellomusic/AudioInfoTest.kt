package com.music.hellomusic

import android.media.AudioFormat
import com.music.hellomusic.data.NerdStats
import com.music.hellomusic.playback.AudioOutputStatus
import com.music.hellomusic.playback.AudioRouting
import com.music.hellomusic.playback.audio.bitperfect.BitPerfectOutput
import com.music.hellomusic.playback.audio.bluetooth.BluetoothTelemetry
import com.music.hellomusic.ui.components.AudioInfo
import com.music.hellomusic.ui.components.AudioInfoNote
import com.music.hellomusic.ui.components.AudioProcessing
import com.music.hellomusic.ui.components.BitPerfectState
import com.music.hellomusic.ui.components.Resampling
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The quality badge's sheet: nothing filled in that wasn't reported, and no unearned "bit-perfect". */
class AudioInfoTest {

    private val hiRes = NerdStats.Snapshot(
        mimeType = "audio/flac", bitrateKbps = 3200, sampleRateHz = 96_000, channels = 2, bitDepth = 24, container = "FLAC",
    )
    private val opus = NerdStats.Snapshot(
        mimeType = "audio/opus", bitrateKbps = 160, sampleRateHz = 48_000, channels = 2, bitDepth = 16,
    )
    private val exclusive = BitPerfectOutput.Status(
        active = true, driver = "USB", deviceName = "DAC", sampleRateHz = 96_000,
        outputBits = 24, sourceBits = 24, sourceRateHz = 96_000, exact = true, verified = true,
    )

    private fun info(
        stats: NerdStats.Snapshot?,
        output: AudioOutputStatus.Snapshot = AudioOutputStatus.Snapshot(),
        bitPerfect: BitPerfectOutput.Status = BitPerfectOutput.Status(),
        enabled: List<AudioProcessing> = emptyList(),
    ) = AudioInfo.of(stats, output, bitPerfect, enabled)

    @Test
    fun `a verified exclusive output is active and bypasses the effects`() {
        val it = info(hiRes, bitPerfect = exclusive, enabled = listOf(AudioProcessing.EQUALIZER))
        assertEquals(BitPerfectState.ACTIVE, it.bitPerfect)
        assertEquals(Resampling.None, it.resampling)
        assertEquals(emptyList<AudioProcessing>(), it.processing)
        assertEquals("DAC", it.device)
        assertNull(it.note)
    }

    @Test
    fun `bit-perfect is never claimed without proof`() {
        assertEquals(BitPerfectState.UNVERIFIED, info(hiRes, bitPerfect = exclusive.copy(verified = false)).bitPerfect)
        assertEquals(BitPerfectState.INACTIVE, info(hiRes, bitPerfect = exclusive.copy(exact = false)).bitPerfect)
        assertEquals(BitPerfectState.INACTIVE, info(opus, bitPerfect = exclusive).bitPerfect)
        val limited = info(hiRes, bitPerfect = exclusive.copy(dacLimited = true, sampleRateHz = 48_000))
        assertEquals(BitPerfectState.INACTIVE, limited.bitPerfect)
        assertEquals(AudioInfoNote.DacLimited, limited.note)
        assertEquals(Resampling.Converted(96_000, 48_000), limited.resampling)
        // Even an AudioTrack that matches the track goes through Android's mixer.
        val mixed = info(hiRes, AudioOutputStatus.Snapshot(actualSampleRateHz = 96_000, outputExact = true))
        assertEquals(BitPerfectState.INACTIVE, mixed.bitPerfect)
        assertEquals(Resampling.NoneInApp, mixed.resampling)
        assertEquals(AudioInfoNote.BitPerfectOff, mixed.note)
    }

    @Test
    fun `a lossy stream has no bit depth and no bit-perfect original`() {
        val it = info(opus)
        assertNull(it.bitDepth)
        assertEquals(AudioInfoNote.LossySource, it.note)
    }

    @Test
    fun `names what is changing the signal`() {
        val on = listOf(AudioProcessing.LOUDNESS, AudioProcessing.AUTOMIX)
        assertEquals(AudioInfoNote.Processed(on), info(hiRes, enabled = on).note)
    }

    @Test
    fun `bluetooth names its codec only when android did`() {
        fun over(codec: BluetoothTelemetry) = info(
            hiRes,
            AudioOutputStatus.Snapshot(routeKind = AudioRouting.Kind.BLUETOOTH, bluetoothTelemetry = codec),
        )
        val ldac = over(BluetoothTelemetry(isConnected = true, codecName = "LDAC", isAuthoritative = true))
        assertEquals("LDAC", ldac.bluetoothCodec)
        assertEquals(AudioInfoNote.LossyBluetooth, ldac.note)
        assertNull(over(BluetoothTelemetry(isConnected = true, codecName = "LDAC")).bluetoothCodec)
    }

    @Test
    fun `says when a 24-bit song is cut to 16`() {
        val out = AudioOutputStatus.Snapshot(actualEncoding = AudioFormat.ENCODING_PCM_16BIT)
        assertEquals(AudioInfoNote.DepthCut(24), info(hiRes, out).note)
    }

    @Test
    fun `nothing playing reports nothing`() {
        val it = info(null)
        assertNull(it.codec)
        assertNull(it.sampleRateHz)
        assertNull(it.resampling)
        assertNull(it.note)
    }
}
