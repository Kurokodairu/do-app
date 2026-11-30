package dev.jsvendsli.doq.notify

import android.Manifest
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.provider.CalendarContract.Calendars
import android.provider.CalendarContract.Events
import androidx.core.content.ContextCompat
import dev.jsvendsli.doq.data.Item
import dev.jsvendsli.doq.data.SettingsStore
import dev.jsvendsli.doq.data.Store
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * "Show in calendar": each item with the switch on gets one all-day event in the phone's
 * calendar (Google Calendar included) on its deadline, or on its reminder day if it has no deadline.
 */
object CalendarSync {
    private const val DAY_MS = 86_400_000L

    data class Cal(val id: Long, val name: String, val account: String, val primary: Boolean)

    fun hasPermission(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_CALENDAR) ==
            PackageManager.PERMISSION_GRANTED &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CALENDAR) ==
            PackageManager.PERMISSION_GRANTED

    fun calendars(context: Context): List<Cal> {
        if (!hasPermission(context)) return emptyList()
        val out = mutableListOf<Cal>()
        val projection = arrayOf(
            Calendars._ID, Calendars.CALENDAR_DISPLAY_NAME, Calendars.ACCOUNT_NAME, Calendars.IS_PRIMARY,
        )
        runCatching {
            context.contentResolver.query(
                Calendars.CONTENT_URI, projection,
                "${Calendars.CALENDAR_ACCESS_LEVEL} >= ? AND ${Calendars.VISIBLE} = 1",
                arrayOf(Calendars.CAL_ACCESS_CONTRIBUTOR.toString()), null,
            )?.use { c ->
                while (c.moveToNext()) {
                    out += Cal(
                        id = c.getLong(0),
                        name = c.getString(1) ?: "Calendar",
                        account = c.getString(2) ?: "",
                        primary = !c.isNull(3) && c.getInt(3) == 1,
                    )
                }
            }
        }
        return out.sortedByDescending { it.primary }
    }

    /** The calendar chosen in Settings, or the primary one, remembered for next time. */
    private fun resolveCalendar(context: Context): Long? {
        val settings = SettingsStore.get(context)
        val all = calendars(context)
        all.find { it.id == settings.current.calendarId }?.let { return it.id }
        val pick = all.firstOrNull() ?: return null
        settings.update { it.copy(calendarId = pick.id, calendarName = pick.name) }
        return pick.id
    }

    /** Call after the calendar permission is granted, to add events for items already switched on. */
    suspend fun syncAll(context: Context, store: Store) {
        val items = store.snapshot()
        reconcile(context, store, items, items)
    }

    suspend fun reconcile(context: Context, store: Store, old: List<Item>, new: List<Item>) =
        withContext(Dispatchers.IO) {
            if (!hasPermission(context)) return@withContext
            val oldMap = old.associateBy { it.id }
            val newIds = new.mapTo(HashSet()) { it.id }
            // Looked up at most once per sync, and only if something needs a new event.
            val calendarId by lazy { resolveCalendar(context) }

            for (o in old) {
                val eventId = o.calendarEventId
                if (o.id !in newIds && eventId != null) delete(context, eventId)
            }

            for (n in new) {
                val o = oldMap[n.id]
                val eventId = n.calendarEventId
                val wanted = n.inCalendar && n.calendarDay() != null
                when {
                    !wanted && eventId != null -> {
                        delete(context, eventId)
                        store.setCalendarEvent(n.id, null)
                    }
                    wanted && eventId == null -> {
                        val calId = calendarId ?: continue
                        insert(context, calId, n)?.let { store.setCalendarEvent(n.id, it) }
                    }
                    wanted && eventId != null && o != null && o.affectsEvent(n) ->
                        update(context, eventId, n)
                }
            }
        }

    private fun Item.affectsEvent(other: Item) =
        title != other.title || note != other.note || done != other.done ||
            calendarDay() != other.calendarDay() || (deadline == null) != (other.deadline == null)

    private fun values(item: Item): ContentValues {
        val start = (item.calendarDay() ?: 0L) * DAY_MS
        return ContentValues().apply {
            put(Events.TITLE, (if (item.done) "✓ " else "") + item.title)
            put(
                Events.DESCRIPTION,
                buildString {
                    if (item.note.isNotBlank()) appendLine(item.note)
                    append(if (item.deadline != null) "Deadline · from Do?" else "From Do?")
                },
            )
            // All-day events must be in UTC, starting at UTC midnight.
            put(Events.ALL_DAY, 1)
            put(Events.EVENT_TIMEZONE, "UTC")
            put(Events.DTSTART, start)
            put(Events.DTEND, start + DAY_MS)
        }
    }

    private fun insert(context: Context, calendarId: Long, item: Item): Long? = runCatching {
        val v = values(item).apply { put(Events.CALENDAR_ID, calendarId) }
        context.contentResolver.insert(Events.CONTENT_URI, v)?.let { ContentUris.parseId(it) }
    }.getOrNull()

    private fun update(context: Context, eventId: Long, item: Item) {
        runCatching {
            context.contentResolver.update(
                ContentUris.withAppendedId(Events.CONTENT_URI, eventId), values(item), null, null,
            )
        }
    }

    private fun delete(context: Context, eventId: Long) {
        runCatching {
            context.contentResolver.delete(ContentUris.withAppendedId(Events.CONTENT_URI, eventId), null, null)
        }
    }
}
