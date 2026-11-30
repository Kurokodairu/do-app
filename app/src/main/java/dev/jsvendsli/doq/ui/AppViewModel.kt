package dev.jsvendsli.doq.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import dev.jsvendsli.doq.data.Draft
import dev.jsvendsli.doq.data.Item
import dev.jsvendsli.doq.data.Settings
import dev.jsvendsli.doq.data.SettingsStore
import dev.jsvendsli.doq.data.Store
import dev.jsvendsli.doq.data.comingUp
import dev.jsvendsli.doq.data.doneToday
import dev.jsvendsli.doq.data.Step
import dev.jsvendsli.doq.data.nextSteps
import dev.jsvendsli.doq.data.notToday
import dev.jsvendsli.doq.data.smallStuff
import dev.jsvendsli.doq.data.timelineDated
import dev.jsvendsli.doq.data.timelineUndated
import dev.jsvendsli.doq.data.today
import dev.jsvendsli.doq.notify.CalendarSync
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import android.net.Uri

data class UiState(
    val today: Long = dev.jsvendsli.doq.data.today(),
    val loaded: Boolean = false,
    val comingUp: List<Item> = emptyList(),
    val steps: List<Pair<Item, Step>> = emptyList(),
    val small: List<Item> = emptyList(),
    val notToday: List<Item> = emptyList(),
    val done: List<Item> = emptyList(),
    val dated: List<Item> = emptyList(),
    val undated: List<Item> = emptyList(),
    /** Everything finished in the last month, newest first. */
    val log: List<Item> = emptyList(),
) {
    /** What's in the To do list right now. */
    val listCount get() = comingUp.size + steps.size + small.size
    val timelineCount get() = dated.size + undated.size
}

class AppViewModel(app: Application) : AndroidViewModel(app) {
    private val store = Store.get(app)
    private val settingsStore = SettingsStore.get(app)
    private val day = MutableStateFlow(today())
    private val loaded = MutableStateFlow(false)

    val settings: StateFlow<Settings> = settingsStore.flow

    val state: StateFlow<UiState> = combine(store.items, day, loaded) { items, t, isLoaded ->
        UiState(
            today = t,
            loaded = isLoaded,
            comingUp = items.comingUp(t),
            steps = items.nextSteps(t),
            small = items.smallStuff(t),
            notToday = items.notToday(t),
            done = items.doneToday(t),
            dated = items.timelineDated(t),
            undated = items.timelineUndated(t),
            log = items.filter { it.done }.sortedWith(compareByDescending<Item> { it.doneDay ?: 0L }.thenByDescending { it.createdAt }),
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), UiState())

    init {
        viewModelScope.launch {
            store.load()
            loaded.value = true
        }
    }

    /** Called when the app comes back to the foreground, in case the date changed. */
    fun refreshDay() {
        day.value = today()
    }

    private fun exec(block: suspend Store.() -> Unit) {
        viewModelScope.launch { store.block() }
    }

    fun add(d: Draft) = exec { add(d) }
    fun addAll(ds: List<Draft>) = exec { addAll(ds) }
    fun toggleStep(itemId: String, stepId: String) = exec { toggleStep(itemId, stepId) }
    fun reorder(ids: List<String>) = exec { reorder(ids) }
    fun save(id: String, d: Draft) = exec { save(id, d) }
    fun toggleDone(id: String) = exec { toggleDone(id) }
    fun notToday(id: String) = exec { notToday(id) }
    fun bringBack(id: String) = exec { bringBack(id) }
    fun setFocus(id: String, on: Boolean) = exec { setFocus(id, on) }
    fun delete(id: String) = exec { delete(id) }
    fun restore(item: Item) = exec { restore(item) }

    fun updateSettings(f: (Settings) -> Settings) = settingsStore.update(f)

    fun calendars(): List<CalendarSync.Cal> = CalendarSync.calendars(getApplication<Application>())

    /** Writes a JSON backup to [uri] (picked with the system file dialog). Reports back on the main thread. */
    fun exportTo(uri: Uri, done: (Boolean) -> Unit) = viewModelScope.launch {
        val ok = runCatching {
            val text = store.exportJson()
            withContext(Dispatchers.IO) {
                getApplication<Application>().contentResolver.openOutputStream(uri, "wt")!!.use { it.write(text.toByteArray()) }
            }
        }.isSuccess
        done(ok)
    }

    /** Reads a JSON backup from [uri] and merges it in. Reports how many items came in, or null on failure. */
    fun importFrom(uri: Uri, done: (Int?) -> Unit) = viewModelScope.launch {
        val count = runCatching {
            val text = withContext(Dispatchers.IO) {
                getApplication<Application>().contentResolver.openInputStream(uri)!!.use { it.readBytes().decodeToString() }
            }
            store.importJson(text)
        }.getOrNull()
        done(count)
    }

    fun onCalendarPermissionGranted() = exec { CalendarSync.syncAll(getApplication<Application>(), this) }
}
