package com.music.hellomusic.data.model

/**
 * The shelves Home puts ahead of everything else, in the order they appear.
 * Top Picks for You and Find Your Mood come before all of them, but are not
 * shelves of the feed — see [homeSections]. [OTHER] is every shelf without a
 * place of its own, kept in the feed's order.
 */
enum class HomeSectionKind { RECENTS, COMMUNITY, COVERS_AND_REMIXES, FORGOTTEN_FAVORITES, OTHER }

/** One section of Home, top to bottom. */
sealed interface HomeSection {
    data object TopPicks : HomeSection
    data object FindYourMood : HomeSection

    /** [key] names the shelf by what it is, never by its position, so the list holds still as others arrive. */
    data class Shelf(val shelf: HomeShelf, val kind: HomeSectionKind, val key: String) : HomeSection
}

/**
 * Home's sections in their one fixed order: Top Picks for You, Find Your Mood,
 * Recents, From the community, Covers and remixes, Forgotten favorites, then
 * the rest as the feed has them. A section with nothing in it is left out and
 * the others keep their places.
 */
fun homeSections(
    shelves: List<HomeShelf>,
    showTopPicks: Boolean,
    showMoods: Boolean,
): List<HomeSection> = buildList {
    if (showTopPicks) add(HomeSection.TopPicks)
    if (showMoods) add(HomeSection.FindYourMood)
    val seen = HashMap<String, Int>()
    shelves.inHomeOrder().forEach { shelf ->
        val title = shelf.titleKey()
        val copy = (seen[title] ?: 0) + 1
        seen[title] = copy
        add(HomeSection.Shelf(shelf, homeSectionKindOf(shelf), if (copy == 1) "shelf:$title" else "shelf:$title#$copy"))
    }
}

/** These shelves in Home's order, without the empty ones. The sort is stable, so the rest keep theirs. */
fun List<HomeShelf>.inHomeOrder(): List<HomeShelf> =
    filter { it.items.isNotEmpty() }.sortedBy { homeSectionKindOf(it).ordinal }

/**
 * Which section [shelf] is. YouTube Music names its shelves in the listener's
 * language and sends no id with them, so the words of the title are all there
 * is to go on.
 */
fun homeSectionKindOf(shelf: HomeShelf): HomeSectionKind {
    val title = shelf.titleKey()
    fun has(words: List<String>) = words.any { it in title }
    return when {
        title in RECENTS -> HomeSectionKind.RECENTS
        has(COVER_WORDS) && has(REMIX_WORDS) -> HomeSectionKind.COVERS_AND_REMIXES
        title in FORGOTTEN -> HomeSectionKind.FORGOTTEN_FAVORITES
        // "Trending community playlists" is a chart, and a shelf of its own.
        has(COMMUNITY_WORDS) && !has(PLAYLIST_WORDS) -> HomeSectionKind.COMMUNITY
        else -> HomeSectionKind.OTHER
    }
}

internal fun HomeShelf.titleKey(): String =
    title.trim().lowercase().replace('\u2019', '\'').replace(WHITESPACE, " ")

private val WHITESPACE = Regex("\\s+")

private val RECENTS = setOf("recents", "recently played")

private val FORGOTTEN = setOf(
    "forgotten favorites", "forgotten favourites",
    "vergessene favoriten", "favoritos olvidados", "favoris oubliés", "מועדפים שנשכחו",
    "पुराने पसंदीदा", "favorit terlupakan", "favorit yang terlupakan", "preferiti dimenticati",
    "よく聴いたお気に入りの曲", "잊고 있던 좋은 음악", "zapomniane ulubione",
    "favoritas esquecidas", "favoritos esquecidos", "забытые любимые треки",
    "unutulmuş favoriler", "giai điệu quen thuộc", "被遺忘的最愛", "被遗忘的最爱",
)

private val COVER_WORDS = listOf(
    "cover", "reprise", "versiones", "versões", "кавер", "カバー", "커버", "翻唱", "कवर", "קאבר", "คัฟเวอร์",
)

