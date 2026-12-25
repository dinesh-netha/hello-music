package com.music.hellomusic.ui.player

import android.graphics.Bitmap
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min

/**
 * Fills [target] with [cover] blurred into its colours: the story's background.
 *
 * The blur is worked out on a small grid ([StoryBackdrop]) and drawn up to the
 * frame's size, whatever that is, so the 1080 preview and the 4K export are the
 * same picture and neither needs a blur the size of the screen.
 */
internal fun drawArtworkBackdrop(target: Bitmap, cover: Bitmap) {
    // Halved down rather than in one step, which would skip most of the cover's pixels.
    var small = cover
    while (small.width > SAMPLE * 2 && small.height > SAMPLE * 2) {
        small = Bitmap.createScaledBitmap(small, small.width / 2, small.height / 2, true)
    }
    small = Bitmap.createScaledBitmap(small, SAMPLE, SAMPLE, true)
    val pixels = IntArray(SAMPLE * SAMPLE)
    small.getPixels(pixels, 0, SAMPLE, 0, 0, SAMPLE, SAMPLE)

    val backdrop = StoryBackdrop(pixels, SAMPLE)
    val row = IntArray(target.width)
    for (y in 0 until target.height) {
        backdrop.fillRow(row, y, target.width, target.height)
        target.setPixels(row, 0, target.width, 0, y, target.width, 1)
    }
}

/** The side the cover is sampled at before it is blurred. */
private const val SAMPLE = 96

/**
 * A cover as a 9:16 field of its own colours.
 *
 * The whole square is spread over the frame rather than cropped to it, so a
 * colour at the edge of the sleeve is still in the story; at this much blur
 * nothing is left to look stretched. The cover's strongest colour is laid in
 * from the lower right, the colours are lifted a little, and the brightness is
 * brought to where white type reads over it — dark sleeves up, pale ones down.
 * A black-and-white sleeve stays black and white.
 *
 * @param cover [side] × [side] pixels, 0xAARRGGBB.
 */
internal class StoryBackdrop(cover: IntArray, side: Int) {
    /** Red, green and blue, 0..1, a grid point after another. */
    private val field = FloatArray(GRID_W * GRID_H * 3)

    init {
        spread(cover, side)
        blur()
        val accent = accentOf(cover)
        if (accent != null) layIn(accent)
        grade()
    }

    private fun spread(cover: IntArray, side: Int) {
        for (y in 0 until GRID_H) for (x in 0 until GRID_W) {
            val sx = ((x + 0.5f) / GRID_W * side).toInt().coerceIn(0, side - 1)
            val sy = ((y + 0.5f) / GRID_H * side).toInt().coerceIn(0, side - 1)
            val pixel = cover[sy * side + sx]
            val at = (y * GRID_W + x) * 3
            field[at] = (pixel shr 16 and 0xFF) / 255f
            field[at + 1] = (pixel shr 8 and 0xFF) / 255f
            field[at + 2] = (pixel and 0xFF) / 255f
        }
    }

    /** A Gaussian in both directions, the edges held. */
    private fun blur() {
        val reach = (SIGMA * 3).toInt()
        val kernel = FloatArray(reach * 2 + 1) { exp(-((it - reach) * (it - reach)) / (2f * SIGMA * SIGMA)) }
        val total = kernel.sum()
        val pass = FloatArray(field.size)
        for (y in 0 until GRID_H) for (x in 0 until GRID_W) for (c in 0..2) {
            var sum = 0f
            for (k in -reach..reach) {
                sum += kernel[k + reach] * field[(y * GRID_W + (x + k).coerceIn(0, GRID_W - 1)) * 3 + c]
            }
            pass[(y * GRID_W + x) * 3 + c] = sum / total
        }
        for (y in 0 until GRID_H) for (x in 0 until GRID_W) for (c in 0..2) {
            var sum = 0f
            for (k in -reach..reach) {
                sum += kernel[k + reach] * pass[((y + k).coerceIn(0, GRID_H - 1) * GRID_W + x) * 3 + c]
            }
            field[(y * GRID_W + x) * 3 + c] = sum / total
        }
    }

    /** [accent] glowing in from the lower right, strongest there and gone by the far corner. */
    private fun layIn(accent: FloatArray) {
        for (y in 0 until GRID_H) for (x in 0 until GRID_W) {
            val dx = (x / (GRID_W - 1f) - 0.95f) / 1.1f
            val dy = (y / (GRID_H - 1f) - 0.85f) / 0.75f
            val near = (1f - dx * dx - dy * dy).coerceIn(0f, 1f)
            val amount = ACCENT_AMOUNT * near * near * (3f - 2f * near)
            val at = (y * GRID_W + x) * 3
            for (c in 0..2) field[at + c] += (accent[c] - field[at + c]) * amount
        }
    }

