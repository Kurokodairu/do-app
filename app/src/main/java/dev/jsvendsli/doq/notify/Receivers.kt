package dev.jsvendsli.doq.notify

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import dev.jsvendsli.doq.data.Store
import dev.jsvendsli.doq.data.today
import dev.jsvendsli.doq.widget.Widgets
import java.time.LocalDate
import java.time.ZoneId

/** Buttons on notifications: Done, Not today, Later. */
class ActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext
        val id = intent.getStringExtra(Notifications.EXTRA_ID)
        val notifId = intent.getIntExtra(Notifications.EXTRA_NOTIF, -1)
        runAsync {
            val store = Store.get(app)
            when (intent.action) {
                ACTION_DONE -> if (id != null && store.snapshot().find { it.id == id }?.done == false) {
                    store.toggleDone(id)
                }
                ACTION_NOT_TODAY -> if (id != null) store.notToday(id)
                ACTION_NOT_TODAY_ALL -> store.notTodayAll()
                ACTION_LATER -> Nudge.later(app)
            }
            if (notifId != -1) Notifications.cancel(app, notifId)
        }
    }

    companion object {
        const val ACTION_DONE = "dev.jsvendsli.doq.DONE"
        const val ACTION_NOT_TODAY = "dev.jsvendsli.doq.NOT_TODAY"
        const val ACTION_NOT_TODAY_ALL = "dev.jsvendsli.doq.NOT_TODAY_ALL"
        const val ACTION_LATER = "dev.jsvendsli.doq.LATER"
    }
}

/** Wakes up just after midnight so widgets show the new day. */
object Midnight {
    fun schedule(context: Context) {
        val am = context.getSystemService(AlarmManager::class.java) ?: return
        val pi = PendingIntent.getBroadcast(
            context, 200, Intent(context, MidnightReceiver::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val next = LocalDate.now().plusDays(1).atStartOfDay(ZoneId.systemDefault())
            .plusMinutes(1).toInstant().toEpochMilli()
        // Not a wakeup alarm: it's fine if this waits until the screen turns on.
        am.set(AlarmManager.RTC, next, pi)
    }
}

class MidnightReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext
        runAsync {
            try {
                Widgets.refresh(app)
            } finally {
                Midnight.schedule(app)
            }
        }
    }
}

/** Alarms are wiped on reboot and go stale when the clock changes, so set them up again. */
class SystemEventsReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext
        runAsync {
            Nudge.schedule(app)
            Midnight.schedule(app)
            Reminders.rescheduleAll(app, Store.get(app).snapshot())
            Widgets.refresh(app)
        }
    }
}
