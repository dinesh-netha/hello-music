package com.music.hellomusic

import com.music.hellomusic.data.flow.HelloScene
import com.music.hellomusic.data.flow.NaturalLanguageSearch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NaturalLanguageSearchTest {

    @Test
    fun `direct track or artist queries pass through untouched`() {
        val direct = NaturalLanguageSearch.parse("Shape of You")
        assertFalse(direct.isNaturalLanguage)
        assertEquals("Shape of You", direct.effectiveQuery)
    }

    @Test
    fun `parses workout language query into high-signal terms`() {
        val parsed = NaturalLanguageSearch.parse("Play energetic Telugu songs for my workout.")
        assertTrue(parsed.isNaturalLanguage)
        assertEquals("Telugu", parsed.detectedLanguage)
        assertEquals(HelloScene.WORKOUT, parsed.detectedScene)
        assertTrue(parsed.effectiveQuery.contains("Telugu"))
        assertTrue(parsed.effectiveQuery.contains("workout"))
    }

    @Test
    fun `parses composer and decade hints`() {
        val composer = NaturalLanguageSearch.parse("Find romantic songs composed by Anirudh.")
        assertTrue(composer.isNaturalLanguage)
        assertEquals(HelloScene.ROMANTIC, composer.detectedScene)
        assertEquals("Anirudh Ravichander", composer.artistHint)

        val decade = NaturalLanguageSearch.parse("Play relaxing Hindi songs from the 2000s.")
        assertTrue(decade.isNaturalLanguage)
        assertEquals("Hindi", decade.detectedLanguage)
        assertEquals(HelloScene.RELAX, decade.detectedScene)
        assertEquals("2000s", decade.decadeHint)
    }

    @Test
    fun `tolerates typos, expands composer aliases, and resolves most-played similarity`() {
        val typo = NaturalLanguageSearch.parse("Play telgu romntic songs")
        assertTrue(typo.isNaturalLanguage)
        assertEquals("Telugu", typo.detectedLanguage)
        assertEquals(HelloScene.ROMANTIC, typo.detectedScene)

        val alias = NaturalLanguageSearch.parse("ARR")
        assertEquals("A.R. Rahman", alias.effectiveQuery)

        val similar = NaturalLanguageSearch.parse(
            "Find songs similar to my most-played track.",
            mostPlayedTitle = "Naatu Naatu",
            mostPlayedArtist = "M.M. Keeravaani",
        )
        assertTrue(similar.isNaturalLanguage)
        assertTrue(similar.effectiveQuery.contains("Naatu Naatu"))
    }
}
