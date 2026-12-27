package com.music.hellomusic.data.lyrics

import com.music.hellomusic.playback.smart.CurveWindow
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Works out how far a set of synced lyrics sits from the recording being
 * played, by comparing when the lyrics say somebody is singing with when the
 * vocal model hears somebody singing.
 *
 * Two things are compared, because each covers for the other. Whether the
 * singing and the silences overlap finds the right neighbourhood but is flat
 * near its best: long lines still mostly overlap half a second out. Whether a
 * voice comes in where a line starts is sharp, but on its own it matches any
 * line to any other. Added together the answer is both the right one and exact.
 *
 * Nothing is answered unless one shift is clearly better than the others.
 * Lyrics left where their provider put them are usually right; lyrics moved to
 * a wrong guess never are.
 */
object LyricTiming {

    /**
     * [offsetMs] is on the lyrics offset's own scale: positive shows the
     * lyrics later. [trusted] says whether it is safe to act on.
     */
    data class Estimate(
        val offsetMs: Int,
        val trusted: Boolean,
        /** How well the lyrics fit at [offsetMs]; 1 and over is close to perfect. */
        val score: Double,
        /** How much better that is than the best fit anywhere else. */
        val margin: Double,
        /** Line starts that fell inside the measured audio. */
        val starts: Int,
    )

    /** Whether [lines] carry enough timing to be measured at all. */
    fun measurable(lines: List<LyricLine>): Boolean =
        lines.count { !it.isGap && it.timeMs > 0L } >= MIN_STARTS

    /**
     * The best shift for [lines] against the vocal curves in [windows], or null
     * when there is nothing to compare: too few lines in the measured part, or
     * audio in which the voice never clearly comes and goes.
     */
    fun estimate(lines: List<LyricLine>, windows: List<CurveWindow>): Estimate? {
        if (windows.isEmpty() || !measurable(lines)) return null
        val voice = Voice.of(windows) ?: return null
        val sung = Sung.of(lines)

        val maxLag = MAX_OFFSET_MS / STEP_MS
        val scores = DoubleArray(2 * maxLag + 1) { Double.NEGATIVE_INFINITY }
        val starts = IntArray(scores.size)
        for (index in scores.indices) {
            val lag = index - maxLag
            val onset = onsetScore(sung, voice, lag) ?: continue
            starts[index] = onset.second
            scores[index] = overlapScore(sung, voice, lag) + ONSET_WEIGHT * onset.first
        }

        val best = scores.indices.maxByOrNull { scores[it] } ?: return null
        if (scores[best] == Double.NEGATIVE_INFINITY) return null
        val apart = RIVAL_DISTANCE_MS / STEP_MS
        val rival = scores.indices
            .filter { abs(it - best) > apart && scores[it].isFinite() }
            .maxOfOrNull { scores[it] }
            ?: return null

        val offsetMs = (best - maxLag) * STEP_MS
        val margin = scores[best] - rival
        // A shift further out has had more chances to be a coincidence, and
        // costs more when it is one.
        val needed = when {
            abs(offsetMs) <= 1_000 -> 0.05
            abs(offsetMs) <= 5_000 -> 0.09
            else -> 0.14
        }
        val pinned = best == 0 || best == scores.lastIndex
        val trusted = !pinned && scores[best] >= MIN_SCORE && margin >= needed
        // Lyrics that are already in time are left alone: a tenth of a second
        // is inside what this can measure, and moving them for it is noise.
        val untouched = scores[maxLag]
        val inTime = abs(offsetMs) < MIN_SHIFT_MS ||
            (untouched.isFinite() && scores[best] - untouched < MIN_GAIN)
        return Estimate(
            offsetMs = if (inTime) 0 else offsetMs,
            trusted = trusted,
            score = scores[best],
            margin = margin,
            starts = starts[best],
        )
    }

