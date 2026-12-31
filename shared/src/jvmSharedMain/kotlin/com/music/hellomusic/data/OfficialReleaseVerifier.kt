package com.music.hellomusic.data

import com.music.hellomusic.data.model.Song
import com.music.hellomusic.data.sources.TrackMatcher
import java.util.Locale
import kotlin.math.abs

/**
 * Multi-signal Official Song Detection, Replacement, and Ranking Engine.
 *
 * Core invariant:
 *   1. Official release authenticity FIRST (never trust "Official Audio"/"Official Video"
 *      in titles alone, and never rely on view count / popularity alone).
 *   2. Highest genuine audio quality SECOND (an official High Quality recording always
 *      outranks an unverified upload claiming to be Lossless).
 *   3. Explicit user intention ALWAYS respected (deliberate selections of slowed+reverb,
 *      bass-boosted, covers, remixes, etc. play verbatim without disabling default filtering).
 *   4. Zero mid-song interruptions (all verification and replacement happen strictly
 *      before playback begins).
 */
object OfficialReleaseVerifier {

    const val MSG_OFFICIAL_UNAVAILABLE = "Official version unavailable"
    const val ACTION_VIEW_OTHER_VERSIONS = "View other versions"

    /** Ordered authenticity priority when audio quality is equivalent. */
    enum class TrustTier(val priority: Int, val isOfficial: Boolean) {
        OFFICIAL_STUDIO_ALBUM(70, true),
        OFFICIAL_SOUNDTRACK(65, true),
        OFFICIAL_ARTIST_AUDIO(60, true),
        OFFICIAL_LABEL_AUDIO(55, true),
        VERIFIED_DISTRIBUTOR(50, true),
        OFFICIAL_TOPIC_AUDIO(45, true),
        OFFICIAL_MUSIC_VIDEO_AUDIO(42, true),
        UNVERIFIED(0, false),
    }

    enum class VerificationVerdict {
        VERIFIED_OFFICIAL,
        UNOFFICIAL_DETECTED,
        UNVERIFIED,
    }

    enum class UnofficialKind {
        FAN_UPLOAD,
        REUPLOAD,
        UNOFFICIAL_LYRIC_VIDEO,
        UNOFFICIAL_MUSIC_VIDEO,
        BASS_BOOSTED,
        SLOWED_REVERB,
        SPED_UP,
        UNOFFICIAL_REMIX,
        MASHUP,
        KARAOKE,
        EIGHT_D_AUDIO,
        LO_FI,
        SCREEN_RECORDED,
        MODIFIED_PITCH,
        COVER,
        FAKE_OFFICIAL_TITLE,
    }

    enum class RecordingVersion {
        ORIGINAL,
        DUBBED,
        REMIX,
        LIVE,
        UNPLUGGED,
        INSTRUMENTAL,
        BGM,
        REPRISE,
        MALE_VERSION,
        FEMALE_VERSION,
        SAD_VERSION,
    }

    /** Metadata bundle used for multi-signal authenticity and recording-identity checks. */
    data class ReleaseCandidate(
        val song: Song,
        val channelName: String = song.artist,
        val isVerifiedArtistProfile: Boolean = false,
        val hasOfficialLabelCredit: Boolean = false,
        val isDistributorProvided: Boolean = false,
        val hasOfficialArtwork: Boolean = false,
        val isrc: String? = null,
        val releaseDate: String? = null,
        val musicDirector: String? = null,
        val composer: String? = null,
        val language: String? = null,
        val durationSec: Int? = TrackMatcher.secondsOf(song.durationText),
        val viewCount: Long? = null,
        val metadataSource: MetadataSourceKind? = null,
        val isOfficialSoundtrack: Boolean = false,
        val isOfficialStudioAlbum: Boolean = false,
        val claimedLossless: Boolean = false,
        val verifiedLossless: Boolean = false,
    )

