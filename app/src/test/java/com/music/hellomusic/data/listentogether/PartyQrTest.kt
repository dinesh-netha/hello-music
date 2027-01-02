package com.music.hellomusic.data.listentogether

import com.google.zxing.BarcodeFormat
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.qrcode.QRCodeWriter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PartyQrTest {
    @Test fun hostCodeSurvivesGalleryAndRotatedCameraFrames() {
        for (server in listOf(null, "https://party.example.org:8443/music")) {
            val link = JamInviteLink.url("a9b2c3", server)
            val expected = ParsedJamInvite("A9B2C3", server)
            val size = 320
            val stride = size + 16
            val qr = QRCodeWriter().encode(link, BarcodeFormat.QR_CODE, size, size)
            val rgb = IntArray(size * size)
            val yuv = ByteArray(stride * size)
            for (y in 0 until size) for (x in 0 until size) {
                rgb[y * size + x] = if (qr[x, y]) 0 else 0xffffff
                yuv[x * stride + size - 1 - y] = if (qr[x, y]) 16 else 235.toByte()
            }
            val gallery = RGBLuminanceSource(size, size, rgb)
            val frame = PlanarYUVLuminanceSource(yuv, stride, size, 0, 0, size, size, false)
            for (source in listOf(gallery, frame)) {
                assertEquals(expected, PartyQrDecoder.read(source)?.let(JamInviteLink::parseQr))
            }
        }
    }

    @Test fun acceptsExistingAppAndServerInvites() {
        val target = "https://party.example.org"
        val invite = ParsedJamInvite("A1B2C3", target)
        assertEquals(invite, JamInviteLink.parseQr(JamInviteLink.schemeUrl("a1b2c3", target)))
        assertEquals(invite, JamInviteLink.parseQr(JamInviteLink.url("a1b2c3") + "?server=party.example.org"))
        assertEquals(ParsedJamInvite("ABC123"), JamInviteLink.parseQr("hellomusic://party?code=abc123"))
        assertNull(JamInviteLink.parseInvite(JamInviteLink.url("a1b2c3", target)))
    }

    @Test fun rejectsUnrelatedOrMalformedCodesWithoutOpeningAnything() {
        for (bad in listOf(
            "", "ABC123", "https://example.com", "https://example.com/other/ABC123",
            "https://user@party.example.org/invite/ABC123", "https://party.example.org:99999/invite/ABC123",
            "https://party.example.org/../invite/ABC123", "https://party.example.org/invite/ABC123?x=1",
            "https://hellomusic.dinesh.in/invite/123", "https://hellomusic.dinesh.in/invite/ABC123/extra",
            "hellomusic://party/AB-C123", "hellomusic://party/ABC123?server=bad%20server",
            "hellomusic://party/ABC123?server=a.net&server=b.net", "file:///invite/ABC123",
            "https://party.example.org/invite/ABC123#anything", "intent://party/invite/ABC123",
        )) assertNull(bad, JamInviteLink.parseQr(bad))
        assertNull(PartyQrDecoder.read(RGBLuminanceSource(48, 48, IntArray(48 * 48))))
    }
}
