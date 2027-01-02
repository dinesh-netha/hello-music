package com.music.hellomusic.ui.tv.auth

import android.util.Log
import com.music.hellomusic.auth.AuthStore
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.net.Inet4Address
import java.net.InetAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.SynchronousQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/**
 * The page a phone on the same network opens to sign this TV in.
 *
 * It lives only as long as the sign-in screen, takes one session and then no
 * more, and takes it only from somebody who can see the TV: whatever is sent has
 * to be sealed with the code on the screen ([TvSignInSeal]). The network itself
 * is plain HTTP, so that seal is also what keeps the session unreadable to
 * anyone else on the Wi-Fi.
 */
class TvAuthServer private constructor(
    private val socket: ServerSocket,
    private val host: String,
    private val onCookieReceived: (String) -> Unit,
) : AutoCloseable {

    private val seal = TvSignInSeal()
    private val signedIn = AtomicBoolean(false)

    // Few phones ever connect. More than this at once is somebody holding
    // connections open, and they are turned away rather than given threads.
    private val workers = ThreadPoolExecutor(0, 8, 10, TimeUnit.SECONDS, SynchronousQueue())

    /** What a person types, when they would rather not scan. */
    val address: String = "http://$host:${socket.localPort}"
    val code: String = seal.displayCode

    /** What the QR code holds. A browser never sends the part after the # over the network. */
    val link: String = "$address/#${seal.code}"

    private fun acceptLoop() {
        while (!socket.isClosed) {
            val client = try {
                socket.accept()
            } catch (_: Exception) {
                if (socket.isClosed) break
                // Out of file descriptors, say. Trying again at once would spin.
                Thread.sleep(100)
                continue
            }
            try {
                workers.execute { client.use(::serve) }
            } catch (_: RejectedExecutionException) {
                runCatching { client.close() }
            }
        }
    }

    private fun serve(client: Socket) {
        try {
            client.soTimeout = READ_TIMEOUT_MS
            val request = readHttpRequest(client.getInputStream()) ?: return
            val response = when {
                request.method == "GET" && request.path == "/" -> HttpResponse(200, "text/html", signInPage(seal.salt))
                request.method == "POST" && request.path == "/submit" -> submit(request)
                else -> HttpResponse(404, "text/plain", "Not found")
            }
            client.getOutputStream().apply {
                write(response.encode())
                flush()
            }
        } catch (e: Exception) {
            Log.w(TAG, "A sign-in request failed: ${e.javaClass.simpleName}")
        }
    }

    private fun submit(request: HttpRequest): HttpResponse {
        fun refuse(status: Int, why: String) = HttpResponse(status, "text/plain", why)
        if (signedIn.get()) return refuse(410, "This code was already used. Start again on the TV.")
        val cookie = seal.open(
            nonceHex = request.form("n").orEmpty(),
            sealedHex = request.form("c").orEmpty(),
            tagHex = request.form("t").orEmpty(),
        ) ?: return refuse(403, "That code doesn’t match the one on the TV.")
        val header = cookie.trim().removePrefix("Cookie:").removePrefix("cookie:").trim()
        if (header.any { it < ' ' || it > '~' } || !AuthStore.hasApiSid(header)) {
            return refuse(422, "That isn’t a signed-in YouTube Music cookie. Copy the whole cookie line and try again.")
        }
        if (!signedIn.compareAndSet(false, true)) return refuse(410, "This code was already used. Start again on the TV.")
        onCookieReceived(header)
        return HttpResponse(200, "text/plain", "OK")
    }

    override fun close() {
        runCatching { socket.close() }
        workers.shutdown()
    }

    companion object {
        private const val TAG = "TvAuthServer"
        private const val DEFAULT_PORT = 8765
        private const val READ_TIMEOUT_MS = 5_000

        /** Starts serving, or returns null when the TV is on no local network. Does network work. */
        fun open(
            address: InetAddress? = localAddress(),
            onCookieReceived: (String) -> Unit,
        ): TvAuthServer? {
            val ip = address ?: return null
            val socket = try {
                ServerSocket(DEFAULT_PORT, 8, ip)
            } catch (_: Exception) {
                runCatching { ServerSocket(0, 8, ip) }.getOrElse {
                    Log.w(TAG, "Could not open a port for phone sign-in", it)
                    return null
                }
            }
            return TvAuthServer(socket, ip.hostAddress.orEmpty(), onCookieReceived).also { server ->
                Thread(server::acceptLoop, "tv-sign-in").apply { isDaemon = true }.start()
            }
        }

        /** This TV's address on the home network; never a public one, which strangers could reach. */
        private fun localAddress(): InetAddress? = runCatching {
            NetworkInterface.getNetworkInterfaces().asSequence()
                .filter { it.isUp && !it.isLoopback && !it.isPointToPoint }
                .flatMap { it.inetAddresses.asSequence() }
                .firstOrNull { it is Inet4Address && it.isSiteLocalAddress }
        }.getOrNull()
    }
}

