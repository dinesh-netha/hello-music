package com.music.hellomusic.ui.tv

import com.music.hellomusic.data.lyrics.LyricLine
import com.music.hellomusic.data.model.Account
import com.music.hellomusic.data.model.ArtistRef
import com.music.hellomusic.data.model.BrowseType
import com.music.hellomusic.data.model.DetailPage
import com.music.hellomusic.data.model.HomeShelf
import com.music.hellomusic.data.model.LibraryPage
import com.music.hellomusic.data.model.LibraryState
import com.music.hellomusic.data.model.SearchResult
import com.music.hellomusic.data.model.ShelfItem
import com.music.hellomusic.data.model.ShelfLayout
import com.music.hellomusic.data.model.Song
import com.music.hellomusic.data.model.TopPick
import com.music.hellomusic.data.model.TopPickKind
import com.music.hellomusic.data.model.TopPickMood
import com.music.hellomusic.data.model.UiState
import com.music.hellomusic.data.model.WatchTarget

/** An invented catalogue: made-up artists and songs, in the shapes the music service returns. */
internal object TestLibrary {
    private val names = listOf(
        "Paper Lanterns", "Harbour Lights", "Slow Orbit", "The Long Way Down to the Sea and Back Again (Extended Night Mix)",
        "Monsoon Letters", "వెన్నెల దారి", "Glass Garden", "Afterimage", "Northbound", "Salt & Honey", "Kite Season",
        "Quiet Engines", "नीली रात", "Copper Sky", "Undertow", "Marigold",
    )
    private val artists = listOf("Ila Venn", "Tidewater Club", "Oru & the Meridian", "Sena Kade", "Low Winter Sun", "Mira Solène")

    val account = Account(name = "Asha Listener", email = "", thumbnailUrl = cover(9))

    fun song(n: Int) = Song(
        videoId = "song$n",
        title = names[n % names.size],
        artist = artists[n % artists.size],
        thumbnailUrl = if (n % 11 == 7) mono(n) else cover(n),
        durationText = "${2 + n % 3}:${(10 + n * 7) % 60}".let { if (it.length == 3) it.replace(":", ":0") else it },
        artistId = "UCartist",
        artists = listOf(ArtistRef(artists[n % artists.size], "UCartist")),
        albumId = "MPREalbum",
        albumName = "Tidal Rooms",
    )

    fun album(n: Int) = ShelfItem(names[(n + 3) % names.size], artists[n % artists.size], cover(20 + n), null, "MPREalbum".takeIf { n == 0 } ?: "MPRE$n")
    fun artist(n: Int) = ShelfItem(artists[n % artists.size], "Artist", cover(4 + n * 5), null, "UC$n")
    fun video(n: Int) = ShelfItem(names[n % names.size] + " (Official Video)", artists[n % artists.size], wide(40 + n), "video$n", null, isVideo = true)
    private fun track(n: Int) = song(n).let { ShelfItem(it.title, it.artist, it.thumbnailUrl, it.videoId, null) }

    val home = listOf(
        HomeShelf("Listen again", (0..11).map { track(it) }, layout = ShelfLayout.LIST),
        HomeShelf("Top Songs", (12..23).map { track(it) }),
        HomeShelf("New Releases", (0..11).map { album(it) }),
        HomeShelf("Trending", (24..35).map { track(it) }),
        HomeShelf("Music Videos", (0..7).map { video(it) }, layout = ShelfLayout.VIDEO),
        HomeShelf("Telugu Hits", (36..47).map { track(it) }),
    )

    val browse = listOf(
        HomeShelf("New Albums & Singles", (10..21).map { album(it) }),
        HomeShelf("Telugu Hits", (36..47).map { track(it) }),
        HomeShelf("Hindi Hits", (48..59).map { track(it) }),
        HomeShelf("English Hits", (60..71).map { track(it) }),
    )
    val videos = listOf(
        HomeShelf("New Music Videos", (8..15).map { video(it) }, layout = ShelfLayout.VIDEO),
        HomeShelf("Telugu Music Videos", (16..23).map { video(it) }, layout = ShelfLayout.VIDEO),
        HomeShelf("Hindi Music Videos", (24..31).map { video(it) }, layout = ShelfLayout.VIDEO),
    )

