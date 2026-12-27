package com.music.hellomusic.ui.screens

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PointF
import android.graphics.RectF
import android.media.FaceDetector
import androidx.compose.ui.unit.IntSize
import com.google.android.gms.tasks.Task
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.face.FaceDetection
import com.google.mlkit.vision.face.FaceDetectorOptions
import com.music.hellomusic.data.DebugLog as Log
import java.util.concurrent.TimeUnit
import kotlin.math.max
import kotlin.math.min

/*
 * How an artist's photograph is set into the top of their page so that their
 * face is seen: large enough to make out, in the clear part between the front
 * camera and the name. A photograph that already is stays as it came.
 */

/** Where a photograph goes in its box: how much it is enlarged, and where its box's corner lands. */
internal data class FaceFrame(val zoom: Float, val dx: Float, val dy: Float)

/** How tall a face should be, in box widths. Smaller ones are enlarged to it, as far as [MAX_ZOOM]. */
private const val FACE_HEIGHT = 0.28f
private const val MAX_ZOOM = 1.7f

/** Where the middle of the face goes, and the lowest a chin may come before the photograph melts away. */
private const val FACE_MIDDLE = 0.37f
private const val CHIN_LOWEST = 0.7f

/** The hair over what a detector calls the face, in face heights. */
private const val HAIR = 0.4f

/** The most a photograph is moved down past its own top edge, and how far what is over the head is spread to fill in. */
private const val MAX_GAP = 0.16f
private const val GAP_STRETCH = 3f

/** How much of the room over the head the filling is taken from, to stay clear of the hair. */
private const val GAP_SOURCE = 0.8f

/**
 * The [FaceFrame] for a photograph that covers [picture] when it fills a box
 * [width] by [height] unmoved, with [face] in the same pixels. [safeTop] is
 * the bottom of the status bar and the camera in it.
 */
internal fun frameFace(face: RectF, picture: RectF, width: Float, height: Float, safeTop: Float): FaceFrame {
    val hair = max(picture.top, face.top - face.height() * HAIR)
    // Never so large that head and chin no longer fit in the clear part, nor
    // that a group loses the ones at its sides.
    val zoom = (FACE_HEIGHT * width / face.height())
        .coerceAtMost(MAX_ZOOM)
        .coerceAtMost((CHIN_LOWEST * width - safeTop) / (face.bottom - hair))
        .coerceAtMost(0.86f * width / face.width())
        .coerceAtLeast(1f)
    // It keeps covering the box at the sides and the foot.
    val dx = (width / 2f - face.centerX() * zoom).within(width - picture.right * zoom, -picture.left * zoom)
    val covering = -picture.top * zoom
    var dy = (min(FACE_MIDDLE * width, height / 2f) - face.centerY() * zoom)
        .within(height - picture.bottom * zoom, covering)
    // A head still under the camera takes the photograph down with it, as far
    // as there is something over the head to fill in behind it.
    if (hair * zoom + dy < safeTop) {
        val room = (hair - picture.top) * zoom * GAP_SOURCE * GAP_STRETCH
        dy = min(safeTop - hair * zoom, covering + min(MAX_GAP * width, room))
            .coerceAtLeast(dy)
            // But the chin stays where it can be seen.
            .coerceAtMost(max(dy, CHIN_LOWEST * width - face.bottom * zoom))
    }
    return FaceFrame(zoom, dx, dy)
}

/** Like coerceIn, for ends that rounding may have put a hair's breadth the wrong way round. */
private fun Float.within(low: Float, high: Float): Float = max(low, min(high, this))

