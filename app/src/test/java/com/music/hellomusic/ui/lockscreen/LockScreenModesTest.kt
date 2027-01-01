package com.music.hellomusic.ui.lockscreen

import androidx.media3.common.Player
import com.music.hellomusic.ui.lockscreen.LockScreenMode.MUSIC_PAUSED
import com.music.hellomusic.ui.lockscreen.LockScreenMode.MUSIC_PLAYING
import com.music.hellomusic.ui.lockscreen.LockScreenMode.WALLPAPER
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** What the lock screen shows for everything the player can do. */
@OptIn(ExperimentalCoroutinesApi::class)
class LockScreenModesTest {
    private val playing = LockPlayback(hasTrack = true, playWhenReady = true, state = Player.STATE_READY, hasNext = false)
    private val paused = playing.copy(playWhenReady = false)
    private val ended = playing.copy(state = Player.STATE_ENDED)

    private fun TestScope.modes() = LockScreenModes(backgroundScope)
    private fun test(body: suspend TestScope.() -> Unit) = runTest(UnconfinedTestDispatcher(), testBody = body)

    @Test fun `the photo is there until something plays`() = test {
        val modes = modes()
        assertEquals(WALLPAPER, modes.mode.value)
        modes.report(LockPlayback.NONE)
        assertEquals(WALLPAPER, modes.mode.value)
        modes.report(playing)
        assertEquals(MUSIC_PLAYING, modes.mode.value)
    }

    @Test fun `a queue put back after a restart brings no card up`() = test {
        val modes = modes()
        modes.report(paused)
        modes.report(paused.copy(state = Player.STATE_IDLE))
        assertEquals(WALLPAPER, modes.mode.value)
        modes.report(playing)
        assertEquals(MUSIC_PLAYING, modes.mode.value)
    }

    @Test fun `a pause brings the photo back by itself, and playing brings the player back`() = test {
        val modes = modes()
        modes.report(playing)
        modes.report(paused)
        advanceTimeBy(PAUSED_STAY_MS - 100)
        assertEquals(MUSIC_PAUSED, modes.mode.value)
        advanceTimeBy(200)
        assertEquals(WALLPAPER, modes.mode.value)
        modes.report(paused)
        assertEquals(WALLPAPER, modes.mode.value)
        modes.report(playing)
        assertEquals(MUSIC_PLAYING, modes.mode.value)
    }

    @Test fun `playing again in time keeps the player, and a seek gives the card longer`() = test {
        val modes = modes()
        modes.report(playing)
        modes.report(paused)
        advanceTimeBy(PAUSED_STAY_MS - 100)
        modes.report(paused)
        advanceTimeBy(PAUSED_STAY_MS - 100)
        assertEquals(MUSIC_PAUSED, modes.mode.value)
        modes.report(playing)
        advanceTimeBy(PAUSED_STAY_MS * 10)
        assertEquals(MUSIC_PLAYING, modes.mode.value)
    }

    @Test fun `buffering, seeking, a new track and a lost focus are all still playing`() = test {
        val modes = modes()
        modes.report(playing)
        modes.report(playing.copy(state = Player.STATE_BUFFERING))
        assertEquals(MUSIC_PLAYING, modes.mode.value)
        // The end of one song with another after it.
        modes.report(playing.copy(state = Player.STATE_ENDED, hasNext = true))
        modes.report(playing.copy(state = Player.STATE_BUFFERING))
        advanceTimeBy(60_000)
        assertEquals(MUSIC_PLAYING, modes.mode.value)
    }

    @Test fun `a card swiped away stays away until something plays`() = test {
        val modes = modes()
        modes.report(playing)
        modes.report(paused)
        assertTrue(modes.dismiss())
        assertEquals(WALLPAPER, modes.mode.value)
        // What a paused player still reports: a new title, a seek, its service coming and going.
        modes.report(paused)
        modes.report(paused.copy(state = Player.STATE_BUFFERING))
        modes.detach()
        modes.report(paused)
        assertEquals(WALLPAPER, modes.mode.value)
        modes.report(playing)
        assertEquals(MUSIC_PLAYING, modes.mode.value)
    }

    @Test fun `a playing card cannot be dismissed`() = test {
        val modes = modes()
        modes.report(playing)
        assertFalse(modes.dismiss())
        assertEquals(MUSIC_PLAYING, modes.mode.value)
    }

    @Test fun `the end of the last song brings the photo back after a moment`() = test {
        val modes = modes()
        modes.report(playing)
        modes.report(ended)
        advanceTimeBy(END_SETTLE_MS - 100)
        assertEquals(MUSIC_PLAYING, modes.mode.value)
        advanceTimeBy(200)
        assertEquals(WALLPAPER, modes.mode.value)
    }

    @Test fun `a song added just as the last one ends keeps the player up`() = test {
        val modes = modes()
        modes.report(playing)
        modes.report(ended)
        advanceTimeBy(END_SETTLE_MS / 2)
        modes.report(playing.copy(state = Player.STATE_BUFFERING))
        advanceTimeBy(END_SETTLE_MS * 4)
        assertEquals(MUSIC_PLAYING, modes.mode.value)
    }

    @Test fun `a cleared queue and a service that stops both end in the photo`() = test {
        val modes = modes()
        modes.report(playing)
        assertTrue(modes.attached.value)
        modes.report(LockPlayback.NONE)
        advanceTimeBy(END_SETTLE_MS + 1)
        assertEquals(WALLPAPER, modes.mode.value)
        modes.report(playing)
        modes.report(paused)
        modes.detach()
        assertFalse(modes.attached.value)
        advanceTimeBy(END_SETTLE_MS + 1)
        assertEquals(WALLPAPER, modes.mode.value)
    }

    @Test fun `a player error keeps the card, paused`() = test {
        val modes = modes()
        modes.report(playing)
        modes.report(playing.copy(state = Player.STATE_IDLE))
        assertEquals(MUSIC_PAUSED, modes.mode.value)
    }

    private fun show(
        mode: LockScreenMode,
        wallpaper: Boolean = false,
        player: Boolean = false,
        whenPaused: Boolean = false,
        hasTrack: Boolean = true,
    ) = lockScreenToShow(mode, wallpaper, player, whenPaused, hasTrack)

    @Test fun `without a wallpaper the lock screen comes up just as it did`() {
        assertEquals(MUSIC_PLAYING, show(MUSIC_PLAYING, player = true))
        assertNull(show(MUSIC_PLAYING))
        assertNull(show(MUSIC_PAUSED, player = true))
        assertNull(show(WALLPAPER, player = true))
        assertEquals(MUSIC_PAUSED, show(MUSIC_PAUSED, player = true, whenPaused = true))
        // A queue put back after a restart did bring it up, and still does.
        assertEquals(MUSIC_PAUSED, show(WALLPAPER, player = true, whenPaused = true))
        assertNull(show(WALLPAPER, player = true, whenPaused = true, hasTrack = false))
    }

    @Test fun `with a wallpaper there is always something to show, music or not`() {
        assertEquals(WALLPAPER, show(WALLPAPER, wallpaper = true, hasTrack = false))
        assertEquals(WALLPAPER, show(WALLPAPER, wallpaper = true, player = true, hasTrack = false))
        assertEquals(MUSIC_PLAYING, show(MUSIC_PLAYING, wallpaper = true, player = true))
        assertEquals(MUSIC_PAUSED, show(MUSIC_PAUSED, wallpaper = true, player = true))
        assertEquals(WALLPAPER, show(MUSIC_PAUSED, wallpaper = true))
    }
}
