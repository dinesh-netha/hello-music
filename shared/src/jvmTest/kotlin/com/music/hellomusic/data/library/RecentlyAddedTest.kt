package com.music.hellomusic.data.library

import com.music.hellomusic.data.model.ShelfItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class RecentlyAddedTest {
    private fun card(source: RecentSource, id: String) =
        RecentItem(ShelfItem(id, "", null, null, id), source)

    private fun List<RecentItem>.ids() = map { it.item.browseId }

    private val playlists = listOf("p1", "p2").map { card(RecentSource.PLAYLIST, it) }
    private val albums = listOf("a1", "a2", "a3").map { card(RecentSource.ALBUM, it) }

    @Test
    fun `the first look keeps each feed's order and mixes them`() {
        val items = playlists + albums
        val seen = RecentlyAdded.stamp(items, emptyMap(), now = 100)
        assertEquals(listOf("p1", "a1", "p2", "a2", "a3"), RecentlyAdded.arrange(items, seen).ids())
    }

    @Test
    fun `what turns up later leads, newest first`() {
        val first = RecentlyAdded.stamp(playlists + albums, emptyMap(), now = 100)
        val withAlbum = playlists + card(RecentSource.ALBUM, "new-album") + albums
        val second = RecentlyAdded.stamp(withAlbum, first, now = 200)
        val withBoth = listOf(card(RecentSource.PLAYLIST, "new-playlist")) + withAlbum
        val third = RecentlyAdded.stamp(withBoth, second, now = 300)
        assertEquals(listOf("new-playlist", "new-album", "p1", "a1"), RecentlyAdded.arrange(withBoth, third).ids().take(4))
    }

    @Test
    fun `a feed that failed at first does not arrive as all new`() {
        val first = RecentlyAdded.stamp(playlists, emptyMap(), now = 100)
        val second = RecentlyAdded.stamp(playlists + albums, first, now = 200)
        assertEquals(listOf("p1", "a1", "p2", "a2", "a3"), RecentlyAdded.arrange(playlists + albums, second).ids())
    }

    @Test
    fun `a feed missing once does not come back as new`() {
        val first = RecentlyAdded.stamp(playlists + albums, emptyMap(), now = 100)
        val without = RecentlyAdded.stamp(playlists, first, now = 200)
        assertSame(first, without)
        assertSame(first, RecentlyAdded.stamp(playlists + albums, without, now = 300))
    }

    @Test
    fun `old songs are capped but a new one always shows`() {
        val songs = List(50) { card(RecentSource.SONG, "s$it") }
        val first = RecentlyAdded.stamp(songs, emptyMap(), now = 100)
        assertEquals(RecentlyAdded.MAX_UNDATED_SONGS, RecentlyAdded.arrange(songs, first).size)
        val more = songs + card(RecentSource.SONG, "fresh")
        val second = RecentlyAdded.stamp(more, first, now = 200)
        assertEquals("fresh", RecentlyAdded.arrange(more, second).first().item.browseId)
    }

    @Test
    fun `nothing at all is an empty grid`() {
        assertEquals(emptyList<RecentItem>(), RecentlyAdded.arrange(emptyList(), emptyMap()))
    }

    @Test
    fun `the same card twice is drawn once`() {
        assertEquals(1, RecentlyAdded.arrange(listOf(albums[0], albums[0]), emptyMap()).size)
    }
}
