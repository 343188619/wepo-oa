package com.wepo.oa.ui

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.core.content.ContextCompat
import com.wepo.oa.data.AppState
import com.wepo.oa.data.EventItem
import com.wepo.oa.data.Message
import com.wepo.oa.data.Todo
import com.wepo.oa.data.User
import com.wepo.oa.ui.theme.Acid
import com.wepo.oa.ui.theme.Danger
import com.wepo.oa.ui.theme.Faint
import com.wepo.oa.ui.theme.Ink
import com.wepo.oa.ui.theme.Line
import com.wepo.oa.ui.theme.Muted
import com.wepo.oa.ui.theme.OnAccent
import com.wepo.oa.ui.theme.Panel
import com.wepo.oa.ui.theme.Paper
import com.wepo.oa.ui.theme.Paper2
import com.wepo.oa.util.defaultDueInput
import com.wepo.oa.util.defaultStartInput
import com.wepo.oa.util.fileNameOf
import com.wepo.oa.util.fileSize
import com.wepo.oa.util.formatDateTime
import com.wepo.oa.util.isoToLocalInput
import com.wepo.oa.util.localInputToIso
import com.wepo.oa.util.todayKey
import com.wepo.oa.util.openLocalFile
import com.wepo.oa.util.qrBitmap
import com.wepo.oa.util.readBytes
import com.wepo.oa.util.relativeTime
import com.wepo.oa.util.saveImageToGallery
import com.wepo.oa.util.statusLabel
import kotlinx.coroutines.launch
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.io.ByteArrayOutputStream
import java.io.File
import java.text.SimpleDateFormat
import java.util.Locale

