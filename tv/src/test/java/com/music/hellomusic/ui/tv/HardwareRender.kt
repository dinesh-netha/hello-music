package com.music.hellomusic.ui.tv

import android.graphics.Bitmap
import android.graphics.HardwareRenderer
import android.graphics.PixelFormat
import android.graphics.RenderNode
import android.hardware.HardwareBuffer
import android.media.ImageReader
import android.view.View

/**
 * Draws a view through the same render pipeline a television uses, so shadows,
 * render layers and runtime shaders come out as they would on one.
 */
internal fun hardwareRender(view: View): Bitmap = HardwareScreen(view.width, view.height).use { it.draw(view) }

/** That pipeline kept open, for drawing one picture after another. */
internal class HardwareScreen(private val w: Int, private val h: Int) : AutoCloseable {
    private val reader = ImageReader.newInstance(w, h, PixelFormat.RGBA_8888, 1, HardwareBuffer.USAGE_GPU_COLOR_OUTPUT or HardwareBuffer.USAGE_CPU_READ_OFTEN)
    private val node = RenderNode("shot").apply { setPosition(0, 0, w, h) }
    private val renderer = HardwareRenderer().apply {
        setSurface(reader.surface)
        setContentRoot(node)
        setLightSourceAlpha(0.039f, 0.19f)
        isOpaque = true
    }

    fun draw(view: View): Bitmap {
        val canvas = node.beginRecording()
        canvas.enableZ()
        view.draw(canvas)
        canvas.disableZ()
        node.endRecording()
        // The platform's own light: 600 dp up, 800 dp across, whatever the density.
        val dp = view.resources.displayMetrics.density
        renderer.setLightSourceGeometry(w / 2f, 0f, 600f * dp, 800f * dp)
        renderer.createRenderRequest().setWaitForPresent(true).syncAndDraw()
        val image = reader.acquireLatestImage()
        val plane = image.planes[0]
        val stride = plane.rowStride / plane.pixelStride
        val wide = Bitmap.createBitmap(stride, h, Bitmap.Config.ARGB_8888)
        wide.copyPixelsFromBuffer(plane.buffer)
        image.close()
        return if (stride == w) wide else Bitmap.createBitmap(wide, 0, 0, w, h)
    }

    override fun close() {
        reader.close()
        renderer.destroy()
    }
}