    /** Weighted correlation of the two curves with the lyrics moved [lag] steps later. */
    private fun overlapScore(sung: Sung, voice: Voice, lag: Int): Double {
        var weight = 0.0
        var sumL = 0.0
        var sumV = 0.0
        var sumLL = 0.0
        var sumVV = 0.0
        var sumLV = 0.0
        for (frame in voice.level.indices) {
            if (!voice.measured[frame]) continue
            val at = frame - lag
            val w = sung.weightAt(at)
            if (w <= 0.0) continue
            val l = sung.activityAt(at)
            val v = voice.level[frame].toDouble()
            weight += w
            sumL += w * l
            sumV += w * v
            sumLL += w * l * l
            sumVV += w * v * v
            sumLV += w * l * v
        }
        if (weight <= 0.0) return 0.0
        val varL = sumLL / weight - (sumL / weight) * (sumL / weight)
        val varV = sumVV / weight - (sumV / weight) * (sumV / weight)
        if (varL < 1e-4 || varV < 1e-4) return 0.0
        return (sumLV / weight - (sumL / weight) * (sumV / weight)) / sqrt(varL * varV)
    }

    /**
     * How much more the voice comes in at the line starts than it does at any
     * old moment, with the number of starts that could be checked. Null when
     * too few of them land in the measured audio for this shift.
     */
    private fun onsetScore(sung: Sung, voice: Voice, lag: Int): Pair<Double, Int>? {
        var sum = 0.0
        var weight = 0.0
        var count = 0
        for (start in sung.starts) {
            val frame = start.step + lag
            if (frame !in voice.onset.indices || !voice.measured[frame]) continue
            sum += start.weight * voice.onset[frame]
            weight += start.weight
            count++
        }
        if (count < MIN_STARTS || weight <= 0.0) return null
        return (sum / weight - voice.meanOnset) to count
    }

    /** The vocal model's curve on this file's own grid, stretched to 0..1. */
    private class Voice(
        val level: FloatArray,
        val measured: BooleanArray,
        /** At each step, how much louder the voice is just after than just before. */
        val onset: FloatArray,
        val meanOnset: Double,
    ) {
        companion object {
            fun of(windows: List<CurveWindow>): Voice? {
                val size = (windows.maxOf { it.endTime } * 1_000 / STEP_MS).toInt()
                if (size <= 0) return null
                val raw = FloatArray(size)
                val measured = BooleanArray(size)
                for (window in windows) {
                    val from = max(0, (window.startTime * 1_000 / STEP_MS).toInt() + 1)
                    for (step in from until size) {
                        val at = ((step * STEP_MS / 1_000.0 - window.startTime) * window.frameRate).roundToInt()
                        if (at > window.values.lastIndex) break
                        if (at < 0) continue
                        raw[step] = window.values[at]
                        measured[step] = true
                    }
                }
                val heard = raw.filterIndexed { index, _ -> measured[index] }.sorted()
                if (heard.size < MIN_HEARD_MS / STEP_MS) return null
                val quiet = heard[(heard.size * 0.15).toInt()]
                val loud = heard[(heard.size * 0.90).toInt()]
                // A voice that never stops, or never starts, has no edges to match.
                if (loud - quiet < MIN_CONTRAST) return null
                val level = FloatArray(size) { ((raw[it] - quiet) / (loud - quiet)).coerceIn(0f, 1f) }

                val sums = DoubleArray(size + 1)
                for (index in level.indices) sums[index + 1] = sums[index] + level[index]
                val span = ONSET_SPAN_MS / STEP_MS
                val onset = FloatArray(size)
                var total = 0.0
                var count = 0
                for (index in level.indices) {
                    if (!measured[index]) continue
                    val from = max(0, index - span)
                    val to = min(size, index + span)
                    // An edge of a measured stretch is not a voice coming in.
                    if (from < index && !measured[from]) continue
                    if (!measured[to - 1]) continue
                    val before = if (index > from) (sums[index] - sums[from]) / (index - from) else 0.0
                    val after = (sums[to] - sums[index]) / max(1, to - index)
                    onset[index] = max(0.0, after - before).toFloat()
                    total += onset[index]
                    count++
                }
                if (count == 0) return null
                return Voice(level, measured, onset, total / count)
            }
        }
    }

    private class Start(val step: Int, val weight: Double)