    data class VerificationResult(
        val candidate: ReleaseCandidate,
        val verdict: VerificationVerdict,
        val trustTier: TrustTier,
        val confidence: Int,
        val version: RecordingVersion,
        val detectedLanguage: String?,
        val unofficialFlags: Set<UnofficialKind>,
        val fakeOfficialTitleClaim: Boolean,
        val reasons: List<String>,
    ) {
        val isVerifiedOfficial: Boolean get() = verdict == VerificationVerdict.VERIFIED_OFFICIAL
        val isDedicatedAudio: Boolean
            get() = !candidate.song.isVideo && trustTier != TrustTier.OFFICIAL_MUSIC_VIDEO_AUDIO
    }

    /**
     * Explicit user intent for a single track selection (or playlist/queue context).
     * Never permanently mutates global official-song filtering.
     */
    data class UserIntent(
        val allowsUnofficial: Boolean,
        val requestedKinds: Set<UnofficialKind> = emptySet(),
        val preserveForQueueContext: Boolean = false,
    ) {
        val resetAfterCurrentTrack: Boolean get() = !preserveForQueueContext

        companion object {
            val DEFAULT_OFFICIAL_ONLY = UserIntent(allowsUnofficial = false)
        }
    }

    sealed class ResolutionResult {
        data class PlayVerifiedOfficial(
            val selected: VerificationResult,
            val replacedFrom: ReleaseCandidate? = null,
        ) : ResolutionResult()

        data class PlaySelectedIntentionally(
            val selected: ReleaseCandidate,
            val intent: UserIntent,
        ) : ResolutionResult()

        data class OfficialVersionUnavailable(
            val original: ReleaseCandidate,
            val message: String = MSG_OFFICIAL_UNAVAILABLE,
            val actionLabel: String = ACTION_VIEW_OTHER_VERSIONS,
        ) : ResolutionResult()

        /** Returned when playback has already started so nothing is ever replaced mid-song. */
        data class KeepCurrentLocked(
            val current: ReleaseCandidate,
        ) : ResolutionResult()
    }

    private val OFFICIAL_TITLE_CLAIM_REGEX = Regex(
        "\\b(?:official\\s*(?:audio|video|music\\s*video|mv|track|song|lyric\\s*video)|full\\s*song\\s*official)\\b",
        RegexOption.IGNORE_CASE,
    )

    private val UNOFFICIAL_PATTERNS: List<Pair<UnofficialKind, Regex>> = listOf(
        UnofficialKind.SLOWED_REVERB to Regex("\\b(?:slowed\\s*(?:\\+|&|and|n)?\\s*reverb|slowed|reverb)\\b", RegexOption.IGNORE_CASE),
        UnofficialKind.BASS_BOOSTED to Regex("\\bbass\\s*boosted\\b|\\bextra\\s*bass\\b", RegexOption.IGNORE_CASE),
        UnofficialKind.SPED_UP to Regex("\\b(?:sped\\s*up|speed\\s*up|nightcore)\\b", RegexOption.IGNORE_CASE),
        UnofficialKind.EIGHT_D_AUDIO to Regex("\\b(?:8d|3d|16d)\\s*(?:audio|song|music)?\\b", RegexOption.IGNORE_CASE),
        UnofficialKind.LO_FI to Regex("\\blo[\\s-]?fi\\b", RegexOption.IGNORE_CASE),
        UnofficialKind.KARAOKE to Regex("\\bkaraoke\\b|\\bminus\\s*one\\b", RegexOption.IGNORE_CASE),
        UnofficialKind.MASHUP to Regex("\\bmashup\\b|\\bmedley\\b", RegexOption.IGNORE_CASE),
        UnofficialKind.COVER to Regex("\\bcover(?:ed)?\\b|\\bunplugged\\s+cover\\b|\\b(?:piano|guitar|violin|flute)\\s+cover\\b", RegexOption.IGNORE_CASE),
        UnofficialKind.UNOFFICIAL_REMIX to Regex("\\b(?:dj\\s*remix|fan\\s*(?:made\\s*)?remix|unofficial\\s*remix|club\\s*mix|bootleg\\s*mix|dj\\s*mix)\\b", RegexOption.IGNORE_CASE),
        UnofficialKind.FAN_UPLOAD to Regex("\\b(?:fan\\s*(?:upload|made|edit|club|page|video)|tribute\\s*video|whatsapp\\s*status|status\\s*video)\\b", RegexOption.IGNORE_CASE),
        UnofficialKind.REUPLOAD to Regex("\\b(?:re-?upload(?:ed)?|mirror\\s*upload|backup\\s*upload)\\b", RegexOption.IGNORE_CASE),
        UnofficialKind.UNOFFICIAL_LYRIC_VIDEO to Regex("\\b(?:lyric(?:s|al)?\\s*video|with\\s+lyrics|lyrics?)\\b", RegexOption.IGNORE_CASE),
        UnofficialKind.SCREEN_RECORDED to Regex("\\b(?:screen\\s*record(?:ed|ing)?|recorded\\s+from\\s+tv|cam\\s*rip)\\b", RegexOption.IGNORE_CASE),
        UnofficialKind.MODIFIED_PITCH to Regex("\\b(?:chipmunk|pitched\\s*(?:up|down)|pitch\\s*shift|helium\\s*voice)\\b", RegexOption.IGNORE_CASE),
    )

