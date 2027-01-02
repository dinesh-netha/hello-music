package com.music.hellomusic.ui.screens

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.util.LruCache
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.IntSize
import coil3.SingletonImageLoader
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import com.music.hellomusic.data.canvas.ArtistPosters
import com.music.hellomusic.ui.theme.readArtworkColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlin.math.ceil
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sqrt

/*
 * How an artist's photograph sits behind their page and leaves it: Apple
 * Music's own artist page, measured on a phone. Held at twenty points of its
 * scroll, every later frame is the first one's photograph at some blur and
 * opacity, and three artists with nothing alike in their photographs gave the
 * same numbers to the second digit. Those numbers are the constants here.
 *
 * How it melts towards its foot has since been set by hand, on a screen 720
 * pixels wide where the photograph is 738 tall: the constants given as so many
 * of 738.
 */

/** How fast the photograph follows the page scrolling over it. */
internal const val ARTIST_PARALLAX = 0.4f

/**
 * The stretch of the name's way up to the top bar over which the photograph
 * dissolves: untouched until the name is well up the screen, and gone a little
 * after it has passed the bar.
 */
private const val DISSOLVE_START = 0.6f
internal const val DISSOLVE_END = 1.22f

/** The blur the photograph has reached by the time it is gone. */
private const val DISSOLVE_BLUR_DP = 30f

/** How much quicker than evenly it fades: fast at first, and slowly at the end. */
private const val DISSOLVE_FADE = 1.8f

private fun dissolved(progress: Float) =
    ((progress - DISSOLVE_START) / (DISSOLVE_END - DISSOLVE_START)).coerceIn(0f, 1f)

/** The photograph's blur radius in dp at [progress]. */
internal fun dissolveBlurDp(progress: Float): Float = DISSOLVE_BLUR_DP * dissolved(progress)

/** How much of the photograph is left at [progress]. */
internal fun dissolveOpacity(progress: Float): Float = (1f - dissolved(progress)).pow(DISSOLVE_FADE)

/**
 * How far the artist's name has come: 0 at rest, 1 when it is level with the
 * top bar after [travelPx], [DISSOLVE_END] when the photograph is gone.
 *
 * The name is part of the list's first item, [headerPx] tall, and once that has
 * left there is no telling how far. Where it would leave before the end, on a
 * short window, what comes after the bar is hurried along to be done in time.
 */
internal fun dissolveProgress(firstItem: Int, scrollPx: Int, travelPx: Float, headerPx: Float): Float {
    if (firstItem > 0) return DISSOLVE_END
    if (travelPx <= 0f) return 0f
    val way = scrollPx / travelPx
    if (way <= 1f) return way.coerceAtLeast(0f)
    val full = DISSOLVE_END - 1f
    val left = (headerPx / travelPx - 1f).coerceIn(0.01f, full)
    return (1f + (way - 1f) * full / left).coerceAtMost(DISSOLVE_END)
}

/**
 * How far down the photograph goes on, in its own heights. Below its own foot
 * it is its last row running on, ever more out of focus, behind the buttons and
 * the top of what follows.
 */
internal const val ARTIST_FOOT_END = 902f / 738f

/** Where the page's colour starts to come in over the photograph. It is all there is by [ARTIST_FOOT_END]. */
private const val SCRIM_START = 469f / 738f

/** How it comes in: 1 is evenly, more is later. */
private const val SCRIM_CURVE = 4f

/** The same on a light page: sooner, as its dark name has to be read over a dark photograph too. */
private const val LIGHT_SCRIM_START = 439f / 738f
private const val LIGHT_SCRIM_CURVE = 0.92f

/** The same with nothing below the photograph, which leaves the photograph to be gone by its own foot. */
private const val SHORT_SCRIM_START = 0.45f

/**
 * Calibrated opacity curve across the full hero region ending beneath the
 * playback controls (position 0..1 of [ARTIST_FOOT_END]).
 */
private val SCRIM_LUT = floatArrayOf(
    0.00f, 0.00f, 0.00f, 0.00f, 0.00f, // 0%, 5%, 10%, 15%, 20%
    0.00f, 0.00f, 0.00f, 0.00f, 0.02f, // 25%, 30%, 35%, 40%, 45%
    0.05f, 0.10f, 0.17f, 0.26f, 0.38f, // 50%, 55%, 60%, 65%, 70%
    0.52f, 0.67f, 0.81f, 0.92f, 0.98f, // 75%, 80%, 85%, 90%, 95%
    1.00f,                             // 100%
)

