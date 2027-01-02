package com.music.hellomusic.playback

import com.music.hellomusic.data.model.Song
import com.music.hellomusic.platform.AdaptiveBitrateSelector
import com.music.hellomusic.platform.NetworkClass
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class AvSyncAndPrefetchTest {

    @Before
    fun setUp() {
        AvSyncTimelineStore.clearAllForTesting()
    }

    @Test
    fun `nudgeOffsetMs adjusts in 50ms increments and clamps bounds`() {
        val trackId = "track_1"
        assertEquals(0L, AvSyncTimelineStore.getOffsetMs(trackId))

        assertEquals(50L, AvSyncTimelineStore.nudgeOffsetMs(trackId, 50L))
        assertEquals(100L, AvSyncTimelineStore.nudgeOffsetMs(trackId, 50L))
        assertEquals(50L, AvSyncTimelineStore.nudgeOffsetMs(trackId, -50L))

        assertEquals(
            AvSyncTimelineStore.MAX_OFFSET_MS,
            AvSyncTimelineStore.setOffsetMs(trackId, 99_999L),
        )
        assertEquals(
            AvSyncTimelineStore.MIN_OFFSET_MS,
            AvSyncTimelineStore.setOffsetMs(trackId, -99_999L),
        )
    }

    @Test
    fun `reportWrongVideo excludes video and clears matching preference`() {
        val trackId = "track_mv"
        AvSyncTimelineStore.setPreferredVideoId(trackId, "mv_bad")
        assertEquals("mv_bad", AvSyncTimelineStore.getPreferredVideoId(trackId))

        AvSyncTimelineStore.reportWrongVideo(trackId, "mv_bad")
        assertTrue(AvSyncTimelineStore.isWrongVideo(trackId, "mv_bad"))
        assertNull(AvSyncTimelineStore.getPreferredVideoId(trackId))

        AvSyncTimelineStore.setPreferredVideoId(trackId, "mv_good")
        assertEquals("mv_good", AvSyncTimelineStore.getPreferredVideoId(trackId))
        assertFalse(AvSyncTimelineStore.isWrongVideo(trackId, "mv_good"))
    }

    @Test
    fun `adaptive prefetch respects offline, metered battery saver, and wifi limits`() {
        val songs = (1..5).map { idx ->
            Song(
                videoId = "v$idx",
                title = "Song $idx",
                artist = "Artist",
                thumbnailUrl = null,
                fromAutoplay = false,
            )
        }

        val offline = AdaptiveBitrateSelector.select(NetworkClass.OFFLINE, batterySaver = false)
        assertTrue(AdaptivePrefetchCoordinator.selectUpcomingSongs(songs, emptySet(), offline).isEmpty())

        val meteredSaver = AdaptiveBitrateSelector.select(NetworkClass.CELLULAR_METERED, batterySaver = true)
        assertTrue(AdaptivePrefetchCoordinator.selectUpcomingSongs(songs, emptySet(), meteredSaver).isEmpty())

        val wifi = AdaptiveBitrateSelector.select(NetworkClass.WIFI, batterySaver = false)
        val selected = AdaptivePrefetchCoordinator.selectUpcomingSongs(
            upcomingSongs = songs,
            cachedVideoIds = setOf("v1"),
            profile = wifi,
        )
        assertEquals(listOf("v2", "v3", "v4"), selected.map { it.videoId })
    }
}
