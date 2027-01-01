package com.music.hellomusic.ui.lockscreen

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.ColorSpace
import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import android.util.Half
import androidx.annotation.RequiresApi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.music.hellomusic.data.settings.GlassLook
import com.music.hellomusic.ui.components.backdrop.backdrops.LayerBackdrop
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** The shader needs Android 13, and a driver that takes it; a plain blur stands in elsewhere. */
internal val liquidGlassDraws: Boolean by lazy {
    Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
        runCatching { RuntimeShader(SLAB_GLASS); RuntimeShader(GLYPH_GLASS) }.isSuccess
}

/** [glass] over what [backdrop] holds, in a rectangle with [corner]s. Read as it is drawn, so it can change each frame. */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
@Composable
internal fun Modifier.liquidGlassSlab(backdrop: LayerBackdrop, glass: () -> GlassLook, corner: Dp): Modifier =
    liquidGlass(backdrop, glass, corner, null, 1f)

/** [glass] over what [backdrop] holds, in the shape of [glyphs], drawn at [scale] times the clock's own size. */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
@Composable
internal fun Modifier.liquidGlassGlyphs(
    backdrop: LayerBackdrop,
    glass: () -> GlassLook,
    glyphs: GlyphField,
    scale: Float,
): Modifier = liquidGlass(backdrop, glass, 0.dp, glyphs, scale)

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
@Composable
private fun Modifier.liquidGlass(
    backdrop: LayerBackdrop,
    glass: () -> GlassLook,
    corner: Dp,
    glyphs: GlyphField?,
    scale: Float,
): Modifier {
    val pane = rememberGraphicsLayer()
    val shader = remember(glyphs != null) { RuntimeShader(if (glyphs != null) GLYPH_GLASS else SLAB_GLASS) }
    var place by remember { mutableStateOf<LayoutCoordinates?>(null, androidx.compose.runtime.neverEqualPolicy()) }
    return onGloballyPositioned { place = it }.drawBehind {
        val look = glass()
        val here = place?.takeIf { it.isAttached } ?: return@drawBehind
        val source = backdrop.layerCoordinates?.takeIf { it.isAttached } ?: return@drawBehind
        val at = source.localPositionOf(here, Offset.Zero)
        // The glass bends inwards, so only the blur reaches past the pane.
        val blur = look.blur.dp.toPx()
        val pad = ceil(blur * 2f + 2.dp.toPx())
        val whole = IntSize((size.width + pad * 2).roundToInt(), (size.height + pad * 2).roundToInt())
        pane.record(size = whole) {
            translate(pad - at.x, pad - at.y) { drawLayer(backdrop.graphicsLayer) }
        }
        shader.set(look, this, size, pad, corner, glyphs, scale)
        val bent = RenderEffect.createRuntimeShaderEffect(shader, "back")
        pane.renderEffect = RenderEffect.createChainEffect(
            bent,
            // Haze's and the adjuster's blurs are measured as a spread, Android's as a radius.
            RenderEffect.createBlurEffect(blur * BLUR_RADIUS, blur * BLUR_RADIUS, Shader.TileMode.CLAMP),
        ).asComposeRenderEffect()
        translate(-pad, -pad) { drawLayer(pane) }
    }
}

/** Sets this to draw [glass] on a pane [size] large, with [pad] of what is behind it all round. */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
internal fun RuntimeShader.set(
    glass: GlassLook,
    density: Density,
    size: Size,
    pad: Float,
    corner: Dp,
    glyphs: GlyphField?,
    scale: Float,
) = with(density) {
    // Lengths on the adjuster are pixels of a screen with 1.75 to the dp.
    val unit = this.density / 1.75f
    setFloatUniform("whole", (size.width + pad * 2).roundToInt().toFloat(), (size.height + pad * 2).roundToInt().toFloat())
    setFloatUniform("middle", pad + size.width / 2, pad + size.height / 2)
    setFloatUniform("unit", unit)
    setFloatUniform("reflection", glass.reflection)
    setFloatUniform("specular", glass.sheen)
    setFloatUniform("spread", glass.spread)
    setFloatUniform("rim", glass.rim)
    setFloatUniform("sat", glass.colour)
    setFloatUniform("tint", glass.tint)
    setFloatUniform(
        "tintColour",
        (glass.tintColour shr 16 and 0xFF) / 255f,
        (glass.tintColour shr 8 and 0xFF) / 255f,
        (glass.tintColour and 0xFF) / 255f,
    )
    setFloatUniform("solid", 1f - glass.transparency.coerceIn(0f, 1f))
    setFloatUniform("frost", glass.frost)
    setFloatUniform("adaptive", glass.adaptive)
    if (glyphs == null) {
        val half = Offset(size.width / 2, size.height / 2)
        setFloatUniform("halfSize", half.x, half.y)
        setFloatUniform("radius", min(corner.toPx(), min(half.x, half.y)))
        setFloatUniform("bezel", min(glass.bezel.dp.toPx(), min(half.x, half.y)))
        setFloatUniform("absorb", glass.darkening)
        setFloatUniform("refraction", glass.refraction.dp.toPx())
        setFloatUniform("dispersion", glass.fringe.dp.toPx())
    } else {
        // A stroke is narrow: a gentler bend, and no dark edge, or the
        // figures look raised instead of flat.
        setFloatUniform("halfSize", 170f * scale * unit, 62f * scale * unit)
        setFloatUniform("bezel", min(glass.bezel.dp.toPx(), 15f * scale * unit))
        setFloatUniform("absorb", 0f)
        setFloatUniform("refraction", glass.refraction.dp.toPx() * 0.22f)
        setFloatUniform("dispersion", glass.fringe.dp.toPx() * 0.4f)
        setFloatUniform("fieldAt", pad - GlyphField.MARGIN, pad - GlyphField.MARGIN)
        setFloatUniform("fieldSize", glyphs.width.toFloat(), glyphs.height.toFloat())
        setInputBuffer("field", glyphs.shader)
    }
}

