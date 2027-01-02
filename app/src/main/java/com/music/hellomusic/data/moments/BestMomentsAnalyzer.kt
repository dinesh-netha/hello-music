package com.music.hellomusic.data.moments

import com.music.hellomusic.data.lyrics.LyricLine
import com.music.hellomusic.playback.smart.MixWaveform
import com.music.hellomusic.playback.smart.TrackAnalysis
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

enum class MomentCategoryLabel(val displayName: String) {
    MAIN_HOOK("Main Hook"),
    BEST_CHORUS("Best Chorus"),
    BEAT_DROP("Beat Drop"),
    INSTRUMENTAL("Instrumental"),
    EMOTIONAL_PEAK("Emotional Peak"),
    VOCAL_HIGHLIGHT("Vocal Highlight"),
    SIGNATURE_BGM("Signature BGM"),
    FINAL_CHORUS("Final Chorus"),
    MUSICAL_HIGHLIGHT("Musical Highlight"),
}

data class RecommendedMoment(
    val rank: Int,
    val label: MomentCategoryLabel,
    val startMs: Long,
    val endMs: Long,
    val score: Float,
) {
    val durationSec: Long get() = ((endMs - startMs) / 1000L).coerceAtLeast(1L)
}

data class MomentAnalysisResult(
    val trackId: String,
    val durationMs: Long,
    val waveformBins: FloatArray?,
    val recommendations: List<RecommendedMoment>,
    val hasReliableAudio: Boolean,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is MomentAnalysisResult) return false
        return trackId == other.trackId &&
            durationMs == other.durationMs &&
            hasReliableAudio == other.hasReliableAudio &&
            recommendations == other.recommendations &&
            (waveformBins contentEquals other.waveformBins)
    }

    override fun hashCode(): Int {
        var result = trackId.hashCode()
        result = 31 * result + durationMs.hashCode()
        result = 31 * result + (waveformBins?.contentHashCode() ?: 0)
        result = 31 * result + recommendations.hashCode()
        result = 31 * result + hasReliableAudio.hashCode()
        return result
    }
}

/**
 * Intelligent Top-3 Best Moments detector and real audio waveform normalizer.
 *
 * Uses actual [TrackAnalysis] (energy curve, low-band bass energy, vocal mask,
 * phrase boundaries, downbeats), decoded [MixWaveform.Bands], synchronized
 * [LyricLine] repetition, and user replay timestamps. Dynamically normalizes
 * weights across whichever signals are available and never fabricates random
 * timestamps or fake waveforms when reliable analysis is absent.
 */
object BestMomentsAnalyzer {

    private const val MAX_CACHE_ENTRIES = 64
    private const val DEFAULT_WAVEFORM_BINS = 56
    private const val MAX_OVERLAP_RATIO = 0.15f

    private val cache = ConcurrentHashMap<String, MomentAnalysisResult>()

    fun cached(trackId: String): MomentAnalysisResult? = cache[trackId]

    fun clearCache() {
        cache.clear()
    }

    /** Combines real decoded 3-band [MixWaveform.Bands] into normalized [0.08..1.0] amplitude bars. */
    fun normalizeWaveformBands(bands: MixWaveform.Bands): FloatArray? {
        val n = minOf(bands.low.size, bands.mid.size, bands.high.size)
        if (n <= 0) return null
        val combined = FloatArray(n) { i ->
            bands.low[i] * 0.45f + bands.mid[i] * 0.40f + bands.high[i] * 0.15f
        }
        val peak = combined.maxOrNull()?.takeIf { it > 1e-5f } ?: return null
        return FloatArray(n) { i -> (combined[i] / peak).coerceIn(0.08f, 1.0f) }
    }

    /** Resamples [TrackAnalysis.energyCurve] into normalized [0.08..1.0] bars when PCM waveform is unavailable. */
    fun waveformFromEnergyCurve(analysis: TrackAnalysis?, bins: Int = DEFAULT_WAVEFORM_BINS): FloatArray? {
        val curve = analysis?.energyCurve ?: return null
        if (curve.size < 4 || bins <= 0) return null
        val maxTime = max(analysis.duration, curve.last().time).takeIf { it > 0.0 } ?: return null
        val out = FloatArray(bins)
        val counts = IntArray(bins)
        for (sample in curve) {
            val idx = ((sample.time / maxTime) * bins).toInt().coerceIn(0, bins - 1)
            out[idx] += sample.energy.toFloat().coerceAtLeast(0f)
            counts[idx]++
        }
        var peak = 0f
        for (i in 0 until bins) {
            if (counts[i] > 0) out[i] /= counts[i].toFloat()
            else if (i > 0) out[i] = out[i - 1]
            if (out[i] > peak) peak = out[i]
        }
        if (peak <= 1e-5f) return null
        return FloatArray(bins) { i -> (out[i] / peak).coerceIn(0.08f, 1.0f) }
    }

