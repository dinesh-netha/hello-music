package com.music.hellomusic.ui.tv.ambient

import android.content.Context
import android.graphics.Bitmap
import androidx.collection.LruCache
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import com.music.hellomusic.data.model.artworkAt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.max
import kotlin.math.min

/**
 * What the ambient background is made of: a small, heavily blurred copy of the
 * cover. It is blurred here once, on the CPU, at a size where that takes a few
 * milliseconds — the shader then only has to sample it — and far enough that no
 * face, letter or edge survives to be recognised when it is enlarged.
 */
internal object TvAmbientTexture {
    /** Decoded at this size, so the averaging starts from the whole cover rather than a skim of it. */
    private const val SOURCE_PX = 256

    /** The texture itself. Drawn across a whole screen, one texel is about 40 px at 4K. */
    const val SIZE = 96
    private const val BLUR_RADIUS = 9
    private const val SATURATION = 1.35f

    /** White type sits straight on this; brighter covers are brought down to it, not clipped. */
    private const val MAX_LUMA = 0.50f
    private const val MIN_LUMA = 0.05f

    private val cache = LruCache<String, Bitmap>(12)

    fun cached(url: String?): Bitmap? = url?.let(cache::get)

    suspend fun load(context: Context, url: String): Bitmap? {
        cache.get(url)?.let { return it }
        return withContext(Dispatchers.Default) {
            val request = ImageRequest.Builder(context)
                .data(url.artworkAt(SOURCE_PX) ?: url)
                .size(SOURCE_PX, SOURCE_PX)
                .allowHardware(false)
                .build()
            val image = (SingletonImageLoader.get(context).execute(request) as? SuccessResult)?.image?.toBitmap()
            image?.let(::prepare)?.also { cache.put(url, it) }
        }
    }

    fun prepare(source: Bitmap): Bitmap {
        val side = min(source.width, source.height)
        val square = Bitmap.createBitmap(source, (source.width - side) / 2, (source.height - side) / 2, side, side)
        val small = Bitmap.createScaledBitmap(square, SIZE, SIZE, true)
        val pixels = IntArray(SIZE * SIZE)
        small.getPixels(pixels, 0, SIZE, 0, 0, SIZE, SIZE)
        repeat(3) {
            blurRows(pixels)
            transpose(pixels)
            blurRows(pixels)
            transpose(pixels)
        }
        grade(pixels)
        return Bitmap.createBitmap(pixels, SIZE, SIZE, Bitmap.Config.ARGB_8888)
    }

    /** One pass of a box blur along each row, mirrored at the ends; three each way is close to a Gaussian. */
    private fun blurRows(pixels: IntArray) {
        val row = IntArray(SIZE)
        val window = BLUR_RADIUS * 2 + 1
        for (y in 0 until SIZE) {
            val start = y * SIZE
            pixels.copyInto(row, 0, start, start + SIZE)
            var r = 0
            var g = 0
            var b = 0
            for (i in -BLUR_RADIUS..BLUR_RADIUS) {
                val p = row[mirror(i)]
                r += p shr 16 and 0xff
                g += p shr 8 and 0xff
                b += p and 0xff
            }
            for (x in 0 until SIZE) {
                pixels[start + x] = (0xff shl 24) or (r / window shl 16) or (g / window shl 8) or (b / window)
                val leaving = row[mirror(x - BLUR_RADIUS)]
                val entering = row[mirror(x + BLUR_RADIUS + 1)]
                r += (entering shr 16 and 0xff) - (leaving shr 16 and 0xff)
                g += (entering shr 8 and 0xff) - (leaving shr 8 and 0xff)
                b += (entering and 0xff) - (leaving and 0xff)
            }
        }
    }

    private fun mirror(i: Int): Int = when {
        i < 0 -> -i - 1
        i >= SIZE -> 2 * SIZE - 1 - i
        else -> i
    }

    private fun transpose(pixels: IntArray) {
        for (y in 0 until SIZE) for (x in y + 1 until SIZE) {
            val a = pixels[y * SIZE + x]
            pixels[y * SIZE + x] = pixels[x * SIZE + y]
            pixels[x * SIZE + y] = a
        }
    }

    /**
     * Richer colour, bounded brightness. Saturation is stretched about each pixel's
     * own grey, so a black-and-white cover, having no colour to stretch, stays
     * black and white.
     */
    private fun grade(pixels: IntArray) {
        var peak = 0f
        for (p in pixels) peak = max(peak, luma((p shr 16 and 0xff) / 255f, (p shr 8 and 0xff) / 255f, (p and 0xff) / 255f))
        val gain = if (peak > MAX_LUMA) MAX_LUMA / peak else 1f
        for (i in pixels.indices) {
            val p = pixels[i]
            val r = (p shr 16 and 0xff) / 255f * gain
            val g = (p shr 8 and 0xff) / 255f * gain
            val b = (p and 0xff) / 255f * gain
            val grey = luma(r, g, b)
            val lift = MIN_LUMA * (1f - grey / MAX_LUMA).coerceIn(0f, 1f)
            fun tone(c: Float) = ((grey + (c - grey) * SATURATION + lift).coerceIn(0f, 1f) * 255f + 0.5f).toInt()
            pixels[i] = (0xff shl 24) or (tone(r) shl 16) or (tone(g) shl 8) or tone(b)
        }
    }

    private fun luma(r: Float, g: Float, b: Float) = 0.2126f * r + 0.7152f * g + 0.0722f * b
}