/**
 * Piecewise smooth progressive Gaussian blur knots:
 *   first  = vertical position in [0..ARTIST_FOOT_END] (photo heights at 738px)
 *   second = blur sigma in px at 720px reference width
 *
 * Keeps the face crisp through 530px, gently softens shoulders by 580px right
 * before the artist title, and dissolves smoothly to 60px at [ARTIST_FOOT_END].
 */
private val BLUR_KNOTS_Y = floatArrayOf(
    0f,
    530f / 738f,
    580f / 738f,
    ARTIST_FOOT_END * 0.70f,
    ARTIST_FOOT_END * 0.80f,
    ARTIST_FOOT_END * 0.90f,
    ARTIST_FOOT_END,
)
private val BLUR_KNOTS_SIGMA_PX = floatArrayOf(
    0f,
    0f,
    4.5f,
    16f,
    31f,
    48f,
    60f,
)

private fun sampleKnots(xs: FloatArray, ys: FloatArray, x: Float): Float {
    if (x <= xs.first()) return ys.first()
    if (x >= xs.last()) return ys.last()
    var i = 0
    while (i < xs.lastIndex - 1 && xs[i + 1] < x) i++
    val span = (xs[i + 1] - xs[i]).coerceAtLeast(1e-6f)
    val t = ((x - xs[i]) / span).coerceIn(0f, 1f)
    return ys[i] + (ys[i + 1] - ys[i]) * eased(t)
}

private fun sampleLut(lut: FloatArray, t: Float): Float {
    val clamped = t.coerceIn(0f, 1f)
    val scaled = clamped * (lut.size - 1)
    val idx = scaled.toInt().coerceIn(0, lut.lastIndex)
    val next = (idx + 1).coerceAtMost(lut.lastIndex)
    val frac = scaled - idx
    return lut[idx] + (lut[next] - lut[idx]) * eased(frac)
}

/**
 * How much of the page's colour lies over the photograph [y] of its own
 * heights down. [melted] is how much of what runs on below it is
 * there, 0 to 1, and [light] whether the page is a light one.
 */
internal fun artistScrim(
    y: Float,
    melted: Float,
    light: Boolean = false,
    tuning: ArtistBlurTuning = ArtistBlurTuning.DEFAULT,
): Float {
    val short = ((y - SHORT_SCRIM_START) / (1f - SHORT_SCRIM_START)).coerceIn(0f, 1f)
    val long = if (light) {
        ((y - LIGHT_SCRIM_START) / (ARTIST_FOOT_END - LIGHT_SCRIM_START)).coerceIn(0f, 1f).pow(LIGHT_SCRIM_CURVE)
    } else {
        val shift = tuning.verticalShiftPx / 738f
        val frac = ((y - shift) / ARTIST_FOOT_END).coerceIn(0f, 1f)
        val remapped = ((frac - tuning.scrimStartFrac) / (1f - tuning.scrimStartFrac).coerceAtLeast(0.05f)).coerceIn(0f, 1f)
        val curved = remapped.pow(tuning.scrimCurve.coerceIn(0.4f, 2.5f))
        eased(curved)
    }
    return eased(short) * (1f - melted) + long * melted
}

/** From 0 to 1 as [t] does, but easing out of the one and into the other, so that neither end shows. */
private fun eased(t: Float): Float = t * t * (3f - 2f * t)

/** Whether a page of this colour is a light one, with dark words on it. */
internal fun Color.isLightPage(): Boolean = luminance() > 0.3f

/**
 * The flat cinematic colour of an artist's page, which their photograph
 * dissolves into, derived from the palette's bottom-edge [wash] via the same
 * perceptual OKLab grading curve used by [ArtistColorEngine].
 */
internal fun artistPageColor(wash: Color): Color = ArtistColorEngine.gradeSingleColor(wash)

/**
 * How much of the header hangs from the photograph, in the photograph's
 * heights: pulled down, the photograph grows from its top edge so that this
 * much of it keeps up with the page.
 */
private const val STRETCH_SPAN = 1.2185f * 720f / 738f

/** How large a photograph [photoPx] tall is drawn while the page is pulled down by [pullPx]. */
internal fun artistStretch(pullPx: Float, photoPx: Float): Float =
    if (photoPx <= 0f) 1f else 1f + pullPx.coerceAtLeast(0f) / (photoPx * STRETCH_SPAN)

