package com.music.hellomusic.playback

import com.music.hellomusic.data.model.Song
import com.music.hellomusic.data.settings.AudioQuality
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.nio.ByteBuffer

class LocalFlacIndexTest {
    private val track = Song("abc_DEf-123", "Sky Line", "Arun", null, "3:00", albumName = "Dawn")
    private val file = track.copy(videoId = "content://media/1", localUri = "content://media/1")
    private val cd = LocalFlacIndex.Entry(file, FlacInfo(44_100, 180_300))
    private val index = LocalFlacIndex(listOf(cd))

    @Test
    fun `checks the FLAC header and uses the actual sample count`() {
        val header = ByteBuffer.allocate(42).apply {
            putInt(0x664C6143)
            putInt(Int.MIN_VALUE or 34)
            putLong(18, (96_000L shl 44) or (1L shl 41) or (23L shl 36) or 17_280_000L)
        }.array()
        assertEquals(FlacInfo(96_000, 180_000), FlacInfo.read(header.inputStream()))
        assertNull(FlacInfo.read(header.copyOf(41).inputStream()))
        assertNull(FlacInfo.read(ByteArray(42).inputStream()))
        header[7] = 12
        assertNull(FlacInfo.read(header.inputStream()))
    }

    @Test
    fun `a matching file plays only within the selected tier`() {
        assertEquals(file.localUri, index.match(track.copy(title = "sky   line"), AudioQuality.LOSSLESS))
        assertNull(index.match(track, AudioQuality.HIGH))
        assertNull(index.match(track, AudioQuality.LOW))
        val hi = LocalFlacIndex(listOf(cd.copy(info = FlacInfo(96_000, 180_000))))
        assertNull(hi.match(track, AudioQuality.LOSSLESS))
        assertEquals(file.localUri, hi.match(track, AudioQuality.HI_RES_LOSSLESS))
    }

    @Test
    fun `wrong versions and missing evidence stay on the original route`() {
        for (other in listOf(
            track.copy(title = "Sky Line (Live)"), track.copy(artist = "Other"),
            track.copy(albumName = "Midnight"), track.copy(artist = ""),
            track.copy(durationText = null), track.copy(durationText = "3:04"),
            track.copy(isVideo = true), track.copy(isVideoOrigin = true),
            track.copy(videoId = "src:example:123"), file,
        )) assertNull(index.match(other, AudioQuality.LOSSLESS))
    }

    @Test
    fun `ties do not silently replace a track`() {
        val another = cd.copy(song = file.copy(localUri = "content://media/2"))
        assertNull(LocalFlacIndex(listOf(cd, another)).match(track, AudioQuality.LOSSLESS))
    }
}
