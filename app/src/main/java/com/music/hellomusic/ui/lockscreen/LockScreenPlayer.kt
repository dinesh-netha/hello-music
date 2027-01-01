// Lock screen player from BitChord (https://github.com/TeamBitChord/BitChord),
// GPL-3.0, commit 7709344. Adapted for Hello Music, January 2027.

package com.music.hellomusic.ui.lockscreen

import android.os.Build
import android.os.Bundle
import android.text.format.DateFormat
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import com.music.hellomusic.ui.player.lockScreenCoverRequest
import com.music.hellomusic.ui.player.lockScreenRendition
import androidx.compose.ui.geometry.Size
import kotlin.math.ceil
import androidx.compose.ui.platform.LocalFontFamilyResolver
import androidx.compose.ui.graphics.asComposePath
import android.graphics.Typeface
import android.graphics.RectF
import androidx.compose.ui.geometry.Offset
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.draw.drawWithCache
import com.music.hellomusic.ui.player.lockScreenTrackSwipe
import com.music.hellomusic.ui.player.rememberLockScreenTrackSwipe
import com.music.hellomusic.ui.player.LockScreenTrackSwipe
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.graphics.painter.Painter
import kotlin.math.roundToInt
import com.music.hellomusic.ui.player.vibrantChrome
import com.music.hellomusic.ui.player.VibrantChromeInk
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.foundation.Canvas
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import com.music.hellomusic.ui.player.LockScreenLyrics
import com.music.hellomusic.playback.PlaybackPosition
import com.music.hellomusic.data.lyrics.LyricsRepository
import com.music.hellomusic.data.lyrics.LyricLine
import com.music.hellomusic.data.lyrics.EmbeddedLyrics
import androidx.compose.animation.fadeOut
import androidx.compose.animation.fadeIn
import androidx.compose.material3.MaterialTheme
import com.music.hellomusic.ui.player.additiveChrome
import com.music.hellomusic.ui.player.LockScreenNowPlaying
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import com.music.hellomusic.ui.icons.SfIcons
import com.music.hellomusic.ui.theme.stableStatusBarInsets
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.animation.core.Animatable
import androidx.compose.runtime.snapshotFlow
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionCommand
import coil3.compose.AsyncImage
import com.composables.sfsymbols.SfSymbols
import com.composables.sfsymbols.monochrome.SFFlashlightOffFill
import com.composables.sfsymbols.monochrome.SFFlashlightOnFill
import com.music.hellomusic.R
import com.music.hellomusic.auth.SignedIn
import com.music.hellomusic.data.LikeState
import com.music.hellomusic.data.OfflinePlaylists
import com.music.hellomusic.data.canvas.CanvasSource
import com.music.hellomusic.data.model.LikeStatus
import com.music.hellomusic.data.model.PLAYER_ART_PX
import com.music.hellomusic.data.model.Song
import com.music.hellomusic.data.model.artworkAt
import com.music.hellomusic.data.settings.AppSettings
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.layout.layout
import com.music.hellomusic.ui.components.backdrop.backdrops.rememberLayerBackdrop
import com.music.hellomusic.ui.components.backdrop.backdrops.layerBackdrop
import com.music.hellomusic.ui.components.backdrop.backdrops.LayerBackdrop
import com.music.hellomusic.data.settings.GlassLook
import com.music.hellomusic.data.wallpaper.LockScreenGlasses
import com.music.hellomusic.data.wallpaper.LockWallpaper
import com.music.hellomusic.data.wallpaper.LockWallpaperImage
import com.music.hellomusic.data.wallpaper.LockWallpaperImages
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.layout.onSizeChanged
import com.music.hellomusic.playback.ACTION_TOGGLE_FAVORITE
import com.music.hellomusic.playback.rememberMediaController
import com.music.hellomusic.playback.rememberPlayerState
import com.music.hellomusic.ui.components.optimizedHazeEffect
import com.music.hellomusic.ui.graphics.FADE_CURVE_STOPS
import com.music.hellomusic.ui.graphics.smootherStep
import com.music.hellomusic.ui.player.CanvasArtworkPlayer
import com.music.hellomusic.ui.player.CanvasContentMode
import com.music.hellomusic.ui.player.FullArtworkBlurBackdrop
import com.music.hellomusic.ui.player.PlayerPlatform
import com.music.hellomusic.ui.player.rememberCanvasArtwork
import com.music.hellomusic.ui.player.rememberFullArtworkBlurImage
import dev.chrisbanes.haze.ExperimentalHazeApi
import dev.chrisbanes.haze.HazeEffectScope
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeStyle
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.hazeSource
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** How much of the sleeve's height melts into the blurred cover below it */
private const val ART_FADE_FRACTION = 0.3f

/** How much of the sleeve's height melts into the blurred cover above it. */
private const val ART_TOP_FADE_FRACTION = 0.14f

/** How much smaller the artwork is by the time it has dissolved into the photo. */
private const val ART_SHRINK = 0.1f

/** How much of its width melts away at each side by then, so that no edge of it is ever seen. */
private const val ART_SIDE_FADE = 0.2f
private val CLIP_ROUND = 48.dp

// The layout NIVAS set on the lock screen adjuster, in pixels of a 720 x 1600
// screen with 1.75 to the dp. The top half is measured from the top of the
// screen and the card and buttons from its foot.

/** Where the sleeve's middle sits, as a share of the screen's height. */
private const val ART_MIDDLE = 700f / 1600f

/** The middle of the large clock's figures, and of the date over them. */
private val CLOCK_MIDDLE = (317 / 1.75f).dp
private val CLOCK_DATE_MIDDLE = (193 / 1.75f).dp
private val CLOCK_SHIFT = (-5 / 1.75f).dp
private const val CLOCK_SCALE = 1.07f
private const val CLOCK_DATE_SCALE = 1.06f

private const val CARD_TRANSPORT_SCALE = 1.22f
private val CARD_CORNER = (81 / 1.75f).dp

private const val QUICK_ACTION_SCALE = 1.11f
private val QUICK_ACTION_SIDE = 11.7.dp
private val QUICK_ACTION_FOOT = 17.4.dp
private val CARD_TO_ACTIONS = 33.7.dp

/** Where a sleeve [art] tall starts, its middle at [ART_MIDDLE] of the [screen]. */
private fun artTop(screen: Dp, art: Dp): Dp =
    (screen * ART_MIDDLE - art / 2).coerceIn(0.dp, (screen - art).coerceAtLeast(0.dp))

/** The lyrics' inset from the screen's sides, as in the main player's column. */
private val LYRICS_SIDE_PADDING = 26.dp

/** How far the lyrics take to dissolve, under the status bar and into the card. */
private val LYRICS_FADE_TOP = 120.dp
private val LYRICS_FADE_BOTTOM = 80.dp

/** How often a playing motion cover hands a frame to the backdrop, so its colour follows the clip. */
private const val LIVE_BACKDROP_REFRESH_MS = 100L

/** The longest edge of those frames: nothing finer survives the blur. */
private const val LIVE_BACKDROP_CAPTURE_PX = 64

private val CardShape = RoundedCornerShape(CARD_CORNER)

/**
 * The lock screen player: a clock over the full-bleed sleeve, the media card
 * near the foot of the screen, the flashlight and open-app buttons either side below it
 * and a home indicator to swipe up from.
 *
 * The sleeve is the main player's: a still cover full-width from the top edge,
 * melting into its own pre-blurred copy below and blurred again under the
 * status bar and clock; a motion cover the same, in the portrait rendition
 * where the provider has one; a Spotify Canvas across the whole screen, the
 * blur then at both ends.
 */
