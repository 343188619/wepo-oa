package org.wepo2021.office.feature.workbench

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import org.wepo2021.office.core.model.WeEvent
import org.wepo2021.office.core.model.WeTodo
import org.wepo2021.office.core.util.TimeFormat
import org.wepo2021.office.designsystem.i18n.LocalStrings
import org.wepo2021.office.designsystem.i18n.ZhStrings
import org.wepo2021.office.designsystem.material.WeButton
import org.wepo2021.office.designsystem.material.WeButtonVariant
import org.wepo2021.office.designsystem.material.WeCheckbox
import org.wepo2021.office.designsystem.material.WeEmptyState
import org.wepo2021.office.designsystem.material.WeHeader
import org.wepo2021.office.designsystem.material.WeIcon
import org.wepo2021.office.designsystem.material.WeIconButton
import org.wepo2021.office.designsystem.material.WeIcons
import org.wepo2021.office.designsystem.material.WeInlineMessage
import org.wepo2021.office.designsystem.material.WeScreen
import org.wepo2021.office.designsystem.material.WeSegmented
import org.wepo2021.office.designsystem.material.WeSheet
import org.wepo2021.office.designsystem.material.WeText
import org.wepo2021.office.designsystem.material.WeTextField
import org.wepo2021.office.designsystem.material.pressable
import org.wepo2021.office.designsystem.theme.WeTheme
import org.wepo2021.office.designsystem.token.WeRadius
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

/**
 * 日程与待办：真实 CRUD。时间在界面里按「今天/明天 + HH:mm」输入，提交时转 ISO。
 */
@Composable
fun ScheduleScreen(
    events: List<WeEvent>,
    todos: List<WeTodo>,
    selectedTab: Int,
    busy: Boolean,
    notice: String?,
    onTabChange: (Int) -> Unit,
    onBack: () -> Unit,
    onCreateEvent: (title: String, startIso: String, endIso: String, location: String?) -> Unit,
    onDeleteEvent: (WeEvent) -> Unit,
    onCreateTodo: (title: String, dueIso: String?) -> Unit,
    onToggleTodo: (WeTodo) -> Unit,
    onDeleteTodo: (WeTodo) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = WeTheme.colors
    val zh = LocalStrings.current === ZhStrings
    val sortedEvents = remember(events) { events.sortedBy { it.startAt } }
    var showEventSheet by remember { mutableStateOf(false) }
    var showTodoSheet by remember { mutableStateOf(false) }

    WeScreen(
        modifier = modifier,
        header = {
            WeHeader(
                onBack = onBack,
                title = if (zh) "日程与待办" else "Schedule",
                meta = if (zh) "${events.size} 个日程 · ${todos.count { !it.done }} 个待办" else "${events.size} events · ${todos.count { !it.done }} to-dos",
                actions = {
                    WeIconButton(label = if (zh) "新建" else "New", onClick = {
                        if (selectedTab == 0) showEventSheet = true else showTodoSheet = true
                    }) {
                        WeIcon(WeIcons.Plus, contentDescription = null, size = 20.dp, tint = colors.headerInk)
                    }

                },
            )
        },
    ) {
        Column(Modifier.fillMaxSize().padding(horizontal = 14.dp)) {
            Spacer(Modifier.height(12.dp))
            WeSegmented(
                options = listOf(if (zh) "日程" else "Events", if (zh) "待办" else "To-dos"),
                selectedIndex = selectedTab,
                onSelect = onTabChange,
                fillWidth = true,
                modifier = Modifier.fillMaxWidth(),
            )
            if (notice != null) {
                Spacer(Modifier.height(8.dp))
                WeInlineMessage(text = notice)
            }
            Spacer(Modifier.height(8.dp))
            if (selectedTab == 0) {
                if (events.isEmpty()) {
                    WeEmptyState(
                        title = if (zh) "还没有日程" else "No events yet",
                        hint = if (zh) "点右上角新建一个。" else "Create one from the top right.",
                        actionText = if (zh) "新建日程" else "New event",
                        onAction = { showEventSheet = true },
                    )
                } else {
                    val eventsListState = org.wepo2021.office.designsystem.material.rememberStoredLazyListState("schedule-events")
                    LazyColumn(
                        state = eventsListState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(bottom = 24.dp),
                    ) {
                        items(sortedEvents, key = { it.id }) { event ->
                            EventRow(event = event, onDelete = { onDeleteEvent(event) })
                        }
                    }
                }
            } else {
                if (todos.isEmpty()) {
                    WeEmptyState(
                        title = if (zh) "没有待办" else "No to-dos",
                        hint = if (zh) "把今天要做的事记下来。" else "Write down what needs doing.",
                        actionText = if (zh) "新建待办" else "New to-do",
                        onAction = { showTodoSheet = true },
                    )
                } else {
                    val todosListState = org.wepo2021.office.designsystem.material.rememberStoredLazyListState("schedule-todos")
                    LazyColumn(
                        state = todosListState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(bottom = 24.dp),
                    ) {
                        items(todos, key = { it.id }) { todo ->
                            TodoRow(todo = todo, onToggle = { onToggleTodo(todo) }, onDelete = { onDeleteTodo(todo) })
                        }
                    }
                }
            }
        }
    }

    if (showEventSheet) {
        CreateEventSheet(
            busy = busy,
            onDismiss = { showEventSheet = false },
            onSubmit = { title, startIso, endIso, location ->
                onCreateEvent(title, startIso, endIso, location)
                showEventSheet = false
            },
        )
    }
    if (showTodoSheet) {
        CreateTodoSheet(
            busy = busy,
            onDismiss = { showTodoSheet = false },
            onSubmit = { title, dueIso ->
                onCreateTodo(title, dueIso)
                showTodoSheet = false
            },
        )
    }
}

