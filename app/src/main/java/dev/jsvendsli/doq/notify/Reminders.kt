package dev.jsvendsli.doq.notify

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.app.NotificationCompat
import dev.jsvendsli.doq.MainActivity
import dev.jsvendsli.doq.R
import dev.jsvendsli.doq.data.Item
import dev.jsvendsli.doq.data.Size
import dev.jsvendsli.doq.data.Store
import dev.jsvendsli.doq.ui.dueIn
import dev.jsvendsli.doq.data.today

/** Optional per-task "extra reminder" alarms. */
object Reminders {
    private const val WINDOW_MS = 5 * 60_000L

    private fun Item.activeReminder(): Long? =
        if (done) null else reminderAt()?.takeIf { it > System.currentTimeMillis() }

    fun reconcile(context: Context, old: List<Item>, new: List<Item>) {
        val oldMap = old.associateBy { it.id }
        val newMap = new.associateBy { it.id }
        for (id in oldMap.keys + newMap.keys) {
            val before = oldMap[id]?.activeReminder()
            val after = newMap[id]?.activeReminder()
            if (before == after) continue
            if (before != null) cancel(context, id)
            if (after != null) schedule(context, id, after)
            if (after == null) Notifications.cancel(context, Notifications.reminderId(id))
        }
    }

    fun rescheduleAll(context: Context, items: List<Item>) {
        items.forEach { item -> item.activeReminder()?.let { schedule(context, item.id, it) } }
    }

    private fun pending(context: Context, id: String, flags: Int): PendingIntent? =
        PendingIntent.getBroadcast(
            context, 0,
            Intent(context, ReminderReceiver::class.java)
                .setData(Uri.parse("doq://reminder/$id"))
                .putExtra(Notifications.EXTRA_ID, id),
            flags or PendingIntent.FLAG_IMMUTABLE,
        )

    private fun schedule(context: Context, id: String, at: Long) {
        val am = context.getSystemService(AlarmManager::class.java) ?: return
        val pi = pending(context, id, PendingIntent.FLAG_UPDATE_CURRENT) ?: return
        am.setWindow(AlarmManager.RTC_WAKEUP, at, WINDOW_MS, pi)
    }

    private fun cancel(context: Context, id: String) {
        val am = context.getSystemService(AlarmManager::class.java) ?: return
        val pi = pending(context, id, PendingIntent.FLAG_NO_CREATE) ?: return
        am.cancel(pi)
        pi.cancel()
    }

    suspend fun post(context: Context, id: String) {
        val item = Store.get(context).snapshot().find { it.id == id } ?: return
        if (item.done) return
        val notifId = Notifications.reminderId(id)
        val t = today()
        val text = when {
            item.note.isNotBlank() -> item.note
            item.deadline != null -> dueIn(item.deadline, t).replaceFirstChar { it.uppercase() }
            else -> "Reminder from Do?"
        }
        val builder = NotificationCompat.Builder(context, Notifications.CHANNEL_REMINDERS)
            .setSmallIcon(R.drawable.ic_notif)
            .setContentTitle(item.title)
            .setContentText(text)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(
                Notifications.openApp(
                    context,
                    if (item.size == Size.BIG && !item.dueSoon(t)) MainActivity.ACTION_OPEN_TIMELINE else MainActivity.ACTION_OPEN_LIST,
                ),
            )
            .addAction(0, "Done", Notifications.action(context, ActionReceiver.ACTION_DONE, id, notifId))
            .addAction(0, "Not today", Notifications.action(context, ActionReceiver.ACTION_NOT_TODAY, id, notifId))
        Notifications.post(context, notifId, builder.build())
    }
}

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getStringExtra(Notifications.EXTRA_ID) ?: return
        val app = context.applicationContext
        runAsync { Reminders.post(app, id) }
    }
}