@Composable
internal fun LockScreenPlayer(
    /** Bumps each time an unlock that was asked for is called off. */
    unlockCancels: Int,
    /** The phone's lock has been opened, though this may still be showing. */
    unlocked: Boolean,
    /** It was opened by a face or a fingerprint: plays the animation round the camera. */
    faceUnlock: Boolean,
    /** A swipe opens the phone with nothing more asked. */
    swipeOpens: Boolean,
    /** The system's lock screen has gone: time to leave, then to say [onOpened]. */
    opening: Boolean,
    /** An app is about to cover this, so it stays where it is. */
    opensApp: Boolean,
    /** What is behind this window shows wherever nothing is drawn. */
    seeThrough: Boolean,
    onOpened: () -> Unit,
    onUnlock: () -> Unit,
    /** The flashlight and open-app buttons are wanted at all. */
    quickActions: Boolean,
    torchAvailable: Boolean,
    torchOn: Boolean,
    onToggleTorch: () -> Unit,
    onOpenApp: () -> Unit,
) {
    val largeClock by AppSettings.lockScreenLargeClock.collectAsStateWithLifecycle()
    val wallpaper by LockWallpaper.config.collectAsStateWithLifecycle()
    val photo by LockWallpaperImages.current.collectAsStateWithLifecycle()
    val glasses = rememberLockScreenGlasses()
    val playerWanted by AppSettings.lockScreenPlayer.collectAsStateWithLifecycle()
    val reduced by AppSettings.reduceAnimation.collectAsStateWithLifecycle()
    val softens by AppSettings.progressiveBlur.collectAsStateWithLifecycle()
    val playback by LockScreenController.modes.mode.collectAsStateWithLifecycle()
    val serviceThere by LockScreenController.modes.attached.collectAsStateWithLifecycle()

    // Without a photo there is nothing else to show than the player.
    val hasPhoto = wallpaper.active
    val wantsMusic = !hasPhoto || (playerWanted && playback != LockScreenMode.WALLPAPER)
    // Asking for a controller starts the playback service, which an everyday
    // lock screen has no business doing.
    val controller = if (!hasPhoto || (playerWanted && serviceThere)) rememberMediaController() else null
    val player = rememberPlayerState(controller)
    val song = player.song

    var artReady by remember { mutableStateOf(false) }
    val mode = if (!hasPhoto || (wantsMusic && song != null)) {
        playback.takeIf { it != LockScreenMode.WALLPAPER } ?: LockScreenMode.MUSIC_PAUSED
    } else {
        LockScreenMode.WALLPAPER
    }
    val blend = rememberLockScreenBlend(mode, hasPhoto, reduced) { artReady }
    val musicThere by remember(blend) { derivedStateOf { blend.music > 0f || blend.cardThere } }
    // Kept until it has faded out, whatever became of the queue.
    var lastSong by remember { mutableStateOf<Song?>(null) }
    LaunchedEffect(song, musicThere) { if (song != null) lastSong = song else if (!musicThere) lastSong = null }
    val shownSong = (song ?: lastSong).takeIf { mode != LockScreenMode.WALLPAPER || musicThere }
    LaunchedEffect(shownSong == null) { if (shownSong == null) artReady = false }
    val doing = blend.shown(mode)
    SideEffect { LockScreenController.shown.value = doing }

    val unlockSwipe = rememberLockScreenUnlockSwipe(unlockCancels, unlocked)
    val opensNow by rememberUpdatedState(swipeOpens)
    // Kept for the rest of the session, so lyrics opened on one lock are
    // still up on the next.
    var lyricsOpen by remember { mutableStateOf(LockScreenController.lyricsOpen) }
    val toggleLyrics = {
        lyricsOpen = !lyricsOpen
        LockScreenController.lyricsOpen = lyricsOpen
    }

    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .lockScreenUnlockSwipe(unlockSwipe, { opensNow }, onUnlock),
    ) {
        val width = maxWidth
        val height = maxHeight
        val heightPx = constraints.maxHeight.toFloat()
        val liftShare = { (-unlockSwipe.lift / (heightPx * 0.35f)).coerceIn(0f, 1f) }
        /** How much of the lock screen's own ground is left over the opened phone. */
        val ground = remember { Animatable(1f) }

        // The face animation plays on the lock screen, never under or after it:
        // once the PIN pad is off, with the clock and the card back in place.
        val focused = LocalWindowInfo.current.isWindowFocused
        var playFace by remember { mutableStateOf(false) }
        var faceShown by remember { mutableStateOf(false) }
        LaunchedEffect(faceUnlock, focused || opening) {
            if (!faceUnlock) {
                playFace = false
                faceShown = false
            } else if (focused || opening) {
                playFace = true
            }
        }
        LaunchedEffect(faceUnlock) {
            if (faceUnlock && unlockSwipe.unlocking && !unlockSwipe.sheet) unlockSwipe.settle()
        }
        val closing by rememberUpdatedState(onOpened)
        val straightToApp by rememberUpdatedState(opensApp)
        val canSeeThrough by rememberUpdatedState(seeThrough)
        LaunchedEffect(opening) {
            if (!opening) return@LaunchedEffect
            val swipedAway = unlockSwipe.unlocking
            if (faceUnlock && !swipedAway) {
                withTimeoutOrNull(FACE_UNLOCK_MS + 500) { snapshotFlow { faceShown }.first { it } }
            }
            if (!straightToApp) coroutineScope {
                if (canSeeThrough) launch { ground.animateTo(0f, tween(GROUND_FADE_MS, easing = FastOutSlowInEasing)) }
                if (swipedAway) {
                    snapshotFlow { unlockSwipe.lift }.first { it <= -heightPx }
                } else {
                    unlockSwipe.open(heightPx)
                }
            }
            closing()
        }

        LockScreenGround(
            shownSong,
            photo.takeIf { hasPhoto },
            { blend.music },
            // Darker under the sheet, so that its foot stands out, and clearing as it rises.
            { if (unlockSwipe.sheet) 0.6f - 0.35f * liftShare() else 0.28f },
            Modifier.fillMaxSize().graphicsLayer {
                alpha = ground.value
                // Settles into place behind the sheet, as the home screen does.
                val scale = if (unlockSwipe.sheet) 1.12f - 0.12f * liftShare() else 1f
                scaleX = scale
                scaleY = scale
            },
        )

        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer {
                    if (unlockSwipe.sheet) {
                        translationY = unlockSwipe.lift
                        // Square while it fills the screen, round as soon as its foot is in sight.
                        val round = (-unlockSwipe.lift / SHEET_CORNER_TRAVEL.toPx()).coerceIn(0f, 1f)
                        shape = RoundedCornerShape(bottomStart = SHEET_CORNER * round, bottomEnd = SHEET_CORNER * round)
                        clip = round > 0f
                    }
                },
        ) {
            if (shownSong != null || hasPhoto) {
                val swipe = shownSong?.let { rememberLockScreenTrackSwipe(it) }
                val liveSong = rememberUpdatedState(shownSong)
                Box(
                    Modifier
                        .fillMaxSize()
                        .then(
                            if (swipe == null || shownSong == null || mode == LockScreenMode.WALLPAPER) Modifier else Modifier.lockScreenTrackSwipe(
                                swipe = swipe,
                                song = shownSong,
                                queue = player.queue,
                                queueIndex = player.queueIndex,
                                hasPrevious = player.hasPrevious,
                                hasNext = player.hasNext,
                                currentSong = { liveSong.value },
                                onPrevious = { controller?.seekToPreviousMediaItem() },
                                onNext = { controller?.seekToNextMediaItem() },
                            ),
                        ),
                ) {
                    val lyricsShown = lyricsOpen && mode != LockScreenMode.WALLPAPER
                    LockScreenSleeve(
                        song = shownSong,
                        isPlaying = player.isPlaying,
                        width = width,
                        height = height,
                        lyricsOpen = lyricsShown,
                        photo = if (!hasPhoto) null else ({
                            LockScreenPhoto(
                                photo,
                                softness = { if (softens) blend.music else 0f },
                                grown = { if (reduced) 0f else blend.music },
                            )
                        }),
                        music = { blend.music },
                        shrinks = !reduced,
                        onArtReady = { artReady = true },
                        // Swiped up on a locked phone, the cover melts into its blurred copy
                        // and stays, while what is on it goes up with the finger.
                        artLayer = { if (!unlockSwipe.sheet) alpha = 1f - liftShare() },
                        chromeLayer = {
                            if (!unlockSwipe.sheet) {
                                translationY = unlockSwipe.lift
                                alpha = 1f - liftShare()
                            }
                            // Kept out of a layer of its own, which its blending can't see out of.
                            compositingStrategy = CompositingStrategy.ModulateAlpha
                        },
                    ) { haze, backdrop ->
                        LockScreenChrome(
                            song = shownSong,
                            controller = controller,
                            isPlaying = player.isPlaying,
                            isLoading = player.isLoading,
                            position = player.position,
                            durationMs = player.durationMs,
                            hasNext = player.hasNext,
                            lyricsOpen = lyricsShown,
                            onToggleLyrics = toggleLyrics,
                            haze = haze,
                            backdrop = backdrop,
                            glasses = glasses,
                            glassDate = hasPhoto && wallpaper.glassDate,
                            largeClock = largeClock,
                            quickActions = quickActions,
                            torchAvailable = torchAvailable,
                            torchOn = torchOn,
                            onToggleTorch = onToggleTorch,
                            onOpenApp = onOpenApp,
                            swipe = swipe,
                            blend = blend,
                            canDismiss = hasPhoto && mode == LockScreenMode.MUSIC_PAUSED,
                            onDismiss = { LockScreenController.modes.dismiss() },
                        )
                    }
                }
            } else {
                LockScreenClock(
                    largeClock,
                    haze = null,
                    backdrop = null,
                    glass = { glasses.musicClock },
                    Modifier.align(Alignment.TopCenter).graphicsLayer {
                        if (!unlockSwipe.sheet) {
                            translationY = unlockSwipe.lift
                            alpha = 1f - liftShare()
                        }
                    },
                )
            }
        }

        // Keeps the phone's own home gesture off the strip the swipe starts in.
        Box(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(UNLOCK_EDGE_HEIGHT)
                .systemGestureExclusion(),
        )
        HomeIndicator(
            Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 8.dp)
                .graphicsLayer {
                    translationY = unlockSwipe.lift
                    alpha = 1f - liftShare()
                },
        )
        LockScreenFaceUnlock(playFace, Modifier.graphicsLayer { alpha = ground.value }) { faceShown = true }
    }
}