/*
 * The progressive blur: every row of the photograph and what is below it has its
 * own, from none at [FOOT_BLUR_START] to [FOOT_BLUR_FULL] after
 * [FOOT_BLUR_LENGTH], easing into both. All in the photograph's heights.
 */
private const val FOOT_BLUR_START = 627f / 738f
private const val FOOT_BLUR_LENGTH = 330f / 738f

/** The blur at the end of that, as a sigma. */
private const val FOOT_BLUR_FULL = 55f / 738f

/** The progressive blur [y] of the photograph's heights down, as a sigma in those heights. */
internal fun footSigma(
    y: Float,
    tuning: ArtistBlurTuning = ArtistBlurTuning.DEFAULT,
): Float {
    val shiftedY = (y - tuning.verticalShiftPx / 738f).coerceIn(0f, ARTIST_FOOT_END)
    val startY = tuning.blurStartY.coerceIn(0.35f, ARTIST_FOOT_END * 0.85f)
    val shoulderY = (startY + 50f / 738f).coerceAtMost(ARTIST_FOOT_END * 0.68f)
    val midY = max(shoulderY + 0.02f, ARTIST_FOOT_END * 0.70f)
    val knotY = floatArrayOf(
        0f,
        startY,
        shoulderY,
        midY,
        ARTIST_FOOT_END * 0.80f,
        ARTIST_FOOT_END * 0.90f,
        ARTIST_FOOT_END,
    )
    val end = tuning.endSigmaPx.coerceAtLeast(tuning.midSigmaPx)
    val mid = tuning.midSigmaPx.coerceAtLeast(tuning.shoulderSigmaPx)
    val knotS = floatArrayOf(
        0f,
        0f,
        tuning.shoulderSigmaPx.coerceAtLeast(0f),
        mid,
        mid + (end - mid) * 0.34f,
        mid + (end - mid) * 0.73f,
        end,
    )
    return sampleKnots(knotY, knotS, shiftedY) / 738f
}

/**
 * An artist page's photograph, as a function of where the page is scrolled to
 * and nothing else. There is no clock anywhere in it: stop the page and the
 * dissolve stops, run it backwards and it runs backwards.
 *
 * Everything here is read while drawing or placing, never while composing, so
 * scrolling the page recomposes nothing.
 */
@Stable
internal class ArtistArtworkMotion(private val list: LazyListState) {

    /** The middle of the artist's name within the header; 0 until it is laid out. */
    var titleCenterPx by mutableFloatStateOf(0f)

    /** The header's own height. */
    var headerPx by mutableFloatStateOf(0f)

    /** The middle of the top bar's row of buttons. */
    var barCenterPx by mutableFloatStateOf(0f)

    /** The least distance the dissolve is spread over, for a window too short to give it one. */
    var minTravelPx by mutableFloatStateOf(1f)

    private val progress by derivedStateOf {
        val travel = if (titleCenterPx <= 0f) {
            0f
        } else {
            (titleCenterPx - barCenterPx).coerceAtLeast(minTravelPx).coerceAtMost(max(1f, headerPx * 0.95f))
        }
        dissolveProgress(list.firstVisibleItemIndex, list.firstVisibleItemScrollOffset, travel, headerPx)
    }

    val blurDp: Float by derivedStateOf { dissolveBlurDp(progress) }

    val opacity: Float by derivedStateOf { dissolveOpacity(progress) }

    /** Nothing of the photograph is left to draw. */
    val gone: Boolean by derivedStateOf { progress >= DISSOLVE_END }

    /** The photograph's own place: behind the page, and slower than it. */
    val offsetPx: Float
        get() = if (list.firstVisibleItemIndex > 0) 0f else -list.firstVisibleItemScrollOffset * ARTIST_PARALLAX
}

@Composable
internal fun rememberArtistArtworkMotion(list: LazyListState): ArtistArtworkMotion =
    remember(list) { ArtistArtworkMotion(list) }

/** The radii, in dp, the photograph and its foot are blurred to ahead of time. */
private val LEVEL_RADII_DP = floatArrayOf(2f, 4.5f, 8f, 13f, 20f, DISSOLVE_BLUR_DP)

/**
 * The first level laid over a moving clip. The levels are of the still, so the
 * nearly sharp ones would show a second, frozen face over the moving one.
 */
