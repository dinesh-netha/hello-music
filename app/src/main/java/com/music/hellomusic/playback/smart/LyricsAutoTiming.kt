package com.music.hellomusic.playback.smart

import android.content.Context
import android.content.SharedPreferences
import android.media.MediaDataSource
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.os.SystemClock
import androidx.media3.common.util.UnstableApi
import com.music.hellomusic.data.TrackLog
import com.music.hellomusic.data.lyrics.LyricLine
import com.music.hellomusic.data.lyrics.LyricTiming
import com.music.hellomusic.data.settings.AppSettings
import com.music.hellomusic.playback.AudioCache
import com.music.hellomusic.ui.player.LyricsTimingStatus
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.coroutines.coroutineContext
import java.util.concurrent.Executors
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Keeps synced lyrics in time with the song by itself.
 *
 * Lyrics come from a stranger's database, timed against whichever release that
 * stranger had: one with a longer intro, or the video's cut. This listens to
 * the copy that is actually playing, finds where the singing is, and shifts the
 * lyrics to it ([LyricTiming]). Each song is measured once and the answer kept,
 * so the next play is in time from its first line.
 *
 * The lyrics offset the listener sees is [offsetMs]: their own correction for
 * this song if they made one, else the measured one, else the general offset
 * that applied to everything before this existed.
 */
@UnstableApi
object LyricsAutoTiming {

    private class Playing(val videoId: String, val uri: Uri, val durationMs: Long)

    /** Lyrics as somebody is showing them, under the [key] their answers are filed by. */
    private class Shown(val videoId: String, val lines: List<LyricLine>) {
        val key: String = keyFor(videoId, lines)
        val measurable: Boolean = LyricTiming.measurable(lines)
    }

    /** A null [offsetMs] is an answer too: listened to, and no clear match. */
    private class Measured(val offsetMs: Int?)

