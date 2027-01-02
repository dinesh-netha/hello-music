package com.music.hellomusic.data.intelligence

/**
 * Integration boundary for ambient Music Recognition and Hum-to-Search (Phase 14).
 * Real acoustic fingerprinting requires a licensed external provider (e.g., ACRCloud/ShazamKit)
 * and runtime `RECORD_AUDIO` permission. When no provider is configured, callers receive
 * [RecognitionResult.Unavailable] rather than simulated matches.
 */
sealed interface RecognitionResult {
    data class Match(
        val title: String,
        val artist: String,
        val album: String? = null,
        val confidence: Float,
        val matchedVideoId: String? = null,
    ) : RecognitionResult

    data class Unavailable(val reason: String) : RecognitionResult
    data class NoMatch(val message: String = "No matching track found") : RecognitionResult
}

interface AudioRecognitionProvider {
    val providerName: String
    val supportsHumToSearch: Boolean
    suspend fun recognizeAmbient(sampleDurationMs: Long = 6_000L): RecognitionResult
    suspend fun recognizeHum(sampleDurationMs: Long = 8_000L): RecognitionResult
}

/**
 * Default unconfigured provider that honestly reports the missing licensed fingerprinting service.
 */
object UnconfiguredAudioRecognitionProvider : AudioRecognitionProvider {
    override val providerName: String = "None"
    override val supportsHumToSearch: Boolean = false

    override suspend fun recognizeAmbient(sampleDurationMs: Long): RecognitionResult =
        RecognitionResult.Unavailable(
            "Ambient music recognition requires a configured acoustic fingerprinting provider.",
        )

    override suspend fun recognizeHum(sampleDurationMs: Long): RecognitionResult =
        RecognitionResult.Unavailable(
            "Hum-to-search requires a configured melody recognition backend.",
        )
}
