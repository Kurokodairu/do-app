package dev.jsvendsli.doq.notify

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationManagerCompat
import dev.jsvendsli.doq.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

object Notifications {
    const val CHANNEL_NUDGE = "nudge"
    const val CHANNEL_REMINDERS = "reminders"
    const val NUDGE_ID = 1

    const val EXTRA_ID = "item_id"
    const val EXTRA_NOTIF = "notif_id"

    fun ensureChannels(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_NUDGE, "Daily nudge", NotificationManager.IMPORTANCE_DEFAULT)
                .apply { description = "One notification a day with what's left to do" }
        )
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_REMINDERS, "Extra reminders", NotificationManager.IMPORTANCE_HIGH)
                .apply { description = "Reminders you set on single tasks" }
        )
    }

    fun canPost(context: Context) = NotificationManagerCompat.from(context).areNotificationsEnabled()

    @SuppressLint("MissingPermission")
    fun post(context: Context, id: Int, notification: Notification) {
        ensureChannels(context)
        if (!canPost(context)) return
        try {
            NotificationManagerCompat.from(context).notify(id, notification)
        } catch (_: SecurityException) {
        }
    }

    fun cancel(context: Context, id: Int) = NotificationManagerCompat.from(context).cancel(id)

    fun reminderId(itemId: String) = (itemId.hashCode() and 0x7fffffff) or 0x100

    fun openApp(context: Context, action: String): PendingIntent = PendingIntent.getActivity(
        context, action.hashCode(),
        Intent(context, MainActivity::class.java).setAction(action)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    fun action(context: Context, action: String, itemId: String?, notifId: Int): PendingIntent =
        PendingIntent.getBroadcast(
            context, (action + (itemId ?: "")).hashCode(),
            Intent(context, ActionReceiver::class.java).setAction(action)
                .putExtra(EXTRA_ID, itemId).putExtra(EXTRA_NOTIF, notifId),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
}

/** Run suspending work from a receiver without the system killing it halfway. */
fun BroadcastReceiver.runAsync(block: suspend () -> Unit) {
    val pending = goAsync()
    CoroutineScope(SupervisorJob() + Dispatchers.Default).launch {
        try {
            block()
        } finally {
            pending.finish()
        }
    }
}
