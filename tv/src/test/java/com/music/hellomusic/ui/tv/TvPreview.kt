package com.music.hellomusic.ui.tv

import android.graphics.Bitmap
import android.os.SystemClock
import android.view.KeyCharacterMap
import android.view.KeyEvent
import androidx.compose.ui.semantics.SemanticsProperties
import com.music.hellomusic.data.model.BrowseType
import com.music.hellomusic.data.model.DetailPage
import com.music.hellomusic.data.model.SearchFilter
import com.music.hellomusic.data.model.SearchResult
import com.music.hellomusic.data.model.UiState
import com.music.hellomusic.ui.MainViewModel
import java.io.ByteArrayOutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.ConcurrentLinkedQueue
import kotlin.concurrent.thread
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.robolectric.annotation.Config

/**
 * The TV app in a browser on this computer, for looking at it without a television
 * or an APK. The screens, focus and player are the app's own; the music is
 * [TestLibrary]'s and nothing makes a sound. Only runs when asked for:
 *
 *     ./gradlew :tv:testDevDebugUnitTest --tests "*TvPreview" -PtvPreview=8090
 */
// Drawn at 720p, which the processor alone can keep moving.
@Config(qualifiers = "+tvdpi")
class TvPreview : TvTestCase() {
    private class Press(val action: Int, val key: Int, val repeat: Int, val text: String?)

    private val presses = ConcurrentLinkedQueue<Press>()
    private val frames = Object()
    private var frame = ByteArray(0)

    @Test
    fun serve() {
        val port = System.getProperty("tv.preview.port")?.toIntOrNull()
        assumeTrue(port != null)
        // This computer only: the preview is nobody else's to reach.
        val server = ServerSocket(port!!, 16, InetAddress.getLoopbackAddress())
        launch()
        thread(isDaemon = true) { while (!server.isClosed) runCatching { server.accept() }.onSuccess { thread(isDaemon = true) { answer(it) } } }
        println("TV preview: http://localhost:$port")

        var screen: HardwareScreen? = null
        val jpeg = ByteArrayOutputStream()
        var last = System.nanoTime()
        while (true) {
            while (true) act(presses.poll() ?: break)
            // Screen time follows real time, except across a pause too long to animate through.
            val now = System.nanoTime()
            settle(((now - last) / 1_000_000).coerceIn(16, 200))
            last = now
            answerForTheMusicService()
            jpeg.reset()
            picture { view -> (screen ?: HardwareScreen(view.width, view.height).also { screen = it }).draw(view) }.run {
                compress(Bitmap.CompressFormat.JPEG, 88, jpeg)
                recycle()
            }
            val bytes = jpeg.toByteArray()
            if (!bytes.contentEquals(frame)) synchronized(frames) { frame = bytes; frames.notifyAll() }
        }
    }

    // ── The remote ─────────────────────────────────────────────────────────

    private fun act(press: Press) {
        val now = SystemClock.uptimeMillis()
        val typing = focusedNodes().any { SemanticsProperties.EditableText in it.config }
        when {
            press.text != null -> if (typing) {
                KeyCharacterMap.load(KeyCharacterMap.VIRTUAL_KEYBOARD).getEvents(press.text.toCharArray())?.forEach(::dispatch)
            }
            // Enter in a text field is the keyboard's Search key.
            press.key == KeyEvent.KEYCODE_DPAD_CENTER && typing -> dispatch(KeyEvent(now, now, press.action, KeyEvent.KEYCODE_ENTER, press.repeat))
            // Backspace is Back on the remote, unless there are words to take back.
            press.key == KeyEvent.KEYCODE_DEL && !typing -> dispatch(KeyEvent(now, now, press.action, KeyEvent.KEYCODE_BACK, press.repeat))
            else -> dispatch(KeyEvent(now, now, press.action, press.key, press.repeat))
        }
    }

    // ── The music service ──────────────────────────────────────────────────

    private val submitted = MainViewModel::class.java.getDeclaredField("searchSubmitted").apply { isAccessible = true }

    private fun answerForTheMusicService() {
        val opened = viewModel.detailStack.value.map(::pageFor)
        val searched = viewModel.query.value.trim().takeIf { submitted.getBoolean(viewModel) && it.isNotEmpty() }
        fill()
        fillCatalog()
        set("_detailStack", opened)
        if (searched != null) {
            val songs = (0..60).map { TestLibrary.song(it) }.distinctBy { it.title + it.artist }
            val found = songs.filter { searched.lowercase() in "${it.title} ${it.artist}".lowercase() }
            val videos = viewModel.filter.value == SearchFilter.VIDEOS
            set("_results", UiState.Success(found.mapIndexed { n, song -> SearchResult.Track(if (videos) song.copy(thumbnailUrl = wide(n), isVideo = true) else song) }))
        }
    }

