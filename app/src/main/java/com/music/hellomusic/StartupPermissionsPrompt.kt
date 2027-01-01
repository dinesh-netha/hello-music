package com.music.hellomusic

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.core.content.ContextCompat
import com.music.hellomusic.ui.components.ConfirmationAlert
import dev.chrisbanes.haze.HazeState

/**
 * Prompts once per app session when opening the app if runtime permissions
 * (Notifications, Audio/Storage, Bluetooth) are missing.
 */
@Composable
internal fun StartupPermissionsPrompt(hazeState: HazeState) {
    val context = LocalContext.current
    var checkedOnLaunch by rememberSaveable { mutableStateOf(false) }
    var showRuntimeDialog by remember { mutableStateOf(false) }
    var missingPermissions by remember { mutableStateOf<List<String>>(emptyList()) }

    val launcher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) {
        showRuntimeDialog = false
    }

    LaunchedEffect(Unit) {
        if (checkedOnLaunch) return@LaunchedEffect
        checkedOnLaunch = true
        val missing = collectMissingRuntimePermissions(context)
        if (missing.isNotEmpty()) {
            missingPermissions = missing
            showRuntimeDialog = true
        }
    }

    if (showRuntimeDialog) {
        ConfirmationAlert(
            hazeState = hazeState,
            title = stringResource(R.string.startup_permissions_title),
            description = stringResource(R.string.startup_permissions_message),
            confirmLabel = stringResource(R.string.allow),
            onConfirm = {
                showRuntimeDialog = false
                launcher.launch(missingPermissions.toTypedArray())
            },
            onDismiss = {
                showRuntimeDialog = false
            },
        )
    }
}

private fun collectMissingRuntimePermissions(context: Context): List<String> {
    val requested = buildList {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            add(Manifest.permission.POST_NOTIFICATIONS)
            add(Manifest.permission.READ_MEDIA_AUDIO)
        } else {
            add(Manifest.permission.READ_EXTERNAL_STORAGE)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            add(Manifest.permission.BLUETOOTH_CONNECT)
        }
    }
    return requested.filter { perm ->
        ContextCompat.checkSelfPermission(context, perm) != PackageManager.PERMISSION_GRANTED
    }
}
