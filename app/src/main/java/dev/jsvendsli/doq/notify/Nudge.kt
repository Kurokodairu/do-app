package dev.jsvendsli.doq.notify

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import dev.jsvendsli.doq.MainActivity
import dev.jsvendsli.doq.R
import dev.jsvendsli.doq.data.SettingsStore
import dev.jsvendsli.doq.data.Store
import dev.jsvendsli.doq.data.today
import dev.jsvendsli.doq.data.Entry
import dev.jsvendsli.doq.data.listEntries
import dev.jsvendsli.doq.ui.dueIn
import java.time.ZonedDateTime

/** The one daily notification. Alarms are inexact (10-minute window), so no special permission is needed. */
object Nudge {
    private const val WINDOW_MS = 10 * 60_000L

    fun schedule(context: Context) {
        val settings = SettingsStore.get(context).current
        val am = context.getSystemService(AlarmManager::class.java) ?: return
        val pi = pending(context)
        am.cancel(pi)
        if (!settings.nudgeOn) return
        val now = ZonedDateTime.now()
        var at = now.toLocalDate().atStartOfDay(now.zone).plusMinutes(settings.nudgeMinute.toLong())
        if (!at.isAfter(now.plusSeconds(30))) at = at.plusDays(1)
        am.setWindow(AlarmManager.RTC_WAKEUP, at.toInstant().toEpochMilli(), WINDOW_MS, pi)
    }

    private fun pending(context: Context) = PendingIntent.getBroadcast(
        context, 100, Intent(context, NudgeReceiver::class.java),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    /** "Later" on the notification: show it again in a few hours, once. */
    fun later(context: Context, delayMs: Long = 3 * 60 * 60_000L) {
        val am = context.getSystemService(AlarmManager::class.java) ?: return
        val pi = PendingIntent.getBroadcast(
            context, 101, Intent(context, NudgeReceiver::class.java).putExtra(EXTRA_ONCE, true),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        am.setWindow(AlarmManager.RTC_WAKEUP, System.currentTimeMillis() + delayMs, WINDOW_MS, pi)
    }

    const val EXTRA_ONCE = "once"

    suspend fun post(context: Context) {
        val t = today()
        val items = Store.get(context).snapshot()
        val entries = items.listEntries(t)
        val total = entries.size
        if (total == 0) {
            Notifications.cancel(context, Notifications.NUDGE_ID)
            return
        }
        val soon = entries.count { it is Entry.Task && it.item.dueSoon(t) }
        val title = (if (total == 1) "1 thing on your list" else "$total things on your list") +
            if (soon > 0) " · $soon due soon" else ""
        val lines = entries.map { e ->
            when (e) {
                is Entry.NextStep -> "${e.step.title} · ${e.item.title}"
                is Entry.Task -> e.item.title + (e.item.deadline?.let { " · ${dueIn(it, t)}" } ?: "")
            }
        }
        val text = lines.take(3).joinToString(", ") + if (lines.size > 3) " +${lines.size - 3}" else ""
        val inbox = NotificationCompat.InboxStyle().setBigContentTitle(title)
        lines.take(6).forEach { inbox.addLine(it) }
        if (lines.size > 6) inbox.setSummaryText("+${lines.size - 6} more")

        val n = NotificationCompat.Builder(context, Notifications.CHANNEL_NUDGE)
            .setSmallIcon(R.drawable.ic_notif)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(inbox)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setAutoCancel(true)
            .setContentIntent(Notifications.openApp(context, MainActivity.ACTION_OPEN_LIST))
            .addAction(0, "Later", Notifications.action(context, ActionReceiver.ACTION_LATER, null, Notifications.NUDGE_ID))
            .addAction(0, "Not today", Notifications.action(context, ActionReceiver.ACTION_NOT_TODAY_ALL, null, Notifications.NUDGE_ID))
            .build()
        Notifications.post(context, Notifications.NUDGE_ID, n)
    }
}

class NudgeReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext
        val once = intent.getBooleanExtra(Nudge.EXTRA_ONCE, false)
        runAsync {
            try {
                Nudge.post(app)
            } finally {
                // A "Later" repeat doesn't touch the daily schedule.
                if (!once) Nudge.schedule(app)
            }
        }
    }
}
