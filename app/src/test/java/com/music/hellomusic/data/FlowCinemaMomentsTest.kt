package com.music.hellomusic.data

import com.music.hellomusic.data.cinema.CinemaLanguage
import com.music.hellomusic.data.cinema.CinemaMusicCategory
import com.music.hellomusic.data.cinema.CinemaRole
import com.music.hellomusic.data.cinema.CinemaSelection
import com.music.hellomusic.data.cinema.HelloCinemaCatalog
import com.music.hellomusic.data.cinema.HelloCinemaMatcher
import com.music.hellomusic.data.flow.HelloFlowContext
import com.music.hellomusic.data.flow.HelloFlowEngine
import com.music.hellomusic.data.flow.HelloScene
import com.music.hellomusic.data.model.Song
import com.music.hellomusic.data.moments.MusicMomentsRepository
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class FlowCinemaMomentsTest {

    @Before
    fun setUp() {
        MusicMomentsRepository.clearAllForTesting()
    }

    @Test
    fun `HelloFlowEngine respects blocked songs, playMore boost, and explainRecommendation`() {
        val songA = Song(videoId = "a", title = "Telugu Melody", artist = "Anirudh", thumbnailUrl = null, fromAutoplay = false)
        val songB = Song(videoId = "b", title = "Blocked Song", artist = "Other", thumbnailUrl = null, fromAutoplay = false)
        val songC = Song(videoId = "c", title = "Boosted Track", artist = "Thaman", thumbnailUrl = null, fromAutoplay = false)
        val ctx = HelloFlowContext(
            preferredLanguages = setOf("Telugu"),
            favoriteArtists = setOf("Anirudh"),
            playMoreSongIds = setOf("c"),
            blockedSongIds = setOf("b"),
            scene = HelloScene.ROMANTIC,
        )

        val ranked = HelloFlowEngine.rankCandidates(listOf(songA, songB, songC), emptySet(), ctx)
        assertFalse(ranked.any { it.videoId == "b" })
        assertEquals(2, ranked.size)

        val reason = HelloFlowEngine.explainRecommendation(songC, ctx)
        assertTrue(reason.contains("play more", ignoreCase = true))
    }

    @Test
    fun `HelloCinemaCatalog enforces home card order, manual selection defaults, role separation, and fuzzy search`() {
        // Verify exact Top Picks card ordering: Telugu, Hindi, English, Tamil, Malayalam, Kannada, Punjabi
        val firstSeven = CinemaLanguage.entries.take(7).map { it.cardTitle }
        assertEquals(
            listOf(
                "Telugu Cinema",
                "Hindi Cinema",
                "English Music",
                "Tamil Cinema",
                "Malayalam Cinema",
                "Kannada Cinema",
                "Punjabi Music",
            ),
            firstSeven,
        )

        // Verify opening a language card preselects ONLY language; actor/composer/indie remain null
        val defaultSelection = CinemaSelection(language = CinemaLanguage.TELUGU)
        assertNull(defaultSelection.actor)
        assertNull(defaultSelection.composer)
        assertNull(defaultSelection.independentArtist)
        assertFalse(defaultSelection.hasPersonSelection)

        // Verify strict role separation: Actors, Composers, and Independent Artists never overlap
        val actorNames = HelloCinemaCatalog.peopleForRole(CinemaRole.ACTOR, null, true).map { it.name }.toSet()
        val composerNames = HelloCinemaCatalog.peopleForRole(CinemaRole.COMPOSER, null, true).map { it.name }.toSet()
        val indieNames = HelloCinemaCatalog.peopleForRole(CinemaRole.INDEPENDENT_ARTIST, null, true).map { it.name }.toSet()
        assertTrue(actorNames.intersect(composerNames).isEmpty())
        assertTrue(actorNames.intersect(indieNames).isEmpty())

        // Verify typo-tolerant fuzzy search ("Tamman" -> "S.S. Thaman", "Mahes Babu" -> "Mahesh Babu")
        val fuzzyComposer = HelloCinemaCatalog.searchPeople(CinemaRole.COMPOSER, "Tamman", CinemaLanguage.TELUGU)
        assertEquals("S.S. Thaman", fuzzyComposer.first().name)
        val fuzzyActor = HelloCinemaCatalog.searchPeople(CinemaRole.ACTOR, "Mahes Babu", CinemaLanguage.TELUGU)
        assertEquals("Mahesh Babu", fuzzyActor.first().name)

        val unknownSong = Song(videoId = "x", title = "Track", artist = "", thumbnailUrl = null, fromAutoplay = false)
        assertEquals("Official credit unavailable", HelloCinemaCatalog.creditOrUnavailable(unknownSong))
    }

    @Test
    fun `HelloCinemaMatcher enforces cross-language, BGM-only, indie, and alternative suggestions`() {
        val rajini = HelloCinemaCatalog.searchPeople(CinemaRole.ACTOR, "Rajinikanth", CinemaLanguage.TAMIL).first()
        val anirudh = HelloCinemaCatalog.searchPeople(CinemaRole.COMPOSER, "Anirudh Ravichander", CinemaLanguage.TAMIL).first()

        // Cross-language: Rajinikanth x Anirudh x Telugu
        val crossSelection = CinemaSelection(
            language = CinemaLanguage.TELUGU,
            actor = rajini,
            composer = anirudh,
            category = CinemaMusicCategory.ALL_SONGS,
        )
        val teluguJailerSong = Song(
            videoId = "j_te",
            title = "Hukum - Thalaivar Alappara",
            artist = "Anirudh Ravichander",
            albumName = "Jailer (Telugu)",
            thumbnailUrl = null,
            fromAutoplay = false,
        )
        val tamilJailerSong = Song(
            videoId = "j_ta",
            title = "Hukum (Tamil)",
            artist = "Anirudh Ravichander",
            albumName = "Jailer (Tamil)",
            thumbnailUrl = null,
            fromAutoplay = false,
        )
        val unrelatedActorSong = Song(
            videoId = "devara_te",
            title = "Fear Song",
            artist = "Anirudh Ravichander",
            albumName = "Devara",
            thumbnailUrl = null,
            fromAutoplay = false,
        )
        assertTrue(HelloCinemaMatcher.matchesSelection(teluguJailerSong, crossSelection))
        assertFalse(HelloCinemaMatcher.matchesSelection(tamilJailerSong, crossSelection))
        assertFalse(HelloCinemaMatcher.matchesSelection(unrelatedActorSong, crossSelection))

        // BGM Only mode: Rajinikanth x Anirudh x Telugu x BGM Only
        val bgmSelection = crossSelection.copy(category = CinemaMusicCategory.BGM_ONLY)
        val jailerOst = Song(
            videoId = "j_ost",
            title = "Tiger Muthuvel Pandian Theme (Original Background Score)",
            artist = "Anirudh Ravichander",
            albumName = "Jailer OST",
            thumbnailUrl = null,
            fromAutoplay = false,
        )
        val lyricalSingle = Song(
            videoId = "j_lyr",
            title = "Kaavaalaa Lyrical Video",
            artist = "Anirudh Ravichander",
            albumName = "Jailer",
            thumbnailUrl = null,
            fromAutoplay = false,
        )
        val fanMashup = Song(
            videoId = "j_fan",
            title = "Jailer BGM Fan Made 8D Audio Mashup",
            artist = "DJ Fan",
            albumName = "Jailer",
            thumbnailUrl = null,
            fromAutoplay = false,
        )
        assertTrue(HelloCinemaMatcher.matchesSelection(jailerOst, bgmSelection))
        assertFalse(HelloCinemaMatcher.matchesSelection(lyricalSingle, bgmSelection))
        assertFalse(HelloCinemaMatcher.matchesSelection(fanMashup, bgmSelection))

        // Independent artist without actor selection: Anuv Jain x Hindi
        val anuv = HelloCinemaCatalog.searchPeople(CinemaRole.INDEPENDENT_ARTIST, "Anuv Jain", CinemaLanguage.HINDI).first()
        val indieSelection = CinemaSelection(language = CinemaLanguage.HINDI, independentArtist = anuv)
        val husn = Song(videoId = "husn", title = "Husn", artist = "Anuv Jain", thumbnailUrl = null, fromAutoplay = false)
        assertTrue(HelloCinemaMatcher.matchesSelection(husn, indieSelection))

        // Compatible alternatives when Actor x Composer has 0 verified films in selected language
        val tomCruise = HelloCinemaCatalog.searchPeople(CinemaRole.ACTOR, "Tom Cruise", CinemaLanguage.ENGLISH, true).first()
        val thaman = HelloCinemaCatalog.searchPeople(CinemaRole.COMPOSER, "S.S. Thaman", CinemaLanguage.TELUGU, true).first()
        val impossibleCombo = CinemaSelection(language = CinemaLanguage.TELUGU, actor = tomCruise, composer = thaman)
        val alts = HelloCinemaMatcher.suggestAlternatives(impossibleCombo)
        assertTrue(alts.isNotEmpty())
    }

    @Test
    fun `MusicMomentsRepository saves, updates range, toggles favorite, and builds share link`() {
        val moment = MusicMomentsRepository.saveMoment(
            videoId = "yt123",
            songTitle = "Cinema Track",
            artist = "Composer",
            startMs = 84_000L,
            endMs = 112_000L,
            name = "Goosebumps BGM",
        )
        assertEquals(28_000L, moment.durationMs)
        assertTrue(moment.shareDeepLink().contains("v=yt123&start=84000&end=112000"))

        val updated = MusicMomentsRepository.updateRange(moment.id, 85_000L, 115_000L)
        assertEquals(30_000L, updated?.durationMs)

        MusicMomentsRepository.toggleFavorite(moment.id)
        assertTrue(MusicMomentsRepository.momentsForSong("yt123").first().isFavorite)
    }
}