@Composable
private fun EventRow(event: WeEvent, onDelete: () -> Unit) {
    val colors = WeTheme.colors
    var confirm by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.width(54.dp)) {
            WeText(text = TimeFormat.dayLabel(event.startAt), style = WeTheme.type.caption2, color = colors.ink3)
            WeText(text = TimeFormat.time(event.startAt), style = WeTheme.type.subhead, color = colors.ink)
        }
        Box(Modifier.width(2.dp).height(32.dp).background(colors.sand))
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            WeText(text = event.title, style = WeTheme.type.headline, color = colors.ink, maxLines = 1)
            val sub = listOfNotNull(
                event.location?.takeIf { it.isNotBlank() },
                if (event.attendees.size > 1) "${event.attendees.size} 人" else null,
            ).joinToString(" · ")
            if (sub.isNotBlank()) {
                WeText(text = sub, style = WeTheme.type.caption2, color = colors.ink3, maxLines = 1)
            }
        }
        WeIconButton(
            label = "删除日程",
            onClick = { confirm = true },
            modifier = Modifier.size(40.dp),
        ) {
            WeIcon(WeIcons.Trash, contentDescription = null, size = 15.dp, tint = colors.ink3)
        }
    }
    if (confirm) {
        org.wepo2021.office.designsystem.material.WeDialog(
            title = "删除这个日程？",
            message = event.title,
            confirmText = "删除",
            destructive = true,
            onConfirm = {
                confirm = false
                onDelete()
            },
            onDismiss = { confirm = false },
        )
    }
}

@Composable
private fun TodoRow(todo: WeTodo, onToggle: () -> Unit, onDelete: () -> Unit) {
    val colors = WeTheme.colors
    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        WeCheckbox(checked = todo.done, onCheckedChange = { onToggle() }, label = todo.title)
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f).pressable(onClick = { onToggle() })) {
            WeText(
                text = todo.title,
                style = WeTheme.type.subhead,
                color = if (todo.done) colors.ink3 else colors.ink,
                maxLines = 2,
            )
            val sub = listOfNotNull(
                todo.dueAt?.let { TimeFormat.dayLabel(it) + " " + TimeFormat.time(it) },
                when (todo.priority) {
                    "high" -> "高优先级"
                    "low" -> "低优先级"
                    else -> null
                },
            ).joinToString(" · ")
            if (sub.isNotBlank()) {
                WeText(text = sub, style = WeTheme.type.caption2, color = colors.ink3)
            }
        }
        WeIconButton(label = "删除待办", onClick = onDelete, modifier = Modifier.size(40.dp)) {
            WeIcon(WeIcons.Trash, contentDescription = null, size = 14.dp, tint = colors.ink3)
        }
    }
}

