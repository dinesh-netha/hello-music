package com.music.hellomusic.data.flow

import java.util.Locale

enum class DiscoverySectionKind(val title: String) {
    MADE_FOR_YOU("Made For You"),
    DAILY_MIX("Your Daily Mix"),
    DISCOVER_NEW("Discover Something New"),
    FORGOTTEN_FAVORITES("Forgotten Favorites"),
    BECAUSE_YOU_PLAYED("Because You Played"),
    NIGHT_MIX("Your Night Mix"),
    MORNING_MIX("Your Morning Mix"),
    SIMILAR_ARTISTS("Similar Artists"),
    HIDDEN_GEMS("Hidden Gems"),
    WEEKLY_DISCOVERIES("Your Weekly Discoveries"),
    RECENTLY_RELEASED("Recently Released"),
    CONTINUE_LISTENING("Continue Listening"),
}

data class PersonalizedDiscoverySection(
    val kind: DiscoverySectionKind,
    val title: String,
    /** Transparent, human-readable explanation shown under the section header. */
    val explanation: String,
    val searchQuery: String,
)

/**
 * Phase 9 — On-device personalized section planner with transparent explanations
 * and local fallback queries when external recommendation services are unavailable.
 */
object HelloDiscoverySections {

    fun buildSections(
        preferredLanguages: Set<String>,
        favoriteArtists: List<String> = emptyList(),
        mostPlayedTrackTitle: String? = null,
        mostPlayedArtist: String? = null,
        timeOfDay: TimeOfDayBucket = TimeOfDayBucket.EVENING,
    ): List<PersonalizedDiscoverySection> {
        val langs = preferredLanguages.map { it.trim() }.filter { it.isNotEmpty() }
        val primaryLang = langs.firstOrNull() ?: "English"
        val langSummary = if (langs.isEmpty()) "your taste" else langs.take(3).joinToString(" & ")
        val topArtist = favoriteArtists.firstOrNull() ?: mostPlayedArtist

        val list = ArrayList<PersonalizedDiscoverySection>(8)

        list += PersonalizedDiscoverySection(
            kind = DiscoverySectionKind.MADE_FOR_YOU,
            title = DiscoverySectionKind.MADE_FOR_YOU.title,
            explanation = "Tuned to $langSummary",
            searchQuery = "$primaryLang top hits songs",
        )
        list += PersonalizedDiscoverySection(
            kind = DiscoverySectionKind.DAILY_MIX,
            title = DiscoverySectionKind.DAILY_MIX.title,
            explanation = "Fresh daily blend for $langSummary",
            searchQuery = "${langs.take(2).joinToString(" ").ifBlank { primaryLang }} melody hits",
        )
        if (!mostPlayedTrackTitle.isNullOrBlank()) {
            val by = if (!mostPlayedArtist.isNullOrBlank()) " by $mostPlayedArtist" else ""
            list += PersonalizedDiscoverySection(
                kind = DiscoverySectionKind.BECAUSE_YOU_PLAYED,
                title = "${DiscoverySectionKind.BECAUSE_YOU_PLAYED.title} $mostPlayedTrackTitle",
                explanation = "Similar vibe to $mostPlayedTrackTitle$by",
                searchQuery = "$mostPlayedTrackTitle ${mostPlayedArtist.orEmpty()} similar songs".trim(),
            )
        }
        if (!topArtist.isNullOrBlank()) {
            list += PersonalizedDiscoverySection(
                kind = DiscoverySectionKind.SIMILAR_ARTISTS,
                title = DiscoverySectionKind.SIMILAR_ARTISTS.title,
                explanation = "Inspired by $topArtist",
                searchQuery = "$topArtist radio hits",
            )
        }
        when (timeOfDay) {
            TimeOfDayBucket.MORNING -> list += PersonalizedDiscoverySection(
                kind = DiscoverySectionKind.MORNING_MIX,
                title = DiscoverySectionKind.MORNING_MIX.title,
                explanation = "Upbeat morning picks in $primaryLang",
                searchQuery = "$primaryLang morning feel good songs",
            )
            TimeOfDayBucket.LATE_NIGHT, TimeOfDayBucket.EVENING -> list += PersonalizedDiscoverySection(
                kind = DiscoverySectionKind.NIGHT_MIX,
                title = DiscoverySectionKind.NIGHT_MIX.title,
                explanation = "Calm evening & late-night tracks in $primaryLang",
                searchQuery = "$primaryLang late night chill songs",
            )
            TimeOfDayBucket.AFTERNOON -> Unit
        }
        list += PersonalizedDiscoverySection(
            kind = DiscoverySectionKind.DISCOVER_NEW,
            title = DiscoverySectionKind.DISCOVER_NEW.title,
            explanation = "Unfamiliar cuts outside your heavy rotation",
            searchQuery = "$primaryLang indie underrated songs",
        )
        list += PersonalizedDiscoverySection(
            kind = DiscoverySectionKind.RECENTLY_RELEASED,
            title = DiscoverySectionKind.RECENTLY_RELEASED.title,
            explanation = "Latest releases in $langSummary",
            searchQuery = "new $primaryLang songs ${java.util.Calendar.getInstance().get(java.util.Calendar.YEAR)}",
        )
        list += PersonalizedDiscoverySection(
            kind = DiscoverySectionKind.HIDDEN_GEMS,
            title = DiscoverySectionKind.HIDDEN_GEMS.title,
            explanation = "Deep cuts in $primaryLang",
            searchQuery = "$primaryLang acoustic unplugged gems",
        )
        return list
    }
}