    private val UNOFFICIAL_CHANNEL_REGEX = Regex(
        "\\b(?:fan\\s*club|fan\\s*page|fan\\s*made|re-?upload|edits?|lyrics?|lyric\\s*video|karaoke|covers?|reaction|status|whatsapp|lofi|lo-?fi|slowed|reverb|8d|3d|nightcore|dj\\s*remix|mashup|parody|spoof|tribute|unofficial|screen\\s*record|bgm\\s*world)\\b",
        RegexOption.IGNORE_CASE,
    )

    private val SOUNDTRACK_REGEX = Regex(
        "\\b(?:original\\s+motion\\s+picture\\s+soundtrack|motion\\s+picture\\s+soundtrack|soundtrack|ost|from\\s+[\"“'][^\"”']+[\"”'])\\b",
        RegexOption.IGNORE_CASE,
    )

    private val DUBBED_REGEX = Regex("\\b(?:dubbed|dub\\s+version|official\\s+dub)\\b", RegexOption.IGNORE_CASE)
    private val REMIX_REGEX = Regex("\\bremix(?:ed|es)?\\b", RegexOption.IGNORE_CASE)
    private val LIVE_REGEX = Regex("\\b(?:live\\s+(?:at|from|in|on|performance|session|version|concert)|in\\s+concert|[(\\[]\\s*live\\b)\\b", RegexOption.IGNORE_CASE)
    private val UNPLUGGED_REGEX = Regex("\\b(?:unplugged|acoustic)\\b", RegexOption.IGNORE_CASE)
    private val INSTRUMENTAL_REGEX = Regex("\\binstrumental\\b", RegexOption.IGNORE_CASE)
    private val BGM_REGEX = Regex("\\b(?:bgm|background\\s*score|theme\\s*music|score\\s*suite|original\\s*score)\\b", RegexOption.IGNORE_CASE)
    private val REPRISE_REGEX = Regex("\\breprise\\b", RegexOption.IGNORE_CASE)
    private val MALE_VERSION_REGEX = Regex("\\bmale\\s+version\\b", RegexOption.IGNORE_CASE)
    private val FEMALE_VERSION_REGEX = Regex("\\bfemale\\s+version\\b", RegexOption.IGNORE_CASE)
    private val SAD_VERSION_REGEX = Regex("\\bsad\\s+version\\b", RegexOption.IGNORE_CASE)

    private val EXPLICIT_UNOFFICIAL_QUERY_REGEX = Regex(
        "\\b(?:unofficial|independent\\s+upload|fan\\s*made|fan\\s*remix)\\b",
        RegexOption.IGNORE_CASE,
    )