/** What lies behind the lock screen as it is swiped up: the cover or the photo, blurred and dimmed. Never bare black. */
@Composable
private fun LockScreenGround(
    song: Song?,
    photo: LockWallpaperImage?,
    /** How much of the music there is over the photo. */
    music: () -> Float,
    dim: () -> Float,
    modifier: Modifier = Modifier,
) {
    Box(modifier.background(Color.Black)) {
        if (photo != null) Canvas(Modifier.fillMaxSize()) { drawCovering(photo.soft) }
        if (song != null) {
            val art = PlayerPlatform.host.rememberRemoteArtworkUrl(song)
            FullArtworkBlurBackdrop(
                rememberFullArtworkBlurImage(art, PLAYER_ART_PX),
                if (photo == null) Modifier.fillMaxSize() else Modifier.fillMaxSize().graphicsLayer { alpha = music() },
            )
        }
        if (song != null || photo != null) Canvas(Modifier.fillMaxSize()) { drawRect(Color.Black, alpha = dim()) }
    }
}

/** The corners at the foot of the lock screen once it is lifted, and how soon they are fully round. */
private val SHEET_CORNER = 44.dp
private val SHEET_CORNER_TRAVEL = 48.dp

/** How long the ground takes to clear off what was open on the phone. */
private const val GROUND_FADE_MS = 360

/** The top of the compact clock. */
@Composable
private fun clockTop(): Dp =
    stableStatusBarInsets().asPaddingValues().calculateTopPadding() + 42.dp

/** Puts this in the middle of its parent's width, [x] to the side, with its own middle [y] from the top. */
private fun Modifier.middleAt(y: Dp, x: Dp = 0.dp): Modifier = layout { measurable, constraints ->
    val it = measurable.measure(constraints.copy(minWidth = 0, minHeight = 0))
    layout(it.width, 0) { it.place(x.roundToPx(), y.roundToPx() - it.height / 2) }
}

/**
 * The artwork layers over the listener's [photo], recorded for the blurs drawn
 * over them, with [chrome] laid on top. The one place where the two meet, so
 * that the glass always bends whatever mix of them is showing.
 */
@Composable
internal fun LockScreenSleeve(
    /** Null while there is only the photo. */
    song: Song?,
    isPlaying: Boolean,
    width: Dp,
    height: Dp,
    /** Lyrics are up: the whole sleeve goes behind a blur for them to sit on. */
    lyricsOpen: Boolean,
    photo: (@Composable () -> Unit)?,
    /** How much of the artwork shows over the photo. */
    music: () -> Float,
    /** The artwork shrinks as it goes. */
    shrinks: Boolean,
    onArtReady: () -> Unit,
    /** Overrides the settings, for a preview of ones not saved yet. */
    options: LockArtworkOptions? = null,
    artLayer: GraphicsLayerScope.() -> Unit,
    chromeLayer: GraphicsLayerScope.() -> Unit,
    chrome: @Composable (haze: HazeState, backdrop: LayerBackdrop) -> Unit,
) {
    val haze = remember { HazeState() }
    // Everything behind the clock and the card, for their glass to bend.
    val backdrop = rememberLayerBackdrop()
    var canvasShowing by remember { mutableStateOf(false) }
    val statusTop = stableStatusBarInsets().asPaddingValues().calculateTopPadding()
    val topBlurHeight = statusTop + 96.dp
    val overPhoto = photo != null
    // The cover of the first song may still be loading when the music starts.
    // Over the photo it comes in when it is there; on its own there is nothing to wait over.
    var ready by remember { mutableStateOf(false) }
    val readyShare by animateFloatAsState(if (ready) 1f else 0f, tween(if (ready) 320 else 0), label = "lockArtReady")
    LaunchedEffect(song == null) { if (song == null) ready = false }
    val share = { if (overPhoto) music() * readyShare else 1f }
    val covered by remember(overPhoto) { derivedStateOf { song != null && share() >= 1f } }

    Box(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().graphicsLayer(artLayer).layerBackdrop(backdrop)) {
            Box(Modifier.fillMaxSize().hazeSource(haze)) {
                // Not drawn under a cover that hides all of it.
                if (photo != null && !covered) photo()
                if (song != null) {
                    LockScreenArtwork(
                        song = song,
                        isPlaying = isPlaying,
                        options = options,
                        width = width,
                        height = height,
                        shrunk = { if (shrinks) 1f - share() else 0f },
                        onReady = {
                            ready = true
                            onArtReady()
                        },
                        onCanvasShowing = { canvasShowing = it },
                        modifier = if (overPhoto) Modifier.graphicsLayer { alpha = share() } else Modifier,
                    )
                } else {
                    canvasShowing = false
                }
            }

            // A Canvas runs under the status bar, so that gets a soft, dimmed band.
            // A cover starts below it and has the blurred one there already.
            if (canvasShowing) Box(
                Modifier
                    .fillMaxWidth()
                    .height(topBlurHeight)
                    .graphicsLayer { alpha = share() }
                    .lockGlass(haze, edgeBlurStyle) {
                        mask = Brush.verticalGradient(0f to Color.Black, 0.55f to Color.Black.copy(alpha = 0.6f), 1f to Color.Transparent)
                    }
                    .background(Brush.verticalGradient(0f to Color.Black.copy(alpha = 0.32f), 1f to Color.Transparent)),
            )

            // A Canvas has no blurred cover under its foot to melt into, so the
            // card and the buttons get a blurred, dimmed band of their own.
            if (canvasShowing) {
                Box(
                    Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .height(height * 0.42f)
                        .graphicsLayer { alpha = share() }
                        .lockGlass(haze, edgeBlurStyle) {
                            mask = Brush.verticalGradient(0f to Color.Transparent, 0.45f to Color.Black, 1f to Color.Black)
                        }
                        .background(Brush.verticalGradient(0f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.38f))),
                )
            }

            // The lyrics state: everything behind the card blurred and dimmed, as
            // the main player's lyrics sit on its blurred cover.
            val lyricsBlur by animateFloatAsState(
                targetValue = if (lyricsOpen) 1f else 0f,
                animationSpec = tween(if (lyricsOpen) 380 else 280, easing = FastOutSlowInEasing),
                label = "lockLyricsBlur",
            )
            if (lyricsBlur > 0f) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .graphicsLayer { alpha = lyricsBlur * share() }
                        .lockGlass(haze, lyricsBlurStyle)
                        .background(Color.Black.copy(alpha = 0.22f)),
                )
            }
        }

        Box(Modifier.fillMaxSize().graphicsLayer(chromeLayer)) {
            chrome(haze, backdrop)
        }
    }
}