/** Android's blur spreads 0.57735 of its radius; the adjuster's number is the spread itself. */
private const val BLUR_RADIUS = 1.732f

/**
 * How far each point of a line of glyphs is from the nearest edge, in pixels,
 * less than nothing inside: what the glass is shaped by.
 */
internal class GlyphField private constructor(private val bitmap: Bitmap) {
    val width = bitmap.width
    val height = bitmap.height

    @get:RequiresApi(Build.VERSION_CODES.TIRAMISU)
    val shader: BitmapShader by lazy {
        BitmapShader(bitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply { filterMode = BitmapShader.FILTER_MODE_LINEAR }
    }

    companion object {
        /** Room round the ink, so that its outermost edges are edges here too. */
        const val MARGIN = 4f

        /** The farthest distance kept; the shader undoes the scaling. */
        private const val REACH = 64f

        fun of(path: Path, size: IntSize): GlyphField {
            val margin = MARGIN.toInt()
            val w = size.width + margin * 2
            val h = size.height + margin * 2
            val mask = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            android.graphics.Canvas(mask).apply {
                translate(MARGIN, MARGIN)
                drawPath(path.asAndroidPath(), android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG))
            }
            val pixels = IntArray(w * h)
            mask.getPixels(pixels, 0, w, 0, 0, w, h)
            mask.recycle()
            val outside = FloatArray(w * h)
            val inside = FloatArray(w * h)
            for (i in pixels.indices) {
                val cover = (pixels[i] ushr 24) / 255f
                // A pixel the edge runs through says where in it the edge is.
                outside[i] = if (cover >= 1f) 0f else if (cover <= 0f) FAR else max(0f, 0.5f - cover).let { it * it }
                inside[i] = if (cover <= 0f) 0f else if (cover >= 1f) FAR else max(0f, cover - 0.5f).let { it * it }
            }
            nearest(outside, w, h)
            nearest(inside, w, h)
            val texels = ByteBuffer.allocateDirect(w * h * 8).order(ByteOrder.nativeOrder())
            val one = Half.toHalf(1f)
            for (i in outside.indices) {
                val d = (sqrt(outside[i]) - sqrt(inside[i])).coerceIn(-REACH, REACH)
                val v = Half.toHalf(d / (2 * REACH) + 0.5f)
                texels.putShort(v).putShort(v).putShort(v).putShort(one)
            }
            texels.rewind()
            val field = Bitmap.createBitmap(w, h, Bitmap.Config.RGBA_F16, true, ColorSpace.get(ColorSpace.Named.EXTENDED_SRGB))
            field.copyPixelsFromBuffer(texels)
            return GlyphField(field)
        }

        private const val FAR = 1e9f

        /** Squared distance to the nearest zero, in place (Felzenszwalb and Huttenlocher). */
        private fun nearest(grid: FloatArray, w: Int, h: Int) {
            val longest = max(w, h)
            val f = FloatArray(longest)
            val v = IntArray(longest)
            val z = FloatArray(longest + 1)
            fun line(start: Int, step: Int, n: Int) {
                for (i in 0 until n) f[i] = grid[start + i * step]
                var k = 0
                v[0] = 0
                z[0] = -FAR
                z[1] = FAR
                for (q in 1 until n) {
                    var s: Float
                    while (true) {
                        val r = v[k]
                        s = ((f[q] - f[r]) + (q - r).toFloat() * (q + r)) / (2f * (q - r))
                        if (s > z[k] || k == 0) break
                        k--
                    }
                    if (s > z[k]) k++
                    v[k] = q
                    z[k] = if (k == 0) -FAR else s
                    z[k + 1] = FAR
                }
                k = 0
                for (q in 0 until n) {
                    while (z[k + 1] < q) k++
                    val d = (q - v[k]).toFloat()
                    grid[start + q * step] = d * d + f[v[k]]
                }
            }
            for (x in 0 until w) line(x, w, h)
            for (y in 0 until h) line(y * w, 1, w)
        }
    }
}

