package com.wepo.oa.ui

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.util.Base64
import androidx.compose.foundation.Canvas as ComposeCanvas
import androidx.compose.ui.graphics.Path as ComposePath
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectDragGestures
import java.io.ByteArrayOutputStream
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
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
import com.wepo.oa.data.Approval
import com.wepo.oa.data.Announcement
import com.wepo.oa.data.DocumentItem
import com.wepo.oa.ui.theme.Acid
import com.wepo.oa.ui.theme.Danger
import com.wepo.oa.ui.theme.Faint
import com.wepo.oa.ui.theme.Ink
import com.wepo.oa.ui.theme.Line
import com.wepo.oa.ui.theme.Muted
import com.wepo.oa.ui.theme.Panel
import com.wepo.oa.ui.theme.Paper
import com.wepo.oa.ui.theme.Paper2
import com.wepo.oa.util.formatDate
import com.wepo.oa.util.formatDateTime
import com.wepo.oa.util.locate
import com.wepo.oa.util.relativeTime
import com.wepo.oa.util.statusLabel
import com.wepo.oa.util.todayKey
import kotlinx.coroutines.launch

@Composable
fun AttendanceScreen(state: AppState) {
    val boot = state.boot ?: return
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val recordsListState = rememberPersistentLazyListState("attendance")
    var busy by remember { mutableStateOf(false) }
    var fieldPrompt by remember { mutableStateOf<String?>(null) }
    var pendingClock by remember { mutableStateOf<String?>(null) }
    val records = boot.attendance.sortedByDescending { it.date }
    val today = todayKey()
    val record = records.firstOrNull { it.date == today }

    fun hasLocationPermission(): Boolean {
        val fine = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION)
        val coarse = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION)
        return fine == PackageManager.PERMISSION_GRANTED || coarse == PackageManager.PERMISSION_GRANTED
    }

    fun clockNow(type: String, field: Boolean) {
        if (busy) return
        busy = true
        scope.launch {
            try {
                val location = if (field) null else locate(context)
                if (location == null && !field) {
                    fieldPrompt = type
                    return@launch
                }
                val response = state.api.clock(
                    type, field,
                    location?.latitude, location?.longitude,
                    location?.accuracy?.toDouble()
                )
                state.refresh()
                val label = if (type == "out") "下班" else "上班"
                state.toast("$label 打卡成功${response.distance?.let { " · 距办公区 ${it.toInt()} 米" } ?: ""}")
            } catch (e: Exception) {
                val message = e.message ?: "打卡失败"
                state.toast(message)
                if (message.contains("定位") || message.contains("范围")) {
                    fieldPrompt = type
                }
            } finally {
                busy = false
            }
        }
    }

    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        val granted = result[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            result[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        val pending = pendingClock
        pendingClock = null
        if (granted) {
            if (pending != null) {
                clockNow(pending, false)
            } else {
                state.toast("定位权限已授予，请再次打卡")
            }
        } else {
            state.toast("未获得定位权限，可使用外勤打卡")
        }
    }

    fun clock(type: String, field: Boolean) {
        if (field) {
            clockNow(type, true)
            return
        }
        if (!hasLocationPermission()) {
            pendingClock = type
            permission.launch(
                arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
            )
            return
        }
        clockNow(type, false)
    }

    LaunchedEffect(Unit) {
        if (!hasLocationPermission()) {
            pendingClock = null
            permission.launch(
                arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
            )
        }
    }

    Column(modifier = Modifier.fillMaxSize().background(Paper)) {
        AppHeader(title = "考勤打卡", subtitle = "重庆总部 · GPS 定位考勤", onBack = { state.pop() })
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(Panel)
                .padding(18.dp)
        ) {
            Text(formatDate(today + "T00:00:00.000Z"), fontSize = 11.sp, color = Muted, fontWeight = FontWeight.Bold)
            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    text = record?.clockIn ?: "—",
                    fontSize = 40.sp,
                    fontWeight = FontWeight.Black,
                    color = Ink,
                    letterSpacing = (-1).sp
                )
                Text(" 上班", fontSize = 11.sp, color = Muted, modifier = Modifier.padding(bottom = 8.dp, start = 4.dp))
                Spacer(Modifier.weight(1f))
                Text(
                    text = record?.clockOut ?: "—",
                    fontSize = 40.sp,
                    fontWeight = FontWeight.Black,
                    color = if (record?.clockOut != null) Ink else Faint,
                    letterSpacing = (-1).sp
                )
                Text(" 下班", fontSize = 11.sp, color = Muted, modifier = Modifier.padding(bottom = 8.dp, start = 4.dp))
            }
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Badge(record?.status ?: "未打卡", tone = if (record?.status == "正常") Acid else Paper2, textColor = Ink)
                Spacer(Modifier.width(8.dp))
                Text(record?.location?.ifBlank { "尚未打卡" } ?: "尚未打卡", fontSize = 10.sp, color = Muted)
                Spacer(Modifier.weight(1f))
                Text(record?.method ?: "", fontSize = 9.sp, color = Faint)
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .background(Ink)
                    .clickable { clock("in", false) }
                    .padding(vertical = 13.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(if (busy) "定位中…" else "上班打卡", color = Paper, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .background(if (record?.clockIn != null) Paper2 else Line)
                    .clickable { clock("out", false) }
                    .padding(vertical = 13.dp),
                contentAlignment = Alignment.Center
            ) {
                Text("下班打卡", color = Ink, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            }
            GhostButton("外勤") { clock(if (record?.clockIn == null) "in" else "out", true) }
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            GhostButton("申请定位权限") {
                permission.launch(
                    arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
                )
            }
            Text(
                "外勤打卡将记录为 GPS 外勤，适用于出差、拜访客户等场景。",
                fontSize = 9.sp,
                color = Faint,
                lineHeight = 14.sp,
                modifier = Modifier.weight(1f)
            )
        }
        SectionLabel("打卡记录", "${records.size} 条")
        LazyColumn(state = recordsListState, modifier = Modifier.fillMaxSize()) {
            items(records, key = { it.id }) { item ->
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.width(56.dp)) {
                        Text(item.date.takeLast(5), fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Ink)
                        Text(item.status, fontSize = 9.sp, color = Muted)
                    }
                    Column(modifier = Modifier.weight(1f).padding(start = 10.dp)) {
                        Text("上班 ${item.clockIn ?: "--:--"} · 下班 ${item.clockOut ?: "--:--"}", fontSize = 12.sp, color = Ink, fontWeight = FontWeight.Medium)
                        Text("${item.location} · ${item.method}", fontSize = 9.sp, color = Faint, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                Hairline(Line)
            }
            if (records.isEmpty()) item { EmptyState("暂无打卡记录") }
            item { Spacer(Modifier.height(24.dp)) }
        }
    }

    val prompt = fieldPrompt
    if (prompt != null) {
        Dialog(onDismissRequest = { fieldPrompt = null }) {
            Column(modifier = Modifier.background(Panel).padding(20.dp)) {
                Text("无法定位", fontSize = 18.sp, fontWeight = FontWeight.Black, color = Ink)
                Spacer(Modifier.height(8.dp))
                Text(
                    "当前无法获取办公区定位，或超出打卡范围。是否改用外勤打卡？",
                    fontSize = 12.sp,
                    color = Muted,
                    lineHeight = 18.sp
                )
                Spacer(Modifier.height(16.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    GhostButton("取消") { fieldPrompt = null }
                    PrimaryButton("外勤打卡", modifier = Modifier.weight(1f)) {
                        fieldPrompt = null
                        clock(prompt, true)
                    }
                }
            }
        }
    }
}

private data class ApprovalFormField(
    val key: String,
    val placeholder: String,
    val required: Boolean = false,
    val numeric: Boolean = false
)

/** 与 Web 审批模板对齐的常用字段；未列出的类型只保留金额与事由。 */
private fun approvalFormFields(type: String): List<ApprovalFormField> = when (type) {
    "请假" -> listOf(
        ApprovalFormField("请假类型", "年假 / 事假 / 病假 / 调休", true),
        ApprovalFormField("开始时间", "yyyy-MM-dd HH:mm", true),
        ApprovalFormField("结束时间", "yyyy-MM-dd HH:mm", true),
        ApprovalFormField("天数", "例如 1.5", numeric = true)
    )
    "出差" -> listOf(
        ApprovalFormField("目的地", "城市 / 项目现场", true),
        ApprovalFormField("开始日期", "yyyy-MM-dd", true),
        ApprovalFormField("结束日期", "yyyy-MM-dd", true),
        ApprovalFormField("同行人", "选填")
    )
    "用印" -> listOf(
        ApprovalFormField("印章类型", "公章 / 合同章 / 财务章", true),
        ApprovalFormField("文件名称", "需用印的文件全称", true),
        ApprovalFormField("用印份数", "例如 2", required = true, numeric = true)
    )
    "付款" -> listOf(
        ApprovalFormField("收款单位", "供应商或个人全称", true),
        ApprovalFormField("付款用途", "货款 / 服务费 / 报销等", true),
        ApprovalFormField("期望付款日", "yyyy-MM-dd")
    )
    "采购" -> listOf(
        ApprovalFormField("采购明细", "名称、规格、数量", true),
        ApprovalFormField("期望到货日", "yyyy-MM-dd")
    )
    "报销" -> listOf(
        ApprovalFormField("费用类别", "差旅 / 餐饮 / 交通 / 办公", true),
        ApprovalFormField("发生日期", "yyyy-MM-dd")
    )
    else -> emptyList()
}

@Composable
fun ApprovalsScreen(state: AppState, initialFilter: String? = null) {
    val boot = state.boot ?: return
    val scope = rememberCoroutineScope()
    val me = boot.me
    var tabIndex by remember { mutableStateOf(if (initialFilter == "all") 2 else 0) }
    var creating by remember { mutableStateOf(false) }
    var actionTarget by remember { mutableStateOf<Pair<Approval, String>?>(null) }
    var transferTarget by remember { mutableStateOf<Approval?>(null) }
    var addSignerTarget by remember { mutableStateOf<Approval?>(null) }
    var actionComment by remember { mutableStateOf("") }
    var actionBusy by remember { mutableStateOf(false) }
    var batchBusy by remember { mutableStateOf(false) }
    var showBatchConfirm by remember { mutableStateOf(false) }
    var transferBusy by remember { mutableStateOf(false) }
    var signerBusy by remember { mutableStateOf(false) }

    var title by remember { mutableStateOf("") }
    var type by remember { mutableStateOf("请假") }
    var amount by remember { mutableStateOf("") }
    var reason by remember { mutableStateOf("") }
    var formValues by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var busy by remember { mutableStateOf(false) }

    val approvers = boot.users.filter { it.id != me.id && it.role in listOf("admin", "exec", "manager") }

    fun actionable(approval: Approval): Boolean {
        if (approval.status != "pending") return false
        val step = approval.steps.firstOrNull { it.status == "current" || it.status == "pending" } ?: return false
        return step.approverId == me.id || me.role == "admin"
    }

    val pendingAllCount = boot.approvals.count { it.status == "pending" }
    val list = boot.approvals.filter { approval ->
        when (tabIndex) {
            0 -> actionable(approval) && approval.applicantId != me.id
            1 -> approval.applicantId == me.id
            else -> true
        }
    }.sortedByDescending { it.createdAt }

    Column(modifier = Modifier.fillMaxSize().background(Paper)) {
        AppHeader(
            title = "审批中心",
            subtitle = "待我审批 ${boot.approvals.count { actionable(it) && it.applicantId != me.id }} 项",
            onBack = { state.pop() },
            actions = {
                if (me.role == "admin" && pendingAllCount > 0) {
                    SmallAction(if (batchBusy) "处理中…" else "一键通过") {
                        if (!batchBusy) showBatchConfirm = true
                    }
                }
                SmallAction("发起") { creating = true }
            }
        )
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            listOf("待我审批", "我发起的", "全部").forEachIndexed { index, label ->
                Chip(label, selected = tabIndex == index) { tabIndex = index }
            }
        }
        val approvalColumns = if (rememberWindowClass() == WindowClass.Expanded) 2 else 1
        LazyVerticalGrid(
            columns = GridCells.Fixed(approvalColumns),
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = if (approvalColumns == 1) 18.dp else 12.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            gridItems(list, key = { it.id }) { approval ->
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 8.dp)
                        .wepoCard()
                        .semantics { contentDescription = "approval:${approval.id}" }
                        .padding(16.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Badge(approval.type, tone = Paper2)
                        Spacer(Modifier.width(8.dp))
                        Text(
                            approval.title,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            color = Ink,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Badge(statusLabel(approval.status), tone = if (approval.status == "pending") Acid else Paper2)
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "${state.userById(approval.applicantId)?.name ?: "成员"} · ${relativeTime(approval.createdAt)}" +
                            (approval.amount?.let { " · ¥${it}" } ?: ""),
                        fontSize = 10.sp,
                        color = Muted
                    )
                    if (approval.reason.isNotBlank()) {
                        Text(
                            approval.reason,
                            fontSize = 12.sp,
                            color = Ink,
                            lineHeight = 18.sp,
                            modifier = Modifier.padding(top = 6.dp)
                        )
                    }
                    if (approval.form.isNotEmpty()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 7.dp)
                                .background(Paper2)
                                .padding(horizontal = 10.dp, vertical = 8.dp)
                        ) {
                            approval.form.entries.filter { it.value.isNotBlank() }.forEach { entry ->
                                Row(modifier = Modifier.padding(vertical = 2.dp)) {
                                    Text(
                                        entry.key,
                                        fontSize = 10.sp,
                                        color = Muted,
                                        modifier = Modifier.width(72.dp)
                                    )
                                    Text(entry.value, fontSize = 11.sp, color = Ink, fontWeight = FontWeight.Medium)
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    approval.steps.forEachIndexed { index, step ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .background(
                                        when (step.status) {
                                            "approved", "done" -> Acid
                                            "rejected" -> Danger
                                            "current", "pending" -> Ink
                                            else -> Line
                                        }
                                    )
                            )
                            Text(
                                "${step.name} · ${state.userById(step.approverId)?.name ?: "-"} · ${statusLabel(step.status)}",
                                fontSize = 10.sp,
                                color = if (index == 0) Ink else Muted,
                                modifier = Modifier.padding(start = 8.dp)
                            )
                            if (!step.comment.isNullOrBlank()) {
                                Text(" · ${step.comment}", fontSize = 9.sp, color = Faint, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                        Spacer(Modifier.height(3.dp))
                    }
                    if (actionable(approval) && approval.applicantId != me.id) {
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .background(Ink)
                                    .semantics { contentDescription = "approval-approve:${approval.id}" }
                                    .heightIn(min = 44.dp)
                                    .clickable { actionTarget = approval to "approve"; actionComment = "" }
                                    .padding(vertical = 9.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text("通过", color = Paper, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .background(Paper2)
                                    .semantics { contentDescription = "approval-reject:${approval.id}" }
                                    .heightIn(min = 44.dp)
                                    .clickable { actionTarget = approval to "reject"; actionComment = "" }
                                    .padding(vertical = 9.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text("驳回", color = Danger, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            GhostButton("转交", modifier = Modifier.weight(1f).semantics { contentDescription = "approval-transfer:${approval.id}" }) { transferTarget = approval }
                            GhostButton("加签", modifier = Modifier.weight(1f).semantics { contentDescription = "approval-signer:${approval.id}" }) { addSignerTarget = approval }
                        }
                    }
                }
            }
            if (list.isEmpty()) {
                item(span = { GridItemSpan(maxLineSpan) }) { EmptyState("暂无审批", "发起一条审批试试") }
            }
            item(span = { GridItemSpan(maxLineSpan) }) { Spacer(Modifier.height(24.dp)) }
        }
    }

    if (showBatchConfirm) {
        ConfirmDialog(
            title = "管理员一键通过",
            message = "将直接终审当前全部 $pendingAllCount 条待审批申请，并处理可自动流转的审批节点。此操作会写入审批记录，确定继续吗？",
            confirmText = "全部通过",
            busy = batchBusy,
            onConfirm = {
                if (batchBusy) return@ConfirmDialog
                batchBusy = true
                scope.launch {
                    try {
                        val result = state.api.adminApprovePending()
                        val approvals = result["approvals"]?.toString()?.toIntOrNull() ?: 0
                        val documents = result["documents"]?.toString()?.toIntOrNull() ?: 0
                        state.toast("已处理 $approvals 个审批、$documents 个公文节点")
                        showBatchConfirm = false
                        state.refresh(silent = true)
                    } catch (e: Exception) {
                        state.toast(e.message ?: "一键处理失败")
                    } finally {
                        batchBusy = false
                    }
                }
            },
            onDismiss = { showBatchConfirm = false }
        )
    }

    if (creating) {
        Dialog(onDismissRequest = { if (!busy) creating = false }) {
            Column(
                modifier = Modifier
                    .background(Panel)
                    .verticalScroll(rememberScrollState())
                    .padding(18.dp)
            ) {
                Text("发起审批", fontSize = 19.sp, fontWeight = FontWeight.Black, color = Ink)
                Spacer(Modifier.height(12.dp))
                WField("审批标题", title, { title = it }, "例如：2026 年度体检请假")
                Spacer(Modifier.height(8.dp))
                listOf("请假", "报销", "采购", "出差", "用印", "付款", "通用").chunked(4).forEach { rowTypes ->
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        rowTypes.forEach { option ->
                            Chip(option, selected = type == option) { type = option }
                        }
                    }
                }
                if (type == "报销" || type == "采购" || type == "付款") {
                    Spacer(Modifier.height(4.dp))
                    WField("金额", amount, { amount = it.filter { ch -> ch.isDigit() || ch == '.' } }, "0.00")
                }
                approvalFormFields(type).forEach { field ->
                    Spacer(Modifier.height(8.dp))
                    WField(
                        field.key,
                        formValues[field.key].orEmpty(),
                        { value -> formValues = formValues + (field.key to if (field.numeric) value.filter { ch -> ch.isDigit() || ch == '.' } else value) },
                        field.placeholder
                    )
                }
                Spacer(Modifier.height(8.dp))
                WField("事由说明", reason, { reason = it }, "说明申请原因与细节", singleLine = false, minLines = 3)
                Spacer(Modifier.height(8.dp))
                Text(
                    when (type) {
                        "请假" -> "审批链：直属主管"
                        "报销" -> "审批链：直属主管 → 财务复核（金额 ≥ 1 万加分管领导）"
                        "采购" -> "审批链：直属主管 → 财务复核 → 分管领导"
                        else -> "审批链：由系统按组织架构自动分配"
                    },
                    fontSize = 10.sp,
                    color = Muted
                )
                Spacer(Modifier.height(16.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    GhostButton("取消") { if (!busy) creating = false }
                    PrimaryButton(if (busy) "提交中…" else "提交审批", modifier = Modifier.weight(1f), enabled = !busy) {
                        if (title.isBlank()) {
                            state.toast("请填写审批标题")
                            return@PrimaryButton
                        }
                        val missing = approvalFormFields(type).firstOrNull { it.required && formValues[it.key].isNullOrBlank() }
                        if (missing != null) {
                            state.toast("请填写${missing.key}")
                            return@PrimaryButton
                        }
                        busy = true
                        scope.launch {
                            try {
                                val form = buildMap {
                                    put("类型", type)
                                    if (amount.isNotBlank()) put("金额", "¥$amount")
                                    put("事由", reason.trim().ifBlank { "—" })
                                    formValues.forEach { (key, value) -> if (value.isNotBlank()) put(key, value) }
                                }
                                state.api.createApproval(
                                    title.trim(), type,
                                    amount.toDoubleOrNull(),
                                    reason.trim(),
                                    emptyList(),
                                    form
                                )
                                state.refresh()
                                creating = false
                                title = ""
                                reason = ""
                                amount = ""
                                formValues = emptyMap()
                                state.toast("审批已提交")
                            } catch (e: Exception) {
                                state.toast(e.message ?: "提交失败")
                            } finally {
                                busy = false
                            }
                        }
                    }
                }
            }
        }
    }

    transferTarget?.let { approval ->
        var selected by remember(approval.id) { mutableStateOf("") }
        var comment by remember(approval.id) { mutableStateOf("") }
        Dialog(onDismissRequest = { transferTarget = null }) {
            Column(modifier = Modifier.wepoCard().padding(20.dp)) {
                Text("转交审批", fontSize = 18.sp, fontWeight = FontWeight.Black, color = Ink)
                Text(approval.title, fontSize = 12.sp, color = Muted, modifier = Modifier.padding(vertical = 8.dp))
                Text("选择新的审批人", fontSize = 10.sp, color = Muted)
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    approvers.take(4).forEach { user ->
                        Chip(user.name, selected = selected == user.id) { selected = user.id }
                    }
                }
                Spacer(Modifier.height(8.dp))
                WField("转交说明", comment, { comment = it }, "选填", singleLine = false, minLines = 2)
                Spacer(Modifier.height(14.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    GhostButton("取消") { if (!transferBusy) transferTarget = null }
                    PrimaryButton(if (transferBusy) "提交中…" else "确认转交", modifier = Modifier.weight(1f), enabled = !transferBusy) {
                        if (selected.isBlank()) { state.toast("请选择审批人"); return@PrimaryButton }
                        if (transferBusy) return@PrimaryButton
                        transferBusy = true
                        scope.launch {
                            try {
                                val stepIndex = approval.steps.indexOfFirst { it.status == "current" || it.status == "pending" }
                                state.api.transferApproval(approval.id, selected, comment, stepIndex, approval.revision)
                                state.refresh(); transferTarget = null; state.toast("审批已转交")
                            } catch (e: Exception) { state.toast(e.message ?: "转交失败") }
                            finally { transferBusy = false }
                        }
                    }
                }
            }
        }
    }

    addSignerTarget?.let { approval ->
        var selected by remember(approval.id) { mutableStateOf("") }
        Dialog(onDismissRequest = { addSignerTarget = null }) {
            Column(modifier = Modifier.wepoCard().padding(20.dp)) {
                Text("增加会签人", fontSize = 18.sp, fontWeight = FontWeight.Black, color = Ink)
                Text(approval.title, fontSize = 12.sp, color = Muted, modifier = Modifier.padding(vertical = 8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    approvers.take(4).forEach { user ->
                        Chip(user.name, selected = selected == user.id) { selected = user.id }
                    }
                }
                Spacer(Modifier.height(14.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    GhostButton("取消") { if (!signerBusy) addSignerTarget = null }
                    PrimaryButton(if (signerBusy) "提交中…" else "确认加签", modifier = Modifier.weight(1f), enabled = !signerBusy) {
                        if (selected.isBlank()) { state.toast("请选择会签人"); return@PrimaryButton }
                        if (signerBusy) return@PrimaryButton
                        signerBusy = true
                        scope.launch {
                            try {
                                val stepIndex = approval.steps.indexOfFirst { it.status == "current" || it.status == "pending" }
                                state.api.addSigner(approval.id, selected, stepIndex, approval.revision)
                                state.refresh(); addSignerTarget = null; state.toast("已增加会签人")
                            } catch (e: Exception) { state.toast(e.message ?: "加签失败") }
                            finally { signerBusy = false }
                        }
                    }
                }
            }
        }
    }

    val target = actionTarget
    if (target != null) {
        val stepIndex = target.first.steps.indexOfFirst { it.status == "current" || it.status == "pending" }
        Dialog(onDismissRequest = { if (!actionBusy) actionTarget = null }) {
            Column(modifier = Modifier.background(Panel).padding(20.dp)) {
                Text(if (target.second == "approve") "通过审批" else "驳回审批", fontSize = 18.sp, fontWeight = FontWeight.Black, color = Ink)
                Text(target.first.title, fontSize = 12.sp, color = Muted, modifier = Modifier.padding(vertical = 6.dp))
                WField("审批意见", actionComment, { actionComment = it }, "选填", singleLine = false, minLines = 2)
                Spacer(Modifier.height(14.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    GhostButton("取消") { if (!actionBusy) actionTarget = null }
                    PrimaryButton(if (actionBusy) "处理中…" else "确认", modifier = Modifier.weight(1f), enabled = !actionBusy) {
                        if (actionBusy) return@PrimaryButton
                        actionBusy = true
                        scope.launch {
                            try {
                                state.api.approvalAction(target.first.id, target.second, actionComment, stepIndex, target.first.revision)
                                state.refresh()
                                actionTarget = null
                                state.toast(if (target.second == "approve") "已通过" else "已驳回")
                            } catch (e: Exception) {
                                state.toast(e.message ?: "操作失败")
                            } finally {
                                actionBusy = false
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun DocumentsScreen(state: AppState) {
    val boot = state.boot ?: return
    val scope = rememberCoroutineScope()
    val me = boot.me
    var filter by remember { mutableStateOf(0) }
    val docListState = rememberPersistentLazyListState("documents:$filter")
    var creating by remember { mutableStateOf(false) }
    var expanded by remember { mutableStateOf(setOf<String>()) }
    var title by remember { mutableStateOf("") }
    var docType by remember { mutableStateOf("发文") }
    var secrecy by remember { mutableStateOf("内部") }
    var content by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var docAction by remember { mutableStateOf<Pair<DocumentItem, String>?>(null) }
    var docComment by remember { mutableStateOf("") }

    val documents = boot.documents.filter {
        filter == 0 || it.steps.any { step -> step.userId == me.id && step.status in listOf("current", "waiting") } || it.authorId == me.id
    }.sortedByDescending { it.createdAt }

    fun actionable(doc: DocumentItem): Boolean {
        if (doc.status in listOf("已归档", "已退回")) return false
        val step = doc.steps.firstOrNull { it.status == "current" || it.status == "waiting" } ?: return false
        return step.userId == me.id || me.role == "admin"
    }

    Column(modifier = Modifier.fillMaxSize().background(Paper)) {
        AppHeader(
            title = "公文流转",
            subtitle = "发文 · 收文 · 签报",
            onBack = { state.pop() },
            actions = { SmallAction("拟稿") { creating = true } }
        )
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Chip("全部公文", selected = filter == 0) { filter = 0 }
            Chip("与我相关", selected = filter == 1) { filter = 1 }
        }
        LazyColumn(state = docListState, modifier = Modifier.fillMaxSize()) {
            items(documents, key = { it.id }) { doc ->
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .pressClickable(pressScale = 0.99f) {
                            expanded = if (expanded.contains(doc.id)) expanded - doc.id else expanded + doc.id
                        }
                        .padding(horizontal = 18.dp, vertical = 10.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(doc.docNo, fontSize = 9.sp, color = Faint, modifier = Modifier.weight(1f))
                        Badge(doc.status, tone = if (doc.status == "已归档") Paper2 else Acid)
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(doc.title, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Ink)
                    Text(
                        "${doc.type} · ${doc.secrecy} · ${state.userById(doc.authorId)?.name ?: ""} · ${formatDate(doc.createdAt)}",
                        fontSize = 10.sp,
                        color = Muted,
                        modifier = Modifier.padding(top = 2.dp)
                    )
                    if (expanded.contains(doc.id)) {
                        if (doc.content.isNotBlank()) {
                            Text(
                                doc.content,
                                fontSize = 12.sp,
                                color = Ink,
                                lineHeight = 19.sp,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(Paper2)
                                    .padding(10.dp)
                                    .padding(top = 8.dp)
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                        doc.steps.forEach { step ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(
                                    Modifier.size(6.dp).background(
                                        when (step.status) {
                                            "done" -> Acid
                                            "rejected" -> Danger
                                            "current" -> Ink
                                            else -> Line
                                        }
                                    )
                                )
                                Text(
                                    "${step.name} · ${state.userById(step.userId)?.name ?: "-"} · ${statusLabel(step.status)}",
                                    fontSize = 10.sp,
                                    color = Muted,
                                    modifier = Modifier.padding(start = 8.dp)
                                )
                            }
                            Spacer(Modifier.height(3.dp))
                        }
                        if (actionable(doc)) {
                            Spacer(Modifier.height(8.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .background(Ink)
                                        .clickable(enabled = !busy) {
                                            docAction = doc to "approve"
                                            docComment = ""
                                        }
                                        .padding(vertical = 9.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    val stepName = doc.steps.firstOrNull { it.status == "current" || it.status == "waiting" }?.name
                                    Text(
                                        when (stepName) {
                                            "签发" -> "签名签发"
                                            "归档" -> "确认归档"
                                            "核稿" -> "通过核稿"
                                            "拟办" -> "完成拟办"
                                            "批办" -> "完成批办"
                                            "承办" -> "承办完成"
                                            "登记" -> "登记完成"
                                            else -> "通过并流转"
                                        },
                                        color = Paper, fontSize = 11.sp, fontWeight = FontWeight.Bold
                                    )
                                }
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .background(Paper2)
                                        .clickable(enabled = !busy) {
                                            docAction = doc to "reject"
                                            docComment = ""
                                        }
                                        .padding(vertical = 9.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text("退回", color = Danger, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    } else {
                        Text("点击展开流程与正文", fontSize = 9.sp, color = Faint, modifier = Modifier.padding(top = 4.dp))
                    }
                }
                Hairline()
            }
            if (documents.isEmpty()) item { EmptyState("暂无公文", "点击右上角拟稿发起公文") }
            item { Spacer(Modifier.height(24.dp)) }
        }
    }

    if (creating) {
        Dialog(onDismissRequest = { if (!busy) creating = false }) {
            Column(modifier = Modifier.background(Panel).padding(18.dp)) {
                Text("公文拟稿", fontSize = 19.sp, fontWeight = FontWeight.Black, color = Ink)
                Spacer(Modifier.height(10.dp))
                WField("公文标题", title, { title = it }, "请输入公文标题")
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("发文", "收文", "签报").forEach { option ->
                        Chip(option, selected = docType == option) { docType = option }
                    }
                }
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("内部", "秘密", "机密").forEach { option ->
                        Chip(option, selected = secrecy == option) { secrecy = option }
                    }
                }
                Spacer(Modifier.height(8.dp))
                WField("正文", content, { content = it }, "填写公文正文内容", singleLine = false, minLines = 4)
                Spacer(Modifier.height(14.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    GhostButton("取消") { if (!busy) creating = false }
                    PrimaryButton(if (busy) "提交中…" else "提交流转", modifier = Modifier.weight(1f), enabled = !busy) {
                        if (title.isBlank()) {
                            state.toast("请填写公文标题")
                            return@PrimaryButton
                        }
                        busy = true
                        scope.launch {
                            try {
                                state.api.createDocument(title.trim(), docType, secrecy, content)
                                state.refresh()
                                creating = false
                                title = ""
                                content = ""
                                state.toast("公文已提交")
                            } catch (e: Exception) {
                                state.toast(e.message ?: "提交失败")
                            } finally {
                                busy = false
                            }
                        }
                    }
                }
            }
        }
    }

    val pendingDocAction = docAction
    if (pendingDocAction != null) {
        val doc = pendingDocAction.first
        val action = pendingDocAction.second
        val stepName = doc.steps.firstOrNull { it.status == "current" || it.status == "waiting" }?.name
        val needsSignature = action == "approve" && stepName == "签发"
        val paths = remember(doc.id) { mutableStateListOf<List<androidx.compose.ui.geometry.Offset>>() }
        ConfirmDialog(
            title = when {
                action == "reject" -> "退回公文"
                stepName == "归档" -> "归档这份公文？"
                needsSignature -> "签名签发"
                else -> "通过公文"
            },
            message = when {
                action == "reject" -> "「${doc.title}」将退回拟稿/上一节点，流转结果不可通过撤销恢复。"
                stepName == "归档" -> "归档后公文将作为正式档案保存，不能在当前流程中继续修改。"
                needsSignature -> "请在下方手写签名，确认后将写入公文流转记录。"
                else -> "确认通过「${doc.title}」并流转至下一节点？"
            },
            confirmText = when {
                action == "reject" -> "确认退回"
                stepName == "归档" -> "确认归档"
                needsSignature -> "确认签发"
                else -> "确认通过"
            },
            danger = action == "reject",
            busy = busy,
            content = {
                Column {
                    WField("处理意见", docComment, { docComment = it }, "选填", singleLine = false, minLines = 2)
                    if (needsSignature) {
                        Spacer(Modifier.height(10.dp))
                        SignaturePad(paths)
                    }
                }
            },
            onDismiss = { if (!busy) docAction = null },
            onConfirm = {
                if (busy) return@ConfirmDialog
                if (needsSignature && paths.isEmpty()) {
                    state.toast("请先手写签名")
                    return@ConfirmDialog
                }
                busy = true
                scope.launch {
                    try {
                        val signature = if (needsSignature) paths.toPngDataUrl() else null
                        state.api.documentAction(doc.id, action, docComment, signature)
                        state.refresh()
                        docAction = null
                        state.toast(if (action == "approve") "已完成当前公文节点" else "公文已退回")
                    } catch (e: Exception) {
                        state.toast(e.message ?: "操作失败")
                    } finally {
                        busy = false
                    }
                }
            }
        )
    }
}

private fun List<List<androidx.compose.ui.geometry.Offset>>.toPngDataUrl(): String {
    val width = 1040
    val height = 360
    val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    canvas.drawColor(android.graphics.Color.WHITE)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.BLACK
        style = Paint.Style.STROKE
        strokeWidth = 7f
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    for (pathPoints in this) {
        if (pathPoints.isEmpty()) continue
        val scaleX = width.toFloat()
        val scaleY = height.toFloat()
        val path = Path()
        path.moveTo(pathPoints.first().x * scaleX, pathPoints.first().y * scaleY)
        for (point in pathPoints.drop(1)) path.lineTo(point.x * scaleX, point.y * scaleY)
        canvas.drawPath(path, paint)
    }
    val output = ByteArrayOutputStream()
    bitmap.compress(Bitmap.CompressFormat.PNG, 90, output)
    return "data:image/png;base64," + Base64.encodeToString(output.toByteArray(), Base64.NO_WRAP)
}

@Composable
private fun SignaturePad(paths: MutableList<List<androidx.compose.ui.geometry.Offset>>) {
    var current by remember { mutableStateOf<List<androidx.compose.ui.geometry.Offset>?>(null) }
    Column {
        ComposeCanvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(150.dp)
                .background(Paper2)
                .semantics { contentDescription = "doc-signature-pad" }
                .pointerInput(Unit) {
                    detectDragGestures(
                        onDragStart = { offset ->
                            current = listOf(Offset(offset.x / size.width, offset.y / size.height))
                        },
                        onDragEnd = {
                            current?.let { if (it.size > 1) paths.add(it) }
                            current = null
                        },
                        onDragCancel = { current = null },
                        onDrag = { change, _ ->
                            change.consume()
                            val point = Offset(change.position.x / size.width, change.position.y / size.height)
                            current = current?.plus(point) ?: listOf(point)
                        }
                    )
                }
        ) {
            (paths + listOfNotNull(current)).forEach { points ->
                if (points.size < 2) return@forEach
                val path = ComposePath().apply {
                    moveTo(points.first().x * size.width, points.first().y * size.height)
                    points.drop(1).forEach { lineTo(it.x * size.width, it.y * size.height) }
                }
                drawPath(path, Ink, style = Stroke(width = 4.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
        }
        Row(horizontalArrangement = Arrangement.End) {
            SmallAction("清空重签") { paths.clear(); current = null }
        }
    }
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun AnnouncementsScreen(state: AppState) {
    val boot = state.boot ?: return
    val scope = rememberCoroutineScope()
    val me = boot.me
    val canPublish = me.role in listOf("admin", "exec", "manager")
    var filter by remember { mutableStateOf(0) }
    val announcementListState = rememberPersistentLazyListState("announcements:$filter")
    var detail by remember { mutableStateOf<Announcement?>(null) }
    var creating by remember { mutableStateOf(false) }
    var title by remember { mutableStateOf("") }
    var content by remember { mutableStateOf("") }
    var scopeTarget by remember { mutableStateOf("全员") }
    var category by remember { mutableStateOf("公司通知") }
    var pinned by remember { mutableStateOf(false) }
    var showOnEntry by remember { mutableStateOf(true) }
    var showOnce by remember { mutableStateOf(true) }
    var confirmDelete by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }

    val list = boot.announcements.filter { filter == 0 || !it.readBy.contains(me.id) }
        .sortedWith(compareByDescending<Announcement> { it.pinned }.thenByDescending { it.createdAt })

    fun open(item: Announcement) {
        detail = item
        if (!item.readBy.contains(me.id)) {
            scope.launch {
                runCatching { state.api.readAnnouncement(item.id) }
                state.refresh()
            }
        }
    }

    Column(modifier = Modifier.fillMaxSize().background(Paper)) {
        AppHeader(
            title = "公告系统",
            subtitle = "${boot.announcements.size} 条公告 · ${boot.announcements.count { !it.readBy.contains(me.id) }} 条未读",
            onBack = { state.pop() },
            actions = { if (canPublish) SmallAction("发布") { creating = true } }
        )
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Chip("全部公告", selected = filter == 0) { filter = 0 }
            Chip("未读", selected = filter == 1) { filter = 1 }
        }
        LazyColumn(state = announcementListState, modifier = Modifier.fillMaxSize()) {
            items(list, key = { it.id }) { item ->
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .pressClickable(pressScale = 0.99f) { open(item) }
                        .padding(horizontal = 18.dp, vertical = 11.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (item.pinned) {
                            Badge("置顶")
                            Spacer(Modifier.width(6.dp))
                        }
                        Text(
                            item.title,
                            fontSize = 15.sp,
                            fontWeight = if (item.readBy.contains(me.id)) FontWeight.Medium else FontWeight.Black,
                            color = Ink,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        if (!item.readBy.contains(me.id)) {
                            Box(Modifier.size(6.dp).background(Acid))
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "${item.category} · ${item.scope} · ${state.userById(item.authorId)?.name ?: ""} · ${relativeTime(item.createdAt)}",
                        fontSize = 10.sp,
                        color = Muted
                    )
                    Text(
                        item.content.replace("\n", " "),
                        fontSize = 11.sp,
                        color = Faint,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                }
                Hairline()
            }
            if (list.isEmpty()) item { EmptyState("暂无公告", "所有公告都已读完") }
            item { Spacer(Modifier.height(24.dp)) }
        }
    }

    val item = detail
    if (item != null) {
        Dialog(onDismissRequest = { detail = null }) {
            Column(
                modifier = Modifier
                    .background(Panel)
                    .padding(20.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (item.pinned) Badge("置顶")
                    Spacer(Modifier.width(6.dp))
                    Text(item.category, fontSize = 10.sp, color = Muted)
                    Spacer(Modifier.weight(1f))
                    Text("关闭", fontSize = 11.sp, color = Muted, modifier = Modifier.clickable { detail = null })
                }
                Spacer(Modifier.height(8.dp))
                Text(item.title, fontSize = 20.sp, fontWeight = FontWeight.Black, color = Ink, lineHeight = 28.sp)
                Text(
                    "${state.userById(item.authorId)?.name ?: ""} · ${formatDateTime(item.createdAt)} · ${item.scope}",
                    fontSize = 10.sp,
                    color = Muted,
                    modifier = Modifier.padding(vertical = 8.dp)
                )
                Hairline()
                LazyColumn(modifier = Modifier.height(320.dp).padding(top = 10.dp)) {
                    item {
                        Text(item.content, fontSize = 13.sp, color = Ink, lineHeight = 23.sp)
                        Spacer(Modifier.height(16.dp))
                        Text(
                            "已读 ${item.readBy.size} 人 · 未读 ${(boot.users.count { it.role != "bot" } - item.readBy.size).coerceAtLeast(0)} 人",
                            fontSize = 10.sp,
                            color = Muted
                        )
                    }
                    val canSeeReaders = item.authorId == me.id || me.role in listOf("admin", "exec")
                    if (canSeeReaders) {
                        val unreadUsers = boot.users.filter {
                            it.role != "bot" && !item.readBy.contains(it.id)
                        }
                        item { SectionLabel("未读成员", "${unreadUsers.size} 人") }
                        if (unreadUsers.isEmpty()) {
                            item {
                                Text(
                                    "全部成员均已读",
                                    fontSize = 10.sp, color = Faint,
                                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 8.dp)
                                )
                            }
                        }
                        items(unreadUsers, key = { "announcement-unread-" + it.id }) { user ->
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Avatar(user = user, size = 28.dp)
                                Text(
                                    user.name,
                                    fontSize = 11.sp,
                                    color = Ink,
                                    fontWeight = FontWeight.Medium,
                                    modifier = Modifier.padding(start = 8.dp).weight(1f)
                                )
                                Text(state.deptName(user.deptId), fontSize = 9.sp, color = Faint)
                            }
                        }
                    }
                }
                if (item.authorId == me.id || me.role in listOf("admin", "exec")) {
                    Spacer(Modifier.height(8.dp))
                    PrimaryButton("DING 催读未读成员") {
                        scope.launch {
                            try {
                                state.api.dingAnnouncement(item.id)
                                state.refresh()
                                state.toast("已提醒未读成员")
                            } catch (e: Exception) {
                                state.toast(e.message ?: "催读失败")
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    GhostButton("删除公告", modifier = Modifier.fillMaxWidth(), tone = Danger) {
                        confirmDelete = true
                    }
                }
            }
        }
    }

    val deleteTarget = detail
    if (confirmDelete && deleteTarget != null) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            containerColor = Panel,
            shape = androidx.compose.foundation.shape.RoundedCornerShape(0.dp),
            title = { Text("删除公告", fontSize = 18.sp, fontWeight = FontWeight.Black, color = Ink) },
            text = { Text("「${deleteTarget.title}」删除后不可恢复，确认删除？", fontSize = 13.sp, color = Ink) },
            confirmButton = {
                TextButton(onClick = {
                    state.deleteAnnouncement(deleteTarget)
                    confirmDelete = false
                    detail = null
                }) {
                    Text("删除", color = Danger, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) {
                    Text("取消", color = Muted, fontSize = 13.sp)
                }
            }
        )
    }

    if (creating) {
        Dialog(onDismissRequest = { if (!busy) creating = false }) {
            Column(modifier = Modifier.background(Panel).padding(18.dp)) {
                Text("发布公告", fontSize = 19.sp, fontWeight = FontWeight.Black, color = Ink)
                Spacer(Modifier.height(10.dp))
                WField("标题", title, { title = it }, "公告标题")
                Spacer(Modifier.height(8.dp))
                WField("正文", content, { content = it }, "公告正文", singleLine = false, minLines = 4)
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("公司通知", "制度", "活动").forEach { option ->
                        Chip(option, selected = category == option) { category = option }
                    }
                }
                Spacer(Modifier.height(6.dp))
                androidx.compose.foundation.layout.FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf("全员").plus(boot.departments.map { it.name }).forEach { option ->
                        Chip(option, selected = scopeTarget == option) { scopeTarget = option }
                    }
                }
                Spacer(Modifier.height(6.dp))
                androidx.compose.foundation.layout.FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Chip("置顶公告", selected = pinned) { pinned = !pinned }
                    Chip("进入时弹出", selected = showOnEntry) { showOnEntry = !showOnEntry }
                    if (showOnEntry) {
                        Chip("仅展示一次", selected = showOnce) { showOnce = !showOnce }
                    }
                }
                Spacer(Modifier.height(14.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    GhostButton("取消") { if (!busy) creating = false }
                    PrimaryButton(if (busy) "发布中…" else "发布", modifier = Modifier.weight(1f), enabled = !busy) {
                        if (title.isBlank()) {
                            state.toast("请填写公告标题")
                            return@PrimaryButton
                        }
                        busy = true
                        scope.launch {
                            try {
                                state.api.createAnnouncement(title.trim(), content, scopeTarget, category, pinned, showOnEntry, showOnce)
                                state.refresh()
                                creating = false
                                title = ""
                                content = ""
                                pinned = false
                                showOnEntry = true
                                showOnce = true
                                state.toast("公告已发布")
                            } catch (e: Exception) {
                                state.toast(e.message ?: "发布失败")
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
