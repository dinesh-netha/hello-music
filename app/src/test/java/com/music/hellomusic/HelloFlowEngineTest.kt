package com.music.hellomusic

import com.music.hellomusic.data.flow.HelloDiscoveryLevel
import com.music.hellomusic.data.flow.HelloFlowContext
import com.music.hellomusic.data.flow.HelloFlowEngine
import com.music.hellomusic.data.flow.HelloScene
import com.music.hellomusic.data.flow.TimeOfDayBucket
import com.music.hellomusic.data.model.Song
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HelloFlowEngineTest {

    private fun song(id: String, artist: String, title: String = "Track $id", album: String? = null) = Song(
        videoId = id,
        title = title,
        artist = artist,
        albumName = album,
        durationText = "3:30",
        thumbnailUrl = null,
    )

    @Test
    fun `rankCandidates removes duplicates already in queue and recently skipped songs sink to bottom`() {
        val candidates = listOf(
            song("a1", "Anirudh", title = "Skipped Hit"),
            song("a2", "Anirudh", title = "Already Queued"),
            song("a3", "DSP", title = "Telugu Melody"),
        )
        val ranked = HelloFlowEngine.rankCandidates(
            candidates = candidates + song("a3", "DSP", title = "Duplicate DSP"),
            existingIds = setOf("a2"),
            context = HelloFlowContext(
                preferredLanguages = setOf("Telugu"),
                recentlySkippedIds = setOf("a1"),
            ),
        )

        assertEquals(listOf("a3", "a1"), ranked.map { it.videoId })
        assertFalse(ranked.any { it.videoId == "a2" })
    }

    @Test
    fun `rankCandidates spaces repeated primary artists apart`() {
        val candidates = listOf(
            song("1", "Artist A"),
            song("2", "Artist A"),
            song("3", "Artist B"),
        )
        val ranked = HelloFlowEngine.rankCandidates(
            candidates = candidates,
            existingIds = emptySet(),
            context = HelloFlowContext(
                favoriteArtists = setOf("Artist A"),
                discoveryLevel = HelloDiscoveryLevel.FAMILIAR,
            ),
        )

        assertEquals(listOf("1", "3", "2"), ranked.map { it.videoId })
    }

    @Test
    fun `buildDiscoveryQueries honors languages, active scene, and time of day`() {
        val workoutQueries = HelloFlowEngine.buildDiscoveryQueries(
            HelloFlowContext(
                preferredLanguages = setOf("Telugu", "Hindi"),
                scene = HelloScene.WORKOUT,
                timeOfDay = TimeOfDayBucket.MORNING,
            ),
        )
        assertEquals(listOf("Telugu workout songs", "Hindi workout songs"), workoutQueries)

        val discoverQueries = HelloFlowEngine.buildDiscoveryQueries(
            HelloFlowContext(
                preferredLanguages = setOf("Malayalam"),
                scene = HelloScene.NONE,
                discoveryLevel = HelloDiscoveryLevel.DISCOVER,
            ),
        )
        assertTrue(discoverQueries.single().contains("Malayalam"))
    }
}