    fun analyze(
        trackId: String,
        durationMs: Long,
        analysis: TrackAnalysis? = null,
        decodedBands: MixWaveform.Bands? = null,
        lyrics: List<LyricLine> = emptyList(),
        replayTimestampsMs: List<Long> = emptyList(),
        useCache: Boolean = true,
    ): MomentAnalysisResult {
        if (useCache) {
            cache[trackId]?.let { cached ->
                if (cached.durationMs == durationMs && (decodedBands == null || cached.waveformBins != null)) {
                    return cached
                }
            }
        }

        val effectiveDurationMs = when {
            durationMs > 0L -> durationMs
            analysis != null && analysis.duration > 0.0 -> (analysis.duration * 1000.0).toLong()
            else -> 0L
        }
        val waveform = decodedBands?.let(::normalizeWaveformBands)
            ?: waveformFromEnergyCurve(analysis)

        val hasEnergy = analysis != null && analysis.energyCurve.size >= 6
        val hasLyrics = lyrics.size >= 4
        val hasReliableSignals = hasEnergy || waveform != null || hasLyrics

        if (effectiveDurationMs < 6_000L || !hasReliableSignals) {
            val empty = MomentAnalysisResult(
                trackId = trackId,
                durationMs = effectiveDurationMs,
                waveformBins = waveform,
                recommendations = emptyList(),
                hasReliableAudio = false,
            )
            return empty
        }

        val durationSec = effectiveDurationMs / 1000.0
        val usableStartSec = max(
            analysis?.audibleStartTime ?: 0.0,
            if (durationSec > 60.0) min(analysis?.introEndTime ?: 0.0, durationSec * 0.22) else 0.0,
        ).coerceIn(0.0, durationSec * 0.35)
        val usableEndSec = (analysis?.contentEndTime?.takeIf { it > usableStartSec + 10.0 } ?: durationSec)
            .coerceIn(usableStartSec + 5.0, durationSec)

        // Target 15-30s for normal songs; scale gracefully for short tracks.
        val windowSec = when {
            durationSec < 25.0 -> (durationSec * 0.45).coerceIn(5.0, 12.0)
            durationSec < 50.0 -> (durationSec * 0.35).coerceIn(10.0, 18.0)
            else -> 24.0
        }
        val stepSec = max(3.0, windowSec / 4.0)

        // Precompute lyric repetition map (normalized line -> count)
        val normalizedLines = lyrics.map { it to normalizeLyricText(it.text) }.filter { it.second.length >= 6 }
        val lineFreq = HashMap<String, Int>()
        normalizedLines.forEach { (_, norm) -> lineFreq[norm] = (lineFreq[norm] ?: 0) + 1 }

        val energyCurve = analysis?.energyCurve.orEmpty()
        val lowCurve = analysis?.lowEnergyCurve.orEmpty()
        val vocalMask = analysis?.vocalActivityMask.orEmpty().takeIf { it.size == energyCurve.size }.orEmpty()
        val phrases = analysis?.phraseBoundaries.orEmpty()
        val downbeats = analysis?.downbeats.orEmpty()

        val maxEnergy = energyCurve.maxOfOrNull { it.energy }?.takeIf { it > 1e-5 } ?: 1.0
        val maxLow = lowCurve.maxOfOrNull { it.energy }?.takeIf { it > 1e-5 } ?: 1.0

        data class ScoredCandidate(
            val startMs: Long,
            val endMs: Long,
            val totalScore: Float,
            val repetition: Float,
            val energy: Float,
            val vocal: Float,
            val bassDrop: Float,
            val instrumental: Boolean,
        )

        val candidates = ArrayList<ScoredCandidate>()
        var cursorSec = usableStartSec
        while (cursorSec + windowSec <= usableEndSec + 0.5) {
            var startSec = cursorSec
            var endSec = min(usableEndSec, startSec + windowSec)

            // Snap to nearby phrase boundary / downbeat / lyric line start to avoid mid-sentence cuts.
            startSec = snapStartBoundary(startSec, phrases, downbeats, lyrics, usableStartSec)
            endSec = snapEndBoundary(startSec + windowSec, startSec, lyrics, phrases, usableEndSec)

            val startMs = (startSec * 1000.0).toLong().coerceIn(0L, effectiveDurationMs)
            val endMs = (endSec * 1000.0).toLong().coerceIn(startMs + 4_000L, effectiveDurationMs)

            // 1. Chorus & melodic/lyric repetition (25%)
            var repWeight = 0f
            var repScore = 0f
            if (normalizedLines.isNotEmpty()) {
                val windowLines = normalizedLines.filter { (l, _) -> l.timeMs in startMs..endMs }
                if (windowLines.isNotEmpty()) {
                    val repeatedRatio = windowLines.count { (_, norm) -> (lineFreq[norm] ?: 0) >= 2 }.toFloat() / windowLines.size
                    repScore = repeatedRatio.coerceIn(0f, 1f)
                    repWeight = 0.25f
                }
            } else if (waveform != null && waveform.size >= 16) {
                repScore = waveformSelfSimilarity(waveform, startSec / durationSec, endSec / durationSec)
                repWeight = 0.25f
            }

            // 2. Musical energy & dynamics (20%)
            var energyWeight = 0f
            var energyScore = 0f
            if (energyCurve.isNotEmpty()) {
                val inWin = energyCurve.filter { it.time in startSec..endSec }
                val preWin = energyCurve.filter { it.time in max(0.0, startSec - 8.0)..startSec }
                if (inWin.isNotEmpty()) {
                    val avg = inWin.map { it.energy / maxEnergy }.average().toFloat()
                    val preAvg = if (preWin.isNotEmpty()) preWin.map { it.energy / maxEnergy }.average().toFloat() else avg
                    val rise = (avg - preAvg).coerceAtLeast(0f)
                    val variance = inWin.map { abs((it.energy / maxEnergy).toFloat() - avg) }.average().toFloat()
                    energyScore = (avg * 0.55f + rise * 0.30f + variance * 0.8f).coerceIn(0f, 1f)
                    energyWeight = 0.20f
                }
            } else if (waveform != null) {
                val avg = waveformWindowAvg(waveform, startSec / durationSec, endSec / durationSec)
                val pre = waveformWindowAvg(waveform, max(0.0, startSec - 8.0) / durationSec, startSec / durationSec)
                val rise = (avg - pre).coerceAtLeast(0f)
                energyScore = (avg * 0.65f + rise * 0.35f).coerceIn(0f, 1f)
                energyWeight = 0.20f
            }

            // 3. Vocal / emotional intensity (15%)
            var vocalWeight = 0f
            var vocalScore = 0f
            var isInstrumentalWindow = analysis != null && analysis.vocalProbability in 0.001..0.30
            if (vocalMask.isNotEmpty()) {
                val indices = energyCurve.indices.filter { energyCurve[it].time in startSec..endSec }
                if (indices.isNotEmpty()) {
                    val avgVocal = indices.map { vocalMask[it] }.average().toFloat().coerceIn(0f, 1f)
                    vocalScore = avgVocal
                    vocalWeight = 0.15f
                    if (avgVocal < 0.25f) isInstrumentalWindow = true
                }
            } else if (lyrics.isNotEmpty()) {
                val lineCount = lyrics.count { it.timeMs in startMs..endMs }
                vocalScore = (lineCount / 6f).coerceIn(0f, 1f)
                vocalWeight = 0.15f
                if (lineCount == 0 && energyScore > 0.45f) isInstrumentalWindow = true
            }

            // 4. Beat & bass transition / drop (15%)
            var dropWeight = 0f
            var dropScore = 0f
            if (lowCurve.isNotEmpty()) {
                val inLow = lowCurve.filter { it.time in startSec..min(endSec, startSec + 8.0) }
                val preLow = lowCurve.filter { it.time in max(0.0, startSec - 6.0)..startSec }
                if (inLow.isNotEmpty() && preLow.isNotEmpty()) {
                    val step = (inLow.map { it.energy / maxLow }.average() - preLow.map { it.energy / maxLow }.average()).toFloat()
                    dropScore = (step * 1.8f).coerceIn(0f, 1f)
                    dropWeight = 0.15f
                }
            }

            // 5. Personal replay history (15%)
            var replayWeight = 0f
            var replayScore = 0f
            if (replayTimestampsMs.isNotEmpty()) {
                val hits = replayTimestampsMs.count { it in startMs..endMs }
                replayScore = (hits / 2f).coerceIn(0f, 1f)
                replayWeight = 0.15f
            }

            // 6. Phrase alignment (10%)
            var phraseWeight = 0f
            var phraseScore = 0f
            if (phrases.isNotEmpty() || downbeats.isNotEmpty()) {
                val anchors = if (phrases.isNotEmpty()) phrases else downbeats
                val nearest = anchors.minOfOrNull { abs(it - startSec) } ?: 99.0
                phraseScore = (1.0 - (nearest / 2.5)).toFloat().coerceIn(0f, 1f)
                phraseWeight = 0.10f
            }

            val activeWeight = repWeight + energyWeight + vocalWeight + dropWeight + replayWeight + phraseWeight
            if (activeWeight > 0f) {
                val normalizedTotal = (
                    repScore * repWeight +
                        energyScore * energyWeight +
                        vocalScore * vocalWeight +
                        dropScore * dropWeight +
                        replayScore * replayWeight +
                        phraseScore * phraseWeight
                    ) / activeWeight

                candidates += ScoredCandidate(
                    startMs = startMs,
                    endMs = endMs,
                    totalScore = normalizedTotal,
                    repetition = repScore,
                    energy = energyScore,
                    vocal = vocalScore,
                    bassDrop = dropScore,
                    instrumental = isInstrumentalWindow,
                )
            }
            cursorSec += stepSec
        }

        // Greedy selection of Top 3 non-overlapping, diverse moments
        val selected = ArrayList<ScoredCandidate>(3)
        val sorted = candidates.sortedByDescending { it.totalScore }
        for (cand in sorted) {
            if (selected.size >= 3) break
            val overlaps = selected.any { existing ->
                val interStart = max(existing.startMs, cand.startMs)
                val interEnd = min(existing.endMs, cand.endMs)
                val inter = (interEnd - interStart).coerceAtLeast(0L).toFloat()
                val minLen = min(existing.endMs - existing.startMs, cand.endMs - cand.startMs).coerceAtLeast(1L).toFloat()
                inter / minLen > MAX_OVERLAP_RATIO
            }
            if (!overlaps) {
                selected += cand
            }
        }

        // Sort top 3 chronologically or by rank? Keep ranked 1..3 by score, with distinct accurate labels.
        val usedLabels = HashSet<MomentCategoryLabel>()
        val recommendations = selected.mapIndexed { idx, c ->
            val posFrac = c.startMs.toDouble() / effectiveDurationMs.toDouble()
            val label = pickLabel(
                repetition = c.repetition,
                energy = c.energy,
                vocal = c.vocal,
                bassDrop = c.bassDrop,
                instrumental = c.instrumental,
                positionFraction = posFrac,
                used = usedLabels,
            )
            usedLabels += label
            RecommendedMoment(
                rank = idx + 1,
                label = label,
                startMs = c.startMs,
                endMs = c.endMs,
                score = c.totalScore,
            )
        }

        val result = MomentAnalysisResult(
            trackId = trackId,
            durationMs = effectiveDurationMs,
            waveformBins = waveform,
            recommendations = recommendations,
            hasReliableAudio = recommendations.isNotEmpty() || waveform != null,
        )
        if (useCache) {
            if (cache.size >= MAX_CACHE_ENTRIES) {
                cache.keys.firstOrNull()?.let { cache.remove(it) }
            }
            cache[trackId] = result
        }
        return result
    }

