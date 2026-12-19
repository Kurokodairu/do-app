package dev.jsvendsli.doq.ui

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.IconButton
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.jsvendsli.doq.R
import dev.jsvendsli.doq.data.Draft
import dev.jsvendsli.doq.data.Item
import dev.jsvendsli.doq.data.Repeat
import dev.jsvendsli.doq.data.Size
import dev.jsvendsli.doq.data.Parsed
import dev.jsvendsli.doq.data.Parser
import dev.jsvendsli.doq.data.Step
import dev.jsvendsli.doq.data.Store
import androidx.compose.foundation.layout.size
import androidx.compose.ui.text.style.TextDecoration
import java.time.LocalDate
import java.time.LocalTime
import dev.jsvendsli.doq.data.toDraft
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val DAY_MS = 86_400_000L

private enum class Picker { DEADLINE, REMIND_DAY, REMIND_TIME }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ItemSheet(
    request: SheetRequest,
    today: Long,
    requestCalendar: ((Boolean) -> Unit) -> Unit,
    onDismiss: () -> Unit,
    onAdd: (List<Draft>) -> Unit,
    onSave: (Item, Draft) -> Unit,
    onDelete: (Item) -> Unit,
) {
    val c = LocalDo.current
    val editing = request.item
    val initial = remember {
        editing?.toDraft() ?: Draft(title = request.prefill, note = request.prefillNote, size = request.defaultSize)
    }

    var title by remember { mutableStateOf(TextFieldValue(initial.title, TextRange(initial.title.length))) }
    var note by remember { mutableStateOf(initial.note) }
    var size by remember { mutableStateOf(initial.size) }
    var deadline by remember { mutableStateOf(initial.deadline) }
    var remindDay by remember { mutableStateOf(initial.remindDay) }
    var remindMinute by remember { mutableStateOf(initial.remindMinute) }
    var repeat by remember { mutableStateOf(initial.repeat) }
    var inCalendar by remember { mutableStateOf(initial.inCalendar) }
    var steps by remember { mutableStateOf(initial.steps) }
    var newStep by remember { mutableStateOf("") }
    var pendingReminderDay by remember { mutableStateOf<Long?>(null) }
    var sizeTouched by remember { mutableStateOf(false) }
    var picker by remember { mutableStateOf<Picker?>(null) }
    var added by remember { mutableIntStateOf(0) }

    var expanded by remember { mutableStateOf(editing != null) }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    val focus = remember { FocusRequester() }
    // Natural typing (only when adding): "lab report fri", "trip by 15 dec\n- book flights".
    val parsed = remember(title.text, editing) {
        if (editing != null || title.text.isBlank()) emptyList()
        else Parser.parseMany(title.text, LocalDate.now(), LocalTime.now().let { it.hour * 60 + it.minute })
    }
    val single = parsed.singleOrNull()
    fun sizeFor(p: Parsed) = when {
        p.sizeExplicit -> p.size
        sizeTouched -> size
        p.size == Size.BIG -> Size.BIG
        else -> size
    }
    val big = (single?.let { sizeFor(it) } ?: size) == Size.BIG

    fun savedSteps() = appendStep(steps, newStep)

    fun draft() = Draft(
        title = title.text, note = note, size = size, deadline = deadline,
        remindDay = remindDay, remindMinute = remindMinute, repeat = repeat, inCalendar = inCalendar, steps = savedSteps(),
    )

    /** Turns what was typed into drafts: one with your manual settings filled in, or several from a list. */
    fun drafts(): List<Draft> = when {
        parsed.size > 1 -> parsed.map { p ->
            Draft(
                title = p.title, size = sizeFor(p), deadline = p.deadline, remindDay = p.remindDay,
                remindMinute = p.remindMinute, repeat = p.repeat, inCalendar = inCalendar,
                steps = p.steps.map { Step(Store.newId(), it) },
            )
        }
        single != null -> listOf(
            Draft(
                title = single.title, note = note, size = sizeFor(single),
                deadline = single.deadline ?: deadline,
                remindDay = if (single.remindMinute != null) single.remindDay else remindDay,
                remindMinute = single.remindMinute ?: remindMinute,
                repeat = if (single.repeat != Repeat.NONE) single.repeat else repeat,
                inCalendar = inCalendar,
                steps = savedSteps() + single.steps.map { Step(Store.newId(), it) },
            ),
        )
        else -> emptyList()
    }

    fun close() {
        scope.launch { sheetState.hide() }.invokeOnCompletion { onDismiss() }
    }

    fun submit(keepOpen: Boolean) {
        if (title.text.isBlank()) {
            if (!keepOpen) close()
            return
        }
        if (editing != null) {
            onSave(editing, draft()); close()
        } else {
            val ds = drafts()
            onAdd(ds); added += ds.size
            if (keepOpen) {
                // Ready for the next one: same size, everything else fresh.
                title = TextFieldValue(""); note = ""
                deadline = null; remindDay = null; remindMinute = null; repeat = Repeat.NONE; inCalendar = false
                steps = emptyList(); newStep = ""
            } else {
                close()
            }
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = if (c.dark) c.card else c.bg,
        dragHandle = { BottomSheetDefaults.DragHandle(color = c.ring.copy(alpha = 0.5f)) },
    ) {
        val focusManager = LocalFocusManager.current
        val keyboard = LocalSoftwareKeyboardController.current
        fun dismissKeyboard() {
            focusManager.clearFocus()
            keyboard?.hide()
        }
        Column(Modifier.fillMaxWidth().imePadding()) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 16.dp),
            ) {
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Chip("Task", !big) { size = Size.SMALL; sizeTouched = true }
                    Chip("Project", big) { size = Size.BIG; sizeTouched = true }
                    if (!expanded && parsed.size <= 1) {
                        IconButton(onClick = { dismissKeyboard(); picker = Picker.DEADLINE }) {
                            DoIcon(R.drawable.ic_flag, if (deadline != null) c.redText else c.ink, 21, "Deadline")
                        }
                        IconButton(onClick = { dismissKeyboard(); picker = Picker.REMIND_DAY }) {
                            DoIcon(R.drawable.ic_bell, if (remindMinute != null) c.redText else c.ink, 21, "Reminder")
                        }
                    }
                }

                BasicTextField(
                    value = title,
                    onValueChange = { title = it },
                    textStyle = TextStyle(fontSize = 24.sp, fontWeight = FontWeight.Bold, color = c.ink),
                    cursorBrush = SolidColor(c.ink),
                    maxLines = 8,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { submit(keepOpen = editing == null) }),
                    modifier = Modifier.fillMaxWidth().padding(top = 14.dp).focusRequester(focus),
                    decorationBox = { inner ->
                        Box {
                            if (title.text.isEmpty()) {
                                Text(
                                    if (big) "Project name" else "What needs doing?",
                                    fontSize = 24.sp, fontWeight = FontWeight.Bold, color = c.muted.copy(alpha = 0.55f),
                                )
                            }
                            inner()
                        }
                    },
                )
                BasicTextField(
                    value = note,
                    onValueChange = { note = it },
                    textStyle = TextStyle(fontSize = 15.sp, color = c.muted),
                    cursorBrush = SolidColor(c.ink),
                    maxLines = 4,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    modifier = Modifier.fillMaxWidth().padding(top = 10.dp).heightIn(min = 32.dp),
                    decorationBox = { inner ->
                        Box {
                            if (note.isEmpty()) Text("Add a note", fontSize = 15.sp, color = c.muted.copy(alpha = 0.7f))
                            inner()
                        }
                    },
                )

                if (parsed.isNotEmpty()) UnderstoodRow(parsed, single, big, today)

                if (!expanded) {
                    deadline?.let { Text(deadlineText(it, today), fontSize = 14.sp, color = c.ink) }
                    val minute = remindMinute
                    val day = remindDay
                    if (minute != null && day != null) {
                        Text("Reminder · ${dayLabel(day, today)} at ${clock(minute)}", fontSize = 14.sp, color = c.ink)
                    }
                }
                if (expanded) {
                    if (big || steps.isNotEmpty() || newStep.isNotBlank()) {
                        StepsEditor(steps, newStep, { newStep = it }) { steps = it }
                    }

                    Column(
                        Modifier.padding(top = 16.dp).fillMaxWidth().clip(RoundedCornerShape(18.dp))
                            .background(if (c.dark) c.bg else c.card),
                    ) {
                        val dl = deadline
                        OptionRow(
                            icon = R.drawable.ic_flag, iconTint = c.ink, title = "Deadline",
                            sub = if (dl == null) "None" else deadlineText(dl, today),
                            checked = dl != null,
                            onCheck = { on ->
                                if (on) {
                                    picker = Picker.DEADLINE
                                } else {
                                    deadline = null
                                }
                            },
                            onClick = if (dl != null) ({ picker = Picker.DEADLINE }) else null,
                        )
                        Divider()
                        val minute = remindMinute
                        val rDay = remindDay
                        OptionRow(
                            icon = R.drawable.ic_bell, iconTint = c.ink, title = "Reminder",
                            sub = if (minute == null || rDay == null) "Off"
                            else "${dayLabel(rDay, today)} at ${clock(minute)}",
                            checked = minute != null && rDay != null,
                            onCheck = { on ->
                                if (on) {
                                    picker = Picker.REMIND_DAY
                                } else {
                                    remindDay = null; remindMinute = null
                                }
                            },
                            onClick = if (minute != null) ({ picker = Picker.REMIND_DAY }) else null,
                        )
                        Divider()
                        OptionRow(
                            icon = R.drawable.ic_repeat, iconTint = c.ink, title = "Repeat",
                            sub = if (repeat == Repeat.NONE) "Never · tap to change" else "${repeat.label} · comes back after you tick it",
                            checked = null,
                            onClick = { repeat = repeat.next() },
                        )
                        Divider()
                        OptionRow(
                            icon = R.drawable.ic_calendar, iconTint = c.ink, title = "Show in calendar",
                            sub = when {
                                !inCalendar -> "Off"
                                deadline != null -> "On the deadline day"
                                remindDay != null -> "On the reminder day"
                                else -> "Needs a deadline or a reminder"
                            },
                            checked = inCalendar,
                            onCheck = { on ->
                                if (on) {
                                    requestCalendar { granted -> inCalendar = granted }
                                } else {
                                    inCalendar = false
                                }
                            },
                        )
                    }
                }

            }
            HorizontalDivider(color = c.line)
            Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                if (editing != null) {
                    TextButton(onClick = { onDelete(editing); close() }) {
                        Text("Delete", color = c.redText, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                    }
                } else {
                    TextButton(onClick = {
                        dismissKeyboard()
                        expanded = !expanded
                    }) {
                        Text(
                            when {
                                expanded -> "Less"
                                big -> "Checklist & details"
                                else -> "Details"
                            },
                            color = c.ink, fontWeight = FontWeight.Bold,
                        )
                    }
                }
                Spacer(Modifier.weight(1f))
                if (added > 0 && !big) {
                    Text("$added added", color = c.muted, fontSize = 13.sp, modifier = Modifier.padding(end = 8.dp))
                }
                Button(
                    onClick = { submit(keepOpen = false) },
                    enabled = title.text.isNotBlank() || (editing == null && added > 0),
                    shape = RoundedCornerShape(27.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = c.ink, contentColor = c.onInk),
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text(
                        when {
                            editing != null -> "Save"
                            added > 0 && title.text.isBlank() -> "Done"
                            parsed.size > 1 -> "Add ${parsed.size}"
                            else -> "Add"
                        },
                        fontSize = 16.sp, fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 10.dp),
                    )
                }
            }
        }
        LaunchedEffect(Unit) {
            if (editing == null) {
                delay(250)
                runCatching { focus.requestFocus() }
            }
        }
    }

    // ---- Pickers
    val current = picker
    if (current == Picker.REMIND_TIME) {
        val start = remindMinute ?: (9 * 60)
        val tp = rememberTimePickerState(initialHour = start / 60, initialMinute = start % 60, is24Hour = true)
        AlertDialog(
            onDismissRequest = { picker = null },
            containerColor = if (c.dark) c.card else c.bg,
            confirmButton = {
                TextButton(onClick = {
                    remindDay = pendingReminderDay
                    remindMinute = tp.hour * 60 + tp.minute
                    picker = null
                }) {
                    Text("OK", color = c.ink, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = { TextButton(onClick = { picker = null }) { Text("Cancel", color = c.muted) } },
            text = { TimePicker(state = tp) },
        )
    } else if (current != null) {
        key(current) {
            val initialDay = when (current) {
                Picker.DEADLINE -> deadline ?: (today + if (big) 14 else 1)
                else -> remindDay ?: deadline?.minus(1) ?: today
            }
            val dp = rememberDatePickerState(
                initialSelectedDateMillis = initialDay.coerceAtLeast(today) * DAY_MS,
                selectableDates = object : SelectableDates {
                    override fun isSelectableDate(utcTimeMillis: Long) = utcTimeMillis >= today * DAY_MS
                },
            )
            DatePickerDialog(
                onDismissRequest = { picker = null },
                confirmButton = {
                    TextButton(enabled = dp.selectedDateMillis != null, onClick = {
                        val d = dp.selectedDateMillis?.let { Math.floorDiv(it, DAY_MS) }
                        if (d != null) {
                            if (current == Picker.DEADLINE) deadline = d else pendingReminderDay = d
                        }
                        // Picking a reminder day goes straight on to the time.
                        picker = if (current == Picker.REMIND_DAY) Picker.REMIND_TIME else null
                    }) { Text("OK", color = c.ink, fontWeight = FontWeight.Bold) }
                },
                dismissButton = { TextButton(onClick = { picker = null }) { Text("Cancel", color = c.muted) } },
            ) {
                DatePicker(state = dp)
            }
        }
    }
}

@Composable
private fun Chip(text: String, selected: Boolean, onClick: () -> Unit) {
    val c = LocalDo.current
    val shape = RoundedCornerShape(20.dp)
    Box(
        Modifier
            .height(48.dp)
            .clip(shape)
            .background(if (selected) c.ink else Color.Transparent)
            .border(1.5.dp, if (selected) c.ink else c.line, shape)
            .selectable(selected, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text, fontSize = 14.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
            color = if (selected) c.onInk else c.ink,
        )
    }
}

@Composable
private fun OptionRow(
    @DrawableRes icon: Int,
    iconTint: Color,
    title: String,
    sub: String,
    checked: Boolean?,
    onCheck: (Boolean) -> Unit = {},
    onClick: (() -> Unit)? = null,
) {
    val c = LocalDo.current
    Row(
        Modifier
            .fillMaxWidth()
            .clickable {
                if (onClick != null) onClick() else if (checked != null) onCheck(!checked)
            }
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        DoIcon(icon, iconTint, size = 20)
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = c.ink)
            Text(sub, fontSize = 13.sp, color = c.muted)
        }
        if (checked != null) {
            DoSwitch(checked, onCheck, title)
        } else {
            DoIcon(R.drawable.ic_chevron, c.muted, size = 18)
        }
    }
}