    private fun grade() {
        var mean = 0f
        for (at in field.indices step 3) mean += lumaAt(at)
        mean /= GRID_W * GRID_H
        val gain = (mean.coerceIn(DARKEST_MEAN, BRIGHTEST_MEAN) / max(mean, 0.02f)).coerceAtMost(MAX_LIFT)
        for (y in 0 until GRID_H) {
            // Slightly darker towards the top and bottom edges.
            val edge = y / (GRID_H - 1f) * 2f - 1f
            val shade = 1f - EDGE_SHADE * edge * edge
            for (x in 0 until GRID_W) {
                val at = (y * GRID_W + x) * 3
                val grey = lumaAt(at)
                for (c in 0..2) {
                    field[at + c] = max(0f, grey + (field[at + c] - grey) * SATURATION) * gain * shade
                }
                // Scaled as a whole, so a colour that is too bright gets
                // darker rather than turning into another one.
                val peak = max(field[at], max(field[at + 1], field[at + 2]))
                val limit = min(1f, min(MAX_LUMA / max(lumaAt(at), 0.001f), MAX_CHANNEL / max(peak, 0.001f)))
                for (c in 0..2) field[at + c] *= limit
            }
        }
    }

    private fun lumaAt(at: Int) = luma(field[at], field[at + 1], field[at + 2])

    /**
     * Row [y] of the field drawn [width] × [height], into [out].
     *
     * Dithered by less than one step of 8-bit colour: a gradient this slow would
     * otherwise show as bands, which a story's compression then makes worse.
     */
    fun fillRow(out: IntArray, y: Int, width: Int, height: Int) {
        val gy = ((y + 0.5f) / height * GRID_H - 0.5f).coerceIn(0f, GRID_H - 1f)
        val y0 = min(gy.toInt(), GRID_H - 2)
        val fy = gy - y0
        val line = FloatArray(GRID_W * 3) {
            val upper = field[y0 * GRID_W * 3 + it]
            upper + (field[(y0 + 1) * GRID_W * 3 + it] - upper) * fy
        }
        var noise = y * 0x9E3779B1.toInt() xor 0x5BD1E995
        for (x in 0 until width) {
            val gx = ((x + 0.5f) / width * GRID_W - 0.5f).coerceIn(0f, GRID_W - 1f)
            val x0 = min(gx.toInt(), GRID_W - 2)
            val fx = gx - x0
            noise = noise xor (noise shl 13)
            noise = noise xor (noise ushr 17)
            noise = noise xor (noise shl 5)
            val dither = (noise ushr 8 and 0xFFFF) / 65536f
            var pixel = 0xFF
            for (c in 0..2) {
                val left = line[x0 * 3 + c]
                val value = left + (line[x0 * 3 + 3 + c] - left) * fx
                pixel = pixel shl 8 or (value * 255f + dither).toInt().coerceIn(0, 255)
            }
            out[x] = pixel
        }
    }

    private companion object {
        const val GRID_W = 72
        const val GRID_H = 128

        /** Over a sixth of the frame's width: colour is left, shapes are not. */
        const val SIGMA = 13f

        const val ACCENT_AMOUNT = 0.6f
        const val SATURATION = 1.18f

        /** Where the picture's average brightness is held, for white type over it. */
        const val DARKEST_MEAN = 0.2f
        const val BRIGHTEST_MEAN = 0.46f
        const val MAX_LIFT = 2.2f

        /** The brightest any one spot gets, however pale the cover. */
        const val MAX_LUMA = 0.56f
        const val MAX_CHANNEL = 0.92f
        const val EDGE_SHADE = 0.14f
    }
}

private fun luma(r: Float, g: Float, b: Float) = 0.2126f * r + 0.7152f * g + 0.0722f * b

/**
 * The colour a cover is remembered by: its most widespread strong hue, as red,
 * green and blue 0..1. Null for a cover with next to no colour in it.
 */
internal fun accentOf(cover: IntArray): FloatArray? {
    val weights = FloatArray(HUES)
    val sums = FloatArray(HUES * 3)
    for (pixel in cover) {
        val r = (pixel shr 16 and 0xFF) / 255f
        val g = (pixel shr 8 and 0xFF) / 255f
        val b = (pixel and 0xFF) / 255f
        val high = max(r, max(g, b))
        val chroma = high - min(r, min(g, b))
        if (chroma < 0.18f) continue
        val sector = when (high) {
            r -> ((g - b) / chroma + 6f) % 6f
            g -> (b - r) / chroma + 2f
            else -> (r - g) / chroma + 4f
        }
        val hue = (sector / 6f * HUES).toInt().coerceIn(0, HUES - 1)
        val weight = chroma * chroma
        weights[hue] += weight
        sums[hue * 3] += r * weight
        sums[hue * 3 + 1] += g * weight
        sums[hue * 3 + 2] += b * weight
    }
    val best = weights.indices.maxBy { weights[it] }
    // Under about 2% of the cover at full strength: a logo, not its colour.
    if (weights[best] < cover.size * 0.02f) return null
    return FloatArray(3) { sums[best * 3 + it] / weights[best] }
}

private const val HUES = 18