/** How the cover is shown: cropped tall, and with the song's video where it has one. */
internal data class LockArtworkOptions(
    val tall: Boolean,
    val animated: Boolean,
    /** A drawn cover for a preview with no song to take one from. */
    val standIn: Boolean = false,
)

/** What a preview shows for a cover when nothing has been played yet. */
@Composable
private fun StandInCover(top: Dp, height: Dp, shrunk: () -> Float) {
    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF5B2A4F), Color(0xFF3A2358), Color(0xFF17162E)))))
    Box(
        Modifier
            .offset(y = top)
            .fillMaxWidth()
            .height(height)
            .graphicsLayer {
                compositingStrategy = CompositingStrategy.Offscreen
                val scale = 1f - ART_SHRINK * shrunk()
                scaleX = scale
                scaleY = scale
            }
            .edgeFade(top = ART_TOP_FADE_FRACTION, bottom = ART_FADE_FRACTION, sides = { ART_SIDE_FADE * shrunk() })
            .background(Brush.linearGradient(listOf(Color(0xFFFF7A59), Color(0xFFE0457B), Color(0xFF6A3BC4)))),
        contentAlignment = Alignment.Center,
    ) {
        Icon(SfIcons.MusicNote, null, Modifier.size(104.dp), tint = Color.White.copy(alpha = 0.85f))
    }
}

/** The cover of [song], still or moving, over its own blurred copy. */
@Composable
private fun LockScreenArtwork(
    song: Song,
    isPlaying: Boolean,
    options: LockArtworkOptions?,
    width: Dp,
    height: Dp,
    /** From 0, full size, to 1, as small as it gets while it dissolves. */
    shrunk: () -> Float,
    onReady: () -> Unit,
    /** Whether a full-screen Spotify Canvas is showing. */
    onCanvasShowing: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val remoteArt = PlayerPlatform.host.rememberRemoteArtworkUrl(song)
    val artworkUrl = remoteArt.artworkAt(PLAYER_ART_PX)
    val blur = rememberFullArtworkBlurImage(remoteArt, PLAYER_ART_PX)
    val tallSetting by AppSettings.lockScreenTallArtwork.collectAsStateWithLifecycle()
    val animatedSetting by AppSettings.lockScreenAnimatedArtwork.collectAsStateWithLifecycle()
    val tallArtwork = options?.tall ?: tallSetting
    val animatedArtwork = options?.animated ?: animatedSetting
    val canvas = if (animatedArtwork) rememberCanvasArtwork(song) else null
    // The rendition the main player picks at this width, so the clip it has
    // already cached is the one played here rather than a second download.
    val clip = remember(canvas, width) { canvas?.lockScreenRendition(width) }
    val spotify = clip?.source == CanvasSource.SPOTIFY
    var clipAspect by remember(clip?.url) { mutableFloatStateOf(0f) }
    var clipRendered by remember(clip?.url) { mutableStateOf(false) }
    val clipShowing = clip != null && clipRendered
    val stillAlpha by animateFloatAsState(if (clipShowing) 0f else 1f, tween(450), label = "lockStill")

    val stillHeight = if (tallArtwork) width * 4f / 3f else width
    val clipPortrait = clipAspect > 0f && clipAspect < 1f
    val clipHeight = when {
        spotify -> height
        clipPortrait -> minOf(width / clipAspect, height * 0.8f)
        else -> width
    }
    val stillTop = artTop(height, stillHeight)
    val clipTop = artTop(height, clipHeight)
    // Frames off the playing clip, for a backdrop that follows its colour as
    // the main player's does. Not for a Canvas: it is the backdrop itself.
    var liveFrame by remember(clip?.url) { mutableStateOf<ImageBitmap?>(null) }
    val followClip = clip != null && !spotify
    val backdropFrame = liveFrame.takeIf { followClip && clipShowing }
    val told by rememberUpdatedState(onReady)
    LaunchedEffect(blur != null || remoteArt == null) { if (blur != null || remoteArt == null) told() }
    val toldCanvas by rememberUpdatedState(onCanvasShowing)
    LaunchedEffect(spotify && clipShowing) { toldCanvas(spotify && clipShowing) }

    Box(modifier.fillMaxSize()) {
        SleeveBackdrop(blur, backdropFrame, Modifier.fillMaxSize())
        if (remoteArt == null && options?.standIn == true) StandInCover(stillTop, stillHeight, shrunk)
        if (stillAlpha > 0f && artworkUrl != null) {
            AsyncImage(
                // The player's own request: its decode, not a second one.
                model = lockScreenCoverRequest(context, remoteArt).build(),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .offset(y = stillTop)
                    .fillMaxWidth()
                    .height(stillHeight)
                    .graphicsLayer {
                        alpha = stillAlpha
                        compositingStrategy = CompositingStrategy.Offscreen
                        val scale = 1f - ART_SHRINK * shrunk()
                        scaleX = scale
                        scaleY = scale
                    }
                    .edgeFade(top = ART_TOP_FADE_FRACTION, bottom = ART_FADE_FRACTION, sides = { ART_SIDE_FADE * shrunk() }),
            )
        }
        if (clip != null) {
            // Same footprint as the still: full width, centred, the clip's own
            // height. A Spotify Canvas is the whole screen instead.
            val clipBox = if (spotify) Modifier.fillMaxSize() else Modifier
                .offset(y = clipTop)
                .fillMaxWidth()
                .height(clipHeight)
                // A video takes no soft edge, so as it leaves the edges of the
                // screen it rounds off instead.
                .graphicsLayer {
                    val gone = shrunk()
                    if (gone > 0f) {
                        val scale = 1f - ART_SHRINK * gone
                        scaleX = scale
                        scaleY = scale
                        shape = RoundedCornerShape(CLIP_ROUND * gone)
                        this.clip = true
                    }
                }
            CanvasArtworkPlayer(
                canvas = clip,
                isPlaying = isPlaying,
                contentMode = CanvasContentMode.CROP,
                onAspectRatioChanged = { clipAspect = it },
                portraitRevealBounds = with(density) { IntSize(width.roundToPx(), height.roundToPx()) },
                onRenderedChanged = { clipRendered = it },
                frameCapturePx = if (followClip) LIVE_BACKDROP_CAPTURE_PX else 0,
                refreshFrameEveryMs = LIVE_BACKDROP_REFRESH_MS.takeIf { followClip && isPlaying },
                onFrameCaptured = { if (followClip) liveFrame = it },
                bottomFade = if (spotify) 0f else ART_FADE_FRACTION * (width / clipHeight).coerceAtMost(1f),
                modifier = clipBox,
            )
            // The clip's top edge: a video surface won't take a fade from a
            // layer round it, so the blurred cover is drawn back over it
            // instead, solid above the clip and dissolving down into it.
            if (!spotify && clipShowing) {
                val clipTopPx = with(density) { clipTop.toPx() }
                val fadePx = with(density) { (clipHeight * ART_TOP_FADE_FRACTION).toPx() }
                SleeveBackdrop(
                    blur,
                    backdropFrame,
                    Modifier
                        .fillMaxSize()
                        .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                        .drawWithContent {
                            drawContent()
                            drawRect(
                                brush = Brush.verticalGradient(
                                    colorStops = Array(FADE_CURVE_STOPS + 1) { i ->
                                        val t = i / FADE_CURVE_STOPS.toFloat()
                                        t to Color.Black.copy(alpha = 1f - smootherStep(t))
                                    },
                                    startY = clipTopPx,
                                    endY = clipTopPx + fadePx,
                                ),
                                blendMode = BlendMode.DstIn,
                            )
                        },
                )
            }
        }
    }
}

