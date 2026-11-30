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
import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.compose.ui.draw.shadow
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
            .padding(start = 6.dp, end = 14.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        DoneCircle(done = item.done, onClick = onToggle)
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
            if (!item.done) MetaLine(item, today)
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

@Composable
private fun MetaLine(item: Item, today: Long) {
    val c = LocalDo.current
    val deadline = item.deadline
    val minute = item.remindMinute
    val remindDay = item.remindDay
    val hasAny = deadline != null || (minute != null && remindDay != null) ||
        item.repeat != Repeat.NONE || item.inCalendar || item.steps.isNotEmpty()
    if (!hasAny) return
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        if (deadline != null) {
            // Calm until the last couple of days.
            val urgent = deadline - today <= 2
            Meta(R.drawable.ic_flag, deadlineText(deadline, today), if (urgent) c.redText else c.muted)
        }
        if (minute != null && remindDay != null) {
            Meta(R.drawable.ic_bell, "${dayLabel(remindDay, today)}, ${clock(minute)}", c.muted)
        }
        if (item.steps.isNotEmpty()) Meta(R.drawable.ic_check, "${item.stepsDone}/${item.steps.size}", c.muted)
        if (item.repeat != Repeat.NONE) Meta(R.drawable.ic_repeat, null, c.muted)
        if (item.inCalendar) Meta(R.drawable.ic_calendar, null, c.muted)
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
private fun Meta(@DrawableRes icon: Int, text: String?, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        DoIcon(icon, color, size = 13)
        if (text != null) Text(text, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = color)
    }
}

@Composable
fun DoneCircle(done: Boolean, onClick: () -> Unit) {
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
            .size(40.dp)
            .clip(CircleShape)
            .clickable(role = Role.Checkbox, onClickLabel = if (done) "Mark not done" else "Mark done") {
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
            .padding(start = 6.dp, end = 14.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        DoneCircle(done = step.done, onClick = onToggle)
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
        Text(title, style = PageTitle, color = c.ink)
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
        Box(
            Modifier.weight(1f).height(6.dp).clip(RoundedCornerShape(3.dp)).background(c.line),
        ) {
            Box(Modifier.fillMaxWidth(fraction).fillMaxHeight().clip(RoundedCornerShape(3.dp)).background(c.ink))
        }
        Spacer(Modifier.width(10.dp))
        Text("$done of $total done", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = c.muted)
    }
}

@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text.uppercase(),
        style = SectionStyle,
        color = LocalDo.current.muted,
        modifier = modifier.padding(start = 4.dp, top = 12.dp, bottom = 2.dp),
    )
}

@Composable
fun EmptyState(title: String, body: String) {
    val c = LocalDo.current
    Column(
        Modifier.fillMaxWidth().padding(vertical = 48.dp, horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(title, fontSize = 17.sp, fontWeight = FontWeight.Bold, color = c.ink)
        Text(body, fontSize = 14.sp, color = c.muted, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
    }
}

@Composable
fun TabBar(selected: Tab, counts: Map<Tab, Int>, onSelect: (Tab) -> Unit) {
    val c = LocalDo.current
    Row(
        Modifier
            .navigationBarsPadding()
            .padding(start = 20.dp, end = 20.dp, bottom = 14.dp, top = 6.dp)
            .fillMaxWidth()
            .height(56.dp)
            .shadow(if (c.dark) 0.dp else 10.dp, RoundedCornerShape(28.dp), ambientColor = Color.Black.copy(alpha = 0.15f), spotColor = Color.Black.copy(alpha = 0.15f))
            .clip(RoundedCornerShape(28.dp))
            .background(if (c.dark) c.card else c.bg)
            .padding(5.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Tab.entries.forEach { tab ->
            val isSel = tab == selected
            val bg by animateColorAsState(if (isSel) c.ink else Color.Transparent, label = "tab")
            val fg by animateColorAsState(if (isSel) c.onInk else c.muted, label = "tabText")
            Row(
                Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(23.dp))
                    .background(bg)
                    .clickable(role = Role.Tab) { onSelect(tab) },
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(tab.label, color = fg, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                val n = counts[tab] ?: 0
                if (n > 0) {
                    Spacer(Modifier.width(6.dp))
                    Text("$n", color = fg.copy(alpha = 0.7f), fontWeight = FontWeight.Bold, fontSize = 12.sp)
                }
            }
        }
    }
}

@Composable
fun AddFab(onClick: () -> Unit) {
    val c = LocalDo.current
    FloatingActionButton(
        onClick = onClick,
        shape = CircleShape,
        containerColor = c.ink,
        contentColor = c.onInk,
        elevation = FloatingActionButtonDefaults.elevation(defaultElevation = 6.dp),
    ) {
        DoIcon(R.drawable.ic_plus, c.onInk, size = 26, contentDescription = "Add")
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
            .clickable(role = Role.Switch, onClickLabel = label) { onChange(!checked) }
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

enum class Tab(val label: String) { LIST("To do"), TIMELINE("Timeline") }
