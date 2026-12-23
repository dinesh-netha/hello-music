package com.music.hellomusic.ui.tv.ambient

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Paint
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import com.music.hellomusic.data.settings.TvPlayerStyle
import com.music.hellomusic.ui.tv.focus.LocalTvMotion
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** How long one song's colours take to become the next's. */
private const val CROSSFADE_MS = 1_400

/** The colours move slowly enough that every other frame of a 60 Hz panel is as smooth as every one. */
private const val FRAME_NANOS = 30_000_000L

private val Unlit = Color(0xFF17181D)

/**
 * The player's background: the artwork itself, blurred past recognition, enlarged
 * into three layers that turn and drift on their own, and folded through one
 * another. Nothing here is a picked gradient — a monochrome cover gives a
 * monochrome field.
 *
 * It moves while [moving] and the screen is in front. Paused, covered, or with
 * Reduce Motion on, it holds still and costs nothing.
 */
@Composable
fun TvAmbientBackground(
    artworkUrl: String?,
    style: TvPlayerStyle,
    moving: Boolean,
    modifier: Modifier = Modifier,
) {
    if (style == TvPlayerStyle.AMOLED) {
        Box(modifier = modifier.fillMaxSize().background(Color.Black))
        return
    }
    val context = LocalContext.current
    val motion = LocalTvMotion.current
    val field = remember { AmbientField(TvAmbientTexture.cached(artworkUrl)) }
    LaunchedEffect(artworkUrl) {
        // A cover that won't load leaves the last colours up rather than a hole.
        val next = artworkUrl?.let { TvAmbientTexture.load(context, it) } ?: return@LaunchedEffect
        field.show(next, animate = !motion.reduced)
    }

    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val runs = moving && !motion.reduced && lifecycle.isAtLeast(Lifecycle.State.RESUMED)
    LaunchedEffect(runs) { if (runs) field.run() }

    val painter = remember(motion.lowPower) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !motion.lowPower) ShaderPainter() else MeshPainter()
    }
    Spacer(
        modifier = modifier
            .fillMaxSize()
            .drawBehind {
                val current = field.current
                if (current == null) {
                    drawRect(Unlit)
                    return@drawBehind
                }
                val previous = field.previous
                val blend = if (previous == null) 1f else field.blend.value
                val time = field.time
                drawIntoCanvas { canvas ->
                    painter.paint(canvas.nativeCanvas, size.width, size.height, previous ?: current, current, blend, time)
                }
            },
    )
}

/** The two covers being shown and where the field's clock has got to. Read only while drawing. */
@Stable
private class AmbientField(initial: Bitmap?) {
    var current by mutableStateOf(initial)
        private set
    var previous by mutableStateOf<Bitmap?>(null)
        private set
    var time by mutableFloatStateOf(0f)
        private set
    val blend = Animatable(1f)

    suspend fun show(next: Bitmap, animate: Boolean) {
        if (next === current) return
        if (current == null || !animate) {
            current = next
            previous = null
            return
        }
        // Skipped on mid-fade: carry on from whichever cover is showing the most.
        if (previous == null || blend.value > 0.5f) previous = current
        blend.snapTo(0f)
        current = next
        blend.animateTo(1f, tween(CROSSFADE_MS, easing = LinearEasing))
        previous = null
    }

    suspend fun run() {
        var last = 0L
        while (true) {
            withFrameNanos { now ->
                if (last == 0L) last = now
                val elapsed = now - last
                if (elapsed >= FRAME_NANOS) {
                    // A long gap is a stall, not time the field should jump over.
                    time += (elapsed / 1e9f).coerceAtMost(0.1f)
                    last = now
                }
            }
        }
    }
}

private fun interface AmbientPainter {
    fun paint(canvas: android.graphics.Canvas, w: Float, h: Float, from: Bitmap, to: Bitmap, blend: Float, time: Float)
}

/**
 * The GPU path, Android 13 and up. The texture is sampled three times through a
 * domain warped twice over by sums of sines whose periods share no common multiple,
 * so the motion never visibly comes round again; mirrored tiling leaves no edge to
 * find; and a half-level of noise keeps slow gradients from banding.
 */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private class ShaderPainter : AmbientPainter {
    private val shader = RuntimeShader(AMBIENT_AGSL)
    private val paint = Paint().apply { this.shader = this@ShaderPainter.shader }
    private var from: Bitmap? = null
    private var to: Bitmap? = null

    override fun paint(canvas: android.graphics.Canvas, w: Float, h: Float, from: Bitmap, to: Bitmap, blend: Float, time: Float) {
        if (this.from !== from) {
            shader.setInputShader("previous", from.tiled())
            this.from = from
        }
        if (this.to !== to) {
            shader.setInputShader("current", to.tiled())
            this.to = to
        }
        shader.setFloatUniform("size", w, h)
        shader.setFloatUniform("texels", TvAmbientTexture.SIZE.toFloat())
        shader.setFloatUniform("time", time)
        shader.setFloatUniform("blend", blend)
        canvas.drawRect(0f, 0f, w, h, paint)
    }

    private fun Bitmap.tiled() = BitmapShader(this, Shader.TileMode.MIRROR, Shader.TileMode.MIRROR).apply {
        filterMode = BitmapShader.FILTER_MODE_LINEAR
    }
}

