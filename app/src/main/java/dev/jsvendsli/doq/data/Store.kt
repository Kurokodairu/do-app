package dev.jsvendsli.doq.data

import android.content.Context
import dev.jsvendsli.doq.notify.CalendarSync
import dev.jsvendsli.doq.notify.Reminders
import dev.jsvendsli.doq.widget.Widgets
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.io.File
import java.time.LocalDate
import java.util.UUID

fun today(): Long = LocalDate.now().toEpochDay()

/**
 * All items, kept in one small JSON file in app storage. Shared by the app, the widgets and
 * the notification actions (they all run in the same process).
 */
class Store private constructor(private val app: Context) {

    private val file = File(app.filesDir, "items.json")
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = false }
    private val serializer = ListSerializer(Item.serializer())
    private val mutex = Mutex()
    private val _items = MutableStateFlow<List<Item>>(emptyList())
    val items: StateFlow<List<Item>> = _items.asStateFlow()

    @Volatile
    private var loaded = false

    suspend fun load() {
        if (loaded) return
        mutex.withLock {
            if (loaded) return
            val list = withContext(Dispatchers.IO) { readFile() }
            // Finished items stay in the done log for a month, then get cleaned up.
            val cutoff = today() - 30
            _items.value = list.filterNot { it.done && (it.doneDay ?: 0L) < cutoff }
            loaded = true
        }
    }

    suspend fun snapshot(): List<Item> {
        load(); return _items.value
    }

    private fun readFile(): List<Item> {
        if (!file.exists()) return emptyList()
        return try {
            json.decodeFromString(serializer, file.readText())
        } catch (e: Exception) {
            // Keep the broken file around instead of silently overwriting it.
            file.renameTo(File(app.filesDir, "items.broken-${System.currentTimeMillis()}.json"))
            emptyList()
        }
    }

    private fun writeFile(list: List<Item>) {
        val tmp = File(app.filesDir, "items.json.tmp")
        tmp.writeText(json.encodeToString(serializer, list))
        if (!tmp.renameTo(file)) {
            file.delete(); tmp.renameTo(file)
        }
    }

    private suspend fun update(transform: (List<Item>) -> List<Item>) {
        load()
        val change: Pair<List<Item>, List<Item>> = mutex.withLock {
            val old = _items.value
            val new = transform(old)
            if (new == old) return
            _items.value = new
            withContext(Dispatchers.IO) { writeFile(new) }
            old to new
        }
        afterChange(change.first, change.second)
    }

    private suspend fun afterChange(old: List<Item>, new: List<Item>) {
        runCatching { Reminders.reconcile(app, old, new) }
        runCatching { CalendarSync.reconcile(app, this, old, new) }
        runCatching { Widgets.refresh(app) }
    }

    private suspend fun edit(id: String, f: (Item) -> Item) =
        update { list -> list.map { if (it.id == id) f(it) else it } }

    // ---- Operations ----

    suspend fun add(d: Draft) {
        if (d.title.isBlank()) return
        val item = Item(id = newId(), title = "").applyDraft(d)
        update { it + item }
    }

    /** Several at once, e.g. from a pasted or shared list. */
    suspend fun addAll(drafts: List<Draft>) {
        val new = drafts.filter { it.title.isNotBlank() }.map { Item(id = newId(), title = "").applyDraft(it) }
        if (new.isNotEmpty()) update { it + new }
    }

    suspend fun toggleStep(itemId: String, stepId: String) = edit(itemId) { item ->
        item.copy(steps = item.steps.map { if (it.id == stepId) it.copy(done = !it.done) else it })
    }

    /** After a drag in To do: [ids] is the new top-to-bottom order of the small stuff. */
    suspend fun reorder(ids: List<String>) {
        val position = ids.withIndex().associate { (i, id) -> id to i.toLong() }
        update { list -> list.map { item -> position[item.id]?.let { item.copy(order = it) } ?: item } }
    }

    suspend fun exportJson(): String = json.encodeToString(serializer, snapshot())

    /**
     * Merges a backup in: items with the same id are replaced, new ones are added.
     * Calendar links from another phone mean nothing here, so they're dropped and recreated.
     * Returns how many items were imported.
     */
    suspend fun importJson(text: String): Int {
        val incoming = json.decodeFromString(serializer, text)
        update { list ->
            val existing = list.associateBy { it.id }
            val merged = incoming.map { it.copy(calendarEventId = existing[it.id]?.calendarEventId) }
            val ids = merged.mapTo(HashSet()) { it.id }
            list.filterNot { it.id in ids } + merged
        }
        return incoming.size
    }

    suspend fun save(id: String, d: Draft) {
        if (d.title.isBlank()) return
        edit(id) { it.applyDraft(d) }
    }

    suspend fun toggleDone(id: String) = update { list ->
        val item = list.find { it.id == id } ?: return@update list
        val t = today()
        if (item.done) {
            // Undo: reopen, and drop the repeat copy if it hasn't been touched.
            list.filterNot { it.id == item.nextId && !it.done }
                .map { if (it.id == id) it.copy(done = false, doneDay = null, nextId = null) else it }
        } else {
            val next = item.nextRepeat(t)
            list.map {
                if (it.id == id) it.copy(done = true, doneDay = t, nextId = next?.id, focusDay = null) else it
            } + listOfNotNull(next)
        }
    }

    /** Swipe left in To do: hide it until tomorrow. Nothing else changes. */
    suspend fun notToday(id: String) = edit(id) { it.copy(snoozedUntil = today() + 1, focusDay = null) }

    /** "Not today" for everything in the list (from the daily notification). */
    suspend fun notTodayAll() {
        val t = today()
        val ids = snapshot().listEntries(t).mapTo(HashSet()) { it.item.id }
        update { list -> list.map { if (it.id in ids) it.copy(snoozedUntil = t + 1, focusDay = null) else it } }
    }

    suspend fun bringBack(id: String) = edit(id) { it.copy(snoozedUntil = null) }

    /** Pull a Timeline item into today's To do list, or send it back. */
    suspend fun setFocus(id: String, on: Boolean) =
        edit(id) { it.copy(focusDay = if (on) today() else null, snoozedUntil = if (on) null else it.snoozedUntil) }

    suspend fun delete(id: String) = update { list -> list.filterNot { it.id == id } }

    /**
     * Undo. If the item still exists its calendar event is kept; if it was deleted the old event
     * is gone too, so a fresh one gets created.
     */
    suspend fun restore(item: Item) = update { list ->
        val current = list.find { it.id == item.id }
        list.filterNot { it.id == item.id } + item.copy(calendarEventId = current?.calendarEventId)
    }

    /** Used by [CalendarSync] to remember which calendar event belongs to an item. */
    suspend fun setCalendarEvent(id: String, eventId: Long?) =
        edit(id) { it.copy(calendarEventId = eventId) }

    private fun Item.nextRepeat(today: Long): Item? {
        if (repeat == Repeat.NONE) return null
        fun after(day: Long): Long {
            var d = LocalDate.ofEpochDay(day)
            do {
                d = repeat.advance(d)
            } while (d.toEpochDay() <= today)
            return d.toEpochDay()
        }
        val newDeadline = deadline?.let(::after)
        val newRemind = when {
            remindDay == null -> null
            deadline != null && newDeadline != null -> remindDay + (newDeadline - deadline)
            else -> after(remindDay)
        }
        return copy(
            id = newId(), done = false, doneDay = null, nextId = null, calendarEventId = null,
            snoozedUntil = null, focusDay = null,
            waitUntil = repeat.advance(LocalDate.ofEpochDay(today)).toEpochDay(),
            deadline = newDeadline, remindDay = newRemind, steps = steps.map { it.copy(done = false) },
            createdAt = System.currentTimeMillis(), createdDay = today,
        )
    }

    companion object {
        @Volatile
        private var instance: Store? = null

        fun get(context: Context): Store = instance ?: synchronized(this) {
            instance ?: Store(context.applicationContext).also { instance = it }
        }

        fun newId() = UUID.randomUUID().toString()
    }
}
