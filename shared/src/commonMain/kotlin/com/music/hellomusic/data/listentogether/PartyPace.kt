package com.music.hellomusic.data.listentogether

import kotlin.math.abs

/**
 * Closes the last gap between this device's playhead and the party's.
 *
 * [ServerClock] says where the device ought to be; this says how to get there
 * without anybody hearing it. Two tools, because each is wrong for the other's
 * job:
 *
 *  - **A seek**, for a gap worth hearing. It costs a re-buffer, and a device
 *    that seeks to where the party *is* lands late by that cost every time. So
 *    the lateness is measured after each seek and added to the next one
 *    ([seekTargetMs]): a phone that needs 300 ms to come back aims 300 ms ahead.
 *  - **A slightly different speed**, for the rest. At 2 or 3% nobody hears it,
 *    and half a second is gone in under twenty. The speed is held until the gap
 *    is closed rather than eased, because each change of it can click.
 *
 * Pure arithmetic over readings: no player, no clock of its own.
 */
class PartyPace {

    /** What the player should do about the latest reading. */
    sealed interface Step {
        /** Play at [speed]; 1 is the party's own. */
        data class Play(val speed: Float) : Step
        /** Jump to [seekTargetMs]. */
        data object Seek : Step
    }

    private var speed = 1f
    private var strikes = 0
    private var leadMs = 0L
    /** A seek whose landing has not been measured yet. */
    private var landing = false
    private var settleUntilMs = 0L
    private var failedSeeks = 0
    private var correctingSinceMs = 0L
    private var correctingFromMs = 0L
    /** Until when speed is left alone, having been shown to do nothing here. */
    private var speedUselessUntilMs = 0L

    /** Where to seek so as to land on [wantMs] once the seek has cost what it costs. */
    fun seekTargetMs(wantMs: Long, durationMs: Long? = null): Long {
        val target = wantMs + leadMs
        // Never over the end for the sake of the lead: that would skip the song.
        return if (durationMs != null && target > durationMs - END_GUARD_MS) wantMs else target
    }

    /** The player has just been sent to [seekTargetMs]; the next settled reading says how it landed. */
    fun onSeek(nowMs: Long) {
        landing = true
        settleUntilMs = nowMs + SETTLE_MS
        steady()
    }

    /** Another track, a pause, or no party: nothing measured about the gap still applies. */
    fun rest() {
        landing = false
        failedSeeks = 0
        settleUntilMs = 0L
        steady()
    }

    /**
     * One reading of a settled, playing player. [driftMs] is its position minus
     * the party's, so negative is late.
     */
    fun step(driftMs: Long, nowMs: Long): Step {
        if (nowMs < settleUntilMs) return Step.Play(speed)
        val gap = abs(driftMs)
        if (landing) {
            landing = false
            // A gap this large is a stall or another seek, not what seeking costs.
            if (gap <= MAX_LEAD_MS) leadMs = (leadMs - driftMs).coerceIn(0L, MAX_LEAD_MS)
            failedSeeks = if (gap > SEEK_LIMIT_MS) failedSeeks + 1 else 0
        }

        // A device that can't land closer than this stops being sent for less.
        val seekLimit = if (failedSeeks >= MAX_FAILED_SEEKS) STUBBORN_SEEK_LIMIT_MS else SEEK_LIMIT_MS
        if (gap > seekLimit) {
            // Asked for twice in a row, so one reading taken mid-stall moves nothing.
            if (++strikes >= SEEK_STRIKES) return Step.Seek
        } else {
            strikes = 0
        }

        if (speed != 1f) {
            val closed = gap <= CLOSED_MS || (driftMs > 0) == (speed > 1f)
            if (closed) {
                steady()
            } else if (nowMs - correctingSinceMs >= SPEED_TRIAL_MS && gap > correctingFromMs * 3 / 4) {
                // An output that ignores speed, as a bit-perfect one does.
                speedUselessUntilMs = nowMs + SPEED_RETRY_MS
                steady()
                if (gap > USELESS_SEEK_LIMIT_MS) return Step.Seek
            }
            return Step.Play(speed)
        }
        if (gap >= START_MS && nowMs >= speedUselessUntilMs) {
            val by = if (gap >= FAST_FROM_MS) FAST else SLOW
            speed = if (driftMs > 0) 1f - by else 1f + by
            correctingSinceMs = nowMs
            correctingFromMs = gap
        }
        return Step.Play(speed)
    }

    private fun steady() {
        speed = 1f
        strikes = 0
    }

    private companion object {
        /** Below this two devices sound like one; above it, an echo starts to be heard. */
        const val START_MS = 45L
        const val CLOSED_MS = 15L
        const val FAST_FROM_MS = 150L
        const val SLOW = 0.02f
        const val FAST = 0.03f

        const val SEEK_LIMIT_MS = 400L
        const val STUBBORN_SEEK_LIMIT_MS = 1_200L
        const val SEEK_STRIKES = 2
        const val MAX_FAILED_SEEKS = 3
        const val MAX_LEAD_MS = 2_000L
        /** Room for the re-buffer a seek costs and for a settled reading after it. */
        const val SETTLE_MS = 2_500L

        const val SPEED_TRIAL_MS = 7_000L
        const val SPEED_RETRY_MS = 60_000L
        const val USELESS_SEEK_LIMIT_MS = 120L
        const val END_GUARD_MS = 1_000L
    }
}
