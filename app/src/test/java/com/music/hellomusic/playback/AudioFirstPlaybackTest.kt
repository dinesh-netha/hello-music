package com.music.hellomusic.playback

import android.app.Application
import android.os.Looper
import androidx.media3.exoplayer.ExoPlayer
import androidx.test.core.app.ApplicationProvider
import com.music.hellomusic.data.YtMusicRepository
import com.music.hellomusic.data.model.Song
import com.music.hellomusic.ui.player.MusicVideoEngine
import com.music.hellomusic.ui.player.OfficialVideoAvailability
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** The real video engine following a real player through a queue. Nothing here reaches the network. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class AudioFirstPlaybackTest {

    private lateinit var player: ExoPlayer

    private fun song(id: String, video: Boolean = false) = Song(
        videoId = id, title = id, artist = "Artist", thumbnailUrl = null, isVideo = video, queueEntryId = "entry-$id",
    )

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()
    private val state get() = MusicVideoEngine.officialVideo.value

    private fun start(vararg songs: Song) {
        player.setMediaItems(songs.map { it.toMediaItem() })
        MusicVideoEngine.attach(player)
        idle()
    }

    @Before
    fun setUp() {
        MusicOnlyPlayback.onPlaying(null)
        player = ExoPlayer.Builder(ApplicationProvider.getApplicationContext()).build()
        listOf("a", "b").forEach { YtMusicRepository.rememberVideoVersion(it, song("$it-video", video = true)) }
    }

    @After
    fun tearDown() {
        MusicVideoEngine.attach(null)
        player.clearMediaItems()
        player.release()
        idle()
    }

    @Test
    fun `a song with a video starts as audio and shows it only when asked`() {
        start(song("a"))
        assertEquals("a", state.trackVideoId)
        assertEquals(OfficialVideoAvailability.AVAILABLE, state.availability)
        assertFalse(state.showsVideo)

        MusicVideoEngine.setVideoMode(true)
        assertTrue(state.showsVideo)
        assertEquals("a-video", state.mediaVideoId)
        assertEquals("a", player.currentMediaItem?.mediaId)

        MusicVideoEngine.setVideoMode(false)
        assertFalse(state.showsVideo)
    }

    @Test
    fun `the next and the previous song are audio again`() {
        start(song("a"), song("b"))
        MusicVideoEngine.setVideoMode(true)
        player.seekToNextMediaItem()
        idle()
        assertEquals("b", state.trackVideoId)
        assertFalse(state.showsVideo)

        MusicVideoEngine.setVideoMode(true)
        player.seekToPreviousMediaItem()
        idle()
        assertEquals("a", state.trackVideoId)
        assertFalse(state.showsVideo)
    }

    @Test
    fun `closing and reopening the player keeps this song's choice`() {
        start(song("a"))
        MusicVideoEngine.setVideoMode(true)
        MusicVideoEngine.attach(null)
        MusicVideoEngine.attach(player)
        idle()
        assertTrue(state.showsVideo)
    }

    @Test
    fun `a music video row plays without its picture`() {
        start(song("clip", video = true))
        assertFalse(state.showsVideo)
        assertFalse(MusicOnlyPlayback.showsPicture("clip"))
        assertTrue(MusicOnlyPlayback.wants(player.currentMediaItem!!))
    }

    @Test
    fun `a video switched to by hand lasts for that play alone`() {
        MusicOnlyPlayback.keep("clip")
        start(song("clip", video = true), song("b"))
        assertTrue(state.showsVideo)
        assertFalse(MusicOnlyPlayback.wants(player.getMediaItemAt(0)))

        MusicOnlyPlayback.onPlaying("b")
        player.seekToNextMediaItem()
        idle()
        assertFalse(state.showsVideo)
        assertTrue(MusicOnlyPlayback.wants(player.getMediaItemAt(0)))
    }

    @Test
    fun `a restored queue comes back as audio`() {
        start(song("a"))
        MusicVideoEngine.setVideoMode(true)
        // What a restart leaves: the saved rows in a new player, and nothing chosen.
        val restored = song("clip", video = true).toMediaItem().toSong()
        MusicVideoEngine.attach(null)
        start(restored)
        assertFalse(state.showsVideo)
        assertTrue(MusicOnlyPlayback.wants(player.currentMediaItem!!))
    }
}