    /** Detects whether the user deliberately asked for an unofficial/alternate version. */
    fun detectUserIntent(
        queryOrTitle: String?,
        explicitUnofficialToggle: Boolean = false,
        preserveForQueueContext: Boolean = false,
    ): UserIntent {
        if (queryOrTitle.isNullOrBlank()) {
            return UserIntent(
                allowsUnofficial = explicitUnofficialToggle,
                preserveForQueueContext = preserveForQueueContext && explicitUnofficialToggle,
            )
        }
        val matched = UNOFFICIAL_PATTERNS
            .filter { (_, rx) -> rx.containsMatchIn(queryOrTitle) }
            .map { it.first }
            .toSet()
        val hasGenericUnofficial = EXPLICIT_UNOFFICIAL_QUERY_REGEX.containsMatchIn(queryOrTitle)
        val allows = explicitUnofficialToggle || matched.isNotEmpty() || hasGenericUnofficial
        return UserIntent(
            allowsUnofficial = allows,
            requestedKinds = matched,
            preserveForQueueContext = preserveForQueueContext && allows,
        )
    }

    /** Classifies the recording version so distinct takes are never cross-replaced. */
    fun detectVersion(title: String, albumName: String? = null): RecordingVersion {
        val text = "$title ${albumName.orEmpty()}"
        return when {
            INSTRUMENTAL_REGEX.containsMatchIn(text) -> RecordingVersion.INSTRUMENTAL
            BGM_REGEX.containsMatchIn(text) -> RecordingVersion.BGM
            REPRISE_REGEX.containsMatchIn(text) -> RecordingVersion.REPRISE
            MALE_VERSION_REGEX.containsMatchIn(text) -> RecordingVersion.MALE_VERSION
            FEMALE_VERSION_REGEX.containsMatchIn(text) -> RecordingVersion.FEMALE_VERSION
            SAD_VERSION_REGEX.containsMatchIn(text) -> RecordingVersion.SAD_VERSION
            DUBBED_REGEX.containsMatchIn(text) -> RecordingVersion.DUBBED
            LIVE_REGEX.containsMatchIn(text) -> RecordingVersion.LIVE
            UNPLUGGED_REGEX.containsMatchIn(text) -> RecordingVersion.UNPLUGGED
            REMIX_REGEX.containsMatchIn(text) -> RecordingVersion.REMIX
            else -> RecordingVersion.ORIGINAL
        }
    }

    /** Detects canonical language tag for Indian & international tracks. */
    fun detectLanguage(candidate: ReleaseCandidate): String? {
        candidate.language?.trim()?.takeIf { it.isNotBlank() }?.let { raw ->
            OfficialMetadataParser.normalizeLanguage(raw)?.lowercase(Locale.ROOT)?.let { return it }
            return raw.lowercase(Locale.ROOT)
        }
        val core = OfficialMusicVideoMatcher.cleanCoreTitle(candidate.song.title)
        val text = "${candidate.song.title} ${candidate.song.albumName.orEmpty()} ${candidate.channelName}"
        return OfficialMusicVideoMatcher.detectLanguageTag(text, core)?.lowercase(Locale.ROOT)
    }

