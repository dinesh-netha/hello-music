package com.music.hellomusic

import com.music.hellomusic.data.connect.ConnectPlatform
import com.music.hellomusic.data.connect.ConnectPlaybackSnapshot
import com.music.hellomusic.data.connect.ConnectedDevice
import com.music.hellomusic.data.connect.HelloConnect
import com.music.hellomusic.data.connect.PairingTicket
import com.music.hellomusic.data.lyrics.HelloKaraokeEngine
import com.music.hellomusic.data.lyrics.LyricDisplayMode
import com.music.hellomusic.data.lyrics.LyricLoopRange
import com.music.hellomusic.data.offline.OfflineTrackRecord
import com.music.hellomusic.data.offline.SmartOfflineManager
import com.music.hellomusic.data.offline.SmartOfflinePolicy
import com.music.hellomusic.data.offline.SmartStorageCap
import com.music.hellomusic.playback.AudioOutputRoute
import com.music.hellomusic.playback.DeviceEqProfile
import com.music.hellomusic.playback.DeviceEqProfileStore
import com.music.hellomusic.playback.HelloDjMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class ConnectOfflineKaraokeDjTest {

    @Before
    fun setUp() {
        HelloConnect.clearConsumedTokensForTesting()
        DeviceEqProfileStore.clearAllForTesting()
    }

    @Test
    fun `HelloConnect prevents ticket replay and rolls back failed transfer`() {
        val ticket = PairingTicket("dev1", "Pixel", ConnectPlatform.ANDROID, "token123456", 2_000L)
        assertTrue(HelloConnect.consumePairingTicket(ticket, 1_000L))
        assertFalse(HelloConnect.consumePairingTicket(ticket, 1_100L))

        val devices = mapOf(
            "phone" to ConnectedDevice("phone", "Phone", ConnectPlatform.ANDROID, 100L),
            "laptop" to ConnectedDevice("laptop", "Laptop", ConnectPlatform.WINDOWS, 200L),
        )
        val snap = ConnectPlaybackSnapshot("phone", 1L, "song1", 154_000L, isPlaying = true)

        val (failedSnap, pauseOnFail) = HelloConnect.transferOwnershipWithAck(
            current = snap,
            localDeviceId = "phone",
            targetDeviceId = "laptop",
            authorizedDevices = devices,
            targetPreparedReady = false,
            serverNowMs = 5_000L,
            reconciledPosMs = 154_500L,
        )
        assertEquals("phone", failedSnap.sessionOwnerDeviceId)
        assertFalse(pauseOnFail)

        val (okSnap, pauseOnOk) = HelloConnect.transferOwnershipWithAck(
            current = snap,
            localDeviceId = "phone",
            targetDeviceId = "laptop",
            authorizedDevices = devices,
            targetPreparedReady = true,
            serverNowMs = 5_000L,
            reconciledPosMs = 154_500L,
        )
        assertEquals("laptop", okSnap.sessionOwnerDeviceId)
        assertTrue(pauseOnOk)
    }

    @Test
    fun `SmartOfflineManager protects manual downloads and enforces WiFi and battery rules`() {
        val policy = SmartOfflinePolicy(
            enabled = true,
            wifiOnly = true,
            minBatteryPercent = 20,
            storageCapBytes = SmartStorageCap.MB_500.bytes,
        )
        assertFalse(SmartOfflineManager.canDownloadNow(policy, onWifi = false, batteryPercent = 80, isCharging = false))
        assertFalse(SmartOfflineManager.canDownloadNow(policy, onWifi = true, batteryPercent = 10, isCharging = false))
        assertTrue(SmartOfflineManager.canDownloadNow(policy, onWifi = true, batteryPercent = 10, isCharging = true))

        val tracks = listOf(
            OfflineTrackRecord("manual_big", 400L * 1024 * 1024, isManualDownload = true, isFavorite = false, playCount = 0, lastPlayedAtMs = 1L),
            OfflineTrackRecord("smart_old", 200L * 1024 * 1024, isManualDownload = false, isFavorite = false, playCount = 1, lastPlayedAtMs = 10L),
            OfflineTrackRecord("smart_fav", 100L * 1024 * 1024, isManualDownload = false, isFavorite = true, playCount = 10, lastPlayedAtMs = 20L),
        )
        val plan = SmartOfflineManager.planEvictionForCap(tracks, SmartStorageCap.MB_500.bytes)
        assertFalse("manual_big" in plan.evictVideoIds)
        assertTrue("smart_old" in plan.evictVideoIds)
    }

    @Test
    fun `HelloKaraokeEngine supports bilingual lyrics, verse loop, and honest pitch scoring`() {
        val row = HelloKaraokeEngine.formatBilingualRow(
            timestampMs = 10_000L,
            original = "నా పాట",
            romanized = "Naa paata",
            translated = "My song",
            mode = LyricDisplayMode.SIMULTANEOUS_BILINGUAL,
        )
        assertEquals("నా పాట", row.primaryText)
        assertEquals("My song", row.secondaryText)

        assertTrue(HelloKaraokeEngine.shouldLoopBack(32_000L, LyricLoopRange(15_000L, 30_000L)))
        assertNull(HelloKaraokeEngine.computePitchAccuracyOrNull(440f, null))
        assertEquals(100, HelloKaraokeEngine.computePitchAccuracyOrNull(440f, 440f))

        // Verify KaraokeVocalReducer self-bypasses when disabled and attenuates center signal when enabled
        val block = com.music.hellomusic.playback.audio.AudioBlock(channelCount = 2, capacityFrames = 4)
        block.samples.fill(0.8f, 0, 8)
        block.setFrameCount(4)
        com.music.hellomusic.playback.audio.KaraokeVocalReducer.enabled = false
        com.music.hellomusic.playback.audio.KaraokeVocalReducer.process(block, 48_000)
        assertEquals(0.8f, block.samples[0], 0.0001f)

        com.music.hellomusic.playback.audio.KaraokeVocalReducer.reset()
        com.music.hellomusic.playback.audio.KaraokeVocalReducer.enabled = true
        com.music.hellomusic.playback.audio.KaraokeVocalReducer.process(block, 48_000)
        assertTrue(block.samples[0] < 0.5f)
        com.music.hellomusic.playback.audio.KaraokeVocalReducer.enabled = false
    }

    @Test
    fun `HelloDjMode and DeviceEqProfileStore maintain independent per-route EQ profiles`() {
        assertEquals(8, HelloDjMode.SMOOTH.defaultCrossfadeSec)
        assertTrue(HelloDjMode.INTELLIGENT_AUTOMIX.preferBeatAlignment)

        val customCar = DeviceEqProfile(
            route = AudioOutputRoute.CAR_AUDIO,
            bandGainsDb = listOf(4f, 2f, 0f, 1f, 3f),
            bassBoostLevel = 3,
            spatialEnabled = false,
        )
        DeviceEqProfileStore.saveProfile(customCar)
        assertEquals(customCar, DeviceEqProfileStore.getProfile(AudioOutputRoute.CAR_AUDIO))
        assertEquals(AudioOutputRoute.USB_DAC, DeviceEqProfileStore.getProfile(AudioOutputRoute.USB_DAC).route)
    }
}
