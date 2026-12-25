package com.music.hellomusic.ui.tv.auth

import com.google.zxing.BinaryBitmap
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import java.net.InetAddress
import java.net.Socket
import java.util.concurrent.CopyOnWriteArrayList
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TvAuthServerTest {
    // What the page's own script makes of this code, salt, nonce and text.
    private val seal = TvSignInSeal(code = "ABCDEFGH2345", saltBytes = ByteArray(16) { it.toByte() })
    private val nonce = "00070e151c232a31383f464d545b6269"
    private val sealed = "01c0720dc0fe819a6c1e7da33a8cc257ad454e8a909899cffa2f64835abe5bfa8d353ff0f9bf5b3f35aff047d0d2a69da9a7168303558f593c588e560849b01bd2df432e43738521dbeec1cd2e83a4cc5b07690925fe814d8259e399"
    private val tag = "487be7a5da5742423602a77f3977ce1788a880730f13dab6a2053abdd5b222a7"
    private val text = "SAPISID=abc/def; name=" + "x".repeat(70)

    private val received = CopyOnWriteArrayList<String>()
    private val server = TvAuthServer.open(InetAddress.getLoopbackAddress()) { received += it }!!

    @After
    fun close() = server.close()

    @Test
    fun opensWhatThePhonesPageSealed() = assertEquals(text, seal.open(nonce, sealed, tag))

    @Test
    fun refusesAnythingChangedOrSealedWithAnotherCode() {
        assertNull(seal.open(nonce, sealed.replaceFirst("01", "02"), tag))
        assertNull(seal.open(nonce, sealed, "00" + tag.drop(2)))
        assertNull(seal.open(nonce, sealed, ""))
        assertNull(seal.open("", "", ""))
        assertNull(seal.open("zz".repeat(16), sealed, tag))
        assertNull(TvSignInSeal(code = "ABCDEFGH2346", saltBytes = ByteArray(16) { it.toByte() }).open(nonce, sealed, tag))
    }

    @Test
    fun everyCodeIsItsOwn() {
        val codes = List(50) { TvSignInSeal().code }
        assertEquals(50, codes.toSet().size)
        assertTrue(codes.all { it.length == 12 })
    }

    @Test
    fun aSessionSentWithoutTheCodeIsRefused() {
        assertStatus(403, post("/submit", "cookie=SAPISID%3Dstolen"))
        assertStatus(403, post("/submit", "n=$nonce&c=$sealed&t=$tag"))
        assertTrue(received.isEmpty())
    }

    @Test
    fun thePageHasThisServersSaltAndLetsNoOtherSiteRead() {
        val page = send("GET / HTTP/1.1\r\nHost: tv\r\n\r\n")
        assertStatus(200, page)
        assertTrue(Regex("SALT = \"[0-9a-f]{32}\"").containsMatchIn(page))
        assertTrue("Access-Control-Allow-Origin" !in page)
        assertTrue(server.link.endsWith("#" + server.code.replace("-", "")))
        assertTrue(server.link.substringAfter('#') !in page)
    }

    @Test
    fun oversizedAndMalformedRequestsAreDropped() {
        assertEquals("", send("POST /submit HTTP/1.1\r\nContent-Length: 2000000000\r\n\r\n"))
        assertEquals("", send("POST /submit HTTP/1.1\r\nContent-Length: -5\r\n\r\n"))
        assertEquals("", send("GET /" + "a".repeat(20_000)))
        assertStatus(404, send("GET /remote HTTP/1.1\r\n\r\n"))
        assertStatus(200, send("GET / HTTP/1.1\r\n\r\n"))
    }

    @Test
    fun aRequestThatTricklesInIsGivenUpOn() {
        var clock = 0L
        val slow = object : java.io.InputStream() {
            override fun read(): Int = 'a'.code.also { clock += 1_000_000_000 }
            override fun read(b: ByteArray, off: Int, len: Int): Int { b[off] = read().toByte(); return 1 }
        }
        assertNull(readHttpRequest(slow) { clock })
        assertTrue(clock <= 20_000_000_000)
    }

    /** Long invitations too: their codes used to come out unreadable. */
    @Test
    fun everyLengthOfLinkMakesAReadableCode() {
        listOf(20, 42, 43, 80, 120, 300).forEach { length ->
            val link = "https://example.com/".padEnd(length, 'a')
            assertEquals(link, read(qrMatrix(link)))
        }
    }

    private fun read(matrix: Array<BooleanArray>): String {
        val scale = 4
        val side = (matrix.size + 8) * scale
        val pixels = IntArray(side * side) { i ->
            val row = i / side / scale - 4
            val column = i % side / scale - 4
            if (matrix.getOrNull(row)?.getOrNull(column) == true) 0xFF000000.toInt() else -1
        }
        return QRCodeReader().decode(BinaryBitmap(HybridBinarizer(RGBLuminanceSource(side, side, pixels)))).text
    }

    private fun assertStatus(status: Int, response: String) =
        assertTrue(response.take(200), response.startsWith("HTTP/1.1 $status "))

    private fun post(path: String, body: String) =
        send("POST $path HTTP/1.1\r\nContent-Length: ${body.length}\r\n\r\n$body")

    private fun send(request: String): String {
        val (host, port) = server.address.removePrefix("http://").split(':')
        return Socket(host, port.toInt()).use { socket ->
            socket.soTimeout = 10_000
            socket.getOutputStream().apply { write(request.toByteArray()); flush() }
            // A dropped connection may reset rather than end.
            runCatching { socket.getInputStream().readBytes().decodeToString() }.getOrDefault("")
        }
    }
}