    /**
     * Evaluates a single candidate using multiple authenticity signals.
     * Never marks a song official solely from "Official Audio"/"Official Video" in the
     * title or from high view counts.
     */
    fun evaluate(candidate: ReleaseCandidate): VerificationResult {
        val title = candidate.song.title
        val channel = candidate.channelName.trim()
        val album = candidate.song.albumName.orEmpty()
        val combinedTitleAndChannel = "$title $channel"
        val reasons = mutableListOf<String>()

        val unofficialFlags = mutableSetOf<UnofficialKind>()
        for ((kind, rx) in UNOFFICIAL_PATTERNS) {
            if (rx.containsMatchIn(title) || (kind != UnofficialKind.UNOFFICIAL_LYRIC_VIDEO && rx.containsMatchIn(channel))) {
                unofficialFlags += kind
            }
        }
        val channelIsUnofficial = UNOFFICIAL_CHANNEL_REGEX.containsMatchIn(channel)
        if (channelIsUnofficial && unofficialFlags.isEmpty()) {
            unofficialFlags += if (candidate.song.isVideo) UnofficialKind.UNOFFICIAL_MUSIC_VIDEO else UnofficialKind.FAN_UPLOAD
        }

        val claimsOfficialTitle = OFFICIAL_TITLE_CLAIM_REGEX.containsMatchIn(title)
        val isTopic = channel.endsWith(" - Topic", ignoreCase = true)
        val matchedChannelTier = OfficialMusicVideoMatcher.classifyOfficialChannel(channel, candidate.song.artist)
        val isOfficialSourceChannel = isTopic ||
            candidate.isVerifiedArtistProfile ||
            candidate.hasOfficialLabelCredit ||
            candidate.isDistributorProvided ||
            matchedChannelTier != null

        val hasDdexOrAuthoritativeMeta = candidate.metadataSource == MetadataSourceKind.YOUTUBE_DDEX ||
            candidate.metadataSource == MetadataSourceKind.YOUTUBE_MUSIC_CREDITS ||
            candidate.metadataSource == MetadataSourceKind.OFFICIAL_LABEL_CREDITS ||
            candidate.metadataSource == MetadataSourceKind.APPLE_MUSIC ||
            candidate.metadataSource == MetadataSourceKind.MUSICBRAINZ
        val hasIsrc = !candidate.isrc.isNullOrBlank() && candidate.isrc.trim().length >= 10
        val hasValidReleaseDate = OfficialMetadataParser.parseStrictIsoDate(candidate.releaseDate) != null
        val isSoundtrack = candidate.isOfficialSoundtrack || SOUNDTRACK_REGEX.containsMatchIn("$title $album")
        val isStudioAlbum = candidate.isOfficialStudioAlbum ||
            (!candidate.song.isVideo && !isSoundtrack && album.isNotBlank() && isOfficialSourceChannel && !channelIsUnofficial)

        // Title-only "Official Audio"/"Official Video" with no verified channel/metadata is a fake claim.
        val fakeOfficialTitleClaim = claimsOfficialTitle &&
            (!isOfficialSourceChannel || channelIsUnofficial) &&
            !hasDdexOrAuthoritativeMeta &&
            !hasIsrc
        if (fakeOfficialTitleClaim) {
            unofficialFlags += UnofficialKind.FAKE_OFFICIAL_TITLE
            reasons += "Title claims official status without verified channel or distributor metadata"
        }

        var trustTier = TrustTier.UNVERIFIED
        if (!channelIsUnofficial) {
            trustTier = when {
                candidate.song.isVideo && isOfficialSourceChannel -> TrustTier.OFFICIAL_MUSIC_VIDEO_AUDIO
                isStudioAlbum && (hasDdexOrAuthoritativeMeta || hasIsrc || matchedChannelTier != null || candidate.isVerifiedArtistProfile || candidate.hasOfficialLabelCredit) ->
                    TrustTier.OFFICIAL_STUDIO_ALBUM
                isSoundtrack && isOfficialSourceChannel -> TrustTier.OFFICIAL_SOUNDTRACK
                !candidate.song.isVideo && candidate.isVerifiedArtistProfile -> TrustTier.OFFICIAL_ARTIST_AUDIO
                !candidate.song.isVideo && (candidate.hasOfficialLabelCredit || matchedChannelTier == OfficialMusicVideoMatcher.SourceTier.OFFICIAL_LABEL_OR_STUDIO) ->
                    TrustTier.OFFICIAL_LABEL_AUDIO
                !candidate.song.isVideo && (candidate.isDistributorProvided || hasIsrc || candidate.metadataSource == MetadataSourceKind.YOUTUBE_DDEX || matchedChannelTier == OfficialMusicVideoMatcher.SourceTier.OFFICIAL_DISTRIBUTOR) ->
                    TrustTier.VERIFIED_DISTRIBUTOR
                !candidate.song.isVideo && isTopic -> TrustTier.OFFICIAL_TOPIC_AUDIO
                !candidate.song.isVideo && matchedChannelTier == OfficialMusicVideoMatcher.SourceTier.OFFICIAL_ARTIST ->
                    TrustTier.OFFICIAL_ARTIST_AUDIO
                else -> TrustTier.UNVERIFIED
            }
        }

        // Compute multi-signal confidence (never uses viewCount!)
        var confidence = trustTier.priority
        if (hasDdexOrAuthoritativeMeta) {
            confidence += 12
            reasons += "Authoritative metadata (${candidate.metadataSource})"
        }
        if (hasIsrc) {
            confidence += 10
            reasons += "ISRC present"
        }
        if (hasValidReleaseDate) confidence += 6
        if (candidate.hasOfficialArtwork) confidence += 6
        if (!candidate.musicDirector.isNullOrBlank() || !candidate.composer.isNullOrBlank()) confidence += 5
        if (album.isNotBlank()) confidence += 4
        if (candidate.durationSec != null && candidate.durationSec >= 45) confidence += 4
        if (candidate.verifiedLossless) confidence += 5

        // Unofficial modifications strictly disqualify the upload from being verified official.
        val hasDisqualifyingUnofficialFlag = unofficialFlags.isNotEmpty()
        if (hasDisqualifyingUnofficialFlag) {
            reasons += "Unofficial signals: ${unofficialFlags.joinToString()}"
            confidence = (confidence - 60).coerceAtLeast(0)
        }

        // Require multiple converging signals (channel/trust tier alone is strong; unknown channels never pass).
        val verdict = when {
            hasDisqualifyingUnofficialFlag -> VerificationVerdict.UNOFFICIAL_DETECTED
            trustTier.isOfficial && confidence >= MIN_OFFICIAL_CONFIDENCE -> VerificationVerdict.VERIFIED_OFFICIAL
            trustTier == TrustTier.UNVERIFIED -> VerificationVerdict.UNVERIFIED
            else -> VerificationVerdict.UNVERIFIED
        }

        val version = detectVersion(title, album)
        val detectedLang = detectLanguage(candidate)

        if (verdict == VerificationVerdict.VERIFIED_OFFICIAL) {
            reasons += "Verified as $trustTier (confidence=${confidence.coerceAtMost(100)})"
        } else if (channel.isBlank() && !isOfficialSourceChannel) {
            reasons += "Missing verified channel/source provenance"
        }

        // Guard against misleading view-count heuristics (explicitly not counted)
        if (candidate.viewCount != null && candidate.viewCount > 10_000_000L && verdict != VerificationVerdict.VERIFIED_OFFICIAL) {
            reasons += "High view count ignored without official authenticity signals"
        }

        return VerificationResult(
            candidate = candidate,
            verdict = verdict,
            trustTier = if (verdict == VerificationVerdict.VERIFIED_OFFICIAL) trustTier else TrustTier.UNVERIFIED,
            confidence = confidence.coerceIn(0, 100),
            version = version,
            detectedLanguage = detectedLang,
            unofficialFlags = unofficialFlags,
            fakeOfficialTitleClaim = fakeOfficialTitleClaim,
            reasons = reasons,
        )
    }

