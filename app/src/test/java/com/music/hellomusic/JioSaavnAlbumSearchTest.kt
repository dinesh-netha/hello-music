package com.music.hellomusic

import com.music.hellomusic.data.jiosaavn.RawAlbumItem
import com.music.hellomusic.data.jiosaavn.RawSongItem
import com.music.hellomusic.data.jiosaavn.decodeSaavnText
import com.music.hellomusic.data.jiosaavn.orderAlbumSongs
import com.music.hellomusic.data.jiosaavn.orderAlbums
import org.junit.Assert.assertEquals
import org.junit.Test

/** Finding a song through the albums when JioSaavn's song search is empty. */
class JioSaavnAlbumSearchTest {

    private fun song(id: String, title: String) = RawSongItem(id = id, title = title)

    @Test
    fun `the song asked for comes ahead of the rest of its album`() {
        val album = listOf(
            song("a", "Sunn Raha Hai"),
            song("b", "Tum Hi Ho (From &quot;Aashiqui 2&quot;)"),
            song("b", "Tum Hi Ho"),
            song("c", "Bhula Dena"),
        )
        assertEquals(listOf("b", "a", "c"), orderAlbumSongs(album, "tum hi ho arijit singh").map { it.id })
    }

    @Test
    fun `a language suffix does not hide the song`() {
        val rows = listOf(song("x", "Lo-fi Mix"), song("h", "Hukum - Tamil"))
        assertEquals("h", orderAlbumSongs(rows, "hukum anirudh ravichander").first().id)
    }

    @Test
    fun `the album the song is on is opened first`() {
        val found = listOf(RawAlbumItem("1", "Tum Hi Ho Covers"), RawAlbumItem("2", "Aashiqui 2"), RawAlbumItem("1", "again"))
        assertEquals(listOf("2", "1"), orderAlbums(found, "Aashiqui 2 (Original Motion Picture Soundtrack)").map { it.id })
        assertEquals(listOf("1", "2"), orderAlbums(found, null).map { it.id })
    }

    @Test
    fun `codes in titles are read`() {
        assertEquals("Rock & \"Roll\"", decodeSaavnText("Rock &amp; &quot;Roll&quot;"))
        assertEquals("&quot;", decodeSaavnText("&amp;quot;"))
    }
}
