package com.music.hellomusic.ui.tv

import android.view.KeyEvent.KEYCODE_BACK
import android.view.KeyEvent.KEYCODE_DPAD_CENTER
import android.view.KeyEvent.KEYCODE_DPAD_DOWN
import android.view.KeyEvent.KEYCODE_DPAD_RIGHT
import android.view.KeyEvent.KEYCODE_DPAD_UP
import com.music.hellomusic.data.model.SearchFilter
import com.music.hellomusic.data.model.UiState
import com.music.hellomusic.data.settings.TvSettings
import com.music.hellomusic.playback.playSongs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.annotation.Config

/** Draws every finished screen, for looking at next to the design. */
open class TvScreensTest : TvTestCase() {
    private fun openTab(tab: TvDestination) {
        repeat(TvDestination.tabs.indexOf(tab)) { press(KEYCODE_DPAD_RIGHT, settle = 60) }
        settle(700)
        fill()
        settle(500)
    }

    private fun play(count: Int = 12, at: Int = 3, source: String = "Night Drive", radio: String? = null) {
        val songs = (0 until count).map { TestLibrary.song(it).copy(playbackSource = source, radioName = radio) }
        rule.runOnUiThread { CoroutineScope(Dispatchers.Main).launch { controller!!.playSongs(songs, at) } }
        waitUntil { player.starts > 0 }
        settle(400)
    }

    private fun openPlayer() {
        repeat(TvDestination.tabs.indexOf(TvDestination.NOW_PLAYING)) { press(KEYCODE_DPAD_RIGHT, settle = 60) }
        press(KEYCODE_DPAD_CENTER, settle = 2_000)
    }

    @Test
    fun listenNow() {
        launch()
        shoot("01-listen-now")
        press(KEYCODE_DPAD_DOWN, KEYCODE_DPAD_RIGHT)
        settle(500)
        shoot("02-top-picks-focus")
        press(KEYCODE_DPAD_DOWN, KEYCODE_DPAD_RIGHT)
        settle(500)
        shoot("03-recently-played")
        press(KEYCODE_DPAD_DOWN)
        settle(500)
        shoot("04-made-for-you")
        press(KEYCODE_DPAD_DOWN, KEYCODE_DPAD_DOWN, KEYCODE_DPAD_DOWN, KEYCODE_DPAD_DOWN)
        settle(500)
        shoot("05-further-down")
    }

    @Test
    fun browseVideosRadio() {
        launch()
        openTab(TvDestination.BROWSE)
        shoot("06-browse")
        press(KEYCODE_DPAD_RIGHT)
        settle(400)
        press(KEYCODE_DPAD_DOWN)
        settle(400)
        shoot("07-videos")
        press(KEYCODE_BACK, KEYCODE_DPAD_RIGHT)
        settle(500)
        shoot("08-radio")
    }

    @Test
    fun libraryAndSearch() {
        launch()
        openTab(TvDestination.LIBRARY)
        shoot("09-library")
        press(KEYCODE_DPAD_DOWN, KEYCODE_DPAD_DOWN, KEYCODE_DPAD_DOWN, KEYCODE_DPAD_DOWN)
        settle(400)
        shoot("10-library-playlists")
        press(KEYCODE_BACK, KEYCODE_DPAD_RIGHT, KEYCODE_DPAD_RIGHT)
        settle(500)
        shoot("11-search")
        set("_query", "tide")
        set("_results", UiState.Success(TestLibrary.results))
        settle(500)
        shoot("12-search-results")
        set("_filter", SearchFilter.VIDEOS)
        set("_results", UiState.Success((0..8).map { n -> com.music.hellomusic.data.model.SearchResult.Track(TestLibrary.song(n).copy(videoId = "v$n", thumbnailUrl = wide(n), isVideo = true)) }))
        settle(500)
        shoot("13-search-videos")
    }

    @Test
    fun album() {
        launch()
        play()
        press(KEYCODE_DPAD_DOWN, KEYCODE_DPAD_RIGHT, KEYCODE_DPAD_CENTER)
        settle(900)
        shoot("14-album")
        repeat(3) { press(android.view.KeyEvent.KEYCODE_DPAD_LEFT) }
        repeat(9) { press(KEYCODE_DPAD_DOWN, settle = 200) }
        settle(500)
        shoot("15-album-scrolled")
        press(KEYCODE_DPAD_RIGHT)
        settle(500)
        shoot("16-album-actions")
    }

    @Test
    fun playlistAndArtist() {
        launch()
        play()
        openTab(TvDestination.LIBRARY)
        press(KEYCODE_DPAD_DOWN, KEYCODE_DPAD_DOWN, KEYCODE_DPAD_DOWN, KEYCODE_DPAD_DOWN, KEYCODE_DPAD_RIGHT, KEYCODE_DPAD_CENTER)
        settle(900)
        println("NOTE playlist focus " + focused())
        press(KEYCODE_DPAD_DOWN, KEYCODE_DPAD_DOWN)
        settle(400)
        shoot("17-playlist")
    }

