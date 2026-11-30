package dev.jsvendsli.doq.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.action.Action
import androidx.glance.action.actionParametersOf
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.lazy.LazyColumn
import androidx.glance.appwidget.lazy.items
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.ColumnScope
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import dev.jsvendsli.doq.MainActivity
import dev.jsvendsli.doq.R
import dev.jsvendsli.doq.data.Item
import dev.jsvendsli.doq.data.Store
import dev.jsvendsli.doq.data.DUE_SOON_DAYS
import dev.jsvendsli.doq.data.Entry
import dev.jsvendsli.doq.data.listEntries
import dev.jsvendsli.doq.data.timelineDated
import dev.jsvendsli.doq.data.timelineUndated
import dev.jsvendsli.doq.data.today
import dev.jsvendsli.doq.notify.Midnight
import dev.jsvendsli.doq.ui.clock
import dev.jsvendsli.doq.ui.daysShort
import dev.jsvendsli.doq.ui.shortDate

// ---------------------------------------------------------------- To do

class ListWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val store = Store.get(context)
        store.load()
        Midnight.schedule(context)
        provideContent {
            val items by store.items.collectAsState()
            val t = today()
            ListContent(context, items.listEntries(t), t)
        }
    }
}

class ListWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = ListWidget()
}

@Composable
private fun ListContent(context: Context, list: List<Entry>, today: Long) {
    val openApp = actionStartActivity(Widgets.intent(context, MainActivity.ACTION_OPEN_LIST))
    WidgetFrame {
        Header(
            title = "To do",
            subtitle = "${shortDate(today)} · ${if (list.isEmpty()) "all clear" else "${list.size} left"}",
            onTitle = openApp,
            onAdd = actionStartActivity(Widgets.intent(context, MainActivity.ACTION_ADD_SMALL)),
        )
        if (list.isEmpty()) {
            EmptyText("Nothing on your list", openApp)
        } else {
            LazyColumn(GlanceModifier.defaultWeight().fillMaxWidth()) {
                items(list, itemId = { it.key.hashCode().toLong() }) { entry ->
                    ListRow(entry, today, openApp)
                }
            }
        }
    }
}

@Composable
private fun ListRow(entry: Entry, today: Long, openApp: Action) {
    val item = entry.item
    val step = (entry as? Entry.NextStep)?.step
    val params = actionParametersOf(ItemIdKey to item.id)
    val doneAction = if (step != null) {
        actionRunCallback<CompleteStepAction>(actionParametersOf(ItemIdKey to item.id, StepIdKey to step.id))
    } else {
        actionRunCallback<CompleteAction>(params)
    }
    Row(GlanceModifier.fillMaxWidth().height(40.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(
            GlanceModifier.size(36.dp).clickable(doneAction),
            contentAlignment = Alignment.Center,
        ) {
            Image(
                provider = ImageProvider(R.drawable.ic_circle),
                contentDescription = "Mark done",
                colorFilter = ColorFilter.tint(WColors.ring),
                modifier = GlanceModifier.size(21.dp),
            )
        }
        Text(
            text = entry.title,
            maxLines = 1,
            style = TextStyle(color = WColors.ink, fontSize = 15.sp, fontWeight = FontWeight.Medium),
            modifier = GlanceModifier.defaultWeight().padding(start = 2.dp).clickable(openApp),
        )
        if (step != null) {
            Text(
                text = "${item.stepsDone}/${item.steps.size}",
                style = TextStyle(color = WColors.muted, fontSize = 12.sp, fontWeight = FontWeight.Bold),
            )
        }
        val deadline = item.deadline
        val minute = item.remindMinute
        val urgent = deadline != null && deadline - today <= 2
        val label = when {
            deadline != null && deadline - today <= DUE_SOON_DAYS -> daysShort(deadline, today)
            minute != null && item.remindDay == today -> clock(minute)
            else -> null
        }
        if (label != null) {
            Text(
                text = label,
                style = TextStyle(
                    color = if (urgent) WColors.red else WColors.muted,
                    fontSize = 12.sp, fontWeight = FontWeight.Bold,
                ),
            )
        }
        Box(
            GlanceModifier.size(36.dp).clickable(actionRunCallback<NotTodayAction>(params)),
            contentAlignment = Alignment.Center,
        ) {
            Image(
                provider = ImageProvider(R.drawable.ic_arrow_right),
                contentDescription = "Not today",
                colorFilter = ColorFilter.tint(WColors.muted),
                modifier = GlanceModifier.size(18.dp),
            )
        }
    }
}

// ---------------------------------------------------------------- Timeline

class TimelineWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val store = Store.get(context)
        store.load()
        provideContent {
            val items by store.items.collectAsState()
            val t = today()
            TimelineContent(context, items.timelineDated(t) + items.timelineUndated(t), t)
        }
    }
}

class TimelineWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = TimelineWidget()
}

@Composable
private fun TimelineContent(context: Context, big: List<Item>, today: Long) {
    val openApp = actionStartActivity(Widgets.intent(context, MainActivity.ACTION_OPEN_TIMELINE))
    WidgetFrame {
        Header(
            title = "Timeline",
            subtitle = if (big.isEmpty()) "Nothing big" else "${big.size} bigger things",
            onTitle = openApp,
            onAdd = actionStartActivity(Widgets.intent(context, MainActivity.ACTION_ADD_BIG)),
        )
        if (big.isEmpty()) {
            EmptyText("Bigger things live here", openApp)
        } else {
            LazyColumn(GlanceModifier.defaultWeight().fillMaxWidth()) {
                items(big, itemId = { it.id.hashCode().toLong() }) { item ->
                    val deadline = item.deadline
                    Row(
                        GlanceModifier.fillMaxWidth().padding(start = 4.dp, end = 6.dp, top = 6.dp, bottom = 6.dp).clickable(openApp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(GlanceModifier.size(6.dp).cornerRadius(3.dp).background(WColors.ink)) {}
                        Spacer(GlanceModifier.width(10.dp))
                        Text(
                            text = item.title,
                            maxLines = 1,
                            style = TextStyle(color = WColors.ink, fontSize = 14.sp, fontWeight = FontWeight.Medium),
                            modifier = GlanceModifier.defaultWeight(),
                        )
                        Text(
                            text = if (deadline != null) daysShort(deadline, today) else "–",
                            style = TextStyle(
                                color = if (deadline != null && deadline - today <= 2) WColors.red else WColors.muted,
                                fontSize = 12.sp, fontWeight = FontWeight.Bold,
                            ),
                        )
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------- Count (dot-matrix)

class CountWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val store = Store.get(context)
        store.load()
        provideContent {
            val items by store.items.collectAsState()
            CountContent(context, items.listEntries(today()).size)
        }
    }
}

class CountWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = CountWidget()
}

@Composable
private fun CountContent(context: Context, count: Int) {
    val number = if (count > 99) "99" else count.toString()
    val color = if (count == 0) 0xFF8A8A8A.toInt() else 0xFFD71921.toInt()
    Row(
        GlanceModifier.fillMaxSize().background(WColors.bg).cornerRadius(26.dp).padding(horizontal = 16.dp)
            .clickable(actionStartActivity(Widgets.intent(context, MainActivity.ACTION_OPEN_LIST))),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Image(
            provider = ImageProvider(dotoBitmap(context, number, 44f, color)),
            contentDescription = "$count on your list",
        )
        Spacer(GlanceModifier.width(10.dp))
        Column {
            Text(
                text = if (count == 0) "all" else "on your",
                style = TextStyle(color = WColors.ink, fontSize = 13.sp, fontWeight = FontWeight.Bold),
            )
            Text(
                text = if (count == 0) "clear" else "list",
                style = TextStyle(color = WColors.ink, fontSize = 13.sp, fontWeight = FontWeight.Bold),
            )
        }
    }
}

// ---------------------------------------------------------------- Shared pieces

@Composable
private fun WidgetFrame(content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = GlanceModifier.fillMaxSize().background(WColors.bg).cornerRadius(26.dp)
            .padding(start = 14.dp, top = 14.dp, end = 10.dp, bottom = 6.dp),
        content = content,
    )
}

@Composable
private fun Header(title: String, subtitle: String, onTitle: Action, onAdd: Action) {
    Row(
        GlanceModifier.fillMaxWidth().padding(start = 4.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(GlanceModifier.defaultWeight().clickable(onTitle)) {
            Text(title, style = TextStyle(color = WColors.ink, fontSize = 19.sp, fontWeight = FontWeight.Bold))
            Text(subtitle, style = TextStyle(color = WColors.muted, fontSize = 12.sp, fontWeight = FontWeight.Medium))
        }
        Box(
            GlanceModifier.size(36.dp).cornerRadius(18.dp).background(WColors.ink).clickable(onAdd),
            contentAlignment = Alignment.Center,
        ) {
            Image(
                provider = ImageProvider(R.drawable.ic_plus),
                contentDescription = "Add",
                colorFilter = ColorFilter.tint(WColors.onInk),
                modifier = GlanceModifier.size(18.dp),
            )
        }
    }
}

@Composable
private fun ColumnScope.EmptyText(text: String, onClick: Action) {
    Box(
        GlanceModifier.defaultWeight().fillMaxWidth().clickable(onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = TextStyle(color = WColors.muted, fontSize = 13.sp, fontWeight = FontWeight.Medium))
    }
}