/**
 * The blurred cover the sleeve melts into, or, while a motion cover plays, the
 * clip's latest [frame] blown up and blurred over it, so the colour above and
 * below the clip moves with it as the main player's backdrop does.
 */
@Composable
private fun SleeveBackdrop(blur: ImageBitmap?, frame: ImageBitmap?, modifier: Modifier = Modifier) {
    Box(modifier) {
        FullArtworkBlurBackdrop(blur, Modifier.fillMaxSize())
        val frameAlpha by animateFloatAsState(if (frame != null) 1f else 0f, tween(450), label = "lockLiveBackdrop")
        var shown by remember { mutableStateOf<ImageBitmap?>(null) }
        if (frame != null) shown = frame
        val bitmap = shown
        if (bitmap != null && frameAlpha > 0f) {
            Canvas(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        alpha = frameAlpha
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                            val radius = LIVE_BACKDROP_BLUR.toPx()
                            renderEffect = BlurEffect(radius, radius, TileMode.Clamp)
                        }
                        clip = true
                    },
            ) {
                // Cropped to fill, as the still blur is.
                val scale = maxOf(size.width / bitmap.width, size.height / bitmap.height)
                val w = bitmap.width * scale
                val h = bitmap.height * scale
                drawImage(
                    image = bitmap,
                    dstOffset = IntOffset(((size.width - w) / 2).roundToInt(), ((size.height - h) / 2).roundToInt()),
                    dstSize = IntSize(w.roundToInt(), h.roundToInt()),
                    filterQuality = FilterQuality.Low,
                )
                drawRect(Color.Black.copy(alpha = 0.3f))
            }
        }
    }
}

private val LIVE_BACKDROP_BLUR = 48.dp

private val lyricsBlurStyle = HazeStyle(
    backgroundColor = Color.Transparent,
    tints = emptyList(),
    blurRadius = 56.dp,
    noiseFactor = 0f,
    fallbackTint = HazeTint(Color.Black.copy(alpha = 0.55f)),
)

/**
 * A blur of the sleeve under this element. Every area of [haze] is drawn,
 * whatever its z-index, and the real blur is asked for outright on a phone
 * that can draw one: left to its defaults, Haze settled for the flat
 * fallback tint here.
 */
@OptIn(ExperimentalHazeApi::class)
internal fun Modifier.lockGlass(
    haze: HazeState,
    style: HazeStyle,
    block: (HazeEffectScope.() -> Unit)? = null,
): Modifier = optimizedHazeEffect(haze, style) {
    canDrawArea = { true }
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) blurEnabled = true
    block?.invoke(this)
}

private val edgeBlurStyle = HazeStyle(
    backgroundColor = Color.Transparent,
    tints = emptyList(),
    blurRadius = 36.dp,
    noiseFactor = 0f,
    fallbackTint = HazeTint(Color.Black.copy(alpha = 0.25f)),
)

private val buttonGlassStyle = HazeStyle(
    backgroundColor = Color.Transparent,
    tints = listOf(HazeTint(Color.Black.copy(alpha = 0.16f))),
    blurRadius = 24.dp,
    noiseFactor = 0f,
    fallbackTint = HazeTint(Color.Black.copy(alpha = 0.38f)),
)

/**
 * The content's [top] and [bottom] shares dissolve on a smootherstep, into
 * whatever is under it. Needs an offscreen layer under it.
 */
private fun Modifier.edgeFade(top: Float, bottom: Float, sides: () -> Float = { 0f }): Modifier = drawWithContent {
    drawContent()
    val stops = Array(FADE_CURVE_STOPS + 1) { i ->
        val t = i / FADE_CURVE_STOPS.toFloat()
        t to Color.Black.copy(alpha = 1f - smootherStep(t))
    }
    drawRect(
        brush = Brush.verticalGradient(colorStops = stops, startY = size.height * (1f - bottom), endY = size.height),
        blendMode = BlendMode.DstIn,
    )
    drawRect(
        brush = Brush.verticalGradient(colorStops = stops, startY = size.height * top, endY = 0f),
        blendMode = BlendMode.DstIn,
    )
    val side = sides() * size.width
    if (side > 0f) {
        drawRect(Brush.horizontalGradient(colorStops = stops, startX = side, endX = 0f), blendMode = BlendMode.DstIn)
        drawRect(Brush.horizontalGradient(colorStops = stops, startX = size.width - side, endX = size.width), blendMode = BlendMode.DstIn)
    }
}