@Composable
fun CalendarScreen(state: AppState) {
    val boot = state.boot ?: return
    val scope = rememberCoroutineScope()
    var tabIndex by remember { mutableStateOf(0) }
    val calendarListState = rememberPersistentLazyListState("calendar:$tabIndex")
    var creating by remember { mutableStateOf(false) }
    var title by remember { mutableStateOf("") }
    var start by remember { mutableStateOf(defaultStartInput()) }
    var end by remember { mutableStateOf(defaultStartInput()) }
    var location by remember { mutableStateOf("") }
    var due by remember { mutableStateOf(defaultDueInput()) }
    var priority by remember { mutableStateOf("medium") }
    var busy by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    var deletingTodo by remember { mutableStateOf<Todo?>(null) }
    var deleteBusy by remember { mutableStateOf(false) }
    var editingEvent by remember { mutableStateOf<EventItem?>(null) }
    var deletingEvent by remember { mutableStateOf<EventItem?>(null) }
    var eventDeleteBusy by remember { mutableStateOf(false) }
    var todoToggleBusy by remember { mutableStateOf<String?>(null) }
    val canManageEvents = boot.me.role == "admin" || boot.me.role == "exec"

    val events = boot.events.sortedBy { it.start }.filter {
        query.isBlank() || it.title.contains(query, true) || it.location.contains(query, true)
    }
    val todoList = boot.todos.sortedWith(compareBy({ it.done }, { it.due })).filter {
        query.isBlank() || it.title.contains(query, true) || it.related.contains(query, true)
    }

    Column(modifier = Modifier.fillMaxSize().background(Paper)) {
        AppHeader(
            title = "日程待办",
            subtitle = "${events.size} 个日程 · ${boot.todos.count { !it.done }} 项待办",
            onBack = { state.pop() },
            actions = {
                SmallAction("新建") {
                    editingEvent = null
                    title = ""
                    start = defaultStartInput()
                    end = defaultStartInput()
                    location = ""
                    tabIndex = 0
                    creating = true
                }
            }
        )
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Chip("日程", selected = tabIndex == 0) { tabIndex = 0 }
            Chip("待办", selected = tabIndex == 1) { tabIndex = 1 }
        }
        Box(modifier = Modifier.padding(horizontal = 18.dp, vertical = 4.dp)) {
            WField(
                "搜索${if (tabIndex == 0) "日程" else "待办"}",
                query,
                { query = it },
                if (tabIndex == 0) "标题或地点" else "标题或关联内容"
            )
        }
        if (tabIndex == 0) {
            LazyColumn(state = calendarListState, modifier = Modifier.fillMaxSize()) {
                items(events, key = { it.id }) { event ->
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 11.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Column(modifier = Modifier.width(52.dp)) {
                            Text(
                                SimpleDateFormat("MM-dd", Locale.CHINA).format(
                                    com.wepo.oa.util.parseIso(event.start) ?: java.util.Date()
                                ),
                                fontSize = 11.sp,
                                color = Muted,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                SimpleDateFormat("HH:mm", Locale.CHINA).format(
                                    com.wepo.oa.util.parseIso(event.start) ?: java.util.Date()
                                ),
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Black,
                                color = Ink
                            )
                        }
                        Box(Modifier.padding(top = 4.dp).size(6.dp).background(Acid))
                        Column(modifier = Modifier.padding(start = 10.dp).weight(1f)) {
                            Text(event.title, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Ink)
                            Text(
                                "${event.location.ifBlank { "未设置地点" }} · ${event.attendees.size} 人参与",
                                fontSize = 10.sp,
                                color = Muted
                            )
                            if (event.attendees.isNotEmpty()) {
                                Text(
                                    event.attendees.mapNotNull { state.userById(it)?.name }.joinToString("、"),
                                    fontSize = 9.sp,
                                    color = Faint,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (event.ownerId == boot.me.id || canManageEvents) {
                                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(
                                        "编辑",
                                        fontSize = 10.sp,
                                        color = Ink,
                                        modifier = Modifier
                                            .semantics { contentDescription = "event-edit:${event.id}" }
                                            .clickable {
                                            editingEvent = event
                                            title = event.title
                                            start = isoToLocalInput(event.start)
                                            end = isoToLocalInput(event.end)
                                            location = event.location
                                            tabIndex = 0
                                            creating = true
                                        }.padding(horizontal = 4.dp, vertical = 5.dp)
                                    )
                                    Text(
                                        "删除",
                                        fontSize = 10.sp,
                                        color = Danger,
                                        modifier = Modifier
                                            .semantics { contentDescription = "event-delete:${event.id}" }
                                            .clickable { deletingEvent = event }
                                            .padding(horizontal = 4.dp, vertical = 5.dp)
                                    )
                                }
                            }
                        }
                    }
                    Hairline(Line)
                }
                if (events.isEmpty()) item {
                    EmptyState(if (query.isBlank()) "暂无日程" else "没有匹配的日程", if (query.isBlank()) "点击右上角新建日程" else "试试其他标题或地点")
                }
                item { Spacer(Modifier.height(24.dp)) }
            }
        } else {
            LazyColumn(state = calendarListState, modifier = Modifier.fillMaxSize()) {
                items(todoList, key = { it.id }) { todo ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .semantics { contentDescription = "todo-toggle:${todo.id}" }
                            .clickable(enabled = todoToggleBusy == null) {
                                if (todoToggleBusy != null) return@clickable
                                todoToggleBusy = todo.id
                                scope.launch {
                                    try {
                                        state.api.updateTodo(todo.id, !todo.done)
                                        state.refresh()
                                        if (todo.done) state.toast("待办已重新打开")
                                    } catch (e: Exception) {
                                        state.toast(e.message ?: "状态更新失败")
                                    } finally {
                                        todoToggleBusy = null
                                    }
                                }
                            }
                            .padding(horizontal = 18.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(20.dp)
                                .background(if (todo.done) Acid else Paper2),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(if (todo.done) "✓" else "", fontSize = 11.sp, color = Ink, fontWeight = FontWeight.Black)
                        }
                        Column(modifier = Modifier.padding(start = 10.dp).weight(1f)) {
                            Text(
                                todo.title,
                                fontSize = 13.sp,
                                color = if (todo.done) Faint else Ink,
                                fontWeight = FontWeight.Medium
                            )
                            Text(
                                "截止 ${formatDateTime(todo.due)} · ${todoPriority(todo.priority)}",
                                fontSize = 9.sp,
                                color = Faint
                            )
                        }
                        Text(
                            "删除",
                            fontSize = 10.sp,
                            color = Danger,
                            modifier = Modifier.clickable { deletingTodo = todo }.padding(6.dp)
                        )
                    }
                    Hairline(Line)
                }
                if (todoList.isEmpty()) item {
                    EmptyState(if (query.isBlank()) "待办已清空" else "没有匹配的待办", if (query.isBlank()) "今天没有未完成的任务" else "试试其他标题或关联内容")
                }
                item { Spacer(Modifier.height(24.dp)) }
            }
        }
    }

    val todoToDelete = deletingTodo
    if (todoToDelete != null) {
        ConfirmDialog(
            title = "删除待办",
            message = "确定删除「${todoToDelete.title}」？删除后无法恢复，也不能通过撤销重建原记录。",
            confirmText = "确认删除",
            danger = true,
            busy = deleteBusy,
            onConfirm = {
                if (deleteBusy) return@ConfirmDialog
                deleteBusy = true
                scope.launch {
                    try {
                        state.api.deleteTodo(todoToDelete.id)
                        state.refresh()
                        deletingTodo = null
                        state.toast("待办已删除，无法恢复")
                    } catch (e: Exception) {
                        state.toast(e.message ?: "删除失败，请重试")
                    } finally {
                        deleteBusy = false
                    }
                }
            },
            onDismiss = { deletingTodo = null }
        )
    }

    val eventToDelete = deletingEvent
    if (eventToDelete != null) {
        ConfirmDialog(
            title = "删除日程",
            message = "确定删除「${eventToDelete.title}」？删除后无法恢复，参与人的日程中也将不再显示。",
            confirmText = "确认删除",
            danger = true,
            busy = eventDeleteBusy,
            onConfirm = {
                if (eventDeleteBusy) return@ConfirmDialog
                eventDeleteBusy = true
                scope.launch {
                    try {
                        state.api.deleteEvent(eventToDelete.id)
                        state.refresh()
                        deletingEvent = null
                        state.toast("日程已删除，无法恢复")
                    } catch (e: Exception) {
                        state.toast(e.message ?: "删除失败，请重试")
                    } finally {
                        eventDeleteBusy = false
                    }
                }
            },
            onDismiss = { deletingEvent = null }
        )
    }

    if (creating) {
        Dialog(onDismissRequest = { if (!busy) { creating = false; editingEvent = null } }) {
            Column(modifier = Modifier.background(Panel).padding(18.dp)) {
                Text(
                    if (editingEvent != null) "编辑日程" else "新建日程 / 待办",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Black,
                    color = Ink
                )
                Spacer(Modifier.height(10.dp))
                if (editingEvent == null) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Chip("新建日程", selected = tabIndex == 0) { tabIndex = 0 }
                        Chip("新建待办", selected = tabIndex == 1) { tabIndex = 1 }
                    }
                }
                Spacer(Modifier.height(10.dp))
                if (tabIndex == 0) {
                    WField("日程标题", title, { title = it }, "例如：产品评审会")
                    Spacer(Modifier.height(8.dp))
                    WField("开始时间", start, { start = it }, "2026-12-04T09:00")
                    Spacer(Modifier.height(8.dp))
                    WField("结束时间", end, { end = it }, "2026-12-04T10:00")
                    Spacer(Modifier.height(8.dp))
                    WField("地点", location, { location = it }, "会议室 / 线上")
                } else {
                    WField("待办内容", title, { title = it }, "例如：提交季度复盘文档")
                    Spacer(Modifier.height(8.dp))
                    WField("截止时间", due, { due = it }, "2026-12-04T18:00")
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("high" to "高", "medium" to "中", "low" to "低").forEach { (value, label) ->
                            Chip(label, selected = priority == value) { priority = value }
                        }
                    }
                }
                Spacer(Modifier.height(16.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    GhostButton("取消") { if (!busy) { creating = false; editingEvent = null } }
                    PrimaryButton(if (busy) "保存中…" else "保存", modifier = Modifier.weight(1f), enabled = !busy) {
                        if (title.isBlank()) {
                            state.toast("请填写标题")
                            return@PrimaryButton
                        }
                        busy = true
                        scope.launch {
                            try {
                                if (tabIndex == 0) {
                                    val startIso = localInputToIso(start) ?: throw Exception("开始时间格式不正确")
                                    val endIso = localInputToIso(end) ?: startIso
                                    val event = editingEvent
                                    if (event == null) {
                                        state.api.createEvent(title.trim(), startIso, endIso, location.trim(), emptyList())
                                    } else {
                                        state.api.updateEvent(
                                            event.id, title.trim(), startIso, endIso,
                                            location.trim(), event.attendees
                                        )
                                    }
                                } else {
                                    val dueIso = localInputToIso(due) ?: throw Exception("截止时间格式不正确")
                                    state.api.createTodo(title.trim(), dueIso, priority, "")
                                }
                                state.refresh()
                                creating = false
                                editingEvent = null
                                title = ""
                                start = defaultStartInput()
                                end = defaultStartInput()
                                location = ""
                                due = defaultDueInput()
                                state.toast("已保存")
                            } catch (e: Exception) {
                                state.toast(e.message ?: "保存失败")
                            } finally {
                                busy = false
                            }
                        }
                    }
                }
            }
        }
    }
}

