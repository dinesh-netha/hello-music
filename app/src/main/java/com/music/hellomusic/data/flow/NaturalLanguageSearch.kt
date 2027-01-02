package com.music.hellomusic.data.flow

import java.util.Locale
import kotlin.math.abs

data class ParsedNaturalQuery(
    val isNaturalLanguage: Boolean,
    val effectiveQuery: String,
    val detectedLanguage: String? = null,
    val detectedScene: HelloScene? = null,
    val artistHint: String? = null,
    val decadeHint: String? = null,
)

/**
 * Phase 9 — On-device natural-language music query parser with:
 * - Conversational intent extraction
 * - Bounded Levenshtein typo tolerance ("telgu" -> "Telugu", "romntic" -> "romantic")
 * - Popular Indian & global composer/artist alias expansion ("ARR" -> "A.R. Rahman", "DSP" -> "Devi Sri Prasad")
 * - "Similar to my most-played track" resolution using local listening context
 */
object NaturalLanguageSearch {

    private val conversationalPrefix = Regex(
        """^(?:please\s+)?(?:play|find|search(?:\s+for)?|show(?:\s+me)?|give\s+me|recommend)\s+""",
        RegexOption.IGNORE_CASE,
    )
    private val composerPattern = Regex(
        """(?:composed|sung|music|directed)\s+by\s+([a-zA-Z0-9 .&'-]{2,40})""",
        RegexOption.IGNORE_CASE,
    )
    private val similarMostPlayedPattern = Regex(
        """similar\s+to\s+my\s+most[- ]played\s+(?:track|song)""",
        RegexOption.IGNORE_CASE,
    )
    private val decadePattern = Regex("""\b(19\d0s|20\d0s)\b""", RegexOption.IGNORE_CASE)

    private val knownLanguages = listOf(
        "Telugu", "Hindi", "English", "Malayalam", "Tamil", "Kannada",
        "Punjabi", "Bengali", "Marathi", "Gujarati", "Bhojpuri", "Urdu",
        "Korean", "Japanese", "Spanish", "French",
    )

    private val artistAliases = mapOf(
        "arr" to "A.R. Rahman",
        "ar rahman" to "A.R. Rahman",
        "dsp" to "Devi Sri Prasad",
        "anirudh" to "Anirudh Ravichander",
        "thaman" to "Thaman S",
        "ilaiyaraaja" to "Ilaiyaraaja",
        "ilayaraja" to "Ilaiyaraaja",
        "mm keeravani" to "M.M. Keeravaani",
        "keeravani" to "M.M. Keeravaani",
    )

    private val sceneKeywords = listOf(
        "workout" to HelloScene.WORKOUT,
        "gym" to HelloScene.WORKOUT,
        "energetic" to HelloScene.WORKOUT,
        "romantic" to HelloScene.ROMANTIC,
        "love" to HelloScene.ROMANTIC,
        "relaxing" to HelloScene.RELAX,
        "chill" to HelloScene.RELAX,
        "focus" to HelloScene.FOCUS,
        "study" to HelloScene.FOCUS,
        "sleep" to HelloScene.SLEEP,
        "party" to HelloScene.PARTY,
        "dance" to HelloScene.PARTY,
        "travel" to HelloScene.TRAVEL,
        "road trip" to HelloScene.TRAVEL,
        "late night" to HelloScene.LATE_NIGHT,
        "midnight" to HelloScene.LATE_NIGHT,
        "cinematic" to HelloScene.CINEMATIC,
    )

    private val fillerWords = setOf(
        "play", "find", "search", "for", "my", "me", "the", "a", "an",
        "some", "songs", "song", "tracks", "track", "music", "from",
        "composed", "sung", "directed", "by", "with", "in", "of", "to", "that", "are",
    )

