package com.music.hellomusic.ui.tv

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import coil3.asImage
import coil3.decode.DataSource
import coil3.intercept.Interceptor
import coil3.request.ImageResult
import coil3.request.SuccessResult
import coil3.size.pxOrElse
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

/** Original covers, drawn here: `https://art.test/<shape>/<n>`, where shape is cover, wide or mono. */
internal fun cover(n: Int) = "https://art.test/cover/$n"
internal fun wide(n: Int) = "https://art.test/wide/$n"
internal fun mono(n: Int) = "https://art.test/mono/$n"

/** Answers every image request with a drawn cover, so no test touches the network. */
internal class TestCovers : Interceptor {
    private val drawn = ConcurrentHashMap<String, Bitmap>()

    override suspend fun intercept(chain: Interceptor.Chain): ImageResult {
        val url = chain.request.data.toString()
        val parts = url.substringAfter("art.test/").split('/', '=', '?')
        val wide = parts[0] == "wide"
        val px = chain.size.width.pxOrElse { 544 }.coerceIn(16, 1200)
        val h = if (wide) px * 9 / 16 else px
        val seed = parts.getOrNull(1)?.toIntOrNull() ?: 0
        val bitmap = drawn.getOrPut("${parts[0]}/$seed@$px") { paint(px, h, seed, parts[0] == "mono") }
        // Handed out as a copy: the app may recycle or read what it asked for.
        return SuccessResult(
            image = bitmap.copy(Bitmap.Config.ARGB_8888, false).asImage(),
            request = chain.request,
            dataSource = DataSource.MEMORY,
        )
    }

    private fun paint(w: Int, h: Int, seed: Int, mono: Boolean): Bitmap {
        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val random = Random(seed * 7919 + 13)
        val hue = (seed * 47 + 200) % 360f
        fun tone(shift: Float, saturation: Float, value: Float) =
            Color.HSVToColor(floatArrayOf((hue + shift + 360f) % 360f, if (mono) 0f else saturation, value))
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val fw = w.toFloat()
        val fh = h.toFloat()
        paint.shader = LinearGradient(0f, 0f, fw * 0.4f, fh, tone(0f, 0.62f, 0.86f), tone(38f, 0.78f, 0.30f), Shader.TileMode.CLAMP)
        canvas.drawRect(0f, 0f, fw, fh, paint)
        val s = min(fw, fh)
        when (seed % 5) {
            0 -> { // sun over ridges
                paint.shader = RadialGradient(fw * 0.62f, fh * 0.36f, s * 0.3f, tone(60f, 0.25f, 1f), tone(30f, 0.7f, 0.95f), Shader.TileMode.CLAMP)
                canvas.drawCircle(fw * 0.62f, fh * 0.36f, s * 0.2f, paint)
                repeat(4) { ridge ->
                    paint.shader = null
                    paint.color = tone(ridge * 14f, 0.7f, 0.55f - ridge * 0.12f)
                    val path = Path().apply {
                        moveTo(0f, fh)
                        val base = fh * (0.52f + ridge * 0.12f)
                        for (i in 0..40) lineTo(fw * i / 40f, base + sin(i * 0.32f + ridge * 1.7f + seed) * fh * 0.05f)
                        lineTo(fw, fh)
                        close()
                    }
                    canvas.drawPath(path, paint)
                }
            }
            1 -> repeat(7) { ring -> // rings
                paint.shader = null
                paint.color = tone(ring * 24f, 0.72f, 0.95f - ring * 0.09f)
                canvas.drawCircle(fw * 0.5f, fh * 0.52f, s * (0.44f - ring * 0.06f), paint)
            }
            2 -> repeat(9) { // paper shapes
                paint.shader = null
                paint.color = tone(random.nextFloat() * 90f - 20f, 0.55f + random.nextFloat() * 0.3f, 0.45f + random.nextFloat() * 0.5f)
                val cx = random.nextFloat() * fw
                val cy = random.nextFloat() * fh
                val r = s * (0.12f + random.nextFloat() * 0.2f)
                val path = Path()
                for (i in 0 until 5) {
                    val a = i * 1.2566f + random.nextFloat() * 0.5f
                    if (i == 0) path.moveTo(cx + cos(a) * r, cy + sin(a) * r) else path.lineTo(cx + cos(a) * r, cy + sin(a) * r)
                }
                path.close()
                canvas.drawPath(path, paint)
            }
            3 -> repeat(12) { bar -> // bars
                paint.shader = null
                paint.color = tone(bar * 9f, 0.66f, 0.98f - bar * 0.05f)
                val top = fh * (0.5f - 0.32f * sin(bar * 0.5f + seed).let { it * it })
                canvas.drawRect(fw * (0.08f + bar * 0.071f), top, fw * (0.125f + bar * 0.071f), fh * 0.86f, paint)
            }
            else -> { // a figure in light
                paint.shader = RadialGradient(fw * 0.4f, fh * 0.3f, s * 0.7f, tone(20f, 0.35f, 1f), tone(10f, 0.8f, 0.2f), Shader.TileMode.CLAMP)
                canvas.drawRect(0f, 0f, fw, fh, paint)
                paint.shader = null
                paint.color = tone(200f, 0.6f, 0.16f)
                canvas.drawCircle(fw * 0.52f, fh * 0.42f, s * 0.14f, paint)
                canvas.drawOval(fw * 0.5f - s * 0.3f, fh * 0.6f, fw * 0.5f + s * 0.34f, fh * 1.4f, paint)
            }
        }
        return bitmap
    }
}
