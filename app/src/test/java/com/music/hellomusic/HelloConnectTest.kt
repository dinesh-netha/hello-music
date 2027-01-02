package com.music.hellomusic

import com.music.hellomusic.data.connect.ConnectPlatform
import com.music.hellomusic.data.connect.ConnectPlaybackSnapshot
import com.music.hellomusic.data.connect.ConnectedDevice
import com.music.hellomusic.data.connect.HelloConnect
import com.music.hellomusic.data.connect.PairingTicket
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HelloConnectTest {

    @Test
    fun `pairing QR URI round-trips valid ticket and rejects expired ticket`() {
        val ticket = PairingTicket(
            hostDeviceId = "phone-1",
            hostName = "Dinesh Pixel",
            platform = ConnectPlatform.ANDROID,
            oneTimeToken = "tok_12345678",
            expiresAtMs = 10_000L,
        )
        val uri = HelloConnect.buildPairingQrUri(ticket)
        val parsed = HelloConnect.parsePairingQrUri(uri, nowMs = 5_000L)
        assertNotNull(parsed)
        assertEquals("phone-1", parsed?.hostDeviceId)
        assertEquals("Dinesh Pixel", parsed?.hostName)
        assertEquals(ConnectPlatform.ANDROID, parsed?.platform)

        assertNull(HelloConnect.parsePairingQrUri(uri, nowMs = 10_001L))
    }

    @Test
    fun `clock offset and reconciled position preserve playback continuity across devices`() {
        // Server clock is +500ms ahead of client clock
        val offset = HelloConnect.estimateClockOffsetMs(
            t0ClientSendMs = 1_000L,
            t1ServerRecvMs = 1_520L,
            t2ServerSendMs = 1_520L,
            t3ClientRecvMs = 1_040L,
        )
        assertEquals(500L, offset)

        val snapshot = ConnectPlaybackSnapshot(
            sessionOwnerDeviceId = "desktop-1",
            revision = 4L,
            trackId = "song_xyz",
            positionMs = 45_000L,
            isPlaying = true,
            serverTimestampMs = 10_000L,
        )
        // Client local clock is 11_500ms -> server clock is 12_000ms -> +2,000ms elapsed
        val reconciled = HelloConnect.reconciledPositionMs(
            snapshot = snapshot,
            localNowMs = 11_500L,
            clockOffsetMs = offset,
        )
        assertEquals(47_000L, reconciled)
    }

    @Test
    fun `transferOwnership switches owner, increments revision, pauses old device, and ignores revoked device`() {
        val devices = mapOf(
            "phone-1" to ConnectedDevice("phone-1", "Phone", ConnectPlatform.ANDROID, 100L),
            "win-1" to ConnectedDevice("win-1", "Windows", ConnectPlatform.WINDOWS, 200L),
            "old-1" to ConnectedDevice("old-1", "Revoked", ConnectPlatform.WEB, 50L, revoked = true),
        )
        val current = ConnectPlaybackSnapshot(
            sessionOwnerDeviceId = "phone-1",
            revision = 1L,
            trackId = "track-1",
            positionMs = 30_000L,
            isPlaying = true,
            serverTimestampMs = 5_000L,
        )

        val (transferred, shouldPauseLocal) = HelloConnect.transferOwnership(
            current = current,
            localDeviceId = "phone-1",
            targetDeviceId = "win-1",
            authorizedDevices = devices,
            serverNowMs = 6_000L,
            reconciledPosMs = 31_000L,
        )
        assertEquals("win-1", transferred.sessionOwnerDeviceId)
        assertEquals(2L, transferred.revision)
        assertEquals(31_000L, transferred.positionMs)
        assertTrue(shouldPauseLocal)

        val (revokedAttempt, pausedOnRevoked) = HelloConnect.transferOwnership(
            current = transferred,
            localDeviceId = "win-1",
            targetDeviceId = "old-1",
            authorizedDevices = devices,
            serverNowMs = 7_000L,
            reconciledPosMs = 32_000L,
        )
        assertEquals("win-1", revokedAttempt.sessionOwnerDeviceId)
        assertFalse(pausedOnRevoked)
    }
}
