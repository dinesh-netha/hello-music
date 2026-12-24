package com.music.hellomusic.ui.tv.player

import android.view.KeyEvent
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import com.music.hellomusic.data.LikeState
import com.music.hellomusic.data.YtMusicRepository
import com.music.hellomusic.data.canvas.CanvasArtwork
import com.music.hellomusic.data.canvas.CanvasRepository
import com.music.hellomusic.data.canvas.CanvasSource
import com.music.hellomusic.data.listentogether.ListenTogether
import com.music.hellomusic.data.model.LikeStatus
import com.music.hellomusic.data.model.Song
import com.music.hellomusic.data.settings.AppSettings
import com.music.hellomusic.data.settings.TvSettings
import com.music.hellomusic.playback.MusicOnlyPlayback
import com.music.hellomusic.playback.PlayerState
import com.music.hellomusic.playback.QueueShuffle
import com.music.hellomusic.playback.swapToVersion
import com.music.hellomusic.playback.toggleAutoplay
import com.music.hellomusic.playback.toggleShuffle
import com.music.hellomusic.ui.MainViewModel
import com.music.hellomusic.ui.icons.HelloMusicIcons
import com.music.hellomusic.ui.player.AndroidMusicVideo
import com.music.hellomusic.ui.player.CanvasArtworkPlayer
import com.music.hellomusic.ui.player.MusicVideoEngine
import com.music.hellomusic.ui.tv.ambient.TvAmbientBackground
import com.music.hellomusic.ui.tv.components.TvMarqueeText
import com.music.hellomusic.ui.tv.components.TvMiniEqualizer
import com.music.hellomusic.ui.tv.dialogs.TvListenTogetherDialog
import com.music.hellomusic.ui.tv.dialogs.TvSongMenu
import com.music.hellomusic.ui.tv.focus.LocalTvMotion
import com.music.hellomusic.ui.tv.theme.TvOnDark
import com.music.hellomusic.ui.tv.theme.TvType
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs

/** How long after the last press the player clears down to the artwork. */
internal const val IdleMs = 7_000L

/** How long Left and Right on the covers wait for another press before changing the song. */
private const val BrowseCommitMs = 380L

/** How long scrubbing waits for another press before it seeks. */
private const val ScrubCommitMs = 650L

/** How long the seek line stays after a seek made with everything else away. */
private const val SeekLineMs = 1_800L

private enum class Panel { Lyrics, Queue }

/** Lays the player out on exactly 960 × 540 dp whatever the interface size: its stage is measured, not flowed. */
@Composable
private fun PlayerCanvas(content: @Composable () -> Unit) {
    val base = LocalDensity.current
    val window = LocalWindowInfo.current.containerSize
    val density = remember(base, window) {
        val fit = minOf(window.width / 960f, window.height / 540f)
        if (fit > 0f) Density(fit, base.fontScale) else base
    }
    CompositionLocalProvider(LocalDensity provides density) { TvOnDark(content) }
}

/**
 * Now Playing. The queue is a carousel of covers over a background made from the
 * artwork; its controls sit top right, the song's own under its cover, the seek line
 * along the foot. Left alone for a few seconds everything but the song steps away,
 * and any press brings it back — except Left and Right, and the remote's own seek
 * keys, which seek with nothing but the line showing.
 *
 * The playhead is read only in the seek line's draw pass and its once-a-second
 * labels, so playback ticks recompose nothing else here.
 */
@Composable
fun TvNowPlayingScreen(
    viewModel: MainViewModel,
    mediaController: MediaController?,
    playerState: PlayerState,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    /** Opened from a video: its picture was asked for, so it starts with it. */
    startWithVideo: Boolean = false,
    onVideoStarted: () -> Unit = {},
    onOpenDetail: (String, String, String, String?) -> Unit = { _, _, _, _ -> },
) {
    PlayerCanvas {
        val song = playerState.song
        if (song == null) {
            BackHandler(onBack = onBack)
            Box(modifier.fillMaxSize().background(Color(0xFF17181D))) { TvNothingPlaying(onBrowse = onBack) }
        } else {
            NowPlaying(
                song, viewModel, mediaController, playerState, onBack, modifier, startWithVideo, onVideoStarted, onOpenDetail,
            )
        }
    }
}

