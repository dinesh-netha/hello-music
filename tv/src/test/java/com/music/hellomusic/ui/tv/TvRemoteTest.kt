package com.music.hellomusic.ui.tv

import android.view.KeyEvent.KEYCODE_BACK
import android.view.KeyEvent.KEYCODE_DPAD_CENTER
import android.view.KeyEvent.KEYCODE_DPAD_DOWN
import android.view.KeyEvent.KEYCODE_DPAD_LEFT
import android.view.KeyEvent.KEYCODE_DPAD_RIGHT
import android.view.KeyEvent.KEYCODE_DPAD_UP
import android.view.KeyEvent.KEYCODE_ESCAPE
import android.view.KeyEvent.KEYCODE_MEDIA_FAST_FORWARD
import android.view.KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE
import android.view.KeyEvent.KEYCODE_MEDIA_REWIND
import androidx.media3.common.Player
import com.music.hellomusic.playback.ACTION_TOGGLE_SHUFFLE
import com.music.hellomusic.playback.playSongs
import com.music.hellomusic.ui.tv.focus.TvSelectGuard
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The remote, end to end: what each press does to focus, to the pages and to the music. */
class TvRemoteTest : TvTestCase() {
    private fun play(at: Int = 3) {
        rule.runOnUiThread {
            CoroutineScope(Dispatchers.Main).launch { controller!!.playSongs((0 until 12).map { TestLibrary.song(it) }, at) }
        }
        waitUntil { player.starts > 0 }
        settle(300)
    }

    private fun openPlayer() {
        repeat(TvDestination.tabs.indexOf(TvDestination.NOW_PLAYING) - TvDestination.tabs.indexOf(TvDestination.LISTEN_NOW)) { press(KEYCODE_DPAD_RIGHT, settle = 60) }
        press(KEYCODE_DPAD_CENTER, settle = 1_500)
    }

    private fun assertFocus(expected: String) =
        assertTrue("Expected focus on \"$expected\" but it is on \"${focused()}\"", focused()?.contains(expected) == true)

    private fun songIndex() = controller!!.currentMediaItemIndex

    @Test
    fun everyTabIsReachedInOrderAndOnlyOneThingHasFocus() {
        launch()
        // The app opens on Listen Now; Search sits to its left.
        assertFocus("Listen Now")
        press(KEYCODE_DPAD_LEFT)
        TvDestination.tabs.forEachIndexed { index, tab ->
            assertFocus(tab.label)
            assertEquals(1, focusedNodes().size)
            if (index < TvDestination.tabs.lastIndex) press(KEYCODE_DPAD_RIGHT)
        }
        press(KEYCODE_DPAD_RIGHT)
        assertFocus("Settings")
    }

    @Test
    fun runningAlongTheBarOpensOnlyWhereItStops() {
        launch()
        send(KEYCODE_DPAD_RIGHT); settle(48)
        send(KEYCODE_DPAD_RIGHT); settle(48)
        assertTrue(shows("Top Picks"))
        settle(600)
        assertTrue(shows("New Music Videos"))
    }

    @Test
    fun noCardIsSkippedAlongARow() {
        launch()
        press(KEYCODE_DPAD_DOWN, KEYCODE_DPAD_DOWN)
        val seen = mutableListOf(focused())
        repeat(11) { press(KEYCODE_DPAD_RIGHT, settle = 250); seen += focused() }
        TestLibrary.home.first().items.forEachIndexed { i, item -> assertTrue("$i: ${seen[i]}", seen[i]!!.contains(item.title)) }
        // The end of the row holds focus rather than losing it.
        press(KEYCODE_DPAD_RIGHT)
        assertEquals(seen.last(), focused())
    }

    @Test
    fun heldDownAKeyNeverLosesFocus() {
        launch()
        press(KEYCODE_DPAD_DOWN, KEYCODE_DPAD_DOWN)
        repeat(40) { send(KEYCODE_DPAD_RIGHT); settle(48); assertNotNull(focused()) }
        settle(600)
        assertFocus(TestLibrary.home.first().items.last().title)
        repeat(40) { send(KEYCODE_DPAD_LEFT); settle(48); assertNotNull(focused()) }
        settle(600)
        assertFocus(TestLibrary.home.first().items.first().title)
    }