    private val worker = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "hellomusic-lyrics-timing").apply { isDaemon = true }
    }.asCoroutineDispatcher()
    /** Apart from [worker], which is busy for seconds at a time: a moved slider must not wait for it. */
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @Volatile private var app: Context? = null
    private val prefs: SharedPreferences? by lazy {
        app?.getSharedPreferences("lyrics_timing", Context.MODE_PRIVATE)
    }

    private val playing = MutableStateFlow<Playing?>(null)
    private val onScreen = MutableStateFlow<Shown?>(null)
    private val inService = MutableStateFlow<Shown?>(null)
    private val measured = MutableStateFlow<Map<String, Measured>>(emptyMap())
    private val byHand = MutableStateFlow<Map<String, Int>>(emptyMap())

    private val vocals = VocalTracker(
        modelPath = { AutomixModels.path(AutomixModels.VOCALS) },
        inferenceThreads = { 2 },
    )

    /** What has been heard of the playing song so far. Worker thread only. */
    private var heardKey: String? = null
    private val heard = ArrayList<CurveWindow>()

    /** The offset in force for the lyrics on screen. */
    val offsetMs: StateFlow<Int> = combine(
        AppSettings.lyricsAutoTiming, AppSettings.lyricsOffsetMs, onScreen, measured, byHand,
    ) { auto, general, shown, results, own ->
        if (auto && shown != null) own[shown.key] ?: results[shown.key]?.offsetMs ?: general else general
    }.stateIn(scope, SharingStarted.Eagerly, AppSettings.lyricsOffsetMs.value)

    val status: StateFlow<LyricsTimingStatus> = combine(
        AppSettings.lyricsAutoTiming, onScreen, measured, byHand,
    ) { auto, shown, results, own ->
        val result = shown?.let { results[it.key] }
        when {
            !auto -> LyricsTimingStatus.OFF
            shown == null || !shown.measurable -> LyricsTimingStatus.UNSURE
            shown.key in own -> LyricsTimingStatus.BY_HAND
            result == null -> LyricsTimingStatus.LISTENING
            result.offsetMs == null -> LyricsTimingStatus.UNSURE
            else -> LyricsTimingStatus.MATCHED
        }
    }.stateIn(scope, SharingStarted.Eagerly, LyricsTimingStatus.OFF)

    fun install(context: Context) {
        synchronized(this) {
            if (app != null) return
            app = context.applicationContext
        }
        scope.launch {
            byHand.value = prefs?.all.orEmpty().entries
                .filter { it.key.startsWith(HAND_PREFIX) }
                .mapNotNull { (key, value) -> (value as? Int)?.let { key.removePrefix(HAND_PREFIX) to it } }
                .toMap()
            prune()
            combine(AppSettings.lyricsAutoTiming, playing, onScreen, inService) { auto, song, screen, service ->
                if (!auto || song == null) {
                    null
                } else {
                    song to listOfNotNull(screen, service)
                        .filter { it.videoId == song.videoId && it.measurable }
                        .distinctBy { it.key }
                }
            }.collectLatest { job ->
                val (song, wanted) = job ?: return@collectLatest
                if (wanted.isEmpty()) return@collectLatest
                try {
                    withContext(worker) { measure(song, wanted) }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Throwable) {
                    // An OOM or a codec Error here must cost the timing of one
                    // song, not the app.
                    TrackLog.w(TAG, "Lyrics timing failed: $error", song.videoId)
                } finally {
                    vocals.release()
                }
            }
        }
    }

    /** The song that is playing, and where its audio comes from. */
    fun nowPlaying(videoId: String, uri: Uri?, durationMs: Long) {
        playing.value = uri?.let { Playing(videoId, it, durationMs) }
    }

    /** The lyrics the player is showing. */
    fun showing(videoId: String?, lines: List<LyricLine>?) {
        onScreen.value = shown(videoId, lines)
    }

    /** The lyrics the lock screen follows, which are loaded with or without the app open. */
    fun followedByService(videoId: String, lines: List<LyricLine>?) {
        inService.value = shown(videoId, lines)
    }

    /** The offset for [lines] wherever else they are shown: the lock screen, the island. */
    fun offsetFor(videoId: String, lines: List<LyricLine>): Int {
        val general = AppSettings.lyricsOffsetMs.value
        if (!AppSettings.lyricsAutoTiming.value) return general
        val key = listOf(onScreen.value, inService.value)
            .firstOrNull { it != null && it.videoId == videoId && it.lines === lines }?.key
            ?: keyFor(videoId, lines)
        return byHand.value[key] ?: measured.value[key]?.offsetMs ?: general
    }

    /**
     * The listener moving the offset. With automatic timing on it is a
     * correction to this song alone; off, it is the general offset it always was.
     */
    fun setByHand(value: Int) {
        val shown = onScreen.value
        if (!AppSettings.lyricsAutoTiming.value || shown == null) {
            AppSettings.setLyricsOffsetMs(value)
            return
        }
        byHand.update { it + (shown.key to value) }
        prefs?.edit()?.putInt(HAND_PREFIX + shown.key, value)?.apply()
    }

    /** Back to automatic for this song, or the general offset back to nothing. */
    fun reset() {
        val shown = onScreen.value
        if (!AppSettings.lyricsAutoTiming.value || shown == null) {
            AppSettings.setLyricsOffsetMs(0)
            return
        }
        if (shown.key in byHand.value) {
            byHand.update { it - shown.key }
            prefs?.edit()?.remove(HAND_PREFIX + shown.key)?.apply()
        } else {
            // Automatic itself got this one wrong: put the lyrics back as they came.
            setByHand(0)
        }
    }

    private fun shown(videoId: String?, lines: List<LyricLine>?): Shown? =
        if (videoId == null || lines.isNullOrEmpty()) null else Shown(videoId, lines)

    private fun keyFor(videoId: String, lines: List<LyricLine>): String {
        var hash = 17L
        for (line in lines) hash = (hash * 31 + line.timeMs) * 31 + line.text.length
        return "$videoId|${lines.size}|${java.lang.Long.toHexString(hash)}"
    }

    /** A readable copy of the playing audio: [key] names it, [readyTo] says how far in it reaches. */
    private class Copy(val key: String, val readyTo: Double, val open: () -> MediaDataSource?)

    private fun copyOf(context: Context, song: Playing, duration: Double, allowSibling: Boolean): Copy? {
        if (LocalAudioSource.isLocal(song.uri)) {
            return Copy(song.uri.toString(), Double.MAX_VALUE) {
                LocalAudioSource.open(context.contentResolver, song.uri)
            }
        }
        val own = AudioCache.cacheKeyOf(song.uri)
        val copies = AudioCache.renditionsOf(song.uri)
        // Another copy of the song can be another cut of it, and timing the
        // lyrics to that is the fault this is here to fix. Only one of exactly
        // the same length will do, and only when the playing one can't be read.
        val pick = copies.firstOrNull { it.key == own }
            ?: copies.takeIf { allowSibling && duration > 0 }?.firstOrNull { copy ->
                copy.isComplete && AudioCache.renditionDataSource(song.uri, copy)
                    .use(AudioDecoder::containerDurationSeconds)
                    ?.let { abs(it - duration) <= SIBLING_TOLERANCE_SECONDS } == true
            }
            ?: return null
        val readyTo = when {
            pick.isComplete -> Double.MAX_VALUE
            pick.contentLength > 0 && duration > 0 ->
                duration * pick.cachedPrefix / pick.contentLength - PREFIX_SLACK_SECONDS
            else -> pick.cachedPrefix / ASSUMED_BYTES_PER_SECOND
        }
        return Copy(pick.key, readyTo) { AudioCache.renditionDataSource(song.uri, pick) }
    }

    private suspend fun measure(song: Playing, wanted: List<Shown>) {
        val context = app ?: return
        val began = SystemClock.elapsedRealtime()
        var duration = song.durationMs / 1_000.0

        var copy: Copy? = null
        while (copy == null) {
            copy = copyOf(context, song, duration, SystemClock.elapsedRealtime() - began > SIBLING_AFTER_MS)
            if (copy == null) delay(POLL_MS)
        }
        val audioKey = copy.key
        // The player often doesn't know the length yet when a song starts.
        if (duration <= 0) duration = copy.open()?.use(AudioDecoder::containerDurationSeconds) ?: 0.0

        val pending = wanted.filterTo(ArrayList()) { shown ->
            val stored = prefs?.getString(storeKey(audioKey, shown), null) ?: return@filterTo true
            val value = stored.substringBefore(',')
            publish(shown, value.toIntOrNull())
            false
        }
        if (pending.isEmpty()) return
        if (heardKey != audioKey) {
            heardKey = audioKey
            heard.clear()
        }

        // From a little before the first line: the voice coming in after the
        // intro is the clearest landmark a song has.
        val firstLine = pending.minOf { shown -> shown.lines.first { !it.isGap }.timeMs } / 1_000.0
        var from = heard.maxOfOrNull { it.endTime } ?: max(0.0, firstLine - LEAD_IN_SECONDS)
        var tries = 0
        while (pending.isNotEmpty()) {
            if (heard.isNotEmpty()) settle(audioKey, pending, last = heard.size >= MAX_WINDOWS)
            if (pending.isEmpty()) return
            val end = if (duration > 0) min(duration, from + WINDOW_SECONDS) else from + WINDOW_SECONDS
            if (end - from < MIN_WINDOW_SECONDS) {
                settle(audioKey, pending, last = true)
                return
            }
            while (overheated(context) || (copyOf(context, song, duration, true)?.readyTo ?: 0.0) < end) {
                delay(POLL_MS)
            }
            if (AutomixModels.vocalsReady()) {
                val window = listen(copy.open, from, end)
                if (window != null && window.endTime > from + 1.0) {
                    heard += window
                    from = window.endTime
                    tries = 0
                    continue
                }
            }
            // No model yet, or bytes that would not decode.
            if (++tries >= MAX_TRIES) {
                TrackLog.w(TAG, "Lyrics timing gave up: nothing readable from ${from}s of $audioKey", song.videoId)
                pending.forEach { publish(it, null) }
                return
            }
            delay(RETRY_MS)
        }
    }

    /** Answers for whichever of [pending] the audio heard so far can settle; all of them when [last]. */
    private fun settle(audioKey: String, pending: MutableList<Shown>, last: Boolean) {
        pending.removeAll { shown ->
            val estimate = LyricTiming.estimate(shown.lines, heard)
            TrackLog.d(
                TAG,
                "Lyrics timing after ${heard.size} windows: offset=${estimate?.offsetMs} " +
                    "trusted=${estimate?.trusted} score=${estimate?.score?.let { "%.2f".format(it) }} " +
                    "margin=${estimate?.margin?.let { "%.2f".format(it) }} starts=${estimate?.starts} ($audioKey)",
                shown.videoId,
            )
            val sure = estimate != null && estimate.trusted
            // One window can fit by luck. A second has to agree, unless there is no more to hear.
            val settled = last || (sure && heard.size >= MIN_WINDOWS)
            if (settled) {
                val answer = estimate?.offsetMs?.takeIf { sure }
                publish(shown, answer)
                prefs?.edit()
                    ?.putString(storeKey(audioKey, shown), "${answer ?: "?"},${System.currentTimeMillis()}")
                    ?.apply()
            }
            settled
        }
    }

    private fun publish(shown: Shown, offsetMs: Int?) {
        measured.update { it + (shown.key to Measured(offsetMs)) }
    }

    /** How vocal the song is at each moment of [from]..[to], or null when that can't be told. */
    private suspend fun listen(open: () -> MediaDataSource?, from: Double, to: Double): CurveWindow? {
        val context = coroutineContext
        val (stereo, start) = open()?.use { source ->
            AudioDecoder.decodeRegionStereo(source, from, to) { !context.isActive }
        } ?: return null
        // The decoder starts at the nearest point it can seek to, which may be
        // well before the ask; what is already heard is not heard again.
        val skip = ((from - start) * stereo.sampleRate).toInt().coerceIn(0, stereo.left.size)
        val room = (VocalTracker.FIXED_FRAMES - 2) * VocalSpectrogram.hop / VocalSpectrogram.sampleRate
        val until = min(stereo.left.size, skip + (room * stereo.sampleRate).toInt())
        if (until - skip < stereo.sampleRate) return null
        val curve = vocals.track(
            stereo.left.copyOfRange(skip, until),
            stereo.right.copyOfRange(skip, until),
            stereo.sampleRate,
        ) ?: return null
        return CurveWindow(start + skip / stereo.sampleRate, VocalSpectrogram.frameRate, curve)
    }

    private fun overheated(context: Context): Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
            (context.getSystemService(PowerManager::class.java)?.currentThermalStatus ?: 0) >=
            PowerManager.THERMAL_STATUS_SEVERE

    private fun storeKey(audioKey: String, shown: Shown) = "$MEASURED_PREFIX$audioKey|${shown.key}"

    /** Drops the oldest measurements once there are a great many. What the listener set stays. */
    private fun prune() {
        val store = prefs ?: return
        val entries = store.all.filterKeys { it.startsWith("m") }
        if (entries.size <= MAX_STORED) return
        val oldest = entries.entries
            .sortedBy { (it.value as? String)?.substringAfter(',')?.toLongOrNull() ?: 0L }
            .take(entries.size - MAX_STORED / 2)
        store.edit().apply { oldest.forEach { remove(it.key) } }.apply()
    }

    private const val TAG = "LyricsAutoTiming"

    /** Raise the number when [LyricTiming] changes its mind, so old answers are measured again. */
    private const val MEASURED_PREFIX = "m1|"
    private const val HAND_PREFIX = "hand|"
    private const val MAX_STORED = 4_000

    /** One pass of the vocal model, less a little so a window is never cut short. */
    private const val WINDOW_SECONDS = 22.0
    private const val MIN_WINDOW_SECONDS = 5.0
    private const val MIN_WINDOWS = 2
    private const val MAX_WINDOWS = 6
    private const val LEAD_IN_SECONDS = 12.0

    private const val PREFIX_SLACK_SECONDS = 4.0
    private const val ASSUMED_BYTES_PER_SECOND = 40_000.0
    private const val SIBLING_TOLERANCE_SECONDS = 0.25
    private const val SIBLING_AFTER_MS = 10_000L
    private const val POLL_MS = 1_000L
    private const val RETRY_MS = 4_000L
    private const val MAX_TRIES = 5
}