    /** When the lyrics say there is singing, and how sure they are of it. */
    private class Sung(
        private val activity: FloatArray,
        private val weight: FloatArray,
        val starts: List<Start>,
    ) {
        /** Nobody sings before the first line, or is known to after the last. */
        fun activityAt(step: Int): Double = if (step in activity.indices) activity[step].toDouble() else 0.0

        fun weightAt(step: Int): Double = when {
            step < 0 -> 1.0
            step < weight.size -> weight[step].toDouble()
            else -> AFTER_LAST_WEIGHT
        }

        companion object {
            fun of(lines: List<LyricLine>): Sung {
                val vocal = lines.filter { !it.isGap }.sortedBy { it.timeMs }
                val lastMs = vocal.maxOf { max(it.endMs, it.timeMs + guessedLengthMs(it)) }
                val size = (lastMs / STEP_MS).toInt() + 1
                val activity = FloatArray(size)
                val weight = FloatArray(size) { 1f }
                fun fill(target: FloatArray, fromMs: Long, toMs: Long, value: Float) {
                    val from = (fromMs / STEP_MS).toInt().coerceIn(0, size)
                    val to = (toMs / STEP_MS).toInt().coerceIn(from, size)
                    target.fill(value, from, to)
                }

                val starts = ArrayList<Start>(vocal.size)
                var silentFrom = 0L
                vocal.forEachIndexed { index, line ->
                    val next = lines.firstOrNull { it.timeMs > line.timeMs }?.timeMs ?: Long.MAX_VALUE
                    val startMs = line.words.firstOrNull()?.startMs ?: line.timeMs
                    val endMs: Long
                    if (line.hasKnownEnd) {
                        endMs = line.endMs
                        if (line.words.isEmpty()) {
                            fill(activity, startMs, endMs, 1f)
                        } else {
                            var from = line.words.first().startMs
                            var to = line.words.first().endMs
                            for (word in line.words.drop(1)) {
                                // Breaths between words are too short to be silences.
                                if (word.startMs - to > WORD_GAP_MS) {
                                    fill(activity, from, to, 1f)
                                    from = word.startMs
                                }
                                to = max(to, word.endMs)
                            }
                            fill(activity, from, to, 1f)
                            line.background?.let { fill(activity, it.timeMs, it.endMs, 1f) }
                        }
                    } else {
                        // Only the start is known. The words give a length to
                        // expect; around that end, nothing is claimed.
                        val guess = guessedLengthMs(line)
                        endMs = min(next, startMs + guess)
                        fill(activity, startMs, min(next, startMs + guess * 7 / 10), 1f)
                        fill(weight, startMs + guess * 7 / 10, min(next, startMs + guess * 17 / 10), 0f)
                    }
                    // A line running straight on from the last one has no
                    // silence in front of it for the voice to come out of.
                    val silence = (startMs - silentFrom).coerceAtLeast(0L)
                    val clear = if (index == 0) 1.0 else (silence / 800.0).coerceIn(0.25, 1.0)
                    starts += Start((startMs / STEP_MS).toInt(), clear)
                    silentFrom = max(silentFrom, endMs)
                }
                return Sung(activity, weight, starts)
            }

            /** Roughly how long [line] takes to sing, going by how much there is of it. */
            private fun guessedLengthMs(line: LyricLine): Long {
                // One Chinese, Japanese or Korean character is a whole syllable.
                val units = line.text.sumOf { char ->
                    when {
                        char.code in 0x3040..0x30FF || char.code in 0x3400..0x9FFF || char.code in 0xAC00..0xD7A3 -> 3L
                        char.isLetterOrDigit() -> 1L
                        else -> 0L
                    }
                }
                return (units * MS_PER_LETTER).coerceIn(800L, 8_000L)
            }
        }
    }

    /** How far either way a shift is looked for. */
    const val MAX_OFFSET_MS = 20_000

    private const val STEP_MS = 25
    private const val MIN_STARTS = 4
    private const val MIN_HEARD_MS = 15_000
    private const val MIN_CONTRAST = 0.08f
    private const val ONSET_SPAN_MS = 300
    private const val ONSET_WEIGHT = 0.8
    private const val MIN_SCORE = 0.45
    private const val MIN_SHIFT_MS = 120
    private const val MIN_GAIN = 0.02
    private const val RIVAL_DISTANCE_MS = 700
    private const val WORD_GAP_MS = 300L
    private const val MS_PER_LETTER = 75L
    private const val AFTER_LAST_WEIGHT = 0.5
}