@Composable
private fun Divider() {
    HorizontalDivider(Modifier.padding(start = 46.dp), thickness = 1.dp, color = LocalDo.current.line)
}

/** "Understood: Timeline · Due Fri 4 Dec · 2 steps", so you can see what the typing turned into. */
@Composable
private fun UnderstoodRow(parsed: List<Parsed>, single: Parsed?, big: Boolean, today: Long) {
    val c = LocalDo.current
    val bits = buildList {
        if (parsed.size > 1) {
            add("${parsed.size} items")
            val bigCount = parsed.count { it.size == Size.BIG }
            if (bigCount > 0) add("$bigCount projects")
        } else if (single != null) {
            add(if (big) "Project" else "Task")
            single.deadline?.let { add(deadlineText(it, today)) }
            if (single.remindMinute != null && single.remindDay != null) {
                add("Reminder ${dayLabel(single.remindDay, today).lowercase()} ${clock(single.remindMinute)}")
            }
            if (single.repeat != Repeat.NONE) add(single.repeat.label)
            if (single.steps.isNotEmpty()) add("${single.steps.size} steps")
        }
    }
    // Only worth showing when it understood something beyond the plain title.
    if (parsed.size == 1 && bits.size <= 1 && !big) return
    Row(
        Modifier.padding(top = 12.dp).horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        DoIcon(R.drawable.ic_check, c.muted, size = 14)
        bits.forEach { bit ->
            Box(
                Modifier.clip(RoundedCornerShape(10.dp)).background(if (c.dark) c.bg else c.card)
                    .padding(horizontal = 10.dp, vertical = 5.dp),
            ) { Text(bit, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = c.ink) }
        }
    }
}