private data class TodoView(val id: String)

private fun todoPriority(priority: String): String = when (priority) {
    "high" -> "高优先级"
    "low" -> "低优先级"
    else -> "中优先级"
}
@Composable
fun HrScreen(state: AppState) {
    val boot = state.boot ?: return
    val scope = rememberCoroutineScope()
    var tabIndex by remember { mutableStateOf(0) }
    val hrListState = rememberPersistentLazyListState("hr:$tabIndex")
    var query by remember { mutableStateOf("") }
    var showHrAction by remember { mutableStateOf(false) }
    var hrBusy by remember { mutableStateOf(false) }
    var hrUserQuery by remember { mutableStateOf("") }
    var hrUserId by remember { mutableStateOf("") }
    var hrKind by remember { mutableStateOf("转正") }
    var hrDeptId by remember { mutableStateOf("") }
    var hrTitle by remember { mutableStateOf("") }
    var contractEnd by remember { mutableStateOf(todayKey()) }
    var hrReason by remember { mutableStateOf("") }
    val users = boot.users.filter { it.role != "bot" }
    val canManageHr = boot.me.role in listOf("admin", "exec") ||
        Regex("人事|人力资源|HR", RegexOption.IGNORE_CASE).containsMatchIn(boot.me.title)
    val month = com.wepo.oa.util.todayKey().take(7)
    val newJoiners = users.filter { it.joinDate.startsWith(month) }
    val active = users.count { it.status == "active" }
    val frozen = users.count { it.status == "frozen" }
    val filtered = users.filter {
        query.isBlank() || it.name.contains(query, true) || it.title.contains(query, true) ||
            it.employeeNo.contains(query, true)
    }

    Column(modifier = Modifier.fillMaxSize().background(Paper)) {
        AppHeader(
            title = "人事管理",
            subtitle = "员工档案 · 组织架构 · 人事流程",
            onBack = { state.pop() },
            actions = {
                if (canManageHr) {
                    SmallAction("办理人事流程") {
                        val first = users.firstOrNull()
                        hrUserId = first?.id.orEmpty()
                        hrUserQuery = first?.name.orEmpty()
                        hrDeptId = first?.deptId.orEmpty()
                        hrTitle = first?.title.orEmpty()
                        hrKind = "转正"
                        hrReason = ""
                        showHrAction = true
                    }
                }
            }
        )
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            HrMetric("在职", "$active", Modifier.weight(1f))
            HrMetric("部门", "${boot.departments.size}", Modifier.weight(1f))
            HrMetric("本月入职", "${newJoiners.size}", Modifier.weight(1f))
            HrMetric("冻结", "$frozen", Modifier.weight(1f))
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 18.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            listOf("员工档案", "部门概览", "人事流程", "合同", "薪酬", "绩效", "招聘", "培训").forEachIndexed { index, label ->
                Chip(label, selected = tabIndex == index) { tabIndex = index }
            }
        }
        Spacer(Modifier.height(8.dp))
        if (tabIndex >= 5) {
            Text(
                "演示数据 · 与 Web 端一致，仅用于功能预览",
                fontSize = 9.sp, color = Faint,
                modifier = Modifier.padding(horizontal = 18.dp, vertical = 2.dp)
            )
        }
        when (tabIndex) {
            0 -> {
                Box(modifier = Modifier.padding(horizontal = 18.dp, vertical = 4.dp)) {
                    WField("搜索员工", query, { query = it }, "姓名 / 职位 / 工号")
                }
                LazyColumn(state = hrListState, modifier = Modifier.fillMaxSize()) {
                    items(filtered, key = { it.id }) { user ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { state.push("profile", user.id) }
                                .padding(horizontal = 18.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Avatar(user = user, size = 38.dp, state = state, showOnline = true)
                            Column(modifier = Modifier.padding(start = 11.dp).weight(1f)) {
                                Text(user.name, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Ink)
                                Text(
                                    "${user.employeeNo} · ${user.title} · ${state.deptName(user.deptId)}",
                                    fontSize = 10.sp,
                                    color = Muted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text("入职 ${user.joinDate.ifBlank { "—" }}", fontSize = 9.sp, color = Faint)
                            }
                            Badge(if (user.status == "active") "在职" else "冻结", tone = if (user.status == "active") Acid else Paper2)
                        }
                        Hairline(Line)
                    }
                    item { Spacer(Modifier.height(24.dp)) }
                }
            }
            1 -> LazyColumn(state = hrListState, modifier = Modifier.fillMaxSize()) {
                items(boot.departments, key = { it.id }) { dept ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { state.routes.clear(); state.tab = 1 }
                            .padding(horizontal = 18.dp, vertical = 11.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier.size(38.dp).background(Paper2),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(dept.name.take(1), fontSize = 14.sp, fontWeight = FontWeight.Black, color = Ink)
                        }
                        Column(modifier = Modifier.padding(start = 11.dp).weight(1f)) {
                            Text(dept.name, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Ink)
                            Text(
                                "负责人 ${state.userById(dept.leaderId)?.name ?: "—"} · ${dept.memberCount} 人",
                                fontSize = 10.sp,
                                color = Muted
                            )
                        }
                        Text("查看 →", fontSize = 10.sp, color = Faint)
                    }
                    Hairline(Line)
                }
                item { Spacer(Modifier.height(24.dp)) }
            }
            2 -> LazyColumn(state = hrListState, modifier = Modifier.fillMaxSize()) {
                item { SectionLabel("人事相关审批", "${boot.approvals.size}") }
                items(boot.approvals.filter { it.type.contains("请假") || it.type.contains("人事") || it.type.contains("报销") }, key = { it.id }) { approval ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { state.push("approvals", "all") }
                            .padding(horizontal = 18.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(approval.title, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Ink)
                            Text(
                                "${state.userById(approval.applicantId)?.name ?: ""} · ${relativeTime(approval.createdAt)}",
                                fontSize = 9.sp,
                                color = Muted
                            )
                        }
                        Badge(statusLabel(approval.status), tone = if (approval.status == "pending") Acid else Paper2)
                    }
                    Hairline(Line)
                }
                item { SectionLabel("公文与证明", "${boot.documents.size}") }
                items(boot.documents.take(6), key = { "doc" + it.id }) { doc ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { state.push("documents") }
                            .padding(horizontal = 18.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(doc.title, fontSize = 13.sp, color = Ink, modifier = Modifier.weight(1f))
                        Text(doc.status, fontSize = 10.sp, color = Muted)
                    }
                    Hairline(Line)
                }
                item { Spacer(Modifier.height(24.dp)) }
            }
            3 -> HrContractList(filtered)
            4 -> HrPayrollList(filtered, canManageHr)
            5 -> HrPerformancePanel()
            6 -> HrRecruitPanel()
            7 -> HrTrainingPanel()
        }
    }

    if (showHrAction && boot.me.role == "admin") {
        val selectedUser = users.firstOrNull { it.id == hrUserId }
        val filteredHrUsers = users.filter {
            hrUserQuery.isBlank() || it.name.contains(hrUserQuery, true) ||
                it.employeeNo.contains(hrUserQuery, true)
        }.take(6)
        Dialog(onDismissRequest = { if (!hrBusy) showHrAction = false }) {
            Column(
                modifier = Modifier
                    .background(Panel)
                    .padding(18.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                Text("办理人事流程", fontSize = 19.sp, fontWeight = FontWeight.Black, color = Ink)
                Text(
                    "提交后进入审批，全部审批通过后才会同步档案；不会直接修改成员状态。",
                    fontSize = 10.sp,
                    color = Muted,
                    lineHeight = 15.sp,
                    modifier = Modifier.padding(vertical = 8.dp)
                )
                WField("搜索员工", hrUserQuery, { hrUserQuery = it }, "姓名 / 工号")
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    filteredHrUsers.forEach { user ->
                        Chip(user.name, selected = hrUserId == user.id) {
                            hrUserId = user.id
                            hrUserQuery = user.name
                            hrDeptId = user.deptId
                            if (hrTitle.isBlank()) hrTitle = user.title
                        }
                    }
                }
                Text(
                    selectedUser?.let { "已选：${it.name} · ${state.deptName(it.deptId)} · ${it.title}" }
                        ?: "请选择目标员工",
                    fontSize = 10.sp,
                    color = Muted,
                    modifier = Modifier.padding(top = 6.dp)
                )
                Spacer(Modifier.height(10.dp))
                Text("事项", fontSize = 10.sp, color = Muted, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(4.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("转正", "调岗调薪", "离职", "合同续签").forEach { kind ->
                        Chip(kind, selected = hrKind == kind) { hrKind = kind }
                    }
                }
                if (hrKind == "调岗调薪") {
                    Spacer(Modifier.height(10.dp))
                    Text("调入部门", fontSize = 10.sp, color = Muted, fontWeight = FontWeight.Bold)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        boot.departments.take(5).forEach { dept ->
                            Chip(dept.name, selected = hrDeptId == dept.id) { hrDeptId = dept.id }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    WField("新职位", hrTitle, { hrTitle = it }, "填写调整后的职位；不填则保留原职位")
                }
                if (hrKind == "合同续签") {
                    Spacer(Modifier.height(8.dp))
                    WField("新合同到期日（yyyy-MM-dd）", contractEnd, { contractEnd = it }, "例如 2029-12-31")
                }
                if (hrKind == "离职") {
                    Text(
                        "审批全部通过后，成员将被冻结，其所有登录会话会被下线；请确认已完成工作交接。",
                        fontSize = 11.sp,
                        color = Danger,
                        lineHeight = 17.sp,
                        modifier = Modifier.padding(top = 10.dp)
                    )
                }
                Spacer(Modifier.height(8.dp))
                WField("流程说明", hrReason, { hrReason = it }, "选填：交接、续签或异动说明", singleLine = false, minLines = 2)
                Spacer(Modifier.height(14.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    GhostButton("取消") { if (!hrBusy) showHrAction = false }
                    PrimaryButton(
                        if (hrBusy) "提交中…" else "提交审批",
                        modifier = Modifier.weight(1f),
                        enabled = !hrBusy
                    ) {
                        val target = selectedUser
                        if (target == null) {
                            state.toast("请选择目标员工")
                            return@PrimaryButton
                        }
                        if (hrKind == "调岗调薪" && hrDeptId.isBlank() && hrTitle.isBlank()) {
                            state.toast("请选择部门或填写新职位")
                            return@PrimaryButton
                        }
                        if (hrKind == "合同续签" &&
                            !Regex("^\\d{4}-\\d{2}-\\d{2}$").matches(contractEnd.trim())
                        ) {
                            state.toast("请填写正确的合同到期日")
                            return@PrimaryButton
                        }
                        hrBusy = true
                        scope.launch {
                            try {
                                val approverIds = emptyList<String>()
                                state.api.createApproval(
                                    title = "${target.name} · $hrKind",
                                    type = "人事",
                                    amount = null,
                                    reason = hrReason.trim().ifBlank {
                                        "${hrKind}流程，全部审批通过后生效。发起人：${boot.me.name}"
                                    },
                                    approverIds = approverIds,
                                    form = buildMap {
                                        put("员工", target.name)
                                        put("事项", hrKind)
                                        put("部门", state.deptName(hrDeptId.ifBlank { target.deptId }))
                                        if (hrKind == "调岗调薪") put("新职位", hrTitle.trim().ifBlank { target.title })
                                        if (hrKind == "合同续签") put("合同到期", contractEnd.trim())
                                    },
                                    hrAction = buildJsonObject {
                                        put("kind", hrKind)
                                        put("userId", target.id)
                                        put("deptId", if (hrKind == "调岗调薪") hrDeptId else "")
                                        put("title", if (hrKind == "调岗调薪") hrTitle.trim() else "")
                                        put("contractEnd", if (hrKind == "合同续签") contractEnd.trim() else "")
                                        put("effectiveAt", todayKey())
                                    }
                                )
                                state.refresh()
                                showHrAction = false
                                state.toast("人事流程已提交，全部通过后生效")
                                state.push("approvals", "all")
                            } catch (e: Exception) {
                                state.toast(e.message ?: "提交失败，请重试")
                            } finally {
                                hrBusy = false
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HrContractList(users: List<com.wepo.oa.data.User>) {
    val now = System.currentTimeMillis()
    LazyColumn(modifier = Modifier.fillMaxSize()) {
        item {
            Text(
                "合同到期前 90 天标记为“即将到期”；未录入合同截止日时按入职日期 +3 年估算。",
                fontSize = 10.sp, color = Muted, lineHeight = 16.sp,
                modifier = Modifier.padding(horizontal = 18.dp, vertical = 8.dp)
            )
        }
        items(users.filter { it.joinDate.isNotBlank() }, key = { "contract-" + it.id }) { user ->
            val endDate = remember(user.id, user.contractEnd, user.joinDate) {
                hrContractEnd(user)
            }
            val days = ((endDate - now) / 86_400_000L).toInt()
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Avatar(user = user, size = 36.dp)
                Column(modifier = Modifier.padding(start = 10.dp).weight(1f)) {
                    Text(user.name, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Ink)
                    Text(
                        "固定期限 · 3 年 · 入职 ${user.joinDate.take(10)}",
                        fontSize = 9.sp, color = Muted
                    )
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(hrDate(endDate), fontSize = 10.sp, color = Ink, fontWeight = FontWeight.Bold)
                    Text(
                        if (days < 0) "已到期" else if (days < 90) "即将到期 · $days 天" else "有效 · $days 天",
                        fontSize = 9.sp, color = if (days < 90) Danger else Muted
                    )
                }
            }
            Hairline(Line)
        }
    }
}

@Composable
private fun HrPayrollList(users: List<com.wepo.oa.data.User>, canView: Boolean) {
    if (!canView) {
        EmptyState("仅管理员可查看薪酬", "薪酬数据已脱敏，仅管理员与授权人事可见")
        return
    }
    LazyColumn(modifier = Modifier.fillMaxSize()) {
        item {
            Text(
                "以下为 Web 端同口径的脱敏估算值，不代表实际发放金额。",
                fontSize = 10.sp, color = Muted, lineHeight = 16.sp,
                modifier = Modifier.padding(horizontal = 18.dp, vertical = 8.dp)
            )
        }
        items(users.take(40), key = { "pay-" + it.id }) { user ->
            val base = when (user.role) {
                "admin" -> 32000; "exec" -> 28000; "manager" -> 24000 else -> 18000
            }
            val allowance = 1200 + (user.id.hashCode().let { if (it < 0) -it else it } % 5) * 300
            val factor = 0.90f + (user.id.hashCode().let { if (it < 0) -it else it } % 4) * 0.05f
            val total = Math.round((base + allowance) * factor)
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(user.name, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Ink)
                    Text(
                        "基本 ¥$base · 津贴 ¥$allowance · 系数 ${"%.2f".format(factor)}",
                        fontSize = 9.sp, color = Muted
                    )
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text("¥$total", fontSize = 13.sp, fontWeight = FontWeight.Black, color = Ink)
                    Badge("已发放", tone = Paper2)
                }
            }
            Hairline(Line)
        }
    }
}

@Composable
private fun HrPerformancePanel() {
    val departments = listOf("管理层" to 92, "研发中心" to 86, "运营中心" to 78, "职能支持" to 81)
    Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(18.dp)) {
        SectionLabel("Q4 绩效进度", "进行中")
        departments.forEach { (name, progress) ->
            Column(modifier = Modifier.padding(vertical = 8.dp)) {
                Row {
                    Text(name, fontSize = 11.sp, color = Ink, modifier = Modifier.weight(1f))
                    Text("$progress%", fontSize = 10.sp, color = Muted)
                }
                Spacer(Modifier.height(5.dp))
                Box(Modifier.fillMaxWidth().height(6.dp).background(Paper2)) {
                    Box(Modifier.fillMaxWidth(progress / 100f).height(6.dp).background(Ink))
                }
            }
        }
        Spacer(Modifier.height(16.dp))
        SectionLabel("评级分布")
        listOf("S / 卓越" to 12, "A / 优秀" to 58, "B / 良好" to 96, "C / 待改进" to 14).forEach { (label, count) ->
            Row(modifier = Modifier.fillMaxWidth().padding(vertical = 7.dp)) {
                Text(label, fontSize = 11.sp, color = Muted, modifier = Modifier.weight(1f))
                Text("$count", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Ink)
            }
            Hairline(Line)
        }
    }
}

@Composable
private fun HrRecruitPanel() {
    val jobs = listOf(
        Triple("高级 Android 工程师", "研发中心", "招聘 2 人 · 候选人 18"),
        Triple("前端开发工程师", "研发中心", "招聘 3 人 · 候选人 26"),
        Triple("客户成功经理", "运营中心", "招聘 1 人 · 候选人 9"),
        Triple("财务主管", "职能中心", "招聘 1 人 · 候选人 6")
    )
    LazyColumn(modifier = Modifier.fillMaxSize()) {
        items(jobs, key = { it.first }) { job ->
            Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 12.dp)) {
                Row {
                    Badge(job.second)
                    Spacer(Modifier.width(6.dp))
                    Badge("招聘中", tone = Acid)
                }
                Text(job.first, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Ink, modifier = Modifier.padding(top = 7.dp))
                Text(job.third, fontSize = 10.sp, color = Muted, modifier = Modifier.padding(top = 3.dp))
            }
            Hairline(Line)
        }
    }
}

@Composable
private fun HrTrainingPanel() {
    val courses = listOf(
        Triple("新员工入职训练营", 86, "12 期 · 326 人参与"),
        Triple("信息安全与合规", 92, "全员必修 · 184 人已完成"),
        Triple("管理者领导力", 64, "第三期 · 28 人参与"),
        Triple("业务系统操作指南", 73, "持续更新 · 212 人参与")
    )
    Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        SectionLabel("学习项目", "4 门")
        courses.forEach { (name, progress, meta) ->
            Column(modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp)) {
                Row {
                    Text(name, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Ink, modifier = Modifier.weight(1f))
                    Text("$progress%", fontSize = 10.sp, color = Muted)
                }
                Text(meta, fontSize = 9.sp, color = Faint, modifier = Modifier.padding(top = 2.dp))
                Spacer(Modifier.height(6.dp))
                Box(Modifier.fillMaxWidth().height(5.dp).background(Paper2)) {
                    Box(Modifier.fillMaxWidth(progress / 100f).height(5.dp).background(Acid))
                }
            }
            Hairline(Line)
        }
    }
}

private fun hrContractEnd(user: com.wepo.oa.data.User): Long {
    val stored = user.contractEnd?.takeIf { it.length >= 10 }
    val date = stored ?: run {
        val start = user.joinDate.take(10)
        if (start.length >= 10) "${start.substring(0, 4).toIntOrNull()?.plus(3) ?: 2029}-${start.substring(5, 10)}" else ""
    }
    return runCatching {
        java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.CHINA).parse(date.take(10))?.time ?: 0L
    }.getOrDefault(0L)
}

private fun hrDate(timestamp: Long): String =
    if (timestamp <= 0L) "—" else java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.CHINA).format(java.util.Date(timestamp))

