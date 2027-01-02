package com.music.hellomusic.ui.screens

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.ImageFormat
import android.graphics.Matrix
import android.graphics.SurfaceTexture
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CaptureRequest
import android.media.ImageReader
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.SystemClock
import android.util.Size
import android.view.Surface
import android.view.TextureView
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import com.google.zxing.PlanarYUVLuminanceSource
import com.music.hellomusic.data.listentogether.PartyQrDecoder
import kotlin.math.abs
import kotlin.math.max

/** Mounted only while the scanner is resumed, visible, and has camera permission. */
@Composable
internal fun PartyQrCamera(
    torch: Boolean,
    onFlashAvailable: (Boolean) -> Unit,
    onCode: (String) -> Unit,
    onUnavailable: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val view = remember(context) { TextureView(context) }
    val code = rememberUpdatedState(onCode)
    val error = rememberUpdatedState(onUnavailable)
    val camera = remember(view) {
        PartyCamera(view, onFlashAvailable, { code.value(it) }, { error.value() })
    }
    AndroidView(factory = { view }, modifier = modifier)
    DisposableEffect(camera) {
        view.surfaceTextureListener = camera
        view.surfaceTexture?.let { camera.onSurfaceTextureAvailable(it, view.width, view.height) }
        onDispose {
            view.surfaceTextureListener = null
            camera.close()
        }
    }
    SideEffect { camera.setTorch(torch) }
}

