package com.music.hellomusic.data.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class HomeSectionsTest {

    private fun shelf(title: String, vararg ids: String = arrayOf(title)) =
        HomeShelf(title, ids.map { ShelfItem(it, "", null, videoId = it, browseId = null) })

    private fun albums(title: String, vararg ids: String) =
        HomeShelf(title, ids.map { ShelfItem(it, "", null, videoId = null, browseId = it) })

    private fun names(sections: List<HomeSection>) = sections.map {
        when (it) {
            HomeSection.TopPicks -> "Top Picks for You"
            HomeSection.FindYourMood -> "Find Your Mood"
            is HomeSection.Shelf -> it.shelf.title
        }
    }

    private val recents = shelf("Recents")
    private val core = listOf(shelf("Quick picks"), shelf("Forgotten favorites"), shelf("Listen again"))
    private val page2 = listOf(shelf("Charts"), shelf("Covers and remixes"))
    private val page3 = listOf(shelf("From the community"), shelf("Trending community playlists"))
    private val releases = listOf(albums("Albums & singles", "a1", "a2"))
    private val explore = listOf(shelf("New music videos"))

    private val expected = listOf(
        "Top Picks for You", "Find Your Mood", "Recents", "From the community", "Covers and remixes",
        "Forgotten favorites", "Telugu Hits", "Quick picks", "Listen again", "Albums & singles",
        "New music videos", "Charts", "Trending community playlists",
    )

    private fun requests(): List<Pair<HomeFeedSlot, List<HomeShelf>>> = listOf(
        HomeFeedSlot.Recents to listOf(recents),
        HomeFeedSlot.flow(0) to listOf(shelf("Telugu Hits")),
        HomeFeedSlot.Core to core,
        HomeFeedSlot.supplement(0) to releases,
        HomeFeedSlot.supplement(1) to explore,
        HomeFeedSlot.page(0) to page2,
        HomeFeedSlot.page(1) to page3,
    )

    private fun <T> permutations(items: List<T>): Sequence<List<T>> = sequence {
        if (items.isEmpty()) yield(emptyList())
        items.forEachIndexed { i, item ->
            permutations(items.filterIndexed { j, _ -> j != i }).forEach { yield(listOf(item) + it) }
        }
    }

    @Test
    fun theOrderIsTheSameWhicheverRequestAnswersFirst() {
        permutations(requests()).forEach { arrivals ->
            val feed = HomeFeedAssembler()
            arrivals.forEach { (slot, shelves) -> feed.put(slot, shelves) }
            assertEquals(expected, names(homeSections(feed.shelves(), showTopPicks = true, showMoods = true)))
        }
    }

    @Test
    fun everyStepOfLoadingKeepsTheOrder() {
        val feed = HomeFeedAssembler()
        requests().reversed().forEach { (slot, shelves) ->
            feed.put(slot, shelves)
            val shown = names(homeSections(feed.shelves(), showTopPicks = true, showMoods = true))
            assertEquals(expected.filter { it in shown }, shown)
        }
    }

    @Test
    fun aRefreshOrAnotherSignInGivesTheSameOrder() {
        val feed = HomeFeedAssembler()
        requests().forEach { (slot, shelves) -> feed.put(slot, shelves) }
        feed.replaceHome(core, listOf(page2, page3))
        assertEquals(expected, names(homeSections(feed.shelves(), true, true)))

        feed.clear()
        assertTrue(feed.shelves().isEmpty())
        requests().reversed().forEach { (slot, shelves) -> feed.put(slot, shelves) }
        assertEquals(expected, names(homeSections(feed.shelves(), true, true)))
    }

    @Test
    fun emptyAndMissingSectionsLeaveTheRestInPlace() {
        val shelves = listOf(shelf("Quick picks"), HomeShelf("From the community", emptyList()), shelf("Forgotten favorites"), recents)
        assertEquals(
            listOf("Find Your Mood", "Recents", "Forgotten favorites", "Quick picks"),
            names(homeSections(shelves, showTopPicks = false, showMoods = true)),
        )
    }

    @Test
    fun noSectionAppearsTwice() {
        val feed = HomeFeedAssembler()
        feed.put(HomeFeedSlot.Recents, listOf(recents))
        feed.put(HomeFeedSlot.Core, listOf(shelf("Recently played"), shelf("Quick picks"), shelf("quick  picks"), albums("New albums", "a2", "a1")))
        feed.put(HomeFeedSlot.supplement(0), releases)
        val shown = names(homeSections(feed.shelves(), false, false))
        assertEquals(listOf("Recents", "Quick picks", "New albums"), shown)
    }

    @Test
    fun aShelfKeepsItsKeyAsOthersArriveAboveIt() {
        fun keyOf(title: String, shelves: List<HomeShelf>) =
            homeSections(shelves, true, true).filterIsInstance<HomeSection.Shelf>().single { it.shelf.title == title }.key
        assertEquals(keyOf("Quick picks", core), keyOf("Quick picks", page3 + page2 + core + recents))
        val keys = homeSections(listOf(shelf("Mix"), shelf("Mix")), true, true).filterIsInstance<HomeSection.Shelf>().map { it.key }
        assertEquals(2, keys.toSet().size)
    }

    @Test
    fun placedShelvesAreKnownInOtherLanguages() {
        fun kind(title: String) = homeSectionKindOf(shelf(title))
        listOf("From the community", "Aus der Community", "De la comunidad", "De la communauté", "コミュニティより", "커뮤니티 제공", "कम्युनिटी से", "Từ cộng đồng", "來自社群")
            .forEach { assertEquals(HomeSectionKind.COMMUNITY, kind(it), it) }
        listOf("Covers and remixes", "COVERS & REMIXES", "Cover und Remixe", "Reprises et remix", "カバーとリミックス", "कवर और रीमिक्स", "Каверы и ремиксы")
            .forEach { assertEquals(HomeSectionKind.COVERS_AND_REMIXES, kind(it), it) }
        listOf("Forgotten Favorites", "Forgotten favourites", "Vergessene Favoriten", "Giai điệu quen thuộc", "पुराने पसंदीदा")
            .forEach { assertEquals(HomeSectionKind.FORGOTTEN_FAVORITES, kind(it), it) }
        listOf("Trending community playlists", "Remixes", "Listas populares de la comunidad", "急上昇のコミュニティ再生リスト", "Quick picks")
            .forEach { assertEquals(HomeSectionKind.OTHER, kind(it), it) }
    }

    @Test
    fun furtherPagesAreWantedUntilEveryPlacedShelfIsIn() {
        val feed = HomeFeedAssembler()
        feed.put(HomeFeedSlot.Core, core)
        assertTrue(feed.missesPlacedShelf())
        feed.addPage(page2)
        assertTrue(feed.missesPlacedShelf())
        feed.addPage(page3)
        assertFalse(feed.missesPlacedShelf())
    }
}