    fun parse(
        rawQuery: String,
        mostPlayedTitle: String? = null,
        mostPlayedArtist: String? = null,
    ): ParsedNaturalQuery {
        val trimmed = rawQuery.trim()
        if (trimmed.isEmpty()) return ParsedNaturalQuery(false, "")

        if (similarMostPlayedPattern.containsMatchIn(trimmed)) {
            val seed = listOfNotNull(
                mostPlayedTitle?.takeIf { it.isNotBlank() },
                mostPlayedArtist?.takeIf { it.isNotBlank() },
                "similar songs",
            ).joinToString(" ").ifBlank { "top hits" }
            return ParsedNaturalQuery(
                isNaturalLanguage = true,
                effectiveQuery = seed,
                artistHint = mostPlayedArtist,
            )
        }

        val rawTokens = trimmed.replace(Regex("[.?!,]+"), " ").split(Regex("\\s+")).filter { it.isNotBlank() }
        // Apply typo tolerance to language & scene tokens (>= 5 chars, edit distance <= 1).
        var fuzzyLanguage: String? = null
        var fuzzyScene: HelloScene? = null
        val correctedTokens = rawTokens.map { tok ->
            val low = tok.lowercase(Locale.ROOT)
            val matchedLang = knownLanguages.firstOrNull { lang ->
                val target = lang.lowercase(Locale.ROOT)
                low == target || (low.length >= 5 && editDistanceAtMostOne(low, target))
            }
            if (matchedLang != null) {
                if (fuzzyLanguage == null) fuzzyLanguage = matchedLang
                return@map matchedLang
            }
            val matchedScenePair = sceneKeywords.firstOrNull { (kw, _) ->
                !kw.contains(' ') && (low == kw || (low.length >= 5 && editDistanceAtMostOne(low, kw)))
            }
            if (matchedScenePair != null) {
                if (fuzzyScene == null) fuzzyScene = matchedScenePair.second
                return@map matchedScenePair.first
            }
            tok
        }

        val normalizedSentence = correctedTokens.joinToString(" ")
        val lower = normalizedSentence.lowercase(Locale.ROOT)
        val hasConversationalVerb = conversationalPrefix.containsMatchIn(trimmed)
        val hasComposerCue = composerPattern.containsMatchIn(trimmed)
        val hasDecadeCue = decadePattern.containsMatchIn(trimmed)
        val detectedScene = fuzzyScene ?: sceneKeywords.firstOrNull { (kw, _) -> kw in lower }?.second
        val detectedLanguage = fuzzyLanguage ?: knownLanguages.firstOrNull { it.lowercase(Locale.ROOT) in lower }

        val isNatural = hasConversationalVerb ||
            hasComposerCue ||
            (rawTokens.size >= 4 && (detectedScene != null || hasDecadeCue || detectedLanguage != null))

        if (!isNatural) {
            val aliasExpanded = artistAliases[trimmed.lowercase(Locale.ROOT)]
            return ParsedNaturalQuery(
                isNaturalLanguage = false,
                effectiveQuery = aliasExpanded ?: trimmed,
                artistHint = aliasExpanded,
            )
        }

        val rawArtist = composerPattern.find(trimmed)
            ?.groupValues
            ?.getOrNull(1)
            ?.trimEnd('.', '?', '!', ',', ' ')
            ?.trim()
        val resolvedArtist = rawArtist?.let { artistAliases[it.lowercase(Locale.ROOT)] ?: it }
        val decadeHint = decadePattern.find(trimmed)?.groupValues?.getOrNull(1)

        val cleanedTokens = correctedTokens.filter { token ->
            token.lowercase(Locale.ROOT) !in fillerWords
        }.map { token ->
            artistAliases[token.lowercase(Locale.ROOT)] ?: token
        }

        val effective = cleanedTokens.joinToString(" ").ifBlank { trimmed }
        return ParsedNaturalQuery(
            isNaturalLanguage = true,
            effectiveQuery = effective,
            detectedLanguage = detectedLanguage,
            detectedScene = detectedScene,
            artistHint = resolvedArtist,
            decadeHint = decadeHint,
        )
    }

    /** Fast O(N) check whether [a] and [b] are within Levenshtein distance <= 1. */
    internal fun editDistanceAtMostOne(a: String, b: String): Boolean {
        if (a == b) return true
        val la = a.length
        val lb = b.length
        if (abs(la - lb) > 1) return false
        var i = 0
        var j = 0
        var edits = 0
        while (i < la && j < lb) {
            if (a[i] == b[j]) {
                i++
                j++
            } else {
                edits++
                if (edits > 1) return false
                when {
                    la > lb -> i++
                    lb > la -> j++
                    else -> {
                        i++
                        j++
                    }
                }
            }
        }
        if (i < la || j < lb) edits++
        return edits <= 1
    }
}
