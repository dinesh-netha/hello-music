package com.music.hellomusic.data

import com.music.hellomusic.data.OfficialReleaseVerifier.RecordingVersion
import com.music.hellomusic.data.OfficialReleaseVerifier.ReleaseCandidate
import com.music.hellomusic.data.OfficialReleaseVerifier.ResolutionResult
import com.music.hellomusic.data.OfficialReleaseVerifier.TrustTier
import com.music.hellomusic.data.OfficialReleaseVerifier.UnofficialKind
import com.music.hellomusic.data.OfficialReleaseVerifier.VerificationVerdict
import com.music.hellomusic.data.model.Song
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

class OfficialReleaseVerifierTest {

    private fun song(
        id: String,
        title: String,
        artist: String,
        album: String? = null,
        duration: String? = "3:30",
        isVideo: Boolean = false,
    ) = Song(
        videoId = id,
        title = title,
        artist = artist,
        thumbnailUrl = null,
        durationText = duration,
        albumName = album,
        isVideo = isVideo,
    )

    @Test
    fun `fake official audio title on untrusted channel is rejected`() {
        val fake = ReleaseCandidate(
            song = song("fake1", "Naatu Naatu (Official Audio)", "Rahul Sipligunj, Kaala Bhairava", duration = "3:35"),
            channelName = "Random Uploader 99",
            viewCount = 50_000_000L,
        )
        val result = OfficialReleaseVerifier.evaluate(fake)
        assertEquals(VerificationVerdict.UNOFFICIAL_DETECTED, result.verdict)
        assertTrue(result.fakeOfficialTitleClaim)
        assertTrue(UnofficialKind.FAKE_OFFICIAL_TITLE in result.unofficialFlags)
    }

    @Test
    fun `official release with fewer views beats unofficial upload with huge view count`() {
        val unofficialViral = ReleaseCandidate(
            song = song("uno1", "Butta Bomma - Lyrical Video", "Viral Music Edits", "Ala Vaikunthapurramuloo", "3:18"),
            channelName = "Viral Music Edits",
            viewCount = 250_000_000L,
        )
        val official = ReleaseCandidate(
            song = song("off1", "Butta Bomma", "Armaan Malik, Thaman S", "Ala Vaikunthapurramuloo", "3:18"),
            channelName = "Aditya Music",
            hasOfficialLabelCredit = true,
            isOfficialSoundtrack = true,
            hasOfficialArtwork = true,
            isrc = "INA012000123",
            releaseDate = "2020-01-12",
            viewCount = 120_000L,
        )

        val ranked = OfficialReleaseVerifier.rankCandidates(listOf(unofficialViral, official))
        assertEquals("off1", ranked.first().candidate.song.videoId)
        assertTrue(ranked.first().isVerifiedOfficial)
        assertFalse(ranked.last().isVerifiedOfficial)
    }

    @Test
    fun `indian language integrity blocks cross-language replacement`() {
        val teluguUnofficial = ReleaseCandidate(
            song = song("te_uno", "Oo Antava (Telugu) Slowed + Reverb", "Telugu Vibes", "Pushpa", "4:10"),
            channelName = "Telugu Vibes",
            language = "Telugu",
        )
        val hindiOfficial = ReleaseCandidate(
            song = song("hi_off", "Oo Antava", "Indravathi Chauhan, Devi Sri Prasad", "Pushpa (Hindi)", "3:43"),
            channelName = "T-Series",
            hasOfficialLabelCredit = true,
            isOfficialSoundtrack = true,
            language = "Hindi",
        )
        val tamilOfficial = ReleaseCandidate(
            song = song("ta_off", "Oo Antava", "Indravathi Chauhan, Devi Sri Prasad", "Pushpa (Tamil)", "3:43"),
            channelName = "Aditya Music",
            hasOfficialLabelCredit = true,
            isOfficialSoundtrack = true,
            language = "Tamil",
        )
        val teluguOfficial = ReleaseCandidate(
            song = song("te_off", "Oo Antava", "Indravathi Chauhan, Devi Sri Prasad", "Pushpa (Telugu)", "3:43"),
            channelName = "Aditya Music",
            hasOfficialLabelCredit = true,
            isOfficialSoundtrack = true,
            language = "Telugu",
        )

        // With only Hindi and Tamil available, Telugu track MUST NOT be replaced with them.
        val unavailable = OfficialReleaseVerifier.resolveForPlayback(
            selected = teluguUnofficial,
            candidates = listOf(hindiOfficial, tamilOfficial),
        )
        assertIs<ResolutionResult.OfficialVersionUnavailable>(unavailable)
        assertEquals(OfficialReleaseVerifier.MSG_OFFICIAL_UNAVAILABLE, unavailable.message)
        assertEquals(OfficialReleaseVerifier.ACTION_VIEW_OTHER_VERSIONS, unavailable.actionLabel)

        // With matching Telugu official available, it replaces cleanly.
        val resolved = OfficialReleaseVerifier.resolveForPlayback(
            selected = teluguUnofficial,
            candidates = listOf(hindiOfficial, tamilOfficial, teluguOfficial),
        )
        val play = assertIs<ResolutionResult.PlayVerifiedOfficial>(resolved)
        assertEquals("te_off", play.selected.candidate.song.videoId)
        assertEquals("te_uno", play.replacedFrom?.song?.videoId)
    }

