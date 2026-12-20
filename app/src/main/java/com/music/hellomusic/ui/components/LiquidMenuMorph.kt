package com.music.hellomusic.ui.components

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sign

/*
 * The liquid button-to-menu morph every ⋮ and ⋯ plays (see [IosMenuPopover]).
 *
 * The button IS the menu: one glass drop leaves the dots, stretched by its own
 * speed and joined to them by a thin neck, snaps free, and fills out into the
 * panel. Its energy peaks once, at [PEAK_AT_MS] — the drop at its fullest, the
 * far edge thrown out like jelly, light running round the rim, a ring leaving
 * through the page, and the clock itself slowed for a beat — then recoils and
 * is still by about half a second.
 *
 * Every property is its own spring, integrated here in 1ms steps so the motion
 * is the same at 60, 90 or 120Hz and can be turned round at any moment from
 * where it is and how fast it is going. Nothing is keyframed but the content's
 * fade and focus.
 */

/** Real time of the peak, from the first frame of the opening. */
private const val PEAK_AT_MS = 160f
private const val PEAK_RISE_MS = 42f
private const val PEAK_FALL_MS = 95f
/** How much the clock slows at the peak, at full strength. */
private const val PEAK_HANG = 0.42f
/** How much larger the whole drop is at the peak. */
private const val PEAK_SWELL = 0.045f

/** Springs: stiffness, damping, for a mass of one. */
private const val TRAVEL_K = 730f
private const val TRAVEL_D = 26f
private const val SIDE_K = 440f
private const val SIDE_D = 35f
private const val WIDTH_K = 440f
private const val WIDTH_D = 35f
private const val HEIGHT_K = 1440f
private const val HEIGHT_D = 89f
private const val SHAPE_K = 420f
private const val SHAPE_D = 38f
private const val CONTENT_K = 300f
private const val CONTENT_D = 30f
private const val JELLY_K = 1150f
private const val JELLY_D = 21f
private const val RETRACT_K = 900f
private const val RETRACT_D = 58f

/** The share of the final width at which the drop starts squaring its corners. */
private const val SHAPE_STARTS_AT = 0.66f
/** The content's size as it first shows through the drop. */
private const val CONTENT_START_SCALE = 1.15f
/** The longest the drop is drawn out by its speed, as a share of its length. */
private const val MAX_STRETCH = 0.2f

private const val DOTS_FADE_MS = 35f
private const val NECK_THINS_MS = 28f
private const val NECK_SNAPS_MS = 78f
private const val BEAD_GONE_MS = 120f
private const val CONTENT_IN_AT_MS = 50f
private const val CONTENT_IN_MS = 70f
private const val CONTENT_FOCUS_FROM_MS = 65f
private const val CONTENT_FOCUS_TO_MS = 220f
private const val RIM_LIGHT_FROM_MS = 50f
private const val RIM_LIGHT_TO_MS = 420f
private const val RIM_LIGHT_SWEEP_DEG = 230f
private const val RIPPLE_AT_MS = 84f
private const val RIPPLE_MS = 120f
private const val RIPPLE_DP_PER_S = 780f
private const val LEAVE_MS = 105f
/** The real time past which an opening counts as over, whatever is still moving. */
private const val STILL_BY_MS = 900f

/** One property's spring. */
private class MorphSpring(var stiffness: Float, var damping: Float) {
    var value = 0f
    var velocity = 0f
    var target = 0f

    fun step(dt: Float, force: Float = 0f): Float {
        val accel = -stiffness * (value - target) - damping * velocity + force
        velocity += accel * dt
        value += velocity * dt
        return accel
    }

    fun snap(to: Float) {
        value = to
        velocity = 0f
        target = to
    }

    fun tune(k: Float, d: Float) {
        stiffness = k
        damping = d
    }

    fun resting(tolerance: Float) = abs(value - target) < tolerance && abs(velocity) < tolerance * 10f
}

/** How the morph is tuned: Settings › Appearance › Menu animation. */
data class MenuMorphTuning(
    /** False plays the morph without its peak: no hang, swell, jelly, light or ripple. */
    val peak: Boolean = true,
    /** 1, 0.75 or 0.5: the whole morph slowed to watch it. */
    val speed: Float = 1f,
    /** 0 to 1.5: how hard the peak lands. */
    val peakStrength: Float = 1f,
)

internal class LiquidMenuMorph(private val density: Float) {

    enum class Phase { Closed, Opening, Open, Retracting, Leaving }

    var phase = Phase.Closed
        private set

    /** Bumped every frame the morph moves: read it to redraw with it. */
    var frame by mutableIntStateOf(0)
        private set

    var tuning = MenuMorphTuning()

