package com.music.hellomusic.ui.screens

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.music.hellomusic.R
import com.music.hellomusic.data.settings.AppSettings
import com.music.hellomusic.data.wallpaper.LockWallpaper
import com.music.hellomusic.data.wallpaper.LockWallpaperImages
import com.music.hellomusic.data.wallpaper.SystemWallpaperResult
import com.music.hellomusic.ui.components.IosSwitch
import com.music.hellomusic.ui.icons.SfIcons
import com.music.hellomusic.ui.lockscreen.LockScreenAccess
import com.music.hellomusic.ui.lockscreen.LockWallpaperDraft
import com.music.hellomusic.ui.lockscreen.LockWallpaperEditorActivity
import com.music.hellomusic.ui.lockscreen.LockWallpaperScene
import com.music.hellomusic.ui.lockscreen.LockWallpaperService
import com.music.hellomusic.ui.lockscreen.WallpaperEditorTab
import com.music.hellomusic.ui.lockscreen.rememberPreviewPhoto
import kotlinx.coroutines.launch

/**
 * Settings > Wallpaper: the listener's own photo on the lock screen, and the
 * player over it while music plays. The rows open the full-screen editor at
 * the page they name; what is set there is only used once applied.
 */
@Composable
fun WallpaperSettingsScreen(contentPadding: PaddingValues, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val config by LockWallpaper.config.collectAsStateWithLifecycle()
    val large by AppSettings.lockScreenLargeClock.collectAsStateWithLifecycle()
    val player by AppSettings.lockScreenPlayer.collectAsStateWithLifecycle()
    val picked = config.photo != null
    var access by remember { mutableStateOf(LockScreenAccess.granted(context)) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        access = LockScreenAccess.granted(context)
        LockWallpaperService.startIfWanted(context)
    }
    var resetting by remember { mutableStateOf(false) }
    var applying by remember { mutableStateOf(false) }
    val edit = { tab: WallpaperEditorTab -> LockWallpaperEditorActivity.open(context, tab) }
    val turn = { on: Boolean ->
        when {
            !on -> LockWallpaper.setEnabled(false)
            !picked -> LockWallpaperEditorActivity.open(context, WallpaperEditorTab.PHOTO, pick = true)
            else -> {
                LockWallpaper.setEnabled(true)
                LockWallpaperService.startIfWanted(context)
                if (!access) LockScreenAccess.openNextMissing(context)
            }
        }
    }

    Column(modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(contentPadding)) {
        WallpaperThumbnail { edit(WallpaperEditorTab.PHOTO) }

        SettingsGroup(footer = stringResource(R.string.wallpaper_footer)) {
            SettingsRow(
                icon = SfIcons.Lock,
                title = stringResource(R.string.wallpaper_enable),
                subtitle = stringResource(R.string.wallpaper_enable_subtitle),
                trailing = { IosSwitch(checked = config.active, onCheckedChange = turn) },
                onClick = { turn(!config.active) },
            )
            if (config.active && !access) {
                RowDivider()
                SettingsRow(
                    icon = SfIcons.Warning,
                    title = stringResource(R.string.lock_screen_player_permission),
                    subtitle = stringResource(R.string.lock_screen_player_permission_subtitle),
                    onClick = { LockScreenAccess.openNextMissing(context) },
                )
            }
            RowDivider()
            SettingsRow(
                icon = SfIcons.Photo,
                title = stringResource(R.string.wallpaper_choose),
                subtitle = stringResource(R.string.wallpaper_choose_subtitle),
                onClick = { LockWallpaperEditorActivity.open(context, WallpaperEditorTab.PHOTO, pick = true) },
            )
            RowDivider()
            SettingsRow(
                icon = SfIcons.Fullscreen,
                title = stringResource(R.string.wallpaper_preview),
                onClick = { edit(WallpaperEditorTab.PHOTO) },
            )
        }

        SettingsGroup {
            SettingsRow(
                icon = SfIcons.Clock,
                title = stringResource(R.string.wallpaper_clock),
                value = stringResource(if (large) R.string.lock_screen_clock_large else R.string.lock_screen_clock_compact),
                onClick = { edit(WallpaperEditorTab.CLOCK) },
            )
            RowDivider()
            SettingsRow(
                icon = SfIcons.BlurOn,
                title = stringResource(R.string.wallpaper_glass),
                subtitle = stringResource(R.string.wallpaper_glass_subtitle),
                onClick = { edit(WallpaperEditorTab.GLASS) },
            )
            RowDivider()
            SettingsRow(
                icon = SfIcons.Tune,
                title = stringResource(R.string.wallpaper_adjustments),
                subtitle = stringResource(R.string.wallpaper_adjustments_subtitle),
                onClick = { edit(WallpaperEditorTab.ADJUST) },
            )
            RowDivider()
            SettingsRow(
                icon = SfIcons.Animation,
                title = stringResource(R.string.wallpaper_music),
                subtitle = stringResource(if (player) R.string.wallpaper_music_subtitle else R.string.wallpaper_music_off),
                onClick = { edit(WallpaperEditorTab.MUSIC) },
            )
        }

        SettingsGroup(footer = stringResource(R.string.wallpaper_system_footer)) {
            SettingsRow(
                icon = SfIcons.Phone,
                title = stringResource(R.string.wallpaper_system),
                subtitle = stringResource(R.string.wallpaper_system_subtitle),
                enabled = picked && !applying,
                onClick = {
                    if (picked && !applying) {
                        applying = true
                        scope.launch {
                            val result = LockWallpaperImages.applyToSystem(context)
                            applying = false
                            Toast.makeText(
                                context,
                                when (result) {
                                    SystemWallpaperResult.DONE -> R.string.wallpaper_system_done
                                    SystemWallpaperResult.NOT_ALLOWED -> R.string.wallpaper_system_not_allowed
                                    SystemWallpaperResult.FAILED -> R.string.wallpaper_system_failed
                                },
                                Toast.LENGTH_LONG,
                            ).show()
                        }
                    }
                },
            )
        }

        SettingsGroup {
            DestructiveRow(label = stringResource(R.string.wallpaper_reset), onClick = { resetting = true })
        }
    }

    if (resetting) AlertDialog(
        onDismissRequest = { resetting = false },
        title = { Text(stringResource(R.string.wallpaper_reset)) },
        text = { Text(stringResource(R.string.wallpaper_reset_message)) },
        confirmButton = {
            TextButton({
                resetting = false
                LockWallpaper.reset()
                scope.launch { LockWallpaperImages.removeFromSystem(context) }
            }) { Text(stringResource(R.string.wallpaper_reset), color = MaterialTheme.colorScheme.error) }
        },
        dismissButton = { TextButton({ resetting = false }) { Text(stringResource(R.string.cancel)) } },
    )
}