    /**
     * Checks whether [candidateEval] is the exact same recording as [targetEval].
     * Enforces strict Indian/international language integrity and version separation.
     */
    fun isExactRecordingMatch(
        targetEval: VerificationResult,
        candidateEval: VerificationResult,
        durationToleranceSec: Int = 15,
    ): Boolean {
        val target = targetEval.candidate
        val candidate = candidateEval.candidate

        // 1. Strict language integrity (Telugu must NEVER match Tamil/Hindi/Kannada/Malayalam)
        val targetLang = targetEval.detectedLanguage
        val candLang = candidateEval.detectedLanguage
        if (targetLang != null && candLang != null && targetLang != candLang) return false

        // 2. Preserve exact version (original/dubbed/remix/live/instrumental/BGM/reprise/male/female)
        if (targetEval.version != candidateEval.version) return false

        // 3. ISRC exact match short-circuits title/duration ambiguity when both exist
        val targetIsrc = target.isrc?.trim()?.uppercase(Locale.ROOT)?.takeIf { it.length >= 10 }
        val candIsrc = candidate.isrc?.trim()?.uppercase(Locale.ROOT)?.takeIf { it.length >= 10 }
        if (targetIsrc != null && candIsrc != null) {
            return targetIsrc == candIsrc
        }

        // 4. Core title match
        val targetCore = OfficialMusicVideoMatcher.normalizeForMatch(
            stripUnofficialSuffixes(OfficialMusicVideoMatcher.cleanCoreTitle(target.song.title)),
        )
        val candCore = OfficialMusicVideoMatcher.normalizeForMatch(
            OfficialMusicVideoMatcher.cleanCoreTitle(candidate.song.title),
        )
        if (targetCore.isBlank() || candCore.isBlank()) return false
        if (targetCore != candCore && !sameCoreTokens(targetCore, candCore)) return false

        // 5. Artist / composer / album identity gate
        val targetArtists = OfficialMusicVideoMatcher.splitArtistNames(target.song.artist)
        val candCombined = OfficialMusicVideoMatcher.normalizeForMatch(
            "${candidate.song.artist} ${candidate.channelName} ${candidate.song.albumName.orEmpty()} ${candidate.composer.orEmpty()} ${candidate.musicDirector.orEmpty()}",
        )
        val artistMatches = targetArtists.any { a ->
            a.length >= 2 && OfficialMusicVideoMatcher.containsWholeTerm(candCombined, a)
        }
        val targetAlbum = target.song.albumName
            ?.let { OfficialMusicVideoMatcher.normalizeForMatch(OfficialMusicVideoMatcher.cleanCoreTitle(it)) }
            .orEmpty()
        val albumMatches = targetAlbum.length >= 3 &&
            targetAlbum != targetCore &&
            OfficialMusicVideoMatcher.containsWholeTerm(candCombined, targetAlbum)
        if (!artistMatches && !albumMatches) return false

        // 6. Duration match (looser if target is slowed/sped-up/edited unofficial upload)
        val targetIsTimeAltered = targetEval.unofficialFlags.any {
            it == UnofficialKind.SLOWED_REVERB || it == UnofficialKind.SPED_UP || it == UnofficialKind.MODIFIED_PITCH
        }
        val tSec = target.durationSec
        val cSec = candidate.durationSec
        if (!targetIsTimeAltered && tSec != null && cSec != null && tSec > 0 && cSec > 0) {
            if (abs(tSec - cSec) > durationToleranceSec) return false
        }

        return true
    }