private const val AMBIENT_AGSL = """
uniform shader previous;
uniform shader current;
uniform float2 size;
uniform float texels;
uniform float time;
uniform float blend;

float2 turn(float2 p, float a) {
    float s = sin(a);
    float c = cos(a);
    return float2(c * p.x - s * p.y, s * p.x + c * p.y);
}

float2 warp(float2 p, float t) {
    return float2(
        sin(p.y * 2.3 + t * 0.31) + 0.5 * sin(p.y * 4.1 - t * 0.23 + p.x * 1.7),
        cos(p.x * 2.1 - t * 0.27) + 0.5 * cos(p.x * 3.7 + t * 0.19 - p.y * 1.9)
    );
}

half4 pick(float2 uv, float mixed) {
    float2 at = (uv + 0.5) * texels;
    return mix(previous.eval(at), current.eval(at), half(mixed));
}

half4 main(float2 frag) {
    float2 p = (frag - 0.5 * size) / size.y;
    float2 q = p + 0.10 * warp(p, time);
    q += 0.06 * warp(q * 1.6 + 3.1, time * 1.13);

    // The colours arrive unevenly across the screen, like ink, rather than as one fade.
    float front = 0.5 + 0.5 * sin(q.x * 2.7 + q.y * 1.9 + 0.7);
    float mixed = smoothstep(0.0, 1.0, clamp(blend * 1.6 - front * 0.6, 0.0, 1.0));

    half4 a = pick(turn(q, 0.40 + time * 0.021) * 0.46 + float2(0.05 * sin(time * 0.050), 0.04), mixed);
    half4 b = pick(turn(q, 2.30 - time * 0.017) * 0.62 + float2(-0.12, 0.09 * cos(time * 0.043)), mixed);
    half4 c = pick(turn(q, 4.10 + time * 0.013) * 0.34 + float2(0.14 * cos(time * 0.037), -0.10), mixed);

    float wb = smoothstep(-0.7, 0.9, sin(q.x * 1.9 - q.y * 1.3 + time * 0.11));
    float wc = smoothstep(-0.6, 1.0, sin(q.y * 2.2 + q.x * 0.8 - time * 0.09 + 1.7));
    half4 colour = mix(mix(a, b, half(0.65 * wb)), c, half(0.50 * wc));

    float fall = 1.0 - 0.26 * dot(p, p);
    float grain = fract(sin(dot(frag, float2(12.9898, 78.233))) * 43758.5453) - 0.5;
    return half4(colour.rgb * half(fall) + half(grain / 255.0), 1.0);
}
"""

/**
 * Before Android 13, and on low-memory televisions: the same texture drawn three
 * times as a coarse mesh whose vertices drift, each layer translucent over the
 * last. A few dozen quads, so it is cheap on anything that can play the music.
 */
private class MeshPainter : AmbientPainter {
    private val vertices = FloatArray((CELLS + 1) * (CELLS + 1) * 2)
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG)

    override fun paint(canvas: android.graphics.Canvas, w: Float, h: Float, from: Bitmap, to: Bitmap, blend: Float, time: Float) {
        LAYERS.forEach { layer ->
            place(layer, w, h, time)
            if (blend < 1f) draw(canvas, from, layer.alpha)
            draw(canvas, to, layer.alpha * blend)
        }
    }

    private fun draw(canvas: android.graphics.Canvas, bitmap: Bitmap, alpha: Float) {
        paint.alpha = (alpha * 255f + 0.5f).toInt().coerceIn(0, 255)
        canvas.drawBitmapMesh(bitmap, CELLS, CELLS, vertices, 0, null, 0, paint)
    }

    /** Large enough that, turned any way and pushed about, a layer's edge stays off the screen. */
    private fun place(layer: Layer, w: Float, h: Float, time: Float) {
        val angle = layer.angle + time * layer.spin
        val c = cos(angle)
        val s = sin(angle)
        val side = w * layer.scale
        val drift = w * 0.05f
        var i = 0
        for (row in 0..CELLS) for (col in 0..CELLS) {
            val u = col / CELLS.toFloat() - 0.5f
            val v = row / CELLS.toFloat() - 0.5f
            val x = u * side + drift * sin(v * 2f * PI.toFloat() * 0.9f + time * 0.29f + layer.angle)
            val y = v * side + drift * cos(u * 2f * PI.toFloat() * 0.8f - time * 0.23f + layer.angle)
            vertices[i++] = w / 2f + c * x - s * y
            vertices[i++] = h / 2f + s * x + c * y
        }
    }

    private class Layer(val scale: Float, val angle: Float, val spin: Float, val alpha: Float)

    private companion object {
        const val CELLS = 8
        val LAYERS = listOf(
            Layer(scale = 1.45f, angle = 0.4f, spin = 0.021f, alpha = 1f),
            Layer(scale = 1.75f, angle = 2.3f, spin = -0.017f, alpha = 0.5f),
            Layer(scale = 2.20f, angle = 4.1f, spin = 0.013f, alpha = 0.38f),
        )
    }
}
