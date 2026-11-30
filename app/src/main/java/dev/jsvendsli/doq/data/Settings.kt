package dev.jsvendsli.doq.data

import android.content.Context
import dev.jsvendsli.doq.notify.Nudge
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class ThemeMode(val label: String) {
    SYSTEM("Follow system"), LIGHT("Light"), DARK("Dark");

    fun next(): ThemeMode = entries[(ordinal + 1) % entries.size]
}

/** The three preset times for the daily nudge. Anything else counts as a custom time. */
enum class NudgeSlot(val label: String, val minute: Int) {
    MORNING("Morning", 8 * 60), AFTERNOON("Afternoon", 13 * 60), EVENING("Evening", 19 * 60);
}

data class Settings(
    val nudgeOn: Boolean = true,
    val nudgeMinute: Int = NudgeSlot.MORNING.minute,
    val calendarId: Long = -1L,
    val calendarName: String = "",
    val theme: ThemeMode = ThemeMode.SYSTEM,
    val glyphOn: Boolean = true,
)

class SettingsStore private constructor(context: Context) {
    private val app = context.applicationContext
    private val prefs = app.getSharedPreferences("settings", Context.MODE_PRIVATE)
    private val _flow = MutableStateFlow(read())
    val flow: StateFlow<Settings> = _flow.asStateFlow()
    val current: Settings get() = _flow.value

    private fun read() = Settings(
        nudgeOn = prefs.getBoolean("nudgeOn", true),
        nudgeMinute = prefs.getInt("nudgeMinute", NudgeSlot.MORNING.minute),
        calendarId = prefs.getLong("calendarId", -1L),
        calendarName = prefs.getString("calendarName", "") ?: "",
        theme = runCatching { ThemeMode.valueOf(prefs.getString("theme", null) ?: "SYSTEM") }
            .getOrDefault(ThemeMode.SYSTEM),
        glyphOn = prefs.getBoolean("glyphOn", true),
    )

    fun update(transform: (Settings) -> Settings) {
        val old = _flow.value
        val new = transform(old)
        if (new == old) return
        _flow.value = new
        prefs.edit()
            .putBoolean("nudgeOn", new.nudgeOn)
            .putInt("nudgeMinute", new.nudgeMinute)
            .putLong("calendarId", new.calendarId)
            .putString("calendarName", new.calendarName)
            .putString("theme", new.theme.name)
            .putBoolean("glyphOn", new.glyphOn)
            .apply()
        if (old.nudgeOn != new.nudgeOn || old.nudgeMinute != new.nudgeMinute) Nudge.schedule(app)
    }

    companion object {
        @Volatile
        private var instance: SettingsStore? = null

        fun get(context: Context): SettingsStore = instance ?: synchronized(this) {
            instance ?: SettingsStore(context).also { instance = it }
        }
    }
}
