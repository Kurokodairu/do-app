package dev.jsvendsli.doq.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import kotlin.math.abs
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.jsvendsli.doq.R
import dev.jsvendsli.doq.data.Draft
import dev.jsvendsli.doq.data.Item
import dev.jsvendsli.doq.data.Size
import dev.jsvendsli.doq.data.Step
import dev.jsvendsli.doq.glyph.Glyphs
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalView
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.statusBarsPadding
import dev.jsvendsli.doq.notify.CalendarSync
import kotlinx.coroutines.launch

/** What a widget or notification asked the app to do when it opened. */
sealed interface LaunchRequest {
    data class Open(val tab: Tab) : LaunchRequest
    data class Add(val tab: Tab) : LaunchRequest
    /** Text shared from another app. */
    data class AddText(val text: String, val note: String) : LaunchRequest
}

/** An open add/edit sheet. [item] is null when adding. */
data class SheetRequest(
    val item: Item?,
    val defaultSize: Size,
    val prefill: String = "",
    val prefillNote: String = "",
    val nonce: Long = System.nanoTime(),
)

private enum class Screen { MAIN, SETTINGS, LOG }

private fun sizeFor(tab: Tab) = if (tab == Tab.TIMELINE) Size.BIG else Size.SMALL

@Composable
fun MainScreen(vm: AppViewModel, request: LaunchRequest?, onRequestHandled: () -> Unit) {
    val state by vm.state.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val c = LocalDo.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }

    val pager = rememberPagerState { Tab.entries.size }
    val tab = Tab.entries[pager.currentPage]
    var screen by rememberSaveable { mutableStateOf(Screen.MAIN) }
    var sheet by remember { mutableStateOf<SheetRequest?>(null) }

    fun openAdd() {
        sheet = SheetRequest(null, sizeFor(tab))
    }

    // ---- Permissions
    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= 33 && settings.nudgeOn &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
    var calendarCallback by remember { mutableStateOf<((Boolean) -> Unit)?>(null) }
    val calendarLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        val granted = result.values.all { it }
        if (granted) vm.onCalendarPermissionGranted()
        calendarCallback?.invoke(granted)
        calendarCallback = null
    }
    val requestCalendar: ((Boolean) -> Unit) -> Unit = { cb ->
        if (CalendarSync.hasPermission(context)) {
            cb(true)
        } else {
            calendarCallback = cb
            calendarLauncher.launch(arrayOf(Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR))
        }
    }

    // ---- Requests from widgets and notifications
    LaunchedEffect(request) {
        when (request) {
            is LaunchRequest.Open -> { pager.requestScrollToPage(request.tab.ordinal); screen = Screen.MAIN }
            is LaunchRequest.Add -> {
                pager.requestScrollToPage(request.tab.ordinal); screen = Screen.MAIN
                sheet = SheetRequest(null, sizeFor(request.tab))
            }
            is LaunchRequest.AddText -> {
                screen = Screen.MAIN
                sheet = SheetRequest(null, sizeFor(tab), prefill = request.text, prefillNote = request.note)
            }
            null -> return@LaunchedEffect
        }
        onRequestHandled()
    }

    fun withUndo(message: String, item: Item, action: () -> Unit) {
        action()
        scope.launch {
            snackbar.currentSnackbarData?.dismiss()
            val result = snackbar.showSnackbar(message, actionLabel = "Undo", duration = SnackbarDuration.Short)
            if (result == SnackbarResult.ActionPerformed) vm.restore(item)
        }
    }

    val handlers = Handlers(
        toggle = { item ->
            if (!item.done) Glyphs.flash()
            vm.toggleDone(item.id)
        },
        toggleStep = { item, step ->
            if (!step.done) Glyphs.flash()
            vm.toggleStep(item.id, step.id)
        },
        reorder = { ids -> vm.reorder(ids) },
        notToday = { withUndo("Not today · back tomorrow", it) { vm.notToday(it.id) } },
        bringBack = { vm.bringBack(it.id) },
        focus = { withUndo("On today's list", it) { vm.setFocus(it.id, true) } },
        open = { sheet = SheetRequest(it, it.size) },
    )

    // Glyph lights on the back show how far through today's list you are (while the app is open).
    val doneCount = state.done.size
    val totalCount = state.listCount + doneCount
    LaunchedEffect(doneCount, totalCount, settings.glyphOn) {
        if (settings.glyphOn && totalCount > 0) Glyphs.showProgress(doneCount * 100 / totalCount) else Glyphs.off()
    }

    var logOrigin by rememberSaveable { mutableStateOf(Screen.MAIN) }
    fun openLog() {
        logOrigin = screen
        screen = Screen.LOG
    }
    fun goBack() {
        screen = if (screen == Screen.LOG) logOrigin else Screen.MAIN
    }
    BackHandler(enabled = screen != Screen.MAIN) { goBack() }

    if (screen == Screen.SETTINGS) {
        SettingsScreen(
            vm = vm, settings = settings, preview = state.comingUp.map { it.title } + state.steps.map { it.second.title } + state.small.map { it.title },
            soonCount = state.comingUp.count { it.dueSoon(state.today) },
            requestCalendar = requestCalendar, onOpenLog = ::openLog, onBack = { screen = Screen.MAIN },
        )
    } else if (screen == Screen.LOG) {
        DoneLogScreen(state = state, onToggle = { vm.toggleDone(it.id) }, onOpen = handlers.open, onBack = ::goBack)
    } else {
        Scaffold(
            containerColor = c.bg,
            snackbarHost = {
                SnackbarHost(snackbar) { data ->
                    Snackbar(data, containerColor = c.ink, contentColor = c.onInk, actionColor = c.onInk, shape = RoundedCornerShape(16.dp))
                }
            },
            bottomBar = {
                TabBar(
                    selected = tab,
                    counts = mapOf(Tab.LIST to state.listCount, Tab.TIMELINE to state.timelineCount),
                    onSelect = { target -> scope.launch { pager.animateScrollToPage(target.ordinal) } },
                    onAdd = ::openAdd,
                )
            },
        ) { padding ->
            // The pager handles horizontal drags on the header and gaps. SwipeRow
            // consumes drags starting on actionable cards before they reach it.
            HorizontalPager(
                state = pager,
                modifier = Modifier.padding(padding).fillMaxSize(),
            ) { index ->
                val page = Tab.entries[index]
                Column(Modifier.fillMaxSize()) {
                    Row(
                        Modifier.fillMaxWidth().padding(start = 20.dp, end = 12.dp, top = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("Do?", fontFamily = Doto, fontSize = 28.sp, fontWeight = FontWeight.Black,
                            color = c.ink, modifier = Modifier.weight(1f))
                        Box(
                            Modifier.size(48.dp).clip(CircleShape).clickable(role = Role.Button, onClick = ::openLog),
                            contentAlignment = Alignment.Center,
                        ) { DoIcon(R.drawable.ic_history, c.ink, size = 22, contentDescription = "Done log") }
                        Box(
                            Modifier.size(48.dp).clip(CircleShape).clickable(role = Role.Button) { screen = Screen.SETTINGS },
                            contentAlignment = Alignment.Center,
                        ) { DoIcon(R.drawable.ic_settings, c.ink, size = 22, contentDescription = "Settings") }
                    }
                    val pad = PaddingValues(start = 16.dp, end = 16.dp, bottom = 16.dp)
                    when (page) {
                        Tab.LIST -> ListPage(state, pad, handlers, onLog = ::openLog, onAdd = ::openAdd)
                        Tab.TIMELINE -> TimelinePage(state, pad, handlers, onAdd = ::openAdd)
                    }
                }
            }
        }
    }

    sheet?.let { req ->
        key(req.nonce) {
            ItemSheet(
                request = req,
                today = state.today,
                requestCalendar = requestCalendar,
                onDismiss = { sheet = null },
                onAdd = { ds: List<Draft> -> vm.addAll(ds) },
                onSave = { item, d -> vm.save(item.id, d) },
                onDelete = { item -> withUndo("Deleted", item) { vm.delete(item.id) } },
            )
        }
    }
}