@Composable
private fun NowPlaying(
    song: Song,
    viewModel: MainViewModel,
    controller: MediaController?,
    playerState: PlayerState,
    onBack: () -> Unit,
    modifier: Modifier,
    startWithVideo: Boolean,
    onVideoStarted: () -> Unit,
    onOpenDetail: (String, String, String, String?) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val reduced = LocalTvMotion.current.reduced
    val isPlaying = playerState.isPlaying
    val position = playerState.position
    val durationMs = playerState.durationMs
    val queue = playerState.queue.ifEmpty { listOf(song) }
    val playingIndex = playerState.queueIndex.coerceIn(queue.indices)
    val station = song.radioName?.takeIf { it.isNotBlank() }

    val lyrics by viewModel.lyrics.collectAsState()
    val lyricsChecked by viewModel.lyricsChecked.collectAsState()
    val likes by LikeState.overrides.collectAsState()
    val shuffle by QueueShuffle.enabled.collectAsState()
    val autoplay by AppSettings.autoplay.collectAsState()
    val automix by AppSettings.smartFadeEnabled.collectAsState()
    val nerdStats by AppSettings.showNerdStats.collectAsState()
    val background by TvSettings.tvPlayerStyle.collectAsState()
    val party by ListenTogether.state.collectAsState()

    LaunchedEffect(song.videoId, durationMs) {
        viewModel.loadLyrics(
            videoId = song.videoId,
            title = song.title,
            artist = song.artist,
            durationMs = durationMs.coerceAtLeast(0L),
            album = song.albumName,
        )
    }
    // No screensaver over a playing song.
    val view = LocalView.current
    DisposableEffect(isPlaying) {
        view.keepScreenOn = isPlaying
        onDispose { view.keepScreenOn = false }
    }
    DisposableEffect(controller) {
        MusicVideoEngine.attach(controller)
        onDispose { MusicVideoEngine.attach(null) }
    }

    var panel by remember { mutableStateOf<Panel?>(null) }
    var controls by remember { mutableStateOf(true) }
    var menu by remember { mutableStateOf<Song?>(null) }
    var partyOpen by remember { mutableStateOf(false) }
    var lastInput by remember { mutableLongStateOf(0L) }
    var flash by remember { mutableStateOf<TvFlash?>(null) }
    var flashTick by remember { mutableIntStateOf(0) }
    var notice by remember { mutableStateOf<String?>(null) }
    val sheetOpen = menu != null || partyOpen

    // ── Video ──────────────────────────────────────────────────────────────
    // Artwork is what plays until the listener asks for the picture. A song that
    // plays as its video still shows its cover; the choice is per song.
    var videoFor by remember { mutableStateOf<String?>(null) }
    var findingVideo by remember { mutableStateOf(false) }
    var videoRendered by remember { mutableStateOf(false) }
    val videoOn = videoFor == song.videoId
    LaunchedEffect(song.videoId, startWithVideo) {
        if (startWithVideo && song.isVideo) {
            videoFor = song.videoId
            onVideoStarted()
        }
    }
    LaunchedEffect(videoOn, song.videoId) { if (videoOn) MusicVideoEngine.setVideoMode(true) }
    LaunchedEffect(notice) {
        if (notice != null) {
            delay(3_200)
            notice = null
        }
    }
    val toggleVideo: () -> Unit = {
        when {
            videoOn -> {
                videoFor = null
                MusicVideoEngine.setVideoMode(false)
            }
            song.isVideo -> {
                MusicOnlyPlayback.keep(song.videoId)
                videoFor = song.videoId
            }
            !findingVideo -> scope.launch {
                findingVideo = true
                val video = runCatching { YtMusicRepository.resolveVideo(song) }.getOrNull()
                findingVideo = false
                val current = controller?.currentMediaItem?.mediaId
                if (video == null || video.videoId == song.videoId) {
                    notice = "There’s no video for this song"
                } else if (current == song.videoId) {
                    // The same swap the phone makes: the video's own audio, picked up where the song is.
                    MusicOnlyPlayback.keep(video.videoId)
                    videoFor = video.videoId
                    controller.swapToVersion(
                        video.copy(
                            queueTier = song.queueTier,
                            queueEntryId = song.queueEntryId,
                            radioName = song.radioName,
                            playbackSource = song.playbackSource,
                            playbackSourceType = song.playbackSourceType,
                            playbackSourceId = song.playbackSourceId,
                        ),
                    )
                }
            }
        }
    }

    // ── Transport ──────────────────────────────────────────────────────────
    val togglePlay: () -> Unit = { controller?.let { if (it.isPlaying) it.pause() else it.play() } }
    val showFlash: (TvFlash) -> Unit = {
        flash = it
        flashTick++
    }

    // Left and Right on the covers: the carousel answers at once, the player once
    // the presses stop, so running along it starts nothing it passes.
    var browsing by remember { mutableStateOf<Int?>(null) }
    var browseJob by remember { mutableStateOf<Job?>(null) }
    LaunchedEffect(playingIndex, song.videoId) { if (browsing == playingIndex) browsing = null }
    val browse: (Int) -> Unit = { step ->
        val from = browsing ?: playingIndex
        val to = (from + step).coerceIn(queue.indices)
        when {
            to != from -> {
                browsing = to
                browseJob?.cancel()
                browseJob = scope.launch {
                    delay(BrowseCommitMs)
                    controller?.let {
                        if (to < it.mediaItemCount) it.seekToDefaultPosition(to)
                        it.play()
                    }
                    // The player has a moment to arrive; if it never does, go back to it.
                    delay(4_000)
                    browsing = null
                }
            }
            step > 0 && playerState.hasNext -> controller?.seekToNextMediaItem()
            step < 0 && playerState.hasPrevious -> controller?.seekToPreviousMediaItem()
        }
    }

    var scrub by remember { mutableStateOf<Long?>(null) }
    var scrubJob by remember { mutableStateOf<Job?>(null) }
    var seekLineUntil by remember { mutableLongStateOf(0L) }
    val commitScrub: () -> Unit = {
        scrubJob?.cancel()
        scrub?.let { controller?.seekTo(it) }
        scrub = null
    }
    val scrubBy: (Int, Int) -> Unit = { direction, repeats ->
        // Held down, it goes faster: ten seconds a step, then thirty.
        val step = if (repeats > 8) 30_000L else 10_000L
        scrub = ((scrub ?: position.positionMs) + direction * step).coerceIn(0L, durationMs.coerceAtLeast(0L))
        seekLineUntil = System.nanoTime() / 1_000_000L + SeekLineMs
        scrubJob?.cancel()
        scrubJob = scope.launch {
            delay(ScrubCommitMs)
            commitScrub()
        }
    }
    LaunchedEffect(song.videoId) {
        scrubJob?.cancel()
        scrub = null
    }

    // ── What's on screen ───────────────────────────────────────────────────
    LaunchedEffect(controls, lastInput, panel, sheetOpen, isPlaying, scrub, browsing) {
        if (controls && panel != Panel.Queue && !sheetOpen && isPlaying && scrub == null && browsing == null) {
            delay(IdleMs)
            controls = false
        }
    }
    LaunchedEffect(isPlaying) { if (!isPlaying) controls = true }

    val stageFocus = remember { FocusRequester() }
    val coverFocus = remember { FocusRequester() }
    val topFocus = remember { FocusRequester() }
    LaunchedEffect(controls, panel) {
        delay(40)
        runCatching {
            when {
                !controls -> stageFocus.requestFocus()
                panel == Panel.Queue -> Unit // it takes focus itself, on the song that's playing
                panel == Panel.Lyrics -> topFocus.requestFocus()
                else -> coverFocus.requestFocus()
            }
        }
    }
    BackHandler(enabled = !sheetOpen) {
        when {
            panel == Panel.Queue -> panel = null
            !controls && (panel != null || videoOn) -> controls = true
            panel != null -> panel = null
            videoOn -> toggleVideo()
            else -> onBack()
        }
    }

    val move = if (reduced) snap<Float>() else spring(dampingRatio = 0.95f, stiffness = 130f)
    val side = animateFloatAsState(if (panel != null) 1f else 0f, move, label = "side")
    val still = animateFloatAsState(if (!controls && panel == null) 1f else 0f, move, label = "immersive")
    val shown = animateFloatAsState(if (controls) 1f else 0f, tween(if (reduced) 0 else 320), label = "controls")
    val covers = animateFloatAsState(if (videoOn && videoRendered) 0f else 1f, tween(300), label = "covers")
    val carousel = remember { TvCarouselState(playingIndex) }
    TvCarouselSync(carousel, queue, browsing ?: playingIndex)

    Box(
        modifier = modifier
            .fillMaxSize()
            .semantics { contentDescription = "Now Playing" }
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                lastInput = System.nanoTime()
                val native = event.nativeKeyEvent
                when (native.keyCode) {
                    KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.KEYCODE_HEADSETHOOK, KeyEvent.KEYCODE_SPACE -> {
                        if (native.repeatCount == 0) {
                            togglePlay()
                            showFlash(if (isPlaying) TvFlash.Pause else TvFlash.Play)
                        }
                        true
                    }
                    KeyEvent.KEYCODE_MEDIA_PLAY -> { controller?.play(); true }
                    KeyEvent.KEYCODE_MEDIA_PAUSE -> { controller?.pause(); true }
                    KeyEvent.KEYCODE_MEDIA_NEXT -> { controller?.seekToNextMediaItem(); true }
                    KeyEvent.KEYCODE_MEDIA_PREVIOUS -> { controller?.seekToPrevious(); true }
                    KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> { scrubBy(1, native.repeatCount); true }
                    KeyEvent.KEYCODE_MEDIA_REWIND -> { scrubBy(-1, native.repeatCount); true }
                    else -> false
                }
            },
    ) {
        TvAmbientBackground(
            artworkUrl = queue.getOrNull(browsing ?: playingIndex)?.thumbnailUrl ?: song.thumbnailUrl,
            style = background,
            moving = isPlaying && !(videoOn && videoRendered),
        )

        if (videoOn) {
            Box(Modifier.fillMaxSize().graphicsLayer { alpha = 1f - covers.value }.background(Color.Black))
            key(song.videoId) {
                AndroidMusicVideo(
                    videoId = song.videoId,
                    fit = true,
                    onRenderedChanged = { videoRendered = it },
                    modifier = Modifier.fillMaxSize(),
                )
            }
            Box(
                Modifier.fillMaxSize().drawBehind {
                    drawRect(VideoScrimTop, alpha = shown.value * (1f - covers.value))
                    drawRect(VideoScrimFoot, alpha = shown.value * (1f - covers.value))
                },
            )
        } else {
            LaunchedEffect(Unit) { videoRendered = false }
        }

        // Takes the remote while everything else is away.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .focusRequester(stageFocus)
                .focusProperties { canFocus = !controls }
                .onKeyEvent { event ->
                    if (event.type != KeyEventType.KeyDown || controls) return@onKeyEvent false
                    val native = event.nativeKeyEvent
                    when (native.keyCode) {
                        KeyEvent.KEYCODE_DPAD_LEFT -> {
                            if (panel == Panel.Lyrics) browse(-1) else scrubBy(-1, native.repeatCount)
                            true
                        }
                        KeyEvent.KEYCODE_DPAD_RIGHT -> {
                            if (panel == Panel.Lyrics) browse(1) else scrubBy(1, native.repeatCount)
                            true
                        }
                        KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_ESCAPE -> false
                        KeyEvent.KEYCODE_VOLUME_UP, KeyEvent.KEYCODE_VOLUME_DOWN, KeyEvent.KEYCODE_VOLUME_MUTE -> false
                        else -> { controls = true; true }
                    }
                }
                .focusable(),
        )

        val coverInteraction = remember { MutableInteractionSource() }
        val coverFocused by coverInteraction.collectIsFocusedAsState()
        val lifted = animateFloatAsState(if (coverFocused) 1f else 0f, move, label = "coverLift")
        TvArtworkCarousel(
            queue = queue,
            state = carousel,
            side = { side.value },
            immersive = { still.value },
            lifted = { lifted.value },
            alone = station != null,
            playingIndex = playingIndex,
            playingArtwork = { MotionArtwork(song, isPlaying) },
            modifier = Modifier.graphicsLayer { alpha = covers.value },
        )
        // The song's name crosses over halfway between covers: out with the old one, in with the new.
        SongCaption(
            song = if (carousel.centred == playingIndex) song else queue.getOrNull(carousel.centred) ?: song,
            isPlaying = isPlaying,
            nerdStats = nerdStats,
            modifier = Modifier
                .underCover(width = if (panel == null) 420.dp else 330.dp, side = { side.value }, immersive = { still.value })
                .graphicsLayer {
                    val away = carousel.position.value - carousel.centred
                    alpha = (1f - abs(away) * 2f).coerceIn(0f, 1f) * covers.value
                    translationX = -away * 120.dp.toPx()
                },
        )

        // The cover as the remote finds it.
        if (controls && panel == null) {
            Box(
                modifier = Modifier
                    .offset(x = TvStage.CentreX - TvStage.Current / 2, y = TvStage.CentreY - TvStage.Current / 2)
                    .size(TvStage.Current)
                    .focusRequester(coverFocus)
                    .semantics { contentDescription = "Playing: ${song.title}" }
                    .onKeyEvent { event ->
                        if (event.type != KeyEventType.KeyDown) return@onKeyEvent false
                        val native = event.nativeKeyEvent
                        when (native.keyCode) {
                            KeyEvent.KEYCODE_DPAD_LEFT -> { browse(-1); true }
                            KeyEvent.KEYCODE_DPAD_RIGHT -> { browse(1); true }
                            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> {
                                if (native.repeatCount == 0) {
                                    togglePlay()
                                    showFlash(if (isPlaying) TvFlash.Pause else TvFlash.Play)
                                }
                                true
                            }
                            else -> false
                        }
                    }
                    .focusable(interactionSource = coverInteraction),
            )
        }

        PanelArea(visible = panel != null, side = { side.value }) {
            when (panel) {
                Panel.Lyrics -> TvLyricsPanel(
                    song = song,
                    lyrics = lyrics.orEmpty(),
                    looking = !lyricsChecked && lyrics == null,
                    isPlaying = isPlaying,
                    position = position,
                    onSeek = { controller?.seekTo(it) },
                )
                Panel.Queue -> TvQueuePanel(
                    queue = queue,
                    currentIndex = playingIndex,
                    isPlaying = isPlaying,
                    autoplay = autoplay,
                    onJump = { index ->
                        controller?.seekToDefaultPosition(index)
                        controller?.play()
                    },
                    onToggleAutoplay = { controller?.toggleAutoplay() },
                    onSongMenu = { menu = it },
                )
                null -> Unit
            }
        }

        Header(
            title = station ?: song.playbackSource?.takeIf { it.isNotBlank() } ?: song.albumName.orEmpty(),
            caption = if (station != null) "Station" else null,
            modifier = Modifier.align(Alignment.TopCenter).graphicsLayer { alpha = shown.value },
        )

        if (controls || shown.value > 0f) {
            Box(Modifier.fillMaxSize().graphicsLayer { alpha = shown.value }) {
                TvPlayerButton(
                    icon = Icons.Rounded.Groups,
                    label = if (party.inParty) "Listening with ${party.members.size}" else "Listen Together",
                    active = party.inParty,
                    onClick = { partyOpen = true },
                    modifier = Modifier.padding(start = 40.dp, top = 24.dp),
                )
                Row(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(end = 40.dp, top = 24.dp)
                        .focusRestorer(topFocus)
                        .focusGroup(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    TvPlayerButton(
                        icon = HelloMusicIcons.LyricsQuote,
                        label = "Lyrics",
                        active = panel == Panel.Lyrics,
                        onClick = { panel = if (panel == Panel.Lyrics) null else Panel.Lyrics },
                        modifier = Modifier.focusRequester(topFocus),
                    )
                    TvPlayerButton(
                        icon = Icons.Rounded.Movie,
                        label = if (videoOn) "Show Artwork" else "Show Video",
                        active = videoOn,
                        busy = findingVideo || (videoOn && !videoRendered),
                        onClick = toggleVideo,
                    )
                    TvPlayerButton(
                        icon = HelloMusicIcons.Shuffle,
                        label = "Shuffle",
                        active = shuffle,
                        state = if (shuffle) "On" else "Off",
                        onClick = { controller?.toggleShuffle() },
                    )
                    val repeat = playerState.repeatMode
                    TvPlayerButton(
                        icon = if (repeat == Player.REPEAT_MODE_ONE) null else HelloMusicIcons.Repeat,
                        badge = if (repeat == Player.REPEAT_MODE_ONE) "1" else null,
                        label = when (repeat) {
                            Player.REPEAT_MODE_ONE -> "Repeat One"
                            Player.REPEAT_MODE_ALL -> "Repeat All"
                            else -> "Repeat"
                        },
                        active = repeat != Player.REPEAT_MODE_OFF,
                        onClick = { controller?.cycleRepeat() },
                    )
                    TvPlayerButton(
                        icon = HelloMusicIcons.Queue,
                        label = "Queue",
                        active = panel == Panel.Queue,
                        onClick = { panel = if (panel == Panel.Queue) null else Panel.Queue },
                    )
                    TvPlayerButton(
                        icon = AutoMixGlyph,
                        label = "AutoMix",
                        active = automix,
                        state = if (automix) "On" else "Off",
                        onClick = { AppSettings.setSmartFadeEnabled(!automix) },
                    )
                }
                Row(
                    modifier = Modifier
                        .underCover(width = 90.dp, side = { side.value }, immersive = { 0f })
                        .padding(top = 58.dp)
                        .focusGroup(),
                    horizontalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterHorizontally),
                ) {
                    val liked = likes[song.videoId] == LikeStatus.LIKE
                    TvPlayerButton(
                        icon = if (liked) HelloMusicIcons.StarFilled else HelloMusicIcons.Star,
                        label = if (liked) "Remove Favorite" else "Favorite",
                        active = liked,
                        size = 32.dp,
                        onClick = { viewModel.toggleLike(song.videoId) },
                    )
                    TvPlayerButton(icon = Icons.Rounded.MoreHoriz, label = "More", size = 32.dp, onClick = { menu = song })
                }
                TvScrubber(
                    model = TvSeekModel(position, durationMs, isPlaying, scrub),
                    isLoading = playerState.isLoading,
                    onScrub = scrubBy,
                    onSelect = { if (scrub != null) commitScrub() else togglePlay() },
                    modifier = Modifier.align(Alignment.BottomCenter).padding(start = 40.dp, end = 40.dp, bottom = 6.dp),
                )
            }
        }

        // Seeking with everything else away: the line alone, for as long as it's wanted.
        var lineWanted by remember { mutableStateOf(false) }
        LaunchedEffect(seekLineUntil) {
            if (seekLineUntil == 0L) return@LaunchedEffect
            lineWanted = true
            delay(SeekLineMs)
            lineWanted = false
        }
        AnimatedVisibility(
            visible = !controls && (lineWanted || scrub != null),
            enter = fadeIn(tween(160)),
            exit = fadeOut(tween(420)),
            modifier = Modifier.align(Alignment.BottomCenter).padding(start = 40.dp, end = 40.dp, bottom = 6.dp),
        ) {
            TvSeekLine(TvSeekModel(position, durationMs, isPlaying, scrub), focused = true)
        }

        TvAutoMixIndicator(modifier = Modifier.align(Alignment.TopCenter).padding(top = 60.dp))
        Notice(notice)
        TvFlashGlyph(flash = flash, tick = flashTick, modifier = Modifier.align(Alignment.Center))
    }

    menu?.let { chosen ->
        TvSongMenu(
            song = chosen,
            viewModel = viewModel,
            mediaController = controller,
            onNavigateToDetail = { id, title, subtitle, thumb, _ -> onOpenDetail(id, title, subtitle, thumb) },
            onDismiss = { menu = null },
        )
    }
    if (partyOpen) TvListenTogetherDialog(onDismiss = { partyOpen = false })
}

