package com.music.hellomusic.data.cinema

import com.music.hellomusic.data.model.Song
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class HelloCinemaCatalogTest {

    @Before
    fun setUp() {
        HelloCinemaSessionGate.clear()
    }

    @Test
    fun `role-separated catalog covers all languages and blocks cross-role corruption`() {
        for (lang in CinemaLanguage.entries) {
            assertTrue("Missing actors for $lang", HelloCinemaCatalog.peopleForRole(CinemaRole.ACTOR, lang).isNotEmpty())
            assertTrue("Missing composers for $lang", HelloCinemaCatalog.peopleForRole(CinemaRole.COMPOSER, lang).isNotEmpty())
            assertTrue("Missing indie artists for $lang", HelloCinemaCatalog.peopleForRole(CinemaRole.INDEPENDENT_ARTIST, lang).isNotEmpty())
        }

        // Dynamic registration adds emerging artists without overwriting existing actors into wrong roles
        val added = HelloCinemaCatalog.registerDynamicPerson("New Emerging Composer", CinemaRole.COMPOSER, CinemaLanguage.TELUGU)
        assertNotNull(added)
        assertEquals(CinemaRole.COMPOSER, added?.role)

        val blockedWrongRole = HelloCinemaCatalog.registerDynamicPerson("Mahesh Babu", CinemaRole.COMPOSER, CinemaLanguage.TELUGU)
        assertNull(blockedWrongRole)
    }

    @Test
    fun `chronological verified films and strict multi-condition examples work across languages`() {
        val alluFilms = HelloCinemaMatcher.findMatchingFilms("Allu Arjun", null, CinemaLanguage.TELUGU)
        assertTrue(alluFilms.size >= 4)
        for (i in 1 until alluFilms.size) {
            assertTrue(alluFilms[i - 1].year >= alluFilms[i].year)
        }

        // Example: Mahesh Babu x S.S. Thaman x Telugu
        val mahesh = HelloCinemaCatalog.searchPeople(CinemaRole.ACTOR, "Mahesh Babu", CinemaLanguage.TELUGU).first()
        val thaman = HelloCinemaCatalog.searchPeople(CinemaRole.COMPOSER, "S.S. Thaman", CinemaLanguage.TELUGU).first()
        val maheshThamanSel = CinemaSelection(language = CinemaLanguage.TELUGU, actor = mahesh, composer = thaman)
        val kurchi = Song(
            videoId = "kurchi",
            title = "Kurchi Madathapetti",
            artist = "Thaman S, Sahithi Chaganti",
            albumName = "Guntur Kaaram",
            thumbnailUrl = null,
            fromAutoplay = false,
        )
        val pushpaSong = Song(
            videoId = "pushpa1",
            title = "Srivalli",
            artist = "Sid Sriram, Devi Sri Prasad",
            albumName = "Pushpa: The Rise",
            thumbnailUrl = null,
            fromAutoplay = false,
        )
        assertTrue(HelloCinemaMatcher.matchesSelection(kurchi, maheshThamanSel))
        assertFalse(HelloCinemaMatcher.matchesSelection(pushpaSong, maheshThamanSel))

        // Example: Independent English music without actor selection (Ed Sheeran x English)
        val ed = HelloCinemaCatalog.searchPeople(CinemaRole.INDEPENDENT_ARTIST, "Ed Sheeran", CinemaLanguage.ENGLISH).first()
        val edSel = CinemaSelection(language = CinemaLanguage.ENGLISH, independentArtist = ed)
        val shapeOfYou = Song(
            videoId = "ed1",
            title = "Shape of You",
            artist = "Ed Sheeran",
            albumName = "Divide",
            thumbnailUrl = null,
            fromAutoplay = false,
        )
        assertTrue(HelloCinemaMatcher.matchesSelection(shapeOfYou, edSel))
    }

    @Test
    fun `HelloCinemaSessionGate tracks active filter and clears cleanly`() {
        assertNull(HelloCinemaSessionGate.activeSelection.value)
        val sel = CinemaSelection(language = CinemaLanguage.HINDI, category = CinemaMusicCategory.BGM_ONLY)
        HelloCinemaSessionGate.activate(sel)
        assertEquals(sel, HelloCinemaSessionGate.activeSelection.value)
        HelloCinemaSessionGate.clear()
        assertNull(HelloCinemaSessionGate.activeSelection.value)
    }
}