    private fun pickLabel(
        repetition: Float,
        energy: Float,
        vocal: Float,
        bassDrop: Float,
        instrumental: Boolean,
        positionFraction: Double,
        used: Set<MomentCategoryLabel>,
    ): MomentCategoryLabel {
        val ordered = buildList {
            if (bassDrop >= 0.45f) add(MomentCategoryLabel.BEAT_DROP)
            if (instrumental && energy >= 0.45f) {
                add(MomentCategoryLabel.SIGNATURE_BGM)
                add(MomentCategoryLabel.INSTRUMENTAL)
            }
            if (repetition >= 0.45f) {
                if (positionFraction >= 0.65) add(MomentCategoryLabel.FINAL_CHORUS)
                add(MomentCategoryLabel.MAIN_HOOK)
                add(MomentCategoryLabel.BEST_CHORUS)
            }
            if (vocal >= 0.55f && energy >= 0.55f) add(MomentCategoryLabel.EMOTIONAL_PEAK)
            if (vocal >= 0.55f) add(MomentCategoryLabel.VOCAL_HIGHLIGHT)
            if (instrumental) add(MomentCategoryLabel.INSTRUMENTAL)
            add(MomentCategoryLabel.MUSICAL_HIGHLIGHT)
        }
        return ordered.firstOrNull { it !in used } ?: ordered.first()
    }

