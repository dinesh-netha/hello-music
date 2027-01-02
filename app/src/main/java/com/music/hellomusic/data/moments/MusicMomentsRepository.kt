package com.music.hellomusic.data.moments

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/**
 * Timestamp-referenced favorite portion of a song (Phase 5: Music Moments).
 * Stores start/end timestamps rather than duplicating audio files.
 */
data class MusicMoment(
    val id: String,
    val videoId: String,
    val songTitle: String,
    val artist: String,
    val thumbnailUrl: String? = null,
    val startMs: Long,
    val endMs: Long,
    val name: String,
    val isFavorite: Boolean = false,
    val createdAtMs: Long = System.currentTimeMillis(),
) {
    val durationMs: Long get() = (endMs - startMs).coerceAtLeast(0L)

    fun shareDeepLink(): String =
        "hellomusic://moment?v=$videoId&start=$startMs&end=$endMs"
}

/**
 * Persistent store for My Moments, supporting range creation/adjustment,
 * favorite toggling, repeat-portion playback state, and timestamp share links.
 */
object MusicMomentsRepository {
    const val MIN_DURATION_MS = 1_000L
    private const val PREFS_NAME = "hellomusic_music_moments"
    private const val KEY_MOMENTS = "moments_json"

    private val lock = Any()
    private var prefs: SharedPreferences? = null

    private val _moments = MutableStateFlow<List<MusicMoment>>(emptyList())
    val moments: StateFlow<List<MusicMoment>> = _moments.asStateFlow()

    private val _activeRepeatMoment = MutableStateFlow<MusicMoment?>(null)
    val activeRepeatMoment: StateFlow<MusicMoment?> = _activeRepeatMoment.asStateFlow()

    fun init(context: Context) {
        synchronized(lock) {
            if (prefs != null) return
            val sp = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            prefs = sp
            _moments.value = loadFromPrefs(sp)
        }
    }

    fun saveMoment(
        videoId: String,
        songTitle: String,
        artist: String,
        thumbnailUrl: String? = null,
        startMs: Long,
        endMs: Long,
        name: String,
        isFavorite: Boolean = false,
    ): MusicMoment {
        val safeStart = startMs.coerceAtLeast(0L)
        val safeEnd = endMs.coerceAtLeast(safeStart + MIN_DURATION_MS)
        val moment = MusicMoment(
            id = UUID.randomUUID().toString(),
            videoId = videoId,
            songTitle = songTitle,
            artist = artist,
            thumbnailUrl = thumbnailUrl,
            startMs = safeStart,
            endMs = safeEnd,
            name = name.trim().ifEmpty { "Saved Moment" },
            isFavorite = isFavorite,
        )
        synchronized(lock) {
            _moments.value = listOf(moment) + _moments.value
            persistLocked()
        }
        return moment
    }

    fun updateRange(momentId: String, startMs: Long, endMs: Long): MusicMoment? {
        val safeStart = startMs.coerceAtLeast(0L)
        val safeEnd = endMs.coerceAtLeast(safeStart + MIN_DURATION_MS)
        var updated: MusicMoment? = null
        synchronized(lock) {
            _moments.value = _moments.value.map { item ->
                if (item.id == momentId) {
                    item.copy(startMs = safeStart, endMs = safeEnd).also { updated = it }
                } else {
                    item
                }
            }
            if (updated != null) persistLocked()
        }
        return updated
    }

    fun toggleFavorite(momentId: String) {
        synchronized(lock) {
            _moments.value = _moments.value.map { item ->
                if (item.id == momentId) item.copy(isFavorite = !item.isFavorite) else item
            }
            persistLocked()
        }
    }

    fun deleteMoment(momentId: String) {
        synchronized(lock) {
            _moments.value = _moments.value.filterNot { it.id == momentId }
            if (_activeRepeatMoment.value?.id == momentId) {
                _activeRepeatMoment.value = null
            }
            persistLocked()
        }
    }

    fun momentsForSong(videoId: String): List<MusicMoment> =
        _moments.value.filter { it.videoId == videoId }

    fun setRepeatMoment(moment: MusicMoment?) {
        _activeRepeatMoment.value = moment
    }

    fun clearAllForTesting() {
        synchronized(lock) {
            _moments.value = emptyList()
            _activeRepeatMoment.value = null
        }
    }

    private fun loadFromPrefs(sp: SharedPreferences): List<MusicMoment> = runCatching {
        val arr = JSONArray(sp.getString(KEY_MOMENTS, "[]") ?: "[]")
        buildList(arr.length()) {
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                add(
                    MusicMoment(
                        id = o.optString("id"),
                        videoId = o.optString("videoId"),
                        songTitle = o.optString("songTitle"),
                        artist = o.optString("artist"),
                        thumbnailUrl = o.optString("thumbnailUrl").takeIf { it.isNotBlank() },
                        startMs = o.optLong("startMs"),
                        endMs = o.optLong("endMs"),
                        name = o.optString("name"),
                        isFavorite = o.optBoolean("isFavorite", false),
                        createdAtMs = o.optLong("createdAtMs", System.currentTimeMillis()),
                    )
                )
            }
        }
    }.getOrDefault(emptyList())

    private fun persistLocked() {
        val sp = prefs ?: return
        val arr = JSONArray()
        _moments.value.forEach { m ->
            arr.put(
                JSONObject().apply {
                    put("id", m.id)
                    put("videoId", m.videoId)
                    put("songTitle", m.songTitle)
                    put("artist", m.artist)
                    put("thumbnailUrl", m.thumbnailUrl.orEmpty())
                    put("startMs", m.startMs)
                    put("endMs", m.endMs)
                    put("name", m.name)
                    put("isFavorite", m.isFavorite)
                    put("createdAtMs", m.createdAtMs)
                }
            )
        }
        sp.edit().putString(KEY_MOMENTS, arr.toString()).apply()
    }
}
