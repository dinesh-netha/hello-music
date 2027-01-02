package com.music.hellomusic.playback

import androidx.media3.common.Player
import com.music.hellomusic.data.model.VersionTimeMap
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AudioFirstTest {

    private val songA = PlayingEntry("a", "1")
    private val songB = PlayingEntry("b", "2")

    @Test
    fun `every way a track can arrive starts it as audio`() {
        listOf(
            Player.MEDIA_ITEM_TRANSITION_REASON_AUTO,
            Player.MEDIA_ITEM_TRANSITION_REASON_SEEK,
            Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED,
        ).forEach { reason ->
            val mode = AudioFirst()
            mode.onEntry(songA, reason)
            assertFalse(mode.videoOn)
            mode.choose(video = true)
            assertTrue(mode.videoOn)
            assertTrue(mode.onEntry(songB, reason))
            assertFalse(mode.videoOn)
            // And going back to it doesn't bring its video back.
            mode.onEntry(songA, reason)
            assertFalse(mode.videoOn)
        }
    }

    @Test
    fun `the choice stays for the same play`() {
        val mode = AudioFirst()
        mode.onEntry(songA, Player.MEDIA_ITEM_TRANSITION_REASON_AUTO)
        mode.choose(video = true)
        // A quality upgrade replaces the row; a repeat plays it again; a rebuilt screen asks afresh.
        assertFalse(mode.onEntry(songA, Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED))
        assertFalse(mode.onEntry(songA, Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT))
        assertTrue(mode.videoOn)
        mode.choose(video = false)
        assertFalse(mode.videoOn)
    }

    @Test
    fun `the same song queued twice is two plays`() {
        val mode = AudioFirst()
        mode.onEntry(songA, Player.MEDIA_ITEM_TRANSITION_REASON_AUTO)
        mode.choose(video = true)
        assertTrue(mode.onEntry(PlayingEntry("a", "9"), Player.MEDIA_ITEM_TRANSITION_REASON_AUTO))
        assertFalse(mode.videoOn)
    }

    @Test
    fun `nothing playing has no video`() {
        val mode = AudioFirst()
        mode.choose(video = true)
        assertFalse(mode.videoOn)
    }

    @Test
    fun `the picture follows YouTube's own map, and holds where the video has nothing`() {
        // The video opens on 12 s of dialogue and has a 20 s skit after the first minute.
        val map = VersionTimeMap(
            listOf(
                VersionTimeMap.Segment(fromStartMs = 0, toStartMs = 12_000, durationMs = 60_000),
                VersionTimeMap.Segment(fromStartMs = 60_000, toStartMs = 92_000, durationMs = 60_000),
            ),
        )
        fun at(ms: Long) = pictureTarget(ms, map, measuredMs = 999, nudgeMs = 0, videoDurationMs = 160_000)
        assertEquals(PictureTarget(12_000, hold = false), at(0))
        assertEquals(PictureTarget(42_000, hold = false), at(30_000))
        assertEquals(PictureTarget(102_000, hold = false), at(70_000))
        assertTrue(at(130_000).hold)
    }

    @Test
    fun `without a map the measured start and the listener's nudge place the picture`() {
        assertEquals(PictureTarget(35_050, false), pictureTarget(30_000, null, 5_000, 50, 200_000))
        assertEquals(PictureTarget(30_000, false), pictureTarget(30_000, null, null, 0, 0))
        // The song opens before the video's first frame.
        assertEquals(PictureTarget(0, true), pictureTarget(1_000, null, -4_000, 0, 200_000))
        // And runs on after its last.
        assertEquals(PictureTarget(199_850, true), pictureTarget(230_000, null, 0, 0, 200_000))
    }

    @Test
    fun `a video player exists only while it is wanted`() {
        val released = ArrayList<Any>()
        val deck = VideoDeck<Any> { released += it }
        assertNull(deck.player)
        deck.letGo()
        assertTrue(released.isEmpty())

        var made = 0
        val first = deck.obtain { made++; Any() }
        assertTrue(first === deck.obtain { made++; Any() })
        assertEquals(1, made)

        deck.letGo()
        deck.letGo()
        assertNull(deck.player)
        assertEquals(listOf(first), released)
    }
}
