package com.music.hellomusic.data

/** What kind of audio the badge under the seek bar is naming. */
enum class QualityKind { UNKNOWN, COMPRESSED, HIGH_QUALITY, LOSSLESS, HI_RES_LOSSLESS, DOLBY_ATMOS }

/**
 * The names a listener sees for what is playing. Compressed audio is
 * [HIGH_QUALITY] from [NerdStats.HI_QUALITY_KBPS] up and [HIGH_EFFICIENCY] below.
 */
enum class QualityLevel { HIGH_EFFICIENCY, HIGH_QUALITY, LOSSLESS, HI_RES_LOSSLESS, DOLBY_ATMOS }

/**
 * What to call the stream that is playing.
 *
 * [text] is the wording for [QualityKind.COMPRESSED] — "AAC 256 kbps" — which
 * is codec names and figures and so reads the same in every language. The other
 * kinds have a name of their own for the UI to look up.
 */
data class QualityBadge(val kind: QualityKind, val text: String? = null) {
    companion object {
        val UNKNOWN = QualityBadge(QualityKind.UNKNOWN)

        /**
         * Reads a badge off what the decoder is being fed, never off what was
         * asked for or what a source promised. Anything not measured is left
         * out, down to [UNKNOWN] when nothing is.
         */
        fun of(stats: NerdStats.Snapshot?): QualityBadge {
            if (stats == null) return UNKNOWN
            // Only the JOC flavour carries Atmos; plain E-AC-3 is surround sound,
            // and falls through to be named by its codec.
            if (stats.isAtmosStream) return QualityBadge(QualityKind.DOLBY_ATMOS)
            if (stats.isLossless) {
                return QualityBadge(if (stats.isHiRes) QualityKind.HI_RES_LOSSLESS else QualityKind.LOSSLESS)
            }
            val codec = NerdStats.codecLabel(stats.mimeType)
            // A rate guessed from the tier that was asked for isn't the stream's
            // own; the codec stands alone until the real one is measured.
            val kbps = stats.bitrateKbps
                ?.takeIf { it > 0 && stats.bitrateProvenance != TelemetryProvenance.DERIVED }
            return when {
                codec != null && kbps != null -> QualityBadge(QualityKind.COMPRESSED, "$codec $kbps kbps")
                codec != null -> QualityBadge(QualityKind.COMPRESSED, codec)
                kbps != null && kbps >= NerdStats.HI_QUALITY_KBPS -> QualityBadge(QualityKind.HIGH_QUALITY)
                kbps != null -> QualityBadge(QualityKind.COMPRESSED, "$kbps kbps")
                else -> UNKNOWN
            }
        }

        /**
         * The quality level the measured stream belongs to, without codec or
         * figures. Null while its bitrate isn't measured, a guess included.
         */
        fun levelOf(stats: NerdStats.Snapshot?): QualityLevel? = when (of(stats).kind) {
            QualityKind.DOLBY_ATMOS -> QualityLevel.DOLBY_ATMOS
            QualityKind.HI_RES_LOSSLESS -> QualityLevel.HI_RES_LOSSLESS
            QualityKind.LOSSLESS -> QualityLevel.LOSSLESS
            QualityKind.HIGH_QUALITY -> QualityLevel.HIGH_QUALITY
            QualityKind.UNKNOWN -> null
            QualityKind.COMPRESSED -> stats
                ?.bitrateKbps
                ?.takeIf { it > 0 && stats.bitrateProvenance != TelemetryProvenance.DERIVED }
                ?.let {
                    if (it >= NerdStats.HI_QUALITY_KBPS) QualityLevel.HIGH_QUALITY else QualityLevel.HIGH_EFFICIENCY
                }
        }
    }
}
