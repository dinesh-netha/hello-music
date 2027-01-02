package com.music.hellomusic

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.os.Handler
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.toArgb
import androidx.compose.runtime.BroadcastFrameClock
import androidx.compose.runtime.Recomposer
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import androidx.test.core.app.ApplicationProvider
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.Uri
import coil3.annotation.DelicateCoilApi
import coil3.asImage
import coil3.decode.DataSource
import coil3.fetch.Fetcher
import coil3.fetch.ImageFetchResult
import com.music.hellomusic.data.canvas.ArtistPosters
import com.music.hellomusic.data.model.BrowseType
import com.music.hellomusic.data.model.DetailPage
import com.music.hellomusic.data.model.UiState
import com.music.hellomusic.data.settings.AppSettings
import com.music.hellomusic.ui.player.AndroidPlayerHost
import com.music.hellomusic.ui.player.PlayerPlatform
import com.music.hellomusic.ui.screens.DetailScreen
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.android.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.shadows.ShadowChoreographer
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode
import org.robolectric.annotation.GraphicsMode
import java.time.Duration
import java.util.concurrent.TimeUnit
import kotlin.math.abs

/** An artist page scrolled for real: what its photograph does on other screens, with other pictures and with none. */
@OptIn(DelicateCoilApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@ConscryptMode(ConscryptMode.Mode.OFF)
@Config(sdk = [34], application = Application::class)
class ArtistPageScrollTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private lateinit var list: LazyListState
    private var controller: ActivityController<ComponentActivity>? = null
    private lateinit var frameClock: BroadcastFrameClock
    private var stop: () -> Unit = {}
    private var nanos = 0L

    @After fun tearDown() = close()

    private val phone = "w411dp-h914dp-port-420dpi"

    @Test fun thePhotographIsThereAtRestAndGoneBeforeTheHeaderIsOnEveryScreen() {
        val screens = listOf(
            "w320dp-h533dp-port-hdpi", phone, "w800dp-h1280dp-port-xhdpi", "w891dp-h411dp-land-420dpi",
        )
        for (screen in screens) {
            open(screen, picture(900, 900))
            val rest = shoot()
            val page = pageColor(rest)
            assertTrue("$screen: no photo at rest", distance(rest.getPixel(EDGE, EDGE), page) > 60)
            for (offset in listOf(headerHeight() / 4 + 1, headerHeight() / 2 + 1)) {
                scrollTo(offset)
                assertNoHairline("$screen at $offset", shoot())
            }
            scrollTo(headerHeight() - 1)
            assertFlat(screen, shoot(), page)
            close()
        }
    }

    @Test fun anyShapeOfPhotographFillsTheHeaderFromItsMiddle() {
        for ((width, height) in listOf(900 to 900, 1400 to 583, 500 to 1200, 48 to 48)) {
            open(phone, picture(width, height))
            val rest = shoot()
            val y = rest.height / 10
            // Red to the left and blue to the right of the middle, right out to both sides.
            for (x in listOf(EDGE, rest.width / 3)) assertTrue("$width x $height at $x", isRed(rest.getPixel(x, y)))
            for (x in listOf(rest.width * 2 / 3, rest.width - 1 - EDGE)) {
                assertTrue("$width x $height at $x", isBlue(rest.getPixel(x, y)))
            }
            val page = pageColor(rest)
            scrollTo(headerHeight() - 1)
            assertFlat("$width x $height", shoot(), page)
            close()
        }
    }

    @Test fun theDissolveHasNoStepsAndRunsBackExactly() {
        open(phone, flat(Color.rgb(200, 30, 40)))
        val rest = shoot()
        val page = pageColor(rest)
        val photo = rest.getPixel(EDGE, EDGE)
        var before = distance(photo, page)
        val start = before
        val end = headerHeight() - 1
        val offsets = ((0..end step 48).toList() + end).distinct()
        for (offset in offsets) {
            scrollTo(offset)
            val left = distance(shoot(height = 8).getPixel(EDGE, EDGE), page)
            assertTrue("photo comes back at $offset", left <= before + 2)
            assertTrue("photo jumps at $offset: $before to $left", before - left <= start / 4)
            before = left
        }
        assertTrue("photo still there at the end", before <= 2)

        val middle = end * 6 / 10
        scrollTo(middle)
        val down = shoot()
        scrollTo(end)
        scrollTo(middle)
        assertSamePhoto("halfway", down, shoot(), headerHeight() - middle)
        scrollTo(0)
        assertSamePhoto("the top", rest, shoot(), headerHeight())
        close()
    }

    @Test fun reducedBlurLeavesTheFadeAndNoBlur() {
        val widths = listOf(false, true).map { reduced ->
            AppSettings.reduceDynamicBlur.value = reduced
            try {
                open(phone, picture(900, 900))
                val rest = shoot()
                scrollTo(headerHeight() * 65 / 100)
                val shot = shoot()
                val page = pageColor(rest)
                assertTrue(
                    "reduced $reduced: not fading",
                    distance(shot.getPixel(EDGE, EDGE), page) in 10 until distance(rest.getPixel(EDGE, EDGE), page) * 9 / 10,
                )
                edgeWidth(shot)
            } finally {
                AppSettings.reduceDynamicBlur.value = false
                close()
            }
        }
        assertTrue("the photo is not blurred: ${widths[0]}", widths[0] > 16)
        assertTrue("the photo is blurred with blur reduced: ${widths[1]}", widths[1] <= 4)
    }

    @Test fun anArtistWithNoPhotographNeverFlashes() {
        open(phone, null)
        val rest = shoot()
        val page = pageColor(rest)
        val top = rest.getPixel(EDGE, EDGE)
        for (offset in 0 until headerHeight() step 120) {
            scrollTo(offset)
            val shot = shoot()
            for (y in 0 until shot.height step 7) {
                val pixel = shot.getPixel(EDGE, y)
                for (channel in listOf(Color::red, Color::green, Color::blue)) {
                    val range = minOf(channel(top), channel(page)) - 1..maxOf(channel(top), channel(page)) + 1
                    assertTrue("a flash at $offset, $y", channel(pixel) in range)
                }
            }
        }
        scrollTo(headerHeight() - 1)
        assertFlat("no photo", shoot(), page)
        close()
    }

    private fun open(qualifiers: String, picture: Bitmap?) {
        ShadowChoreographer.setPaused(true)
        ShadowChoreographer.setFrameDelay(Duration.ofMillis(FRAME_MS))
        // Compose keeps hold of the first test's Choreographer, which Robolectric
        // replaces for the next, and nothing would recompose from then on.
        val clock = BroadcastFrameClock().also { frameClock = it }
        val scope = CoroutineScope(Handler(Looper.getMainLooper()).asCoroutineDispatcher() + clock + SupervisorJob())
        val recomposer = Recomposer(scope.coroutineContext)
        scope.launch { recomposer.runRecomposeAndApplyChanges() }
        stop = { recomposer.cancel(); scope.cancel() }
        RuntimeEnvironment.setQualifiers(qualifiers)
        PlayerPlatform.install(AndroidPlayerHost(context))
        SingletonImageLoader.setUnsafe(
            ImageLoader.Builder(context).components {
                add(
                    Fetcher.Factory<Uri> { _, _, _ ->
                        Fetcher { ImageFetchResult(checkNotNull(picture).asImage(), false, DataSource.MEMORY) }
                    },
                )
            }.build(),
        )
        list = LazyListState()
        // Still loading its songs, so that it asks nobody for a better photograph.
        val page = DetailPage(
            browseId = "UC-${qualifiers.hashCode()}-${picture?.width}x${picture?.height}",
            title = "Somebody",
            subtitle = "",
            thumbnailUrl = picture?.let { "https://pictures.test/$qualifiers/${it.width}x${it.height}.png" },
            songs = UiState.Loading,
            type = BrowseType.ARTIST,
        )
        // Already known to have no better one: the page waits for that answer.
        ArtistPosters.keep(page.browseId, "")
        controller = Robolectric.buildActivity(ComponentActivity::class.java).setup().also {
            it.get().setContent(parent = recomposer) {
                MaterialTheme(lightColorScheme()) {
                    DetailScreen(
                        page = page,
                        currentSong = null,
                        isPlaying = false,
                        onSongClick = { _, _ -> },
                        onSongLongPress = {},
                        onSongSwipe = { _, _ -> },
                        onShuffle = {},
                        onPlay = {},
                        onSectionItemClick = {},
                        onArtistClick = { _, _ -> },
                        onAddSuggested = {},
                        contentPadding = PaddingValues(bottom = 2000.dp),
                        listState = list,
                    )
                }
            }
        }
        // The picture, its colours and its blurred copies all arrive from other
        // threads: on until nothing down the margin has changed for a while.
        settle(20, pause = 15)
        val untinted = lightColorScheme().background.toArgb()
        var margin = margin(shoot())
        var still = 0
        for (round in 0 until 200) {
            settle(4, pause = 15)
            val now = margin(shoot())
            still = if (now == margin && (picture == null || now.last() != untinted)) still + 1 else 0
            margin = now
            if (still == 8) break
        }
    }

    private fun close() {
        controller?.pause()?.stop()?.destroy()
        controller = null
        stop()
        stop = {}
    }

    private fun settle(frames: Int, pause: Long = 0) = repeat(frames) {
        Snapshot.sendApplyNotifications()
        nanos += FRAME_MS * 1_000_000
        frameClock.sendFrame(nanos)
        shadowOf(Looper.getMainLooper()).idleFor(FRAME_MS, TimeUnit.MILLISECONDS)
        if (pause > 0) Thread.sleep(pause)
    }

    private fun headerHeight(): Int = headerSize.takeIf { it > 0 && list.firstVisibleItemIndex > 0 }
        ?: list.layoutInfo.visibleItemsInfo.first { it.index == 0 }.size.also { headerSize = it }
    private var headerSize = 0

    private fun scrollTo(offset: Int) {
        controller!!.get().lifecycleScope.launch { list.scrollToItem(0, offset) }
        settle(3)
        assertEquals("the page did not scroll", offset, list.firstVisibleItemScrollOffset)
    }

    private fun shoot(height: Int = Int.MAX_VALUE): Bitmap {
        val view = controller!!.get().window.decorView
        return Bitmap.createBitmap(view.width, minOf(height, view.height), Bitmap.Config.ARGB_8888).also { view.draw(Canvas(it)) }
    }

    /** How many pixels red takes to become blue across the middle of the photograph's top, above the name. */
    private fun edgeWidth(shot: Bitmap): Int {
        fun tilt(x: Int) = shot.getPixel(x, 30).let { Color.red(it) - Color.blue(it) }
        val from = tilt(EDGE)
        val to = tilt(shot.width - 1 - EDGE)
        return (0 until shot.width).count { (tilt(it) - to) * 100 / (from - to) in 11..89 }
    }

    private fun margin(shot: Bitmap) = (0 until shot.height step 5).map { shot.getPixel(EDGE, it) }

    /** The margin down the left side has only the photograph and the page in it. */
    private fun pageColor(shot: Bitmap) = shot.getPixel(EDGE, shot.height - 1 - EDGE)

    private fun assertFlat(name: String, shot: Bitmap, page: Int) {
        for (y in 0 until shot.height) {
            assertTrue("$name: something is left at $y: ${Integer.toHexString(shot.getPixel(EDGE, y))} on ${Integer.toHexString(page)}", distance(shot.getPixel(EDGE, y), page) <= 2)
        }
    }

    /** Down to [height], below which rows still loading shimmer. */
    private fun assertSamePhoto(name: String, there: Bitmap, back: Bitmap, height: Int) {
        for (y in 0 until height step 3) for (x in 0 until there.width step 7) {
            assertEquals("$name is not the same on the way back at $x, $y", there.getPixel(x, y), back.getPixel(x, y))
        }
    }

    /** No row down the margin stands out from both of its neighbours. */
    private fun assertNoHairline(name: String, shot: Bitmap) {
        for (y in 1 until shot.height - 1) {
            val row = shot.getPixel(EDGE, y)
            val out = minOf(distance(row, shot.getPixel(EDGE, y - 1)), distance(row, shot.getPixel(EDGE, y + 1)))
            assertTrue("$name: a line at $y", out <= 6)
        }
    }

    private fun distance(a: Int, b: Int) =
        abs(Color.red(a) - Color.red(b)) + abs(Color.green(a) - Color.green(b)) + abs(Color.blue(a) - Color.blue(b))

    private fun isRed(pixel: Int) = Color.red(pixel) > Color.blue(pixel) + 60
    private fun isBlue(pixel: Int) = Color.blue(pixel) > Color.red(pixel) + 60

    private fun picture(width: Int, height: Int): Bitmap =
        Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also {
            val canvas = Canvas(it)
            canvas.drawColor(Color.rgb(200, 30, 40))
            canvas.drawRect(width / 2f, 0f, width.toFloat(), height.toFloat(), Paint().apply { color = Color.rgb(30, 40, 200) })
        }

    private fun flat(color: Int): Bitmap =
        Bitmap.createBitmap(600, 600, Bitmap.Config.ARGB_8888).also { it.eraseColor(color) }

    private companion object {
        const val EDGE = 2
        const val FRAME_MS = 32L
    }
}
