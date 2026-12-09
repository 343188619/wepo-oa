package com.wepo.oa.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import android.util.Base64
import com.wepo.oa.BuildConfig
import com.wepo.oa.data.AdminStats
import com.wepo.oa.data.AppState
import com.wepo.oa.data.AuditLog
import com.wepo.oa.data.Department
import com.wepo.oa.data.RegisterLink
import com.wepo.oa.data.User
import com.wepo.oa.data.VersionInfo
import com.wepo.oa.ui.theme.Acid
import com.wepo.oa.ui.theme.Danger
import com.wepo.oa.ui.theme.Faint
import com.wepo.oa.ui.theme.Ink
import com.wepo.oa.ui.theme.Line
import com.wepo.oa.ui.theme.Muted
import com.wepo.oa.ui.theme.Panel
import com.wepo.oa.ui.theme.Paper
import com.wepo.oa.ui.theme.Paper2
import com.wepo.oa.util.fileSize
import com.wepo.oa.util.fileNameOf
import com.wepo.oa.util.formatDateTime
import com.wepo.oa.util.mimeOf
import com.wepo.oa.util.readBytes
import com.wepo.oa.util.roleLabel
import kotlinx.coroutines.launch

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun AdminScreen(state: AppState) {
    val boot = state.boot ?: return
    val scope = rememberCoroutineScope()
    val me = boot.me
    var tabIndex by remember { mutableStateOf(0) }
    val adminListState = rememberPersistentLazyListState("admin:$tabIndex")
    var stats by remember { mutableStateOf<AdminStats?>(null) }
    var audit by remember { mutableStateOf<List<AuditLog>>(emptyList()) }
    var auditQuery by remember { mutableStateOf("") }
    var auditCsv by remember { mutableStateOf<String?>(null) }
    var auditExportBusy by remember { mutableStateOf(false) }
    var auditSearchJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    val context = LocalContext.current
    val saveAudit = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        val csv = auditCsv
        if (uri != null && csv != null) {
            runCatching {
                context.contentResolver.openOutputStream(uri)?.use { output ->
                    output.write(csv.toByteArray(Charsets.UTF_8))
                } ?: throw Exception("无法写入文件")
                state.toast("审计日志已导出")
            }.onFailure { state.toast(it.message ?: "导出失败") }
        }
        auditCsv = null
    }
    var version by remember { mutableStateOf<VersionInfo?>(null) }
    var loading by remember { mutableStateOf(true) }
    var query by remember { mutableStateOf("") }
    var editing by remember { mutableStateOf<User?>(null) }
    var creating by remember { mutableStateOf(false) }
    var newName by remember { mutableStateOf("") }
    var newTitle by remember { mutableStateOf("新成员") }
    var newDept by remember { mutableStateOf(boot.departments.firstOrNull()?.id ?: "d1") }
    var newRole by remember { mutableStateOf("employee") }
    var editRole by remember { mutableStateOf("employee") }
    var editStatus by remember { mutableStateOf("active") }
    var editFreezeReason by remember { mutableStateOf("") }
    var audioDingTarget by remember { mutableStateOf<User?>(null) }
    var audioDingBusy by remember { mutableStateOf(false) }
    val audioDingPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val target = audioDingTarget
        if (uri == null || target == null) return@rememberLauncherForActivityResult
        scope.launch {
            audioDingBusy = true
            try {
                val name = fileNameOf(context, uri)
                val mime = mimeOf(context, uri)
                val audioExtension = name.substringAfterLast('.', "").lowercase()
                val isAudio = mime.startsWith("audio/") || audioExtension in setOf(
                    "mp3", "wav", "m4a", "aac", "ogg", "opus", "amr", "flac", "mp4"
                )
                if (!isAudio) throw Exception("请选择音频文件")
                val bytes = readBytes(context, uri) ?: throw Exception("音频读取失败")
                if (bytes.size > 10 * 1024 * 1024) throw Exception("DING 音频不能超过 10MB")
                val sendMime = if (mime.startsWith("audio/")) mime else "audio/mpeg"
                val dataUrl = "data:$sendMime;base64," + Base64.encodeToString(bytes, Base64.NO_WRAP)
                state.api.adminSendDingAudio(target.id, name, dataUrl)
                state.toast("已向 ${target.name} 发送强制 DING 语音")
                editing = null
            } catch (e: Exception) {
                state.toast(e.message ?: "发送 DING 语音失败")
            } finally {
                audioDingBusy = false
                audioDingTarget = null
            }
        }
    }
    var pendingUserChanges by remember { mutableStateOf<User?>(null) }
    var userSaveBusy by remember { mutableStateOf(false) }
    var revokeLinkTarget by remember { mutableStateOf<RegisterLink?>(null) }
    var revokeLinkBusy by remember { mutableStateOf(false) }
    var superApproveBusy by remember { mutableStateOf(false) }
    var versionCode by remember { mutableStateOf("") }
    var versionName by remember { mutableStateOf("") }
    var releaseNotes by remember { mutableStateOf("") }
    var releaseForce by remember { mutableStateOf(false) }
    var publishBusy by remember { mutableStateOf(false) }
    var links by remember { mutableStateOf<List<RegisterLink>>(emptyList()) }
    var linkDept by remember { mutableStateOf("") }
    var linkTitle by remember { mutableStateOf("") }
    var linkName by remember { mutableStateOf("") }
    var linkHours by remember { mutableStateOf(24) }
    var linkUses by remember { mutableStateOf(1) }
    var linkBusy by remember { mutableStateOf(false) }
    var createdCredential by remember { mutableStateOf<Triple<String, String, String>?>(null) }
    var deptDialog by remember { mutableStateOf(false) }
    var deptEditing by remember { mutableStateOf<Department?>(null) }
    var deptName by remember { mutableStateOf("") }
    var deptParent by remember { mutableStateOf("") }
    var deptDelete by remember { mutableStateOf<Department?>(null) }
    var deptBusy by remember { mutableStateOf(false) }
    var deleteDeptBusy by remember { mutableStateOf(false) }
    val clipboard = LocalClipboardManager.current

    fun load() {
        scope.launch {
            loading = true
            runCatching { stats = state.api.adminStats() }
            runCatching { audit = state.api.adminAudit(auditQuery).logs }
            runCatching { links = state.api.adminRegisterLinks().links }
            runCatching {
                version = state.api.version()
                versionCode = version?.versionCode?.toString() ?: ""
                versionName = version?.versionName ?: ""
                releaseNotes = version?.notes ?: ""
                releaseForce = version?.force == true
            }
            loading = false
        }
    }

    fun saveUserChanges(target: User) {
        if (userSaveBusy) return
        userSaveBusy = true
        scope.launch {
            try {
                state.api.adminUpdateUser(
                    target.id,
                    editRole,
                    editStatus,
                    if (editStatus == "frozen") editFreezeReason.trim() else null
                )
                state.refresh()
                load()
                editing = null
                pendingUserChanges = null
                state.toast("成员信息已更新")
            } catch (e: Exception) {
                state.toast(e.message ?: "更新失败，请重试")
            } finally {
                userSaveBusy = false
            }
        }
    }

    LaunchedEffect(Unit) { load() }

    Column(modifier = Modifier.fillMaxSize().background(Paper)) {
        AppHeader(
            title = "管理后台",
            subtitle = "${boot.tenant.name} · ${roleLabel(me.role)}",
            onBack = { state.pop() },
            actions = { SmallAction("刷新") { load() } }
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 18.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            (if (me.role == "admin") listOf("概览", "成员", "审计", "版本", "注册", "部门") else listOf("概览", "成员", "审计", "版本"))
                .forEachIndexed { index, label ->
                    Chip(label, selected = tabIndex == index) { tabIndex = index }
                }
        }
        when (tabIndex) {
            0 -> {
                val current = stats
                LazyColumn(state = adminListState, modifier = Modifier.fillMaxSize()) {
                    item {
                        if (loading && current == null) {
                            LoadingView("正在加载运营数据")
                        } else if (current != null) {
                            Column(modifier = Modifier.padding(18.dp)) {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    AdminMetric("成员", "${current.users}", Modifier.weight(1f))
                                    AdminMetric("部门", "${current.departments}", Modifier.weight(1f))
                                    AdminMetric("在线", "${current.online}", Modifier.weight(1f))
                                }
                                Spacer(Modifier.height(8.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    AdminMetric("会话", "${current.conversations}", Modifier.weight(1f))
                                    AdminMetric("群聊", "${current.groups}", Modifier.weight(1f))
                                    AdminMetric("消息", "${current.messages}", Modifier.weight(1f))
                                }
                                Spacer(Modifier.height(8.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    AdminMetric("待审批", "${current.pendingApprovals}", Modifier.weight(1f))
                                    AdminMetric("待办公文", "${current.pendingDocuments}", Modifier.weight(1f))
                                    AdminMetric("审计条数", "${current.audit}", Modifier.weight(1f))
                                }
                                Spacer(Modifier.height(14.dp))
                                PanelBox {
                                    Column {
                                        Text("存储用量", fontSize = 10.sp, color = Muted, fontWeight = FontWeight.Bold)
                                        Text(fileSize(current.storage), fontSize = 24.sp, fontWeight = FontWeight.Black, color = Ink)
                                        Text("企业云盘累计文件体积", fontSize = 9.sp, color = Faint)
                                    }
                                }
                                Spacer(Modifier.height(14.dp))
                                SectionLabel("快捷入口")
                                MenuStat("审批中心") { state.push("approvals") }
                                MenuStat("公文流转") { state.push("documents") }
                                MenuStat("公告系统") { state.push("announcements") }
                                MenuStat("客户端版本") { tabIndex = 3 }
                                MenuStat(
                                    if (superApproveBusy) "正在一键处理…" else "一键通过全部待办",
                                    "管理员最高权限 · 全部审批与公文"
                                ) {
                                    if (superApproveBusy) return@MenuStat
                                    superApproveBusy = true
                                    scope.launch {
                                        runCatching { state.api.adminApprovePending() }
                                            .onSuccess { result ->
                                                val approvals = result["approvals"]?.toString()?.toIntOrNull() ?: 0
                                                val documents = result["documents"]?.toString()?.toIntOrNull() ?: 0
                                                state.toast("已通过 $approvals 个审批节点、$documents 个公文节点")
                                                runCatching { state.refresh(silent = true) }
                                            }
                                            .onFailure { state.toast(it.message ?: "一键处理失败") }
                                        superApproveBusy = false
                                    }
                                }
                            }
                        } else {
                            EmptyState("无法加载运营数据", "请确认当前账号权限")
                        }
                    }
                    item { Spacer(Modifier.height(24.dp)) }
                }
            }
            1 -> {
                Box(modifier = Modifier.padding(horizontal = 18.dp, vertical = 4.dp)) {
                    WField("搜索成员", query, { query = it }, "姓名 / 工号 / 职位")
                }
                if (me.role == "admin") {
                    Row(modifier = Modifier.padding(horizontal = 18.dp, vertical = 4.dp)) {
                        GhostButton("新增成员") {
                            newName = ""
                            newTitle = "新成员"
                            newRole = "employee"
                            newDept = boot.departments.firstOrNull()?.id ?: "d1"
                            creating = true
                        }
                    }
                }
                LazyColumn(state = adminListState, modifier = Modifier.fillMaxSize()) {
                    items(boot.users.filter {
                        it.role != "bot" && (query.isBlank() || it.name.contains(query, true) || it.employeeNo.contains(query, true) || it.title.contains(query, true))
                    }, key = { it.id }) { user ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    if (me.role == "admin") {
                                        editing = user
                                        editRole = user.role
                                        editStatus = user.status
                                        editFreezeReason = user.freezeReason.orEmpty()
                                    } else {
                                        state.push("profile", user.id)
                                    }
                                }
                                .padding(horizontal = 18.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Avatar(user = user, size = 36.dp, state = state, showOnline = true)
                            Column(modifier = Modifier.padding(start = 10.dp).weight(1f)) {
                                Text(user.name, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Ink)
                                Text(
                                    "${user.employeeNo} · ${user.title} · ${state.deptName(user.deptId)}",
                                    fontSize = 9.sp,
                                    color = Muted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Badge(roleLabel(user.role), tone = if (user.role == "admin") Acid else Paper2)
                            Spacer(Modifier.width(4.dp))
                            if (user.status != "active") Badge("冻结", tone = Paper2, textColor = Danger)
                        }
                        Hairline(Line)
                    }
                    item { Spacer(Modifier.height(24.dp)) }
                }
            }
            2 -> {
                Column(modifier = Modifier.fillMaxSize()) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(modifier = Modifier.weight(1f)) {
                            WField("搜索审计", auditQuery, { value ->
                                auditQuery = value
                                auditSearchJob?.cancel()
                                auditSearchJob = scope.launch {
                                    kotlinx.coroutines.delay(350)
                                    runCatching { audit = state.api.adminAudit(value).logs }
                                }
                            }, "动作、对象或操作人")
                        }
                        GhostButton(if (auditExportBusy) "导出中…" else "导出 CSV") {
                            if (!auditExportBusy) {
                                auditExportBusy = true
                                scope.launch {
                                    try {
                                        auditCsv = state.api.adminAuditCsv(auditQuery)
                                        saveAudit.launch("wepo-audit-${com.wepo.oa.util.todayKey()}.csv")
                                    } catch (e: Exception) {
                                        state.toast(e.message ?: "导出失败")
                                    } finally {
                                        auditExportBusy = false
                                    }
                                }
                            }
                        }
                    }
                    val filteredAudit = audit
                    LazyColumn(state = adminListState, modifier = Modifier.fillMaxSize()) {
                    items(filteredAudit, key = { it.id }) { log ->
                        Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 9.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(Modifier.size(6.dp).background(Acid))
                                Text(
                                    log.action,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Ink,
                                    modifier = Modifier.padding(start = 8.dp).weight(1f)
                                )
                                Text(formatDateTime(log.createdAt), fontSize = 9.sp, color = Faint)
                            }
                            Text(
                                "${state.userById(log.userId)?.name ?: log.userId} · ${log.target}",
                                fontSize = 10.sp,
                                color = Muted,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(start = 14.dp, top = 2.dp)
                            )
                            if (log.ip.isNotBlank()) {
                                Text(log.ip, fontSize = 8.sp, color = Faint, modifier = Modifier.padding(start = 14.dp))
                            }
                        }
                        Hairline(Line)
                    }
                    if (filteredAudit.isEmpty()) item { EmptyState(if (auditQuery.isBlank()) "暂无审计日志" else "没有匹配的审计记录") }
                    item { Spacer(Modifier.height(24.dp)) }
                    }
                }
            }
            3 -> {
                LazyColumn(state = adminListState, modifier = Modifier.fillMaxSize()) {
                    item {
                        Column(modifier = Modifier.padding(18.dp)) {
                            PanelBox {
                                Column {
                                    Text("当前线上版本", fontSize = 10.sp, color = Muted, fontWeight = FontWeight.Bold)
                                    Text(
                                        "V${version?.versionName ?: "-"} (${version?.versionCode ?: "-"})",
                                        fontSize = 22.sp,
                                        fontWeight = FontWeight.Black,
                                        color = Ink
                                    )
                                    Text(
                                        "安装包 ${fileSize(version?.size ?: 0)} · 强制 ${if (version?.force == true) "是" else "否"}",
                                        fontSize = 10.sp,
                                        color = Muted
                                    )
                                    Text(
                                        "SHA-256 ${version?.sha256?.take(20) ?: "未配置"}…",
                                        fontSize = 9.sp,
                                        color = Faint
                                    )
                                }
                            }
                            Spacer(Modifier.height(14.dp))
                            SectionLabel("发布新版本")
                            WField("versionCode", versionCode, { versionCode = it.filter { ch -> ch.isDigit() } }, "例如 6")
                            Spacer(Modifier.height(8.dp))
                            WField("versionName", versionName, { versionName = it }, "例如 2.0.1")
                            Spacer(Modifier.height(8.dp))
                            WField("更新说明", releaseNotes, { releaseNotes = it }, "本次更新内容", singleLine = false, minLines = 3)
                            Spacer(Modifier.height(8.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Chip("强制更新", selected = releaseForce) { releaseForce = !releaseForce }
                                Text(
                                    "安装包需先上传至服务器 releases 目录",
                                    fontSize = 9.sp,
                                    color = Faint,
                                    modifier = Modifier.padding(top = 7.dp)
                                )
                            }
                            Spacer(Modifier.height(12.dp))
                            PrimaryButton(if (publishBusy) "发布中…" else "发布版本", enabled = !publishBusy) {
                                val code = versionCode.toIntOrNull()
                                if (code == null || versionName.isBlank()) {
                                    state.toast("请填写版本号")
                                    return@PrimaryButton
                                }
                                publishBusy = true
                                scope.launch {
                                    try {
                                        state.api.publishRelease(
                                            code, versionName.trim(), releaseNotes, releaseForce,
                                            "/downloads/wepo-android.apk"
                                        )
                                        load()
                                        state.toast("版本信息已发布")
                                    } catch (e: Exception) {
                                        state.toast(e.message ?: "发布失败")
                                    } finally {
                                        publishBusy = false
                                    }
                                }
                            }
                            Spacer(Modifier.height(10.dp))
                            Text(
                                "当前客户端 V${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})。发布更高 versionCode 后，客户端启动时会收到强制或可选更新提示。",
                                fontSize = 10.sp,
                                color = Muted,
                                lineHeight = 16.sp
                            )
                        }
                    }
                    item { Spacer(Modifier.height(24.dp)) }
                }
            }
            5 -> {
                LazyColumn(state = adminListState, modifier = Modifier.fillMaxSize()) {
                    item {
                        Row(modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp)) {
                            GhostButton("新增部门") {
                                deptEditing = null
                                deptName = ""
                                deptParent = boot.departments.firstOrNull()?.id.orEmpty()
                                deptDialog = true
                            }
                        }
                    }
                    items(boot.departments, key = { it.id }) { dept ->
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(dept.name, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Ink)
                                Text(
                                    "上级 ${dept.parentId?.let { state.deptName(it) } ?: "无"} · ${dept.memberCount} 人",
                                    fontSize = 9.sp,
                                    color = Muted
                                )
                            }
                            SmallAction("编辑") {
                                deptEditing = dept
                                deptName = dept.name
                                deptParent = dept.parentId.orEmpty()
                                deptDialog = true
                            }
                            Spacer(Modifier.width(6.dp))
                            SmallAction("删除", Danger) { deptDelete = dept }
                        }
                        Hairline(Line)
                    }
                    item { Spacer(Modifier.height(24.dp)) }
                }
            }
            4 -> {
                LazyColumn(state = adminListState, modifier = Modifier.fillMaxSize()) {
                    item {
                        Column(modifier = Modifier.padding(18.dp)) {
                            PanelBox {
                                Column {
                                    Text("生成注册链接", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Ink)
                                    Text(
                                        "成员通过链接自助设置用户名与密码加入组织，默认员工角色。",
                                        fontSize = 10.sp,
                                        color = Muted,
                                        lineHeight = 15.sp
                                    )
                                    Spacer(Modifier.height(10.dp))
                                    Text("预设部门", fontSize = 10.sp, color = Muted, fontWeight = FontWeight.Bold)
                                    androidx.compose.foundation.layout.FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Chip("由成员自选", selected = linkDept.isBlank()) { linkDept = "" }
                                        boot.departments.forEach { dept ->
                                            Chip(dept.name, selected = linkDept == dept.id) { linkDept = dept.id }
                                        }
                                    }
                                    Spacer(Modifier.height(10.dp))
                                    WField("预设姓名（可选）", linkName, { if (it.length <= 60) linkName = it }, "填写后注册页锁定姓名")
                                    Spacer(Modifier.height(10.dp))
                                    WField("职位", linkTitle, { linkTitle = it }, "例如：产品经理，注册时自动带入")
                                    Spacer(Modifier.height(10.dp))
                                    Text("有效期", fontSize = 10.sp, color = Muted, fontWeight = FontWeight.Bold)
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        listOf(24 to "24 小时", 72 to "3 天", 168 to "7 天").forEach { (hours, label) ->
                                            Chip(label, selected = linkHours == hours) { linkHours = hours }
                                        }
                                    }
                                    Spacer(Modifier.height(10.dp))
                                    Text("可注册人数", fontSize = 10.sp, color = Muted, fontWeight = FontWeight.Bold)
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        listOf(1 to "1 人", 5 to "5 人", 10 to "10 人").forEach { (uses, label) ->
                                            Chip(label, selected = linkUses == uses) { linkUses = uses }
                                        }
                                    }
                                    Spacer(Modifier.height(12.dp))
                                    PrimaryButton(if (linkBusy) "生成中…" else "生成并复制链接", enabled = !linkBusy) {
                                        linkBusy = true
                                        scope.launch {
                                            try {
                                                val result = state.api.adminCreateRegisterLink(linkDept, linkTitle.trim(), linkHours, linkUses, linkName.trim())
                                                links = listOf(result.link) + links
                                                clipboard.setText(AnnotatedString(result.link.url))
                                                state.toast("注册链接已生成并复制")
                                            } catch (e: Exception) {
                                                state.toast(e.message ?: "生成失败")
                                            } finally {
                                                linkBusy = false
                                            }
                                        }
                                    }
                                }
                            }
                            Spacer(Modifier.height(14.dp))
                            SectionLabel("已生成链接")
                            if (links.isEmpty()) {
                                EmptyState("暂无注册链接", "生成后发送给成员即可注册")
                            }
                        }
                    }
                    items(links, key = { it.id }) { link ->
                        val active = link.status == "active"
                        Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 10.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Badge(
                                    when (link.status) {
                                        "active" -> "可用"
                                        "expired" -> "已过期"
                                        "used" -> "已用完"
                                        "revoked" -> "已撤销"
                                        else -> link.status
                                    },
                                    tone = if (active) Acid else Paper2
                                )
                                Text(
                                    "已用 ${link.usedCount}/${link.maxUses} · ${if (link.deptId.isBlank()) "自选部门" else state.deptName(link.deptId)}",
                                    fontSize = 9.sp,
                                    color = Muted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(start = 8.dp).weight(1f)
                                )
                                SmallAction("复制") {
                                    clipboard.setText(AnnotatedString(link.url))
                                    state.toast("链接已复制")
                                }
                                if (active) {
                                    Spacer(Modifier.width(6.dp))
                                    SmallAction("撤销", Danger) {
                                        revokeLinkTarget = link
                                    }
                                }
                            }
                            Text(
                                link.url,
                                fontSize = 9.sp,
                                color = Faint,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(top = 3.dp)
                            )
                            Text("有效至 ${formatDateTime(link.expiresAt)}", fontSize = 9.sp, color = Faint, modifier = Modifier.padding(top = 2.dp))
                        }
                        Hairline(Line)
                    }
                    item { Spacer(Modifier.height(24.dp)) }
                }
            }
        }
    }

    val editTarget = editing
    if (editTarget != null && pendingUserChanges == null) {
        Dialog(onDismissRequest = { if (!userSaveBusy) editing = null }) {
            Column(modifier = Modifier.background(Panel).padding(18.dp)) {
                Text(editTarget.name, fontSize = 18.sp, fontWeight = FontWeight.Black, color = Ink)
                Text("${editTarget.employeeNo} · ${state.deptName(editTarget.deptId)}", fontSize = 10.sp, color = Muted)
                Spacer(Modifier.height(10.dp))
                Text("角色", fontSize = 10.sp, color = Muted, fontWeight = FontWeight.Bold)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("employee" to "员工", "manager" to "负责人", "exec" to "高管", "admin" to "管理员").forEach { (value, label) ->
                        Chip(label, selected = editRole == value) { editRole = value }
                    }
                }
                Spacer(Modifier.height(8.dp))
                Text("状态", fontSize = 10.sp, color = Muted, fontWeight = FontWeight.Bold)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Chip("在职", selected = editStatus == "active") { editStatus = "active" }
                    Chip("冻结", selected = editStatus == "frozen") { editStatus = "frozen" }
                }
                if (editStatus == "frozen") {
                    Spacer(Modifier.height(10.dp))
                    Text("冻结原因", fontSize = 10.sp, color = Muted, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(4.dp))
                    WField(
                        "冻结原因（将展示给被封禁成员）",
                        editFreezeReason,
                        { if (it.length <= 200) editFreezeReason = it },
                        "例如：严重违反协作规范，暂停账号使用"
                    )
                    Text(
                        "该原因会以醒目的大号红色提示展示在对方所有界面。",
                        fontSize = 10.sp,
                        color = Danger,
                        lineHeight = 15.sp,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                }
                if (editStatus != "frozen" && (me.role == "admin" || me.role == "exec")) {
                    Spacer(Modifier.height(10.dp))
                    GhostButton(
                        text = if (audioDingBusy) "正在上传 DING 音频…" else "发送强制 DING 语音",
                        modifier = Modifier.fillMaxWidth(),
                        tone = Danger
                    ) {
                        if (!audioDingBusy) {
                            audioDingTarget = editTarget
                            audioDingPicker.launch(arrayOf("audio/*"))
                        }
                    }
                    Text(
                        "上传自定义音频后，对方会立即收到强制在线播放的 DING，必须完整听完一遍才能关闭。",
                        fontSize = 10.sp,
                        color = Danger,
                        lineHeight = 15.sp,
                        modifier = Modifier.padding(top = 5.dp)
                    )
                }
                Spacer(Modifier.height(14.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    GhostButton("取消") { if (!userSaveBusy) editing = null }
                    PrimaryButton("保存", enabled = !userSaveBusy) {
                        val dangerous = editStatus == "frozen" && editTarget.status != "frozen" ||
                            editRole != editTarget.role
                        if (dangerous) {
                            pendingUserChanges = editTarget
                        } else {
                            saveUserChanges(editTarget)
                        }
                    }
                }
            }
        }
    }

    val pendingUser = pendingUserChanges
    if (pendingUser != null) {
        val freezing = editStatus == "frozen" && pendingUser.status != "frozen"
        ConfirmDialog(
            title = when {
                freezing && editRole != pendingUser.role -> "确认冻结并变更角色"
                freezing -> "冻结成员"
                else -> "变更成员角色"
            },
            message = buildString {
                if (freezing) {
                    append("冻结后「${pendingUser.name}」的旧会话会立即下线；对方仍可重新登录，但所有界面都会显示封禁提示。")
                    append("\n冻结原因：${editFreezeReason.trim().ifBlank { "违反平台使用规范" }}")
                }
                if (editRole != pendingUser.role) {
                    if (isNotEmpty()) append("\n")
                    append("角色将由${roleLabel(pendingUser.role)}变更为${roleLabel(editRole)}，相关权限随即改变。")
                }
                append("\n确定提交这些高风险变更？")
            },
            confirmText = "确认变更",
            danger = true,
            busy = userSaveBusy,
            onConfirm = { saveUserChanges(pendingUser) },
            onDismiss = { pendingUserChanges = null }
        )
    }

    val linkToRevoke = revokeLinkTarget
    if (linkToRevoke != null) {
        ConfirmDialog(
            title = "撤销注册链接",
            message = "撤销后该链接立即失效，无法继续用于注册；此操作不可恢复。确定撤销？",
            confirmText = "确认撤销",
            danger = true,
            busy = revokeLinkBusy,
            onConfirm = {
                if (revokeLinkBusy) return@ConfirmDialog
                revokeLinkBusy = true
                scope.launch {
                    try {
                        val result = state.api.adminRevokeRegisterLink(linkToRevoke.id)
                        links = links.map { if (it.id == linkToRevoke.id) result.link else it }
                        revokeLinkTarget = null
                        state.toast("注册链接已撤销，无法恢复")
                    } catch (e: Exception) {
                        state.toast(e.message ?: "撤销失败，请重试")
                    } finally {
                        revokeLinkBusy = false
                    }
                }
            },
            onDismiss = { revokeLinkTarget = null }
        )
    }

    if (creating) {
        Dialog(onDismissRequest = { creating = false }) {
            Column(modifier = Modifier.background(Panel).padding(18.dp)) {
                Text("新增成员", fontSize = 18.sp, fontWeight = FontWeight.Black, color = Ink)
                Text("系统将生成随机初始密码，创建后请复制并告知成员。", fontSize = 10.sp, color = Muted)
                Spacer(Modifier.height(10.dp))
                WField("姓名", newName, { newName = it }, "成员姓名")
                Spacer(Modifier.height(8.dp))
                WField("职位", newTitle, { newTitle = it }, "例如：产品经理")
                Spacer(Modifier.height(8.dp))
                Text("部门", fontSize = 10.sp, color = Muted, fontWeight = FontWeight.Bold)
                androidx.compose.foundation.layout.FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    boot.departments.take(4).forEach { dept ->
                        Chip(dept.name, selected = newDept == dept.id) { newDept = dept.id }
                    }
                }
                Spacer(Modifier.height(6.dp))
                Text("角色", fontSize = 10.sp, color = Muted, fontWeight = FontWeight.Bold)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("employee" to "员工", "manager" to "负责人", "exec" to "高管").forEach { (value, label) ->
                        Chip(label, selected = newRole == value) { newRole = value }
                    }
                }
                Spacer(Modifier.height(14.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    GhostButton("取消") { creating = false }
                    PrimaryButton("创建") {
                        if (newName.isBlank()) {
                            state.toast("请填写姓名")
                            return@PrimaryButton
                        }
                        scope.launch {
                            try {
                                val result = state.api.adminCreateUser(newName.trim(), newTitle.trim(), newDept, newRole)
                                createdCredential = Triple(result.user.name, result.user.username, result.initialPassword)
                                state.refresh()
                                load()
                                creating = false
                                state.toast("成员已创建")
                            } catch (e: Exception) {
                                state.toast(e.message ?: "创建失败")
                            }
                        }
                    }
                }
            }
        }
    }
    val credential = createdCredential
    if (credential != null) {
        Dialog(onDismissRequest = { createdCredential = null }) {
            Column(modifier = Modifier.background(Panel).padding(18.dp)) {
                Text("成员已创建", fontSize = 18.sp, fontWeight = FontWeight.Black, color = Ink)
                Text("${credential.first} · 请将以下初始密码发送给成员", fontSize = 10.sp, color = Muted)
                Spacer(Modifier.height(12.dp))
                Text("用户名", fontSize = 10.sp, color = Muted, fontWeight = FontWeight.Bold)
                Text(credential.second, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Ink)
                Spacer(Modifier.height(8.dp))
                Text("初始密码", fontSize = 10.sp, color = Muted, fontWeight = FontWeight.Bold)
                Text(credential.third, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Ink)
                Spacer(Modifier.height(14.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    GhostButton("关闭") { createdCredential = null }
                    PrimaryButton("复制密码") {
                        clipboard.setText(AnnotatedString(credential.third))
                        state.toast("初始密码已复制")
                    }
                }
            }
        }
    }

    if (deptDialog) {
        Dialog(onDismissRequest = { if (!deptBusy) deptDialog = false }) {
            Column(modifier = Modifier.background(Panel).padding(18.dp)) {
                Text(if (deptEditing == null) "新增部门" else "编辑部门", fontSize = 18.sp, fontWeight = FontWeight.Black, color = Ink)
                Spacer(Modifier.height(10.dp))
                WField("部门名称", deptName, { deptName = it }, "例如：项目管理部")
                Spacer(Modifier.height(8.dp))
                Text("上级部门", fontSize = 10.sp, color = Muted, fontWeight = FontWeight.Bold)
                androidx.compose.foundation.layout.FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Chip("无（一级）", selected = deptParent.isBlank()) { deptParent = "" }
                    boot.departments.filter { it.id != deptEditing?.id }.forEach { dept ->
                        Chip(dept.name, selected = deptParent == dept.id) { deptParent = dept.id }
                    }
                }
                Spacer(Modifier.height(14.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    GhostButton("取消") { if (!deptBusy) deptDialog = false }
                    PrimaryButton(if (deptBusy) "保存中…" else "保存", enabled = !deptBusy) {
                        if (deptName.isBlank()) {
                            state.toast("请填写部门名称")
                            return@PrimaryButton
                        }
                        deptBusy = true
                        scope.launch {
                            try {
                                if (deptEditing == null) {
                                    state.api.adminCreateDepartment(deptName.trim(), deptParent)
                                } else {
                                    state.api.adminUpdateDepartment(deptEditing!!.id, deptName.trim(), deptParent)
                                }
                                state.refresh()
                                load()
                                deptDialog = false
                                state.toast("部门已保存")
                            } catch (e: Exception) {
                                state.toast(e.message ?: "保存失败")
                            } finally {
                                deptBusy = false
                            }
                        }
                    }
                }
            }
        }
    }

    val deletingDept = deptDelete
    if (deletingDept != null) {
        ConfirmDialog(
            title = "删除部门",
            message = "确定删除「${deletingDept.name}」？删除后无法恢复；部门下仍有成员或下级部门时将无法删除。",
            confirmText = "确认删除",
            danger = true,
            busy = deleteDeptBusy,
            onConfirm = {
                if (deleteDeptBusy) return@ConfirmDialog
                deleteDeptBusy = true
                scope.launch {
                    try {
                        state.api.adminDeleteDepartment(deletingDept.id)
                        state.refresh()
                        load()
                        deptDelete = null
                        state.toast("部门已删除，无法恢复")
                    } catch (e: Exception) {
                        state.toast(e.message ?: "删除失败，请重试")
                    } finally {
                        deleteDeptBusy = false
                    }
                }
            },
            onDismiss = { deptDelete = null }
        )
    }
}

@Composable
private fun AdminMetric(label: String, value: String, modifier: Modifier) {
    Column(modifier = modifier.wepoCard(radius = 18.dp).padding(16.dp)) {
        Text(value, fontSize = 24.sp, fontWeight = FontWeight.Black, color = Ink)
        Text(label, fontSize = 10.sp, color = Muted)
    }
}

@Composable
private fun MenuStat(title: String, subtitle: String? = null, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() }
            .padding(horizontal = 2.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Ink)
            if (!subtitle.isNullOrBlank()) {
                Text(subtitle, fontSize = 9.sp, color = Muted)
            }
        }
        Text("›", fontSize = 16.sp, color = Faint)
    }
    Hairline(Line)
}