internal class HttpRequest(val method: String, val path: String, val body: String) {
    fun form(name: String): String? = body.split('&')
        .firstOrNull { it.substringBefore('=') == name }
        ?.substringAfter('=', "")
        ?.let { runCatching { URLDecoder.decode(it, "UTF-8") }.getOrNull() }
}

internal class HttpResponse(private val status: Int, private val type: String, private val body: String) {
    fun encode(): ByteArray {
        val bytes = body.toByteArray()
        val head = buildString {
            append("HTTP/1.1 $status ${if (status == 200) "OK" else "Refused"}\r\n")
            append("Content-Type: $type; charset=utf-8\r\n")
            append("Content-Length: ${bytes.size}\r\n")
            append("Cache-Control: no-store\r\n")
            append("Referrer-Policy: no-referrer\r\n")
            append("X-Content-Type-Options: nosniff\r\n")
            append(
                "Content-Security-Policy: default-src 'none'; style-src 'unsafe-inline'; script-src 'unsafe-inline'; " +
                    "connect-src 'self'; form-action 'none'; base-uri 'none'; frame-ancestors 'none'\r\n",
            )
            append("Connection: close\r\n\r\n")
        }
        return head.toByteArray() + bytes
    }
}

private const val MAX_HEAD_BYTES = 16 * 1024
private const val MAX_BODY_BYTES = 128 * 1024
private const val REQUEST_DEADLINE_NANOS = 15_000_000_000L

/** Reads one request, or null when it is malformed, too large or too slow. */
internal fun readHttpRequest(input: InputStream, now: () -> Long = System::nanoTime): HttpRequest? {
    val deadline = now() + REQUEST_DEADLINE_NANOS
    val source = input.buffered()
    val head = ByteArrayOutputStream()
    var newlines = 0
    while (newlines < 2) {
        val byte = source.read()
        if (byte < 0 || head.size() >= MAX_HEAD_BYTES || now() > deadline) return null
        head.write(byte)
        if (byte == '\n'.code) newlines++ else if (byte != '\r'.code) newlines = 0
    }
    val lines = head.toString("UTF-8").lines()
    val (method, target) = lines.first().split(' ').takeIf { it.size >= 2 } ?: return null
    val length = lines.drop(1)
        .firstOrNull { it.substringBefore(':').trim().equals("Content-Length", ignoreCase = true) }
        ?.let { it.substringAfter(':').trim().toIntOrNull() ?: return null } ?: 0
    if (length !in 0..MAX_BODY_BYTES) return null
    val body = ByteArray(length)
    var read = 0
    while (read < length) {
        val count = source.read(body, read, length - read)
        if (count < 0 || now() > deadline) return null
        read += count
    }
    return HttpRequest(method, target.substringBefore('?'), String(body, Charsets.UTF_8))
}
