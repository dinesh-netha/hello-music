package com.music.hellomusic.data.listentogether

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Whether devices with different delays end up at the same millisecond, and stay there quietly. */
class PartyPaceTest {

    /**
     * A phone in a party. Its player needs [seekCostMs] to come back from a
     * seek, may ignore speed, and is read every tick as [PartySync] reads it.
     */
    private class Phone(
        var driftMs: Double,
        val seekCostMs: Long = 0,
        val obeysSpeed: Boolean = true,
        val clockErrorMs: Long = 0,
    ) {
        val pace = PartyPace()
        var now = 0L
        var seeks = 0
        var speedChanges = 0
        private var speed = 1f

        fun run(ms: Long): Phone {
            val end = now + ms
            while (now < end) {
                now += TICK
                if (obeysSpeed) driftMs += TICK * (speed - 1.0)
                when (val step = pace.step(driftMs.toLong() - clockErrorMs, now)) {
                    is PartyPace.Step.Play -> if (step.speed != speed) { speed = step.speed; speedChanges++ }
                    PartyPace.Step.Seek -> {
                        seeks++
                        driftMs = (pace.seekTargetMs(1_000_000) - 1_000_000 - seekCostMs + clockErrorMs).toDouble()
                        pace.onSeek(now)
                        speed = 1f
                    }
                }
            }
            return this
        }
    }

    @Test
    fun `two phones that joined with different delays end up together`() {
        val quick = Phone(driftMs = -90.0, seekCostMs = 60).run(30_000)
        val slow = Phone(driftMs = -900.0, seekCostMs = 350).run(30_000)
        assertTrue(abs(quick.driftMs - slow.driftMs) <= 45, "apart by ${quick.driftMs - slow.driftMs}")
    }

    @Test
    fun `a gap the old limit left alone is closed without a seek`() {
        val phone = Phone(driftMs = -350.0).run(20_000)
        assertTrue(abs(phone.driftMs) <= 45, "${phone.driftMs}")
        assertEquals(0, phone.seeks)
        assertEquals(2, phone.speedChanges)
    }

    @Test
    fun `a phone in step is never touched`() {
        val phone = Phone(driftMs = 30.0).run(120_000)
        assertEquals(0, phone.seeks)
        assertEquals(0, phone.speedChanges)
    }

    @Test
    fun `a slow seek is aimed ahead the next time instead of repeating forever`() {
        // The loop once measured: 1402 ms late after every seek, corrected by another.
        val phone = Phone(driftMs = -5_000.0, seekCostMs = 1_402).run(60_000)
        assertTrue(abs(phone.driftMs) <= 45, "${phone.driftMs}")
        assertTrue(phone.seeks <= 2, "${phone.seeks} seeks")
    }

    @Test
    fun `an output that ignores speed is put right by one seek`() {
        val phone = Phone(driftMs = -300.0, obeysSpeed = false).run(60_000)
        assertEquals(1, phone.seeks)
        assertTrue(abs(phone.driftMs) <= 45, "${phone.driftMs}")
    }

    @Test
    fun `one bad reading moves nothing`() {
        val pace = PartyPace()
        assertEquals(PartyPace.Step.Play(1f), pace.step(0, 700))
        assertTrue(pace.step(-3_000, 1_400) is PartyPace.Step.Play)
        assertEquals(PartyPace.Step.Play(1f), pace.step(0, 2_800))
    }

    @Test
    fun `the lead never carries a seek over the end of the song`() {
        val pace = PartyPace()
        pace.onSeek(0)
        pace.step(-800, 3_000)
        assertEquals(100_800, pace.seekTargetMs(100_000, 200_000))
        assertEquals(199_500, pace.seekTargetMs(199_500, 200_000))
    }

    private companion object {
        const val TICK = 700L
    }
}
