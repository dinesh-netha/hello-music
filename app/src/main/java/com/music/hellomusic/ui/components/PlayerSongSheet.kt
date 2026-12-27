package com.music.hellomusic.ui.components

import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.music.hellomusic.R
import com.music.hellomusic.data.model.Song
import com.music.hellomusic.data.settings.AppSettings
import com.music.hellomusic.ui.components.backdrop.Backdrop

/**
 * The frame of the Now Playing ⋯ menu: a [BottomRiseSheet] in the menu's own
 * colours, white or charcoal by the app's theme rather than by the artwork.
 * [content] is the same [SongActionsMenu] the panels draw, laid out for it.
 *
 * Frosted over [backdrop], what is behind it blurred through its colour. Solid
 * under "Reduce dynamic blur", and before Android 12, which cannot blur it.
 */
@Composable
internal fun PlayerSongSheet(
    song: Song?,
    onDismiss: () -> Unit,
    backdrop: Backdrop,
    content: @Composable (Song) -> Unit,
) {
    val context = LocalContext.current
    val appReduceAnimation by AppSettings.reduceAnimation.collectAsStateWithLifecycle()
    val systemAnimationsOff = remember(context) {
        Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    }
    val reduceDynamicBlur by AppSettings.reduceDynamicBlur.collectAsStateWithLifecycle()
    val frosted = !reduceDynamicBlur && isGlassSupported()
    val colors = songSheetColors(frosted)
    val surface = remember(frosted, backdrop, colors) {
        if (frosted) Modifier.songSheetFrost(backdrop, colors.fill) else Modifier.background(colors.fill)
    }
    CompositionLocalProvider(LocalIosMenuColors provides colors) {
        BottomRiseSheet(
            item = song,
            onDismiss = onDismiss,
            containerColor = colors.fill,
            surface = surface,
            reduceMotion = appReduceAnimation || systemAnimationsOff,
            title = stringResource(R.string.menu_song_actions),
        ) { shown ->
            content(shown)
        }
    }
}
