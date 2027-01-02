package com.music.hellomusic.ui.lockscreen

import com.music.hellomusic.data.settings.AppSettings
import com.music.hellomusic.data.settings.GlassChoice
import com.music.hellomusic.data.settings.LockScreenGlass
import com.music.hellomusic.data.wallpaper.GlassSurface
import com.music.hellomusic.data.wallpaper.LockScreenGlasses
import com.music.hellomusic.data.wallpaper.LockWallpaper
import com.music.hellomusic.data.wallpaper.LockWallpaperConfig
import kotlinx.serialization.Serializable

/**
 * What the wallpaper editor is changing. Nothing of it reaches the lock screen
 * before [apply], so it can all be tried and then left.
 */
@Serializable
internal data class LockWallpaperDraft(
    val config: LockWallpaperConfig,
    val largeClock: Boolean,
    val musicClockPreset: LockScreenGlass,
    val cardPreset: LockScreenGlass,
    val player: Boolean,
    val animatedArtwork: Boolean,
    val tallArtwork: Boolean,
) {
    val glasses: LockScreenGlasses get() = LockScreenGlasses.of(config, musicClockPreset, cardPreset)

    /** The glass of [surface] by itself, whether or not one glass is used everywhere. Null for the buttons' own. */
    fun glass(surface: GlassSurface): GlassChoice? = when (surface) {
        GlassSurface.WALLPAPER_CLOCK -> config.wallpaperClock
        GlassSurface.MUSIC_CLOCK -> GlassChoice(musicClockPreset, config.musicClockTuning)
        GlassSurface.MUSIC_CARD -> GlassChoice(cardPreset, config.musicCardTuning)
        GlassSurface.QUICK_ACTIONS -> config.quickActions
    }

    /** With [glass] on [surface]. Only the buttons can go without. */
    fun with(surface: GlassSurface, glass: GlassChoice?): LockWallpaperDraft = when (surface) {
        GlassSurface.QUICK_ACTIONS -> copy(config = config.copy(quickActions = glass))
        GlassSurface.WALLPAPER_CLOCK -> if (glass == null) this else copy(config = config.copy(wallpaperClock = glass))
        GlassSurface.MUSIC_CLOCK -> if (glass == null) this else {
            copy(musicClockPreset = glass.preset, config = config.copy(musicClockTuning = glass.custom))
        }
        GlassSurface.MUSIC_CARD -> if (glass == null) this else {
            copy(cardPreset = glass.preset, config = config.copy(musicCardTuning = glass.custom))
        }
    }

    /** Makes it the lock screen's. A photo that has been chosen is taken to be wanted. */
    fun apply() {
        AppSettings.setLockScreenLargeClock(largeClock)
        // These two clear the changes made to the last preset, so they go before the changes to this one.
        AppSettings.setLockScreenTimeGlass(musicClockPreset)
        AppSettings.setLockScreenCardGlass(cardPreset)
        AppSettings.setLockScreenPlayer(player)
        AppSettings.setLockScreenAnimatedArtwork(animatedArtwork)
        AppSettings.setLockScreenTallArtwork(tallArtwork)
        LockWallpaper.save(config.copy(enabled = config.photo != null))
    }

    companion object {
        fun current(): LockWallpaperDraft {
            val config = LockWallpaper.config.value
            return LockWallpaperDraft(
                config = config,
                largeClock = AppSettings.lockScreenLargeClock.value,
                musicClockPreset = AppSettings.lockScreenTimeGlass.value,
                cardPreset = AppSettings.lockScreenCardGlass.value,
                // Setting a wallpaper up for the first time means wanting the
                // music in it too; after that it is as the listener left it.
                player = AppSettings.lockScreenPlayer.value || config.photo == null,
                animatedArtwork = AppSettings.lockScreenAnimatedArtwork.value,
                tallArtwork = AppSettings.lockScreenTallArtwork.value,
            )
        }
    }
}
