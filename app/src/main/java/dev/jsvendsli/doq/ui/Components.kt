package dev.jsvendsli.doq.ui

import androidx.annotation.DrawableRes
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.jsvendsli.doq.R
import dev.jsvendsli.doq.data.Item
import dev.jsvendsli.doq.data.Repeat
import dev.jsvendsli.doq.data.Step

val CardShape = RoundedCornerShape(18.dp)

@Composable
fun DoIcon(@DrawableRes res: Int, tint: Color, size: Int = 18, contentDescription: String? = null) {
    Icon(
        painter = painterResource(res),
        contentDescription = contentDescription,
        tint = tint,
        modifier = Modifier.size(size.dp),
    )
}

// ---------------------------------------------------------------- Item row

@Composable
fun ItemCard(
    item: Item,
    today: Long,
    onToggle: () -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    showBar: Boolean = false,
) {
    val c = LocalDo.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(CardShape)
            .background(c.card)
            .clickable(onClick = onClick)
            .padding(start = 4.dp, end = 16.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        DoneCircle(done = item.done, title = item.title, onClick = onToggle)
        Spacer(Modifier.width(4.dp))
        Column(
            modifier = Modifier.weight(1f).padding(vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Text(
                text = item.title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = if (item.done) FontWeight.Normal else FontWeight.SemiBold,
                color = if (item.done) c.muted else c.ink,
                textDecoration = if (item.done) TextDecoration.LineThrough else null,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
            if (item.note.isNotBlank() && !item.done) {
                Text(
                    text = item.note,
                    fontSize = 13.sp,
                    color = c.muted,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (!item.done) MetaLine(item, today, showBar)
            val next = item.nextStep()
            if (!item.done && next != null) {
                Text(
                    text = "Next: ${next.title}",
                    fontSize = 13.sp, fontWeight = FontWeight.Medium, color = c.ink,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
            val deadline = item.deadline
            if (showBar && deadline != null && !item.done) TimeBar(item.createdDay, deadline, today)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MetaLine(item: Item, today: Long, timeline: Boolean) {
    val c = LocalDo.current
    val deadline = item.deadline
    val minute = item.remindMinute
    val remindDay = item.remindDay
    val onToday = timeline && item.onToday(today)
    val hasAny = deadline != null || (minute != null && remindDay != null) ||
        onToday || item.repeat != Repeat.NONE || item.inCalendar || item.steps.isNotEmpty()
    if (!hasAny) return
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (onToday) Meta(R.drawable.ic_sun, "Today", c.ink)
        if (deadline != null) {
            // Calm until the last couple of days.
            val urgent = deadline - today <= 2
            Meta(R.drawable.ic_flag, deadlineText(deadline, today), if (urgent) c.redText else c.muted)
        }
        if (minute != null && remindDay != null) {
            Meta(R.drawable.ic_bell, "${dayLabel(remindDay, today)}, ${clock(minute)}", c.muted)
        }
        if (item.steps.isNotEmpty()) Meta(R.drawable.ic_check, "${item.stepsDone}/${item.steps.size}", c.muted)
        if (item.repeat != Repeat.NONE) Meta(R.drawable.ic_repeat, "Repeats", c.muted)
        if (item.inCalendar) Meta(R.drawable.ic_calendar, "Calendar", c.muted)
    }
}

fun deadlineText(deadline: Long, today: Long): String = when {
    deadline < today -> "Was due ${sinceLabel(deadline, today)}"
    deadline == today -> "Due today"
    deadline == today + 1 -> "Due tomorrow"
    deadline - today <= 6 -> "Due ${dayLabel(deadline, today)}"
    else -> "Due ${shortDate(deadline)} · ${deadline - today} days"
}

/** How much of the time between adding it and the deadline has gone by. */
@Composable
private fun TimeBar(start: Long, deadline: Long, today: Long) {
    val c = LocalDo.current
    val span = (deadline - start).coerceAtLeast(1)
    val fraction = ((today - start).toFloat() / span).coerceIn(0.03f, 1f)
    val urgent = deadline - today <= 2
    Box(
        Modifier.padding(top = 6.dp, end = 4.dp).fillMaxWidth().height(4.dp)
            .clip(RoundedCornerShape(2.dp)).background(c.line),
    ) {
        Box(
            Modifier.fillMaxWidth(fraction).fillMaxHeight().clip(RoundedCornerShape(2.dp))
                .background(if (urgent) c.red else c.ink),
        )
    }
}

@Composable
private fun Meta(@DrawableRes icon: Int, text: String, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        DoIcon(icon, color, size = 13)
        Text(text, lineHeight = 18.sp, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = color)
    }
}

@Composable
fun DoneCircle(done: Boolean, title: String, onClick: () -> Unit) {
    val c = LocalDo.current
    val view = LocalView.current
    val fill by animateColorAsState(if (done) c.ink else Color.Transparent, label = "fill")
    val ring by animateColorAsState(if (done) c.ink else c.ring, label = "ring")
    // A small pop when it gets ticked, not when the screen first draws it.
    val scale = remember { Animatable(1f) }
    var last by remember { mutableStateOf(done) }
    LaunchedEffect(done) {
        if (done && !last) {
            scale.snapTo(0.6f)
            scale.animateTo(1f, spring(dampingRatio = 0.38f, stiffness = 520f))
        }
        last = done
    }
    Box(
        modifier = Modifier
            .size(48.dp)
            .clip(CircleShape)
            .semantics { contentDescription = title }
            .toggleable(value = done, role = Role.Checkbox) {
                if (!done) view.haptic(Haptic.CONFIRM)
                onClick()
            },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(22.dp)
                .graphicsLayer { scaleX = scale.value; scaleY = scale.value }
                .clip(CircleShape)
                .background(fill)
                .border(2.dp, ring, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            if (done) DoIcon(R.drawable.ic_check, c.onInk, size = 14)
        }
    }
}

/** A step from a bigger thing, shown in To do. */
@Composable
fun StepCard(
    item: Item,
    step: Step,
    onToggle: () -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = LocalDo.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(CardShape)
            .background(c.card)
            .clickable(onClick = onClick)
            .padding(start = 4.dp, end = 16.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        DoneCircle(done = step.done, title = step.title, onClick = onToggle)
        Spacer(Modifier.width(4.dp))
        Column(Modifier.weight(1f).padding(vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(
                step.title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold,
                color = c.ink, maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    "Step ${item.stepsDone + 1} of ${item.steps.size} · ${item.title}",
                    fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = c.muted,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

// ---------------------------------------------------------------- Page pieces

@Composable
fun PageHeader(title: String, subtitle: String, extra: @Composable () -> Unit = {}) {
    val c = LocalDo.current
    Column(Modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp, top = 8.dp, bottom = 10.dp)) {
        Text(title, modifier = Modifier.semantics { heading() }, style = PageTitle, color = c.ink)
        Spacer(Modifier.height(4.dp))
        Text(subtitle, fontSize = 15.sp, fontWeight = FontWeight.Medium, color = c.muted)
        extra()
    }
}

@Composable
fun ProgressLine(done: Int, total: Int) {
    val c = LocalDo.current
    val fraction by animateFloatAsState(if (total == 0) 0f else done.toFloat() / total, label = "progress")
    Row(Modifier.padding(top = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        Canvas(Modifier.weight(1f).height(8.dp)) {
            val dots = (size.width / 9.dp.toPx()).toInt().coerceAtLeast(1)
            val pitch = size.width / dots
            repeat(dots) { i ->
                drawCircle(
                    color = if (i + 0.5f <= fraction * dots) c.ink else c.switchOff,
                    radius = 2.5.dp.toPx(),
                    center = Offset((i + 0.5f) * pitch, center.y),
                )
            }
        }
        Spacer(Modifier.width(10.dp))
        Text("$done of $total today", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = c.muted)
    }
}

@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text.uppercase(),
        style = SectionStyle,
        color = LocalDo.current.muted,
        modifier = modifier.semantics { heading() }.padding(start = 4.dp, top = 12.dp, bottom = 2.dp),
    )
}

@Composable
fun EmptyState(title: String, body: String, @DrawableRes icon: Int = R.drawable.ic_check) {
    val c = LocalDo.current
    Column(
        Modifier.fillMaxWidth().padding(vertical = 36.dp, horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(Modifier.size(72.dp).background(c.card, CircleShape), contentAlignment = Alignment.Center) {
            DoIcon(icon, c.ink, size = 30)
        }
        Text(title, Modifier.padding(top = 8.dp), fontSize = 20.sp, fontWeight = FontWeight.Bold,
            color = c.ink, textAlign = TextAlign.Center)
        Text(body, fontSize = 14.sp, lineHeight = 21.sp, color = c.muted, textAlign = TextAlign.Center)
    }
}

@Composable
fun TabBar(selected: Tab, counts: Map<Tab, Int>, onSelect: (Tab) -> Unit, onAdd: () -> Unit) {
    val c = LocalDo.current
    Row(
        Modifier.fillMaxWidth().background(c.bg).navigationBarsPadding().swipeUpToAdd(onAdd)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            Modifier.weight(1f).background(c.card, CircleShape).border(1.dp, c.line, CircleShape).padding(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Tab.entries.forEach { tab ->
                val active = tab == selected
                val bg by animateColorAsState(if (active) c.ink else Color.Transparent, label = "tab")
                val fg by animateColorAsState(if (active) c.onInk else c.muted, label = "tabText")
                val count = counts[tab] ?: 0
                Box(
                    Modifier.weight(if (tab == Tab.TIMELINE) 1.2f else 1f)
                        .heightIn(min = 48.dp).clip(CircleShape).background(bg)
                        .selectable(active, role = Role.Tab) { onSelect(tab) }
                        .padding(horizontal = 6.dp, vertical = 6.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        if (count > 0) "${tab.label}  $count" else tab.label,
                        color = fg, fontWeight = FontWeight.Bold, fontSize = 14.sp,
                        lineHeight = 18.sp, textAlign = TextAlign.Center,
                    )
                }
            }
        }
        FloatingActionButton(
            onClick = onAdd, shape = CircleShape, containerColor = c.red, contentColor = Color.White,
            elevation = FloatingActionButtonDefaults.elevation(defaultElevation = 0.dp),
        ) {
            DoIcon(R.drawable.ic_plus, Color.White, size = 28, contentDescription = "Add task or project")
        }
    }
}

/** Plain on/off switch in the Nothing style: ink when on, grey when off. */
@Composable
fun DoSwitch(checked: Boolean, onChange: (Boolean) -> Unit, label: String) {
    val c = LocalDo.current
    val track by animateColorAsState(if (checked) c.ink else c.switchOff, label = "track")
    val offset by animateFloatAsState(if (checked) 20f else 0f, label = "thumb")
    Box(
        Modifier
            .size(width = 48.dp, height = 28.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(track)
            .semantics { contentDescription = label }
            .toggleable(checked, role = Role.Switch, onValueChange = onChange)
            .padding(3.dp),
    ) {
        Box(
            Modifier
                .padding(start = offset.dp)
                .size(22.dp)
                .clip(CircleShape)
                .background(if (checked) c.onInk else Color.White),
        )
    }
}

enum class Tab(val label: String) { LIST("Today"), TIMELINE("Timeline") }