@Composable
private fun HrMetric(label: String, value: String, modifier: Modifier) {
    Column(
        modifier = modifier.background(Panel).padding(horizontal = 10.dp, vertical = 9.dp)
    ) {
        Text(value, fontSize = 19.sp, fontWeight = FontWeight.Black, color = Ink)
        Text(label, fontSize = 9.sp, color = Muted)
    }
}

@Composable
fun ToolsScreen(state: AppState) {
    val boot = state.boot ?: return
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var busy by remember { mutableStateOf(false) }
    var showDownloads by remember { mutableStateOf(false) }
    var showFavorites by remember { mutableStateOf(false) }
    var showMyCard by remember { mutableStateOf(false) }
    var lastLink by remember { mutableStateOf<String?>(null) }
    var confirmClearCache by remember { mutableStateOf(false) }
    var favoriteBusyId by remember { mutableStateOf<String?>(null) }
    var favoriteUndo by remember { mutableStateOf<List<Message>?>(null) }
    var pendingFavoriteClear by remember { mutableStateOf<List<Message>?>(null) }
    var favoriteMessages by remember { mutableStateOf<List<Message>>(emptyList()) }
    var favoritesLoading by remember { mutableStateOf(false) }
    var favoritesError by remember { mutableStateOf<String?>(null) }
    val me = boot.me
    val scanner = rememberLauncherForActivityResult(com.journeyapps.barcodescanner.ScanContract()) { result ->
        val content = result.contents
        if (content.isNullOrBlank()) return@rememberLauncherForActivityResult
        when {
            content.startsWith("/documents/") -> state.push("documents")
            content.startsWith("/attendance") || content.contains("attendance") -> state.push("attendance")
            content.startsWith("/meetings/") -> state.push("meeting", content.substringAfterLast('/'))
            content.startsWith("wepo://contact/") -> state.push("profile", content.removePrefix("wepo://contact/"))
            content.startsWith("wepo://user/") -> state.push("profile", content.removePrefix("wepo://user/"))
            content.startsWith("user:") -> state.push("profile", content.removePrefix("user:"))
            content.contains("/profile/") -> state.push("profile", content.substringAfterLast('/'))
            else -> state.toast("扫码内容：${content.take(60)}")
        }
    }
    val cameraPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) {
            scanner.launch(
                com.journeyapps.barcodescanner.ScanOptions().apply {
                    setDesiredBarcodeFormats(com.journeyapps.barcodescanner.ScanOptions.QR_CODE)
                    setPrompt("将维科办公二维码放入取景框")
                    setBeepEnabled(false)
                    setOrientationLocked(false)
                }
            )
        } else {
            state.toast("需要相机权限才能扫码")
        }
    }
    fun openScanner() {
        val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        if (granted) {
            scanner.launch(
                com.journeyapps.barcodescanner.ScanOptions().apply {
                    setDesiredBarcodeFormats(com.journeyapps.barcodescanner.ScanOptions.QR_CODE)
                    setPrompt("将维科办公二维码放入取景框")
                    setBeepEnabled(false)
                    setOrientationLocked(false)
                }
            )
        } else {
            cameraPermission.launch(Manifest.permission.CAMERA)
        }
    }

    fun updateFavoriteLocally(messageId: String, favoritedBy: List<String>) {
        favoriteMessages = favoriteMessages.map {
            if (it.id == messageId) it.copy(favoritedBy = favoritedBy) else it
        }
        state.boot?.let { current ->
            state.boot = current.copy(
                messages = current.messages.map {
                    if (it.id == messageId) it.copy(favoritedBy = favoritedBy) else it
                }
            )
        }
    }

    fun loadFavorites() {
        if (favoritesLoading) return
        favoritesLoading = true
        favoritesError = null
        scope.launch {
            try {
                favoriteMessages = state.api.myFavorites().messages
            } catch (e: Exception) {
                favoritesError = e.message ?: "收藏加载失败"
            } finally {
                favoritesLoading = false
            }
        }
    }

    fun cancelFavorite(message: Message) {
        if (favoriteBusyId != null) return
        scope.launch {
            favoriteBusyId = message.id
            try {
                val response = state.api.setMessageFavorite(message.id, false)
                updateFavoriteLocally(message.id, response.message.favoritedBy)
                favoriteMessages = favoriteMessages.filterNot { it.id == message.id }
                favoriteUndo = listOf(message)
            } catch (e: Exception) {
                state.toast(e.message ?: "取消收藏失败")
            } finally {
                favoriteBusyId = null
            }
        }
    }

    fun restoreFavorites(snapshot: List<Message>) {
        if (snapshot.isEmpty() || favoriteBusyId != null) return
        scope.launch {
            favoriteBusyId = "undo"
            val failed = mutableListOf<String>()
            snapshot.forEach { message ->
                try {
                    val previousAt = state.me?.id?.let { message.favoriteAt[it] }
                    val response = state.api.setMessageFavorite(message.id, true, previousAt)
                    updateFavoriteLocally(message.id, response.message.favoritedBy)
                } catch (_: Exception) {
                    failed += message.id
                }
            }
            state.refresh()
            favoriteUndo = null
            state.toast(
                if (failed.isEmpty()) "已恢复 ${snapshot.size} 条收藏"
                else "${failed.size} 条收藏恢复失败，请重试"
            )
            favoriteBusyId = null
        }
    }

    fun clearFavorites(snapshot: List<Message>) {
        if (snapshot.isEmpty() || favoriteBusyId != null) return
        scope.launch {
            favoriteBusyId = "clear"
            val removed = mutableListOf<Message>()
            var failed = 0
            snapshot.forEach { message ->
                try {
                    val response = state.api.setMessageFavorite(message.id, false)
                    updateFavoriteLocally(message.id, response.message.favoritedBy)
                    removed += message
                } catch (_: Exception) {
                    failed += 1
                }
            }
            state.refresh()
            favoriteUndo = removed.takeIf { it.isNotEmpty() }
            state.toast(
                when {
                    failed == 0 -> "已取消 ${removed.size} 条收藏，可撤销"
                    removed.isEmpty() -> "清空收藏失败，请重试"
                    else -> "$failed 条取消失败，${removed.size} 条已取消，可撤销"
                }
            )
            favoriteBusyId = null
        }
    }

    val uploader = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        state.transfers.uploadUri(uri, source = "drive") { item ->
            scope.launch {
                state.refresh()
                lastLink = "${state.session.server}/api/files/${item.id}"
                state.success("文件已上传，可在顶部查看进度")
            }
        }
    }

    Column(modifier = Modifier.fillMaxSize().background(Paper)) {
        AppHeader(title = "工具箱", subtitle = "效率工具与文件传输", onBack = { state.pop() })
        Column(modifier = Modifier.weight(1f).verticalScroll(rememberScrollState())) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(Panel)
                .padding(16.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Avatar(user = me, size = 44.dp, state = state)
                Column(modifier = Modifier.padding(start = 12.dp).weight(1f)) {
                    Text(me.name, fontSize = 15.sp, fontWeight = FontWeight.Black, color = Ink)
                    Text("${me.employeeNo} · ${me.title}", fontSize = 10.sp, color = Muted)
                }
                Badge(if (state.wsState == "online") "实时在线" else "离线", tone = if (state.wsState == "online") Acid else Paper2)
            }
        }
        Hairline()
        ToolRow("S", "扫一扫", "扫描员工名片、公文与签到二维码") { openScanner() }
        ToolRow("M", "我的名片", "出示二维码，同事扫码打开你的资料") { showMyCard = true }
        ToolRow("T", "文件传输助手", if (busy) "上传中…" else "上传文件到企业云盘，生成可分享链接") {
            uploader.launch(arrayOf("*/*"))
        }
        ToolRow("F", "我的收藏", "查看收藏的消息与文件") { showFavorites = true }
        ToolRow("D", "下载中心", "查看本机已下载的文件") { showDownloads = true }
        ToolRow("Q", "全局搜索", "跨联系人、消息、公文与文件检索") { state.push("search") }
        ToolRow("O", "组织架构", "按部门浏览企业成员") { state.routes.clear(); state.tab = 1 }
        ToolRow("C", "清理缓存", "清除本机临时文件与下载缓存") {
            confirmClearCache = true
        }
        Spacer(Modifier.height(10.dp))
        SectionLabel("连接信息")
        Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 8.dp)) {
            Column(modifier = Modifier.weight(1f)) {
                Text("服务器", fontSize = 11.sp, color = Muted)
                Text(state.session.server, fontSize = 12.sp, color = Ink, fontWeight = FontWeight.Medium)
            }
            Column(horizontalAlignment = Alignment.End) {
                Text("实时连接", fontSize = 11.sp, color = Muted)
                Text(
                    when (state.wsState) {
                        "online" -> "已连接"
                        "connecting" -> "连接中"
                        else -> "已断开"
                    },
                    fontSize = 12.sp,
                    color = if (state.wsState == "online") Ink else Faint,
                    fontWeight = FontWeight.Bold
                )
            }
        }
        Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 8.dp)) {
            Column(modifier = Modifier.weight(1f)) {
                Text("客户端版本", fontSize = 11.sp, color = Muted)
                Text("V${com.wepo.oa.BuildConfig.VERSION_NAME} (${com.wepo.oa.BuildConfig.VERSION_CODE})", fontSize = 12.sp, color = Ink, fontWeight = FontWeight.Medium)
            }
            Text(
                "检查更新",
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                color = Ink,
                modifier = Modifier.clickable {
                    scope.launch {
                        state.checkUpdate()
                        if (state.updateInfo == null) state.toast("已是最新版本")
                    }
                }.padding(6.dp)
            )
        }
        Spacer(Modifier.height(24.dp))
        }
    }

    if (showMyCard) {
        val qr = remember(me.id) { qrBitmap("wepo://contact/${me.id}", 720) }
        Dialog(onDismissRequest = { showMyCard = false }) {
            Column(
                modifier = Modifier.background(Panel).padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text("我的名片", fontSize = 19.sp, fontWeight = FontWeight.Black, color = Ink)
                Spacer(Modifier.height(12.dp))
                Avatar(user = me, size = 58.dp, state = state, showOnline = true)
                Spacer(Modifier.height(8.dp))
                Text(me.name, fontSize = 17.sp, fontWeight = FontWeight.Black, color = Ink)
                Text(
                    "${me.title} · ${state.deptName(me.deptId)}",
                    fontSize = 11.sp,
                    color = Muted
                )
                Text(me.employeeNo, fontSize = 10.sp, color = Faint)
                Spacer(Modifier.height(14.dp))
                if (qr != null) {
                    Image(
                        bitmap = qr.asImageBitmap(),
                        contentDescription = t("我的名片二维码"),
                        modifier = Modifier.size(220.dp)
                    )
                } else {
                    EmptyState("二维码生成失败")
                }
                Spacer(Modifier.height(10.dp))
                Text("同事使用「扫一扫」即可打开你的资料", fontSize = 10.sp, color = Muted)
                Spacer(Modifier.height(14.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    GhostButton("关闭") { showMyCard = false }
                    PrimaryButton("保存二维码", modifier = Modifier.weight(1f)) {
                        if (qr == null) {
                            state.toast("二维码生成失败")
                            return@PrimaryButton
                        }
                        val out = ByteArrayOutputStream()
                        qr.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, out)
                        val ok = saveImageToGallery(context, out.toByteArray(), "WEPO_QR_${me.id}.png")
                        state.toast(if (ok) "二维码已保存到相册" else "保存失败，请检查存储权限")
                    }
                }
            }
        }
    }

    if (showFavorites) {
        val favorites = favoriteMessages
        androidx.compose.runtime.LaunchedEffect(showFavorites) { loadFavorites() }
        Dialog(onDismissRequest = { showFavorites = false }) {
            Column(modifier = Modifier.background(Panel).padding(18.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("我的收藏", fontSize = 18.sp, fontWeight = FontWeight.Black, color = Ink, modifier = Modifier.weight(1f))
                    if (favorites.isNotEmpty()) {
                        Text(
                            if (favoriteBusyId == "clear") "处理中…" else "清空",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = Danger,
                            modifier = Modifier.clickable(enabled = favoriteBusyId == null) {
                                pendingFavoriteClear = favorites
                            }.padding(6.dp)
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                when {
                    favoritesLoading && favorites.isEmpty() -> InlineLoading("正在读取收藏…")
                    favoritesError != null && favorites.isEmpty() -> InlineError(favoritesError.orEmpty()) { loadFavorites() }
                    favorites.isEmpty() -> EmptyState("暂无收藏", "在消息更多菜单中选择收藏")
                    else -> {
                    LazyColumn(modifier = Modifier.height(300.dp)) {
                        items(favorites, key = { it.id }) { message ->
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(
                                    modifier = Modifier.weight(1f).clickable {
                                        showFavorites = false
                                        state.push("chat", message.conversationId)
                                    }
                                ) {
                                    Text(state.previewText(message), fontSize = 12.sp, color = Ink, localize = false)
                                    Text(
                                        "${state.conversationById(message.conversationId)?.let { state.conversationName(it) } ?: "会话"} · ${relativeTime(message.createdAt)}",
                                        fontSize = 9.sp,
                                        color = Muted
                                    )
                                }
                                Text(
                                    if (favoriteBusyId == message.id) "处理中" else "取消收藏",
                                    fontSize = 10.sp,
                                    color = Danger,
                                    modifier = Modifier.clickable(enabled = favoriteBusyId == null) {
                                        cancelFavorite(message)
                                    }.padding(start = 10.dp, end = 2.dp, top = 6.dp, bottom = 6.dp)
                                )
                            }
                            Hairline()
                        }
                    }
                    }
                }
                favoriteUndo?.let { snapshot ->
                    UndoSnackbar(
                        visible = true,
                        message = "已取消 ${snapshot.size} 条收藏",
                        onUndo = { restoreFavorites(snapshot) },
                        onDismiss = { favoriteUndo = null }
                    )
                }
            }
        }
    }

    pendingFavoriteClear?.let { snapshot ->
        ConfirmDialog(
            title = "清空收藏",
            message = "将取消全部 ${snapshot.size} 条消息的收藏，不会删除消息。完成后可在提示消失前撤销本批操作。",
            confirmText = "确认清空",
            danger = true,
            busy = favoriteBusyId == "clear",
            onConfirm = {
                pendingFavoriteClear = null
                clearFavorites(snapshot)
            },
            onDismiss = { pendingFavoriteClear = null }
        )
    }

    if (confirmClearCache) {
        ConfirmDialog(
            title = "清理本地缓存",
            message = "将删除本机临时下载文件和语音缓存，不影响云盘或聊天记录；已下载文件可能无法再次直接打开。确定清理？",
            confirmText = "清理",
            danger = true,
            onConfirm = {
                val dirs = listOf(File(context.cacheDir, "downloads"), File(context.cacheDir, "voice"))
                var removed = 0L
                context.cacheDir.walkTopDown().forEach { file ->
                    if (file.isFile && (file.parentFile?.name == "downloads" || file.name.startsWith("voice_"))) {
                        removed += file.length()
                        file.delete()
                    }
                }
                dirs.forEach { it.deleteRecursively() }
                confirmClearCache = false
                state.toast("已清理 ${fileSize(removed)} 缓存，无法撤销")
            },
            onDismiss = { confirmClearCache = false }
        )
    }

    if (showDownloads) {
        val dir = File(context.cacheDir, "downloads")
        val files = dir.listFiles()?.toList() ?: emptyList()
        Dialog(onDismissRequest = { showDownloads = false }) {
            Column(modifier = Modifier.background(Panel).padding(18.dp)) {
                Text("下载中心", fontSize = 18.sp, fontWeight = FontWeight.Black, color = Ink)
                Text("${files.size} 个文件", fontSize = 10.sp, color = Muted)
                Spacer(Modifier.height(10.dp))
                if (files.isEmpty()) {
                    EmptyState("暂无下载文件")
                } else {
                    LazyColumn(modifier = Modifier.height(300.dp)) {
                        items(files, key = { it.absolutePath }) { file ->
                            Row(
                                modifier = Modifier.fillMaxWidth().clickable {
                                    openLocalFile(context, file, null)
                                }.padding(vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(file.name, fontSize = 12.sp, color = Ink, modifier = Modifier.weight(1f))
                                Text(fileSize(file.length()), fontSize = 9.sp, color = Muted)
                            }
                            Hairline()
                        }
                    }
                }
            }
        }
    }

    val link = lastLink
    if (link != null) {
        Dialog(onDismissRequest = { lastLink = null }) {
            Column(modifier = Modifier.background(Panel).padding(18.dp)) {
                Text("文件已上传", fontSize = 18.sp, fontWeight = FontWeight.Black, color = Ink)
                Text("文件已存入企业云盘，可在云盘中查看与分享。", fontSize = 11.sp, color = Muted, modifier = Modifier.padding(vertical = 8.dp))
                Text(link, fontSize = 10.sp, color = Ink, lineHeight = 15.sp)
                Spacer(Modifier.height(14.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    GhostButton("关闭") { lastLink = null }
                    PrimaryButton("去云盘", modifier = Modifier.weight(1f)) {
                        lastLink = null
                        state.routes.clear()
                        state.tab = 5
                    }
                }
            }
        }
    }
}

@Composable
private fun ToolRow(code: String, title: String, desc: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() }
            .padding(horizontal = 18.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier.size(38.dp).background(Acid),
            contentAlignment = Alignment.Center
        ) {
            Text(code, fontSize = 14.sp, fontWeight = FontWeight.Black, color = OnAccent)
        }
        Column(modifier = Modifier.padding(start = 12.dp).weight(1f)) {
            Text(title, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Ink)
            Text(desc, fontSize = 10.sp, color = Muted)
        }
        Text("›", fontSize = 18.sp, color = Faint)
    }
    Hairline(Line)
}