internal const val CLIP_FIRST_LEVEL = 2

/** How many of a level's own pixels its blur spans: enough that none show when it is drawn large. */
private const val LEVEL_SIGMA_CELLS = 2.5f

/** The widest a level is kept, whatever the screen. */
private const val LEVEL_MAX_WIDTH = 540

/** The width the photograph's foot is blurred at, and the blur by which it has taken over from the sharp one. */
private const val FOOT_WIDTH = 180
private const val FOOT_WHOLE_SIGMA = 4f / 738f

/** The sigma both Compose and the platform use for a blur of radius [px]. */
internal fun blurSigma(px: Float): Float = if (px > 0f) 0.57735f * px + 0.5f else 0f

/**
 * One photograph and its foot, blurred at rising strengths, made once.
 *
 * Blurring a full-width picture afresh at every step of a scroll is the most
 * expensive thing a page can ask of a small GPU. These are made off the main
 * thread as soon as the page has opened, and the scroll only crossfades between two of
 * them. A blurred picture has no fine detail to keep, so each is stored just
 * large enough for its own blur: under 4 MB for all of them.
 */
internal class DissolveLevels(
    private val radiiDp: FloatArray,
    /** The photograph's lower part, going out of focus: what lies over the sharp one at rest. */
    val foot: ImageBitmap,
    /** Where on the way down the whole area [foot] starts. */
    val footTop: Float,
) {
    /**
     * The whole photograph at each strength, for the scroll. They are made
     * after the page has opened, which only needs [foot]: empty until then.
     */
    var images: List<ImageBitmap> by mutableStateOf(emptyList())

    /**
     * Whether a photograph blurred to [blurDp] is covered whole by the levels,
     * leaving nothing of the sharp one under them to draw.
     */
    fun covers(blurDp: Float, first: Int = 0): Boolean = images.isNotEmpty() && blurDp >= radiiDp[first]

    /** Draws the foot where it belongs on an area [ARTIST_FOOT_END] photographs tall. */
    fun drawFoot(scope: DrawScope, alpha: Float) = with(scope) {
        val top = size.height * footTop
        drawOver(foot, top, size.height - top, alpha)
    }

    /** Draws the photograph at [blurDp] over the whole area, between the two strengths either side of it. */
    fun draw(scope: DrawScope, blurDp: Float, first: Int = 0) = with(scope) {
        val images = images
        if (blurDp <= 0f || images.isEmpty()) return@with
        var upper = first
        while (upper < radiiDp.lastIndex && radiiDp[upper] < blurDp) upper++
        val from = if (upper == first) 0f else radiiDp[upper - 1]
        val mix = ((blurDp - from) / (radiiDp[upper] - from)).coerceIn(0f, 1f)
        if (upper > first && mix < 1f) drawOver(images[upper - 1], 0f, size.height, 1f)
        drawOver(images[upper], 0f, size.height, mix)
    }

    private fun DrawScope.drawOver(image: ImageBitmap, top: Float, height: Float, alpha: Float) {
        if (alpha <= 0f) return
        withTransform({
            translate(top = top)
            scale(size.width / image.width, height / image.height, pivot = Offset.Zero)
        }) {
            drawImage(image, alpha = alpha)
        }
    }
}

/**
 * All of an artist's picture that a page opens with, ready to be shown in one
 * go: the photograph and its melted foot, and, read by then, the colours the
 * page takes from it. None of them is put up before the others.
 */
@Stable
internal class ArtistOpening(
    val url: String,
    val size: IntSize,
    /** Null when it couldn't be fetched: the page then opens without one. */
    val photo: ImageBitmap?,
    /** Null where blur is turned off. */
    val levels: DissolveLevels?,
    /** Perceptually clustered OKLab atmosphere for this exact artist crop. */
    val atmosphere: ArtistColorEngine.ArtistAtmosphere? = null,
)

/** Which artist pages have their picture up, and which one: what the bars over a page take their colours by. */
internal object ArtistOpenings {
    private val shown = mutableStateMapOf<String, String>()
    private val atmospheres = mutableStateMapOf<String, ArtistColorEngine.ArtistAtmosphere>()

    /** The address of the picture on [browseId]'s page, or null while it isn't up. */
    fun shownOn(browseId: String): String? = shown[browseId]

    /** The resolved OKLab atmosphere for [browseId]'s page, or null while it isn't up. */
    fun atmosphereOn(browseId: String): ArtistColorEngine.ArtistAtmosphere? = atmospheres[browseId]