    // Geometry, set by the layout each pass.
    private var panelW = 0f
    private var panelH = 0f
    /** The button's centre, measured from the panel's centre. */
    private var button = Offset.Zero
    private var buttonSize = 0f
    private val cornerPx get() = 26f * density

    /** Real milliseconds since this opening began. */
    private var t = 0f
    /** Whether this opening plays the build-up and peak: not one turned back from a close. */
    private var fresh = false
    private var leaveT = 0f

    private val x = MorphSpring(SIDE_K, SIDE_D)
    private val y = MorphSpring(TRAVEL_K, TRAVEL_D)
    private val w = MorphSpring(WIDTH_K, WIDTH_D)
    private val h = MorphSpring(HEIGHT_K, HEIGHT_D)
    private val shape = MorphSpring(SHAPE_K, SHAPE_D)
    private val content = MorphSpring(CONTENT_K, CONTENT_D)
    private val jelly = MorphSpring(JELLY_K, JELLY_D)

    fun setGeometry(panelWidth: Float, panelHeight: Float, buttonCenter: Offset, buttonDiameter: Float) {
        panelW = panelWidth
        panelH = panelHeight
        button = buttonCenter
        buttonSize = buttonDiameter
    }

    val moving get() = phase == Phase.Opening || phase == Phase.Retracting || phase == Phase.Leaving

    /** +1 when the drop travels down the screen, -1 up. */
    private val direction get() = if (button.y <= 0f) 1f else -1f

    fun open() {
        if (phase == Phase.Retracting) {
            // Turned back mid-close: from where it is, with no second peak.
            fresh = false
            t = STILL_BY_MS
        } else {
            fresh = true
            t = 0f
            x.snap(button.x)
            y.snap(button.y)
            w.snap(0f)
            h.snap(0f)
            shape.snap(0f)
            content.snap(CONTENT_START_SCALE)
            jelly.snap(0f)
        }
        x.tune(SIDE_K, SIDE_D)
        y.tune(TRAVEL_K, TRAVEL_D)
        w.tune(WIDTH_K, WIDTH_D)
        h.tune(HEIGHT_K, HEIGHT_D)
        shape.tune(SHAPE_K, SHAPE_D)
        content.tune(CONTENT_K, CONTENT_D)
        x.target = 0f
        y.target = 0f
        w.target = 1f
        h.target = 1f
        content.target = 1f
        if (!fresh) shape.target = 1f
        phase = Phase.Opening
        frame++
    }

    /** Back into the button: an outside tap, back or Escape. No peak. */
    fun retract() {
        if (phase == Phase.Closed) return
        if (phase == Phase.Leaving) return
        listOf(x, y, w, h, shape, content, jelly).forEach { it.tune(RETRACT_K, RETRACT_D) }
        x.target = button.x
        y.target = button.y
        w.target = 0f
        h.target = 0f
        shape.target = 0f
        content.target = CONTENT_START_SCALE
        jelly.target = 0f
        phase = Phase.Retracting
        frame++
    }

    /** An item was picked: the panel lifts away, blurs and is gone. */
    fun leave() {
        if (phase == Phase.Closed) return
        leaveT = 0f
        phase = Phase.Leaving
        frame++
    }

    fun finish() {
        phase = Phase.Closed
        frame++
    }

    // ---- The clock -------------------------------------------------------

    private fun envelope(ms: Float): Float {
        if (!fresh || !tuning.peak) return 0f
        val e = if (ms < PEAK_AT_MS) smooth((ms - (PEAK_AT_MS - PEAK_RISE_MS)) / PEAK_RISE_MS)
        else 1f - smooth((ms - PEAK_AT_MS) / PEAK_FALL_MS)
        return e * tuning.peakStrength
    }

    /** Moves the morph on by [realMs] of wall time. */
    fun advance(realMs: Float) {
        if (!moving) return
        val ms = min(realMs, 64f) * tuning.speed
        var left = ms
        while (left > 0f) {
            val step = min(1f, left)
            left -= step
            stepOnce(step)
            if (!moving) break
        }
        frame++
    }