    @Test
    fun eachRowRemembersItsPlace() {
        launch()
        press(KEYCODE_DPAD_DOWN, KEYCODE_DPAD_RIGHT, KEYCODE_DPAD_RIGHT)
        assertFocus("Sena Kade & Similar Artists")
        press(KEYCODE_DPAD_DOWN, KEYCODE_DPAD_RIGHT, KEYCODE_DPAD_RIGHT, KEYCODE_DPAD_RIGHT)
        val card = focused()!!
        press(KEYCODE_DPAD_UP)
        assertFocus("Sena Kade & Similar Artists")
        press(KEYCODE_DPAD_DOWN)
        assertEquals(card, focused())
    }

    @Test
    fun everyRowDownThePageAndBackUpToTheBar() {
        launch()
        val seen = mutableListOf<String?>()
        repeat(12) { press(KEYCODE_DPAD_DOWN); assertEquals(1, focusedNodes().size); seen += focused() }
        assertTrue("Rows reached: $seen", seen.distinct().size >= 9)
        var ups = 0
        while (focused() != "Listen Now" && ups++ < 14) press(KEYCODE_DPAD_UP)
        assertFocus("Listen Now")
    }

    @Test
    fun backFromAnAlbumReturnsToItsCard() {
        launch()
        press(KEYCODE_DPAD_DOWN, KEYCODE_DPAD_RIGHT, KEYCODE_DPAD_CENTER)
        settle(600)
        assertFocus("Play")
        assertTrue(shows("Afterimage"))
        press(KEYCODE_BACK)
        settle(400)
        assertFocus("Tidal Rooms")
        press(KEYCODE_BACK)
        assertFocus("Listen Now")
    }

    @Test
    fun backThroughAnArtistReturnsToTheAlbumThenTheCard() {
        launch()
        press(KEYCODE_DPAD_DOWN, KEYCODE_DPAD_RIGHT, KEYCODE_DPAD_CENTER)
        settle(600)
        press(KEYCODE_DPAD_RIGHT)
        assertFocus("Artist")
        press(KEYCODE_DPAD_CENTER)
        settle(800)
        assertTrue(shows("Essential Albums"))
        press(KEYCODE_BACK)
        settle(500)
        assertTrue(shows("Tidal Rooms"))
        assertNotNull(focused())
        press(KEYCODE_BACK)
        settle(500)
        assertFocus("Tidal Rooms")
    }

    @Test
    fun trackListAndActionsReachEachOther() {
        launch()
        press(KEYCODE_DPAD_DOWN, KEYCODE_DPAD_RIGHT, KEYCODE_DPAD_CENTER)
        settle(600)
        press(KEYCODE_DPAD_LEFT, KEYCODE_DPAD_LEFT, KEYCODE_DPAD_LEFT)
        val track = focused()!!
        assertTrue(track, TestLibrary.album.title !in track && !track.contains("Add"))
        repeat(9) { press(KEYCODE_DPAD_DOWN) }
        val deep = focused()
        press(KEYCODE_DPAD_RIGHT)
        assertTrue(focused().toString(), listOf("Play", "Add", "Shuffle").any { focused()!!.contains(it) })
        press(KEYCODE_DPAD_LEFT, KEYCODE_DPAD_LEFT, KEYCODE_DPAD_LEFT)
        assertEquals(deep, focused())
    }

    @Test
    fun aBouncedSelectActsOnce() {
        launch()
        var now = 1_000_000_000L
        TvSelectGuard.clock = { now }
        press(KEYCODE_DPAD_DOWN, KEYCODE_DPAD_DOWN)
        send(KEYCODE_DPAD_CENTER)
        now += 90
        send(KEYCODE_DPAD_CENTER)
        waitUntil { player.starts > 0 }
        settle(1_500)
        assertEquals(1, player.starts)
        press(KEYCODE_BACK)
        settle(500)
        assertFocus("Paper Lanterns")
    }