    /**
     * Ranks candidates with the strict rule:
     *   1. Verified official release FIRST (official HQ beats unverified "Lossless")
     *   2. Highest genuine audio quality SECOND (provided by [qualityRankOf])
     *   3. Official source tier priority THIRD (studio album > soundtrack > artist > label > distributor > Topic > MV)
     *   4. Multi-signal confidence FOURTH
     */
    fun rankCandidates(
        candidates: List<ReleaseCandidate>,
        qualityRankOf: (ReleaseCandidate) -> Int = { defaultQualityRank(it) },
    ): List<VerificationResult> = candidates
        .map(::evaluate)
        .sortedWith(
            compareByDescending<VerificationResult> { it.isVerifiedOfficial }
                .thenByDescending { qualityRankOf(it.candidate) }
                .thenByDescending { it.trustTier.priority }
                .thenByDescending { it.confidence },
        )

    /**
     * Filters and deduplicates candidates for default automatic surfaces
     * (recommendations, home shelves, radio, autoplay, smart playlists, shuffle, AutoMix).
     *
     * Only verified official releases pass through. Duplicate uploads of the same
     * recording collapse to the single highest-quality, highest-trust official copy.
     */
    fun filterForAutoQueue(
        candidates: List<ReleaseCandidate>,
        expectedLanguage: String? = null,
        qualityRankOf: (ReleaseCandidate) -> Int = { defaultQualityRank(it) },
    ): List<VerificationResult> {
        val wantLang = expectedLanguage?.trim()?.lowercase(Locale.ROOT)?.takeIf { it.isNotBlank() }
        val ranked = rankCandidates(candidates, qualityRankOf)
            .filter { it.isVerifiedOfficial }
            .filter { eval ->
                wantLang == null || eval.detectedLanguage == null || eval.detectedLanguage == wantLang
            }

        val seenKeys = mutableSetOf<String>()
        val result = mutableListOf<VerificationResult>()
        for (eval in ranked) {
            val key = deduplicationKey(eval)
            if (seenKeys.add(key)) {
                result += eval
            }
        }
        return result
    }