    private fun stepOnce(realMs: Float) {
        when (phase) {
            Phase.Leaving -> {
                leaveT += realMs
                if (leaveT >= LEAVE_MS) phase = Phase.Closed
                return
            }
            else -> Unit
        }
        val env = envelope(t)
        // Hang time: the whole clock slows at the apex.
        val dt = realMs / 1000f * (1f - PEAK_HANG * min(env, 1.2f))
        t += realMs

        val dir = direction
        x.step(dt)
        val accelY = y.step(dt)
        w.step(dt)
        h.step(dt)
        content.step(dt)
        if (phase == Phase.Opening && shape.target == 0f && w.value >= SHAPE_STARTS_AT) shape.target = 1f
        shape.step(dt)
        // The far edge is thrown on as the body is braked, its own spring
        // taking the swing out — measured against the travel, so a short trip
        // and a long one bulge alike.
        val travel = max(abs(button.y), 24f * density)
        val braking = if (phase == Phase.Opening && fresh && tuning.peak) {
            max(0f, -accelY * dir / travel) * 66f * density * tuning.peakStrength
        } else 0f
        jelly.step(dt, braking)

        when (phase) {
            Phase.Opening -> {
                val settled = t > 480f &&
                    x.resting(0.5f) && y.resting(0.5f) &&
                    listOf(w, h, shape, content).all { it.resting(0.002f) } &&
                    abs(jelly.value) < 0.5f
                if (settled || t > STILL_BY_MS) {
                    listOf(x, y, w, h, shape, content, jelly).forEach { it.snap(it.target) }
                    jelly.snap(0f)
                    phase = Phase.Open
                }
            }
            Phase.Retracting -> {
                if (w.value < 0.02f && h.value < 0.02f && abs(y.value - y.target) < 1f && abs(x.value - x.target) < 1f) {
                    phase = Phase.Closed
                }
            }
            else -> Unit
        }
    }

    // ---- What to draw ----------------------------------------------------

    /** Whether the panel is drawn as it is at rest: no clip, offset or effects. */
    val atRest get() = phase == Phase.Open

    private val peakNow get() = envelope(t)

    /** Where the drop's centre sits, from the panel's resting centre. */
    val offset: Offset
        get() {
            if (phase == Phase.Leaving) {
                val lift = 15f * density * smooth(leaveT / LEAVE_MS)
                return Offset(0f, lift * direction)
            }
            return Offset(x.value, y.value)
        }

    /** How far along its travel the drop is moving, as a share of its length per second's worth. */
    private val stretch: Float
        get() {
            if (phase != Phase.Opening || !fresh) return 0f
            val travel = max(abs(button.y), 24f * density)
            return MAX_STRETCH * (abs(y.velocity) / (15f * travel)).coerceIn(0f, 1f)
        }

    /** The glass's outline in the panel's own space (the panel is laid out at full size). */
    fun window(): RoundRect {
        if (phase == Phase.Open || phase == Phase.Leaving) {
            return RoundRect(0f, 0f, panelW, panelH, CornerRadius(cornerPx))
        }
        val s = stretch
        val wPx = lerp(buttonSize, panelW, w.value.coerceAtLeast(0f)) * (1f - s * 0.5f)
        val hPx = lerp(buttonSize, panelH, h.value.coerceAtLeast(0f)) * (1f + s)
        val ww = min(wPx, panelW)
        val hh = min(hPx, panelH)
        val cx = panelW / 2f
        val cy = panelH / 2f
        val round = min(ww, hh) / 2f
        val r = lerp(round, min(cornerPx, round), shape.value.coerceIn(0f, 1f))
        return RoundRect(cx - ww / 2f, cy - hh / 2f, cx + ww / 2f, cy + hh / 2f, CornerRadius(r))
    }

    /** The whole drop's scale for the peak's swell. */
    val swell get() = 1f + PEAK_SWELL * peakNow

    /** The far edge's bulge, as a scale along the travel from the near edge. */
    val jellyScale get() = if (panelH > 0f) 1f + jelly.value / panelH else 1f

    /** The near edge, as a fraction of the panel's height: where the jelly pivots from. */
    val nearEdge get() = if (direction > 0f) 0f else 1f

    val contentScale get() = if (phase == Phase.Open || phase == Phase.Leaving) 1f else content.value

    val contentAlpha: Float
        get() = when (phase) {
            Phase.Opening -> if (fresh) ((t - CONTENT_IN_AT_MS) / CONTENT_IN_MS).coerceIn(0f, 1f) else 1f
            Phase.Retracting -> ((min(w.value, h.value) - 0.25f) / 0.45f).coerceIn(0f, 1f)
            else -> 1f
        }

    /** The content's blur, in px. */
    val contentBlur: Float
        get() = 12f * density * when (phase) {
            Phase.Opening -> if (fresh) 1f - ((t - CONTENT_FOCUS_FROM_MS) / (CONTENT_FOCUS_TO_MS - CONTENT_FOCUS_FROM_MS)).coerceIn(0f, 1f) else 0f
            Phase.Retracting -> (1f - w.value).coerceIn(0f, 1f)
            else -> 0f
        }