/** Clock, card, flashlight and open-app button — everything drawn over the sleeve. */
@Composable
internal fun LockScreenChrome(
    /** Null while there is no music to show: then there is no card. */
    song: Song?,
    controller: MediaController?,
    isPlaying: Boolean,
    isLoading: Boolean,
    position: PlaybackPosition,
    durationMs: Long,
    hasNext: Boolean,
    lyricsOpen: Boolean,
    onToggleLyrics: () -> Unit,
    haze: HazeState,
    backdrop: LayerBackdrop,
    glasses: LockScreenGlasses,
    /** The date is glass too. */
    glassDate: Boolean,
    largeClock: Boolean,
    quickActions: Boolean,
    torchAvailable: Boolean,
    torchOn: Boolean,
    onToggleTorch: () -> Unit,
    onOpenApp: () -> Unit,
    swipe: LockScreenTrackSwipe?,
    blend: LockScreenBlend,
    /** The card can be swiped down and away. */
    canDismiss: Boolean,
    onDismiss: () -> Boolean,
) {
    val clockGlass = { glasses.wallpaperClock.towards(glasses.musicClock, blend.music) }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(
            Modifier
                .widthIn(max = 520.dp)
                .fillMaxSize()
                .padding(bottom = QUICK_ACTION_FOOT),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // Above the card: the clock over the artwork, or, with the lyrics
            // up, the lyrics in its place over the blurred screen.
            val statusTop = stableStatusBarInsets().asPaddingValues().calculateTopPadding()
            Box(Modifier.weight(1f).fillMaxWidth()) {
                androidx.compose.animation.AnimatedVisibility(
                    visible = !lyricsOpen,
                    enter = fadeIn(tween(320)),
                    exit = fadeOut(tween(200)),
                    modifier = Modifier.align(Alignment.TopCenter),
                ) {
                    LockScreenClock(largeClock, haze, backdrop, clockGlass, glassDate = glassDate)
                }
                androidx.compose.animation.AnimatedVisibility(
                    visible = lyricsOpen,
                    enter = fadeIn(tween(320)),
                    exit = fadeOut(tween(200)),
                    modifier = Modifier.fillMaxSize().graphicsLayer { alpha = blend.cardAlpha },
                ) {
                    if (song == null) return@AnimatedVisibility
                    val lyrics = rememberLockScreenLyrics(song, durationMs)
                    LockScreenLyrics(
                        lines = lyrics.lines,
                        trackKey = song.videoId,
                        looking = !lyrics.checked,
                        position = position,
                        isPlaying = isPlaying,
                        onSeek = { controller?.seekTo(it) },
                        // Just past the top fade, so the sung line is never in it.
                        focusTop = LYRICS_FADE_TOP + 8.dp,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(top = statusTop)
                            // Lines dissolve under the status bar and into the card.
                            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                            .drawWithContent {
                                drawContent()
                                // On a smootherstep each way, so the lines
                                // melt in rather than meet a visible edge.
                                val top = LYRICS_FADE_TOP.toPx().coerceAtMost(size.height / 2)
                                val bottom = LYRICS_FADE_BOTTOM.toPx().coerceAtMost(size.height / 2)
                                val stops = Array(FADE_CURVE_STOPS + 1) { i ->
                                    val t = i / FADE_CURVE_STOPS.toFloat()
                                    t to Color.Black.copy(alpha = smootherStep(t))
                                }
                                drawRect(
                                    Brush.verticalGradient(colorStops = stops, startY = 0f, endY = top),
                                    topLeft = Offset.Zero,
                                    size = Size(size.width, top),
                                    blendMode = BlendMode.DstIn,
                                )
                                drawRect(
                                    Brush.verticalGradient(colorStops = stops, startY = size.height, endY = size.height - bottom),
                                    topLeft = Offset(0f, size.height - bottom),
                                    size = Size(size.width, bottom),
                                    blendMode = BlendMode.DstIn,
                                )
                            }
                            .padding(horizontal = LYRICS_SIDE_PADDING),
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
            val cardThere by remember(blend) { derivedStateOf { blend.cardThere } }
            if (song != null && swipe != null && cardThere) {
                val dismissable by rememberUpdatedState(canDismiss)
                val dismiss by rememberUpdatedState(onDismiss)
                val belowCard = with(LocalDensity.current) { (CARD_TO_ACTIONS + QUICK_ACTION_SIZE + QUICK_ACTION_FOOT + 8.dp).toPx() }
                Box(
                    Modifier
                        .onSizeChanged { blend.travel = it.height + belowCard }
                        .lockScreenCardDismiss(blend, { dismissable }) { dismiss() },
                ) {
                    MediaCard(
                        song = song,
                        controller = controller,
                        isPlaying = isPlaying,
                        isLoading = isLoading,
                        positionMs = { position.positionMs },
                        durationMs = durationMs,
                        hasNext = hasNext,
                        lyricsOpen = lyricsOpen,
                        onToggleLyrics = onToggleLyrics,
                        swipe = swipe,
                        haze = haze,
                        backdrop = backdrop,
                        glass = glasses.card,
                        modifier = Modifier
                            .graphicsLayer {
                                translationY = blend.away * blend.travel
                                alpha = blend.cardAlpha
                                // As the rest: its text blends with what is behind the card.
                                compositingStrategy = CompositingStrategy.ModulateAlpha
                            }
                            .padding(horizontal = 13.dp),
                    )
                }
            }
            Spacer(Modifier.height(CARD_TO_ACTIONS))
            // The card keeps its place either way, so the screen doesn't
            // change shape with the setting.
            if (!quickActions) Spacer(Modifier.height(QUICK_ACTION_SIZE)) else Row(
                Modifier.fillMaxWidth().padding(horizontal = QUICK_ACTION_SIDE),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                if (torchAvailable) {
                    QuickAction(
                        iconSize = DpSize(22.dp, 22.dp) * QUICK_ACTION_SCALE,
                        icon = rememberVectorPainter(if (torchOn) SfSymbols.Monochrome.SFFlashlightOnFill else SfSymbols.Monochrome.SFFlashlightOffFill),
                        contentDescription = stringResource(R.string.lock_screen_flashlight),
                        active = torchOn,
                        haze = haze,
                        backdrop = backdrop,
                        glass = glasses.quickActions,
                        onHold = onToggleTorch,
                    )
                } else {
                    Spacer(Modifier.size(QUICK_ACTION_SIZE))
                }
                QuickAction(
                    icon = painterResource(R.drawable.ic_notification_logo),
                    iconSize = DpSize(26.dp, 26.dp) * QUICK_ACTION_SCALE,
                    contentDescription = stringResource(R.string.lock_screen_open_app),
                    active = false,
                    haze = haze,
                    backdrop = backdrop,
                    glass = glasses.quickActions,
                    onHold = onOpenApp,
                )
            }
        }
    }
}

/**
 * The clock, in the app's SF Pro: compact, the time and date on one line as
 * the lock screen shows them while music plays, or [large], the date over the
 * big time. Both blend into the artwork as the player's text does: the
 * compact time added on, so the cover tints it, its date dodged, so the
 * cover's colour comes back brighter; the large date added on, and the large
 * time glass over the sleeve's [haze] (see [GlassText]; plain white without one).
 *
 * The colon is the font's case form, centred on the figures as Apple sets a
 * clock, rather than the default one at lowercase height.
 */
@Composable
private fun LockScreenClock(
    large: Boolean,
    haze: HazeState?,
    backdrop: LayerBackdrop?,
    glass: () -> GlassLook,
    modifier: Modifier = Modifier,
    glassDate: Boolean = false,
) {
    val context = LocalContext.current
    var now by remember { mutableStateOf(LocalDateTime.now()) }
    LaunchedEffect(Unit) {
        while (true) {
            now = LocalDateTime.now()
            // To the turn of the next minute, so the clock changes when the minute does.
            delay((60 - now.second) * 1000L - now.nano / 1_000_000L + 50L)
        }
    }
    val locale = Locale.getDefault()
    val timeFormat = remember(locale) {
        DateTimeFormatter.ofPattern(if (DateFormat.is24HourFormat(context)) "H:mm" else "h:mm", locale)
    }
    val dateFormat = remember(locale, large) {
        DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, "EEEMMMd"), locale)
    }
    val family = MaterialTheme.typography.titleLarge.fontFamily
    if (large) {
        Box(modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
            val dateStyle = TextStyle(fontFamily = family, fontSize = 23.sp * CLOCK_DATE_SCALE, fontWeight = FontWeight.W700, letterSpacing = 0.sp)
            val dateAt = Modifier.middleAt(CLOCK_DATE_MIDDLE, CLOCK_SHIFT)
            if (glassDate && haze != null && backdrop != null) {
                GlassLine(now.format(dateFormat), dateStyle, haze, backdrop, { dateGlass(glass()) }, dateAt)
            } else {
                Text(
                    text = now.format(dateFormat),
                    style = dateStyle,
                    color = Color.White.copy(alpha = 0.84f),
                    modifier = dateAt.additiveChrome(true),
                )
            }
            val timeStyle = TextStyle(
                fontFamily = family,
                fontSize = 104.sp * CLOCK_SCALE,
                lineHeight = 104.sp * CLOCK_SCALE,
                fontWeight = FontWeight.W800,
                letterSpacing = (-2).sp,
                fontFeatureSettings = CLOCK_FEATURES,
                lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.Both),
            )
            val at = Modifier.middleAt(CLOCK_MIDDLE, CLOCK_SHIFT)
            if (haze != null && backdrop != null) {
                val shown = now.format(timeFormat)
                GlassText(rememberGlassGlyphs(shown, timeStyle), haze, backdrop, glass, CLOCK_SCALE, at.semantics { contentDescription = shown })
            } else {
                Text(now.format(timeFormat), style = timeStyle, color = Color.White, modifier = at)
            }
        }
        return
    }
    Row(modifier.padding(top = clockTop()), verticalAlignment = Alignment.Bottom) {
        Text(
            text = now.format(timeFormat),
            style = TextStyle(
                fontFamily = family,
                fontSize = 25.sp,
                fontWeight = FontWeight.W800,
                letterSpacing = (-0.2).sp,
                fontFeatureSettings = CLOCK_FEATURES,
            ),
            color = Color.White.copy(alpha = 0.86f),
            modifier = Modifier.additiveChrome(true),
        )
        Spacer(Modifier.width(22.dp))
        Text(
            text = now.format(dateFormat),
            style = TextStyle(fontFamily = family, fontSize = 25.sp, fontWeight = FontWeight.W700, letterSpacing = (-0.2).sp),
            color = VibrantChromeInk,
            modifier = Modifier.vibrantChrome(true),
        )
    }
}

