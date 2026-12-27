package com.music.hellomusic

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager

/**
 * The home-screen icons earlier versions let people choose between. Each is an
 * `<activity-alias>` in the manifest carrying the launcher intent filter; exactly
 * one is enabled at a time.
 *
 * Every one of them shows the same logo now. The names stay because a phone may
 * still have one of the others enabled, and taking it away would take the app off
 * that home screen; MainActivity moves everyone back to [Default].
 */
enum class AppIcon(val alias: String, val labelRes: Int) {
    Default("LauncherDefault", R.string.app_icon_default),
    Monochrome("LauncherMonochrome", R.string.app_icon_monochrome),
    LiquidGlass("LauncherGlassLight", R.string.app_icon_liquid_glass),
    LiquidGlassDark("LauncherGlassDark", R.string.app_icon_liquid_glass_dark),
    LiquidGlassClear("LauncherGlassClear", R.string.app_icon_liquid_glass_clear),
    LiquidGlassClearDark("LauncherGlassClearDark", R.string.app_icon_liquid_glass_clear_dark),
    SamsungGlass("LauncherSamsungGlass", R.string.app_icon_samsung_glass),
    SamsungGlassDark("LauncherSamsungGlassDark", R.string.app_icon_samsung_glass_dark),
    SamsungGlassClear("LauncherSamsungGlassClear", R.string.app_icon_samsung_glass_clear),
    SamsungGlassClearDark("LauncherSamsungGlassClearDark", R.string.app_icon_samsung_glass_clear_dark),
    PixelGlass("LauncherPixelGlass", R.string.app_icon_pixel_glass),
    PixelGlassDark("LauncherPixelGlassDark", R.string.app_icon_pixel_glass_dark),
    PixelGlassClear("LauncherPixelGlassClear", R.string.app_icon_pixel_glass_clear),
    PixelGlassClearDark("LauncherPixelGlassClearDark", R.string.app_icon_pixel_glass_clear_dark),
    NeonSilver("LauncherNeonSilver", R.string.app_icon_neon_silver),
    NeonCyan("LauncherNeonCyan", R.string.app_icon_neon_cyan),
    NeonViolet("LauncherNeonViolet", R.string.app_icon_neon_violet),
    SamsungNeonSilver("LauncherSamsungNeonSilver", R.string.app_icon_samsung_neon_silver),
    SamsungNeonCyan("LauncherSamsungNeonCyan", R.string.app_icon_samsung_neon_cyan),
    SamsungNeonViolet("LauncherSamsungNeonViolet", R.string.app_icon_samsung_neon_violet),
    PixelNeonSilver("LauncherPixelNeonSilver", R.string.app_icon_pixel_neon_silver),
    PixelNeonCyan("LauncherPixelNeonCyan", R.string.app_icon_pixel_neon_cyan),
    PixelNeonViolet("LauncherPixelNeonViolet", R.string.app_icon_pixel_neon_violet);

    private fun component(context: Context) =
        ComponentName(context.packageName, "com.music.hellomusic.$alias")

    companion object {
        fun current(context: Context): AppIcon {
            val pm = context.packageManager
            return entries.firstOrNull {
                pm.getComponentEnabledSetting(it.component(context)) ==
                    PackageManager.COMPONENT_ENABLED_STATE_ENABLED
            } ?: Default
        }

        /** Enables [icon] before disabling the rest so there is never a moment with no launcher entry. */
        fun apply(context: Context, icon: AppIcon) {
            val pm = context.packageManager
            pm.setComponentEnabledSetting(
                icon.component(context),
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
                PackageManager.DONT_KILL_APP,
            )
            entries.filter { it != icon }.forEach {
                pm.setComponentEnabledSetting(
                    it.component(context),
                    PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                    PackageManager.DONT_KILL_APP,
                )
            }
        }
    }
}
