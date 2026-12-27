package com.music.hellomusic.data.mood

import com.music.hellomusic.data.cinema.CinemaLanguage
import com.music.hellomusic.data.model.Song
import com.music.hellomusic.data.model.TopPickMood
import com.music.hellomusic.data.model.ROW_ART_PX
import com.music.hellomusic.data.model.artworkAt
import com.music.hellomusic.data.stats.TrackEntry
import com.music.hellomusic.ui.screens.moodRowMatcher
import com.music.hellomusic.ui.screens.squareArt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MoodEngineTest {

    private val now = 1_800_000_000_000L
    private val day = 86_400_000L

    /** Eleven characters, as a YouTube id is. */
    private fun id(name: String) = name.padEnd(11, '_').take(11)

    private fun song(name: String, artist: String, title: String = "Song $name", album: String? = null, length: String? = "4:00") =
        Song(videoId = id(name), title = title, artist = artist, albumName = album, durationText = length, thumbnailUrl = null)

    private fun played(song: Song, plays: Int, daysAgo: Int = 1) = TrackEntry(
        id = song.videoId, title = song.title, artist = song.artist, album = song.albumName,
        ms = plays * 200_000L, plays = plays, last = now - daysAgo * day,
    )

    private fun taste(
        tracks: List<TrackEntry> = emptyList(),
        noticed: List<TasteEntry> = emptyList(),
        liked: List<Song> = emptyList(),
        saves: List<Song> = emptyList(),
        disliked: Set<String> = emptySet(),
        languages: Set<String> = emptySet(),
        genresOf: (String) -> List<String> = { emptyList() },
    ) = MoodMixes.tasteOf(
        tracks = tracks, noticed = noticed.associateBy { it.id }, liked = liked,
        likedIds = liked.mapTo(HashSet()) { it.videoId }, saves = saves, disliked = disliked,
        languages = languages, genresOf = genresOf, now = now, hour = 20,
    )

    private fun listed(song: Song, language: CinemaLanguage? = null) =
        MoodCandidate(song, editorial = 1, playlistLanguages = setOfNotNull(language))

    private fun recommend(mood: TopPickMood, candidates: List<MoodCandidate>, taste: TasteProfile) =
        MoodEngine.recommend(mood, candidates, taste).map { it.song }

    // ── Mood matching ───────────────────────────────────────────────────────

    @Test
    fun `a loved song with nothing saying it fits the mood is left out`() {
        val favourite = song("fav", "Thaman S")
        val calm = song("calm", "Thaman S")
        val taste = taste(tracks = listOf(played(favourite, 90)), liked = listOf(favourite))
        assertEquals(listOf(calm), recommend(TopPickMood.RELAX, listOf(MoodCandidate(favourite), listed(calm)), taste))
    }

    @Test
    fun `a title alone never makes a song fit`() {
        val titled = song("title", "Thaman S", title = "Sleep Lullaby (Acoustic)")
        val taste = taste(tracks = listOf(played(titled, 20)))
        assertTrue(recommend(TopPickMood.SLEEP, listOf(MoodCandidate(titled)), taste).isEmpty())
    }

    @Test
    fun `genre and measured tempo together place a song no playlist holds`() {
        val quiet = song("quiet", "Quiet Artist")
        val taste = taste(tracks = listOf(played(quiet, 10)), genresOf = { listOf("Ambient") })
        val slow = MoodCandidate(quiet, sound = MeasuredSound(bpm = 72.0, confidence = 0.9))
        assertEquals(listOf(quiet), recommend(TopPickMood.RELAX, listOf(slow), taste))
        assertTrue(recommend(TopPickMood.PARTY, listOf(slow), taste).isEmpty())
    }

    @Test
    fun `a remix found only in one searched playlist is not relaxing`() {
        val remix = MoodCandidate(song("remix", "Thaman S", title = "Butta Bomma (DJ Remix)"), community = 1)
        val plain = MoodCandidate(song("plain", "Thaman S", title = "Butta Bomma"), community = 1)
        val confidence = { it: MoodCandidate -> MoodEngine.moodConfidence(TopPickMood.RELAX, it, taste()) }
        assertTrue(confidence(remix) < MoodEngine.MIN_CONFIDENCE)
        assertTrue(confidence(plain) >= MoodEngine.MIN_CONFIDENCE)
    }

    @Test
    fun `a song the opposite mood also claims needs more than one playlist`() {
        val once = MoodCandidate(song("once", "Thaman S"), community = 1, inOppositeMood = true)
        assertTrue(MoodEngine.moodConfidence(TopPickMood.RELAX, once, taste()) < MoodEngine.MIN_CONFIDENCE)
    }

    @Test
    fun `skipping a song on a mood's page takes it off that mood only`() {
        val track = song("skipped", "Thaman S")
        val taste = taste(
            tracks = listOf(played(track, 5)),
            noticed = listOf(TasteEntry(track.videoId, starts = 8, skips = 2, heard = 6f, skippedIn = mapOf("RELAX" to 2))),
        )
        val candidate = MoodCandidate(track, community = 1)
        assertTrue(recommend(TopPickMood.RELAX, listOf(candidate), taste).isEmpty())
        assertEquals(listOf(track), recommend(TopPickMood.LOVE, listOf(candidate), taste))
    }

    @Test
    fun `every mood has a rule and only real playlists of it pass`() {
        TopPickMood.entries.forEach { assertTrue(it.feel.rule.playlistWords.isNotEmpty()) }
        val relax = TopPickMood.RELAX.feel.rule
        assertTrue(relax.fitsPlaylist("Telugu Soothing songs"))
        assertFalse(relax.fitsPlaylist("90's Telugu Hit Songs"))
        assertFalse(relax.fitsPlaylist("Telugu Melody DJ Remix"))
        assertFalse(TopPickMood.FEELING_BLUE.feel.rule.fitsPlaylist("Feel Good Telugu"))
    }

    // ── Ranking ─────────────────────────────────────────────────────────────

    @Test
    fun `score weights add up to one and a song with everything reaches it`() {
        val total = MoodEngine.WEIGHT_REPLAY + MoodEngine.WEIGHT_COMPLETION + MoodEngine.WEIGHT_ARTIST +
            MoodEngine.WEIGHT_SAVED + MoodEngine.WEIGHT_LANGUAGE_GENRE + MoodEngine.WEIGHT_RECENT
        assertEquals(1f, total, 0.0001f)
        val best = song("best", "Devi Sri Prasad", title = "Best (Telugu)")
        val taste = taste(
            tracks = listOf(played(best, 40, daysAgo = 0)),
            noticed = listOf(TasteEntry(best.videoId, starts = 40, heard = 40f, quarters = listOf(0, 0, 0, 40))),
            liked = listOf(best), saves = listOf(best),
        )
        assertEquals(1f, MoodEngine.score(listed(best), taste), 0.01f)
    }

    @Test
    fun `two listeners get different songs for the same mood`() {
        val telugu = (1..6).map { song("te$it", "Devi Sri Prasad", title = "Telugu Song $it (Telugu)") }
        val punjabi = (1..6).map { song("pa$it", "Karan Aujla", title = "Punjabi Song $it (Punjabi)") }
        val candidates = (telugu + punjabi).map { listed(it) }
        val first = recommend(TopPickMood.RELAX, candidates, taste(telugu.take(5).map { played(it, 10) }))
        val second = recommend(TopPickMood.RELAX, candidates, taste(punjabi.take(5).map { played(it, 10) }))
        assertEquals(telugu.toSet(), first.toSet())
        assertEquals(punjabi.toSet(), second.toSet())
    }

    @Test
    fun `a composer on a shared credit counts as much as the singer`() {
        val heard = (1..5).map { song("h$it", "Singer $it, Anirudh Ravichander") }
        val his = song("his", "New Singer, Anirudh Ravichander")
        val other = song("other", "New Singer, Somebody Else", title = "Other (Tamil)")
        val taste = taste(heard.map { played(it, 10) })
        assertEquals(listOf(his, other), recommend(TopPickMood.RELAX, listOf(listed(other), listed(his)), taste))
    }

    @Test
    fun `songs usually skipped sink and disliked ones go`() {
        val songs = listOf("a", "b", "c").map { song(it, "Artist $it") }
        val taste = taste(
            tracks = songs.map { played(it, 10) },
            noticed = listOf(TasteEntry(songs[0].videoId, starts = 12, skips = 11, heard = 2f)),
            disliked = setOf(songs[1].videoId),
        )
        assertEquals(listOf(songs[2], songs[0]), recommend(TopPickMood.RELAX, songs.map { listed(it) }, taste))
    }

    @Test
    fun `a dislike follows the song to its other uploads`() {
        val disliked = song("audio", "Sid Sriram", title = "Inkem Inkem")
        val video = song("video", "Gopi Sundar, Sid Sriram", title = "Inkem Inkem (Full Video Song)")
        val taste = taste(tracks = listOf(played(disliked, 3)), disliked = setOf(disliked.videoId))
        assertTrue(recommend(TopPickMood.LOVE, listOf(listed(video)), taste).isEmpty())
    }

    @Test
    fun `discoveries keep to the listener's languages and artists`() {
        val heard = (1..5).map { song("h$it", "Devi Sri Prasad", title = "Heard $it (Telugu)") }
        val taste = taste(heard.map { played(it, 10) })
        val sameLanguage = song("same", "Someone New", title = "Fresh (Telugu)")
        val popular = song("popular", "World Star", title = "Global Hit")
        val hindi = song("hindi", "Arijit", title = "Naya (Hindi)")
        val shown = recommend(TopPickMood.RELAX, listOf(sameLanguage, popular, hindi).map { listed(it) }, taste)
        assertEquals(listOf(sameLanguage), shown)
    }

    @Test
    fun `favourites lead and discoveries are mixed in`() {
        val known = (1..6).map { song("k$it", "Known $it", title = "Known $it (Telugu)") }
        val fresh = (1..6).map { song("f$it", "Fresh $it", title = "Fresh $it (Telugu)") }
        val shown = recommend(TopPickMood.RELAX, (fresh + known).map { listed(it) }, taste(known.map { played(it, 9) }))
        assertEquals(3, shown.take(5).count { it in known })
        assertTrue(shown.first() in known)
    }

    @Test
    fun `one artist does not crowd the page while there are others`() {
        val songs = (1..6).map { song("same$it", "One Artist") } + (1..6).map { song("else$it", "Artist $it") }
        val shown = recommend(TopPickMood.RELAX, songs.map { listed(it) }, taste(songs.map { played(it, 5) }))
        val first = shown.take(5).map { it.artist }
        assertTrue(first.count { it == "One Artist" } <= 2)
        assertTrue(first.zipWithNext().none { (a, b) -> a == b })
    }

    @Test
    fun `a composer of two languages does not invent a second one`() {
        val taste = taste(
            (1..3).map { played(song("te$it", "Someone", title = "Song $it (Telugu)"), 5) } +
                (1..5).map { played(song("th$it", "Thaman S", title = "Tune $it"), 9) },
        )
        assertEquals(setOf(CinemaLanguage.TELUGU), taste.preferredLanguages)
    }

    @Test
    fun `music videos wait behind songs unless they are the listener's own`() {
        val video = song("video", "Artist V").copy(isVideo = true)
        val track = song("track", "Artist T")
        val candidates = listOf(MoodCandidate(video, editorial = 3), MoodCandidate(track, community = 1))
        assertEquals(listOf(track, video), recommend(TopPickMood.RELAX, candidates, taste()))
        assertEquals(video, recommend(TopPickMood.RELAX, candidates, taste(liked = listOf(video, track))).first())
    }

    // ── Duplicates ──────────────────────────────────────────────────────────

    @Test
    fun `one row per song whatever its uploads and versions`() {
        val rows = listOf(
            song("1", "Thaman S, Armaan Malik", title = "Butta Bomma"),
            song("2", "Armaan Malik", title = "Butta Bomma (From \"Ala Vaikunthapurramuloo\")"),
            song("3", "Thaman S", title = "Butta Bomma - Lofi"),
            song("4", "Armaan Malik", title = "Butta Bomma (Full Video Song)"),
            song("5", "Someone", title = "Butta Bomma (Karaoke)"),
        )
        assertEquals(listOf(rows[0]), recommend(TopPickMood.RELAX, rows.map { MoodCandidate(it, editorial = 3) }, taste()))
    }

    @Test
    fun `the version somebody plays is the one kept`() {
        val plain = song("plain", "Sid Sriram", title = "Samajavaragamana")
        val unplugged = song("unplug", "Sid Sriram", title = "Samajavaragamana (Unplugged)")
        val taste = taste(tracks = listOf(played(unplugged, 12)))
        assertEquals(listOf(unplugged), recommend(TopPickMood.RELAX, listOf(listed(plain), listed(unplugged)), taste))
    }

    @Test
    fun `different songs of one name both stay`() {
        val a = song("a", "Adele", title = "Hello")
        val b = song("b", "Lionel Richie", title = "Hello")
        assertEquals(setOf(a, b), recommend(TopPickMood.LOVE, listOf(listed(a), listed(b)), taste()).toSet())
    }

    // ── The page ──────────────────────────────────────────────────────────────

    @Test
    fun `songs that arrive later go on the end and nothing moves`() {
        val shown = (1..4).map { song("s$it", "Artist $it") }
        val fresh = listOf(song("new", "Artist 9"), shown[2], shown[0])
        assertEquals(shown + fresh[0], MoodEngine.append(shown, fresh))
    }

    @Test
    fun `a video's picture is the one without black bars, at a row's size too`() {
        val bare = "https://i.ytimg.com/vi/Q1iskzwrcFU/mqdefault.jpg"
        listOf("hq720.jpg?sqp=-oay&rs=AMz", "hqdefault.jpg", "sddefault.jpg?x=1").forEach { still ->
            val art = song("v", "A").copy(thumbnailUrl = "https://i.ytimg.com/vi/Q1iskzwrcFU/$still").squareArt()
            assertEquals(bare, art)
            assertEquals(bare, art.artworkAt(ROW_ART_PX))
        }
        val cover = "https://lh3.googleusercontent.com/abc=w120-h120"
        assertEquals(cover, song("c", "A").copy(thumbnailUrl = cover).squareArt())
    }

    @Test
    fun `a video playing as its song still marks its row`() {
        val row = song("video", "Sid Sriram & Issrath Quadhri", title = "Nuvvunte Naa Jathagaa").copy(isVideo = true)
        val other = song("other", "Sid Sriram")
        val playing = song("audio", "Sid Sriram, Issrath Quadhri, A.R. Rahman", title = "Nuvvunte Naa Jathagaa")
        assertEquals(listOf(row), listOf(other, row).filter(moodRowMatcher(listOf(other, row), playing)))
        assertTrue(listOf(other).none(moodRowMatcher(listOf(other), playing)))
        assertTrue(listOf(other).none(moodRowMatcher(listOf(other), null)))
    }

    // ── Cold start ──────────────────────────────────────────────────────────

    @Test
    fun `with nothing known the mood's own songs are offered`() {
        val taste = taste()
        assertTrue(taste.isEmpty)
        val songs = (1..7).map { song("c$it", "Artist $it") }
        assertEquals(songs.toSet(), recommend(TopPickMood.FOCUS, songs.map { listed(it) }, taste).toSet())
    }

    @Test
    fun `likes and playlists stand in for history`() {
        val liked = song("liked", "Devi Sri Prasad", title = "Liked (Telugu)")
        val saved = song("saved", "Sid Sriram", title = "Saved (Telugu)")
        val stranger = song("stranger", "World Star")
        val taste = taste(liked = listOf(liked), saves = listOf(saved))
        assertFalse(taste.hasHistory)
        assertEquals(
            listOf(liked, saved),
            recommend(TopPickMood.RELAX, listOf(stranger, saved, liked).map { listed(it) }, taste),
        )
    }

    @Test
    fun `history changes the order as it grows`() {
        val a = song("a", "Artist A")
        val b = song("b", "Artist B")
        val candidates = listOf(listed(a), listed(b))
        val before = recommend(TopPickMood.RELAX, candidates, taste(listOf(played(a, 6), played(b, 2))))
        val after = recommend(TopPickMood.RELAX, candidates, taste(listOf(played(a, 6), played(b, 30))))
        assertNotEquals(before, after)
    }

    // ── What a listen teaches ───────────────────────────────────────────────

    @Test
    fun `listens are finished, partial or skipped`() {
        assertEquals(ListenOutcome.SKIPPED, ListenOutcome.of(20_000, 240_000, ended = false))
        assertEquals(ListenOutcome.PARTIAL, ListenOutcome.of(120_000, 240_000, ended = false))
        assertEquals(ListenOutcome.FINISHED, ListenOutcome.of(200_000, 240_000, ended = false))
        assertEquals(ListenOutcome.FINISHED, ListenOutcome.of(30_000, 240_000, ended = true))
        assertEquals(ListenOutcome.SKIPPED, ListenOutcome.of(8_000, 0, ended = false))
    }

    @Test
    fun `an entry adds each listen to what it had`() {
        val entry = TasteEntry(id("x"))
            .plus(ListenOutcome.FINISHED, 1f, quarter = 3, mood = "RELAX", at = 1)
            .plus(ListenOutcome.SKIPPED, 0.1f, quarter = 0, mood = "RELAX", at = 2)
        assertEquals(2, entry.starts)
        assertEquals(1, entry.skips)
        assertEquals(listOf(0, 0, 0, 1), entry.quarters)
        assertEquals(mapOf("RELAX" to 1), entry.finishedIn)
        assertEquals(mapOf("RELAX" to 1), entry.skippedIn)
    }

    @Test
    fun `a playlist found twice vouches once`() {
        val list = StoredMoodList("PL1", editorial = false, songs = listOf(StoredMoodSong.of(song("x", "A"))))
        assertEquals(1, MoodPool.candidates(listOf(list, list)).single().community)
    }

    @Test
    fun `languages are read off the row, the script or the people on it`() {
        assertEquals(setOf(CinemaLanguage.TELUGU), SongLanguage.of(song("a", "X", album = "Sita Ramam (Telugu)")))
        assertEquals(setOf(CinemaLanguage.TAMIL), SongLanguage.of(song("b", "X", title = "காதல்")))
        assertEquals(setOf(CinemaLanguage.MALAYALAM), SongLanguage.of(song("c", "Sushin Shyam")))
        assertTrue(SongLanguage.of(song("d", "Nobody Known")).isEmpty())
        assertTrue(SongLanguage.namesOtherScene("Mellow Turkish Indie"))
        assertNull(SongLanguage.fromName("Klingon"))
    }
}
