package com.music.hellomusic.playback

import android.content.Context
import android.content.SharedPreferences
import com.music.hellomusic.data.model.Song
import com.music.hellomusic.platform.AdaptiveStreamingProfile
import com.music.hellomusic.platform.PredictivePrefetchPlanner
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

/**
 * Persistent per-song audio/video synchronization state (Phase 1):
 * - Timing offset in milliseconds (adjustable in +/- 50 ms steps for MVs with intros/dialogue)
 * - Preferred alternative video ID selected by the user
 * - Wrong video IDs reported by the user so they are deprioritized/excluded
 */
object AvSyncTimelineStore {
    const val STEP_MS = 50L
    const val MIN_OFFSET_MS = -15_000L
    const val MAX_OFFSET_MS = 15_000L
    private const val PREFS_NAME = "hellomusic_av_sync"
    private const val KEY_OFFSETS = "offsets_json"
    private const val KEY_PREFERRED_VIDEOS = "preferred_videos_json"
    private const val KEY_WRONG_VIDEOS = "wrong_videos_json"

    private val lock = Any()
    private var prefs: SharedPreferences? = null

    private val offsets = HashMap<String, Long>()
    private val preferredVideos = HashMap<String, String>()
    private val wrongVideos = HashMap<String, MutableSet<String>>()

    private val _activeOffsetMs = MutableStateFlow(0L)
    val activeOffsetMs: StateFlow<Long> = _activeOffsetMs.asStateFlow()

    fun init(context: Context) {
        synchronized(lock) {
            if (prefs != null) return
            val sp = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            prefs = sp
            loadFromPrefs(sp)
        }
    }

    fun getOffsetMs(trackId: String): Long = synchronized(lock) {
        offsets[trackId] ?: 0L
    }

    fun setOffsetMs(trackId: String, offsetMs: Long): Long {
        val clamped = offsetMs.coerceIn(MIN_OFFSET_MS, MAX_OFFSET_MS)
        synchronized(lock) {
            if (clamped == 0L) offsets.remove(trackId) else offsets[trackId] = clamped
            persistOffsets()
        }
        _activeOffsetMs.value = clamped
        return clamped
    }

    fun nudgeOffsetMs(trackId: String, deltaMs: Long = STEP_MS): Long {
        val next = getOffsetMs(trackId) + deltaMs
        return setOffsetMs(trackId, next)
    }

    fun syncActiveTrack(trackId: String?) {
        _activeOffsetMs.value = if (trackId.isNullOrBlank()) 0L else getOffsetMs(trackId)
    }

    fun getPreferredVideoId(trackId: String): String? = synchronized(lock) {
        preferredVideos[trackId]
    }

    fun setPreferredVideoId(trackId: String, videoId: String?) {
        synchronized(lock) {
            if (videoId.isNullOrBlank()) {
                preferredVideos.remove(trackId)
            } else {
                preferredVideos[trackId] = videoId
                wrongVideos[trackId]?.remove(videoId)
            }
            persistPreferredVideos()
            persistWrongVideos()
        }
    }

    fun reportWrongVideo(trackId: String, videoId: String) {
        if (trackId.isBlank() || videoId.isBlank()) return
        synchronized(lock) {
            wrongVideos.getOrPut(trackId) { LinkedHashSet() }.add(videoId)
            if (preferredVideos[trackId] == videoId) {
                preferredVideos.remove(trackId)
                persistPreferredVideos()
            }
            persistWrongVideos()
        }
    }

    fun isWrongVideo(trackId: String, videoId: String): Boolean = synchronized(lock) {
        wrongVideos[trackId]?.contains(videoId) == true
    }

    fun wrongVideoIdsFor(trackId: String): Set<String> = synchronized(lock) {
        wrongVideos[trackId]?.toSet() ?: emptySet()
    }

    fun clearAllForTesting() {
        synchronized(lock) {
            offsets.clear()
            preferredVideos.clear()
            wrongVideos.clear()
        }
        _activeOffsetMs.value = 0L
    }

    private fun loadFromPrefs(sp: SharedPreferences) {
        runCatching {
            val obj = JSONObject(sp.getString(KEY_OFFSETS, "{}") ?: "{}")
            obj.keys().forEach { key -> offsets[key] = obj.optLong(key, 0L) }
        }
        runCatching {
            val obj = JSONObject(sp.getString(KEY_PREFERRED_VIDEOS, "{}") ?: "{}")
            obj.keys().forEach { key ->
                val v = obj.optString(key, "")
                if (v.isNotBlank()) preferredVideos[key] = v
            }
        }
        runCatching {
            val obj = JSONObject(sp.getString(KEY_WRONG_VIDEOS, "{}") ?: "{}")
            obj.keys().forEach { key ->
                val arr = obj.optJSONArray(key) ?: return@forEach
                val set = LinkedHashSet<String>()
                for (i in 0 until arr.length()) {
                    val v = arr.optString(i, "")
                    if (v.isNotBlank()) set.add(v)
                }
                if (set.isNotEmpty()) wrongVideos[key] = set
            }
        }
    }

    private fun persistOffsets() {
        val sp = prefs ?: return
        val obj = JSONObject()
        offsets.forEach { (k, v) -> obj.put(k, v) }
        sp.edit().putString(KEY_OFFSETS, obj.toString()).apply()
    }

    private fun persistPreferredVideos() {
        val sp = prefs ?: return
        val obj = JSONObject()
        preferredVideos.forEach { (k, v) -> obj.put(k, v) }
        sp.edit().putString(KEY_PREFERRED_VIDEOS, obj.toString()).apply()
    }

    private fun persistWrongVideos() {
        val sp = prefs ?: return
        val obj = JSONObject()
        wrongVideos.forEach { (k, set) ->
            val arr = JSONArray()
            set.forEach { arr.put(it) }
            obj.put(k, arr)
        }
        sp.edit().putString(KEY_WRONG_VIDEOS, obj.toString()).apply()
    }
}

/**
 * Bridges [PredictivePrefetchPlanner] and [AdaptiveStreamingProfile] into the
 * Android playback queue prefetch pipeline (Phase 2), preventing unnecessary
 * downloads on metered/battery-saver connections or during rapid skips.
 */
object AdaptivePrefetchCoordinator {
    fun selectUpcomingSongs(
        upcomingSongs: List<Song>,
        cachedVideoIds: Set<String>,
        profile: AdaptiveStreamingProfile,
    ): List<Song> {
        if (upcomingSongs.isEmpty() || profile.offlineCacheOnly || profile.prefetchTrackCount <= 0) {
            return emptyList()
        }
        val selectedIds = PredictivePrefetchPlanner.selectPrefetchIds(
            queueVideoIds = listOf("__current__") + upcomingSongs.map { it.videoId },
            currentIndex = 0,
            cachedVideoIds = cachedVideoIds,
            profile = profile,
        ).toSet()
        if (selectedIds.isEmpty()) return emptyList()
        return upcomingSongs.filter { it.videoId in selectedIds }
    }
}