    @Test
    fun `different versions of the same movie song are never cross-replaced`() {
        val original = OfficialReleaseVerifier.evaluate(
            ReleaseCandidate(
                song = song("orig", "Kesariya", "Arijit Singh", "Brahmastra", "4:28"),
                channelName = "Sony Music India",
                hasOfficialLabelCredit = true,
            ),
        )
        val reprise = OfficialReleaseVerifier.evaluate(
            ReleaseCandidate(
                song = song("rep", "Kesariya (Reprise)", "Arijit Singh", "Brahmastra", "4:28"),
                channelName = "Sony Music India",
                hasOfficialLabelCredit = true,
            ),
        )
        val female = OfficialReleaseVerifier.evaluate(
            ReleaseCandidate(
                song = song("fem", "Kesariya (Female Version)", "Shreya Ghoshal", "Brahmastra", "4:28"),
                channelName = "Sony Music India",
                hasOfficialLabelCredit = true,
            ),
        )
        val instrumental = OfficialReleaseVerifier.evaluate(
            ReleaseCandidate(
                song = song("inst", "Kesariya (Instrumental)", "Pritam", "Brahmastra", "4:28"),
                channelName = "Sony Music India",
                hasOfficialLabelCredit = true,
            ),
        )
        val bgm = OfficialReleaseVerifier.evaluate(
            ReleaseCandidate(
                song = song("bgm", "Kesariya (Background Score)", "Pritam", "Brahmastra", "4:28"),
                channelName = "Sony Music India",
                hasOfficialLabelCredit = true,
            ),
        )

        assertEquals(RecordingVersion.ORIGINAL, original.version)
        assertEquals(RecordingVersion.REPRISE, reprise.version)
        assertEquals(RecordingVersion.FEMALE_VERSION, female.version)
        assertEquals(RecordingVersion.INSTRUMENTAL, instrumental.version)
        assertEquals(RecordingVersion.BGM, bgm.version)

        assertFalse(OfficialReleaseVerifier.isExactRecordingMatch(original, reprise))
        assertFalse(OfficialReleaseVerifier.isExactRecordingMatch(original, female))
        assertFalse(OfficialReleaseVerifier.isExactRecordingMatch(original, instrumental))
        assertFalse(OfficialReleaseVerifier.isExactRecordingMatch(original, bgm))
    }

    @Test
    fun `verified official high quality beats unverified upload claiming lossless`() {
        val fakeLossless = ReleaseCandidate(
            song = song("fake_flac", "Blinding Lights FLAC Hi-Res", "The Weeknd", "After Hours", "3:20"),
            channelName = "Random Audio Rip",
            claimedLossless = true,
            verifiedLossless = false,
        )
        val officialHq = ReleaseCandidate(
            song = song("off_hq", "Blinding Lights", "The Weeknd", "After Hours", "3:20"),
            channelName = "The Weeknd",
            isVerifiedArtistProfile = true,
            isOfficialStudioAlbum = true,
            hasOfficialArtwork = true,
            isrc = "USUG11904206",
            metadataSource = MetadataSourceKind.APPLE_MUSIC,
            claimedLossless = false,
            verifiedLossless = false,
        )

        val ranked = OfficialReleaseVerifier.rankCandidates(listOf(fakeLossless, officialHq))
        assertEquals("off_hq", ranked.first().candidate.song.videoId)
        assertTrue(ranked.first().isVerifiedOfficial)
        assertFalse(ranked.last().isVerifiedOfficial)
    }

    @Test
    fun `dedicated studio album audio outranks official music video audio at equal quality`() {
        val mvAudio = ReleaseCandidate(
            song = song("mv1", "Inkem Inkem", "Sid Sriram", "Geetha Govindam", "4:27", isVideo = true),
            channelName = "Aditya Music",
            hasOfficialLabelCredit = true,
            isOfficialSoundtrack = true,
        )
        val studioAudio = ReleaseCandidate(
            song = song("st1", "Inkem Inkem", "Sid Sriram", "Geetha Govindam", "4:27", isVideo = false),
            channelName = "Aditya Music",
            hasOfficialLabelCredit = true,
            isOfficialStudioAlbum = true,
            isrc = "INA011800456",
        )

        val ranked = OfficialReleaseVerifier.rankCandidates(
            listOf(mvAudio, studioAudio),
            qualityRankOf = { 200 },
        )
        assertEquals("st1", ranked.first().candidate.song.videoId)
        assertEquals(TrustTier.OFFICIAL_STUDIO_ALBUM, ranked.first().trustTier)
        assertEquals(TrustTier.OFFICIAL_MUSIC_VIDEO_AUDIO, ranked.last().trustTier)
    }

