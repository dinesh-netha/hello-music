package com.music.hellomusic.data.flow

import com.music.hellomusic.data.model.Song
import java.util.Locale

/**
 * Adaptive listening environments for Hello Music 2.0.
 * Each scene tunes discovery queries, target energy, visual intensity, and optional crossfade.
 */
enum class HelloScene(
    val displayName: String,
    val queryKeywords: List<String>,
    val targetEnergy: Float,
    val visualIntensity: Float,
    val suggestedCrossfadeSec: Int,
) {
    NONE("Standard", emptyList(), 0.55f, 1.0f, 0),
    FOCUS("Focus", listOf("instrumental", "lo-fi", "ambient focus"), 0.35f, 0.65f, 6),
    TRAVEL("Travel", listOf("road trip", "feel good", "hits"), 0.70f, 0.90f, 4),
    WORKOUT("Workout", listOf("workout", "high energy", "pump up"), 0.92f, 1.0f, 3),
    RELAX("Relax", listOf("chill", "acoustic", "unplugged"), 0.32f, 0.70f, 6),
    SLEEP("Sleep", listOf("sleep", "calm", "soft piano"), 0.12f, 0.40f, 9),
    PARTY("Party", listOf("party", "dance", "club"), 0.95f, 1.0f, 3),
    ROMANTIC("Romantic", listOf("romantic", "love", "melody"), 0.48f, 0.85f, 6),
    LATE_NIGHT("Late Night", listOf("late night", "midnight", "slowed"), 0.30f, 0.55f, 8),
    CINEMATIC("Cinematic", listOf("cinematic", "soundtrack", "bgm"), 0.68f, 0.95f, 5),
}

/** Controls how strongly Hello Flow favors familiar favorites vs new discoveries. */
enum class HelloDiscoveryLevel(
    val displayName: String,
    val familiarWeight: Float,
    val noveltyWeight: Float,
) {
    FAMILIAR("Familiar", familiarWeight = 1.4f, noveltyWeight = 0.4f),
    BALANCED("Balanced", familiarWeight = 1.0f, noveltyWeight = 1.0f),
    DISCOVER("Discover", familiarWeight = 0.5f, noveltyWeight = 1.6f),
}

/** Time-of-day bucket used as a lightweight contextual signal. */
enum class TimeOfDayBucket(val queryHint: String) {
    MORNING("morning fresh"),
    AFTERNOON("afternoon hits"),
    EVENING("evening vibes"),
    LATE_NIGHT("late night"),
    ;

    companion object {
        fun fromHour(hourOfDay: Int): TimeOfDayBucket = when (hourOfDay) {
            in 5..11 -> MORNING
            in 12..16 -> AFTERNOON
            in 17..21 -> EVENING
            else -> LATE_NIGHT
        }
    }
}

data class HelloFlowContext(
    val preferredLanguages: Set<String> = emptySet(),
    val favoriteArtists: Set<String> = emptySet(),
    val repeatedSongIds: Set<String> = emptySet(),
    val recentlySkippedIds: Set<String> = emptySet(),
    val recentArtistCounts: Map<String, Int> = emptyMap(),
    val playMoreSongIds: Set<String> = emptySet(),
    val showFewerSongIds: Set<String> = emptySet(),
    val blockedSongIds: Set<String> = emptySet(),
    val privateSession: Boolean = false,
    val scene: HelloScene = HelloScene.NONE,
    val discoveryLevel: HelloDiscoveryLevel = HelloDiscoveryLevel.BALANCED,
    val timeOfDay: TimeOfDayBucket = TimeOfDayBucket.EVENING,
)

/**
 * Pure, deterministic ranking & query-generation engine for Hello Flow and Hello Smart Queue.
 * Enforces duplicate suppression, skip penalties, artist spacing, language matching, and discovery balance.
 */
object HelloFlowEngine {

    /** Generates search queries tailored to the listener's languages, active scene, and time of day. */
    fun buildDiscoveryQueries(context: HelloFlowContext, limit: Int = 4): List<String> {
        val languages = context.preferredLanguages.map { it.trim() }.filter { it.isNotEmpty() }
        val sceneTerm = context.scene.queryKeywords.firstOrNull()
        val queries = linkedSetOf<String>()

        if (languages.isNotEmpty()) {
            languages.take(limit).forEach { lang ->
                val q = when {
                    sceneTerm != null -> "$lang $sceneTerm songs"
                    context.discoveryLevel == HelloDiscoveryLevel.DISCOVER -> "$lang indie new songs"
                    else -> "$lang ${context.timeOfDay.queryHint} songs"
                }
                queries += q
            }
        } else {
            val base = sceneTerm ?: context.timeOfDay.queryHint
            queries += "$base music"
            if (context.scene != HelloScene.NONE) {
                queries += "best ${context.scene.displayName.lowercase(Locale.ROOT)} hits"
            }
        }
        return queries.take(limit)
    }