    /**
     * Executes the complete pre-playback verification & replacement pipeline.
     *
     * If [playbackAlreadyStarted] is true, returns [ResolutionResult.KeepCurrentLocked]
     * immediately so active playback is never interrupted or swapped mid-song.
     */
    fun resolveForPlayback(
        selected: ReleaseCandidate,
        candidates: List<ReleaseCandidate>,
        userIntent: UserIntent = UserIntent.DEFAULT_OFFICIAL_ONLY,
        qualityRankOf: (ReleaseCandidate) -> Int = { defaultQualityRank(it) },
        playbackAlreadyStarted: Boolean = false,
    ): ResolutionResult {
        // Zero mid-song interruptions rule.
        if (playbackAlreadyStarted) {
            return ResolutionResult.KeepCurrentLocked(selected)
        }

        // Respect explicit user intention to play an unofficial/alternate version verbatim.
        if (userIntent.allowsUnofficial) {
            return ResolutionResult.PlaySelectedIntentionally(selected, userIntent)
        }

        val selectedEval = evaluate(selected)
        val rankedMatchingOfficial = rankCandidates(candidates + selected, qualityRankOf)
            .filter { it.isVerifiedOfficial }
            .filter { cand ->
                cand.candidate.song.videoId == selected.song.videoId && selectedEval.isVerifiedOfficial ||
                    isExactRecordingMatch(selectedEval, cand)
            }

        val bestOfficial = rankedMatchingOfficial.firstOrNull()
        if (bestOfficial != null) {
            val replaced = if (bestOfficial.candidate.song.videoId != selected.song.videoId) selected else null
            return ResolutionResult.PlayVerifiedOfficial(
                selected = bestOfficial,
                replacedFrom = replaced,
            )
        }

        // Never silently play an unofficial substitute.
        return ResolutionResult.OfficialVersionUnavailable(original = selected)
    }

    /** Default genuine quality rank — ignores unverified/fake lossless claims. */
    fun defaultQualityRank(candidate: ReleaseCandidate): Int = when {
        candidate.verifiedLossless -> 300
        candidate.claimedLossless && !candidate.verifiedLossless -> 50 // Never reward unverified "Lossless"
        !candidate.song.isVideo -> 150
        else -> 100
    }

    private fun deduplicationKey(eval: VerificationResult): String {
        val core = OfficialMusicVideoMatcher.normalizeForMatch(
            OfficialMusicVideoMatcher.cleanCoreTitle(eval.candidate.song.title),
        )
        val primaryArtist = OfficialMusicVideoMatcher.splitArtistNames(eval.candidate.song.artist)
            .firstOrNull()
            .orEmpty()
        val lang = eval.detectedLanguage ?: "unknown"
        return "$core|$primaryArtist|${eval.version.name}|$lang"
    }

    private fun stripUnofficialSuffixes(title: String): String {
        var cleaned = title
        for ((_, rx) in UNOFFICIAL_PATTERNS) {
            cleaned = cleaned.replace(rx, " ")
        }
        cleaned = cleaned.replace(OFFICIAL_TITLE_CLAIM_REGEX, " ")
        return cleaned.replace(Regex("\\s*[(\\[][^)\\]]*[)\\]]\\s*"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    private fun sameCoreTokens(a: String, b: String): Boolean {
        val aTokens = a.split(' ').filter { it.length >= 2 }.toSet()
        val bTokens = b.split(' ').filter { it.length >= 2 }.toSet()
        if (aTokens.isEmpty() || bTokens.isEmpty()) return false
        val intersection = aTokens.intersect(bTokens).size
        return intersection == aTokens.size && intersection == bTokens.size
    }

    private const val MIN_OFFICIAL_CONFIDENCE = 45
}
