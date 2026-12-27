package com.music.hellomusic.data.model

import kotlin.concurrent.Volatile

/**
 * Which music video a playing song stands in for. Every video starts as its
 * official audio, a track with an id and often a credit of its own, so a list
 * showing the video needs this to know that row is the one playing.
 */
object PlayedAs {
    // Replaced whole, never changed in place: written by playback, read while drawing.
    @Volatile
    private var videos: Map<String, String> = emptyMap()

    fun note(audioId: String, videoId: String) {
        if (audioId == videoId) return
        videos = ((videos - audioId).entries.toList().takeLast(MAX - 1).associate { it.key to it.value }) + (audioId to videoId)
    }

    fun videoOf(audioId: String): String? = videos[audioId]

    private const val MAX = 200
}