    fun show(browseId: String, url: String, atmosphere: ArtistColorEngine.ArtistAtmosphere? = null) {
        shown[browseId] = url
        if (atmosphere != null) {
            atmospheres[browseId] = atmosphere
        }
    }

    fun close(browseId: String) {
        shown.remove(browseId)
        atmospheres.remove(browseId)
    }
}

/** Loads one artist page's [ArtistOpening]. */
@Stable
internal class ArtistOpener(private val browseId: String, url: String?) {

    /** What is on the page. A new picture replaces it only once that is ready as a whole too. */
    var opening by mutableStateOf(url?.let(openingCache::get))
        private set

    suspend fun open(
        context: Context,
        url: String,
        size: IntSize,
        density: Float,
        backdrop: Int,
        blur: Boolean,
        /** The bottom of the status bar and the front camera, which a face is kept clear of. */
        safeTop: Int,
    ) {
        if (size.width <= 0 || size.height <= 0) return
        val now = openingCache.get(url) ?: opening
        if (now?.url == url && now.size == size && now.photo != null && (now.levels != null || !blur)) {
            show(now)
            now.levels?.let { fillLevels(it, now.photo, size, density, backdrop) }
            return
        }
        val request = ImageRequest.Builder(context)
            .data(url)
            // All of it: a small face is enlarged, and wants the detail.
            .size(coil3.size.Size.ORIGINAL)
            .allowHardware(false) // the blur and the colours read its pixels
            .memoryCachePolicy(CachePolicy.READ_ONLY)
            .build()
        ArtistPosters.awaitFetch(url)
        val picture = (SingletonImageLoader.get(context).execute(request) as? SuccessResult)?.image?.toBitmap()
        if (picture == null) {
            // Offline, say. One that is up stays up.
            if (opening?.photo == null) show(ArtistOpening(url, size, null, null, null))
            return
        }
        val source = withContext(Dispatchers.IO) { picture.framedOnFace(context, url, size, safeTop) }
        val photo = source.asImageBitmap()
        val (levels, atmosphere) = coroutineScope {
            val foot = async(Dispatchers.Default) { if (blur) openingFoot(source, size, backdrop) else null }
            val small = withContext(Dispatchers.Default) {
                source.prepareToDraw()
                val height = max(1, COLOUR_WIDTH * source.height / source.width)
                Bitmap.createScaledBitmap(source, COLOUR_WIDTH, height, true)
            }
            val atmos = async(Dispatchers.Default) { ArtistColorEngine.analyze(url, small) }
            readArtworkColors(url, small.asImageBitmap())
            foot.await() to atmos.await()
        }
        val ready = ArtistOpening(url, size, photo, levels, atmosphere)
        openingCache.put(url, ready)
        show(ready)
        levels?.let { fillLevels(it, photo, size, density, backdrop) }
    }

    /** The page and the bars over it both follow from this, in the same frame. */
    private fun show(ready: ArtistOpening) {
        opening = ready
        ArtistOpenings.show(browseId, ready.url, ready.atmosphere)
    }
}

/**
 * The [ArtistOpener] of [browseId]'s page. [url] is its picture's address as
 * far as is known when the page opens; one seen lately is there at once.
 */
@Composable
internal fun rememberArtistOpener(browseId: String, url: String?): ArtistOpener {
    val opener = remember(browseId) { ArtistOpener(browseId, url) }
    DisposableEffect(browseId) {
        opener.opening?.let { ArtistOpenings.show(browseId, it.url, it.atmosphere) }
        onDispose { ArtistOpenings.close(browseId) }
    }
    return opener
}

/** The last few artists', so that coming back to a page finds it as it was left. */
private val openingCache = LruCache<String, ArtistOpening>(3)

/** The width a photograph's colours are read at. */
private const val COLOUR_WIDTH = 128

/** The photograph and its foot at the size they are blurred at. */
private fun Bitmap.wholeFor(size: IntSize, backdrop: Int): Bitmap =
    withFoot(minOf(size.width, LEVEL_MAX_WIDTH), size, backdrop)

private fun openingFoot(source: Bitmap, size: IntSize, backdrop: Int): DissolveLevels {
    val whole = source.wholeFor(size, backdrop)
    val foot = blurredFoot(whole, whole.width * size.height / size.width.toFloat())
    foot.prepareToDraw()
    return DissolveLevels(LEVEL_RADII_DP, foot.asImageBitmap(), 1f - foot.height / footRows(whole).toFloat())
}