/** The case colon, centred on the figures. */
private const val CLOCK_FEATURES = "case"

/**
 * [glyphs] in flat liquid glass: each one a pane of what is behind it, bent
 * and bright at its edges, in the clock's [glass]. A phone without the shader
 * gets a blurred and frosted pane instead.
 *
 * Sized to the ink, not the line, so that it is placed by the figures
 * themselves rather than by the font's ascent.
 */
@Composable
private fun GlassText(
    glyphs: GlassGlyphs,
    haze: HazeState,
    backdrop: LayerBackdrop,
    glass: () -> GlassLook,
    /** How large the glyphs are beside the clock's own figures at 104 sp. */
    scale: Float,
    modifier: Modifier = Modifier,
) {
    val shape = remember(glyphs) { GenericShape { _, _ -> addPath(glyphs.path) } }
    val size = with(LocalDensity.current) { DpSize(glyphs.size.width.toDp(), glyphs.size.height.toDp()) }
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && liquidGlassDraws) {
        val field = remember(glyphs) { GlyphField.of(glyphs.path, glyphs.size) }
        Box(modifier.size(size).liquidGlassGlyphs(backdrop, glass, field, scale))
        return
    }
    Box(modifier.size(size)) {
        val look = glass()
        // The pane: the sleeve behind the glyphs, blurred and frosted.
        Box(
            Modifier
                .matchParentSize()
                .clip(shape)
                .lockGlass(haze, frostStyle(look, 0.38f)),
        )
        // The bright edge, kept to its inner half by the same clip.
        Canvas(Modifier.matchParentSize().clip(shape)) {
            drawPath(glyphs.path, Color.White.copy(alpha = 0.4f * look.rim), style = Stroke(width = 1.6.dp.toPx()))
        }
    }
}

/** The outlines of [text], shaped as the text is (spacing, the case colon), moved to the ink's top-left corner. */
@Composable
private fun rememberGlassGlyphs(text: String, style: TextStyle): GlassGlyphs {
    val density = LocalDensity.current
    val fonts = LocalFontFamilyResolver.current
    val typeface = remember(style.fontFamily, style.fontWeight, fonts) {
        fonts.resolve(style.fontFamily, style.fontWeight ?: FontWeight.Normal).value as? Typeface
    }
    return remember(text, style, typeface, density) {
        val fontSizePx = with(density) { style.fontSize.toPx() }
        val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            this.typeface = typeface
            textSize = fontSizePx
            if (style.letterSpacing.isSp && style.fontSize.isSp) letterSpacing = style.letterSpacing.value / style.fontSize.value
            fontFeatureSettings = style.fontFeatureSettings
        }
        val outline = android.graphics.Path()
        paint.getTextPath(text, 0, text.length, 0f, 0f, outline)
        val ink = RectF()
        outline.computeBounds(ink, true)
        outline.offset(-ink.left, -ink.top)
        GlassGlyphs(
            outline.asComposePath(),
            IntSize(ceil(ink.width()).toInt().coerceAtLeast(1), ceil(ink.height()).toInt().coerceAtLeast(1)),
            Offset(ink.left, ink.top),
        )
    }
}

/** [text] in glass where a [Text] of the same [style] would put it: laid out as the line, drawn as the ink. */
@Composable
private fun GlassLine(
    text: String,
    style: TextStyle,
    haze: HazeState,
    backdrop: LayerBackdrop,
    glass: () -> GlassLook,
    modifier: Modifier = Modifier,
) {
    val measurer = rememberTextMeasurer()
    val line = remember(text, style, measurer) { measurer.measure(text, style, maxLines = 1) }
    val glyphs = rememberGlassGlyphs(text, style)
    val size = with(LocalDensity.current) { DpSize(line.size.width.toDp(), line.size.height.toDp()) }
    Box(modifier.size(size).semantics { contentDescription = text }) {
        GlassText(
            glyphs,
            haze,
            backdrop,
            glass,
            style.fontSize.value / 104f,
            Modifier.offset { IntOffset(glyphs.ink.x.roundToInt(), (line.firstBaseline + glyphs.ink.y).roundToInt()) },
        )
    }
}

/**
 * The clock's glass for the small letters of the date: milkier and straighter,
 * because strokes this thin are lost in a strong bend.
 */
private fun dateGlass(glass: GlassLook) = glass.copy(
    tint = glass.tint.coerceAtLeast(0.5f),
    refraction = glass.refraction * 0.4f,
    fringe = glass.fringe * 0.4f,
)

/** A line of glyphs as an outline, moved up to its ink's top, and the box round it. */
private class GlassGlyphs(
    val path: Path,
    val size: IntSize,
    /** Where the ink starts, from the left end of its baseline. */
    val ink: Offset,
)

/** [glass] on a phone that can't draw it: its blur under a white frost of [white]. */
internal fun frostStyle(glass: GlassLook, white: Float) = HazeStyle(
    backgroundColor = Color.Transparent,
    tints = listOf(
        HazeTint(
            Color(0xFF000000.toInt() or glass.tintColour)
                .copy(alpha = ((white + glass.tint + glass.frost * 0.28f) * (1f - glass.transparency)).coerceIn(0f, 1f)),
        ),
    ),
    blurRadius = (glass.blur * 1.5f + 8f).dp,
    noiseFactor = 0f,
    fallbackTint = HazeTint(Color(0xFF8A8A8E).copy(alpha = 0.72f)),
)

/** The glass card, holding the main player's own credits, scrubber and transport. */
@Composable
private fun MediaCard(
    song: Song,
    controller: MediaController?,
    isPlaying: Boolean,
    isLoading: Boolean,
    positionMs: () -> Long,
    durationMs: Long,
    hasNext: Boolean,
    lyricsOpen: Boolean,
    onToggleLyrics: () -> Unit,
    swipe: LockScreenTrackSwipe,
    haze: HazeState,
    backdrop: LayerBackdrop,
    glass: GlassLook,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val signedIn by remember(context) { SignedIn.state(context) }.collectAsStateWithLifecycle()
    val likeOverrides by LikeState.overrides.collectAsStateWithLifecycle()
    val offlineLiked by OfflinePlaylists.liked.collectAsStateWithLifecycle()
    // The main player's own rule: a file, or any song while signed out, is
    // liked on this phone; the rest go to the account.
    val deviceLikes = song.localUri != null || !signedIn
    val liked = if (deviceLikes) OfflinePlaylists.isLiked(song, offlineLiked)
        else likeOverrides[song.videoId] == LikeStatus.LIKE

    LockScreenNowPlaying(
        song = song,
        isPlaying = isPlaying,
        isLoading = isLoading,
        positionMs = positionMs,
        durationMs = durationMs,
        liked = liked,
        canLike = true,
        hasNext = hasNext,
        onToggleLike = {
            if (deviceLikes) {
                OfflinePlaylists.toggleLike(song)
            } else {
                controller?.sendCustomCommand(SessionCommand(ACTION_TOGGLE_FAVORITE, Bundle.EMPTY), Bundle.EMPTY)
            }
        },
        // At the head of the queue it still restarts the track.
        onPrevious = { controller?.seekToPrevious() },
        onPlayPause = {
            controller?.let {
                if (it.isPlaying) {
                    it.pause()
                } else {
                    if (it.playbackState == Player.STATE_ENDED) it.seekTo(0L)
                    if (it.playbackState == Player.STATE_IDLE) it.prepare()
                    it.play()
                }
            }
        },
        onNext = { controller?.seekToNextMediaItem() },
        onSeek = { controller?.seekTo(it) },
        lyricsOpen = lyricsOpen,
        onToggleLyrics = onToggleLyrics,
        swipe = swipe,
        transportScale = CARD_TRANSPORT_SCALE,
        modifier = modifier
            .then(
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && liquidGlassDraws) {
                    Modifier.liquidGlassSlab(backdrop, { glass }, CARD_CORNER).clip(CardShape)
                } else {
                    Modifier
                        .clip(CardShape)
                        .lockGlass(haze, frostStyle(glass, 0.06f))
                        .border(0.8.dp, Color.White.copy(alpha = 0.26f * glass.rim), CardShape)
                },
            )
            .padding(start = 18.dp, end = 18.dp, top = 16.dp, bottom = 6.dp),
    )
}

