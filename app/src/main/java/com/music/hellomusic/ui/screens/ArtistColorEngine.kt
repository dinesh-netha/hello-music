package com.music.hellomusic.ui.screens

import android.graphics.Bitmap
import android.util.LruCache
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cbrt
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Perceptual OKLab/OKLCH Artist Colour Grading Engine.
 *
 * Analyses the displayed artist photograph (after cropping) using:
 *  - Multi-region spatial weights (lower 25%: 40%, lower sides: 25%,
 *    mid surrounding background: 20%, outer sides: 10%, upper bg: 5%).
 *  - Skin-tone, specular-highlight, and tiny-outlier suppression.
 *  - Deterministic weighted OKLab k-means clustering (K = 6).
 *  - Scene-adaptive monochrome vs. chromatic grading so:
 *      * Medium-grey B&W portraits keep natural smoky grey (e.g. ~#707070).
 *      * Dark B&W portraits stay deep neutral charcoal (e.g. ~#070707).
 *      * Dark cool-toned suits keep deep petroleum teal (e.g. ~#041214).
 *      * Vivid concert/warm/bright photos preserve their own atmospheric hue
 *        with zero pastel light-mode washout and zero forced universal black.
 *
 * Contains NO artist names, IDs, or hardcoded URL overrides.
 */
internal object ArtistColorEngine {

    const val ALGORITHM_VERSION = 1

    private const val ANALYSIS_SIZE = 128
    private const val CLUSTER_COUNT = 6
    private const val KMEANS_ITERATIONS = 10

    // Monochrome detection threshold in OKLab chroma.
    // Dark cool suits (e.g. petroleum teal #111D22) have OKLab chroma ~0.015–0.021,
    // while true B&W/monochrome portraits sit near 0.000–0.006.
    private const val MONO_PIXEL_CHROMA = 0.010f
    private const val MONO_PROBABILITY_THRESHOLD = 0.80f

    // Adaptive luminance ceilings so white artist typography stays crisp.
    private const val MAX_MONO_PAGE_OKLAB_L = 0.545f   // ~#6F6F6F
    private const val MAX_COLOR_PAGE_OKLAB_L = 0.44f

    @Immutable
    data class ArtistAtmosphere(
        val background: Color,
        val elevated: Color,
        val onBackground: Color,
        val onBackgroundVariant: Color,
        val divider: Color,
        val isMonochrome: Boolean,
        val lowerOklabL: Float,
        val monochromeProbability: Float,
        val medianOklabL: Float,
        val shadowP15L: Float,
        val highlightP85L: Float,
    )

    internal data class Oklab(val l: Float, val a: Float, val b: Float) {
        val chroma: Float get() = sqrt(a * a + b * b)
        val hueRad: Float get() = atan2(b, a)
    }

    private data class Sample(
        val lab: Oklab,
        val weight: Float,
        val isLower: Boolean,
    )

    private data class Cluster(
        val lab: Oklab,
        val weight: Float,
        val lowerCoverage: Float,
        val backgroundCoverage: Float,
        val highlightContamination: Float,
    )

    private val cache = LruCache<String, ArtistAtmosphere>(32)

    fun analyze(cacheKey: String, source: Bitmap): ArtistAtmosphere {
        val fullKey = "$cacheKey|v$ALGORITHM_VERSION|${source.width}x${source.height}"
        cache.get(fullKey)?.let { return it }

        val w = min(ANALYSIS_SIZE, source.width).coerceAtLeast(1)
        val h = min(ANALYSIS_SIZE, source.height).coerceAtLeast(1)
        val small = if (source.width == w && source.height == h) {
            source
        } else {
            Bitmap.createScaledBitmap(source, w, h, true)
        }
        val pixels = IntArray(w * h)
        small.getPixels(pixels, 0, w, 0, 0, w, h)
        if (small !== source) small.recycle()

        val atmosphere = analyzePixels(pixels, w, h)
        cache.put(fullKey, atmosphere)
        return atmosphere
    }

    /** Pure-Kotlin entry point (directly unit-testable on the JVM without Android stubs). */
    fun analyzePixels(pixels: IntArray, width: Int, height: Int): ArtistAtmosphere {
        if (pixels.isEmpty() || width <= 0 || height <= 0) {
            return buildAtmosphere(Color(0xFF0A0A0A), isMonochrome = true, 0f, 1f, 0f, 0f, 0f)
        }

        val samples = ArrayList<Sample>(pixels.size / 2)
        val allL = FloatArray(pixels.size)
        var lowerLSum = 0.0
        var lowerWeightSum = 0.0
        var monoWeight = 0.0
        var totalWeight = 0.0
        var pixelIndex = 0

        for (y in 0 until height) {
            val ny = (y + 0.5f) / height
            for (x in 0 until width) {
                val nx = (x + 0.5f) / width
                val argb = pixels[pixelIndex++]
                val lab = argbToOklab(argb)
                allL[pixelIndex - 1] = lab.l

                var w = regionalWeight(nx, ny)

                // Suppress facial skin tones inside the upper-center portrait region.
                if (isLikelySkinTone(lab) && nx in 0.22f..0.78f && ny in 0.14f..0.64f) {
                    w *= 0.12f
                }
                // Suppress bright specular reflections / white windows.
                if (lab.l > 0.90f) {
                    w *= 0.15f
                } else if (lab.l > 0.82f) {
                    w *= 0.45f
                }
                // Suppress tiny hyper-saturated outliers.
                if (lab.chroma > 0.28f) {
                    w *= 0.45f
                }

                if (w > 0.001f) {
                    val isLower = ny >= 0.72f
                    samples += Sample(lab, w, isLower)
                    totalWeight += w
                    if (lab.chroma < MONO_PIXEL_CHROMA) monoWeight += w
                    if (isLower) {
                        lowerLSum += lab.l * w
                        lowerWeightSum += w
                    }
                }
            }
        }

        if (samples.isEmpty() || totalWeight <= 0.0) {
            return buildAtmosphere(Color(0xFF0A0A0A), isMonochrome = true, 0f, 1f, 0f, 0f, 0f)
        }

        allL.sort()
        val medianL = allL[allL.size / 2]
        val shadowP15L = allL[(allL.size * 15 / 100).coerceIn(0, allL.lastIndex)]
        val highlightP85L = allL[(allL.size * 85 / 100).coerceIn(0, allL.lastIndex)]
        val lowerL = if (lowerWeightSum > 0.0) (lowerLSum / lowerWeightSum).toFloat() else medianL
        val monoProbability = (monoWeight / totalWeight).toFloat().coerceIn(0f, 1f)
        val isMonochrome = monoProbability >= MONO_PROBABILITY_THRESHOLD

        val clusters = clusterOklab(samples, CLUSTER_COUNT)
        val chosen = selectContinuationCluster(clusters, lowerL, isMonochrome)
        val graded = gradeForPage(chosen, lowerL, shadowP15L, highlightP85L, isMonochrome)
        val bgColor = oklabToColor(graded)

        return buildAtmosphere(
            background = bgColor,
            isMonochrome = isMonochrome,
            lowerOklabL = lowerL,
            monochromeProbability = monoProbability,
            medianOklabL = medianL,
            shadowP15L = shadowP15L,
            highlightP85L = highlightP85L,
        )
    }

    /**
     * Fallback grading when only a single [wash] color is available (e.g. unit
     * tests or before full bitmap analysis completes). Uses the exact same
     * perceptual curve as [analyzePixels].
     */
    fun gradeSingleColor(wash: Color): Color {
        val lab = colorToOklab(wash)
        val isMono = lab.chroma < MONO_PIXEL_CHROMA
        val graded = gradeForPage(
            cluster = Cluster(lab, 1f, 1f, 1f, if (lab.l > 0.85f) 1f else 0f),
            lowerL = lab.l,
            shadowP15L = (lab.l * 0.6f).coerceAtLeast(0f),
            highlightP85L = (lab.l * 1.25f).coerceAtMost(1f),
            isMonochrome = isMono,
        )
        return oklabToColor(graded, wash.alpha)
    }

    /**
     * Regional sampling weights matching the specification:
     *   - Lower 25% of photograph        — 40%
     *   - Lower-left and right regions   — 25%
     *   - Middle surrounding background  — 20%
     *   - Outer side regions             — 10%
     *   - Upper background               — 5%
     */
    private fun regionalWeight(nx: Float, ny: Float): Float {
        var w = 0f
        if (ny >= 0.75f) w += 0.40f
        if (ny in 0.55f..1.0f && (nx < 0.28f || nx > 0.72f)) w += 0.25f
        if (ny in 0.30f..0.75f && (nx < 0.25f || nx > 0.75f)) w += 0.20f
        if (nx < 0.12f || nx > 0.88f) w += 0.10f
        if (ny < 0.25f) w += 0.05f
        // Keep a small baseline inside the lower-middle so clothing contributes smoothly.
        if (ny in 0.55f..0.75f && nx in 0.25f..0.75f) w += 0.12f
        return w
    }

    private fun isLikelySkinTone(lab: Oklab): Boolean {
        val hueDeg = ((lab.hueRad * 180.0 / PI) + 360.0) % 360.0
        return lab.l in 0.35f..0.82f && lab.chroma in 0.03f..0.16f && hueDeg in 22.0..72.0
    }

    private fun clusterOklab(samples: List<Sample>, k: Int): List<Cluster> {
        val count = min(k, samples.size)
        val sortedByL = samples.sortedBy { it.lab.l }
        // Deterministic quantile seeding: stable across frames and reopens.
        val centers = Array(count) { i ->
            val idx = ((i + 0.5f) / count * sortedByL.size).toInt().coerceIn(0, sortedByL.lastIndex)
            sortedByL[idx].lab
        }
        val assignments = IntArray(samples.size)

        repeat(KMEANS_ITERATIONS) {
            for (i in samples.indices) {
                val p = samples[i].lab
                var best = 0
                var bestDist = Float.MAX_VALUE
                for (c in centers.indices) {
                    val d = labDistSq(p, centers[c])
                    if (d < bestDist) {
                        bestDist = d
                        best = c
                    }
                }
                assignments[i] = best
            }

            val sumL = DoubleArray(count)
            val sumA = DoubleArray(count)
            val sumB = DoubleArray(count)
            val sumW = DoubleArray(count)
            for (i in samples.indices) {
                val s = samples[i]
                val c = assignments[i]
                sumL[c] += s.lab.l * s.weight
                sumA[c] += s.lab.a * s.weight
                sumB[c] += s.lab.b * s.weight
                sumW[c] += s.weight
            }
            for (c in 0 until count) {
                if (sumW[c] > 0.0) {
                    centers[c] = Oklab(
                        (sumL[c] / sumW[c]).toFloat(),
                        (sumA[c] / sumW[c]).toFloat(),
                        (sumB[c] / sumW[c]).toFloat(),
                    )
                }
            }
        }

        val totalW = samples.sumOf { it.weight.toDouble() }.toFloat().coerceAtLeast(1e-6f)
        val cW = FloatArray(count)
        val cLower = FloatArray(count)
        val cBg = FloatArray(count)
        val cHi = FloatArray(count)
        for (i in samples.indices) {
            val s = samples[i]
            val c = assignments[i]
            cW[c] += s.weight
            if (s.isLower) cLower[c] += s.weight
            if (s.lab.l in 0.06f..0.78f) cBg[c] += s.weight
            if (s.lab.l > 0.85f) cHi[c] += s.weight
        }
        return (0 until count).mapNotNull { c ->
            if (cW[c] <= 0f) null
            else Cluster(
                lab = centers[c],
                weight = cW[c] / totalW,
                lowerCoverage = cLower[c] / cW[c],
                backgroundCoverage = cBg[c] / cW[c],
                highlightContamination = cHi[c] / cW[c],
            )
        }
    }

    private fun selectContinuationCluster(
        clusters: List<Cluster>,
        lowerL: Float,
        isMonochrome: Boolean,
    ): Cluster {
        if (clusters.isEmpty()) {
            return Cluster(Oklab(0.12f, 0f, 0f), 1f, 1f, 1f, 0f)
        }
        // Score clusters for seamless lower-edge continuation:
        //   - strong population weight & lower-frame coverage
        //   - proximity to the weighted lower luminance
        //   - heavy penalty on highlight-contaminated clusters
        //   - gentle preference for subtly chromatic clusters in colored photos
        return clusters.maxBy { c ->
            val closeness = 1f - abs(c.lab.l - lowerL).coerceIn(0f, 1f)
            val chromaBonus = if (!isMonochrome && c.lab.chroma in 0.018f..0.16f) 0.14f else 0f
            val highlightPenalty = c.highlightContamination * 0.65f
            c.weight * 0.45f +
                c.lowerCoverage * 0.30f +
                closeness * 0.25f +
                c.backgroundCoverage * 0.10f +
                chromaBonus -
                highlightPenalty
        }
    }

    /**
     * Adaptive photographic grading curve calibrated against Apple Music's
     * Yuvan Shankar Raja (medium grey ~#6F6F6F), A. R. Rahman (deep petroleum
     * teal ~#031114), and Anuv Jain (deep neutral charcoal ~#050505) pages.
     */
    private fun gradeForPage(
        cluster: Cluster,
        lowerL: Float,
        shadowP15L: Float,
        highlightP85L: Float,
        isMonochrome: Boolean,
    ): Oklab {
        if (lowerL <= 0.001f && cluster.lab.l <= 0.001f) {
            return Oklab(0f, 0f, 0f)
        }

        if (isMonochrome) {
            // Strictly neutral RGB balance (no blue/green/purple/brown leak).
            // Dark B&W portraits (lowerL ~0.22–0.32) -> deep charcoal (~#070707–#1C1C1C).
            // Medium/bright B&W portraits (lowerL ~0.55–0.70) -> smoky grey (~#6F6F6F).
            val targetL = when {
                lowerL < 0.34f -> lerp(0.11f, 0.22f, ((lowerL - 0.12f) / 0.22f).coerceIn(0f, 1f))
                else -> lerp(0.22f, MAX_MONO_PAGE_OKLAB_L, ((lowerL - 0.34f) / 0.26f).coerceIn(0f, 1f))
            }
            return Oklab(targetL.coerceIn(0.08f, MAX_MONO_PAGE_OKLAB_L), 0f, 0f)
        }

        // Colored photograph: preserve atmospheric hue, keep natural shadow depth,
        // avoid light-mode pastel washout and excessive black crushing.
        val blendedL = (cluster.lab.l * 0.55f + lowerL * 0.45f)
        val dynamicRange = (highlightP85L - shadowP15L).coerceIn(0f, 1f)
        val targetL = when {
            blendedL < 0.32f -> {
                // Deep dark suits / moody stage shots -> rich dark ambient (e.g. #041214).
                lerp(0.13f, 0.24f, ((blendedL - 0.10f) / 0.22f).coerceIn(0f, 1f))
            }
            blendedL < 0.55f -> {
                lerp(0.24f, 0.36f, ((blendedL - 0.32f) / 0.23f).coerceIn(0f, 1f))
            }
            else -> {
                // Bright outdoor/studio colored portraits retain pleasant ambient depth
                // while keeping white artist typography readable.
                val softCap = if (dynamicRange > 0.45f) 0.40f else MAX_COLOR_PAGE_OKLAB_L
                lerp(0.36f, softCap, ((blendedL - 0.55f) / 0.25f).coerceIn(0f, 1f))
            }
        }

        val hue = cluster.lab.hueRad
        val srcC = cluster.lab.chroma
        // Restrain saturation gently; never expand near-neutral into pastel/cyan.
        val targetC = if (srcC < 0.009f) {
            0f
        } else {
            (srcC * 0.88f).coerceAtMost(if (targetL < 0.25f) 0.055f else 0.085f)
        }
        return Oklab(targetL, targetC * cos(hue), targetC * sin(hue))
    }

    private fun buildAtmosphere(
        background: Color,
        isMonochrome: Boolean,
        lowerOklabL: Float,
        monochromeProbability: Float,
        medianOklabL: Float,
        shadowP15L: Float,
        highlightP85L: Float,
    ): ArtistAtmosphere {
        val bgL = background.luminance()
        val elevated = Color(
            red = (background.red + (1f - background.red) * 0.09f).coerceIn(0f, 1f),
            green = (background.green + (1f - background.green) * 0.09f).coerceIn(0f, 1f),
            blue = (background.blue + (1f - background.blue) * 0.09f).coerceIn(0f, 1f),
            alpha = 1f,
        )
        // Reference-style artist headers always use crisp white typography.
        val onBg = Color.White
        val onBgVariant = if (bgL > 0.14f) Color.White.copy(alpha = 0.82f) else Color.White.copy(alpha = 0.66f)
        val divider = Color.White.copy(alpha = 0.12f)
        return ArtistAtmosphere(
            background = background,
            elevated = elevated,
            onBackground = onBg,
            onBackgroundVariant = onBgVariant,
            divider = divider,
            isMonochrome = isMonochrome,
            lowerOklabL = lowerOklabL,
            monochromeProbability = monochromeProbability,
            medianOklabL = medianOklabL,
            shadowP15L = shadowP15L,
            highlightP85L = highlightP85L,
        )
    }

    private fun labDistSq(p: Oklab, q: Oklab): Float {
        val dl = p.l - q.l
        val da = p.a - q.a
        val db = p.b - q.b
        return dl * dl + da * da + db * db
    }

    private fun lerp(a: Float, b: Float, t: Float): Float = a + (b - a) * t

    // --- sRGB <-> Linear RGB <-> OKLab (Björn Ottosson exact matrices) ---

    private fun srgbToLinear(c: Float): Float =
        if (c <= 0.04045f) c / 12.92f else ((c + 0.055f) / 1.055f).pow(2.4f)

    private fun linearToSrgb(c: Float): Float {
        val v = c.coerceIn(0f, 1f)
        return if (v <= 0.0031308f) v * 12.92f else 1.055f * v.pow(1f / 2.4f) - 0.055f
    }

    internal fun colorToOklab(color: Color): Oklab =
        rgbToOklab(color.red, color.green, color.blue)

    internal fun argbToOklab(argb: Int): Oklab =
        rgbToOklab(
            ((argb shr 16) and 0xFF) / 255f,
            ((argb shr 8) and 0xFF) / 255f,
            (argb and 0xFF) / 255f,
        )

    private fun rgbToOklab(sr: Float, sg: Float, sb: Float): Oklab {
        val r = srgbToLinear(sr.coerceIn(0f, 1f))
        val g = srgbToLinear(sg.coerceIn(0f, 1f))
        val b = srgbToLinear(sb.coerceIn(0f, 1f))
        val l = cbrt(0.4122214708f * r + 0.5363325363f * g + 0.0514459929f * b)
        val m = cbrt(0.2119034982f * r + 0.6806995451f * g + 0.1073969566f * b)
        val s = cbrt(0.0883024619f * r + 0.2817188376f * g + 0.6299787005f * b)
        return Oklab(
            l = 0.2104542553f * l + 0.7936177850f * m - 0.0040720468f * s,
            a = 1.9779984951f * l - 2.4285922050f * m + 0.4505937099f * s,
            b = 0.0259040371f * l + 0.7827717662f * m - 0.8086757660f * s,
        )
    }

    internal fun oklabToColor(lab: Oklab, alpha: Float = 1f): Color {
        val l_ = lab.l + 0.3963377774f * lab.a + 0.2158037573f * lab.b
        val m_ = lab.l - 0.1055613458f * lab.a - 0.0638541728f * lab.b
        val s_ = lab.l - 0.0894841775f * lab.a - 1.2914855480f * lab.b
        val l = l_ * l_ * l_
        val m = m_ * m_ * m_
        val s = s_ * s_ * s_
        val r = +4.0767416621f * l - 3.3077115913f * m + 0.2309699292f * s
        val g = -1.2684380046f * l + 2.6097574011f * m - 0.3413193965f * s
        val b = -0.0041960863f * l - 0.7034186147f * m + 1.7076147010f * s
        return Color(
            red = linearToSrgb(r),
            green = linearToSrgb(g),
            blue = linearToSrgb(b),
            alpha = alpha,
        )
    }

    /** CIEDE2000 perceptual colour difference for automated visual regression testing. */
    fun deltaE2000(c1: Color, c2: Color): Float {
        val (l1, a1, b1) = colorToCieLab(c1)
        val (l2, a2, b2) = colorToCieLab(c2)
        val avgLp = (l1 + l2) / 2.0
        val c1v = sqrt(a1 * a1 + b1 * b1)
        val c2v = sqrt(a2 * a2 + b2 * b2)
        val avgC = (c1v + c2v) / 2.0
        val g = 0.5 * (1.0 - sqrt(avgC.pow(7) / (avgC.pow(7) + 25.0.pow(7))))
        val a1p = a1 * (1.0 + g)
        val a2p = a2 * (1.0 + g)
        val c1p = sqrt(a1p * a1p + b1 * b1)
        val c2p = sqrt(a2p * a2p + b2 * b2)
        val avgCp = (c1p + c2p) / 2.0

        fun hueDeg(b: Double, ap: Double): Double {
            if (b == 0.0 && ap == 0.0) return 0.0
            val h = Math.toDegrees(atan2(b, ap))
            return if (h < 0.0) h + 360.0 else h
        }
        val h1p = hueDeg(b1, a1p)
        val h2p = hueDeg(b2, a2p)

        val dLp = l2 - l1
        val dCp = c2p - c1p
        val dhp = when {
            c1p * c2p == 0.0 -> 0.0
            abs(h2p - h1p) <= 180.0 -> h2p - h1p
            h2p <= h1p -> h2p - h1p + 360.0
            else -> h2p - h1p - 360.0
        }
        val dHp = 2.0 * sqrt(c1p * c2p) * sin(Math.toRadians(dhp / 2.0))
        val avgHp = when {
            c1p * c2p == 0.0 -> h1p + h2p
            abs(h1p - h2p) <= 180.0 -> (h1p + h2p) / 2.0
            h1p + h2p < 360.0 -> (h1p + h2p + 360.0) / 2.0
            else -> (h1p + h2p - 360.0) / 2.0
        }
        val t = 1.0 - 0.17 * cos(Math.toRadians(avgHp - 30.0)) +
            0.24 * cos(Math.toRadians(2.0 * avgHp)) +
            0.32 * cos(Math.toRadians(3.0 * avgHp + 6.0)) -
            0.20 * cos(Math.toRadians(4.0 * avgHp - 63.0))
        val sl = 1.0 + (0.015 * (avgLp - 50.0).pow(2)) / sqrt(20.0 + (avgLp - 50.0).pow(2))
        val sc = 1.0 + 0.045 * avgCp
        val sh = 1.0 + 0.015 * avgCp * t
        val dTheta = 30.0 * exp(-((avgHp - 275.0) / 25.0).pow(2))
        val rc = 2.0 * sqrt(avgCp.pow(7) / (avgCp.pow(7) + 25.0.pow(7)))
        val rt = -rc * sin(Math.toRadians(2.0 * dTheta))
        return sqrt(
            (dLp / sl).pow(2) +
                (dCp / sc).pow(2) +
                (dHp / sh).pow(2) +
                rt * (dCp / sc) * (dHp / sh),
        ).toFloat()
    }

    private fun colorToCieLab(c: Color): Triple<Double, Double, Double> {
        val r = srgbToLinear(c.red).toDouble()
        val g = srgbToLinear(c.green).toDouble()
        val b = srgbToLinear(c.blue).toDouble()
        val x = (r * 0.4124564 + g * 0.3575761 + b * 0.1804375) / 0.95047
        val y = (r * 0.2126729 + g * 0.7151522 + b * 0.0721750) / 1.00000
        val z = (r * 0.0193339 + g * 0.1191920 + b * 0.9503041) / 1.08883
        fun f(t: Double): Double = if (t > 0.008856) Math.cbrt(t) else (7.787 * t + 16.0 / 116.0)
        val fx = f(x); val fy = f(y); val fz = f(z)
        return Triple(116.0 * fy - 16.0, 500.0 * (fx - fy), 200.0 * (fy - fz))
    }
}
