package com.music.hellomusic.ui.components

import androidx.compose.runtime.BroadcastFrameClock
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The sheet's motion, stepped a frame at a time on a clock of the test's own. */
class BottomRiseSheetTest {
    private val clock = BroadcastFrameClock()
    private val scope = CoroutineScope(Dispatchers.Unconfined + SupervisorJob() + clock)
    private var dismissed = 0
    private val motion = BottomRiseMotion(scope).apply {
        sheetHeight = HEIGHT
        flingThreshold = 2000f
        onDismiss = { dismissed++ }
    }
    private var nowMs = 0L

    /** Runs frames at 120 Hz until [job] ends, and returns the sheet's offset on each, with how long it took. */
    private fun record(job: Job): Pair<List<Int>, Long> {
        val offsets = mutableListOf(motion.offsetPx(HEIGHT))
        val start = nowMs
        while (job.isActive && nowMs - start < 3000) {
            nowMs += 8
            clock.sendFrame(nowMs * 1_000_000)
            offsets += motion.offsetPx(HEIGHT)
        }
        assertFalse("still moving after 3 s", job.isActive)
        return offsets to nowMs - start
    }

    private fun open() = record(scope.launch { motion.open() })
    private fun close() = record(scope.launch { motion.close() })

    @Test
    fun `starts exactly its own height below the edge, undimmed`() {
        assertEquals(HEIGHT, motion.offsetPx(HEIGHT))
        assertEquals(0f, motion.scrimAlpha(), 0f)
    }

    @Test
    fun `opens in 320 to 400 ms and barely passes its place`() {
        val (offsets, _) = open()
        val arrived = offsets.indexOfFirst { it <= HEIGHT / 100 } * 8
        val settled = offsets.indexOfLast { kotlin.math.abs(it) > 3 } * 8
        assertTrue("within 1% at $arrived ms", arrived in 240..340)
        assertTrue("at rest by $settled ms", settled in 280..400)
        assertTrue("rose ${-offsets.min()} px past", offsets.min() in -HEIGHT / 100..0)
        assertEquals(0, offsets.last())
        assertEquals(SCRIM_ALPHA, motion.scrimAlpha(), 0.001f)
    }

    @Test
    fun `never jumps on the way up`() {
        val (offsets, _) = open()
        offsets.zipWithNext { a, b -> assertTrue("$a to $b", kotlin.math.abs(a - b) < HEIGHT / 12) }
    }

    @Test
    fun `closes in 220 to 300 ms, always downwards, wholly off the screen`() {
        open()
        val (offsets, took) = close()
        assertTrue("$took ms", took in 220..300)
        offsets.zipWithNext { a, b -> assertTrue("$a to $b", b >= a) }
        assertEquals(HEIGHT, offsets.last())
        assertEquals(0f, motion.scrimAlpha(), 0f)
    }

    @Test
    fun `follows the finger down and never above its place`() {
        open()
        motion.dragBy(200f)
        assertEquals(200, motion.offsetPx(HEIGHT))
        motion.dragBy(-500f)
        assertEquals(0, motion.offsetPx(HEIGHT))
    }

    @Test
    fun `a short pull goes back`() {
        open()
        motion.dragBy(150f)
        motion.release(0f)
        repeat(100) { nowMs += 8; clock.sendFrame(nowMs * 1_000_000) }
        assertEquals(0, dismissed)
        assertEquals(0, motion.offsetPx(HEIGHT))
    }

    @Test
    fun `a long pull or a flick closes, a flick upwards does not`() {
        open()
        motion.dragBy(HEIGHT * 0.4f)
        motion.release(0f)
        assertEquals(1, dismissed)
        assertTrue(dismisses(hidden = 0.05f, velocity = 2500f, flingThreshold = 2000f))
        assertFalse(dismisses(hidden = 0.6f, velocity = -2500f, flingThreshold = 2000f))
    }

    @Test
    fun `a thrown sheet leaves faster than a tapped one`() {
        open()
        motion.dragBy(400f)
        motion.release(9000f)
        val (_, took) = close()
        assertTrue("$took ms", took < CLOSE_MS * 2 / 3)
    }

    @Test
    fun `a finger can take the sheet over while it is still rising`() {
        val rising = scope.launch { motion.open() }
        repeat(10) { nowMs += 8; clock.sendFrame(nowMs * 1_000_000) }
        val held = motion.offsetPx(HEIGHT)
        motion.dragBy(100f)
        nowMs += 8; clock.sendFrame(nowMs * 1_000_000)
        assertFalse(rising.isActive)
        assertEquals((held + 100).toFloat(), motion.offsetPx(HEIGHT).toFloat(), 1f)
    }

    @Test
    fun `nothing holds up a sheet that is leaving`() {
        open()
        val leaving = scope.launch { motion.close() }
        nowMs += 8; clock.sendFrame(nowMs * 1_000_000)
        assertEquals(0f, motion.dragBy(-300f), 0f)
        record(leaving)
        assertEquals(HEIGHT, motion.offsetPx(HEIGHT))
    }

    @Test
    fun `a list pulled past its top moves the sheet, its leftover fling does not`() {
        open()
        val pull = Offset(0f, 120f)
        assertEquals(pull, motion.nestedScroll.onPostScroll(Offset.Zero, pull, NestedScrollSource.UserInput))
        assertEquals(120, motion.offsetPx(HEIGHT))
        // Back up again before the list scrolls.
        val taken = motion.nestedScroll.onPreScroll(Offset(0f, -200f), NestedScrollSource.UserInput)
        assertEquals(-120f, taken.y, 0.01f)
        motion.nestedScroll.onPostScroll(Offset.Zero, pull, NestedScrollSource.SideEffect)
        assertEquals(0, motion.offsetPx(HEIGHT))
    }

    @Test
    fun `reduced motion fades in place and does not travel`() {
        motion.reduceMotion = true
        val (offsets, took) = open()
        assertTrue(offsets.drop(1).all { it == 0 })
        assertTrue("$took ms", took <= 170)
        assertEquals(1f, motion.fade, 0f)
        close()
        assertEquals(HEIGHT, motion.offsetPx(HEIGHT))
    }

    private companion object {
        const val HEIGHT = 1700
    }
}