private val QUICK_ACTION_SIZE = 52.dp * QUICK_ACTION_SCALE

/** How long a corner button is held before it acts. */
private const val HOLD_MS = 380L

/** How much bigger it is by then, and how far past that it jumps. */
private const val HOLD_SWELL = 0.24f
private const val HOLD_JUMP = 1.7f

/**
 * A round glass button in the bottom corners — the flashlight and the way into
 * the app. Held rather than tapped, as on an iPhone, so that a pocket or a stray
 * thumb sets nothing off: it swells under the finger, and on a tap only sinks
 * back. At the end of the hold it jumps, the phone taps the finger, and
 * [onHold] runs.
 */
@Composable
private fun QuickAction(
    icon: Painter,
    iconSize: DpSize,
    contentDescription: String,
    active: Boolean,
    haze: HazeState,
    backdrop: LayerBackdrop,
    /** Null for the button's own dark glass. */
    glass: GlassLook?,
    onHold: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val held by rememberUpdatedState(onHold)
    /** 0 at rest, 1 when the hold is complete, more for the jump after it. */
    val swell = remember { Animatable(0f) }
    Box(
        Modifier
            .size(QUICK_ACTION_SIZE)
            .graphicsLayer {
                val scale = 1f + HOLD_SWELL * swell.value
                scaleX = scale
                scaleY = scale
            }
            .semantics {
                role = Role.Button
                // A screen reader's double tap is deliberate enough.
                onClick { held(); true }
            }
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    scope.launch { swell.animateTo(1f, tween(HOLD_MS.toInt(), easing = LinearOutSlowInEasing)) }
                    // Nothing is consumed yet: a finger that moves off is swiping the
                    // lock screen up, and this is the strip that swipe starts in.
                    val ended = withTimeoutOrNull(HOLD_MS) {
                        while (true) {
                            val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed || change.isConsumed) break
                            if ((change.position - down.position).getDistance() > viewConfiguration.touchSlop) break
                        }
                        true
                    }
                    if (ended == null) {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        held()
                        scope.launch { swell.animateTo(HOLD_JUMP, spring(dampingRatio = 0.55f, stiffness = 900f)) }
                        // The rest of this touch is the button's, until it is lifted.
                        while (true) {
                            val changes = awaitPointerEvent().changes
                            changes.forEach { it.consume() }
                            if (changes.none { it.pressed }) break
                        }
                    }
                    scope.launch { swell.animateTo(0f, spring(dampingRatio = 0.6f, stiffness = 320f)) }
                }
            }
            .then(
                when {
                    active -> Modifier.clip(CircleShape).background(Color.White)
                    glass == null -> Modifier.clip(CircleShape).lockGlass(haze, buttonGlassStyle)
                        .border(0.8.dp, Color.White.copy(alpha = 0.18f), CircleShape)
                    Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && liquidGlassDraws ->
                        Modifier.liquidGlassSlab(backdrop, { glass }, QUICK_ACTION_SIZE / 2).clip(CircleShape)
                    else -> Modifier.clip(CircleShape).lockGlass(haze, frostStyle(glass, 0.06f))
                        .border(0.8.dp, Color.White.copy(alpha = 0.26f * glass.rim), CircleShape)
                },
            )
            .drawWithContent {
                drawContent()
                // The glass brightens as it is pressed.
                drawRect(Color.White, alpha = (0.16f * swell.value).coerceIn(0f, 0.2f))
            },
        contentAlignment = Alignment.Center,
    ) {
        // Dodged into the glass as the card's glyphs are, so the cover's
        // colour comes through. Lit, the torch is solid black on white.
        Icon(
            painter = icon,
            contentDescription = contentDescription,
            tint = if (active) Color.Black else VibrantChromeInk,
            modifier = Modifier.size(iconSize).vibrantChrome(!active),
        )
    }
}

/** The bar at the foot of the screen that says "swipe up from here". */
@Composable
private fun HomeIndicator(modifier: Modifier = Modifier) {
    Box(
        modifier
            .width(140.dp)
            .height(5.dp)
            .clip(CircleShape)
            .background(Color.White),
    )
}


/** The lyrics for [song], and whether the lookup for it has finished. */
private class LockLyrics(val lines: List<LyricLine>?, val checked: Boolean)

/** The last track's lyrics found here, by video id. */
private var heldLyrics: Pair<String, LockLyrics>? = null

/**
 * The playing track's lyrics, found the way the player finds them: the file's
 * own when it is on the device and they are synced, otherwise a lookup over
 * the listener's sources. Kept until the track changes, so closing and
 * reopening the lyrics doesn't ask again.
 */
@Composable
private fun rememberLockScreenLyrics(song: Song, durationMs: Long): LockLyrics {
    val context = LocalContext.current
    var result by remember(song.videoId) { mutableStateOf(heldLyrics?.takeIf { it.first == song.videoId }?.second ?: LockLyrics(null, false)) }
    LaunchedEffect(song.videoId, durationMs > 0L) {
        if (result.checked) return@LaunchedEffect
        if (!AppSettings.syncedLyrics.value || AppSettings.lyricsSources.value.isEmpty()) {
            result = LockLyrics(null, true)
            return@LaunchedEffect
        }
        val embedded = withContext(Dispatchers.IO) {
            song.localUri?.let { EmbeddedLyrics.forUri(context, it) }
        }
        if (embedded != null && EmbeddedLyrics.isSynced(embedded)) {
            result = LockLyrics(embedded, true)
            return@LaunchedEffect
        }
        if (embedded != null) result = LockLyrics(embedded, false)
        // The length is what a database match is made on; it lands a beat
        // after the track, and this runs again when it does.
        if (durationMs <= 0L) return@LaunchedEffect
        val found = withContext(Dispatchers.IO) {
            runCatching {
                LyricsRepository.lyrics(
                    videoId = song.videoId,
                    title = song.title,
                    artist = song.artist,
                    durationMs = durationMs,
                    album = song.albumName,
                    sources = AppSettings.lyricsSources.value,
                    order = AppSettings.lyricsSourceOrder.value,
                    prioritizeSyllableSync = AppSettings.prioritizeSyllableSync.value,
                )
            }.getOrNull()
        }
        val lines = found?.lines?.takeIf { embedded == null || EmbeddedLyrics.isSynced(it) } ?: embedded ?: found?.lines
        result = LockLyrics(lines, true)
        // Only an answer worth keeping: a failed lookup is tried again next time.
        if (!lines.isNullOrEmpty()) heldLyrics = song.videoId to result
    }
    return result
}
