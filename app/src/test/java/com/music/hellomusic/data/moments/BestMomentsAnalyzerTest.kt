package com.music.hellomusic.data.moments

import com.music.hellomusic.data.lyrics.LyricLine
import com.music.hellomusic.playback.smart.EnergySample
import com.music.hellomusic.playback.smart.MixWaveform
import com.music.hellomusic.playback.smart.TrackAnalysis
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import kotlin.math.max
import kotlin.math.min

class BestMomentsAnalyzerTest {

    @Before
    fun setUp() {
        BestMomentsAnalyzer.clearCache()
        MusicMomentsRepository.clearAllForTesting()
    }

    private fun buildRichAnalysis(durationSec: Double = 210.0, instrumental: Boolean = false): TrackAnalysis {
        val count = durationSec.toInt()
        val energy = (0 until count).map { sec ->
            val t = sec.toDouble()
            val e = when {
                t in 42.0..67.0 -> 0.88 // Main chorus
                t in 105.0..130.0 -> 0.96 // Beat drop / climax
                t in 160.0..186.0 -> 0.85 // Final chorus / BGM
                else -> 0.35
            }
            EnergySample(t, e)
        }
        val lowEnergy = (0 until count).map { sec ->
            val t = sec.toDouble()
            val e = when {
                t in 105.0..120.0 -> 0.98 // Sharp bass drop
                t in 42.0..65.0 -> 0.65
                else -> 0.25
            }
            EnergySample(t, e)
        }
        val vocalMask = (0 until count).map { sec ->
            val t = sec.toDouble()
            when {
                instrumental -> 0.05
                t in 42.0..67.0 -> 0.85
                t in 160.0..186.0 -> 0.80
                else -> 0.20
            }
        }
        return TrackAnalysis(
            status = TrackAnalysis.STATUS_READY,
            trackId = "track_rich",
            duration = durationSec,
            bpm = 124.0,
            beatConfidence = 0.9,
            phraseBoundaries = listOf(16.0, 42.0, 67.0, 105.0, 130.0, 160.0, 186.0),
            introEndTime = 12.0,
            contentEndTime = durationSec - 5.0,
            energyCurve = energy,
            lowEnergyCurve = lowEnergy,
            vocalActivityMask = vocalMask,
            vocalProbability = if (instrumental) 0.1 else 0.85,
        )
    }

    @Test
    fun `top three recommendations are ranked, non-overlapping, and cached per song`() {
        val lyrics = listOf(
            LyricLine(42_000L, "Hear the whole picture shining bright"),
            LyricLine(48_000L, "Every beat feels better tonight"),
            LyricLine(55_000L, "Hear the whole picture shining bright"),
            LyricLine(160_000L, "Hear the whole picture shining bright"),
            LyricLine(168_000L, "Every beat feels better tonight"),
        )
        val result = BestMomentsAnalyzer.analyze(
            trackId = "track_rich",
            durationMs = 210_000L,
            analysis = buildRichAnalysis(),
            lyrics = lyrics,
            replayTimestampsMs = listOf(44_000L, 45_000L),
        )

        assertTrue(result.hasReliableAudio)
        assertNotNull(result.waveformBins)
        assertEquals(3, result.recommendations.size)
        assertEquals(listOf(1, 2, 3), result.recommendations.map { it.rank })

        // Verify non-overlapping (<= 15% overlap between any pair)
        for (i in result.recommendations.indices) {
            for (j in (i + 1) until result.recommendations.size) {
                val a = result.recommendations[i]
                val b = result.recommendations[j]
                val inter = (min(a.endMs, b.endMs) - max(a.startMs, b.startMs)).coerceAtLeast(0L).toFloat()
                val minLen = min(a.endMs - a.startMs, b.endMs - b.startMs).coerceAtLeast(1L).toFloat()
                assertTrue("Expected minimal overlap, got ${inter / minLen}", inter / minLen <= 0.16f)
            }
        }

        // Verify cached reuse
        assertEquals(result, BestMomentsAnalyzer.cached("track_rich"))
    }