    private fun snapStartBoundary(
        rawSec: Double,
        phrases: List<Double>,
        downbeats: List<Double>,
        lyrics: List<LyricLine>,
        minSec: Double,
    ): Double {
        val lyricSnap = lyrics.minByOrNull { abs(it.timeMs / 1000.0 - rawSec) }
            ?.let { it.timeMs / 1000.0 }
            ?.takeIf { abs(it - rawSec) <= 2.2 }
        if (lyricSnap != null) return max(minSec, lyricSnap)

        val phraseSnap = phrases.minByOrNull { abs(it - rawSec) }?.takeIf { abs(it - rawSec) <= 2.5 }
        if (phraseSnap != null) return max(minSec, phraseSnap)

        val beatSnap = downbeats.minByOrNull { abs(it - rawSec) }?.takeIf { abs(it - rawSec) <= 1.2 }
        return max(minSec, beatSnap ?: rawSec)
    }

    private fun snapEndBoundary(
        rawEndSec: Double,
        startSec: Double,
        lyrics: List<LyricLine>,
        phrases: List<Double>,
        maxSec: Double,
    ): Double {
        val targetMin = startSec + 12.0
        val targetMax = min(maxSec, startSec + 30.0)
        val lyricEnd = lyrics.firstOrNull { l ->
            val t = l.timeMs / 1000.0
            t in max(targetMin, rawEndSec - 3.0)..min(targetMax, rawEndSec + 4.0)
        }?.let { it.timeMs / 1000.0 }
        if (lyricEnd != null) return lyricEnd

        val phraseEnd = phrases.minByOrNull { abs(it - rawEndSec) }
            ?.takeIf { abs(it - rawEndSec) <= 2.5 && it >= targetMin && it <= targetMax }
        return (phraseEnd ?: rawEndSec).coerceIn(min(maxSec, startSec + 5.0), maxSec)
    }