// Observe without consuming. A scroll that reaches the bottom must not also open Add.
@Composable
internal fun Modifier.swipeUpToAdd(onAdd: () -> Unit, allowed: () -> Boolean = { true }): Modifier {
    val add by rememberUpdatedState(onAdd)
    val canStart by rememberUpdatedState(allowed)
    return pointerInput(Unit) {
        val threshold = 64.dp.toPx()
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            if (!canStart()) return@awaitEachGesture
            while (true) {
                val change = awaitPointerEvent(PointerEventPass.Initial).changes.singleOrNull() ?: break
                if (change.id != down.id || change.uptimeMillis - down.uptimeMillis >= viewConfiguration.longPressTimeoutMillis) break
                val delta = change.position - down.position
                if (abs(delta.x) > maxOf(viewConfiguration.touchSlop, abs(delta.y))) break
                if (!change.pressed) {
                    if (-delta.y > threshold && -delta.y > 2 * abs(delta.x)) add()
                    break
                }
            }
        }
    }
}

class Handlers(
    val toggle: (Item) -> Unit,
    val toggleStep: (Item, Step) -> Unit,
    val reorder: (List<String>) -> Unit,
    val notToday: (Item) -> Unit,
    val bringBack: (Item) -> Unit,
    val focus: (Item) -> Unit,
    val open: (Item) -> Unit,
)