internal fun appendStep(steps: List<Step>, text: String): List<Step> {
    val title = text.trim()
    return if (title.isEmpty()) steps else steps + Step(Store.newId(), title.replaceFirstChar { it.uppercase() })
}

@Composable
private fun StepsEditor(
    steps: List<Step>,
    newStep: String,
    onTextChange: (String) -> Unit,
    onChange: (List<Step>) -> Unit,
) {
    val c = LocalDo.current
    val checklist = rememberLazyListState()
    val scope = rememberCoroutineScope()
    fun addStep() {
        if (newStep.isBlank()) return
        onChange(appendStep(steps, newStep))
        scope.launch { checklist.scrollToItem(steps.size) }
        onTextChange("")
    }
    Row(
        Modifier.fillMaxWidth().padding(top = 16.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("CHECKLIST", style = SectionStyle, color = c.muted, modifier = Modifier.weight(1f))
        if (steps.isNotEmpty()) {
            Text("${steps.count { it.done }} of ${steps.size} done", color = c.muted, fontSize = 13.sp)
        }
    }
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(if (c.dark) c.bg else c.card)
            .padding(vertical = 4.dp),
    ) {
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            BasicTextField(
                value = newStep,
                onValueChange = onTextChange,
                textStyle = TextStyle(fontSize = 15.sp, color = c.ink),
                cursorBrush = SolidColor(c.ink),
                singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Next),
                keyboardActions = KeyboardActions(onNext = { addStep() }, onDone = { addStep() }),
                modifier = Modifier.weight(1f).padding(vertical = 14.dp),
                decorationBox = { inner ->
                    Box {
                        if (newStep.isEmpty()) Text("Add a step", fontSize = 15.sp, color = c.muted.copy(alpha = 0.7f))
                        inner()
                    }
                },
            )
            IconButton(onClick = ::addStep, enabled = newStep.isNotBlank()) {
                DoIcon(R.drawable.ic_plus, if (newStep.isBlank()) c.ring else c.ink, 22, "Add step")
            }
        }
        if (steps.isNotEmpty()) {
            HorizontalDivider(color = c.line)
            LazyColumn(
                state = checklist,
                modifier = Modifier.fillMaxWidth().heightIn(max = 280.dp),
            ) {
                items(steps, key = { it.id }) { step ->
                    Row(Modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        DoneCircle(step.done, step.title) { onChange(steps.map { if (it.id == step.id) it.copy(done = !it.done) else it }) }
                        Text(
                            step.title, modifier = Modifier.weight(1f), fontSize = 15.sp,
                            color = if (step.done) c.muted else c.ink,
                            textDecoration = if (step.done) TextDecoration.LineThrough else null,
                        )
                        Box(
                            Modifier.size(48.dp).clip(RoundedCornerShape(24.dp))
                                .clickable(role = Role.Button, onClickLabel = "Remove step") { onChange(steps.filterNot { it.id == step.id }) },
                            contentAlignment = Alignment.Center,
                        ) { Text("×", fontSize = 20.sp, color = c.muted) }
                    }
                }
            }
        }
    }
}
