package com.music.hellomusic.ui.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SmartGesturePolicyTest {

    @Test
    fun `classifyVideoDoubleTap separates left center and right zones`() {
        assertEquals(VideoSeekZone.REWIND_10S, SmartGesturePolicy.classifyVideoDoubleTap(100f, 1000f))
        assertEquals(VideoSeekZone.CENTER_NONE, SmartGesturePolicy.classifyVideoDoubleTap(500f, 1000f))
        assertEquals(VideoSeekZone.FORWARD_10S, SmartGesturePolicy.classifyVideoDoubleTap(900f, 1000f))
    }

    @Test
    fun `computeVideoSeekTargetMs clamps to 0 and duration`() {
        assertEquals(0L, SmartGesturePolicy.computeVideoSeekTargetMs(4_000L, 60_000L, VideoSeekZone.REWIND_10S))
        assertEquals(60_000L, SmartGesturePolicy.computeVideoSeekTargetMs(55_000L, 60_000L, VideoSeekZone.FORWARD_10S))
        assertNull(SmartGesturePolicy.computeVideoSeekTargetMs(20_000L, 60_000L, VideoSeekZone.CENTER_NONE))
    }
}
