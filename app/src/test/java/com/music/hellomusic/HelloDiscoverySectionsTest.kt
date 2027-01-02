package com.music.hellomusic

import com.music.hellomusic.data.flow.DiscoverySectionKind
import com.music.hellomusic.data.flow.HelloDiscoverySections
import com.music.hellomusic.data.flow.TimeOfDayBucket
import org.junit.Assert.assertTrue
import org.junit.Test

class HelloDiscoverySectionsTest {

    @Test
    fun `builds personalized discovery sections with explanations and language grounding`() {
        val sections = HelloDiscoverySections.buildSections(
            preferredLanguages = setOf("Telugu", "Hindi"),
            favoriteArtists = listOf("Anirudh Ravichander"),
            mostPlayedTrackTitle = "Fear Song",
            mostPlayedArtist = "Anirudh Ravichander",
            timeOfDay = TimeOfDayBucket.MORNING,
        )

        assertTrue(sections.any { it.kind == DiscoverySectionKind.MADE_FOR_YOU && it.explanation.contains("Telugu") })
        assertTrue(sections.any { it.kind == DiscoverySectionKind.BECAUSE_YOU_PLAYED && it.title.contains("Fear Song") })
        assertTrue(sections.any { it.kind == DiscoverySectionKind.MORNING_MIX })
        assertTrue(sections.any { it.kind == DiscoverySectionKind.SIMILAR_ARTISTS && it.explanation.contains("Anirudh") })
    }
}
