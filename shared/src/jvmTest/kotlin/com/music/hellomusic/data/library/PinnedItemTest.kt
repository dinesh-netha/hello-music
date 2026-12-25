package com.music.hellomusic.data.library

import com.music.hellomusic.data.model.ShelfItem
import com.music.hellomusic.data.model.Song
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PinnedItemTest {
    private fun pin(id: String, kind: PinKind = PinKind.PLAYLIST, title: String = id) = PinnedItem(kind, id, title)

    @Test
    fun `every kind survives being stored`() {
        val pins = PinKind.entries.map { PinnedItem(it, "id-$it", "Título, \"${it.name}\"", "ఆర్టిస్ట్", "https://a/b?c=1,2") }
        assertEquals(pins, PinCodec.decode(PinCodec.encode(pins)))
    }

    @Test
    fun `a damaged record is no pins rather than a crash`() {
        assertEquals(emptyList<PinnedItem>(), PinCodec.decode("VL1,VL2"))
        assertEquals(emptyList<PinnedItem>(), PinCodec.decode(""))
    }

    @Test
    fun `toggling adds at the end and removes again`() {
        val one = listOf(pin("a")).withToggled(pin("b"))!!
        assertEquals(listOf("a", "b"), one.map { it.id })
        assertEquals(listOf("b"), one.withToggled(pin("a"))!!.map { it.id })
    }

    @Test
    fun `a full row refuses a new pin but still gives one up`() {
        val full = List(MAX_PINS) { pin("p$it") }
        assertNull(full.withToggled(pin("extra")))
        assertEquals(MAX_PINS - 1, full.withToggled(pin("p0"))!!.size)
    }

    @Test
    fun `moving keeps every pin`() {
        val pins = listOf("a", "b", "c", "d").map { pin(it) }
        assertEquals(listOf("b", "c", "a", "d"), pins.withMoved(0, 2).map { it.id })
        assertEquals(listOf("d", "a", "b", "c"), pins.withMoved(3, 0).map { it.id })
        assertEquals(pins, pins.withMoved(1, 9))
    }

    @Test
    fun `an old pin takes its name and cover from the library`() {
        val card = ShelfItem("Road Trip", "Playlist", "https://cover", null, "VL1")
        val filled = listOf(pin("VL1", title = ""), pin("VL2", title = "")).withDetailsFrom(listOf(card))
        assertEquals("Road Trip", filled[0].title)
        assertEquals("https://cover", filled[0].thumbnailUrl)
        assertEquals("", filled[1].title)
    }

    @Test
    fun `a pinned device file still plays from its file`() {
        val song = Song("local:7", "Tape", "Me", null, localUri = "content://media/7")
        assertEquals("content://media/7", PinnedItem.of(song).toSong().localUri)
    }
}
