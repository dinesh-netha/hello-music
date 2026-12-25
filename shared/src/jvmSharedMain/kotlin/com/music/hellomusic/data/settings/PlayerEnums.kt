package com.music.hellomusic.data.settings

/**
 * Stream bitrate ceiling on the YouTube fallback path — MEDIUM and everything
 * above it all mean "whatever the best available Opus format is" there; what
 * actually tells them apart is which other sources are allowed to answer
 * *before* YouTube gets asked. That part is [permits], and the rungs read:
 *
 * - [HI_RES_LOSSLESS] — every source asked, for the best copy it holds.
 * - [LOSSLESS] — the same sources, held to 24-bit/48 kHz.
 * - [HIGH] — the addons skipped, JioSaavn asked.
 * - [MEDIUM] and [LOW] — both skipped; YouTube's own Opus ladder is all there
 *   is, capped at [maxKbps].
 *
 * [stored] is what a pick is saved as. The rung that used to be the top one was
 * called LOSSLESS and was never capped, so [HI_RES_LOSSLESS] keeps that name on
 * disk: everyone who had it goes on hearing exactly what they heard before, and
 * so does a settings backup taken before the two were told apart.
 */
enum class AudioQuality(
    val maxKbps: Int,
    val label: String,
    /** The rate [estimatedMegabytes] is worked out from: what this rung is typically served at. */
    val typicalKbps: Int,
    val stored: String,
) {
    LOW(64, "Data Saver", 64, "LOW"),
    MEDIUM(Int.MAX_VALUE, "Standard", 171, "MEDIUM"),
    HIGH(Int.MAX_VALUE, "High Quality", 320, "HIGH"),
    LOSSLESS(Int.MAX_VALUE, "Lossless", losslessKbps(24, 48_000), "LOSSLESS_48"),
    HI_RES_LOSSLESS(Int.MAX_VALUE, "Hi-Res Lossless", losslessKbps(24, 192_000), "LOSSLESS"),
    ;

    /** Whether this rung asks its sources for a bit-exact copy at all. */
    val wantsLossless: Boolean get() = this >= LOSSLESS

    /** Roughly what [seconds] of listening costs at this rung, in megabytes. */
    fun estimatedMegabytes(seconds: Int): Int = megabytesFor(typicalKbps, seconds)

    companion object {
        fun fromStored(value: String?): AudioQuality? = entries.firstOrNull { it.stored == value }
    }
}

/** Above this a lossless stream is Hi-Res rather than [AudioQuality.LOSSLESS]' business. */
const val LOSSLESS_MAX_RATE_HZ = 48_000

/**
 * What a stereo FLAC or ALAC of this shape typically comes to: about seven
 * tenths of the PCM it unpacks into. An estimate for a settings page, never a
 * figure to show for a track that is playing — those are measured.
 */
fun losslessKbps(bitDepth: Int, sampleRateHz: Int): Int =
    (bitDepth.toLong() * sampleRateHz * 2 * 7 / 10 / 1000).toInt()

/** [kbps] for [seconds], in megabytes, rounded and never less than one. */
fun megabytesFor(kbps: Int, seconds: Int): Int =
    Math.round(kbps.toLong() * seconds / 8_000.0).toInt().coerceAtLeast(1)

/** What the phone's main player stands on, below the artwork. */
enum class PlayerTheme {
    /** The artwork's own colours hung off its bottom edge, as a mesh. */
    DEFAULT,

    /** v1.5's four quantised blobs, drifting behind the whole screen. */
    LEGACY,

    /** The cover blurred across the whole screen, as the lyrics and queue are. */
    SIMPLE,
}

/** The surface that was last open inside the expanded player. */
enum class LastPlayerScreen {
    MAIN,
    LYRICS,
    QUEUE,
}
