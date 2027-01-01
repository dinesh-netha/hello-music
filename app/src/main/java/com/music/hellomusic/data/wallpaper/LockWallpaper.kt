package com.music.hellomusic.data.wallpaper

import android.content.Context
import android.content.SharedPreferences
import com.music.hellomusic.data.settings.AppSettings
import com.music.hellomusic.data.settings.GlassChoice
import com.music.hellomusic.data.settings.GlassLook
import com.music.hellomusic.data.settings.LockScreenGlass
import java.io.File
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** The parts of the lock screen that are made of glass, each with its own. */
enum class GlassSurface { WALLPAPER_CLOCK, MUSIC_CLOCK, MUSIC_CARD, QUICK_ACTIONS }

/**
 * Which part of the photo fills the screen. At a [zoom] of 1 the photo just
 * covers it, whatever the two shapes are; [x] and [y] are the point of the
 * photo in the middle of the screen, as shares of its width and height.
 */
@Serializable
data class WallpaperFraming(val zoom: Float = 1f, val x: Float = 0.5f, val y: Float = 0.5f)

/** What is done to the photo. All of it is drawn over the original, which is kept as it was picked. */
@Serializable
data class WallpaperAdjustments(
    /** -1 to 1. */
    val brightness: Float = 0f,
    /** In dp, as a spread. */
    val blur: Float = 0f,
    /** 0 is grey, 1 as taken, 2 twice as strong. */
    val saturation: Float = 1f,
    /** How much black is laid over it, 0 to 1. */
    val dim: Float = 0f,
)

/** The wallpaper half of the lock screen, as one value: what the editor drafts and [LockWallpaper] keeps. */
@Serializable
data class LockWallpaperConfig(
    /** The listener wants their photo behind the lock screen. */
    val enabled: Boolean = false,
    /** The name of the picked photo in [LockWallpaper.photoFile]'s folder, or null before one is picked. */
    val photo: String? = null,
    val framing: WallpaperFraming = WallpaperFraming(),
    val adjustments: WallpaperAdjustments = WallpaperAdjustments(),
    val wallpaperClock: GlassChoice = GlassChoice(LockScreenGlass.LIQUID),
    /** Null for the buttons' own dark glass, which they have had from the start. */
    val quickActions: GlassChoice? = null,
    /** Changes to the music clock's preset in Settings > Lock Screen. */
    val musicClockTuning: GlassLook? = null,
    /** Changes to the music card's preset there. */
    val musicCardTuning: GlassLook? = null,
    /** [wallpaperClock] is used on every surface. The others keep theirs for when this goes off. */
    val sameGlass: Boolean = false,
    /** The date over the large clock is glass as well, rather than white text. */
    val glassDate: Boolean = true,
) {
    /** There is a photo and it is wanted. */
    val active: Boolean get() = enabled && photo != null
}

/**
 * The glass of every surface worked out from [config] and the two presets
 * Settings > Lock Screen chooses.
 */
data class LockScreenGlasses(
    val wallpaperClock: GlassLook,
    val musicClock: GlassLook,
    val card: GlassLook,
    /** Null for the buttons' original glass. */
    val quickActions: GlassLook?,
) {
    companion object {
        fun of(config: LockWallpaperConfig, timeGlass: LockScreenGlass, cardGlass: LockScreenGlass): LockScreenGlasses {
            val everywhere = config.wallpaperClock.look
            if (config.sameGlass) return LockScreenGlasses(everywhere, everywhere, everywhere, everywhere)
            return LockScreenGlasses(
                wallpaperClock = everywhere,
                musicClock = config.musicClockTuning ?: timeGlass.look,
                card = config.musicCardTuning ?: cardGlass.look,
                quickActions = config.quickActions?.look,
            )
        }
    }
}

/** The lock screen wallpaper's settings and photo. They survive restarts: nothing here is only in memory. */
object LockWallpaper {
    private const val KEY = "config"
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = false }
    private lateinit var prefs: SharedPreferences
    private lateinit var folder: File

    private val _config = MutableStateFlow(LockWallpaperConfig())
    val config: StateFlow<LockWallpaperConfig> = _config

    fun init(context: Context) {
        prefs = context.getSharedPreferences("lock_wallpaper", Context.MODE_PRIVATE)
        folder = File(context.filesDir, "lock_wallpaper")
        val saved = decode(prefs.getString(KEY, null))
        // A photo that has gone (cleared storage, a restored backup) is as good as none.
        _config.value = if (saved.photo != null && !photoFile(saved.photo).isFile) {
            saved.copy(enabled = false, photo = null)
        } else {
            saved
        }
    }

    internal fun decode(text: String?): LockWallpaperConfig =
        text?.let { runCatching { json.decodeFromString<LockWallpaperConfig>(it) }.getOrNull() } ?: LockWallpaperConfig()

    internal fun encode(config: LockWallpaperConfig): String = json.encodeToString(LockWallpaperConfig.serializer(), config)

    fun folder(): File = folder.apply { mkdirs() }

    fun photoFile(name: String): File = File(folder, name)

    fun save(config: LockWallpaperConfig) {
        if (config == _config.value) return
        _config.value = config
        prefs.edit().putString(KEY, encode(config)).apply()
    }

    fun setEnabled(enabled: Boolean) = save(_config.value.copy(enabled = enabled))

    /** Everything as it was before, the photo and its copies deleted. Playback settings are not touched. */
    fun reset() {
        save(LockWallpaperConfig())
        folder.listFiles()?.forEach { it.delete() }
    }

    /**
     * A new preset from Settings > Lock Screen starts afresh: changes made to
     * the last one would otherwise hide it.
     */
    fun clearTuning(surface: GlassSurface) {
        // Not set up in a test or a process that only reads settings.
        if (!::prefs.isInitialized) return
        when (surface) {
            GlassSurface.MUSIC_CLOCK -> save(_config.value.copy(musicClockTuning = null))
            GlassSurface.MUSIC_CARD -> save(_config.value.copy(musicCardTuning = null))
            else -> Unit
        }
    }

    /** The photo is shown by the lock screen or can be. Read on the main thread, often. */
    val active: Boolean get() = _config.value.active

    /** The lock screen has something to show at all: the player, the wallpaper, or both. */
    val lockScreenWanted: Boolean get() = active || AppSettings.lockScreenPlayer.value
}