/** Makes the rest of [levels], unless they are there. */
private suspend fun fillLevels(levels: DissolveLevels, photo: ImageBitmap, size: IntSize, density: Float, backdrop: Int) {
    if (levels.images.isNotEmpty()) return
    levels.images = withContext(Dispatchers.Default) {
        val whole = photo.asAndroidBitmap().wholeFor(size, backdrop)
        val foot = levels.foot.asAndroidBitmap()
        // The dissolve blurs what is on screen: the photograph with its foot already out of focus.
        Canvas(whole).drawBitmap(
            foot,
            Matrix().apply {
                val top = whole.height * levels.footTop
                setScale(whole.width / foot.width.toFloat(), (whole.height - top) / foot.height)
                postTranslate(0f, top)
            },
            Paint(Paint.FILTER_BITMAP_FLAG),
        )
        val tall = size.height * ARTIST_FOOT_END
        var previous = whole
        var blurred = 0f
        LEVEL_RADII_DP.map { radius ->
            coroutineContext.ensureActive()
            val sigma = blurSigma(radius * density)
            val cell = max(sigma / LEVEL_SIGMA_CELLS, size.width / LEVEL_MAX_WIDTH.toFloat())
            val w = ceil(size.width / cell).toInt().coerceAtLeast(2)
            val h = ceil(tall / cell).toInt().coerceAtLeast(2)
            val pixels = previous.pixelsAt(w, h)
            // Each strength starts from the one before it, which has already
            // had some of the blur.
            gaussianBlur(pixels, w, h, sqrt(sigma * sigma - blurred * blurred) / cell)
            blurred = sigma
            Bitmap.createBitmap(pixels, w, h, Bitmap.Config.ARGB_8888).also {
                it.prepareToDraw() // on the GPU before the first scroll wants it
                previous = it
            }.asImageBitmap()
        }
    }
}

/**
 * This picture [w] wide, filling a box of [box]'s shape from its middle as
 * [androidx.compose.ui.layout.ContentScale.Crop] has it, with its last row
 * running on below as far as [ARTIST_FOOT_END].
 */
private fun Bitmap.withFoot(w: Int, box: IntSize, backdrop: Int): Bitmap {
    val h = w * box.height / box.width.toFloat()
    val fill = max(w / width.toFloat(), h / height)
    val left = (w - width * fill) / 2f
    val top = (h - height * fill) / 2f
    val last = ((h - top) / fill).toInt().coerceIn(1, height) - 1
    val lastRow = Rect(0, last, width, last + 1)
    val paint = Paint(Paint.FILTER_BITMAP_FLAG)
    val out = Bitmap.createBitmap(w, ceil(h * ARTIST_FOOT_END).toInt().coerceAtLeast(2), Bitmap.Config.ARGB_8888)
    Canvas(out).apply {
        drawColor(backdrop or (0xFF shl 24))
        drawBitmap(this@withFoot, lastRow, RectF(left, h, w - left, out.height.toFloat()), paint)
        clipRect(0f, 0f, w.toFloat(), h)
        drawBitmap(this@withFoot, Matrix().apply { setScale(fill, fill); postTranslate(left, top) }, paint)
    }
    return out
}

/**
 * Builds the transparent-entry progressive blur overlay for the lower region
 * starting at shoulder height (~520/902 of the full hero region).
 *
 * Uses double-precision normalized Gaussian weights so flat colors remain
 * bit-identical across every non-transparent pixel.
 */
