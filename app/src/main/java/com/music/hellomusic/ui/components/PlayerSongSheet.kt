package com.music.hellomusic.ui.components

import android.provider.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.music.hellomusic.R
import com.music.hellomusic.data.model.Song
import com.music.hellomusic.data.settings.AppSettings

/**
 * The frame of the Now Playing ⋯ menu: a [BottomRiseSheet] in the menu's own
 * colours, white or charcoal by the app's theme rather than by the artwork.
 * [content] is the same [SongActionsMenu] the panels draw, laid out for it.
 */
@Composable
internal fun PlayerSongSheet(
    song: Song?,
    onDismiss: () -> Unit,
    content: @Composable (Song) -> Unit,
) {
    val context = LocalContext.current
    val appReduceAnimation by AppSettings.reduceAnimation.collectAsStateWithLifecycle()
    val systemAnimationsOff = remember(context) {
        Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    }
    val colors = songSheetColors()
    CompositionLocalProvider(LocalIosMenuColors provides colors) {
        BottomRiseSheet(
            item = song,
            onDismiss = onDismiss,
            containerColor = colors.fill,
            reduceMotion = appReduceAnimation || systemAnimationsOff,
            title = stringResource(R.string.menu_song_actions),
        ) { shown ->
            content(shown)
        }
    }
}
