package com.music.hellomusic.data.intelligence

import com.music.hellomusic.data.stats.ReplaySummary

data class MusicDnaProfile(
    val totalListeningMs: Long,
    val totalPlays: Int,
    val uniqueTrackCount: Int,
    val topArtists: List<Pair<String, Long>>,
    val topTracks: List<Pair<String, Int>>,
    val topGenres: List<Pair<String, Long>>,
    val peakHour: Int?,
    val busiestDay: String?,
    val personalityLabel: String,
    val summaryHighlight: String,
)

/**
 * Derives personal Music DNA strictly from real [ReplaySummary] data.
 * Never fabricates genres, artists, or peaks when listening history is empty.
 */
object MusicDnaAnalyzer {

    fun analyze(summary: ReplaySummary): MusicDnaProfile {
        val totalMs = summary.totalMs
        val totalPlays = summary.totalPlays
        val topArtists = summary.artists
            .take(5)
            .map { it.title to it.ms }
        val topTracks = summary.songs
            .take(5)
            .map { it.song.title to it.plays }
        val topGenres = summary.genres
            .take(5)
            .map { it.title to it.ms }

        val peakHour = summary.hourOfDay
            .withIndex()
            .maxByOrNull { it.value }
            ?.takeIf { it.value > 0L }
            ?.index

        val uniqueTracks = summary.distinctSongs
        val topArtistShare = if (totalMs > 0L && topArtists.isNotEmpty()) {
            topArtists.first().second.toDouble() / totalMs.toDouble()
        } else {
            0.0
        }

        val personality = when {
            totalPlays == 0 -> "Just Getting Started"
            topArtistShare >= 0.40 -> "Devoted Fan"
            peakHour != null && (peakHour >= 22 || peakHour < 5) -> "Night Owl Listener"
            uniqueTracks >= 20 && topArtistShare < 0.18 -> "Eclectic Explorer"
            else -> "Balanced Listener"
        }

        val highlight = when {
            totalPlays == 0 -> "Play songs to build your Music DNA."
            topArtists.isNotEmpty() ->
                "Top artist: ${topArtists.first().first} • ${summary.minutes} min played"
            else -> "$totalPlays plays recorded"
        }

        return MusicDnaProfile(
            totalListeningMs = totalMs,
            totalPlays = totalPlays,
            uniqueTrackCount = uniqueTracks,
            topArtists = topArtists,
            topTracks = topTracks,
            topGenres = topGenres,
            peakHour = peakHour,
            busiestDay = summary.busiestDay,
            personalityLabel = personality,
            summaryHighlight = highlight,
        )
    }
}