internal fun progressiveFoot(
    pixels: IntArray,
    width: Int,
    height: Int,
    tuning: ArtistBlurTuning = ArtistBlurTuning.DEFAULT,
): IntArray {
    val startFrac = ((tuning.blurStartY + tuning.verticalShiftPx / 738f - 10f / 738f) / ARTIST_FOOT_END).coerceIn(0.15f, 0.90f)
    val from = (height * startFrac).toInt().coerceIn(0, (height - 2).coerceAtLeast(0))
    val rows = (height - from).coerceAtLeast(1)
    val unit = height / ARTIST_FOOT_END
    val out = IntArray(width * rows)
    val upright = DoubleArray(width * 3)
    for (row in 0 until rows) {
        val at = if (row == 0) {
            0f
        } else {
            ((from + row + 0.5f) / unit).coerceAtMost(ARTIST_FOOT_END)
        }
        val sigmaHeights = footSigma(at, tuning)
        val shown = if (row == 0 || sigmaHeights <= 0f) {
            0
        } else {
            (min(1f, sigmaHeights / FOOT_WHOLE_SIGMA) * 255f).roundToInt().coerceIn(0, 255)
        }
        if (shown == 0) continue

        val weights = gaussianWeightsDouble(sigmaHeights * unit)
        val reach = weights.size / 2
        upright.fill(0.0)
        for (k in weights.indices) {
            val line = (from + row + k - reach).coerceIn(0, height - 1) * width
            val wk = weights[k]
            for (x in 0 until width) {
                val p = pixels[line + x]
                upright[x * 3] += ((p shr 16) and 0xFF) * wk
                upright[x * 3 + 1] += ((p shr 8) and 0xFF) * wk
                upright[x * 3 + 2] += (p and 0xFF) * wk
            }
        }
        for (x in 0 until width) {
            var r = 0.0
            var g = 0.0
            var b = 0.0
            for (k in weights.indices) {
                val i = (x + k - reach).coerceIn(0, width - 1) * 3
                val wk = weights[k]
                r += upright[i] * wk
                g += upright[i + 1] * wk
                b += upright[i + 2] * wk
            }
            out[row * width + x] = (shown shl 24) or
                (r.roundToInt().coerceIn(0, 255) shl 16) or
                (g.roundToInt().coerceIn(0, 255) shl 8) or
                b.roundToInt().coerceIn(0, 255)
        }
    }
    return out
}

/**
 * The part of [whole] starting at shoulder height (~520/902), progressively
 * blurred by [progressiveFoot] so the face stays sharp while the shoulders
 * dissolve seamlessly before the artist title.
 */
internal suspend fun rebuildFootOverlay(
    photo: ImageBitmap,
    size: IntSize,
    backdrop: Int,
    tuning: ArtistBlurTuning,
): DissolveLevels = withContext(Dispatchers.Default) {
    val whole = photo.asAndroidBitmap().wholeFor(size, backdrop)
    val foot = blurredFoot(whole, whole.width * size.height / size.width.toFloat(), tuning)
    foot.prepareToDraw()
    DissolveLevels(LEVEL_RADII_DP, foot.asImageBitmap(), 1f - foot.height / footRows(whole).toFloat())
}

/**
 * Optional top-edge progressive blur overlay descending from row 0 down to
 * [ArtistBlurTuning.topBlurEndFrac] of the full hero region.
 */
internal suspend fun rebuildTopBlurOverlay(
    photo: ImageBitmap,
    size: IntSize,
    backdrop: Int,
    tuning: ArtistBlurTuning,
): ImageBitmap? = withContext(Dispatchers.Default) {
    if (tuning.topBlurSigmaPx <= 0.1f) return@withContext null
    val whole = photo.asAndroidBitmap().wholeFor(size, backdrop)
    val w = minOf(FOOT_WIDTH, whole.width)
    val h = footRows(whole)
    val rows = (h * tuning.topBlurEndFrac.coerceIn(0.06f, 0.45f)).toInt().coerceIn(2, h)
    val pixels = whole.pixelsAt(w, h)
    val unit = h / ARTIST_FOOT_END
    val out = IntArray(w * rows)
    val upright = DoubleArray(w * 3)
    for (row in 0 until rows) {
        val t = 1f - row / (rows - 1f).coerceAtLeast(1f)
        val sigmaPx = tuning.topBlurSigmaPx * eased(t)
        val sigmaHeights = sigmaPx / 738f
        val shown = if (row == rows - 1 || sigmaPx <= 0.05f) {
            0
        } else {
            (min(1f, sigmaHeights / FOOT_WHOLE_SIGMA) * 255f).roundToInt().coerceIn(0, 255)
        }
        if (shown == 0) continue
        val weights = gaussianWeightsDouble(sigmaHeights * unit)
        val reach = weights.size / 2
        upright.fill(0.0)
        for (k in weights.indices) {
            val line = (row + k - reach).coerceIn(0, h - 1) * w
            val wk = weights[k]
            for (x in 0 until w) {
                val p = pixels[line + x]
                upright[x * 3] += ((p shr 16) and 0xFF) * wk
                upright[x * 3 + 1] += ((p shr 8) and 0xFF) * wk
                upright[x * 3 + 2] += (p and 0xFF) * wk
            }
        }
        for (x in 0 until w) {
            var r = 0.0; var g = 0.0; var b = 0.0
            for (k in weights.indices) {
                val i = (x + k - reach).coerceIn(0, w - 1) * 3
                val wk = weights[k]
                r += upright[i] * wk; g += upright[i + 1] * wk; b += upright[i + 2] * wk
            }
            out[row * w + x] = (shown shl 24) or
                (r.roundToInt().coerceIn(0, 255) shl 16) or
                (g.roundToInt().coerceIn(0, 255) shl 8) or
                b.roundToInt().coerceIn(0, 255)
        }
    }
    Bitmap.createBitmap(out, w, rows, Bitmap.Config.ARGB_8888).also { it.prepareToDraw() }.asImageBitmap()
}