@Composable
private fun CreateEventSheet(
    busy: Boolean,
    onDismiss: () -> Unit,
    onSubmit: (String, String, String, String?) -> Unit,
) {
    val zh = LocalStrings.current === ZhStrings
    var title by remember { mutableStateOf("") }
    var dayIndex by remember { mutableStateOf(0) }
    var hour by remember { mutableStateOf("09") }
    var minute by remember { mutableStateOf("00") }
    var duration by remember { mutableStateOf(60) }
    var location by remember { mutableStateOf("") }

    WeSheet(onDismiss = onDismiss, title = if (zh) "新建日程" else "New event") {
        WeTextField(value = title, onValueChange = { title = it }, placeholder = if (zh) "日程标题" else "Title", maxLength = 120)
        Spacer(Modifier.height(10.dp))
        WeSegmented(
            options = listOf(if (zh) "今天" else "Today", if (zh) "明天" else "Tomorrow"),
            selectedIndex = dayIndex,
            onSelect = { dayIndex = it },
            fillWidth = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            WeTextField(
                value = hour,
                onValueChange = { hour = it.filter { c -> c.isDigit() }.take(2) },
                placeholder = "HH",
                label = if (zh) "开始小时" else "Hour",
                maxLength = 2,
                modifier = Modifier.weight(1f),
            )
            WeTextField(
                value = minute,
                onValueChange = { minute = it.filter { c -> c.isDigit() }.take(2) },
                placeholder = "mm",
                label = if (zh) "分钟" else "Minute",
                maxLength = 2,
                modifier = Modifier.weight(1f),
            )
        }
        Spacer(Modifier.height(10.dp))
        WeSegmented(
            options = listOf("30 分钟", "60 分钟", "90 分钟"),
            selectedIndex = when (duration) {
                30 -> 0
                90 -> 2
                else -> 1
            },
            onSelect = { duration = listOf(30, 60, 90)[it] },
            fillWidth = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(10.dp))
        WeTextField(value = location, onValueChange = { location = it }, placeholder = if (zh) "地点（可选）" else "Location (optional)", maxLength = 80)
        Spacer(Modifier.height(14.dp))
        WeButton(
            text = if (zh) "创建" else "Create",
            onClick = {
                val h = hour.toIntOrNull()?.coerceIn(0, 23) ?: 9
                val m = minute.toIntOrNull()?.coerceIn(0, 59) ?: 0
                val date = LocalDate.now().plusDays(dayIndex.toLong())
                val start = date.atTime(LocalTime.of(h, m)).atZone(ZoneId.systemDefault()).toInstant()
                val end = start.plusSeconds(duration * 60L)
                onSubmit(title.trim(), start.toString(), end.toString(), location.trim().ifBlank { null })
            },
            enabled = !busy && title.isNotBlank(),
            loading = busy,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun CreateTodoSheet(busy: Boolean, onDismiss: () -> Unit, onSubmit: (String, String?) -> Unit) {
    val zh = LocalStrings.current === ZhStrings
    var title by remember { mutableStateOf("") }
    var priority by remember { mutableStateOf(1) }
    WeSheet(onDismiss = onDismiss, title = if (zh) "新建待办" else "New to-do") {
        WeTextField(value = title, onValueChange = { title = it }, placeholder = if (zh) "要做什么" else "What to do", maxLength = 160)
        Spacer(Modifier.height(10.dp))
        WeSegmented(
            options = listOf(if (zh) "低" else "Low", if (zh) "普通" else "Normal", if (zh) "高" else "High"),
            selectedIndex = priority,
            onSelect = { priority = it },
            fillWidth = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(14.dp))
        WeButton(
            text = if (zh) "创建" else "Create",
            onClick = { onSubmit(title.trim(), null) },
            enabled = !busy && title.isNotBlank(),
            loading = busy,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(8.dp))
    }
}
