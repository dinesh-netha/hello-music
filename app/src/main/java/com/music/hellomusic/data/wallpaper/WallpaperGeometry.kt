package com.music.hellomusic.data.wallpaper

import kotlin.math.max

/** The furthest a photo can be zoomed in, over what it takes to cover the screen. */
const val WALLPAPER_MAX_ZOOM = 6f

/** A part of a photo, in its own pixels. */
data class PhotoArea(val left: Float, val top: Float, val width: Float, val height: Float)

/**
 * The arithmetic of laying a photo over a screen: always covering it, always
 * in the photo's own proportions. A photo is never stretched because one
 * number, the scale, is all there is for both directions.
 */
object WallpaperGeometry {

    /** Screen pixels per photo pixel at [zoom]. */
    fun scale(photoW: Int, photoH: Int, screenW: Int, screenH: Int, zoom: Float): Float =
        max(screenW.toFloat() / photoW, screenH.toFloat() / photoH) * zoom

    /** [framing] held to what keeps the screen covered. */
    fun hold(framing: WallpaperFraming, photoW: Int, photoH: Int, screenW: Int, screenH: Int): WallpaperFraming {
        if (photoW <= 0 || photoH <= 0 || screenW <= 0 || screenH <= 0) return framing
        val zoom = framing.zoom.takeIf { it.isFinite() }?.coerceIn(1f, WALLPAPER_MAX_ZOOM) ?: 1f
        val scale = scale(photoW, photoH, screenW, screenH, zoom)
        // Half the screen, as a share of the photo's own size.
        val halfW = (screenW / scale / photoW / 2f).coerceAtMost(0.5f)
        val halfH = (screenH / scale / photoH / 2f).coerceAtMost(0.5f)
        fun centre(at: Float, half: Float) = if (at.isFinite()) at.coerceIn(half, 1f - half) else 0.5f
        return WallpaperFraming(zoom, centre(framing.x, halfW), centre(framing.y, halfH))
    }

    /** The part of the photo that fills the screen. */
    fun area(framing: WallpaperFraming, photoW: Int, photoH: Int, screenW: Int, screenH: Int): PhotoArea {
        val held = hold(framing, photoW, photoH, screenW, screenH)
        val scale = scale(photoW, photoH, screenW, screenH, held.zoom)
        val w = screenW / scale
        val h = screenH / scale
        return PhotoArea(held.x * photoW - w / 2, held.y * photoH - h / 2, w, h)
    }

    /**
     * [framing] after fingers at ([fingerX], [fingerY]) moved by ([panX], [panY])
     * and spread by [pinch]: the point of the photo under them stays under them.
     */
    fun pinch(
        framing: WallpaperFraming,
        photoW: Int,
        photoH: Int,
        screenW: Int,
        screenH: Int,
        fingerX: Float,
        fingerY: Float,
        panX: Float,
        panY: Float,
        pinch: Float,
    ): WallpaperFraming {
        val held = hold(framing, photoW, photoH, screenW, screenH)
        val before = scale(photoW, photoH, screenW, screenH, held.zoom)
        val zoom = (held.zoom * pinch).coerceIn(1f, WALLPAPER_MAX_ZOOM)
        val after = scale(photoW, photoH, screenW, screenH, zoom)
        // In photo pixels: what was under the fingers, then where the middle must be to keep it there.
        val px = held.x * photoW + (fingerX - screenW / 2f) / before
        val py = held.y * photoH + (fingerY - screenH / 2f) / before
        val x = px - (fingerX + panX - screenW / 2f) / after
        val y = py - (fingerY + panY - screenH / 2f) / after
        return hold(WallpaperFraming(zoom, x / photoW, y / photoH), photoW, photoH, screenW, screenH)
    }
}