    val picks = listOf(
        TopPick(TopPickKind.PERSONAL_STATION, subtitle = "Ila Venn, Sena Kade and more", images = listOf(cover(14), cover(3)), watch = WatchTarget("RDsong1")),
        TopPick(TopPickKind.LATEST_RELEASE, title = "Tidal Rooms", subtitle = "Ila Venn", artistName = "Ila Venn", images = listOf(cover(6)), browseId = "MPREalbum"),
        TopPick(TopPickKind.ARTIST_AND_SIMILAR, artistName = "Sena Kade", subtitle = "Low Winter Sun, Mira Solène, Tidewater Club", images = listOf(cover(5)), watch = WatchTarget("RDsong2")),
        TopPick(TopPickKind.MOOD, mood = TopPickMood.CHILL),
        TopPick(TopPickKind.DISCOVERY_STATION, subtitle = "Music you haven’t heard yet", watch = WatchTarget("RDsong3")),
        TopPick(TopPickKind.FEATURED_ARTIST, artistName = "Mira Solène", title = "Mira Solène", subtitle = "Essentials", images = listOf(cover(29)), watch = WatchTarget("RDsong4")),
    )

    val library = LibraryPage(
        likedSongs = (0..30).map { song(it) },
        librarySongs = (5..40).map { song(it) },
        shelves = listOf(
            HomeShelf("Playlists", (30..41).map { album(it).copy(browseId = "VLPL$it") }),
            HomeShelf("Albums", (0..14).map { album(it) }),
            HomeShelf("Artists", (0..9).map { artist(it) }),
        ),
    )

    private fun page(id: String, title: String, subtitle: String, type: BrowseType, songs: List<Song>, art: String) =
        DetailPage(id, title, subtitle, art, UiState.Success(songs), type)

    val album = page("MPREalbum", "Tidal Rooms", "Album • Ila Venn • 2025 • 14 songs • 52 minutes", BrowseType.ALBUM, (0..13).map { song(it).copy(artist = "Ila Venn") }, cover(6)).copy(
        library = LibraryState("OLAK", saved = false),
        description = "A record about distance, written over one winter by the harbour and recorded in a single room.",
        sections = listOf(HomeShelf("You might also like", (3..12).map { album(it) })),
    )
    val playlist = page("VLPL30", "Night Drive", "Playlist • Asha Listener • 2025 • 24 songs", BrowseType.PLAYLIST, (0..23).map { song(it) }, cover(31)).copy(
        library = LibraryState("PL30", saved = true),
        description = "For the last hour of the road.",
    )
    val artist = page("UCartist", "Ila Venn", "Artist", BrowseType.ARTIST, (0..9).map { song(it).copy(artist = "Ila Venn") }, cover(4)).copy(
        monthlyListenerCount = "1.2M monthly listeners",
        description = "Ila Venn writes slow songs about water, distance and the long way home.",
        sections = listOf(
            HomeShelf("Albums", (0..7).map { album(it).copy(subtitle = "${2025 - it}") }),
            HomeShelf("Singles & EPs", (8..15).map { album(it).copy(subtitle = "Single • 2025") }),
            HomeShelf("Videos", (0..6).map { video(it) }, layout = ShelfLayout.VIDEO),
            HomeShelf("Featured on", (30..35).map { album(it).copy(browseId = "VLPL$it") }),
            HomeShelf("Fans might also like", (1..7).map { artist(it) }),
        ),
    )
    val pages = listOf(playlist, artist, album)

    val lyrics = listOf(
        "Down where the lanterns learn to swim", "I left a letter for the tide", "It came back folded, softer at the rim",
        "With all the ink run to one side", "", "So hold the harbour in your hands", "And count the boats until they glow",
        "We never made it to the land", "But we were never told to row", "Slow orbit, slow orbit home", "Slow orbit, slow orbit home",
    ).mapIndexed { i, text -> LyricLine(timeMs = i * 6_000L, text = text) }

    val results: List<SearchResult> = (0..11).map { SearchResult.Track(song(it)) }
}