@Composable
private fun WorkHeader(tab: Tab, state: UiState) {
    val total = state.listCount + state.done.size
    PageHeader(tab.label, fullDate(state.today)) {
        if (total > 0) ProgressLine(state.done.size, total)
    }
}

// ---------------------------------------------------------------- Today

@Composable
private fun ListPage(state: UiState, pad: PaddingValues, h: Handlers, onLog: () -> Unit, onAdd: () -> Unit) {
    val c = LocalDo.current
    val view = LocalView.current
    val listState = rememberLazyListState()

    // Small stuff can be dragged into your own order (long-press, then drag). The list is
    // reordered locally while dragging and saved when you let go.
    var dragging by remember { mutableStateOf(false) }
    var order by remember { mutableStateOf(state.small) }
    LaunchedEffect(state.small) { if (!dragging) order = state.small }
    // The local order only catches up after this frame, so filter it against the real list
    // right away. Otherwise a ticked-off item is in both Small stuff and Done today for one
    // frame, and LazyColumn crashes on the duplicate key.
    val small = remember(order, state.small) {
        val current = state.small.associateBy { it.id }
        order.mapNotNull { current[it.id] }
    }
    val latestSmall by rememberUpdatedState(small)
    val reorderState = rememberReorderableLazyListState(listState) { from, to ->
        val list = latestSmall
        val fromIdx = list.indexOfFirst { it.id == from.key }
        val toIdx = list.indexOfFirst { it.id == to.key }
        if (fromIdx >= 0 && toIdx >= 0) {
            order = list.toMutableList().apply { add(toIdx, removeAt(fromIdx)) }
            view.haptic(Haptic.DISARM)
        }
    }
    val done = SwipeAction("Done", R.drawable.ic_check, c.ink, c.onInk) {}
    val notToday = SwipeAction("Not today", R.drawable.ic_arrow_right, c.muted, c.bg) {}
    val back = SwipeAction("Back", R.drawable.ic_rollover, c.ink, c.onInk) {}
    var showHidden by rememberSaveable { mutableStateOf(false) }

    LazyColumn(
        Modifier.fillMaxSize().swipeUpToAdd(onAdd) { !listState.canScrollForward },
        state = listState, contentPadding = pad, verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item(key = "header") {
            WorkHeader(Tab.LIST, state)
        }
        if (state.loaded && state.listCount == 0) {
            item(key = "empty") {
                when {
                    state.done.isNotEmpty() -> EmptyState("All clear", "That's everything for now.")
                    state.notToday.isNotEmpty() -> EmptyState("All set aside", "The rest is back tomorrow.")
                    state.timelineCount > 0 -> EmptyState("Nothing scheduled for today", "Swipe left here to see Timeline. Swipe left on a project to work on it today.", R.drawable.ic_calendar)
                    else -> EmptyState("What’s on your list?", "Tap + to add a task. Try “Call Alex at 18” to set a reminder.", R.drawable.ic_sun)
                }
            }
        }
        if (state.comingUp.isNotEmpty()) {
            item(key = "coming-label") { SectionLabel("Coming up", Modifier.animateItem()) }
            items(state.comingUp, key = { it.id }) { item ->
                SwipeRow(
                    start = done.copy(onSwipe = { h.toggle(item) }),
                    end = notToday.copy(onSwipe = { h.notToday(item) }),
                    modifier = Modifier.animateItem(),
                ) {
                    ItemCard(item, state.today, onToggle = { h.toggle(item) }, onClick = { h.open(item) })
                }
            }
        }
        if (state.steps.isNotEmpty()) {
            item(key = "steps-label") { SectionLabel("Next steps", Modifier.animateItem()) }
            items(state.steps, key = { (item, step) -> "${item.id}/${step.id}" }) { (item, step) ->
                SwipeRow(
                    start = done.copy(onSwipe = { h.toggleStep(item, step) }),
                    end = notToday.copy(onSwipe = { h.notToday(item) }),
                    modifier = Modifier.animateItem(),
                ) {
                    StepCard(item, step, onToggle = { h.toggleStep(item, step) }, onClick = { h.open(item) })
                }
            }
        }
        if (small.isNotEmpty() && (state.comingUp.isNotEmpty() || state.steps.isNotEmpty())) {
            item(key = "small-label") { SectionLabel("Tasks", Modifier.animateItem()) }
        }
        items(small, key = { it.id }) { item ->
            ReorderableItem(reorderState, key = item.id) { isDragging ->
                val lift by animateFloatAsState(if (isDragging) 1f else 0f, label = "lift")
                SwipeRow(
                    start = done.copy(onSwipe = { h.toggle(item) }),
                    end = notToday.copy(onSwipe = { h.notToday(item) }),
                    modifier = Modifier
                        .longPressDraggableHandle(
                            onDragStarted = { dragging = true; view.haptic(Haptic.ARM) },
                            onDragStopped = {
                                dragging = false
                                view.haptic(Haptic.CONFIRM)
                                h.reorder(small.map { it.id })
                            },
                        )
                        .graphicsLayer {
                            scaleX = 1f + 0.03f * lift; scaleY = 1f + 0.03f * lift
                            shadowElevation = 12.dp.toPx() * lift
                            shape = CardShape
                        },
                ) {
                    ItemCard(item, state.today, onToggle = { h.toggle(item) }, onClick = { h.open(item) })
                }
            }
        }
        if (state.notToday.isNotEmpty()) {
            item(key = "hidden-toggle") {
                Row(
                    Modifier.animateItem().fillMaxWidth().padding(top = 6.dp).clip(RoundedCornerShape(14.dp))
                        .clickable(role = Role.Button, onClickLabel = if (showHidden) "Hide" else "Show") { showHidden = !showHidden }
                        .padding(horizontal = 4.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "NOT TODAY · ${state.notToday.size}",
                        style = SectionStyle, color = c.muted, modifier = Modifier.weight(1f),
                    )
                    Text(if (showHidden) "Hide" else "Show", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = c.muted)
                }
            }
            if (showHidden) {
                items(state.notToday, key = { it.id }) { item ->
                    SwipeRow(
                        start = back.copy(onSwipe = { h.bringBack(item) }),
                        end = null,
                        modifier = Modifier.animateItem().alpha(0.6f),
                    ) {
                        ItemCard(item, state.today, onToggle = { h.toggle(item) }, onClick = { h.open(item) })
                    }
                }
            }
        }
        if (state.done.isNotEmpty() || state.log.isNotEmpty()) {
            item(key = "done-label") {
                Row(
                    Modifier.animateItem().fillMaxWidth().padding(top = 6.dp).clip(RoundedCornerShape(14.dp))
                        .clickable(role = Role.Button, onClickLabel = "Open done log", onClick = onLog)
                        .padding(horizontal = 4.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        if (state.done.isEmpty()) "DONE LOG" else "DONE TODAY · ${state.done.size}",
                        style = SectionStyle, color = c.muted, modifier = Modifier.weight(1f),
                    )
                    Text("See all", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = c.muted)
                }
            }
            items(state.done, key = { it.id }) { item ->
                ItemCard(item, state.today, onToggle = { h.toggle(item) }, onClick = { h.open(item) }, modifier = Modifier.animateItem())
            }
        }
    }
}