    @Test
    fun musicGoesOnWhileBrowsing() {
        launch()
        play()
        val song = controller!!.currentMediaItem?.mediaId
        press(KEYCODE_DPAD_RIGHT, KEYCODE_DPAD_RIGHT, KEYCODE_DPAD_RIGHT, KEYCODE_DPAD_RIGHT, KEYCODE_DPAD_DOWN, KEYCODE_BACK, KEYCODE_BACK)
        press(KEYCODE_DPAD_DOWN, KEYCODE_DPAD_RIGHT, KEYCODE_DPAD_CENTER)
        settle(600)
        press(KEYCODE_BACK)
        assertTrue(controller!!.isPlaying)
        assertEquals(song, controller!!.currentMediaItem?.mediaId)
        assertEquals(song, state.song?.videoId)
        assertEquals(1, player.starts)
        assertTrue(controller!!.currentPosition > 3_000)
    }

    @Test
    fun leftAndRightInThePlayerChangeTheSongOnceTheyStop() {
        launch()
        play(at = 3)
        openPlayer()
        assertFocus("Playing")
        repeat(3) { send(KEYCODE_DPAD_RIGHT); settle(80) }
        assertEquals(3, songIndex())
        settle(1_200)
        assertEquals(6, songIndex())
        press(KEYCODE_DPAD_LEFT, settle = 1_200)
        assertEquals(5, songIndex())
        assertTrue(shows(TestLibrary.song(5).title))
    }

    @Test
    fun thePlayersKeysPlayPauseAndSeek() {
        launch()
        play()
        openPlayer()
        press(KEYCODE_DPAD_CENTER)
        assertFalse(controller!!.isPlaying)
        press(KEYCODE_MEDIA_PLAY_PAUSE)
        assertTrue(controller!!.isPlaying)
        val before = controller!!.currentPosition
        press(KEYCODE_MEDIA_FAST_FORWARD, KEYCODE_MEDIA_FAST_FORWARD, settle = 100)
        settle(900)
        assertTrue(controller!!.currentPosition - before in 19_000L..23_000L)
        press(KEYCODE_MEDIA_REWIND, settle = 1_000)
        assertTrue(controller!!.currentPosition - before in 9_000L..14_000L)
    }

    @Test
    fun theControlsStepAwayAndAnyPressBringsThemBack() {
        launch()
        play()
        openPlayer()
        settle(9_000)
        val song = songIndex()
        assertFalse(shows("Queue") && focused()?.contains("Playing") == true)
        // Seeks without bringing the controls back…
        val before = controller!!.currentPosition
        press(KEYCODE_DPAD_RIGHT, settle = 1_000)
        assertEquals(song, songIndex())
        assertTrue(controller!!.currentPosition - before > 9_000)
        // …and any other key only brings them back.
        press(KEYCODE_DPAD_CENTER)
        assertTrue(controller!!.isPlaying)
        assertFocus("Playing")
    }

    @Test
    fun theTopRowOfThePlayerDoesWhatItSays() {
        launch()
        play()
        openPlayer()
        press(KEYCODE_DPAD_UP)
        assertFocus("Lyrics")
        press(KEYCODE_DPAD_RIGHT)
        assertFocus("Show Video")
        press(KEYCODE_DPAD_RIGHT)
        assertFocus("Shuffle")
        press(KEYCODE_DPAD_CENTER)
        assertTrue(ACTION_TOGGLE_SHUFFLE in service.commands)
        press(KEYCODE_DPAD_RIGHT)
        assertFocus("Repeat")
        press(KEYCODE_DPAD_CENTER)
        assertEquals(Player.REPEAT_MODE_ALL, controller!!.repeatMode)
        press(KEYCODE_DPAD_CENTER)
        assertEquals(Player.REPEAT_MODE_ONE, controller!!.repeatMode)
        press(KEYCODE_DPAD_CENTER)
        assertEquals(Player.REPEAT_MODE_OFF, controller!!.repeatMode)
        press(KEYCODE_DPAD_RIGHT)
        assertFocus("Queue")
        press(KEYCODE_DPAD_RIGHT)
        assertFocus("AutoMix")
        press(KEYCODE_DPAD_DOWN)
        assertNotNull(focused())
    }

