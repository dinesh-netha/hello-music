package com.music.hellomusic.data.intelligence

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

data class FamilyProfile(
    val id: String,
    val displayName: String,
    val isKidsRestricted: Boolean = false,
)

/**
 * Manages Private Listening mode and independent local Family Profiles (Phase 14).
 */
object ListeningModeStore {
    private const val PREFS_NAME = "hellomusic_listening_modes"
    private const val KEY_PRIVATE = "private_listening"
    private const val KEY_PROFILES = "family_profiles_json"
    private const val KEY_ACTIVE_PROFILE = "active_profile_id"
    const val DEFAULT_PROFILE_ID = "default"

    private val lock = Any()
    private var prefs: SharedPreferences? = null

    private val _privateListening = MutableStateFlow(false)
    val privateListening: StateFlow<Boolean> = _privateListening.asStateFlow()

    private val _profiles = MutableStateFlow(
        listOf(FamilyProfile(id = DEFAULT_PROFILE_ID, displayName = "Primary")),
    )
    val profiles: StateFlow<List<FamilyProfile>> = _profiles.asStateFlow()

    private val _activeProfileId = MutableStateFlow(DEFAULT_PROFILE_ID)
    val activeProfileId: StateFlow<String> = _activeProfileId.asStateFlow()

    fun init(context: Context) {
        synchronized(lock) {
            if (prefs != null) return
            val sp = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            prefs = sp
            _privateListening.value = sp.getBoolean(KEY_PRIVATE, false)
            val loaded = loadProfiles(sp)
            if (loaded.isNotEmpty()) {
                _profiles.value = loaded
            }
            val active = sp.getString(KEY_ACTIVE_PROFILE, DEFAULT_PROFILE_ID) ?: DEFAULT_PROFILE_ID
            _activeProfileId.value = if (_profiles.value.any { it.id == active }) active else _profiles.value.first().id
        }
    }

    fun setPrivateListening(enabled: Boolean) {
        synchronized(lock) {
            _privateListening.value = enabled
            prefs?.edit()?.putBoolean(KEY_PRIVATE, enabled)?.apply()
        }
    }

    fun addProfile(name: String, isKidsRestricted: Boolean = false): FamilyProfile {
        val profile = FamilyProfile(
            id = UUID.randomUUID().toString(),
            displayName = name.trim().ifEmpty { "Listener" },
            isKidsRestricted = isKidsRestricted,
        )
        synchronized(lock) {
            _profiles.value = _profiles.value + profile
            persistProfilesLocked()
        }
        return profile
    }

    fun selectProfile(profileId: String): Boolean {
        synchronized(lock) {
            if (_profiles.value.none { it.id == profileId }) return false
            _activeProfileId.value = profileId
            prefs?.edit()?.putString(KEY_ACTIVE_PROFILE, profileId)?.apply()
            return true
        }
    }

    private fun persistProfilesLocked() {
        val arr = JSONArray()
        for (p in _profiles.value) {
            arr.put(
                JSONObject().apply {
                    put("id", p.id)
                    put("displayName", p.displayName)
                    put("isKidsRestricted", p.isKidsRestricted)
                },
            )
        }
        prefs?.edit()?.putString(KEY_PROFILES, arr.toString())?.apply()
    }

    private fun loadProfiles(sp: SharedPreferences): List<FamilyProfile> {
        val raw = sp.getString(KEY_PROFILES, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList(arr.length()) {
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    add(
                        FamilyProfile(
                            id = o.getString("id"),
                            displayName = o.getString("displayName"),
                            isKidsRestricted = o.optBoolean("isKidsRestricted", false),
                        ),
                    )
                }
            }
        }.getOrDefault(emptyList())
    }
}