    @Test
    fun `intentional unofficial selection plays verbatim and resets to official-only afterward`() {
        val slowed = ReleaseCandidate(
            song = song("sl1", "Samajavaragamana (Slowed + Reverb)", "Lofi Hub", "Ala Vaikunthapurramuloo", "4:15"),
            channelName = "Lofi Hub",
        )
        val official = ReleaseCandidate(
            song = song("off1", "Samajavaragamana", "Sid Sriram", "Ala Vaikunthapurramuloo", "3:39"),
            channelName = "Aditya Music",
            hasOfficialLabelCredit = true,
            isOfficialSoundtrack = true,
        )

        val intent = OfficialReleaseVerifier.detectUserIntent("Samajavaragamana slowed reverb")
        assertTrue(intent.allowsUnofficial)
        assertTrue(UnofficialKind.SLOWED_REVERB in intent.requestedKinds)
        assertTrue(intent.resetAfterCurrentTrack)

        val result = OfficialReleaseVerifier.resolveForPlayback(
            selected = slowed,
            candidates = listOf(official),
            userIntent = intent,
        )
        val intentional = assertIs<ResolutionResult.PlaySelectedIntentionally>(result)
        assertEquals("sl1", intentional.selected.song.videoId)

        // Next automatic recommendation resets to official-only filtering.
        val nextQueue = OfficialReleaseVerifier.filterForAutoQueue(listOf(slowed, official))
        assertEquals(listOf("off1"), nextQueue.map { it.candidate.song.videoId })
    }

    @Test
    fun `auto queue filters unofficial uploads and deduplicates repeated official releases`() {
        val bassBoosted = ReleaseCandidate(
            song = song("bb1", "Believer (Bass Boosted)", "Bass Nation", duration = "3:24"),
            channelName = "Bass Nation",
        )
        val topicCopy = ReleaseCandidate(
            song = song("tp1", "Believer", "Imagine Dragons", "Evolve", "3:24"),
            channelName = "Imagine Dragons - Topic",
            isDistributorProvided = true,
            isrc = "USUM71700626",
        )
        val studioCopy = ReleaseCandidate(
            song = song("st1", "Believer", "Imagine Dragons", "Evolve", "3:24"),
            channelName = "Imagine Dragons",
            isVerifiedArtistProfile = true,
            isOfficialStudioAlbum = true,
            hasOfficialArtwork = true,
            isrc = "USUM71700626",
            verifiedLossless = true,
        )
        val unverifiedCopy = ReleaseCandidate(
            song = song("uv1", "Believer", "Imagine Dragons", duration = "3:24"),
            channelName = "SomeRandomUser",
        )

        val filtered = OfficialReleaseVerifier.filterForAutoQueue(
            listOf(bassBoosted, unverifiedCopy, topicCopy, studioCopy),
        )
        assertEquals(1, filtered.size)
        assertEquals("st1", filtered.first().candidate.song.videoId)
    }

    @Test
    fun `mid-song replacement is strictly prevented once playback starts`() {
        val current = ReleaseCandidate(
            song = song("cur1", "Levitating", "Dua Lipa - Topic", "Future Nostalgia", "3:23"),
            channelName = "Dua Lipa - Topic",
        )
        val better = ReleaseCandidate(
            song = song("bet1", "Levitating", "Dua Lipa", "Future Nostalgia", "3:23"),
            channelName = "Dua Lipa",
            isVerifiedArtistProfile = true,
            isOfficialStudioAlbum = true,
            verifiedLossless = true,
        )

        val result = OfficialReleaseVerifier.resolveForPlayback(
            selected = current,
            candidates = listOf(better),
            playbackAlreadyStarted = true,
        )
        val locked = assertIs<ResolutionResult.KeepCurrentLocked>(result)
        assertEquals("cur1", locked.current.song.videoId)
    }

    @Test
    fun `missing official release never silently plays unofficial substitute`() {
        val onlyUnofficial = ReleaseCandidate(
            song = song("ind1", "Unlisted Song (Fan Upload)", "FanClubX", duration = "2:50"),
            channelName = "FanClubX",
        )
        val result = OfficialReleaseVerifier.resolveForPlayback(
            selected = onlyUnofficial,
            candidates = emptyList(),
        )
        val unavailable = assertIs<ResolutionResult.OfficialVersionUnavailable>(result)
        assertEquals(OfficialReleaseVerifier.MSG_OFFICIAL_UNAVAILABLE, unavailable.message)
        assertEquals(OfficialReleaseVerifier.ACTION_VIEW_OTHER_VERSIONS, unavailable.actionLabel)
    }
}
