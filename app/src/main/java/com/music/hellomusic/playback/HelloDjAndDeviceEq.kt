package com.music.hellomusic.playback

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject

/**
 * Intelligent transition personalities for Hello DJ (Phase 9).
 */
enum class HelloDjMode(
    val displayName: String,
    val defaultCrossfadeSec: Int,
    val preferBeatAlignment: Boolean,
    val preferHarmonicMatch: Boolean,
) {
    ORIGINAL("Original", 0, false, false),
    SMOOTH("Smooth", 8, true, true),
    PARTY("Party", 4, true, false),
    CINEMATIC("Cinematic", 9, false, true),
    WORKOUT("Workout", 3, true, false),
    ROMANTIC("Romantic", 7, false, true),
    INTELLIGENT_AUTOMIX("Intelligent AutoMix", 6, true, true),
}

/**
 * Physical/logical audio output routes for per-device Smart Equalizer profiles (Phase 9).
 */
enum class AudioOutputRoute(val displayName: String) {
    PHONE_SPEAKER("Phone Speaker"),
    WIRED_HEADSET("Wired Headset"),
    BLUETOOTH_EARBUDS("Bluetooth Earbuds"),
    BLUETOOTH_SPEAKER("Bluetooth Speaker"),
    CAR_AUDIO("Car Audio"),
    USB_DAC("USB DAC"),
}

data class DeviceEqProfile(
    val route: AudioOutputRoute,
    val bandGainsDb: List<Float> = listOf(0f, 0f, 0f, 0f, 0f),
    val bassBoostLevel: Int = 0,
    val spatialEnabled: Boolean = false,
)

/**
 * Remembers independent EQ & spatial profiles per output route and restores
 * them automatically when the active audio route changes.
 */
object DeviceEqProfileStore {
    private const val PREFS_NAME = "hellomusic_device_eq"
    private const val KEY_PROFILES = "profiles_json"

    private val lock = Any()
    private var prefs: SharedPreferences? = null
    private val profiles = HashMap<AudioOutputRoute, DeviceEqProfile>()

    fun init(context: Context) {
        synchronized(lock) {
            if (prefs != null) return
            val sp = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            prefs = sp
            loadFromPrefs(sp)
        }
    }

    fun getProfile(route: AudioOutputRoute): DeviceEqProfile = synchronized(lock) {
        profiles[route] ?: defaultProfileFor(route)
    }

    fun saveProfile(profile: DeviceEqProfile) {
        synchronized(lock) {
            profiles[profile.route] = profile
            persistLocked()
        }
    }

    fun clearAllForTesting() {
        synchronized(lock) {
            profiles.clear()
        }
    }

    private fun defaultProfileFor(route: AudioOutputRoute): DeviceEqProfile = when (route) {
        AudioOutputRoute.PHONE_SPEAKER -> DeviceEqProfile(route, listOf(-1f, 0f, 1.5f, 2f, 0.5f), 0, false)
        AudioOutputRoute.WIRED_HEADSET -> DeviceEqProfile(route, listOf(0f, 0f, 0f, 0f, 0f), 1, true)
        AudioOutputRoute.BLUETOOTH_EARBUDS -> DeviceEqProfile(route, listOf(1.5f, 0.5f, 0f, 1f, 1.5f), 2, true)
        AudioOutputRoute.BLUETOOTH_SPEAKER -> DeviceEqProfile(route, listOf(2f, 1f, 0f, 0.5f, 1f), 2, false)
        AudioOutputRoute.CAR_AUDIO -> DeviceEqProfile(route, listOf(2.5f, 1f, -0.5f, 1f, 1.5f), 2, false)
        AudioOutputRoute.USB_DAC -> DeviceEqProfile(route, listOf(0f, 0f, 0f, 0f, 0f), 0, false)
    }

    private fun loadFromPrefs(sp: SharedPreferences) {
        runCatching {
            val root = JSONObject(sp.getString(KEY_PROFILES, "{}") ?: "{}")
            AudioOutputRoute.entries.forEach { route ->
                val obj = root.optJSONObject(route.name) ?: return@forEach
                val arr = obj.optJSONArray("bands") ?: JSONArray()
                val bands = List(5) { idx -> arr.optDouble(idx, 0.0).toFloat() }
                profiles[route] = DeviceEqProfile(
                    route = route,
                    bandGainsDb = bands,
                    bassBoostLevel = obj.optInt("bass", 0),
                    spatialEnabled = obj.optBoolean("spatial", false),
                )
            }
        }
    }

    private fun persistLocked() {
        val sp = prefs ?: return
        val root = JSONObject()
        profiles.forEach { (route, p) ->
            root.put(
                route.name,
                JSONObject().apply {
                    put("bands", JSONArray().apply { p.bandGainsDb.forEach { put(it.toDouble()) } })
                    put("bass", p.bassBoostLevel)
                    put("spatial", p.spatialEnabled)
                },
            )
        }
        sp.edit().putString(KEY_PROFILES, root.toString()).apply()
    }
}
