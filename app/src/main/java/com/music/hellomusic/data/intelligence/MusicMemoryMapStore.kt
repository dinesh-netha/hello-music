package com.music.hellomusic.data.intelligence

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

data class MusicMemoryEntry(
    val id: String,
    val videoId: String,
    val songTitle: String,
    val artist: String,
    val note: String,
    val journeyTag: String,
    val placeLabel: String?,
    val recordedAtMs: Long,
)

/**
 * Stores user-authored song memories (places, journeys, dates, notes).
 * Location collection is strictly disabled by default ([locationCollectionEnabled] == false)
 * and place labels are only attached when the user explicitly opts in or types a label.
 */
object MusicMemoryMapStore {
    private const val PREFS_NAME = "hellomusic_memory_map"
    private const val KEY_MEMORIES = "memories_json"
    private const val KEY_LOCATION_OPT_IN = "location_collection_enabled"

    private val lock = Any()
    private var prefs: SharedPreferences? = null

    private val _locationCollectionEnabled = MutableStateFlow(false)
    val locationCollectionEnabled: StateFlow<Boolean> = _locationCollectionEnabled.asStateFlow()

    private val _memories = MutableStateFlow<List<MusicMemoryEntry>>(emptyList())
    val memories: StateFlow<List<MusicMemoryEntry>> = _memories.asStateFlow()

    fun init(context: Context) {
        synchronized(lock) {
            if (prefs != null) return
            val sp = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            prefs = sp
            _locationCollectionEnabled.value = sp.getBoolean(KEY_LOCATION_OPT_IN, false)
            _memories.value = loadMemories(sp)
        }
    }

    fun setLocationCollectionEnabled(enabled: Boolean) {
        synchronized(lock) {
            _locationCollectionEnabled.value = enabled
            prefs?.edit()?.putBoolean(KEY_LOCATION_OPT_IN, enabled)?.apply()
        }
    }

    fun addMemory(
        videoId: String,
        songTitle: String,
        artist: String,
        note: String,
        journeyTag: String = "",
        explicitPlaceLabel: String? = null,
        recordedAtMs: Long = System.currentTimeMillis(),
    ): MusicMemoryEntry {
        val sanitizedPlace = if (_locationCollectionEnabled.value) {
            explicitPlaceLabel?.trim()?.ifEmpty { null }
        } else {
            null
        }
        val entry = MusicMemoryEntry(
            id = UUID.randomUUID().toString(),
            videoId = videoId,
            songTitle = songTitle,
            artist = artist,
            note = note.trim(),
            journeyTag = journeyTag.trim(),
            placeLabel = sanitizedPlace,
            recordedAtMs = recordedAtMs,
        )
        synchronized(lock) {
            _memories.value = listOf(entry) + _memories.value
            persistLocked()
        }
        return entry
    }

    fun deleteMemory(id: String) {
        synchronized(lock) {
            _memories.value = _memories.value.filterNot { it.id == id }
            persistLocked()
        }
    }

    private fun persistLocked() {
        val arr = JSONArray()
        for (m in _memories.value) {
            arr.put(
                JSONObject().apply {
                    put("id", m.id)
                    put("videoId", m.videoId)
                    put("songTitle", m.songTitle)
                    put("artist", m.artist)
                    put("note", m.note)
                    put("journeyTag", m.journeyTag)
                    if (m.placeLabel != null) put("placeLabel", m.placeLabel)
                    put("recordedAtMs", m.recordedAtMs)
                },
            )
        }
        prefs?.edit()?.putString(KEY_MEMORIES, arr.toString())?.apply()
    }

    private fun loadMemories(sp: SharedPreferences): List<MusicMemoryEntry> {
        val raw = sp.getString(KEY_MEMORIES, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList(arr.length()) {
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    add(
                        MusicMemoryEntry(
                            id = o.getString("id"),
                            videoId = o.getString("videoId"),
                            songTitle = o.optString("songTitle"),
                            artist = o.optString("artist"),
                            note = o.optString("note"),
                            journeyTag = o.optString("journeyTag"),
                            placeLabel = o.optString("placeLabel").ifEmpty { null },
                            recordedAtMs = o.optLong("recordedAtMs", 0L),
                        ),
                    )
                }
            }
        }.getOrDefault(emptyList())
    }
}
