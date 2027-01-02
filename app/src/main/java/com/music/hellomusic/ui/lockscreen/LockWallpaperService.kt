package com.music.hellomusic.ui.lockscreen

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.music.hellomusic.R
import com.music.hellomusic.data.wallpaper.LockWallpaper
import com.music.hellomusic.data.wallpaper.LockWallpaperImages
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Keeps the wallpaper lock screen going when no music is. Android tells only a
 * running app that the screen has gone off, and only the playback service was
 * ever running for that; this does nothing but listen, and only while a
 * wallpaper is on.
 */
class LockWallpaperService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val watcher by lazy { LockScreenWatcher(this) }
    private var watching = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        try {
            ServiceCompat.startForeground(
                this,
                NOTIFICATION_ID,
                notification(),
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0,
            )
        } catch (e: RuntimeException) {
            // Refused from the background. The next time the app is opened it is asked for again.
            Log.w(TAG, "Not allowed to run in the foreground", e)
            stopSelf()
            return
        }
        watcher.start()
        watching = true
        LockWallpaperImages.warm(this)
        scope.launch { LockWallpaper.config.collect { if (!it.active) stopSelf() } }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int =
        if (watching) START_STICKY else START_NOT_STICKY

    override fun onDestroy() {
        scope.cancel()
        if (watching) watcher.release()
        super.onDestroy()
    }

    private fun notification(): Notification {
        getSystemService(NotificationManager::class.java)?.createNotificationChannel(
            // The quietest there is: no sound, no icon in the status bar, folded away in the shade.
            NotificationChannel(CHANNEL, getString(R.string.wallpaper_service_channel), NotificationManager.IMPORTANCE_MIN)
                .apply { setShowBadge(false) },
        )
        val open = packageManager.getLaunchIntentForPackage(packageName)?.let {
            PendingIntent.getActivity(this, 0, it, PendingIntent.FLAG_IMMUTABLE)
        }
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification_logo)
            .setContentTitle(getString(R.string.wallpaper_service_title))
            .setContentText(getString(R.string.wallpaper_service_text))
            .setContentIntent(open)
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .setVisibility(NotificationCompat.VISIBILITY_SECRET)
            .setShowWhen(false)
            .setOngoing(true)
            .build()
    }

    companion object {
        private const val TAG = "LockWallpaper"
        private const val CHANNEL = "lock_wallpaper"
        private const val NOTIFICATION_ID = 7351

        /** Starts it where it is wanted and allowed. It stops by itself when the wallpaper goes off. */
        fun startIfWanted(context: Context) {
            if (!LockWallpaper.active || !LockScreenAccess.granted(context)) return
            runCatching { ContextCompat.startForegroundService(context, Intent(context, LockWallpaperService::class.java)) }
                .onFailure { Log.w(TAG, "Could not start", it) }
        }
    }
}

/** After the phone restarts, and after the app is updated. */
class LockWallpaperStarter : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED -> LockWallpaperService.startIfWanted(context)
        }
    }
}