    /** What was asked for, with invented songs in it. */
    private fun pageFor(page: DetailPage): DetailPage {
        val like = when (page.type) {
            BrowseType.ARTIST -> TestLibrary.artist
            BrowseType.ALBUM -> TestLibrary.album
            else -> TestLibrary.playlist
        }
        if (page.songs == like.songs) return page
        return like.copy(browseId = page.browseId, title = page.title, thumbnailUrl = page.thumbnailUrl ?: like.thumbnailUrl, type = page.type)
    }

    // ── The browser ────────────────────────────────────────────────────────

    private fun answer(socket: Socket) = runCatching {
        socket.use {
            val request = it.getInputStream().bufferedReader().readLine() ?: return@use
            val path = request.split(' ').getOrElse(1) { "/" }
            val out = it.getOutputStream()
            fun head(type: String, extra: String = "") = out.write("HTTP/1.1 200 OK\r\nContent-Type: $type\r\nCache-Control: no-store\r\nConnection: close\r\n$extra\r\n".toByteArray())
            when {
                path == "/" -> {
                    head("text/html; charset=utf-8")
                    out.write(PAGE.toByteArray())
                }
                path == "/screen" -> {
                    head("multipart/x-mixed-replace; boundary=frame")
                    var sent: ByteArray? = null
                    while (true) {
                        val next = synchronized(frames) {
                            if (frame === sent || frame.isEmpty()) frames.wait(1_000)
                            frame
                        }
                        if (next.isEmpty()) continue
                        // An unchanged picture goes out again, which is how a closed tab is noticed.
                        sent = next
                        out.write("--frame\r\nContent-Type: image/jpeg\r\nContent-Length: ${next.size}\r\n\r\n".toByteArray())
                        out.write(next)
                        out.write("\r\n".toByteArray())
                        out.flush()
                    }
                }
                path.startsWith("/key?") && request.startsWith("POST") -> {
                    val (action, name, repeat) = path.substringAfter('?').split('&').map { part -> java.net.URLDecoder.decode(part, "UTF-8") }
                    val code = KEYS[name]
                    val act = if (action == "down") KeyEvent.ACTION_DOWN else KeyEvent.ACTION_UP
                    if (code != null) {
                        presses += Press(act, code, repeat.toInt(), null)
                    } else if (name.length == 1 && action == "down") {
                        presses += Press(act, 0, 0, name)
                    }
                    head("text/plain", "Content-Length: 0\r\n")
                }
                else -> out.write("HTTP/1.1 404 Not Found\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray())
            }
            out.flush()
        }
    }

    private companion object {
        /** The browser's names for the keys a remote has. */
        val KEYS = mapOf(
            "ArrowUp" to KeyEvent.KEYCODE_DPAD_UP,
            "ArrowDown" to KeyEvent.KEYCODE_DPAD_DOWN,
            "ArrowLeft" to KeyEvent.KEYCODE_DPAD_LEFT,
            "ArrowRight" to KeyEvent.KEYCODE_DPAD_RIGHT,
            "Enter" to KeyEvent.KEYCODE_DPAD_CENTER,
            "Escape" to KeyEvent.KEYCODE_BACK,
            "Backspace" to KeyEvent.KEYCODE_DEL,
            "PlayPause" to KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE,
        )

        val PAGE = """
            <!doctype html><meta charset="utf-8"><title>Hello Music TV preview</title>
            <style>
              html,body{margin:0;height:100%;background:#0b0b0c;color:#a5a5aa;font:14px system-ui,sans-serif}
              body{display:flex;flex-direction:column}
              img{flex:1;min-height:0;width:100%;object-fit:contain}
              p{margin:0;padding:10px;text-align:center}
              b{color:#fff;font-weight:600}
              :fullscreen p{display:none}
            </style>
            <img src="/screen" alt="Hello Music TV">
            <p><b>Arrow keys</b> move &nbsp; <b>Enter</b> selects, hold for a menu &nbsp; <b>Esc</b> or <b>Backspace</b> goes back
            &nbsp; <b>F9</b> plays or pauses &nbsp; Made-up music, no sound</p>
            <script>
              const own = ['ArrowUp','ArrowDown','ArrowLeft','ArrowRight','Enter','Escape','Backspace'];
              let line = Promise.resolve();
              function send(action, e) {
                if (e.ctrlKey || e.metaKey || e.altKey) return;
                const name = e.key === 'F9' ? 'PlayPause' : e.key;
                if (!own.includes(name) && name !== 'PlayPause' && name.length !== 1) return;
                e.preventDefault();
                const n = e.repeat ? 1 : 0;
                // One after another, so a press never arrives after its release.
                line = line.then(() => fetch('/key?' + action + '&' + encodeURIComponent(name) + '&' + n, {method: 'POST'})).catch(() => {});
              }
              addEventListener('keydown', e => send('down', e));
              addEventListener('keyup', e => send('up', e));
            </script>
        """.trimIndent()
    }
}