    /**
     * Scores and orders [candidates] while removing duplicates already in [existingIds]
     * and spacing out repeated artists for smooth listening flow.
     */
    fun rankCandidates(
        candidates: List<Song>,
        existingIds: Set<String>,
        context: HelloFlowContext,
        limit: Int = 20,
    ): List<Song> {
        if (candidates.isEmpty() || limit <= 0) return emptyList()

        val favArtistsLower = context.favoriteArtists.map { it.lowercase(Locale.ROOT) }.toSet()
        val langsLower = context.preferredLanguages.map { it.lowercase(Locale.ROOT) }.toSet()

        val scored = candidates
            .distinctBy { it.videoId }
            .filterNot { it.videoId in existingIds || it.videoId in context.blockedSongIds }
            .map { song ->
                var score = 10.0f
                val artistKey = song.artist.trim().lowercase(Locale.ROOT)
                val searchable = "${song.title} ${song.artist} ${song.albumName.orEmpty()}".lowercase(Locale.ROOT)

                if (song.videoId in context.recentlySkippedIds) {
                    score -= 25.0f
                }
                if (song.videoId in context.showFewerSongIds) {
                    score -= 12.0f
                }
                if (song.videoId in context.playMoreSongIds) {
                    score += 8.0f
                }
                if (song.videoId in context.repeatedSongIds) {
                    score += 5.0f * context.discoveryLevel.familiarWeight
                } else {
                    score += 3.0f * context.discoveryLevel.noveltyWeight
                }
                if (artistKey.isNotEmpty() && artistKey in favArtistsLower) {
                    score += 4.5f * context.discoveryLevel.familiarWeight
                }
                val recentArtistCount = context.recentArtistCounts[artistKey] ?: 0
                score -= recentArtistCount * 3.5f

                if (langsLower.any { lang -> lang in searchable }) {
                    score += 4.0f
                }
                if (context.scene != HelloScene.NONE &&
                    context.scene.queryKeywords.any { kw -> kw.lowercase(Locale.ROOT) in searchable }
                ) {
                    score += 3.0f
                }
                song to score
            }
            .sortedByDescending { it.second }
            .map { it.first }

        // Enforce artist spacing: avoid placing the exact same primary artist back-to-back when alternatives exist.
        val result = ArrayList<Song>(minOf(limit, scored.size))
        val deferred = ArrayList<Song>()
        var lastArtist: String? = null
        for (song in scored) {
            if (result.size >= limit) break
            val artist = song.artist.trim().lowercase(Locale.ROOT)
            if (artist.isNotEmpty() && artist == lastArtist) {
                deferred += song
            } else {
                result += song
                lastArtist = artist
            }
        }
        for (song in deferred) {
            if (result.size >= limit) break
            result += song
        }
        return result
    }

    /** Human-readable explanation for "Why am I hearing this?" without fabricating signals. */
    fun explainRecommendation(song: Song, context: HelloFlowContext): String {
        val reasons = ArrayList<String>()
        val artistKey = song.artist.trim().lowercase(Locale.ROOT)
        val searchable = "${song.title} ${song.artist} ${song.albumName.orEmpty()}".lowercase(Locale.ROOT)
        if (song.videoId in context.playMoreSongIds) reasons += "You asked to play more like this"
        if (artistKey.isNotEmpty() && context.favoriteArtists.any { it.equals(song.artist.trim(), ignoreCase = true) }) {
            reasons += "Matches your favorite artist (${song.artist.trim()})"
        }
        if (song.videoId in context.repeatedSongIds) reasons += "One of your repeated tracks"
        val matchedLang = context.preferredLanguages.firstOrNull { it.lowercase(Locale.ROOT) in searchable }
        if (matchedLang != null) reasons += "Matches your $matchedLang preference"
        if (context.scene != HelloScene.NONE) reasons += "Fits your ${context.scene.displayName} scene"
        return if (reasons.isEmpty()) {
            "Selected for your ${context.timeOfDay.queryHint} mix"
        } else {
            reasons.joinToString(" • ")
        }
    }
}