private val REMIX_WORDS = listOf(
    "remix", "remiks", "ремикс", "リミックス", "리믹스", "混音", "重混", "रीमिक्स", "רמיקס", "รีมิกซ์", "phối lại",
)

private val COMMUNITY_WORDS = listOf(
    "community", "communauté", "comunidad", "comunità", "komunitas", "społeczno", "сообществ",
    "topluluk", "cộng đồng", "コミュニティ", "커뮤니티", "社群", "社区", "社區", "कम्युनिटी", "समुदाय", "קהילה", "ชุมชน",
)

private val PLAYLIST_WORDS = listOf(
    "playlist", "listas", "плейлист", "再生リスト", "재생목록", "播放列表", "播放清單", "प्लेलिस्ट",
    "פלייליסט", "çalma list", "danh sách phát", "เพลย์ลิสต์",
)

/**
 * Where a batch of shelves came from. Home is filled by several requests at
 * once; each batch keeps the place of the request that asked for it, so the
 * page reads the same whichever answer lands first.
 */
data class HomeFeedSlot(val group: Int, val index: Int) : Comparable<HomeFeedSlot> {
    override fun compareTo(other: HomeFeedSlot): Int =
        compareValuesBy(this, other, HomeFeedSlot::group, HomeFeedSlot::index)

    companion object {
        /** The listening history. */
        val Recents = HomeFeedSlot(0, 0)

        /** A Hello Flow or language shelf. */
        fun flow(index: Int) = HomeFeedSlot(1, index)

        /** The first page of YouTube Music's own Home. */
        val Core = HomeFeedSlot(2, 0)

        /** New releases and Explore. */
        fun supplement(index: Int) = HomeFeedSlot(3, index)

        /** A further page of Home. */
        fun page(index: Int) = HomeFeedSlot(PAGES, index)

        internal const val PAGES = 4
    }
}

/** Home's feed, put together from the batches its requests answer with. Not thread-safe. */
class HomeFeedAssembler {
    private val batches = HashMap<HomeFeedSlot, List<HomeShelf>>()
    private var pages = 0

    fun clear() {
        batches.clear()
        pages = 0
    }

    /** Files [shelves] under [slot], in place of whatever that request answered before. */
    fun put(slot: HomeFeedSlot, shelves: List<HomeShelf>) {
        batches[slot] = shelves
    }

    fun addPage(shelves: List<HomeShelf>) = put(HomeFeedSlot.page(pages++), shelves)

    /** A refreshed Home: its first page and the ones read after it, leaving the other requests' shelves. */
    fun replaceHome(core: List<HomeShelf>, further: List<List<HomeShelf>>) {
        batches.keys.removeAll { it.group == HomeFeedSlot.PAGES }
        pages = 0
        put(HomeFeedSlot.Core, core)
        further.forEach(::addPage)
    }

    /** Every shelf once, in Home's order. */
    fun shelves(): List<HomeShelf> {
        val history = batches[HomeFeedSlot.Recents].orEmpty().any { it.items.isNotEmpty() }
        val titles = HashSet<String>()
        return batches.entries.sortedBy { it.key }
            .flatMap { (slot, shelves) ->
                // YouTube's Home can carry its own, staler "Recently played".
                if (!history || slot == HomeFeedSlot.Recents) shelves
                else shelves.filterNot { homeSectionKindOf(it) == HomeSectionKind.RECENTS }
            }
            .inHomeOrder()
            .filter { titles.add(it.titleKey()) }
            .withoutRepeatsOf(emptyList())
    }

    /** Whether a shelf with a place of its own, which only later pages of Home may hold, is still missing. */
    fun missesPlacedShelf(): Boolean {
        val have = batches.values.flatten().mapTo(HashSet(), ::homeSectionKindOf)
        return PLACED.any { it !in have }
    }

    private companion object {
        val PLACED = listOf(
            HomeSectionKind.COMMUNITY,
            HomeSectionKind.COVERS_AND_REMIXES,
            HomeSectionKind.FORGOTTEN_FAVORITES,
        )
    }
}