private fun blurredFoot(
    whole: Bitmap,
    photo: Float,
    tuning: ArtistBlurTuning = ArtistBlurTuning.DEFAULT,
): Bitmap {
    val w = minOf(FOOT_WIDTH, whole.width)
    val h = footRows(whole)
    val pixels = whole.pixelsAt(w, h)
    val out = progressiveFoot(pixels, w, h, tuning)
    val rows = out.size / w
    return Bitmap.createBitmap(out, w, rows, Bitmap.Config.ARGB_8888)
}

private fun gaussianWeightsDouble(sigma: Float): DoubleArray {
    if (sigma < 0.1f) return doubleArrayOf(1.0)
    val reach = ceil(sigma * 3f).toInt()
    val weights = DoubleArray(reach * 2 + 1) {
        val d = (it - reach).toDouble() / sigma.toDouble()
        exp(-0.5 * d * d)
    }
    val total = weights.sum()
    for (i in weights.indices) weights[i] /= total
    return weights
}

/** How many rows [whole] has at the size its foot is blurred at. */
private fun footRows(whole: Bitmap): Int =
    ceil(whole.height * minOf(FOOT_WIDTH, whole.width) / whole.width.toFloat()).toInt().coerceAtLeast(2)

/** This picture's pixels at another size. */
private fun Bitmap.pixelsAt(w: Int, h: Int): IntArray {
    val scaled = if (w == width && h == height) this else Bitmap.createScaledBitmap(this, w, h, true)
    return IntArray(w * h).also { scaled.getPixels(it, 0, w, 0, 0, w, h) }
}

private fun argb(alpha: Int, r: Float, g: Float, b: Float): Int =
    (alpha shl 24) or (r.roundToInt().coerceIn(0, 255) shl 16) or
        (g.roundToInt().coerceIn(0, 255) shl 8) or b.roundToInt().coerceIn(0, 255)

/** A Gaussian of [sigma] pixels, adding up to 1. A single 1 where there is no blur to speak of. */
private fun gaussianWeights(sigma: Float): FloatArray {
    if (sigma < 0.1f) return floatArrayOf(1f)
    val reach = ceil(sigma * 3f).toInt()
    val weights = FloatArray(reach * 2 + 1) { val d = (it - reach) / sigma; exp(-0.5f * d * d) }
    val total = weights.sum()
    for (i in weights.indices) weights[i] /= total
    return weights
}

/** A Gaussian blur of [sigma] pixels over opaque [pixels], in place, its edges clamped. */
internal fun gaussianBlur(pixels: IntArray, width: Int, height: Int, sigma: Float) {
    val weights = gaussianWeights(sigma)
    val reach = weights.size / 2
    if (reach == 0) return
    val line = IntArray(max(width, height))
    fun pass(lines: Int, length: Int, start: (Int) -> Int, step: Int) {
        for (l in 0 until lines) {
            val base = start(l)
            for (i in 0 until length) line[i] = pixels[base + i * step]
            for (i in 0 until length) {
                var r = 0f
                var g = 0f
                var b = 0f
                for (k in weights.indices) {
                    val p = line[(i + k - reach).coerceIn(0, length - 1)]
                    val weight = weights[k]
                    r += (p shr 16 and 0xFF) * weight
                    g += (p shr 8 and 0xFF) * weight
                    b += (p and 0xFF) * weight
                }
                pixels[base + i * step] = argb(0xFF, r, g, b)
            }
        }
    }
    pass(height, width, { it * width }, 1)
    pass(width, height, { it }, width)
}