    @Test
    fun aSongIsChosenFromTheQueue() {
        launch()
        play(at = 3)
        openPlayer()
        press(KEYCODE_DPAD_UP)
        repeat(4) { press(KEYCODE_DPAD_RIGHT) }
        assertFocus("Queue")
        press(KEYCODE_DPAD_CENTER)
        settle(900)
        assertFocus(TestLibrary.song(3).title)
        press(KEYCODE_DPAD_DOWN, KEYCODE_DPAD_DOWN, KEYCODE_DPAD_CENTER)
        settle(400)
        assertEquals(5, songIndex())
        press(KEYCODE_BACK)
        settle(900)
        assertFocus("Playing")
    }

    @Test
    fun closingThePlayerReturnsToWhereItWasOpened() {
        launch()
        play()
        press(KEYCODE_DPAD_DOWN, KEYCODE_DPAD_DOWN, KEYCODE_DPAD_RIGHT, KEYCODE_DPAD_RIGHT)
        val card = focused()
        press(KEYCODE_DPAD_CENTER)
        settle(1_500)
        assertFocus("Playing")
        press(KEYCODE_ESCAPE)
        settle(700)
        assertEquals(card, focused())
        assertTrue(controller!!.isPlaying)
    }

    @Test
    fun artworkStaysUntilTheVideoIsAskedFor() {
        launch()
        rule.runOnUiThread {
            CoroutineScope(Dispatchers.Main).launch { controller!!.playSongs(listOf(TestLibrary.song(1).copy(isVideo = true)), 0) }
        }
        waitUntil { player.starts > 0 }
        settle(300)
        openPlayer()
        press(KEYCODE_DPAD_UP, KEYCODE_DPAD_RIGHT)
        assertFocus("Show Video")
    }

    @Test
    fun aVideoOpensOnItsPictureAndGoesBackToArtworkWhenAsked() {
        launch()
        press(KEYCODE_DPAD_RIGHT, KEYCODE_DPAD_RIGHT)
        settle(300)
        // Past the search field above the videos.
        press(KEYCODE_DPAD_DOWN, KEYCODE_DPAD_DOWN, KEYCODE_DPAD_CENTER)
        settle(1_500)
        press(KEYCODE_DPAD_UP)
        if (focused()?.contains("Lyrics") == true) press(KEYCODE_DPAD_RIGHT)
        assertFocus("Show Artwork")
        press(KEYCODE_DPAD_CENTER)
        assertFocus("Show Video")
        assertTrue(controller!!.isPlaying)
    }

    @Test
    fun holdingSelectOpensTheSongsMenu() {
        launch()
        press(KEYCODE_DPAD_DOWN, KEYCODE_DPAD_DOWN)
        hold(KEYCODE_DPAD_CENTER)
        settle(500)
        assertFocus("Play Next")
        press(KEYCODE_BACK)
        settle(500)
        assertFocus("Paper Lanterns")
        assertEquals(0, player.starts)
    }

    @Test
    fun theProfileMenuOpensSettingsWithFocusInside() {
        launch()
        press(KEYCODE_DPAD_LEFT, KEYCODE_DPAD_LEFT)
        assertFocus("Profile")
        press(KEYCODE_DPAD_CENTER)
        settle(400)
        assertFocus("Account & Profiles")
        repeat(4) { press(KEYCODE_DPAD_DOWN) }
        assertFocus("Settings")
        press(KEYCODE_DPAD_CENTER)
        settle(800)
        assertFocus("YouTube Music")
    }
}
