package com.music.hellomusic.data

import com.music.hellomusic.data.model.Song
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class OfficialAudioMatcherTest {

    private fun video(title: String, artist: String, length: String? = "4:10") =
        Song("video", title, artist, thumbnailUrl = "wide", durationText = length, isVideo = true)

    private fun song(id: String, title: String, artist: String, album: String? = null, length: String? = "3:50") =
        Song(id, title, artist, thumbnailUrl = "square", durationText = length, albumName = album)

    private fun pick(video: Song, vararg songs: Song) = OfficialAudioMatcher.select(video, songs.toList())?.videoId

    @Test
    fun theOfficialRecordingWinsOverEveryOtherTake() {
        val v = video("Blinding Lights (Official Video)", "The Weeknd", "4:22")
        val official = song("official", "Blinding Lights", "The Weeknd", "After Hours", "3:20")
        val others = listOf(
            song("cover", "Blinding Lights (Cover)", "The Weeknd"),
            song("coverby", "Blinding Lights cover by Someone", "Someone"),
            song("remix", "Blinding Lights (Remix)", "The Weeknd"),
            song("live", "Blinding Lights (Live at SoFi Stadium)", "The Weeknd"),
            song("karaoke", "Blinding Lights (Karaoke Version)", "The Weeknd"),
            song("slowed", "Blinding Lights - Slowed + Reverb", "The Weeknd"),
            song("inst", "Blinding Lights (Instrumental)", "The Weeknd"),
            song("other", "Blinding Lights", "Another Singer", length = "4:22"),
        )
        assertEquals("official", OfficialAudioMatcher.select(v, others + official)?.videoId)
        // None of the others will do when the official one isn't there.
        assertNull(OfficialAudioMatcher.select(v, others))
    }

    @Test
    fun aTakeNamedOnlyByItsAlbumIsStillAnotherTake() {
        val v = video("Kalyani (Official Video)", "Arjn", "3:30")
        assertNull(pick(v, song("k", "Kalyani", "Arjn", "Kalyani (Karaoke Version)", "3:30")))
        assertNull(pick(v, song("s", "Kalyani", "Arjn", "Kalyani Slowed & Reverb", "3:30")))
    }

    @Test
    fun aDubbedVersionIsNotTheSong() {
        val v = video("Srivalli (Telugu) | Pushpa", "Devi Sri Prasad", "3:44")
        assertNull(pick(v, song("hi", "Srivalli (Hindi)", "Devi Sri Prasad", length = "3:44")))
        assertEquals(
            "te",
            pick(
                v,
                song("hi", "Srivalli", "Devi Sri Prasad", "Pushpa (Hindi)", "3:44"),
                song("te", "Srivalli", "Devi Sri Prasad", "Pushpa (Telugu)", "3:41"),
            ),
        )
    }

    @Test
    fun aLabelsUploadIsMatchedByTheCreditsAndFilmInItsTitle() {
        val v = video("Butta Bomma Full Video Song | Ala Vaikunthapurramuloo | Allu Arjun | Thaman S | Armaan Malik", "Aditya Music", "3:42")
        val right = song("film", "Butta Bomma", "Armaan Malik, Thaman S", "Ala Vaikunthapurramuloo", "3:18")
        assertEquals("film", pick(v, song("unrelated", "Butta Bomma", "Some Band", length = "3:42"), right))
        assertNull(pick(v, song("unrelated", "Butta Bomma", "Some Band", length = "3:42")))
    }

    @Test
    fun theFilmsOwnReleaseBeatsACompilation() {
        val v = video("Fear Song | Devara | Anirudh Ravichander", "Anirudh Ravichander", "3:20")
        assertEquals(
            "film",
            pick(
                v,
                song("hits", "Fear Song", "Anirudh Ravichander", "Hits of 2024", "3:20"),
                song("film", "Fear Song", "Anirudh Ravichander", "Devara", "3:16"),
            ),
        )
    }

    @Test
    fun aTakePickedOnPurposeStaysThatTake() {
        val studio = song("studio", "Tum Hi Ho", "Arijit Singh", "Aashiqui 2", "4:22")
        listOf("Tum Hi Ho (Live at Wembley)", "Tum Hi Ho (Cover)", "Tum Hi Ho (Remix)", "Tum Hi Ho | Coke Studio", "Tum Hi Ho (Unplugged)")
            .forEach { assertNull(pick(video(it, "Arijit Singh", "4:22"), studio), it) }
        assertEquals(
            "live",
            pick(video("Tum Hi Ho (Live)", "Arijit Singh", "5:00"), studio, song("live", "Tum Hi Ho (Live)", "Arijit Singh", length = "4:58")),
        )
    }

    @Test
    fun oneTitleInsideAnotherIsNotAMatch() {
        val v = video("Love Story (Official Video)", "Taylor Swift", "3:56")
        assertNull(pick(v, song("love", "Love", "Taylor Swift", length = "3:10"), song("story", "Story", "Taylor Swift", length = "3:30")))
    }

    @Test
    fun ordinaryTitlesAreNotReadAsTakes() {
        assertEquals("s", pick(video("Live Forever (Official Video)", "Oasis", "4:40"), song("s", "Live Forever", "Oasis", length = "4:36")))
        assertEquals("s", pick(video("Take Cover", "Mr. Big", "4:40"), song("s", "Take Cover", "Mr. Big", length = "4:38")))
    }

    @Test
    fun aVideoIsNeverOfferedAsItsOwnAudio() {
        val v = video("Song", "Artist")
        assertNull(pick(v, v.copy(videoId = "other")))
    }
}
