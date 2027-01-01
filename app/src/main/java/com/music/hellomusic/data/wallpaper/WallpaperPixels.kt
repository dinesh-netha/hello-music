package com.music.hellomusic.data.wallpaper

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.graphics.Paint
import android.media.ExifInterface
import android.os.Build
import java.io.File
import java.io.IOException
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** The most pixels of a photo held at once: about 160 MB. Past that a 200 MP photo would end the app. */
private const val MOST_PIXELS = 40_000_000L

/** A decoded photo, upright, and how large the original is. */
class WallpaperPhoto(val bitmap: Bitmap, val width: Int, val height: Int)

/** Decoding, framing and blurring of the wallpaper photo. Every function here is slow: none may run on the main thread. */
object WallpaperPixels {

    /** The size of the photo in [file] the right way up, or null if it is not one this phone can read. */
    fun size(file: File): Pair<Int, Int>? = runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            var found: Pair<Int, Int>? = null
            try {
                ImageDecoder.decodeBitmap(ImageDecoder.createSource(file)) { decoder, info, _ ->
                    found = info.size.width to info.size.height
                    // The header is all that is wanted here; the pixels are made as few as can be.
                    decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                    decoder.setTargetSampleSize(max(1, max(info.size.width, info.size.height) / 64))
                }.recycle()
                found
            } catch (_: IOException) {
                null
            }
        } else {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.path, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) null
            else if (turn(file) % 180 != 0) bounds.outHeight to bounds.outWidth
            else bounds.outWidth to bounds.outHeight
        }
    }.getOrNull()

    /** The photo with at least [pixelsPerPixel] of its own pixels for each of its original ones, where memory allows. */
    fun decode(
        file: File,
        pixelsPerPixel: Float,
        /** Fewer for a picture that is drawn as it is: Android refuses to draw one over 100 MB. */
        most: Long = MOST_PIXELS,
    ): WallpaperPhoto? = runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            var w = 0
            var h = 0
            val bitmap = ImageDecoder.decodeBitmap(ImageDecoder.createSource(file)) { decoder, info, _ ->
                w = info.size.width
                h = info.size.height
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                decoder.setTargetSampleSize(sample(w, h, pixelsPerPixel, most))
            }
            WallpaperPhoto(bitmap, w, h)
        } else {
            val (w, h) = size(file) ?: return null
            // Only powers of two are honoured here, and a larger number is rounded down to one.
            val raw = BitmapFactory.decodeFile(
                file.path,
                BitmapFactory.Options().apply { inSampleSize = sample(w, h, pixelsPerPixel, most) },
            ) ?: return null
            val turn = turn(file)
            val upright = if (turn == 0) raw else {
                Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, Matrix().apply { postRotate(turn.toFloat()) }, true)
            }
            WallpaperPhoto(upright, w, h)
        }
    }.getOrNull()

    internal fun sample(w: Int, h: Int, pixelsPerPixel: Float, most: Long = MOST_PIXELS): Int {
        var sample = if (pixelsPerPixel <= 0f) 1 else (1f / pixelsPerPixel).toInt().coerceAtLeast(1)
        while (w.toLong() * h / (sample.toLong() * sample) > most) sample++
        return sample
    }

    private fun turn(file: File): Int =
        when (runCatching { ExifInterface(file.path).getAttributeInt(ExifInterface.TAG_ORIENTATION, 1) }.getOrDefault(1)) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90
            ExifInterface.ORIENTATION_ROTATE_180 -> 180
            ExifInterface.ORIENTATION_ROTATE_270 -> 270
            else -> 0
        }

    /** The screen's worth of [photo] that [framing] picks, with [adjustments] made, at [w] by [h]. */
    fun render(
        photo: WallpaperPhoto,
        framing: WallpaperFraming,
        adjustments: WallpaperAdjustments,
        w: Int,
        h: Int,
        /** Pixels to the dp at this size, for the blur. */
        density: Float,
    ): Bitmap {
        val area = WallpaperGeometry.area(framing, photo.width, photo.height, w, h)
        // What was decoded may be smaller than the original.
        val kept = photo.bitmap.width.toFloat() / photo.width
        val scale = w / (area.width * kept)
        var out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        out.eraseColor(Color.BLACK)
        Canvas(out).drawBitmap(
            photo.bitmap,
            Matrix().apply {
                postTranslate(-area.left * kept, -area.top * kept)
                postScale(scale, scale)
            },
            Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG).apply {
                if (adjustments.brightness != 0f || adjustments.saturation != 1f) {
                    colorFilter = ColorMatrixColorFilter(ColorMatrix(colours(adjustments)))
                }
            },
        )
        val spread = adjustments.blur * density
        if (spread > 0.3f) {
            val small = blurred(out, spread)
            Canvas(out).drawBitmap(small, null, android.graphics.Rect(0, 0, w, h), Paint(Paint.FILTER_BITMAP_FLAG))
            small.recycle()
        }
        if (adjustments.dim > 0f) Canvas(out).drawColor(Color.argb((adjustments.dim.coerceIn(0f, 1f) * 255).roundToInt(), 0, 0, 0))
        out.setHasAlpha(false)
        return out
    }

    /** Brightness and saturation as a 4 by 5 colour matrix, the same for the preview and the finished picture. */
    fun colours(adjustments: WallpaperAdjustments): FloatArray {
        val s = adjustments.saturation
        val gain = 1f + adjustments.brightness * 0.6f
        val lift = adjustments.brightness * 30f
        val r = 0.213f * (1f - s)
        val g = 0.715f * (1f - s)
        val b = 0.072f * (1f - s)
        return floatArrayOf(
            (r + s) * gain, g * gain, b * gain, 0f, lift,
            r * gain, (g + s) * gain, b * gain, 0f, lift,
            r * gain, g * gain, (b + s) * gain, 0f, lift,
            0f, 0f, 0f, 1f, 0f,
        )
    }

    /**
     * [source] blurred with a spread of [sigma] of its pixels. What comes back
     * is smaller, by as much as the blur leaves nothing to see of: stretched
     * back over the same place it looks the same, and costs a fraction.
     */
    fun blurred(source: Bitmap, sigma: Float): Bitmap {
        val shrink = max(1f, sigma / 3f)
        val w = (source.width / shrink).roundToInt().coerceAtLeast(2)
        val h = (source.height / shrink).roundToInt().coerceAtLeast(2)
        val small = shrunk(source, w, h)
        val pixels = IntArray(w * h)
        small.getPixels(pixels, 0, w, 0, 0, w, h)
        if (small !== source) small.recycle()
        boxBlur(pixels, w, h, sigma / shrink)
        return Bitmap.createBitmap(pixels, w, h, Bitmap.Config.ARGB_8888)
    }

    /** Halved at a time, so that no pixel is skipped and nothing sparkles. */
    private fun shrunk(source: Bitmap, w: Int, h: Int): Bitmap {
        var at = source
        while (at.width / 2 >= w && at.height / 2 >= h) {
            val next = Bitmap.createScaledBitmap(at, at.width / 2, at.height / 2, true)
            if (at !== source) at.recycle()
            at = next
        }
        if (at.width == w && at.height == h) return at
        val last = Bitmap.createScaledBitmap(at, w, h, true)
        if (at !== source && at !== last) at.recycle()
        return last
    }

    /** Three box blurs, which together are as good as a true one, running off each edge at its own colour. */
    internal fun boxBlur(pixels: IntArray, w: Int, h: Int, sigma: Float) {
        val radius = ((sqrt(4f * sigma * sigma + 1f) - 1f) / 2f).roundToInt()
        if (radius < 1) return
        val line = IntArray(max(w, h))
        repeat(3) {
            for (y in 0 until h) boxLine(pixels, line, y * w, 1, w, radius)
            for (x in 0 until w) boxLine(pixels, line, x, w, h, radius)
        }
    }

    private fun boxLine(pixels: IntArray, line: IntArray, start: Int, step: Int, n: Int, radius: Int) {
        for (i in 0 until n) line[i] = pixels[start + i * step]
        val size = radius * 2 + 1
        var r = 0
        var g = 0
        var b = 0
        fun add(c: Int, sign: Int) {
            r += (c shr 16 and 0xFF) * sign
            g += (c shr 8 and 0xFF) * sign
            b += (c and 0xFF) * sign
        }
        for (i in -radius..radius) add(line[i.coerceIn(0, n - 1)], 1)
        for (i in 0 until n) {
            pixels[start + i * step] = Color.BLACK or
                ((r + radius) / size shl 16) or ((g + radius) / size shl 8) or ((b + radius) / size)
            add(line[(i + radius + 1).coerceAtMost(n - 1)], 1)
            add(line[(i - radius).coerceAtLeast(0)], -1)
        }
    }
}
