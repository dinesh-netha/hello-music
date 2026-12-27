package com.music.hellomusic.data.listentogether

import android.app.ActivityManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.music.hellomusic.R

/**
 * Pops up when somebody leaves the party, or this device leaves an empty one.
 *
 * Drawn by the system rather than by the app, so it shows over the full player,
 * over other apps and on the lock screen alike: the person listening is usually
 * looking at one of those. Felt rather than heard, because
 * a sound would duck the music the rest of the party is still hearing.
 */
internal object PartyNotifications {

    fun postLeft(context: Context, member: PartyMember) {
        val name = member.displayName.ifBlank { context.getString(R.string.party_guest_name) }
        show(context, member.memberId, context.getString(R.string.party_member_left, name))
    }

    /** This device left by itself, there being nobody to listen with. */
    fun postEndedAlone(context: Context) =
        show(context, "alone", context.getString(R.string.party_ended_alone))

    private fun show(context: Context, tag: String, text: String) {
        // With the app open a toast is certain to be seen, over the full player as
        // well. Otherwise a notification, unless they are off.
        if (appIsOpen() || !post(context, tag, text)) {
            Handler(Looper.getMainLooper()).post {
                runCatching { Toast.makeText(context, text, Toast.LENGTH_LONG).show() }
            }
        }
    }

    /** Whether the app itself is on screen; playing in the background is not. */
    private fun appIsOpen(): Boolean {
        val process = ActivityManager.RunningAppProcessInfo()
        ActivityManager.getMyMemoryState(process)
        return process.importance == ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND
    }

    /** False when the system will not show it. */
    private fun post(context: Context, tag: String, text: String): Boolean = runCatching {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return false
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL_ID,
                context.getString(R.string.listen_together),
                // High is what makes it pop up instead of waiting in the shade.
                NotificationManager.IMPORTANCE_HIGH,
            ).apply {
                setSound(null, null)
                // Android only pops up a notice that alerts in some way.
                enableVibration(true)
                vibrationPattern = longArrayOf(0L, 40L, 90L, 40L)
                setShowBadge(false)
            },
        )
        if (!NotificationManagerCompat.from(context).areNotificationsEnabled() ||
            manager.getNotificationChannel(CHANNEL_ID)?.importance == NotificationManager.IMPORTANCE_NONE
        ) {
            return false
        }
        val open = context.packageManager.getLaunchIntentForPackage(context.packageName)?.let {
            PendingIntent.getActivity(context, NOTIFICATION_ID, it, PendingIntent.FLAG_IMMUTABLE)
        }
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification_logo)
            .setContentTitle(context.getString(R.string.listen_together))
            .setContentText(text)
            .setContentIntent(open)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_SOCIAL)
            .setAutoCancel(true)
            .setTimeoutAfter(SHOWN_FOR_MS)
            .build()
        // Tagged by member, so two people leaving together are two notices.
        manager.notify(tag, NOTIFICATION_ID, notification)
        true
    }.getOrDefault(false)

    private const val CHANNEL_ID = "listen_together"
    private const val NOTIFICATION_ID = 0x8177

    /** News for a minute; after that the member list says it. */
    private const val SHOWN_FOR_MS = 60_000L
}
