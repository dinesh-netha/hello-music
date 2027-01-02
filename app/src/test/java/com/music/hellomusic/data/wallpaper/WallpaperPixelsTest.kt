package com.music.hellomusic.data.wallpaper

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import java.io.File
import kotlin.math.abs
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode
import org.robolectric.annotation.GraphicsMode

/** The photo from being picked to being a wallpaper, on Android's real canvas. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@ConscryptMode(ConscryptMode.Mode.OFF)
@Config(sdk = [34], application = Application::class, qualifiers = "w411dp-h914dp-port-xhdpi")
class WallpaperPixelsTest {
    private val app: Application = ApplicationProvider.getApplicationContext()

    @Before fun setUp() {
        LockWallpaper.init(app)
        LockWallpaper.reset()
    }

    /** Red on the left half and blue on the right, with a white disc in the middle. */
    private fun picture(w: Int, h: Int): Bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also {
        val canvas = Canvas(it)
        canvas.drawColor(Color.RED)
        canvas.drawRect(w / 2f, 0f, w.toFloat(), h.toFloat(), Paint().apply { color = Color.BLUE })
        canvas.drawCircle(w / 2f, h / 2f, 100f, Paint().apply { color = Color.WHITE })
    }

    private fun near(expected: Int, got: Int, by: Int = 12) = assertTrue(
        "${Integer.toHexString(got)} is not ${Integer.toHexString(expected)}",
        abs(Color.red(expected) - Color.red(got)) <= by && abs(Color.green(expected) - Color.green(got)) <= by &&
            abs(Color.blue(expected) - Color.blue(got)) <= by,
    )

    private fun render(adjustments: WallpaperAdjustments = WallpaperAdjustments(), framing: WallpaperFraming = WallpaperFraming()) =
        WallpaperPixels.render(WallpaperPhoto(picture(800, 600), 800, 600), framing, adjustments, 300, 600, 1f)

    @Test fun `the middle of the photo fills the screen in its own proportions`() {
        val out = render()
        near(Color.RED, out.getPixel(5, 5))
        near(Color.BLUE, out.getPixel(295, 595))
        // The disc is as wide as it is tall: 100 from the middle, both ways.
        near(Color.WHITE, out.getPixel(150 - 95, 300)); near(Color.RED, out.getPixel(150 - 106, 300))
        near(Color.WHITE, out.getPixel(150, 300 - 95)); near(Color.RED, out.getPixel(145, 300 - 106))
    }

    @Test fun `the framing decides what is seen`() {
        near(Color.RED, render(framing = WallpaperFraming(x = 0f)).getPixel(240, 30))
        near(Color.BLUE, render(framing = WallpaperFraming(x = 1f)).getPixel(60, 30))
        // At twice the size the disc is twice as large.
        near(Color.WHITE, render(framing = WallpaperFraming(zoom = 2f)).getPixel(150, 300 - 190))
    }

    @Test fun `each adjustment does its own thing`() {
        val dimmed = render(WallpaperAdjustments(dim = 0.5f)).getPixel(150, 300)
        near(Color.rgb(127, 127, 127), dimmed)
        val grey = render(WallpaperAdjustments(saturation = 0f)).getPixel(5, 5)
        assertTrue(abs(Color.red(grey) - Color.blue(grey)) < 4)
        assertTrue(Color.red(render(WallpaperAdjustments(brightness = -0.6f)).getPixel(5, 5)) < 190)
        val blurred = render(WallpaperAdjustments(blur = 20f))
        val edge = blurred.getPixel(150, 20)
        assertTrue("red and blue meet: ${Integer.toHexString(edge)}", Color.red(edge) in 90..165 && Color.blue(edge) in 90..165)
        // No dark border creeps in from outside the picture.
        near(Color.RED, blurred.getPixel(0, 0))
        assertEquals(300 to 600, blurred.width to blurred.height)
    }

    @Test fun `a photo is decoded no smaller than it is shown and never past the limit`() {
        assertEquals(1, WallpaperPixels.sample(4000, 3000, 0.9f))
        assertEquals(2, WallpaperPixels.sample(8000, 6000, 0.4f, Long.MAX_VALUE))
        assertEquals(1, WallpaperPixels.sample(1000, 1000, 3f))
        val sample = WallpaperPixels.sample(20_000, 10_000, 1f, 12_000_000L)
        assertTrue(20_000L * 10_000 / (sample * sample) <= 12_000_000L)
    }

    private fun file(format: Bitmap.CompressFormat, name: String) = File(app.cacheDir, name).also { file ->
        file.outputStream().use { picture(900, 700).compress(format, 95, it) }
    }

    private fun waitFor(what: () -> Boolean) {
        val end = System.currentTimeMillis() + 20_000
        while (!what()) {
            assertTrue("took too long", System.currentTimeMillis() < end)
            Thread.sleep(20)
        }
    }

    @Test fun `a picked photo is kept as it was, and is back after a restart`() = runBlocking {
        @Suppress("DEPRECATION")
        val formats = listOf(Bitmap.CompressFormat.JPEG, Bitmap.CompressFormat.PNG, Bitmap.CompressFormat.WEBP)
        for (format in formats) {
            val file = file(format, "picked")
            val name = LockWallpaperImages.import(app, Uri.fromFile(file))
            assertNotNull("$format", name)
            assertArrayEquals(file.readBytes(), LockWallpaper.photoFile(name!!).readBytes())
            LockWallpaper.save(LockWallpaperConfig(enabled = true, photo = name, adjustments = WallpaperAdjustments(dim = 0.3f)))
        }
        val applied = LockWallpaper.config.value
        LockWallpaperImages.tidy(setOf(applied.photo!!))
        assertEquals(listOf(applied.photo), LockWallpaper.folder().list()!!.filter { it.startsWith("photo-") })

        LockWallpaper.init(app)
        assertEquals(applied, LockWallpaper.config.value)
        assertTrue(LockWallpaper.active)

        LockWallpaperImages.warm(app, 320, 640)
        waitFor { LockWallpaperImages.current.value != null }
        val image = LockWallpaperImages.current.value!!
        assertEquals(320 to 640, image.sharp.width to image.sharp.height)
        assertTrue(image.soft.width < 320)
        // The finished picture is on disk, one of it.
        assertEquals(1, LockWallpaper.folder().list()!!.count { it.startsWith("screen-") })

        LockWallpaper.reset()
        assertFalse(LockWallpaper.active)
        assertEquals(0, LockWallpaper.folder().list()!!.size)
        LockWallpaperImages.warm(app, 320, 640)
        waitFor { LockWallpaperImages.current.value == null }
    }

    @Test fun `what is no photo is refused, and a lost one turns the wallpaper off`() = runBlocking {
        val text = File(app.cacheDir, "notes.jpg").apply { writeText("not a photo") }
        assertNull(LockWallpaperImages.import(app, Uri.fromFile(text)))
        assertNull(LockWallpaperImages.import(app, Uri.fromFile(File(app.cacheDir, "gone.jpg"))))
        assertEquals(0, LockWallpaper.folder().list()!!.size)
        LockWallpaper.save(LockWallpaperConfig(enabled = true, photo = "photo-gone"))
        LockWallpaper.init(app)
        assertFalse(LockWallpaper.active)
    }
}
