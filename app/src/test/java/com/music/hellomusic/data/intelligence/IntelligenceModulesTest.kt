package com.music.hellomusic.data.intelligence

import com.music.hellomusic.data.model.Song
import com.music.hellomusic.data.stats.RankedEntry
import com.music.hellomusic.data.stats.RankedSong
import com.music.hellomusic.data.stats.ReplayPeriod
import com.music.hellomusic.data.stats.ReplaySummary
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class IntelligenceModulesTest {

    @Test
    fun `music dna handles empty and populated replay summaries`() {
        val empty = ReplaySummary(
            period = ReplayPeriod.THIS_MONTH,
            label = "December 2026",
            totalMs = 0L,
            totalPlays = 0,
            songs = emptyList(),
            artists = emptyList(),
            albums = emptyList(),
            genres = emptyList(),
            hourOfDay = List(24) { 0L },
            busiestDay = null,
            busiestDayMs = 0L,
            distinctSongs = 0,
            distinctArtists = 0,
            distinctAlbums = 0,
            since = null,
        )
        val emptyDna = MusicDnaAnalyzer.analyze(empty)
        assertEquals("Just Getting Started", emptyDna.personalityLabel)
        assertNull(emptyDna.peakHour)

        val song = Song(
            videoId = "v1",
            title = "Song A",
            artist = "Anirudh",
            thumbnailUrl = null,
            fromAutoplay = false,
        )
        val hours = MutableList(24) { 0L }.apply { this[23] = 400_000L }
        val active = ReplaySummary(
            period = ReplayPeriod.THIS_MONTH,
            label = "December 2026",
            totalMs = 600_000L,
            totalPlays = 12,
            songs = listOf(RankedSong(song = song, ms = 300_000L, plays = 6)),
            artists = listOf(
                RankedEntry("Anirudh", null, null, null, 300_000L, 6),
                RankedEntry("Thaman", null, null, null, 300_000L, 6),
            ),
            albums = emptyList(),
            genres = listOf(RankedEntry("Tollywood", null, null, null, 600_000L, 12)),
            hourOfDay = hours,
            busiestDay = "2026-12-03",
            busiestDayMs = 300_000L,
            distinctSongs = 1,
            distinctArtists = 2,
            distinctAlbums = 0,
            since = "2026-12",
        )
        val activeDna = MusicDnaAnalyzer.analyze(active)
        assertEquals(23, activeDna.peakHour)
        assertEquals("Devoted Fan", activeDna.personalityLabel)
        assertEquals("2026-12-03", activeDna.busiestDay)
    }

    @Test
    fun `memory map keeps location disabled by default`() {
        MusicMemoryMapStore.setLocationCollectionEnabled(false)
        assertFalse(MusicMemoryMapStore.locationCollectionEnabled.value)

        val entry = MusicMemoryMapStore.addMemory(
            videoId = "v1",
            songTitle = "Track",
            artist = "Artist",
            note = "Road trip",
            explicitPlaceLabel = "Hyderabad",
        )
        assertNull(entry.placeLabel)

        MusicMemoryMapStore.setLocationCollectionEnabled(true)
        val optedIn = MusicMemoryMapStore.addMemory(
            videoId = "v2",
            songTitle = "Track 2",
            artist = "Artist",
            note = "Sunset",
            explicitPlaceLabel = "Hyderabad",
        )
        assertEquals("Hyderabad", optedIn.placeLabel)
        MusicMemoryMapStore.setLocationCollectionEnabled(false)
    }

    @Test
    fun `unconfigured audio recognition provider reports unavailable without faking matches`() = runBlocking {
        val ambient = UnconfiguredAudioRecognitionProvider.recognizeAmbient()
        val hum = UnconfiguredAudioRecognitionProvider.recognizeHum()
        assertTrue(ambient is RecognitionResult.Unavailable)
        assertTrue(hum is RecognitionResult.Unavailable)
    }
}