private class PartyCamera(
    private val view: TextureView,
    private val flashAvailable: (Boolean) -> Unit,
    private val onCode: (String) -> Unit,
    private val onError: () -> Unit,
) : TextureView.SurfaceTextureListener {
    private val main = Handler(Looper.getMainLooper())
    private val worker = HandlerThread("PartyQR")
    private val frames by lazy { worker.start(); Handler(worker.looper) }
    private var camera: CameraDevice? = null
    private var session: CameraCaptureSession? = null
    private var request: CaptureRequest.Builder? = null
    private var preview: Surface? = null
    private var reader: ImageReader? = null
    private var outputSize: Size? = null
    private var sensorDegrees = 0
    private var flash = false
    private var torch = false
    @Volatile private var closed = false
    private var lastRead = 0L
    private var buffer = ByteArray(0)

    @SuppressLint("MissingPermission") // Checked by the scanner. Revocation also takes the error path.
    override fun onSurfaceTextureAvailable(texture: SurfaceTexture, width: Int, height: Int) {
        if (closed || preview != null) return
        try {
            val manager = view.context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
            val ids = manager.cameraIdList
            val id = ids.firstOrNull {
                manager.getCameraCharacteristics(it)[CameraCharacteristics.LENS_FACING] ==
                    CameraCharacteristics.LENS_FACING_BACK
            } ?: ids.firstOrNull() ?: return fail()
            val info = manager.getCameraCharacteristics(id)
            val map = info[CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP] ?: return fail()
            val yuv = map.getOutputSizes(ImageFormat.YUV_420_888)?.toSet() ?: return fail()
            val size = map.getOutputSizes(SurfaceTexture::class.java)
                ?.filter { it in yuv && it.width <= 1920 && it.height <= 1080 }
                ?.minByOrNull { abs(it.width - 1280) + abs(it.height - 720) } ?: return fail()
            outputSize = size
            sensorDegrees = info[CameraCharacteristics.SENSOR_ORIENTATION] ?: 0
            flash = info[CameraCharacteristics.FLASH_INFO_AVAILABLE] == true
            flashAvailable(flash)
            texture.setDefaultBufferSize(size.width, size.height)
            transform(width, height)
            val surface = Surface(texture)
            preview = surface
            val images = ImageReader.newInstance(size.width, size.height, ImageFormat.YUV_420_888, 2)
            reader = images
            images.setOnImageAvailableListener(::readFrame, frames)
            val focusModes = info[CameraCharacteristics.CONTROL_AF_AVAILABLE_MODES] ?: intArrayOf()
            manager.openCamera(id, object : CameraDevice.StateCallback() {
                override fun onOpened(device: CameraDevice) {
                    if (closed) return device.close()
                    camera = device
                    try {
                        val outputs = listOf(surface, images.surface)
                        request = device.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW).apply {
                            outputs.forEach { addTarget(it) }
                            if (CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE in focusModes) {
                                set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE)
                            }
                        }
                        @Suppress("DEPRECATION") // Also runs on Android 8.
                        device.createCaptureSession(outputs, object : CameraCaptureSession.StateCallback() {
                            override fun onConfigured(active: CameraCaptureSession) {
                                if (closed) return active.close()
                                session = active
                                repeatPreview()
                            }
                            override fun onConfigureFailed(active: CameraCaptureSession) = fail()
                        }, main)
                    } catch (_: Exception) {
                        fail()
                    }
                }

                override fun onDisconnected(device: CameraDevice) {
                    device.close()
                    fail()
                }
                override fun onError(device: CameraDevice, error: Int) = onDisconnected(device)
            }, main)
        } catch (_: Exception) {
            fail()
        }
    }

    fun setTorch(enabled: Boolean) {
        if (torch == enabled) return
        torch = enabled
        repeatPreview()
    }

    private fun repeatPreview() {
        if (closed) return
        val active = session ?: return
        val builder = request ?: return
        try {
            if (flash) builder.set(CaptureRequest.FLASH_MODE,
                if (torch) CaptureRequest.FLASH_MODE_TORCH else CaptureRequest.FLASH_MODE_OFF)
            active.setRepeatingRequest(builder.build(), null, main)
        } catch (_: Exception) {
            fail()
        }
    }

    // Only the luminance plane is needed. Drop old frames and avoid allocating RGB bitmaps.
    private fun readFrame(images: ImageReader) {
        if (closed) return
        try {
            val result = images.acquireLatestImage()?.use { image ->
                val now = SystemClock.elapsedRealtime()
                if (now - lastRead < 140L) return
                lastRead = now
                val y = image.planes[0]
                val bytes = y.buffer
                val stride = y.rowStride
                if (buffer.size < stride * image.height) buffer = ByteArray(stride * image.height)
                bytes.get(buffer, 0, minOf(buffer.size, bytes.remaining()))
                val source = PlanarYUVLuminanceSource(
                    buffer, stride, image.height, 0, 0, image.width, image.height, false,
                )
                PartyQrDecoder.read(source)
            } ?: return
            main.post {
                if (!closed) {
                    close()
                    onCode(result)
                }
            }
        } catch (_: Exception) {
            main.post { fail() }
        }
    }

    private fun transform(w: Int, h: Int) {
        val size = outputSize ?: return
        if (w == 0 || h == 0) return
        val rotation = (view.display?.rotation ?: 0) * 90
        val swap = (sensorDegrees - rotation) % 180 != 0
        val bw = (if (swap) size.height else size.width).toFloat()
        val bh = (if (swap) size.width else size.height).toFloat()
        val scale = max(w / bw, h / bh)
        val rotated = rotation % 180 != 0
        view.setTransform(Matrix().apply {
            setRotate(-rotation.toFloat(), w / 2f, h / 2f)
            postScale(bw * scale / (if (rotated) h else w), bh * scale / (if (rotated) w else h), w / 2f, h / 2f)
        })
    }

    private fun fail() {
        if (closed) return
        close()
        onError()
    }

    fun close() {
        if (closed) return
        closed = true
        session?.close()
        camera?.close()
        preview?.release()
        reader?.setOnImageAvailableListener(null, null)
        // Queue the close behind any outstanding image read.
        reader?.let { images ->
            frames.post { images.close() }
            worker.quitSafely()
        }
    }

    override fun onSurfaceTextureSizeChanged(texture: SurfaceTexture, w: Int, h: Int) = transform(w, h)
    override fun onSurfaceTextureDestroyed(texture: SurfaceTexture): Boolean {
        close()
        return true
    }
    override fun onSurfaceTextureUpdated(texture: SurfaceTexture) = Unit
}