// The glass of the lock screen adjuster page, kept to the same maths so that what
// is set there is what shows here. p is in pixels; one `unit` is one of its pixels.
private const val GLASS_HEAD = """
uniform shader back;
uniform float2 whole;
uniform float2 middle;
uniform float2 halfSize;
uniform float unit;
uniform float bezel;
uniform float absorb;
uniform float refraction;
uniform float dispersion;
uniform float reflection;
uniform float specular;
uniform float spread;
uniform float rim;
uniform float sat;
uniform float tint;
uniform float3 tintColour;
uniform float solid;
uniform float frost;
uniform float adaptive;
const float2 LIGHT = float2(-0.70711, -0.70711);
"""

private const val SLAB_SHAPE = """
uniform float radius;
float sd(float2 p) {
    float2 d = abs(p - middle) - halfSize + radius;
    return min(max(d.x, d.y), 0.0) + length(max(d, float2(0.0))) - radius;
}
float probe() { return 0.75; }
"""

private const val GLYPH_SHAPE = """
uniform shader field;
uniform float2 fieldAt;
uniform float2 fieldSize;
float sd(float2 p) {
    float2 g = p - fieldAt;
    float2 e = clamp(g, float2(0.5), fieldSize - 0.5);
    return (float(field.eval(e).r) - 0.5) * 128.0 + length(g - e);
}
float probe() { return 1.5; }
"""

private const val GLASS_BODY = """
float3 behind(float2 p) {
    float4 c = float4(back.eval(clamp(p, float2(0.5), whole - 0.5)));
    return c.rgb / max(c.a, 0.001);
}
float grain(float2 p) { return fract(sin(dot(floor(p), float2(12.9898, 78.233))) * 43758.5453); }
half4 main(float2 p) {
    float d = sd(p);
    float cover = clamp(0.5 - d, 0.0, 1.0);
    if (cover <= 0.0) return half4(0.0);
    float e = probe() * unit;
    float2 n = float2(sd(p + float2(e, 0.0)) - sd(p - float2(e, 0.0)), sd(p + float2(0.0, e)) - sd(p - float2(0.0, e)));
    n /= max(length(n), 0.001);
    float u = 1.0 - clamp(-d / bezel, 0.0, 1.0);
    float bend = u * u * (1.5 - 0.5 * u);
    float m = bend * refraction;
    float k = bend * dispersion;
    float2 from = p;
    if (frost > 0.0) from += (float2(grain(p), grain(p + 17.0)) - 0.5) * frost * 14.0 * unit;
    float3 g = float3(behind(from - n * (m - k)).r, behind(from - n * m).g, behind(from - n * (m + k)).b);
    g = max(mix(float3(dot(g, float3(0.2126, 0.7152, 0.0722))), g, sat), float3(0.0));
    g *= 1.0 - absorb * 0.33 * u * u;
    float light = dot(g, float3(0.2126, 0.7152, 0.0722));
    g *= 1.0 - adaptive * 0.5 * smoothstep(0.5, 0.95, light);
    g += adaptive * 0.2 * (1.0 - smoothstep(0.0, 0.4, light));
    g = mix(g, float3(1.0), frost * 0.28);
    g = mix(g, tintColour, tint);
    float face = dot(n, LIGHT);
    float q = dot((p - middle) / halfSize, LIGHT) / (abs(LIGHT.x) + abs(LIGHT.y)) * 0.5 + 0.5;
    float sheen = smoothstep(1.0 - spread, 1.05, q);
    float b1 = (q - 0.70) / (0.05 + 0.14 * spread);
    float b2 = (q - 0.30) / (0.03 + 0.05 * spread);
    float band = exp(-b1 * b1) * 0.45 + exp(-b2 * b2) * 0.16;
    float add = reflection * (0.34 * sheen + 0.14 * u * u * face * face) + specular * 0.24 * band;
    add += rim * smoothstep(-3.4, -1.0, d / unit) * (0.2 + 0.55 * face * face);
    g = clamp(g + (1.0 - g) * clamp(add, 0.0, 1.0), 0.0, 1.0);
    cover *= solid;
    return half4(half3(g * cover), half(cover));
}
"""

private const val SLAB_GLASS = GLASS_HEAD + SLAB_SHAPE + GLASS_BODY
private const val GLYPH_GLASS = GLASS_HEAD + GLYPH_SHAPE + GLASS_BODY
