package com.music.hellomusic

import android.app.Application
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.music.hellomusic.data.model.Song
import com.music.hellomusic.ui.player.ADD_TO_STORY
import com.music.hellomusic.ui.player.INSTAGRAM
import com.music.hellomusic.ui.player.LyricsShareLine
import com.music.hellomusic.ui.player.LyricsShareRequest
import com.music.hellomusic.ui.player.instagramStoryIntent
import com.music.hellomusic.ui.player.lyricsCardPainter
import com.music.hellomusic.ui.player.renderLyricsShareCard
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode
import org.robolectric.annotation.GraphicsMode

/** The lyrics story drawn with Android's own canvas and text, and where it is sent. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@ConscryptMode(ConscryptMode.Mode.OFF)
@Config(sdk = [34], application = Application::class)
class LyricsShareStoryTest {
    private val context: Context = ApplicationProvider.getApplicationContext()

    private fun request(vararg lines: String) = LyricsShareRequest(
        song = Song(videoId = "x", title = "A Song", artist = "An Artist", thumbnailUrl = null),
        artworkUrl = null,
        lines = lines.map { LyricsShareLine(it, null) },
    )

    private val verses = mapOf(
        "English" to arrayOf("I walked the wire above the town", "and every light was calling me down"),
        "Telugu" to arrayOf("నీ కళ్ళలో నా స్వప్నం క్షణక్షణం", "వెన్నెల్లో కురిసింది వర్షం"),
        "Tamil" to arrayOf("நீ கவிதைகளா கனவுகளா கயல்விழியே", "நான் நிகழ்வதுவா கடந்ததுவா"),
        "Hindi" to arrayOf("तेरी आँखों में क्षितिज की रोशनी", "मेरी राहों में तू ही ज़िंदगी"),
        "Malayalam" to arrayOf("എന്റെ സ്വപ്നങ്ങളിൽ നക്ഷത്രം"),
        "Kannada" to arrayOf("ನಿನ್ನ ಕಣ್ಣಲ್ಲಿ ನನ್ನ ಸ್ವಪ್ನ"),
        "Short" to arrayOf("Oh"),
        "Long" to Array(5) { "Every word of this one has to be on the card, line ${it + 1}" },
        "Many short lines" to Array(80) { "la $it" },
    )

    /** Every line, whole, between the story's header and reply bar. */
    @Test fun everyVerseFitsTheSafeArea() = runBlocking {
        for ((name, lines) in verses) {
            val painter = lyricsCardPainter(context, request(*lines), story = true)
            assertEquals(1080, painter.width)
            assertEquals(1920, painter.height)
            val rows = painter.rows
            for ((index, line) in lines.withIndex()) {
                assertEquals(
                    name,
                    line.filterNot(Char::isWhitespace),
                    rows.filter { it.row.line == index }.joinToString("") { it.row.text }.filterNot(Char::isWhitespace),
                )
            }
            for (placed in rows) {
                assertTrue(name, placed.x + placed.row.paint.measureText(placed.row.text) <= 1080 - 108 - 40)
                assertTrue(name, placed.baseline - placed.row.ascent >= 300)
                assertTrue(name, placed.baseline + placed.row.descent <= 1620)
            }
            rows.zipWithNext { above, below ->
                assertTrue("$name rows touch", above.baseline + above.row.descent <= below.baseline - below.row.ascent + 1f)
            }
        }
    }

    @Test fun theExportIsTheSamePictureAtTwiceTheSize() = runBlocking {
        val small = renderLyricsShareCard(context, request("Same words", "same place"), story = true)
        val large = renderLyricsShareCard(context, request("Same words", "same place"), story = true, scale = 2)
        assertEquals(2160, large.width)
        assertEquals(3840, large.height)
        val shrunk = Bitmap.createScaledBitmap(large, 1080, 1920, true)
        // Letters are placed on finer pixels at twice the size, so their edges
        // may differ; anything moved, missing or a size off would be far more.
        var difference = 0L
        for (y in 0 until 1920) for (x in 0 until 1080) {
            difference += kotlin.math.abs((small.getPixel(x, y) and 0xFF) - (shrunk.getPixel(x, y) and 0xFF))
        }
        val mean = difference / (1080.0 * 1920.0)
        assertTrue("differs by $mean of 255 on average", mean < 0.5)
    }

    // ── Instagram ───────────────────────────────────────────────────────────

    private val media = Uri.parse("content://share/lyrics.png")

    private fun install(activity: String, action: String) {
        val packages = shadowOf(context.packageManager)
        val name = ComponentName(INSTAGRAM, activity)
        packages.addActivityIfNotPresent(name)
        packages.addIntentFilterForActivity(
            name,
            IntentFilter(action).apply {
                addCategory(Intent.CATEGORY_DEFAULT)
                addDataType("image/*")
            },
        )
    }

    @Test fun withoutInstagramThereIsNoIntent() = assertNull(instagramStoryIntent(context, media, "image/png", "123"))

    @Test fun withAnAppIdItIsTheDocumentedIntent() {
        install("$INSTAGRAM.AddToStory", ADD_TO_STORY)
        val intent = instagramStoryIntent(context, media, "image/png", "123")!!
        assertEquals(ADD_TO_STORY, intent.action)
        assertEquals(INSTAGRAM, intent.`package`)
        assertEquals(media, intent.data)
        assertEquals("123", intent.getStringExtra("source_application"))
        assertTrue(intent.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
    }

    @Test fun withoutAnAppIdItIsInstagramsOwnStoriesTarget() {
        install("$INSTAGRAM.AddToStory", ADD_TO_STORY)
        install("$INSTAGRAM.FeedShareActivity", Intent.ACTION_SEND)
        install("$INSTAGRAM.StoryShareHandlerActivity", Intent.ACTION_SEND)
        val intent = instagramStoryIntent(context, media, "image/png", "")!!
        assertEquals(Intent.ACTION_SEND, intent.action)
        assertEquals("$INSTAGRAM.StoryShareHandlerActivity", intent.component?.className)
    }

    @Test fun withNoStoriesTargetItIsInstagramsShareScreen() {
        install("$INSTAGRAM.FeedShareActivity", Intent.ACTION_SEND)
        val intent = instagramStoryIntent(context, media, "image/png", "")!!
        assertEquals(INSTAGRAM, intent.`package`)
        assertNull(intent.component)
    }
}