    @Test
    fun artist() {
        launch()
        play()
        press(KEYCODE_DPAD_DOWN, KEYCODE_DPAD_RIGHT, KEYCODE_DPAD_CENTER)
        settle(900)
        press(KEYCODE_DPAD_RIGHT)
        repeat(4) { if (focused()?.contains("Artist") != true) press(KEYCODE_DPAD_RIGHT) }
        println("NOTE album action " + focused())
        press(KEYCODE_DPAD_CENTER)
        settle(1_000)
        println("NOTE artist focus " + focused())
        shoot("18-artist")
        press(KEYCODE_DPAD_DOWN, KEYCODE_DPAD_DOWN)
        if (focused()?.contains("Harbour Lights") == true) press(KEYCODE_DPAD_DOWN)
        settle(500)
        shoot("19-artist-albums")
        repeat(4) { press(KEYCODE_DPAD_DOWN) }
        settle(500)
        shoot("20-artist-more")
    }

    @Test
    fun player() {
        launch()
        play()
        openPlayer()
        println("NOTE player focus " + focused())
        shoot("21-now-playing")
        press(KEYCODE_DPAD_RIGHT, settle = 130)
        shoot("22-now-playing-moving")
        settle(1_500)
        shoot("23-now-playing-next")
        settle(9_000)
        shoot("24-immersive")
        press(KEYCODE_DPAD_RIGHT, KEYCODE_DPAD_RIGHT, settle = 200)
        shoot("25-immersive-seek")
    }

    @Test
    fun playerPanels() {
        launch()
        play()
        openPlayer()
        press(KEYCODE_DPAD_UP)
        println("NOTE up from cover " + focused())
        press(KEYCODE_DPAD_CENTER)
        fill()
        settle(1_500)
        shoot("26-lyrics")
        press(KEYCODE_BACK)
        settle(900)
        press(KEYCODE_DPAD_UP)
        repeat(6) { if (focused() != "Queue") press(KEYCODE_DPAD_RIGHT, settle = 80) }
        println("NOTE to queue " + focused())
        press(KEYCODE_DPAD_CENTER)
        settle(1_500)
        println("NOTE queue focus " + focused())
        shoot("27-queue")
    }

    @Test
    fun radioPlayer() {
        launch()
        play(count = 8, at = 0, source = "Chill", radio = "Chill")
        openPlayer()
        shoot("28-radio-player")
    }

    @Test
    fun menusAndSettings() {
        launch()
        press(android.view.KeyEvent.KEYCODE_DPAD_LEFT)
        println("NOTE left of tabs " + focused())
        press(KEYCODE_DPAD_CENTER)
        settle(500)
        println("NOTE profile menu " + focused())
        shoot("29-profile-menu")
        repeat(4) { press(KEYCODE_DPAD_DOWN) }
        press(KEYCODE_DPAD_CENTER)
        settle(700)
        shoot("30-settings")
        println("NOTE settings focus " + focused())
    }

    @Test
    fun mixPage() {
        launch()
        press(KEYCODE_DPAD_DOWN, KEYCODE_DPAD_DOWN, KEYCODE_DPAD_DOWN, KEYCODE_DPAD_CENTER)
        settle(900)
        shoot("31-made-for-you-mix")
        press(KEYCODE_DPAD_RIGHT)
        repeat(3) { if (focused()?.contains("More") != true) press(KEYCODE_DPAD_RIGHT) }
        press(KEYCODE_DPAD_CENTER)
        settle(500)
        println("NOTE mix menu " + focused())
        shoot("32-collection-menu")
    }

    @Test
    fun darkLook() {
        TvSettings.setTvTheme("dynamic_artwork")
        try {
            launch()
            play()
            settle(1_200)
            press(KEYCODE_DPAD_DOWN)
            shoot("33-listen-now-dark")
        } finally {
            TvSettings.setTvTheme("daylight")
        }
    }

    @Test
    fun partyAndLanguages() {
        launch()
        press(android.view.KeyEvent.KEYCODE_DPAD_LEFT, android.view.KeyEvent.KEYCODE_DPAD_LEFT)
        press(KEYCODE_DPAD_CENTER, KEYCODE_DPAD_DOWN, KEYCODE_DPAD_CENTER)
        settle(500)
        assertTrue(shows("Listen Together"))
        shoot("34-listen-together")
        press(KEYCODE_BACK)
        settle(400)
        press(KEYCODE_DPAD_CENTER, KEYCODE_DPAD_DOWN, KEYCODE_DPAD_DOWN, KEYCODE_DPAD_CENTER)
        settle(500)
        assertTrue(shows("Telugu"))
        shoot("35-music-languages")
    }

    @Test
    fun firstTimeSetup() {
        TvSettings.setTvPersonalization("Listener", "daylight", 0)
        try {
            launch()
            shoot("36-setup-welcome")
            press(KEYCODE_DPAD_CENTER, settle = 900)
            press(KEYCODE_DPAD_CENTER, settle = 900)
            shoot("37-setup-look")
        } finally {
            TvSettings.setTvPersonalization("Listener", "daylight", 2)
        }
    }
}

/** The same screens on a 4K panel. */
@Config(qualifiers = "w960dp-h540dp-land-television-640dpi")
class TvScreens4kTest : TvScreensTest()