private val VideoScrimTop = Brush.verticalGradient(0f to Color.Black.copy(alpha = 0.55f), 0.25f to Color.Transparent)
private val VideoScrimFoot = Brush.verticalGradient(0.7f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.6f))

private fun MediaController.cycleRepeat() {
    val next = when (repeatMode) {
        Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
        Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
        else -> Player.REPEAT_MODE_OFF
    }
    AppSettings.setRepeatMode(next)
    repeatMode = next
}

/** The looping clip some songs have in place of a cover; off unless it's asked for in Settings. */
@Composable
private fun MotionArtwork(song: Song, isPlaying: Boolean) {
    val wanted by TvSettings.tvMotionArtwork.collectAsState()
    if (!wanted) return
    val skipSpotify by AppSettings.disableSpotifyCanvas.collectAsState()
    var clip by remember(song.videoId) { mutableStateOf<CanvasArtwork?>(null) }
    LaunchedEffect(song.videoId) { clip = CanvasRepository.canvasFor(song) }
    clip?.takeIf { !skipSpotify || it.source != CanvasSource.SPOTIFY }?.let {
        CanvasArtworkPlayer(canvas = it, isPlaying = isPlaying, modifier = Modifier.fillMaxSize())
    }
}

@Composable
private fun SongCaption(song: Song, isPlaying: Boolean, nerdStats: Boolean, modifier: Modifier) {
    Column(
        modifier = modifier.padding(top = 13.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(0.dp)) {
            TvMiniEqualizer(isPlaying = isPlaying, barColor = Color.White.copy(alpha = 0.9f), maxHeight = 9.dp)
            TvMarqueeText(
                text = song.title,
                style = TvType.Body.copy(fontSize = 15.sp, lineHeight = 19.sp, fontWeight = FontWeight.W600),
                color = Color.White,
                focused = isPlaying,
                edge = 9.dp,
                modifier = Modifier.weight(1f, fill = false),
            )
        }
        Text(
            text = listOf(song.artist, song.albumName.orEmpty()).filter { it.isNotBlank() }.joinToString(" – "),
            style = TvType.Callout.copy(lineHeight = 17.sp),
            color = Color.White.copy(alpha = 0.72f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 1.dp),
        )
        if (nerdStats) TvQualityLine(showStats = true, modifier = Modifier.padding(top = 46.dp))
    }
}