    /** The whole panel's alpha and blur as it leaves after a pick. */
    val leaveAlpha get() = if (phase == Phase.Leaving) 1f - (leaveT / LEAVE_MS).coerceIn(0f, 1f) else 1f
    val leaveBlur get() = if (phase == Phase.Leaving) 12f * density * (leaveT / LEAVE_MS).coerceIn(0f, 1f) else 0f

    val scrimAlpha: Float
        get() = when (phase) {
            Phase.Closed -> 0f
            Phase.Opening -> if (fresh) (t / 120f).coerceIn(0f, 1f) else max(w.value, 0f).coerceIn(0f, 1f)
            Phase.Open -> 1f
            Phase.Retracting -> w.value.coerceIn(0f, 1f)
            Phase.Leaving -> leaveAlpha
        }

    /** How much of the button's own dots still show. */
    val dotsAlpha: Float
        get() = when (phase) {
            Phase.Closed -> 1f
            Phase.Opening -> if (fresh) 1f - (t / DOTS_FADE_MS).coerceIn(0f, 1f) else 0f
            Phase.Open -> 0f
            Phase.Retracting -> 1f - (w.value / 0.15f).coerceIn(0f, 1f)
            Phase.Leaving -> (leaveT / LEAVE_MS).coerceIn(0f, 1f)
        }

    /** The bead left at the button and the neck to the drop, in the panel's resting space; null once snapped. */
    fun neck(): Neck? {
        if (phase != Phase.Opening || !fresh || t >= BEAD_GONE_MS) return null
        val center = Offset(panelW / 2f, panelH / 2f)
        val bead = center + button
        val win = window()
        val drop = center + offset
        // The point of the drop nearest the button, a little inside its rim.
        val toward = bead - drop
        val corner = drop + Offset(
            sign(toward.x) * (win.width / 2f - win.topLeftCornerRadius.x),
            sign(toward.y) * (win.height / 2f - win.topLeftCornerRadius.x),
        )
        val towardCorner = (bead - corner).let { it / max(it.getDistance(), 0.001f) }
        val joint = corner + towardCorner * win.topLeftCornerRadius.x * 0.55f
        val beadMax = 15f * density
        return if (t < NECK_SNAPS_MS) {
            val thin = 1f - 0.85f * smooth((t - NECK_THINS_MS) / (NECK_SNAPS_MS - NECK_THINS_MS))
            Neck(bead, beadMax * 0.9f, joint, min(win.topLeftCornerRadius.x, beadMax) * 0.8f, thin)
        } else {
            // Snapped: the bead is drawn into the body and gone.
            val f = smooth((t - NECK_SNAPS_MS) / (BEAD_GONE_MS - NECK_SNAPS_MS))
            Neck(lerp(bead, joint, f), beadMax * 0.9f * (1f - f), joint, 0f, 0f)
        }
    }

    /** The highlight running round the rim: angle in degrees and strength 0-1. */
    fun rimLight(): Pair<Float, Float>? {
        if (!tuning.peak || !fresh || phase != Phase.Opening) return null
        if (t < RIM_LIGHT_FROM_MS || t > RIM_LIGHT_TO_MS) return null
        val f = (t - RIM_LIGHT_FROM_MS) / (RIM_LIGHT_TO_MS - RIM_LIGHT_FROM_MS)
        val fade = smooth(f / 0.15f) * (1f - smooth((f - 0.7f) / 0.3f))
        val strength = (0.35f + 0.65f * min(peakNow, 1f)) * fade * min(tuning.peakStrength, 1f)
        return (-60f + RIM_LIGHT_SWEEP_DEG * smooth(f)) to strength
    }

    /** The ring leaving the menu through the page: radius past the drop's edge in px, and alpha. */
    fun ripple(): Pair<Float, Float>? {
        if (!tuning.peak || !fresh || phase != Phase.Opening) return null
        val since = t - RIPPLE_AT_MS
        if (since < 0f || since > RIPPLE_MS) return null
        val f = since / RIPPLE_MS
        return RIPPLE_DP_PER_S * density * since / 1000f to (1f - f) * (1f - f) * min(tuning.peakStrength, 1f)
    }

    class Neck(val bead: Offset, val beadRadius: Float, val joint: Offset, val jointRadius: Float, val thinness: Float)
}

/** The drop's outline: the morph's current window, as the panel's layer clip. */
internal class MorphWindowShape(private val window: RoundRect) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline =
        Outline.Rounded(window)
}

private fun smooth(x: Float): Float {
    val c = x.coerceIn(0f, 1f)
    return c * c * (3f - 2f * c)
}

private fun lerp(a: Float, b: Float, f: Float) = a + (b - a) * f
private fun lerp(a: Offset, b: Offset, f: Float) = Offset(lerp(a.x, b.x, f), lerp(a.y, b.y, f))
