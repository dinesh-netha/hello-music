package com.music.hellomusic.playback

import com.music.hellomusic.data.settings.AppSettings
import com.music.hellomusic.data.settings.AudioQuality
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * Immutable snapshot of one song's playback quality lock. Once [onStarted] has
 * fired for a session, no component may alter its quality, source, or format.
 */
data class PlaybackSessionLock(
    val sessionId: String,
    val mediaId: String,
    val lockedQuality: AudioQuality,
    val verifiedLossless: Boolean = false,
    val codec: String? = null,
    val bitDepth: Int? = null,
    val sampleRateHz: Int? = null,
)

/**
 * The quality each song was chosen at, held until the song is over.
 *
 * Quality is settled before a song starts and never revisited while it plays.
 * [AppSettings.effectiveAudioQuality] can move at any moment, by a change in
 * Settings or by the phone going from Wi-Fi to mobile data, and a playing song
 * is re-opened several times over its life: a seek, a resume, a dropped
 * connection. Each of those asks here, so it reaches the copy it started on.
 * The new setting applies from the next song.
 */
object QualityLock {

    private val chosenAt = ConcurrentHashMap<String, AudioQuality>()
    private val sessions = ConcurrentHashMap<String, PlaybackSessionLock>()

    @Volatile
    private var playing: Set<String> = emptySet()

    /** Songs that have made a sound during the play they are in. */
    private val started: MutableSet<String> = ConcurrentHashMap.newKeySet()

    /** The quality [mediaId] is held to, or the one in force when nothing holds it. */
    fun qualityFor(mediaId: String?): AudioQuality =
        mediaId?.let(chosenAt::get) ?: AppSettings.effectiveAudioQuality

    /** Immutable session record for the current play of [mediaId], if locked. */
    fun sessionOf(mediaId: String?): PlaybackSessionLock? = mediaId?.let(sessions::get)

    /** Records the quality [mediaId] is about to be looked for at. The first record stands. */
    fun hold(mediaId: String): AudioQuality {
        val now = AppSettings.effectiveAudioQuality
        val locked = chosenAt.putIfAbsent(mediaId, now) ?: now
        sessions.putIfAbsent(
            mediaId,
            PlaybackSessionLock(
                sessionId = UUID.randomUUID().toString(),
                mediaId = mediaId,
                lockedQuality = locked,
            ),
        )
        return locked
    }

    /**
     * Records verified format metadata on the pre-playback session lock.
     * Refuses to mutate a session once audio playback has started.
     */
    fun recordResolvedFormat(
        mediaId: String,
        verifiedLossless: Boolean,
        codec: String? = null,
        bitDepth: Int? = null,
        sampleRateHz: Int? = null,
    ): Boolean {
        if (hasStarted(mediaId)) return false
        val quality = hold(mediaId)
        val current = sessions[mediaId]
        sessions[mediaId] = (current ?: PlaybackSessionLock(UUID.randomUUID().toString(), mediaId, quality)).copy(
            verifiedLossless = verifiedLossless,
            codec = codec,
            bitDepth = bitDepth,
            sampleRateHz = sampleRateHz,
        )
        return true
    }

    /**
     * Holds [mediaId] to High Quality for this play because its lossless copy
     * would not play BEFORE playback began. Once [hasStarted] is true, returns
     * false and refuses to mutate the locked quality mid-song.
     */
    fun settleForHighQuality(mediaId: String): Boolean {
        if (hasStarted(mediaId)) return false
        if (!qualityFor(mediaId).wantsLossless) return false
        chosenAt[mediaId] = AudioQuality.HIGH
        sessions.compute(mediaId) { _, existing ->
            (existing ?: PlaybackSessionLock(UUID.randomUUID().toString(), mediaId, AudioQuality.HIGH))
                .copy(lockedQuality = AudioQuality.HIGH, verifiedLossless = false)
        }
        return true
    }

    /** What is current now. A song that has left is free to be chosen afresh next time. */
    fun onPlaying(mediaIds: Set<String>) {
        val before = playing
        if (before == mediaIds) return
        playing = mediaIds
        mediaIds.forEach(::hold)
        (before - mediaIds).forEach {
            chosenAt.remove(it)
            sessions.remove(it)
            started.remove(it)
        }
    }

    fun onStarted(mediaId: String) {
        hold(mediaId)
        started += mediaId
    }

    fun isPlaying(mediaId: String): Boolean = mediaId in playing

    /** Whether [mediaId] has been heard, after which its copy may not change. */
    fun hasStarted(mediaId: String): Boolean = mediaId in started

    /** Lets go of every song not in [keep], so the next one is chosen at the quality now in force. */
    fun releaseExcept(keep: Set<String>) {
        chosenAt.keys.removeIf { it !in keep }
        sessions.keys.removeIf { it !in keep }
        started.removeIf { it !in keep }
    }
}
