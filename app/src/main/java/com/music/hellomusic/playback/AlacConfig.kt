package com.music.hellomusic.playback

import java.nio.ByteBuffer

/**
 * What an ALAC file says about its own samples, from the decoder configuration
 * every one carries.
 *
 * Read because nothing else knows: the container reports a rate and a channel
 * count for ALAC but no depth, and what the decoder hands over is whatever the
 * sink asked it for.
 */
internal data class AlacConfig(val bitDepth: Int, val channels: Int, val sampleRateHz: Int) {

    companion object {
        /**
         * Layout, big-endian: frame length (4), version (1), depth (1), three
         * tuning bytes, channels (1), max run (2), max frame (4), average bit
         * rate (4), sample rate (4).
         */
        private const val BYTES = 24

        /** Null for anything that isn't a complete configuration naming a depth ALAC has. */
        fun parse(data: ByteArray?): AlacConfig? {
            if (data == null || data.size < BYTES) return null
            val depth = data[5].toInt() and 0xFF
            val channels = data[9].toInt() and 0xFF
            val rate = ByteBuffer.wrap(data).getInt(20)
            if (depth !in ALAC_DEPTHS || channels == 0 || rate <= 0) return null
            return AlacConfig(depth, channels, rate)
        }

        private val ALAC_DEPTHS = setOf(16, 20, 24, 32)
    }
}