    private fun normalizeLyricText(text: String): String =
        text.lowercase(Locale.ROOT).replace(Regex("[^\\p{L}\\p{N}\\s]"), "").trim()

    private fun waveformWindowAvg(wf: FloatArray, startFrac: Double, endFrac: Double): Float {
        val s = (startFrac * wf.size).toInt().coerceIn(0, wf.lastIndex)
        val e = (endFrac * wf.size).toInt().coerceIn(s, wf.lastIndex)
        var sum = 0f
        for (i in s..e) sum += wf[i]
        return sum / (e - s + 1).toFloat()
    }

    private fun waveformSelfSimilarity(wf: FloatArray, startFrac: Double, endFrac: Double): Float {
        val s = (startFrac * wf.size).toInt().coerceIn(0, wf.lastIndex)
        val e = (endFrac * wf.size).toInt().coerceIn(s, wf.lastIndex)
        val len = e - s + 1
        if (len < 3 || wf.size < len * 2) return 0f
        var best = 0f
        for (other in 0..(wf.size - len)) {
            if (abs(other - s) < len) continue
            var diff = 0f
            for (k in 0 until len) diff += abs(wf[s + k] - wf[other + k])
            val sim = (1f - diff / len.toFloat()).coerceIn(0f, 1f)
            if (sim > best) best = sim
        }
        return best
    }
}

/**
 * Lightweight bridge registered by PlaybackService onCreate/onDestroy so Save Moment
 * can read real cached [TrackAnalysis], decode [MixWaveform.Bands] from AudioCache,
 * and reuse already-loaded synced [LyricLine]s without creating extra players.
 */
object MomentAudioBridge {
    @Volatile
    var analysisProvider: ((String) -> TrackAnalysis?)? = null

    @Volatile
    var waveformProvider: ((String, Double, Int) -> MixWaveform.Bands?)? = null

    @Volatile
    var lyricsProvider: ((String) -> List<LyricLine>)? = null

    fun clear() {
        analysisProvider = null
        waveformProvider = null
        lyricsProvider = null
    }
}

/**
 * Captures playback state before opening Save Moment so cancelling restores
 * the exact position, play/pause state, and previous loop cleanly.
 */
data class MomentPlaybackSnapshot(
    val songVideoId: String?,
    val originalPositionMs: Long,
    val wasPlaying: Boolean,
    val previousRepeatMoment: MusicMoment?,
) {
    fun restore(
        onSeekTo: (Long) -> Unit,
        onPlay: () -> Unit,
        onPause: () -> Unit,
        onRestoreRepeatMoment: (MusicMoment?) -> Unit,
    ) {
        onSeekTo(originalPositionMs.coerceAtLeast(0L))
        if (wasPlaying) onPlay() else onPause()
        onRestoreRepeatMoment(previousRepeatMoment)
    }
}

