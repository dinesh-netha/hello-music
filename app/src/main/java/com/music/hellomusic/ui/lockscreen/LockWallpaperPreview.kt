package com.music.hellomusic.ui.lockscreen

import android.os.Build
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.music.hellomusic.R
import com.music.hellomusic.data.model.Song
import com.music.hellomusic.data.settings.AppSettings
import com.music.hellomusic.data.wallpaper.LockWallpaper
import com.music.hellomusic.data.wallpaper.LockWallpaperConfig
import com.music.hellomusic.data.wallpaper.WallpaperGeometry
import com.music.hellomusic.data.wallpaper.WallpaperPhoto
import com.music.hellomusic.data.wallpaper.WallpaperPixels
import com.music.hellomusic.playback.rememberMediaController
import com.music.hellomusic.playback.rememberPlayerState
import com.music.hellomusic.ui.components.backdrop.backdrops.LayerBackdrop
import com.music.hellomusic.ui.player.rememberLockScreenTrackSwipe
import dev.chrisbanes.haze.HazeState
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.withContext

/** The most pixels of the photo held for the preview: 48 MB, and sharp well into a zoom. */
private const val PREVIEW_PIXELS = 12_000_000L

/** How far a photo can be zoomed in the preview before its own pixels would be missed. */
private const val PREVIEW_ZOOM = 2.5f

/** From here the preview blurs on the graphics chip. Before it, a small copy is blurred for every change. */
private val blursLive = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

/** [name]'s photo decoded for a preview, or null until it is, or where there is none. */
@Composable
internal fun rememberPreviewPhoto(name: String?, width: Int, height: Int): WallpaperPhoto? {
    val photo by produceState<WallpaperPhoto?>(null, name, width, height) {
        value = if (name == null) null else withContext(Dispatchers.IO) {
            val file = LockWallpaper.photoFile(name)
            WallpaperPixels.size(file)?.let { (w, h) ->
                WallpaperPixels.decode(file, WallpaperGeometry.scale(w, h, width, height, PREVIEW_ZOOM), PREVIEW_PIXELS)
            }
        }
    }
    return photo
}

/**
 * The lock screen as [draft] would have it, drawn by the lock screen's own
 * code: the same clock, glass, card and movement, over the photo with its
 * adjustments made as they are changed. It answers to no touch.
 */
@Composable
internal fun LockWallpaperScene(
    draft: LockWallpaperDraft,
    photo: WallpaperPhoto?,
    /** Shows the player rather than the photo. Changing it plays the change. */
    music: Boolean,
    modifier: Modifier = Modifier,
    /** Drawn over it all, with what the scene is made of for glass of its own. */
    over: @Composable (haze: HazeState, backdrop: LayerBackdrop) -> Unit = { _, _ -> },
) {
    val reduced by AppSettings.reduceAnimation.collectAsStateWithLifecycle()
    val softens by AppSettings.progressiveBlur.collectAsStateWithLifecycle()
    val quickActions by AppSettings.lockScreenQuickActions.collectAsStateWithLifecycle()
    val serviceThere by LockScreenController.modes.attached.collectAsStateWithLifecycle()
    // The song that is loaded, if one is. Opening a preview is no reason to start the player.
    val player = rememberPlayerState(if (serviceThere) rememberMediaController() else null)
    val sampleTitle = stringResource(R.string.wallpaper_sample_song)
    val sampleArtist = stringResource(R.string.app_name)
    val sample = remember(sampleTitle, sampleArtist) {
        Song(videoId = "wallpaper-preview", title = sampleTitle, artist = sampleArtist, thumbnailUrl = null)
    }
    val song = player.song ?: sample
    var ready by remember { mutableStateOf(false) }
    val blend = rememberLockScreenBlend(
        if (music) LockScreenMode.MUSIC_PLAYING else LockScreenMode.WALLPAPER,
        hasPhoto = true,
        reduced = reduced,
    ) { ready }

    BoxWithConstraints(modifier.fillMaxSize()) {
        LockScreenSleeve(
            song = song,
            isPlaying = player.isPlaying && music,
            width = maxWidth,
            height = maxHeight,
            lyricsOpen = false,
            photo = {
                LivePhoto(
                    photo,
                    draft.config,
                    softness = { if (softens) blend.music else 0f },
                    grown = { if (reduced) 0f else blend.music },
                )
            },
            music = { blend.music },
            shrinks = !reduced,
            onArtReady = { ready = true },
            options = LockArtworkOptions(tall = draft.tallArtwork, animated = draft.animatedArtwork && song !== sample, standIn = song === sample),
            artLayer = {},
            chromeLayer = { compositingStrategy = CompositingStrategy.ModulateAlpha },
        ) { haze, backdrop ->
            Box(Modifier.fillMaxSize()) {
                LockScreenChrome(
                    song = song,
                    controller = null,
                    isPlaying = player.isPlaying,
                    isLoading = false,
                    position = player.position,
                    durationMs = player.durationMs,
                    hasNext = true,
                    lyricsOpen = false,
                    onToggleLyrics = {},
                    haze = haze,
                    backdrop = backdrop,
                    glasses = draft.glasses,
                    glassDate = draft.config.glassDate,
                    largeClock = draft.largeClock,
                    quickActions = quickActions,
                    torchAvailable = true,
                    torchOn = false,
                    onToggleTorch = {},
                    onOpenApp = {},
                    swipe = rememberLockScreenTrackSwipe(song),
                    blend = blend,
                    canDismiss = false,
                    onDismiss = { false },
                )
                over(haze, backdrop)
            }
        }
    }
}