private val THUMBNAIL_HEIGHT = 330.dp

/** The lock screen as it is set now, drawn by its own code and shrunk. Opens the editor. */
@Composable
private fun WallpaperThumbnail(onOpen: () -> Unit) {
    val context = LocalContext.current
    val screen = remember(context) { LockWallpaperImages.screen(context) }
    val config by LockWallpaper.config.collectAsStateWithLifecycle()
    val large by AppSettings.lockScreenLargeClock.collectAsStateWithLifecycle()
    val time by AppSettings.lockScreenTimeGlass.collectAsStateWithLifecycle()
    val card by AppSettings.lockScreenCardGlass.collectAsStateWithLifecycle()
    val draft = remember(config, large, time, card) { LockWallpaperDraft.current() }
    // Held upright, as the lock screen is.
    val w = minOf(screen.x, screen.y)
    val h = maxOf(screen.x, screen.y)
    val photo = rememberPreviewPhoto(config.photo, w / 2, h / 2)
    val density = LocalDensity.current
    val full = with(density) { h.toDp() }
    val shrink = THUMBNAIL_HEIGHT / full
    val wide = with(density) { w.toDp() }
    val name = stringResource(R.string.wallpaper_preview)
    Box(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 4.dp), contentAlignment = Alignment.Center) {
        val shape = RoundedCornerShape(30.dp)
        Box(
            Modifier
                .size(wide * shrink, THUMBNAIL_HEIGHT)
                .clip(shape)
                .background(Color.Black)
                .border(3.dp, MaterialTheme.colorScheme.outline, shape)
                .semantics { contentDescription = name },
            contentAlignment = Alignment.Center,
        ) {
            Box(
                Modifier.requiredSize(wide, full).graphicsLayer {
                    scaleX = shrink
                    scaleY = shrink
                },
            ) { LockWallpaperScene(draft, photo, music = false) }
            // Over it, so that a tap anywhere opens the editor and nothing inside is pressed.
            Box(Modifier.matchParentSize().clickable(role = Role.Button, onClick = onOpen))
        }
    }
}
