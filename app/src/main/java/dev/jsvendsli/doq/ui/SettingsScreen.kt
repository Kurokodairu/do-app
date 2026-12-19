package dev.jsvendsli.doq.ui

import android.content.Intent
import android.provider.Settings as AndroidSettings
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.selection.selectable
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import dev.jsvendsli.doq.glyph.Glyphs
import dev.jsvendsli.doq.R
import dev.jsvendsli.doq.data.Item
import dev.jsvendsli.doq.data.NudgeSlot
import dev.jsvendsli.doq.data.Settings
import dev.jsvendsli.doq.notify.CalendarSync
import dev.jsvendsli.doq.notify.Notifications

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    vm: AppViewModel,
    settings: Settings,
    preview: List<String>,
    soonCount: Int,
    requestCalendar: ((Boolean) -> Unit) -> Unit,
    onOpenLog: () -> Unit,
    onBack: () -> Unit,
) {
    val c = LocalDo.current
    val context = LocalContext.current
    var message by remember { mutableStateOf<String?>(null) }
    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) vm.exportTo(uri) { ok -> message = if (ok) "Backup saved" else "Couldn't save the backup" }
    }
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            vm.importFrom(uri) { n ->
                message = when (n) {
                    null -> "That file isn't a Do? backup"
                    1 -> "Imported 1 item"
                    else -> "Imported $n items"
                }
            }
        }
    }
    var showTime by remember { mutableStateOf(false) }
    var calendars by remember { mutableStateOf<List<CalendarSync.Cal>?>(null) }
    // Re-checked every time you come back, e.g. from the system notification settings.
    var notificationsAllowed by remember { mutableStateOf(Notifications.canPost(context)) }
    LifecycleResumeEffect(Unit) {
        notificationsAllowed = Notifications.canPost(context)
        onPauseOrDispose {}
    }
    val slot = NudgeSlot.entries.find { it.minute == settings.nudgeMinute }

    Column(
        Modifier
            .fillMaxSize()
            .background(c.bg)
            .statusBarsPadding()
            .navigationBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp)
            .padding(bottom = 32.dp),
    ) {
        Row(
            Modifier.height(48.dp).clip(RoundedCornerShape(22.dp))
                .clickable(role = Role.Button, onClick = onBack).padding(end = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            DoIcon(R.drawable.ic_back, c.ink, size = 22)
            Text("Back", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = c.ink)
        }
        Text("Settings", style = PageTitle, color = c.ink, modifier = Modifier.padding(start = 4.dp, top = 4.dp))

        // ---- Daily nudge
        Row(Modifier.fillMaxWidth().padding(top = 22.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).padding(start = 4.dp)) {
                Text("DAILY NUDGE", style = SectionStyle, color = c.muted)
                Text(
                    "One notification a day with what's left to do.",
                    fontSize = 14.sp, color = c.muted, modifier = Modifier.padding(top = 4.dp),
                )
            }
            DoSwitch(settings.nudgeOn, { on -> vm.updateSettings { it.copy(nudgeOn = on) } }, "Daily nudge")
        }

        if (settings.nudgeOn) {
            BoxWithConstraints(Modifier.fillMaxWidth().padding(top = 12.dp)) {
                if (maxWidth < 320.dp * LocalDensity.current.fontScale) {
                    SettingsGroup {
                        NudgeSlot.entries.forEach { s ->
                            SettingsRow(s.label, clock(s.minute), selected = s == slot) {
                                vm.updateSettings { it.copy(nudgeMinute = s.minute) }
                            }
                        }
                    }
                } else {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        NudgeSlot.entries.forEach { s ->
                            val sel = s == slot
                            val color = if (sel) c.onInk else c.ink
                            Column(
                                Modifier.weight(1f).clip(RoundedCornerShape(18.dp))
                                    .background(if (sel) c.ink else c.card)
                                    .selectable(sel, role = Role.RadioButton) {
                                        vm.updateSettings { it.copy(nudgeMinute = s.minute) }
                                    }
                                    .padding(vertical = 14.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Text(s.label, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = color)
                                Text(clock(s.minute), fontFamily = Doto, fontSize = 24.sp, fontWeight = FontWeight.Black, color = color)
                            }
                        }
                    }
                }
            }
            SettingsGroup(Modifier.padding(top = 8.dp)) {
                SettingsRow(
                    title = "Custom time",
                    sub = if (slot == null) clock(settings.nudgeMinute) else null,
                    selected = slot == null,
                    onClick = { showTime = true },
                )
            }

            Text("PREVIEW", style = SectionStyle, color = c.muted, modifier = Modifier.padding(start = 4.dp, top = 20.dp, bottom = 8.dp))
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(c.card).padding(horizontal = 16.dp, vertical = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(Modifier.size(34.dp).clip(CircleShape).background(c.ink), contentAlignment = Alignment.Center) {
                    Text("D?", fontFamily = Doto, fontSize = 14.sp, fontWeight = FontWeight.Black, color = c.onInk)
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text("Do? · ${clock(settings.nudgeMinute)}", fontSize = 12.sp, color = c.muted)
                    val soon = soonCount
                    Text(
                        when (preview.size) {
                            0 -> "Nothing on your list (no notification)"
                            1 -> "1 thing on your list"
                            else -> "${preview.size} things on your list"
                        } + if (soon > 0) " · $soon due soon" else "",
                        fontSize = 15.sp, fontWeight = FontWeight.Bold, color = c.ink,
                    )
                    if (preview.isNotEmpty()) {
                        val lines = preview
                        Text(
                            lines.take(3).joinToString(", ") + if (lines.size > 3) " +${lines.size - 3}" else "",
                            fontSize = 13.sp, color = c.muted,
                        )
                    }
                    Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                        Text("Later", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = c.ink)
                        Text("Not today", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = c.ink)
                    }
                }
            }
            if (!notificationsAllowed) {
                SettingsGroup(Modifier.padding(top = 8.dp)) {
                    SettingsRow(
                        title = "Notifications are off for Do?",
                        sub = "Tap to allow them in system settings",
                        onClick = {
                            context.startActivity(
                                Intent(AndroidSettings.ACTION_APP_NOTIFICATION_SETTINGS)
                                    .putExtra(AndroidSettings.EXTRA_APP_PACKAGE, context.packageName),
                            )
                        },
                    )
                }
            }
        }

        // ---- Calendar & look
        // ---- History and backup
        Text("HISTORY & BACKUP", style = SectionStyle, color = c.muted, modifier = Modifier.padding(start = 4.dp, top = 22.dp, bottom = 8.dp))
        SettingsGroup {
            SettingsRow(title = "Done log", sub = "Everything you finished in the last month", onClick = onOpenLog)
            HorizontalDivider(thickness = 1.dp, color = c.line)
            SettingsRow(
                title = "Export backup", sub = "Save everything as a JSON file",
                onClick = { exportLauncher.launch("do-backup-${java.time.LocalDate.now()}.json") },
            )
            HorizontalDivider(thickness = 1.dp, color = c.line)
            SettingsRow(
                title = "Import backup", sub = "Merge a JSON backup into this phone",
                onClick = { importLauncher.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) },
            )
        }
        message?.let {
            Text(it, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = c.ink, modifier = Modifier.padding(start = 4.dp, top = 8.dp))
        }

        // ---- Glyph
        if (Glyphs.supported) {
            Row(Modifier.fillMaxWidth().padding(top = 22.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f).padding(start = 4.dp)) {
                    Text("GLYPH LIGHTS", style = SectionStyle, color = c.muted)
                    Text(
                        "While Do? is open, the light strip shows how far through today's list you are, and blinks when you tick something off.",
                        fontSize = 14.sp, color = c.muted, modifier = Modifier.padding(top = 4.dp),
                    )
                }
                DoSwitch(
                    settings.glyphOn,
                    { on ->
                        vm.updateSettings { it.copy(glyphOn = on) }
                        if (on) Glyphs.start(context) else Glyphs.stop()
                    },
                    "Glyph lights",
                )
            }
        }

        Text("CALENDAR & LOOK", style = SectionStyle, color = c.muted, modifier = Modifier.padding(start = 4.dp, top = 22.dp, bottom = 8.dp))
        SettingsGroup {
            SettingsRow(
                title = "Calendar",
                sub = settings.calendarName.ifBlank { "Chosen the first time you use “Show in calendar”" },
                onClick = {
                    requestCalendar { granted -> if (granted) calendars = vm.calendars() }
                },
            )
            HorizontalDivider(thickness = 1.dp, color = c.line)
            SettingsRow(
                title = "Theme",
                sub = settings.theme.label,
                onClick = { vm.updateSettings { it.copy(theme = it.theme.next()) } },
            )
        }
        Text(
            "Small stuff stays on your list until it's done. Bigger things with a deadline join the list during their last week. Everything is stored on this phone.",
            fontSize = 13.sp, color = c.muted, modifier = Modifier.padding(start = 4.dp, top = 16.dp),
        )
        Spacer(Modifier.height(24.dp))
    }

    if (showTime) {
        val tp = rememberTimePickerState(settings.nudgeMinute / 60, settings.nudgeMinute % 60, is24Hour = true)
        AlertDialog(
            onDismissRequest = { showTime = false },
            containerColor = if (c.dark) c.card else c.bg,
            confirmButton = {
                TextButton(onClick = {
                    val m = tp.hour * 60 + tp.minute
                    vm.updateSettings { it.copy(nudgeMinute = m, nudgeOn = true) }
                    showTime = false
                }) { Text("OK", color = c.ink, fontWeight = FontWeight.Bold) }
            },
            dismissButton = { TextButton(onClick = { showTime = false }) { Text("Cancel", color = c.muted) } },
            text = { TimePicker(state = tp) },
        )
    }

    calendars?.let { list ->
        AlertDialog(
            onDismissRequest = { calendars = null },
            containerColor = if (c.dark) c.card else c.bg,
            title = { Text("Calendar for Do?", color = c.ink) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    if (list.isEmpty()) Text("No writable calendars on this phone.", color = c.muted)
                    list.forEach { cal ->
                        Column(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable {
                                vm.updateSettings { it.copy(calendarId = cal.id, calendarName = cal.name) }
                                calendars = null
                            }.padding(vertical = 10.dp, horizontal = 4.dp),
                        ) {
                            Text(
                                cal.name, color = c.ink,
                                fontWeight = if (cal.id == settings.calendarId) FontWeight.Bold else FontWeight.Medium,
                            )
                            if (cal.account.isNotBlank()) Text(cal.account, fontSize = 12.sp, color = c.muted)
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { calendars = null }) { Text("Close", color = c.ink) } },
        )
    }
}

@Composable
private fun SettingsGroup(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Column(modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(LocalDo.current.card)) { content() }
}

@Composable
private fun SettingsRow(title: String, sub: String?, selected: Boolean = false, onClick: () -> Unit) {
    val c = LocalDo.current
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 15.sp, fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold, color = c.ink)
            if (sub != null) Text(sub, fontSize = 13.sp, color = c.muted)
        }
        DoIcon(if (selected) R.drawable.ic_check else R.drawable.ic_chevron, c.muted, size = 18,
            contentDescription = if (selected) "Selected" else null)
    }
}