// ---------------------------------------------------------------- Timeline

@Composable
private fun TimelinePage(state: UiState, pad: PaddingValues, h: Handlers, onAdd: () -> Unit) {
    val c = LocalDo.current
    val done = SwipeAction("Done", R.drawable.ic_check, c.ink, c.onInk) {}
    val toToday = SwipeAction("Work on today", R.drawable.ic_sun, c.red, Color.White) {}
    val notToday = SwipeAction("Not today", R.drawable.ic_arrow_right, c.muted, c.bg) {}

    @Composable
    fun TimelineRow(item: Item, modifier: Modifier) {
        val onToday = item.onToday(state.today)
        SwipeRow(
            start = done.copy(onSwipe = { h.toggle(item) }),
            end = if (onToday) notToday.copy(onSwipe = { h.notToday(item) }) else toToday.copy(onSwipe = { h.focus(item) }),
            modifier = modifier,
        ) {
            ItemCard(item, state.today, onToggle = { h.toggle(item) }, onClick = { h.open(item) }, showBar = true)
        }
    }

    val listState = rememberLazyListState()
    LazyColumn(
        Modifier.fillMaxSize().swipeUpToAdd(onAdd) { !listState.canScrollForward },
        state = listState, contentPadding = pad, verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item(key = "header") {
            WorkHeader(Tab.TIMELINE, state)
        }
        if (state.loaded && state.timelineCount == 0) {
            item(key = "empty") {
                EmptyState(
                    "No upcoming deadlines",
                    "Add a deadline to any task or create a project to see it here.",
                    R.drawable.ic_calendar,
                )
            }
        }
        if (state.dated.isNotEmpty()) {
            item(key = "dated-label") { SectionLabel("By deadline", Modifier.animateItem()) }
            items(state.dated, key = { it.id }) { item -> TimelineRow(item, Modifier.animateItem()) }
        }
        if (state.undated.isNotEmpty()) {
            item(key = "undated-label") { SectionLabel("Projects without deadlines", Modifier.animateItem()) }
            items(state.undated, key = { it.id }) { item -> TimelineRow(item, Modifier.animateItem()) }
        }
    }
}