    @Test
    fun `missing audio analysis returns honest empty state without fabricating recommendations`() {
        val result = BestMomentsAnalyzer.analyze(
            trackId = "track_missing",
            durationMs = 200_000L,
            analysis = null,
            decodedBands = null,
            lyrics = emptyList(),
        )
        assertFalse(result.hasReliableAudio)
        assertNull(result.waveformBins)
        assertTrue(result.recommendations.isEmpty())
    }

    @Test
    fun `supports short tracks and instrumental tracks`() {
        val shortResult = BestMomentsAnalyzer.analyze(
            trackId = "track_short",
            durationMs = 30_000L,
            analysis = buildRichAnalysis(durationSec = 30.0, instrumental = false),
        )
        assertTrue(shortResult.hasReliableAudio)
        assertTrue(shortResult.recommendations.isNotEmpty())
        assertTrue(shortResult.recommendations.all { it.endMs <= 30_000L && it.startMs >= 0L })

        val instResult = BestMomentsAnalyzer.analyze(
            trackId = "track_inst",
            durationMs = 190_000L,
            analysis = buildRichAnalysis(durationSec = 190.0, instrumental = true),
        )
        assertTrue(instResult.recommendations.any {
            it.label == MomentCategoryLabel.SIGNATURE_BGM ||
                it.label == MomentCategoryLabel.INSTRUMENTAL ||
                it.label == MomentCategoryLabel.BEAT_DROP
        })
    }

    @Test
    fun `normalizes real decoded MixWaveform bands into bounded bars`() {
        val bands = MixWaveform.Bands(
            low = floatArrayOf(0.2f, 0.8f, 0.4f, 1.0f),
            mid = floatArrayOf(0.1f, 0.6f, 0.3f, 0.8f),
            high = floatArrayOf(0.05f, 0.4f, 0.2f, 0.5f),
        )
        val normalized = BestMomentsAnalyzer.normalizeWaveformBands(bands)
        assertNotNull(normalized)
        assertEquals(4, normalized!!.size)
        assertEquals(1.0f, normalized[3], 0.001f)
        assertTrue(normalized.all { it in 0.08f..1.0f })
    }

    @Test
    fun `playback snapshot restores original position, play state, and previous loop on cancel`() {
        val prevLoop = MusicMomentsRepository.saveMoment(
            videoId = "s1", songTitle = "Song", artist = "Artist",
            startMs = 10_000L, endMs = 30_000L, name = "Old Loop",
        )
        MusicMomentsRepository.setRepeatMoment(prevLoop)

        val snapshot = MomentPlaybackSnapshot(
            songVideoId = "s1",
            originalPositionMs = 74_000L,
            wasPlaying = false,
            previousRepeatMoment = prevLoop,
        )

        var restoredSeek = -1L
        var playCalled = false
        var pauseCalled = false
        var restoredLoop: MusicMoment? = null

        snapshot.restore(
            onSeekTo = { restoredSeek = it },
            onPlay = { playCalled = true },
            onPause = { pauseCalled = true },
            onRestoreRepeatMoment = { restoredLoop = it },
        )

        assertEquals(74_000L, restoredSeek)
        assertFalse(playCalled)
        assertTrue(pauseCalled)
        assertEquals(prevLoop, restoredLoop)
    }

    @Test
    fun `saving moment respects loopAfterSaving flag`() {
        val savedNoLoop = MusicMomentsRepository.saveMoment(
            videoId = "s2", songTitle = "Track", artist = "Artist",
            startMs = 84_000L, endMs = 112_000L, name = "Guitar solo",
        )
        assertNull(MusicMomentsRepository.activeRepeatMoment.value)
        assertEquals(28_000L, savedNoLoop.durationMs)

        MusicMomentsRepository.setRepeatMoment(savedNoLoop)
        assertEquals(savedNoLoop, MusicMomentsRepository.activeRepeatMoment.value)
    }
}