/** [photo] framed and adjusted as [config] says, worked out as it is drawn. */
@Composable
private fun LivePhoto(photo: WallpaperPhoto?, config: LockWallpaperConfig, softness: () -> Float, grown: () -> Float) {
    val adjustments = config.adjustments
    val colours = remember(adjustments.brightness, adjustments.saturation) {
        ColorFilter.colorMatrix(ColorMatrix(WallpaperPixels.colours(adjustments)))
    }
    if (photo == null) {
        // Nothing chosen yet: something for the glass to show itself on.
        Canvas(Modifier.fillMaxSize()) {
            drawRect(Brush.linearGradient(listOf(Color(0xFF27356B), Color(0xFF7A4E9C), Color(0xFFE08A7B), Color(0xFF2B2346))))
        }
        return
    }
    val image = remember(photo) { photo.bitmap.asImageBitmap() }
    val density = LocalDensity.current.density
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val small = if (blursLive) null else rememberSmallBlur(photo, config, constraints.maxWidth, constraints.maxHeight, density)
        Canvas(
            Modifier.fillMaxSize().graphicsLayer {
                val scale = 1f + PHOTO_GROWTH * grown()
                scaleX = scale
                scaleY = scale
                clip = true
                val spread = (adjustments.blur + 22f * softness()) * density
                // Android's radius is 1.732 of the spread the finished picture is blurred by.
                if (blursLive && spread > 0.3f) renderEffect = BlurEffect(spread * 1.732f, spread * 1.732f, TileMode.Clamp)
            },
        ) {
            if (small != null && adjustments.blur > 0f) {
                drawCovering(small)
                return@Canvas
            }
            val area = WallpaperGeometry.area(config.framing, photo.width, photo.height, size.width.roundToInt(), size.height.roundToInt())
            val kept = image.width.toFloat() / photo.width
            val scale = size.width / (area.width * kept)
            withTransform({
                scale(scale, scale, pivot = androidx.compose.ui.geometry.Offset.Zero)
                translate(-area.left * kept, -area.top * kept)
            }) {
                drawImage(image, colorFilter = colours, filterQuality = FilterQuality.Medium)
            }
        }
        if (adjustments.dim > 0f) Canvas(Modifier.fillMaxSize()) { drawRect(Color.Black, alpha = adjustments.dim.coerceIn(0f, 1f)) }
    }
}

/** The adjusted photo at a quarter of the size, blurred again whenever something changes, always for the latest change. */
@Composable
private fun rememberSmallBlur(photo: WallpaperPhoto, config: LockWallpaperConfig, width: Int, height: Int, density: Float): ImageBitmap? {
    val latest by rememberUpdatedState(config)
    val picture by produceState<ImageBitmap?>(null, photo, width, height) {
        snapshotFlow { latest.framing to latest.adjustments }.conflate().collect { (framing, adjustments) ->
            if (adjustments.blur <= 0f || width < 4 || height < 4) return@collect
            value = withContext(Dispatchers.Default) {
                // The dimming is laid over it where it is drawn.
                WallpaperPixels.render(photo, framing, adjustments.copy(dim = 0f), width / 4, height / 4, density / 4).asImageBitmap()
            }
        }
    }
    return picture
}