// ---------------------------------------------------------------- Done log

@Composable
private fun DoneLogScreen(state: UiState, onToggle: (Item) -> Unit, onOpen: (Item) -> Unit, onBack: () -> Unit) {
    val c = LocalDo.current
    val byDay = state.log.groupBy { it.doneDay ?: state.today }
    LazyColumn(
        Modifier.fillMaxSize().background(c.bg).statusBarsPadding().navigationBarsPadding(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item(key = "back") {
            Row(
                Modifier.height(48.dp).clip(RoundedCornerShape(22.dp))
                    .clickable(role = Role.Button, onClick = onBack).padding(end = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                DoIcon(R.drawable.ic_back, c.ink, size = 22)
                Text("Back", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = c.ink)
            }
        }
        item(key = "header") {
            PageHeader(
                "Done",
                when (state.log.size) {
                    0 -> "Finished things show up here for a month"
                    1 -> "1 thing in the last month"
                    else -> "${state.log.size} things in the last month"
                },
            )
        }
        if (state.loaded && byDay.isEmpty()) {
            item { EmptyState("No completed tasks yet", "Tap the circle beside a task or swipe right to finish it.") }
        }
        byDay.forEach { (day, items) ->
            item(key = "day-$day") { SectionLabel("${dayLabel(day, state.today)} · ${items.size}", Modifier.animateItem()) }
            items(items, key = { it.id }) { item ->
                ItemCard(item, state.today, onToggle = { onToggle(item) }, onClick = { onOpen(item) }, modifier = Modifier.animateItem())
            }
        }
    }
}