/** This photograph, from [url], as it fills [box], framed on the face or faces in it. Not for the main thread. */
internal fun Bitmap.framedOnFace(context: Context, url: String, box: IntSize, safeTop: Int): Bitmap {
    val w = box.width.toFloat()
    val h = box.height.toFloat()
    val fill = max(w / width, h / height)
    val picture = RectF(0f, 0f, width * fill, height * fill).apply { offset((w - width()) / 2f, (h - height()) / 2f) }
    val face = FaceMemory.faceIn(context, url, this)?.let {
        RectF(it.left * fill, it.top * fill, it.right * fill, it.bottom * fill).apply { offset(picture.left, picture.top) }
    }
    val frame = face?.let { frameFace(it, picture, w, h, safeTop.toFloat()) } ?: FaceFrame(1f, 0f, 0f)
    Log.d(TAG, "face=$face of ${box.width}x${box.height} frame=$frame")
    val out = Bitmap.createBitmap(box.width, box.height, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(out)
    val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    val placed = Matrix().apply {
        setScale(fill, fill)
        postTranslate(picture.left, picture.top)
        postScale(frame.zoom, frame.zoom)
        postTranslate(frame.dx, frame.dy)
    }
    canvas.drawBitmap(this, placed, paint)
    val gap = picture.top * frame.zoom + frame.dy
    if (face != null && gap > 0.5f) {
        // What is over the head, turned over and spread up to the edge: it
        // meets the photograph where it starts, so no seam shows.
        val hair = max(picture.top, face.top - face.height() * HAIR)
        val source = min(gap, (hair - picture.top) * frame.zoom * GAP_SOURCE)
        if (source > 0f) {
            canvas.save()
            canvas.clipRect(0f, 0f, w, gap)
            canvas.concat(Matrix().apply {
                setTranslate(0f, -gap)
                postScale(1f, -gap / source)
                postTranslate(0f, gap)
            })
            canvas.drawBitmap(this, placed, paint)
            canvas.restore()
        }
    }
    return out
}

/**
 * Where the face is in each photograph looked at before, as shares of its
 * size, so that only the first opening of a page ever has to look.
 */
private object FaceMemory {
    private const val FILE = "artist_faces"
    private const val NONE = "none"
    private const val MOST = 1_000

    fun faceIn(context: Context, url: String, photo: Bitmap): RectF? {
        val kept = context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)
        kept.getString(url, null)?.let { return it.toFace(photo) }
        fun keep(face: RectF?) {
            val edit = kept.edit()
            if (kept.all.size >= MOST) edit.clear()
            edit.putString(
                url,
                face?.let { "${it.left / photo.width},${it.top / photo.height},${it.right / photo.width},${it.bottom / photo.height}" } ?: NONE,
            ).apply()
        }
        val looking = runCatching { withMlKit(photo) }.getOrNull()
        if (looking != null) {
            val answered = runCatching { Tasks.await(looking, DETECT_WAIT_MS, TimeUnit.MILLISECONDS) }
            answered.onSuccess { return around(it).also(::keep) }
            // Busy, as while a page is opening: Android's own answers for now,
            // and this one is kept for the next opening when it comes.
            Log.d(TAG, "face detection is late: ${answered.exceptionOrNull()?.message}")
        }
        val simpler = around(runCatching { withPlatform(photo) }.getOrNull().orEmpty())
        looking?.addOnSuccessListener(Runnable::run) { keep(around(it) ?: simpler) }
        return simpler
    }

    private fun String.toFace(photo: Bitmap): RectF? {
        val (left, top, right, bottom) = split(',').mapNotNull { it.toFloatOrNull() }.takeIf { it.size == 4 } ?: return null
        return RectF(left * photo.width, top * photo.height, right * photo.width, bottom * photo.height)
    }
}

/** Around those of [found] that matter, or null with none. */
private fun around(found: List<RectF>): RectF? {
    val largest = found.maxOfOrNull { it.height() } ?: return null
    // Somebody far behind is not who the photograph is of.
    return found.filter { it.height() >= largest * 0.6f }.reduce { all, next -> RectF(all).apply { union(next) } }
}

private val detector by lazy {
    FaceDetection.getClient(
        FaceDetectorOptions.Builder()
            .setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_ACCURATE)
            .setMinFaceSize(0.08f)
            .build(),
    )
}

/** Google Play services' detector, which copes with a face turned aside. Its model comes with the first use. */
private fun withMlKit(photo: Bitmap): Task<List<RectF>> {
    val scale = min(1f, DETECT_PX / max(photo.width, photo.height).toFloat())
    val small = photo.scaled(scale)
    return detector.process(InputImage.fromBitmap(small, 0)).continueWith(Runnable::run) { answer ->
        answer.result
            .map { face -> RectF(face.boundingBox).apply { set(left / scale, top / scale, right / scale, bottom / scale) } }
            .filter { it.width() > 0f && it.height() > 0f }
    }
}

/** Android's own, for a phone without the other: faces that look at the camera. */
private fun withPlatform(photo: Bitmap): List<RectF> {
    val scale = min(1f, DETECT_PX / max(photo.width, photo.height).toFloat())
    val small = photo.scaled(scale).let { even ->
        // It only reads this format, and only at an even width.
        val out = Bitmap.createBitmap(even.width and -2, even.height, Bitmap.Config.RGB_565)
        Canvas(out).drawBitmap(even, 0f, 0f, null)
        out
    }
    val faces = arrayOfNulls<FaceDetector.Face>(MOST_FACES)
    val count = FaceDetector(small.width, small.height, MOST_FACES).findFaces(small, faces)
    return faces.take(count).filterNotNull().filter { it.confidence() > 0.5f }.map { face ->
        val eyes = PointF().also(face::getMidPoint)
        val apart = face.eyesDistance()
        RectF(
            (eyes.x - apart * 1.1f) / scale,
            (eyes.y - apart * 0.9f) / scale,
            (eyes.x + apart * 1.1f) / scale,
            (eyes.y + apart * 1.7f) / scale,
        )
    }
}

private fun Bitmap.scaled(scale: Float): Bitmap =
    if (scale >= 1f) this
    else Bitmap.createScaledBitmap(this, max(2, (width * scale).toInt()), max(2, (height * scale).toInt()), true)

private const val TAG = "ArtistFaceFraming"
private const val DETECT_PX = 640f
private const val DETECT_WAIT_MS = 450L
private const val MOST_FACES = 6
