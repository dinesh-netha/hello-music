package com.music.hellomusic.data.settings

import kotlinx.serialization.Serializable

/**
 * A liquid glass for the lock screen's time or its music card. The glass lies
 * flat: it bends, reflects and shines at its edges, with no thickness or shadow.
 *
 * [reflection], [sheen], [rim], [darkening], [colour] and [tint] are shares of
 * one; [spread] is how far the reflection reaches; [bezel], [refraction],
 * [blur] and [fringe] are in dp. NIVAS's lock screen adjuster names and sets them.
 */
enum class LockScreenGlass(
    val reflection: Float,
    val sheen: Float,
    val spread: Float,
    val rim: Float,
    val bezel: Float,
    val darkening: Float,
    val refraction: Float,
    val blur: Float,
    val fringe: Float,
    val colour: Float,
    val tint: Float,
) {
    LIQUID(0.58f, 0.65f, 0.48f, 0.75f, 34f, 0.45f, 42f, 4f, 4f, 1.65f, 0.06f),
    CRYSTAL(0.66f, 0.78f, 0.48f, 0.88f, 50f, 0.60f, 64f, 1.5f, 7f, 1.75f, 0.03f),
    WAFER(0.34f, 0.40f, 0.48f, 0.60f, 14f, 0.15f, 18f, 2f, 1.5f, 1.40f, 0.04f),
    MIRROR(0.92f, 0.95f, 0.66f, 0.95f, 30f, 0.40f, 36f, 8f, 2.5f, 1.30f, 0.12f),
    FROSTED(0.38f, 0.28f, 0.60f, 0.50f, 26f, 0.25f, 20f, 20f, 1f, 1.50f, 0.18f),
    ;

    /** This glass as numbers, for a surface to start from and change. */
    val look: GlassLook = GlassLook(
        reflection = reflection,
        sheen = sheen,
        spread = spread,
        rim = rim,
        bezel = bezel,
        darkening = darkening,
        refraction = refraction,
        blur = blur,
        fringe = fringe,
        colour = colour,
        tint = tint,
    )
}

/**
 * Everything a pane of lock screen glass is drawn from. The first eleven are
 * [LockScreenGlass]'s; the rest came with the Wallpaper settings and change
 * nothing at their defaults, so a preset looks here as it always has.
 */
@Serializable
data class GlassLook(
    val reflection: Float,
    val sheen: Float,
    val spread: Float,
    val rim: Float,
    /** How far in from the edge the glass bends what is behind it, in dp. */
    val bezel: Float,
    val darkening: Float,
    val refraction: Float,
    val blur: Float,
    val fringe: Float,
    val colour: Float,
    val tint: Float,
    /** How much of the glass is taken away, leaving what is behind it as it is. */
    val transparency: Float = 0f,
    /** Milky scatter in the body of the glass. */
    val frost: Float = 0f,
    /** Darkens the glass over bright places and lifts it over dark ones. */
    val adaptive: Float = 0f,
    /** What [tint] mixes in, as 0xRRGGBB. */
    val tintColour: Int = 0xFFFFFF,
) {
    /** Part way from this glass to [other], for when the screen behind them changes. */
    fun towards(other: GlassLook, share: Float): GlassLook {
        if (share <= 0f || this == other) return this
        if (share >= 1f) return other
        fun mix(a: Float, b: Float) = a + (b - a) * share
        fun channel(shift: Int) =
            mix((tintColour shr shift and 0xFF).toFloat(), (other.tintColour shr shift and 0xFF).toFloat()).toInt() shl shift
        return GlassLook(
            reflection = mix(reflection, other.reflection),
            sheen = mix(sheen, other.sheen),
            spread = mix(spread, other.spread),
            rim = mix(rim, other.rim),
            bezel = mix(bezel, other.bezel),
            darkening = mix(darkening, other.darkening),
            refraction = mix(refraction, other.refraction),
            blur = mix(blur, other.blur),
            fringe = mix(fringe, other.fringe),
            colour = mix(colour, other.colour),
            tint = mix(tint, other.tint),
            transparency = mix(transparency, other.transparency),
            frost = mix(frost, other.frost),
            adaptive = mix(adaptive, other.adaptive),
            tintColour = channel(16) or channel(8) or channel(0),
        )
    }
}

/**
 * The glass on one part of the lock screen: a [preset], and the listener's own
 * changes to it in [custom] if they made any.
 */
@Serializable
data class GlassChoice(val preset: LockScreenGlass, val custom: GlassLook? = null) {
    val look: GlassLook get() = custom ?: preset.look

    /** With [change] made; back to the plain preset if that leaves nothing different. */
    fun tuned(change: GlassLook.() -> GlassLook): GlassChoice =
        copy(custom = look.change().takeIf { it != preset.look })
}