/** What the music is playing from, at the top. */
@Composable
private fun Header(title: String, caption: String?, modifier: Modifier) {
    if (title.isBlank()) return
    Column(
        // Level with the round controls either side of it.
        modifier = modifier.padding(top = 24.dp).height(34.dp).widthIn(max = 340.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            text = title,
            style = TvType.Tab.copy(fontWeight = FontWeight.W600),
            color = Color.White.copy(alpha = 0.92f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (caption != null) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Icon(HelloMusicIcons.TabRadio, contentDescription = null, tint = Color.White.copy(alpha = 0.7f), modifier = Modifier.size(10.dp))
                Text(caption, style = TvType.Caption, color = Color.White.copy(alpha = 0.7f))
            }
        }
    }
}

/** The right-hand side of the stage, for lyrics or the queue, faded at its top and foot. */
@Composable
private fun PanelArea(visible: Boolean, side: () -> Float, content: @Composable BoxScope.() -> Unit) {
    if (!visible) return
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(start = 390.dp, end = 26.dp, top = 68.dp, bottom = 48.dp)
            .graphicsLayer {
                alpha = side()
                compositingStrategy = CompositingStrategy.Offscreen
            }
            .drawWithContent {
                drawContent()
                drawRect(PanelFade, blendMode = BlendMode.DstIn)
            },
        content = content,
    )
}

private val PanelFade = Brush.verticalGradient(
    0f to Color.Transparent,
    0.025f to Color.Black,
    0.90f to Color.Black,
    1f to Color.Transparent,
)

@Composable
private fun BoxScope.Notice(text: String?) {
    var last by remember { mutableStateOf("") }
    if (text != null) last = text
    AnimatedVisibility(
        visible = text != null,
        enter = fadeIn(tween(180)),
        exit = fadeOut(tween(300)),
        modifier = Modifier.align(Alignment.TopCenter).padding(top = 66.dp),
    ) {
        Text(
            text = last,
            style = TvType.Callout,
            color = Color.White,
            modifier = Modifier
                .clip(androidx.compose.foundation.shape.CircleShape)
                .background(Color.Black.copy(alpha = 0.55f))
                .padding(horizontal = 16.dp, vertical = 7.dp),
        )
    }
}
