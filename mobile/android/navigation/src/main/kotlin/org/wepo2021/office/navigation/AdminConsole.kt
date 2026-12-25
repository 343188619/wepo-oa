package org.wepo2021.office.navigation

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import org.wepo2021.office.core.AppContainer
import org.wepo2021.office.core.model.AdminAuditLog
import org.wepo2021.office.core.model.AdminAuditPage
import org.wepo2021.office.core.model.AdminStats
import org.wepo2021.office.core.model.AdminViewLog
import org.wepo2021.office.core.model.AdminViewPage
import org.wepo2021.office.core.model.AdminViewTypes
import org.wepo2021.office.core.model.CreatedAdminUser
import org.wepo2021.office.core.model.RegisterLink
import org.wepo2021.office.core.model.WeBootstrap
import org.wepo2021.office.core.model.WeDepartment
import org.wepo2021.office.core.model.WeUser
import org.wepo2021.office.core.net.ApiResult
import org.wepo2021.office.core.ui.WeToast
import org.wepo2021.office.core.util.TimeFormat
import org.wepo2021.office.core.util.WeMediaFiles
import org.wepo2021.office.designsystem.i18n.LocalStrings
import org.wepo2021.office.designsystem.i18n.ZhStrings
import org.wepo2021.office.designsystem.material.WeAvatar
import org.wepo2021.office.designsystem.material.WeButton
import org.wepo2021.office.designsystem.material.WeButtonVariant
import org.wepo2021.office.designsystem.material.WeDialog
import org.wepo2021.office.designsystem.material.WeEmptyState
import org.wepo2021.office.designsystem.material.WeHeader
import org.wepo2021.office.designsystem.material.WeIcon
import org.wepo2021.office.designsystem.material.WeIcons
import org.wepo2021.office.designsystem.material.WeListRow
import org.wepo2021.office.designsystem.material.WeScreen
import org.wepo2021.office.designsystem.material.WeSectionLabel
import org.wepo2021.office.designsystem.material.WeSegmented
import org.wepo2021.office.designsystem.material.WeSheet
import org.wepo2021.office.designsystem.material.WeText
import org.wepo2021.office.designsystem.material.WeTextField
import org.wepo2021.office.designsystem.material.pressable
import org.wepo2021.office.designsystem.theme.WeTheme
import org.wepo2021.office.designsystem.token.WeRadius
import org.wepo2021.office.designsystem.token.WeSpace

private enum class AdminTab(val zh: String, val en: String) {
    Overview("概览", "Overview"),
    Members("成员", "Members"),
    Location("定位", "Locate"),
    Release("版本", "Version"),
    Org("组织", "Org"),
    Register("注册", "Invite"),
    Views("浏览", "Views"),
    Audit("审计", "Audit"),
}

private val ROLE_OPTIONS = listOf(
    "employee" to "员工",
    "manager" to "管理者",
    "exec" to "高管",
    "admin" to "管理员",
)

private fun roleLabel(role: String, zh: Boolean): String = when (role) {
    "admin" -> if (zh) "管理员" else "Admin"
    "exec" -> if (zh) "高管" else "Exec"
    "manager" -> if (zh) "管理者" else "Manager"
    "bot" -> if (zh) "机器人" else "Bot"
    else -> if (zh) "员工" else "Employee"
}

private fun roleTint(role: String): Color = when (role) {
    "admin" -> Color(0xFFB3261E)
    "exec" -> Color(0xFF8A5A12)
    "manager" -> Color(0xFF2F6B4F)
    else -> Color(0xFF5B6470)
}

private fun isoLabel(iso: String): String {
    if (iso.isBlank()) return "—"
    return runCatching { TimeFormat.full(java.time.Instant.parse(iso).toEpochMilli()) }.getOrDefault(iso)
}

private fun sizeLabel(bytes: Long): String {
    if (bytes <= 0L) return "0 B"
    val units = listOf("B", "KB", "MB", "GB", "TB")
    var value = bytes.toDouble()
    var unit = 0
    while (value >= 1024 && unit < units.lastIndex) {
        value /= 1024
        unit++
    }
    return if (unit == 0) "${bytes} B" else String.format("%.2f %s", value, units[unit])
}

/**
 * 管理后台：管理员与高管专属。
 * 覆盖 Web 端管理后台的六大模块：概览、成员、组织、注册链接、浏览记录、审计日志，
 * 所有写操作都由服务端再次校验角色；高管为只读视角，管理员可执行全部管理操作。
 */
@Composable
fun AdminConsoleScreen(
    container: AppContainer,
    me: WeUser,
    bootstrap: WeBootstrap,
    onBack: () -> Unit,
    onOpenApproval: (String) -> Unit,
    onOpenUser: (String) -> Unit,
    onOpenMedia: (url: String, name: String) -> Unit,
) {
    val zh = LocalStrings.current === ZhStrings
    val colors = WeTheme.colors
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current

    if (!me.canViewAdminConsole) {
        WeScreen(
            header = { WeHeader(title = if (zh) "管理后台" else "Admin", onBack = onBack) },
        ) {
            WeEmptyState(
                title = if (zh) "没有访问权限" else "No access",
                hint = if (zh) "仅平台管理员与高管可进入管理后台。" else "Only administrators and executives can access this console.",
            )
        }
        return
    }

    val isAdmin = me.canManageOrganization
    val tabs = remember(isAdmin, zh) {
        buildList {
            add(AdminTab.Overview); add(AdminTab.Members)
            if (isAdmin) { add(AdminTab.Location); add(AdminTab.Release) }
            add(AdminTab.Org)
            if (isAdmin) add(AdminTab.Register)
            add(AdminTab.Views); add(AdminTab.Audit)
        }
    }
    var tab by org.wepo2021.office.designsystem.material.rememberPageState("admin-console-tab") { AdminTab.Overview }
    var refreshKey by remember { mutableIntStateOf(0) }
    var stats by remember { mutableStateOf(AdminStats()) }
    var auditPage by remember { mutableStateOf(AdminAuditPage()) }
    var viewPage by remember { mutableStateOf(AdminViewPage(types = AdminViewTypes)) }
    var links by remember { mutableStateOf<List<RegisterLink>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    val members = remember(bootstrap.users) { bootstrap.users.filter { it.role != "bot" } }
    val departments = bootstrap.departments
    val derivedStats = remember(members, bootstrap) {
        AdminStats(
            users = members.size,
            departments = departments.size,
            conversations = bootstrap.conversations.size,
            groups = bootstrap.conversations.count { it.isGroup },
            messages = container.workspace.messages.value.values.sumOf { it.size },
            pendingApprovals = bootstrap.approvals.count { it.status == "pending" },
            pendingDocuments = bootstrap.documents.count { it.status !in listOf("已签发", "已归档") },
            storage = bootstrap.drive.sumOf { it.size ?: 0L },
            online = members.count { it.online },
            audit = auditPage.total,
        )
    }

    // 概览与审计同步加载：概览展示最近操作，审计页复用同一份数据
    LaunchedEffect(refreshKey) {
        runCatching { container.admin.stats() }.getOrNull()?.let { result ->
            if (result is ApiResult.Ok) stats = result.value
        }
    }
    LaunchedEffect(tab, refreshKey) {
        error = null
        when (tab) {
            AdminTab.Overview, AdminTab.Audit -> {
                loading = true
                when (val r = container.admin.audit("")) {
                    is ApiResult.Ok -> auditPage = r.value
                    is ApiResult.Err -> error = r.error.serverMessage.orEmpty().ifBlank { "审计日志加载失败" }
                }
                loading = false
            }
            AdminTab.Views -> {
                loading = true
                when (val r = container.admin.views("", "", "")) {
                    is ApiResult.Ok -> viewPage = r.value
                    is ApiResult.Err -> error = r.error.serverMessage.orEmpty().ifBlank { "浏览记录加载失败" }
                }
                loading = false
            }
            AdminTab.Register -> if (isAdmin) {
                loading = true
                when (val r = container.admin.registerLinks()) {
                    is ApiResult.Ok -> links = r.value
                    is ApiResult.Err -> error = r.error.serverMessage.orEmpty().ifBlank { "注册链接加载失败" }
                }
                loading = false
            }
            else -> Unit
        }
    }

    // 成员/组织/注册/浏览/审计的交互状态
    var actionMember by remember { mutableStateOf<WeUser?>(null) }
    var createMemberOpen by remember { mutableStateOf(false) }
    var createdCredential by remember { mutableStateOf<CreatedAdminUser?>(null) }
    var editDept by remember { mutableStateOf<WeDepartment?>(null) }
    var createDeptOpen by remember { mutableStateOf(false) }
    var deleteDept by remember { mutableStateOf<WeDepartment?>(null) }
    var confirmApproveAll by remember { mutableStateOf(false) }
    var memberQuery by org.wepo2021.office.designsystem.material.rememberPageState("admin-member-query") { "" }
    var deptQuery by org.wepo2021.office.designsystem.material.rememberPageState("admin-dept-query") { "" }
    var viewQuery by org.wepo2021.office.designsystem.material.rememberPageState("admin-view-query") { "" }
    var viewType by org.wepo2021.office.designsystem.material.rememberPageState("admin-view-type") { "" }
    var viewUserId by remember { mutableStateOf("") }
    var viewUserPicker by remember { mutableStateOf(false) }
    var auditQuery by remember { mutableStateOf("") }
    var linkName by remember { mutableStateOf("") }
    var linkDept by remember { mutableStateOf("") }
    var linkTitle by remember { mutableStateOf("") }
    var linkHours by remember { mutableIntStateOf(24) }
    var linkUses by remember { mutableIntStateOf(1) }
    var linkBusy by remember { mutableStateOf(false) }
    var freezeTarget by remember { mutableStateOf<WeUser?>(null) }
    var roleTarget by remember { mutableStateOf<Pair<WeUser, String>?>(null) }
    var quotaTarget by remember { mutableStateOf<WeUser?>(null) }
    var profileTarget by remember { mutableStateOf<WeUser?>(null) }

    val filteredMembers = remember(members, memberQuery) {
        val q = memberQuery.trim()
        if (q.isBlank()) members else members.filter {
            it.name.contains(q, true) || it.title.orEmpty().contains(q, true) ||
                it.employeeNo.orEmpty().contains(q, true) || it.deptName.orEmpty().contains(q, true)
        }
    }
    val deptById = remember(departments) { departments.associateBy { it.id } }
    val userById = remember(members) { members.associateBy { it.id } }

    fun toastError(message: String?) {
        WeToast.error(message.orEmpty().ifBlank { if (zh) "操作失败，请稍后重试" else "Operation failed" })
    }

    fun exportCsv(path: String, query: Map<String, String>, name: String) {
        scope.launch {
            val file = java.io.File(context.cacheDir, "admin-export-$name.csv")
            val ok = container.admin.downloadCsv(path, query, file)
            if (ok) {
                val shared = WeMediaFiles.shareFile(context, file, "text/csv", "wepo-$name.csv")
                if (shared) WeToast.success(if (zh) "已导出并打开分享" else "Exported")
                else WeToast.success(if (zh) "已导出到缓存" else "Exported")
            } else {
                WeToast.error(if (zh) "导出失败，请稍后重试" else "Export failed")
            }
        }
    }

    fun copy(text: String) {
        clipboard.setText(AnnotatedString(text))
        WeToast.success(if (zh) "已复制" else "Copied")
    }

    WeScreen(
        header = {
            WeHeader(
                title = if (zh) "管理后台" else "Admin Console",
                meta = "${me.roleLabelZh} · " + if (isAdmin) "ADMIN" else "EXECUTIVE",
                onBack = onBack,
                actions = {
                    Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                        org.wepo2021.office.designsystem.material.WeIconButton(
                            label = if (zh) "刷新" else "Refresh",
                            onClick = { refreshKey++ },
                        ) {
                            WeIcon(WeIcons.Refresh, contentDescription = null, size = 19.dp, tint = colors.headerInk)
                        }
                    }
                },
            )
        },
    ) {
        Column(Modifier.fillMaxSize().padding(horizontal = 14.dp)) {
            Spacer(Modifier.height(8.dp))
            WeSegmented(
                options = tabs.map { if (zh) it.zh else it.en },
                selectedIndex = tabs.indexOf(tab).coerceAtLeast(0),
                onSelect = { tab = tabs[it] },
                fillWidth = true,
            )
            Spacer(Modifier.height(8.dp))
            if (error != null) {
                WeText(
                    text = error.orEmpty(),
                    style = WeTheme.type.caption1,
                    color = colors.danger,
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp),
                )
            }
            Box(Modifier.weight(1f).fillMaxWidth()) {
                when (tab) {
                    AdminTab.Overview -> AdminOverview(
                        me = me,
                        isAdmin = isAdmin,
                        stats = if (stats.users > 0) stats.copy(audit = auditPage.total) else derivedStats,
                        members = members,
                        departments = departments,
                        pendingApprovals = bootstrap.approvals.filter { it.status == "pending" },
                        auditLogs = auditPage.logs.take(6),
                        userById = userById,
                        onOpenApproval = onOpenApproval,
                        onApproveAll = { confirmApproveAll = true },
                        onOpenMembers = { tab = AdminTab.Members },
                        onOpenOrg = { tab = AdminTab.Org },
                    )
                    AdminTab.Members -> AdminMembers(
                        members = filteredMembers,
                        total = members.size,
                        query = memberQuery,
                        onQuery = { memberQuery = it },
                        isAdmin = isAdmin,
                        deptById = deptById,
                        onCreate = { createMemberOpen = true },
                        onMember = { actionMember = it },
                    )
                    AdminTab.Location -> if (isAdmin) {
                        RemoteLocationPanel(
                            container = container,
                            members = members,
                            zh = zh,
                            refreshKey = refreshKey,
                        )
                    }
                    AdminTab.Release -> if (isAdmin) {
                        ReleasePolicyPanel(
                            container = container,
                            members = members,
                            zh = zh,
                            refreshKey = refreshKey,
                        )
                    }
                    AdminTab.Org -> AdminOrg(
                        departments = departments,
                        members = members,
                        query = deptQuery,
                        onQuery = { deptQuery = it },
                        isAdmin = isAdmin,
                        userById = userById,
                        onCreate = { createDeptOpen = true },
                        onEdit = { editDept = it },
                        onDelete = { deleteDept = it },
                    )
                    AdminTab.Register -> AdminRegister(
                        isAdmin = isAdmin,
                        departments = departments,
                        name = linkName,
                        onName = { linkName = it },
                        dept = linkDept,
                        onDept = { linkDept = it },
                        title = linkTitle,
                        onTitle = { linkTitle = it },
                        hours = linkHours,
                        onHours = { linkHours = it },
                        uses = linkUses,
                        onUses = { linkUses = it },
                        busy = linkBusy,
                        links = links,
                        onCreate = {
                            if (linkBusy) return@AdminRegister
                            linkBusy = true
                            scope.launch {
                                when (val r = container.admin.createRegisterLink(linkName, linkDept, linkTitle, linkHours, linkUses)) {
                                    is ApiResult.Ok -> {
                                        links = listOf(r.value) + links
                                        clipboard.setText(AnnotatedString(r.value.url))
                                        WeToast.success(if (zh) "注册链接已生成并复制" else "Invite link created")
                                    }
                                    is ApiResult.Err -> toastError(r.error.serverMessage)
                                }
                                linkBusy = false
                            }
                        },
                        onCopy = ::copy,
                        onRevoke = { link ->
                            scope.launch {
                                when (val r = container.admin.revokeRegisterLink(link.id)) {
                                    is ApiResult.Ok -> {
                                        links = links.map { if (it.id == link.id) r.value else it }
                                        WeToast.success(if (zh) "已撤销链接" else "Link revoked")
                                    }
                                    is ApiResult.Err -> toastError(r.error.serverMessage)
                                }
                            }
                        },
                    )
                    AdminTab.Views -> AdminViews(
                        page = viewPage,
                        loading = loading,
                        query = viewQuery,
                        onQuery = { viewQuery = it },
                        type = viewType,
                        onType = { viewType = it },
                        userId = viewUserId,
                        userName = userById[viewUserId]?.name.orEmpty(),
                        onPickUser = { viewUserPicker = true },
                        onSearch = {
                            scope.launch {
                                loading = true
                                when (val r = container.admin.views(viewQuery, viewType, viewUserId)) {
                                    is ApiResult.Ok -> viewPage = r.value
                                    is ApiResult.Err -> toastError(r.error.serverMessage)
                                }
                                loading = false
                            }
                        },
                        onExport = {
                            exportCsv(
                                "/api/admin/views/export",
                                buildMap {
                                    if (viewQuery.isNotBlank()) put("q", viewQuery)
                                    if (viewType.isNotBlank()) put("type", viewType)
                                    if (viewUserId.isNotBlank()) put("userId", viewUserId)
                                },
                                "views",
                            )
                        },
                        onOpenMedia = onOpenMedia,
                        onCopy = ::copy,
                    )
                    AdminTab.Audit -> AdminAudit(
                        page = auditPage,
                        loading = loading,
                        query = auditQuery,
                        onQuery = { auditQuery = it },
                        userById = userById,
                        onSearch = {
                            scope.launch {
                                loading = true
                                when (val r = container.admin.audit(auditQuery)) {
                                    is ApiResult.Ok -> auditPage = r.value
                                    is ApiResult.Err -> toastError(r.error.serverMessage)
                                }
                                loading = false
                            }
                        },
                        onExport = { exportCsv("/api/admin/audit/export", buildMap { if (auditQuery.isNotBlank()) put("q", auditQuery) }, "audit") },
                        onOpenUser = onOpenUser,
                    )
                }
            }
        }
    }

    actionMember?.let { member ->
        MemberActionSheet(
            member = member,
            isAdmin = isAdmin,
            departments = departments,
            onDismiss = { actionMember = null },
            onRole = { role ->
                actionMember = null
                if (role == "admin" || role == "exec") roleTarget = member to role
                else scope.launch {
                    when (val r = container.admin.updateUserRole(member.id, role)) {
                        is ApiResult.Ok -> WeToast.success(if (zh) "权限已更新" else "Role updated")
                        is ApiResult.Err -> toastError(r.error.serverMessage)
                    }
                }
            },
            onToggleFreeze = {
                actionMember = null
                if (member.isFrozen) {
                    scope.launch {
                        when (val r = container.admin.updateUserStatus(member.id, frozen = false)) {
                            is ApiResult.Ok -> WeToast.success(if (zh) "已恢复在职" else "Account restored")
                            is ApiResult.Err -> toastError(r.error.serverMessage)
                        }
                    }
                } else {
                    freezeTarget = member
                }
            },
            onQuota = { actionMember = null; quotaTarget = member },
            onProfile = { actionMember = null; profileTarget = member },
        )
    }

    if (createMemberOpen) {
        CreateMemberSheet(
            departments = departments,
            onDismiss = { createMemberOpen = false },
            onSubmit = { name, title, deptId, role ->
                scope.launch {
                    when (val r = container.admin.createUser(name, title, deptId, role)) {
                        is ApiResult.Ok -> {
                            createMemberOpen = false
                            createdCredential = r.value
                        }
                        is ApiResult.Err -> toastError(r.error.serverMessage)
                    }
                }
            },
        )
    }
    createdCredential?.let { created ->
        WeDialog(
            title = if (zh) "成员已开通" else "Member created",
            message = if (zh) {
                "姓名：${created.user.name}\n账号：${created.username}\n初始密码：${created.initialPassword}\n\n请将账号与初始密码安全地发送给成员，首次登录后需修改密码。"
            } else {
                "Name: ${created.user.name}\nUsername: ${created.username}\nInitial password: ${created.initialPassword}"
            },
            confirmText = if (zh) "复制凭据" else "Copy",
            dismissText = if (zh) "关闭" else "Close",
            onConfirm = {
                copy("${created.user.name}\n${created.username}\n${created.initialPassword}")
                createdCredential = null
            },
            onDismiss = { createdCredential = null },
        )
    }

    if (createDeptOpen || editDept != null) {
        DepartmentEditSheet(
            department = editDept,
            members = members,
            onDismiss = { createDeptOpen = false; editDept = null },
            onSave = { name, leaderId ->
                scope.launch {
                    val r = if (editDept == null) {
                        container.admin.createDepartment(name, leaderId)
                    } else {
                        container.admin.updateDepartment(editDept!!.id, name, leaderId)
                    }
                    when (r) {
                        is ApiResult.Ok -> {
                            createDeptOpen = false
                            editDept = null
                            WeToast.success(if (zh) "部门已保存" else "Department saved")
                        }
                        is ApiResult.Err -> toastError(r.error.serverMessage)
                    }
                }
            },
        )
    }
    deleteDept?.let { dept ->
        WeDialog(
            title = if (zh) "删除部门「${dept.name}」？" else "Delete ${dept.name}?",
            message = if (zh) "仅当部门下没有成员时才能删除，删除后不可恢复。" else "Only empty departments can be deleted.",
            confirmText = if (zh) "删除" else "Delete",
            destructive = true,
            onConfirm = {
                scope.launch {
                    when (val r = container.admin.deleteDepartment(dept.id)) {
                        is ApiResult.Ok -> WeToast.success(if (zh) "部门已删除" else "Department deleted")
                        is ApiResult.Err -> toastError(r.error.serverMessage)
                    }
                }
                deleteDept = null
            },
            onDismiss = { deleteDept = null },
        )
    }
    confirmApproveAll.takeIf { it }?.let {
        WeDialog(
            title = if (zh) "一键通过所有待办？" else "Approve all pending?",
            message = if (zh) "将自动通过全部待审批与未归档公文，并写入审计日志。该操作影响范围很大，请确认。" else "This will approve every pending approval and archive all documents.",
            confirmText = if (zh) "确认执行" else "Confirm",
            destructive = true,
            onConfirm = {
                confirmApproveAll = false
                scope.launch {
                    when (val r = container.admin.approveAllPending()) {
                        is ApiResult.Ok -> WeToast.success(
                            if (zh) "已通过 ${r.value.first} 个节点、归档 ${r.value.second} 个公文"
                            else "Approved ${r.value.first}, archived ${r.value.second}",
                        )
                        is ApiResult.Err -> toastError(r.error.serverMessage)
                    }
                }
            },
            onDismiss = { confirmApproveAll = false },
        )
    }
    roleTarget?.let { (member, role) ->
        WeDialog(
            title = if (zh) "将 ${member.name} 设为${roleLabel(role, true)}？" else "Set role for ${member.name}?",
            message = if (zh) {
                if (role == "admin") "管理员可管理成员、部门、注册链接与客户端版本，请确认授权范围。"
                else "高管可访问管理后台、审计日志与全部审批和公文。"
            } else "This grants elevated permissions across the organization.",
            confirmText = if (zh) "确认授权" else "Confirm",
            onConfirm = {
                roleTarget = null
                scope.launch {
                    when (val r = container.admin.updateUserRole(member.id, role)) {
                        is ApiResult.Ok -> WeToast.success(if (zh) "权限已更新" else "Role updated")
                        is ApiResult.Err -> toastError(r.error.serverMessage)
                    }
                }
            },
            onDismiss = { roleTarget = null },
        )
    }
    freezeTarget?.let { member ->
        FreezeMemberDialog(
            member = member,
            onDismiss = { freezeTarget = null },
            onSubmit = { reason, until, dept ->
                freezeTarget = null
                scope.launch {
                    when (val r = container.admin.updateUserStatus(member.id, true, reason, until, dept)) {
                        is ApiResult.Ok -> WeToast.success(if (zh) "成员已冻结" else "Member frozen")
                        is ApiResult.Err -> toastError(r.error.serverMessage)
                    }
                }
            },
        )
    }
    quotaTarget?.let { member ->
        QuotaDialog(
            member = member,
            onDismiss = { quotaTarget = null },
            onSubmit = { gib ->
                quotaTarget = null
                scope.launch {
                    when (val r = container.admin.updateUserStorage(member.id, gib * 1024L * 1024L * 1024L)) {
                        is ApiResult.Ok -> WeToast.success(if (zh) "存储上限已更新" else "Quota updated")
                        is ApiResult.Err -> toastError(r.error.serverMessage)
                    }
                }
            },
        )
    }
    profileTarget?.let { member ->
        MemberProfileDialog(
            member = member,
            departments = departments,
            onDismiss = { profileTarget = null },
            onSubmit = { title, deptId ->
                profileTarget = null
                scope.launch {
                    when (val r = container.admin.updateUserProfile(member.id, title, deptId)) {
                        is ApiResult.Ok -> WeToast.success(if (zh) "资料已更新" else "Profile updated")
                        is ApiResult.Err -> toastError(r.error.serverMessage)
                    }
                }
            },
        )
    }
    if (viewUserPicker) {
        UserPickerSheet(
            members = members,
            title = if (zh) "筛选成员" else "Filter member",
            onDismiss = { viewUserPicker = false },
            onPick = { user ->
                viewUserId = user?.id.orEmpty()
                viewUserPicker = false
            },
        )
    }
}

/* ------------------------------ 概览 ------------------------------ */

@Composable
private fun AdminOverview(
    me: WeUser,
    isAdmin: Boolean,
    stats: AdminStats,
    members: List<WeUser>,
    departments: List<WeDepartment>,
    pendingApprovals: List<org.wepo2021.office.core.model.WeApproval>,
    auditLogs: List<AdminAuditLog>,
    userById: Map<String, WeUser>,
    onOpenApproval: (String) -> Unit,
    onApproveAll: () -> Unit,
    onOpenMembers: () -> Unit,
    onOpenOrg: () -> Unit,
) {
    val zh = LocalStrings.current === ZhStrings
    val colors = WeTheme.colors
    val deptStats = remember(departments, members) {
        departments.map { dept -> dept to members.count { it.deptId == dept.id } }
            .sortedByDescending { it.second }
    }
    val maxDept = deptStats.maxOfOrNull { it.second }?.coerceAtLeast(1) ?: 1

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 110.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Box(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(WeRadius.r16))
                    .background(
                        Brush.linearGradient(
                            listOf(colors.header, colors.header.copy(alpha = 0.82f), colors.canvas),
                        ),
                    )
                    .padding(16.dp),
            ) {
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            Modifier.size(40.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.14f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            WeIcon(WeIcons.Shield, contentDescription = null, size = 20.dp, tint = colors.sand)
                        }
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            WeText(
                                text = if (isAdmin) "最高管理权限" else "管理层只读视角",
                                style = WeTheme.type.headline,
                                color = colors.headerInk,
                            )
                            WeText(
                                text = if (zh) "${me.name} · ${me.roleLabelZh} · 所有管理操作写入审计日志" else "${me.name} · ${me.roleLabelEn}",
                                style = WeTheme.type.caption1,
                                color = colors.headerInk.copy(alpha = 0.72f),
                            )
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AdminMiniStat("${stats.users}", if (zh) "成员" else "Members", Modifier.weight(1f))
                        AdminMiniStat("${stats.online}", if (zh) "在线" else "Online", Modifier.weight(1f))
                        AdminMiniStat("${stats.departments}", if (zh) "部门" else "Depts", Modifier.weight(1f))
                    }
                }
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AdminMetricCard("${stats.pendingApprovals + stats.pendingDocuments}", if (zh) "待处理事项" else "Pending", Modifier.weight(1f))
                AdminMetricCard(sizeLabel(stats.storage), if (zh) "存储占用" else "Storage", Modifier.weight(1f))
                AdminMetricCard("${stats.views}", if (zh) "浏览记录" else "Views", Modifier.weight(1f))
            }
        }
        if (isAdmin) {
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    WeButton(
                        text = if (zh) "一键通过待办" else "Approve all",
                        onClick = onApproveAll,
                        variant = WeButtonVariant.Secondary,
                        modifier = Modifier.weight(1f),
                    )
                    WeButton(
                        text = if (zh) "新增成员" else "New member",
                        onClick = onOpenMembers,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
        item {
            WeSectionLabel(
                text = if (zh) "部门人员分布" else "Departments",
                trailing = "${departments.size}",
                onTrailingClick = onOpenOrg,
            )
        }
        item {
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(WeRadius.r12))
                    .background(colors.surface)
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(9.dp),
            ) {
                deptStats.take(6).forEach { (dept, count) ->
                    Column {
                        Row {
                            WeText(dept.name, style = WeTheme.type.caption1, color = colors.ink, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            WeText("$count", style = WeTheme.type.caption2, color = colors.ink3)
                        }
                        Spacer(Modifier.height(4.dp))
                        Box(
                            Modifier.fillMaxWidth().height(5.dp).clip(CircleShape).background(colors.surfaceSunken),
                        ) {
                            Box(
                                Modifier
                                    .fillMaxWidth((count.toFloat() / maxDept).coerceIn(0.02f, 1f))
                                    .fillMaxHeight()
                                    .clip(CircleShape)
                                    .background(if (dept.id == me.deptId) colors.accent else colors.header),
                            )
                        }
                    }
                }
            }
        }
        item {
            WeSectionLabel(text = if (zh) "待处理审批" else "Pending approvals", trailing = "${pendingApprovals.size}")
        }
        if (pendingApprovals.isEmpty()) {
            item { WeText(if (zh) "暂无待处理审批" else "No pending approvals", style = WeTheme.type.caption1, color = colors.ink3, modifier = Modifier.padding(8.dp)) }
        } else {
            items(pendingApprovals.take(5), key = { it.id }) { approval ->
                WeListRow(
                    title = approval.title.ifBlank { if (zh) "审批" else "Approval" },
                    subtitle = "${approval.applicantName.ifBlank { userById[approval.applicantId]?.name ?: approval.applicantId }} · ${TimeFormat.full(approval.createdAt)}",
                    leading = {
                        Box(
                            Modifier.size(30.dp).clip(CircleShape).background(colors.accentSoft),
                            contentAlignment = Alignment.Center,
                        ) { WeText(approval.type.take(1), style = WeTheme.type.caption1, color = colors.ink) }
                    },
                    showChevron = true,
                    onClick = { onOpenApproval(approval.id) },
                )
            }
        }
        item { WeSectionLabel(text = if (zh) "最近操作" else "Recent audit") }
        if (auditLogs.isEmpty()) {
            item { WeText(if (zh) "暂无审计记录" else "No audit logs", style = WeTheme.type.caption1, color = colors.ink3, modifier = Modifier.padding(8.dp)) }
        } else {
            items(auditLogs, key = { it.id }) { log ->
                WeListRow(
                    title = log.action,
                    subtitle = "${userById[log.userId]?.name ?: log.userId} · ${log.target}",
                    meta = log.ip,
                )
            }
        }
    }
}

@Composable
private fun AdminMiniStat(value: String, label: String, modifier: Modifier = Modifier) {
    val colors = WeTheme.colors
    Column(
        modifier
            .clip(RoundedCornerShape(WeRadius.r10))
            .background(Color.White.copy(alpha = 0.10f))
            .padding(10.dp),
    ) {
        WeText(value, style = WeTheme.type.title3, color = colors.headerInk)
        WeText(label, style = WeTheme.type.caption2, color = colors.headerInk.copy(alpha = 0.62f))
    }
}

@Composable
private fun AdminMetricCard(value: String, label: String, modifier: Modifier = Modifier) {
    val colors = WeTheme.colors
    Column(
        modifier
            .clip(RoundedCornerShape(WeRadius.r12))
            .background(colors.surface)
            .padding(12.dp),
    ) {
        WeText(value, style = WeTheme.type.title3, color = colors.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.height(2.dp))
        WeText(label, style = WeTheme.type.caption2, color = colors.ink3)
    }
}

/* ------------------------------ 成员 ------------------------------ */

@Composable
private fun AdminMembers(
    members: List<WeUser>,
    total: Int,
    query: String,
    onQuery: (String) -> Unit,
    isAdmin: Boolean,
    deptById: Map<String, WeDepartment>,
    onCreate: () -> Unit,
    onMember: (WeUser) -> Unit,
) {
    val zh = LocalStrings.current === ZhStrings
    val colors = WeTheme.colors
    Column(Modifier.fillMaxSize()) {
        WeTextField(
            value = query,
            onValueChange = onQuery,
            placeholder = if (zh) "搜索姓名、职位、工号或部门" else "Search name, title, ID or department",
            leading = { WeIcon(WeIcons.Search, contentDescription = null, size = 16.dp, tint = colors.ink3) },
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            WeText("${members.size} / $total", style = WeTheme.type.caption2, color = colors.ink3, modifier = Modifier.weight(1f))
            if (isAdmin) {
                WeButton(text = if (zh) "新增成员" else "New member", onClick = onCreate, variant = WeButtonVariant.Secondary)
            }
        }
        Spacer(Modifier.height(6.dp))
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(bottom = 110.dp)) {
            items(members, key = { it.id }) { user ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(vertical = 3.dp)
                        .clip(RoundedCornerShape(WeRadius.r10))
                        .background(colors.surface)
                        .pressable(onClick = { onMember(user) })
                        .padding(horizontal = 10.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    WeAvatar(name = user.name, size = 38.dp, url = user.avatarUrl, online = user.online)
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            WeText(user.name, style = WeTheme.type.callout, color = colors.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Spacer(Modifier.width(6.dp))
                            RoleTag(user.role)
                        }
                        WeText(
                            "${deptById[user.deptId]?.name ?: user.deptName.orEmpty()} · ${user.title.orEmpty()}",
                            style = WeTheme.type.caption2,
                            color = colors.ink3,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        StatusTag(user)
                        WeText(user.employeeNo.orEmpty(), style = WeTheme.type.caption2, color = colors.ink3)
                    }
                }
            }
        }
    }
}

@Composable
private fun RoleTag(role: String) {
    val zh = LocalStrings.current === ZhStrings
    val tint = roleTint(role)
    WeText(
        text = roleLabel(role, zh),
        style = WeTheme.type.caption2.copy(fontWeight = FontWeight.SemiBold),
        color = tint,
        modifier = Modifier
            .clip(RoundedCornerShape(WeRadius.r8))
            .background(tint.copy(alpha = 0.10f))
            .padding(horizontal = 6.dp, vertical = 2.dp),
    )
}

@Composable
private fun StatusTag(user: WeUser) {
    val zh = LocalStrings.current === ZhStrings
    val frozen = user.isFrozen
    WeText(
        text = if (frozen) (if (zh) "冻结" else "Frozen") else (if (zh) "在职" else "Active"),
        style = WeTheme.type.caption2,
        color = if (frozen) WeTheme.colors.danger else WeTheme.colors.accent,
    )
}

@Composable
private fun MemberActionSheet(
    member: WeUser,
    isAdmin: Boolean,
    departments: List<WeDepartment>,
    onDismiss: () -> Unit,
    onRole: (String) -> Unit,
    onToggleFreeze: () -> Unit,
    onQuota: () -> Unit,
    onProfile: () -> Unit,
) {
    val zh = LocalStrings.current === ZhStrings
    val colors = WeTheme.colors
    WeSheet(
        onDismiss = onDismiss,
        title = member.name,
        subtitle = "${member.roleLabelZh} · ${member.deptName.orEmpty()} · ${member.title.orEmpty()}",
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                InfoPill(if (zh) "工号" else "ID", member.employeeNo.orEmpty().ifBlank { "—" }, Modifier.weight(1f))
                InfoPill(if (zh) "入职" else "Joined", member.joinDate.orEmpty().ifBlank { "—" }, Modifier.weight(1f))
            }
            InfoPill(
                if (zh) "存储用量 / 上限" else "Storage",
                "${sizeLabel(member.storageUsed ?: 0L)} / ${if ((member.storageQuota ?: 0L) <= 0L) (if (zh) "不限" else "Unlimited") else sizeLabel(member.storageQuota ?: 0L)}",
                Modifier.fillMaxWidth(),
            )
            if (!isAdmin) {
                WeText(
                    if (zh) "高管可查看成员信息与审计记录；成员、部门与权限修改需要管理员权限。" else "Executives can view members and audits; only administrators can modify.",
                    style = WeTheme.type.caption2,
                    color = colors.ink3,
                )
                return@WeSheet
            }
            WeSectionLabel(text = if (zh) "角色权限" else "Role")
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                ROLE_OPTIONS.forEach { (key, label) ->
                    val active = member.role == key
                    WeText(
                        text = label,
                        style = WeTheme.type.caption1.copy(fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal),
                        color = if (active) colors.accentInk else colors.ink2,
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(WeRadius.r10))
                            .background(if (active) colors.accent else colors.surfaceSunken)
                            .pressable(onClick = { if (!active) onRole(key) })
                            .padding(vertical = 9.dp),
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    )
                }
            }
            WeListRow(
                title = if (member.isFrozen) (if (zh) "恢复在职" else "Restore account") else (if (zh) "冻结账号" else "Freeze account"),
                subtitle = if (member.isFrozen) member.freezeReason.orEmpty() else (if (zh) "冻结后成员仍可登录，但所有界面显示封禁提示" else "Member sees a blocking notice"),
                onClick = onToggleFreeze,
            )
            WeListRow(title = if (zh) "修改存储上限" else "Storage quota", subtitle = if (zh) "设置个人云盘上限（GiB）" else "Personal drive limit", onClick = onQuota)
            WeListRow(title = if (zh) "修改职位与部门" else "Title & department", subtitle = "${member.title.orEmpty()} · ${member.deptName.orEmpty()}", onClick = onProfile)
        }
    }
}

@Composable
private fun InfoPill(label: String, value: String, modifier: Modifier = Modifier) {
    val colors = WeTheme.colors
    Column(
        modifier
            .clip(RoundedCornerShape(WeRadius.r10))
            .background(colors.surfaceSunken.copy(alpha = 0.55f))
            .padding(10.dp),
    ) {
        WeText(label, style = WeTheme.type.caption2, color = colors.ink3)
        WeText(value, style = WeTheme.type.callout, color = colors.ink)
    }
}

@Composable
internal fun CreateMemberSheet(
    departments: List<WeDepartment>,
    onDismiss: () -> Unit,
    onSubmit: (name: String, title: String, deptId: String, role: String) -> Unit,
) {
    val zh = LocalStrings.current === ZhStrings
    var name by remember { mutableStateOf("") }
    var title by remember { mutableStateOf("新成员") }
    var deptId by remember { mutableStateOf(departments.firstOrNull()?.id.orEmpty()) }
    var role by remember { mutableStateOf("employee") }
    WeSheet(onDismiss = onDismiss, title = if (zh) "新增成员" else "New member", subtitle = if (zh) "创建账号并生成一次性初始密码" else "Create account and initial password") {
        WeTextField(value = name, onValueChange = { name = it }, placeholder = if (zh) "姓名" else "Name", label = if (zh) "姓名" else "Name", modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(8.dp))
        WeTextField(value = title, onValueChange = { title = it }, placeholder = if (zh) "职位" else "Title", label = if (zh) "职位" else "Title", modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(8.dp))
        WeText(if (zh) "部门" else "Department", style = WeTheme.type.caption2, color = WeTheme.colors.ink3)
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            departments.chunked(2).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    row.forEach { dept ->
                        val active = deptId == dept.id
                        WeText(
                            dept.name,
                            style = WeTheme.type.caption1,
                            color = if (active) WeTheme.colors.accentInk else WeTheme.colors.ink2,
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(WeRadius.r10))
                                .background(if (active) WeTheme.colors.accent else WeTheme.colors.surfaceSunken)
                                .pressable(onClick = { deptId = dept.id })
                                .padding(vertical = 8.dp, horizontal = 8.dp),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (row.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        WeText(if (zh) "角色" else "Role", style = WeTheme.type.caption2, color = WeTheme.colors.ink3)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            ROLE_OPTIONS.forEach { (key, label) ->
                val active = role == key
                WeText(
                    label,
                    style = WeTheme.type.caption1,
                    color = if (active) WeTheme.colors.accentInk else WeTheme.colors.ink2,
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(WeRadius.r10))
                        .background(if (active) WeTheme.colors.accent else WeTheme.colors.surfaceSunken)
                        .pressable(onClick = { role = key })
                        .padding(vertical = 9.dp),
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                )
            }
        }
        Spacer(Modifier.height(12.dp))
        WeButton(text = if (zh) "开通账号" else "Create", onClick = { if (name.isNotBlank()) onSubmit(name.trim(), title.trim(), deptId, role) }, modifier = Modifier.fillMaxWidth(), enabled = name.isNotBlank())
    }
}

@Composable
private fun FreezeMemberDialog(
    member: WeUser,
    onDismiss: () -> Unit,
    onSubmit: (reason: String, until: String, dept: String) -> Unit,
) {
    val zh = LocalStrings.current === ZhStrings
    var reason by remember { mutableStateOf(member.freezeReason.orEmpty()) }
    var until by remember { mutableStateOf("") }
    var dept by remember { mutableStateOf("纪律检查部") }
    WeDialog(
        title = if (zh) "冻结 ${member.name}" else "Freeze ${member.name}",
        message = if (zh) "冻结后成员仍可登录，但所有界面显示封禁提示；原因会实时推送。" else null,
        confirmText = if (zh) "确认冻结" else "Freeze",
        destructive = true,
        onConfirm = { if (reason.isNotBlank()) onSubmit(reason.trim(), until.trim(), dept.trim()) },
        onDismiss = onDismiss,
    ) {
        WeTextField(value = reason, onValueChange = { reason = it }, placeholder = if (zh) "冻结原因（必填）" else "Reason", label = if (zh) "冻结原因" else "Reason", modifier = Modifier.fillMaxWidth(), maxLength = 200)
        Spacer(Modifier.height(8.dp))
        WeTextField(value = dept, onValueChange = { dept = it }, placeholder = if (zh) "处理部门" else "Department", label = if (zh) "处理部门" else "Department", modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(8.dp))
        WeTextField(value = until, onValueChange = { until = it }, placeholder = "yyyy-MM-dd", label = if (zh) "解封日期（可选）" else "Unfreeze date", modifier = Modifier.fillMaxWidth())
    }
}

@Composable
private fun QuotaDialog(
    member: WeUser,
    onDismiss: () -> Unit,
    onSubmit: (gib: Long) -> Unit,
) {
    val zh = LocalStrings.current === ZhStrings
    var value by remember { mutableStateOf((((member.storageQuota ?: 0L) / 1024L / 1024L / 1024L).toString())) }
    WeDialog(
        title = if (zh) "存储上限" else "Storage quota",
        message = if (zh) "输入 ${member.name} 的个人云盘上限（GiB），0 表示不可上传；管理员与高管不受限制。" else null,
        confirmText = if (zh) "保存" else "Save",
        onConfirm = { value.toLongOrNull()?.takeIf { it >= 0 }?.let(onSubmit) },
        onDismiss = onDismiss,
    ) {
        WeTextField(
            value = value,
            onValueChange = { value = it.filter(Char::isDigit) },
            placeholder = "20",
            label = "GiB",
            keyboardType = KeyboardType.Number,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun MemberProfileDialog(
    member: WeUser,
    departments: List<WeDepartment>,
    onDismiss: () -> Unit,
    onSubmit: (title: String, deptId: String) -> Unit,
) {
    val zh = LocalStrings.current === ZhStrings
    var title by remember { mutableStateOf(member.title.orEmpty()) }
    var deptId by remember { mutableStateOf(member.deptId.orEmpty()) }
    WeDialog(
        title = if (zh) "修改资料" else "Edit profile",
        message = member.name,
        confirmText = if (zh) "保存" else "Save",
        onConfirm = { onSubmit(title.trim(), deptId) },
        onDismiss = onDismiss,
    ) {
        WeTextField(value = title, onValueChange = { title = it }, placeholder = if (zh) "职位" else "Title", label = if (zh) "职位" else "Title", modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(8.dp))
        WeText(if (zh) "部门" else "Department", style = WeTheme.type.caption2, color = WeTheme.colors.ink3)
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            departments.chunked(2).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    row.forEach { dept ->
                        val active = dept.id == deptId
                        WeText(
                            dept.name,
                            style = WeTheme.type.caption1,
                            color = if (active) WeTheme.colors.accentInk else WeTheme.colors.ink2,
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(WeRadius.r10))
                                .background(if (active) WeTheme.colors.accent else WeTheme.colors.surfaceSunken)
                                .pressable(onClick = { deptId = dept.id })
                                .padding(vertical = 8.dp, horizontal = 8.dp),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (row.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}

/* ------------------------------ 组织 ------------------------------ */

@Composable
private fun AdminOrg(
    departments: List<WeDepartment>,
    members: List<WeUser>,
    query: String,
    onQuery: (String) -> Unit,
    isAdmin: Boolean,
    userById: Map<String, WeUser>,
    onCreate: () -> Unit,
    onEdit: (WeDepartment) -> Unit,
    onDelete: (WeDepartment) -> Unit,
) {
    val zh = LocalStrings.current === ZhStrings
    val colors = WeTheme.colors
    val filtered = remember(departments, query, members) {
        val q = query.trim()
        if (q.isBlank()) departments else departments.filter { dept ->
            dept.name.contains(q, true) || (userById[dept.leaderId]?.name.orEmpty()).contains(q, true)
        }
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 110.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                WeTextField(
                    value = query,
                    onValueChange = onQuery,
                    placeholder = if (zh) "搜索部门或负责人" else "Search department or leader",
                    leading = { WeIcon(WeIcons.Search, contentDescription = null, size = 16.dp, tint = colors.ink3) },
                    modifier = Modifier.weight(1f),
                )
                if (isAdmin) {
                    Spacer(Modifier.width(8.dp))
                    WeButton(if (zh) "新增" else "New", onCreate, variant = WeButtonVariant.Secondary)
                }
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AdminMetricCard("${members.size}", if (zh) "成员总数" else "Members", Modifier.weight(1f))
                AdminMetricCard("${members.count { it.online }}", if (zh) "在线" else "Online", Modifier.weight(1f))
                AdminMetricCard("${departments.size}", if (zh) "部门" else "Departments", Modifier.weight(1f))
            }
        }
        item {
            val counts = remember(members) { members.groupingBy { it.role }.eachCount() }
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(WeRadius.r12)).background(colors.surface).padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                WeText(if (zh) "角色分布" else "Role distribution", style = WeTheme.type.callout, color = colors.ink)
                ROLE_OPTIONS.forEach { (key, label) ->
                    Row {
                        WeText(label, style = WeTheme.type.caption1, color = colors.ink2, modifier = Modifier.weight(1f))
                        WeText("${counts[key] ?: 0}", style = WeTheme.type.callout.copy(fontWeight = FontWeight.SemiBold), color = colors.ink)
                    }
                }
            }
        }
        item { WeSectionLabel(text = if (zh) "组织架构" else "Departments", trailing = "${filtered.size}") }
        items(filtered, key = { it.id }) { dept ->
            val leader = userById[dept.leaderId]
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(WeRadius.r12))
                    .background(colors.surface)
                    .padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(36.dp).clip(CircleShape).background(colors.accentSoft), contentAlignment = Alignment.Center) {
                    WeIcon(WeIcons.People, contentDescription = null, size = 17.dp, tint = colors.ink)
                }
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    WeText(dept.name, style = WeTheme.type.callout, color = colors.ink)
                    WeText(
                        (if (zh) "负责人 " else "Leader ") + (leader?.name ?: dept.leaderName ?: (if (zh) "未指定" else "Unassigned")) +
                            " · ${dept.memberCount} ${if (zh) "人" else "members"}",
                        style = WeTheme.type.caption2,
                        color = colors.ink3,
                    )
                }
                if (isAdmin) {
                    WeText(
                        if (zh) "编辑" else "Edit",
                        style = WeTheme.type.caption2,
                        color = colors.accent,
                        modifier = Modifier.clip(RoundedCornerShape(WeRadius.r8)).pressable(onClick = { onEdit(dept) }).padding(6.dp),
                    )
                    WeText(
                        if (zh) "删除" else "Delete",
                        style = WeTheme.type.caption2,
                        color = colors.danger,
                        modifier = Modifier.clip(RoundedCornerShape(WeRadius.r8)).pressable(onClick = { onDelete(dept) }).padding(6.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun DepartmentEditSheet(
    department: WeDepartment?,
    members: List<WeUser>,
    onDismiss: () -> Unit,
    onSave: (name: String, leaderId: String) -> Unit,
) {
    val zh = LocalStrings.current === ZhStrings
    var name by remember { mutableStateOf(department?.name.orEmpty()) }
    var leaderId by remember { mutableStateOf(department?.leaderId.orEmpty()) }
    var leaderQuery by remember { mutableStateOf("") }
    val filtered = remember(members, leaderQuery) {
        val q = leaderQuery.trim()
        if (q.isBlank()) members.take(20) else members.filter { it.name.contains(q, true) || it.title.orEmpty().contains(q, true) }.take(30)
    }
    WeSheet(
        onDismiss = onDismiss,
        title = if (department == null) (if (zh) "新增部门" else "New department") else (if (zh) "编辑部门" else "Edit department"),
        subtitle = if (zh) "部门为独立平行组织，负责人会同步到通讯录与部门群" else null,
    ) {
        WeTextField(value = name, onValueChange = { name = it }, placeholder = if (zh) "部门名称" else "Department name", label = if (zh) "部门名称" else "Name", modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(8.dp))
        WeTextField(
            value = leaderQuery,
            onValueChange = { leaderQuery = it },
            placeholder = if (zh) "搜索负责人" else "Search leader",
            label = if (zh) "负责人" else "Leader",
            modifier = Modifier.fillMaxWidth(),
            leading = { WeIcon(WeIcons.Search, contentDescription = null, size = 15.dp, tint = WeTheme.colors.ink3) },
        )
        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            WeText(
                if (zh) "未指定" else "Unassigned",
                style = WeTheme.type.caption1,
                color = if (leaderId.isBlank()) WeTheme.colors.accentInk else WeTheme.colors.ink2,
                modifier = Modifier
                    .clip(RoundedCornerShape(WeRadius.r10))
                    .background(if (leaderId.isBlank()) WeTheme.colors.accent else WeTheme.colors.surfaceSunken)
                    .pressable(onClick = { leaderId = "" })
                    .padding(horizontal = 10.dp, vertical = 7.dp),
            )
        }
        Spacer(Modifier.height(4.dp))
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            filtered.forEach { user ->
                val active = leaderId == user.id
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(WeRadius.r10))
                        .background(if (active) WeTheme.colors.accentSoft else Color.Transparent)
                        .pressable(onClick = { leaderId = user.id; leaderQuery = user.name })
                        .padding(horizontal = 8.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    WeAvatar(name = user.name, size = 28.dp, url = user.avatarUrl)
                    Spacer(Modifier.width(8.dp))
                    WeText(user.name, style = WeTheme.type.caption1, color = WeTheme.colors.ink, modifier = Modifier.weight(1f))
                    WeText(user.title.orEmpty(), style = WeTheme.type.caption2, color = WeTheme.colors.ink3, maxLines = 1)
                    if (active) {
                        Spacer(Modifier.width(4.dp))
                        WeIcon(WeIcons.Check, contentDescription = null, size = 14.dp, tint = WeTheme.colors.accent)
                    }
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        WeButton(
            text = if (zh) "保存" else "Save",
            onClick = { if (name.isNotBlank()) onSave(name.trim(), leaderId) },
            modifier = Modifier.fillMaxWidth(),
            enabled = name.isNotBlank(),
        )
    }
}

/* ------------------------------ 注册链接 ------------------------------ */

@Composable
private fun AdminRegister(
    isAdmin: Boolean,
    departments: List<WeDepartment>,
    name: String,
    onName: (String) -> Unit,
    dept: String,
    onDept: (String) -> Unit,
    title: String,
    onTitle: (String) -> Unit,
    hours: Int,
    onHours: (Int) -> Unit,
    uses: Int,
    onUses: (Int) -> Unit,
    busy: Boolean,
    links: List<RegisterLink>,
    onCreate: () -> Unit,
    onCopy: (String) -> Unit,
    onRevoke: (RegisterLink) -> Unit,
) {
    val zh = LocalStrings.current === ZhStrings
    val colors = WeTheme.colors
    val deptName = remember(departments, dept) { departments.firstOrNull { it.id == dept }?.name.orEmpty() }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 110.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
        item {
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(WeRadius.r16)).background(colors.surface).padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                WeText(if (zh) "生成注册链接" else "Create invite link", style = WeTheme.type.headline, color = colors.ink)
                WeText(
                    if (zh) "成员通过链接自助注册，默认员工角色；可预设姓名、部门、职位、有效期与人数。"
                    else "Members can self-register with a preset department and role.",
                    style = WeTheme.type.caption2,
                    color = colors.ink3,
                )
                WeTextField(value = name, onValueChange = onName, placeholder = if (zh) "预设姓名（可选）" else "Preset name (optional)", label = if (zh) "预设姓名" else "Name", modifier = Modifier.fillMaxWidth())
                WeTextField(value = title, onValueChange = onTitle, placeholder = if (zh) "职位（可选）" else "Title (optional)", label = if (zh) "职位" else "Title", modifier = Modifier.fillMaxWidth())
                WeText(if (zh) "预设部门" else "Department", style = WeTheme.type.caption2, color = colors.ink3)
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        val active = dept.isBlank()
                        WeText(
                            if (zh) "由成员自选" else "Member chooses",
                            style = WeTheme.type.caption2,
                            color = if (active) colors.accentInk else colors.ink2,
                            modifier = Modifier
                                .clip(RoundedCornerShape(WeRadius.r8))
                                .background(if (active) colors.accent else colors.surfaceSunken)
                                .pressable(onClick = { onDept("") })
                                .padding(horizontal = 9.dp, vertical = 6.dp),
                        )
                    }
                    departments.chunked(2).forEach { row ->
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            row.forEach { d ->
                                val active = dept == d.id
                                WeText(
                                    d.name,
                                    style = WeTheme.type.caption2,
                                    color = if (active) colors.accentInk else colors.ink2,
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(WeRadius.r8))
                                        .background(if (active) colors.accent else colors.surfaceSunken)
                                        .pressable(onClick = { onDept(d.id) })
                                        .padding(horizontal = 8.dp, vertical = 6.dp),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            if (row.size == 1) Spacer(Modifier.weight(1f))
                        }
                    }
                }
                WeText(if (zh) "有效期" else "Expires", style = WeTheme.type.caption2, color = colors.ink3)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(1 to "1h", 24 to "24h", 72 to "3d", 168 to "7d", 720 to "30d").forEach { (value, label) ->
                        val active = hours == value
                        WeText(
                            label,
                            style = WeTheme.type.caption2,
                            color = if (active) colors.accentInk else colors.ink2,
                            modifier = Modifier
                                .clip(RoundedCornerShape(WeRadius.r8))
                                .background(if (active) colors.accent else colors.surfaceSunken)
                                .pressable(onClick = { onHours(value) })
                                .padding(horizontal = 9.dp, vertical = 6.dp),
                        )
                    }
                }
                WeText(if (zh) "可注册人数" else "Uses", style = WeTheme.type.caption2, color = colors.ink3)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(1, 5, 10, 50).forEach { value ->
                        val active = uses == value
                        WeText(
                            "$value",
                            style = WeTheme.type.caption2,
                            color = if (active) colors.accentInk else colors.ink2,
                            modifier = Modifier
                                .clip(RoundedCornerShape(WeRadius.r8))
                                .background(if (active) colors.accent else colors.surfaceSunken)
                                .pressable(onClick = { onUses(value) })
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                        )
                    }
                }
                WeButton(
                    text = if (busy) (if (zh) "正在生成…" else "Creating…") else (if (zh) "生成并复制链接" else "Create & copy"),
                    onClick = onCreate,
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
        item { WeSectionLabel(text = if (zh) "已生成链接" else "Invite links", trailing = "${links.size}") }
        if (links.isEmpty()) {
            item { WeEmptyState(title = if (zh) "暂无注册链接" else "No links", hint = if (zh) "生成后发送给成员即可注册" else null) }
        } else {
            items(links, key = { it.id }) { link ->
                Column(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(WeRadius.r12)).background(colors.surface).padding(12.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        WeText(link.statusLabel, style = WeTheme.type.caption2, color = if (link.status == "active") colors.accent else colors.ink3)
                        Spacer(Modifier.width(8.dp))
                        WeText(
                            "${link.usedCount}/${link.maxUses} ${if (zh) "人" else "uses"} · ${link.name.ifBlank { if (zh) "姓名自选" else "any name" }}",
                            style = WeTheme.type.caption2,
                            color = colors.ink3,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                    WeText(link.url, style = WeTheme.type.caption2, color = colors.ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        WeText(
                            if (zh) "复制" else "Copy",
                            style = WeTheme.type.caption2,
                            color = colors.accent,
                            modifier = Modifier.clip(RoundedCornerShape(WeRadius.r8)).pressable(onClick = { onCopy(link.url) }).padding(6.dp),
                        )
                        if (link.status == "active") {
                            WeText(
                                if (zh) "撤销" else "Revoke",
                                style = WeTheme.type.caption2,
                                color = colors.danger,
                                modifier = Modifier.clip(RoundedCornerShape(WeRadius.r8)).pressable(onClick = { onRevoke(link) }).padding(6.dp),
                            )
                        }
                        Spacer(Modifier.weight(1f))
                        WeText(isoLabel(link.expiresAt), style = WeTheme.type.caption2, color = colors.ink3)
                    }
                }
            }
        }
    }
}

/* ------------------------------ 浏览记录 / 审计 ------------------------------ */

@Composable
private fun AdminViews(
    page: AdminViewPage,
    loading: Boolean,
    query: String,
    onQuery: (String) -> Unit,
    type: String,
    onType: (String) -> Unit,
    userId: String,
    userName: String,
    onPickUser: () -> Unit,
    onSearch: () -> Unit,
    onExport: () -> Unit,
    onOpenMedia: (url: String, name: String) -> Unit,
    onCopy: (String) -> Unit,
) {
    val zh = LocalStrings.current === ZhStrings
    val colors = WeTheme.colors
    Column(Modifier.fillMaxSize()) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            WeTextField(
                value = query,
                onValueChange = onQuery,
                placeholder = if (zh) "搜索成员、标题或 IP" else "Search member, title or IP",
                leading = { WeIcon(WeIcons.Search, contentDescription = null, size = 15.dp, tint = colors.ink3) },
                modifier = Modifier.weight(1f),
            )
            WeButton(if (zh) "查询" else "Search", onSearch, variant = WeButtonVariant.Secondary)
        }
        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            WeText(
                if (zh) "全部" else "All",
                style = WeTheme.type.caption2,
                color = if (type.isBlank()) colors.accentInk else colors.ink2,
                modifier = Modifier.clip(RoundedCornerShape(WeRadius.r8)).background(if (type.isBlank()) colors.accent else colors.surfaceSunken).pressable(onClick = { onType("") }).padding(horizontal = 8.dp, vertical = 5.dp),
            )
            page.types.take(6).forEach { (value, label) ->
                val active = type == value
                WeText(
                    label,
                    style = WeTheme.type.caption2,
                    color = if (active) colors.accentInk else colors.ink2,
                    modifier = Modifier.clip(RoundedCornerShape(WeRadius.r8)).background(if (active) colors.accent else colors.surfaceSunken).pressable(onClick = { onType(if (active) "" else value) }).padding(horizontal = 8.dp, vertical = 5.dp),
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            WeText(
                if (userName.isBlank()) (if (zh) "全部成员" else "All members") else userName,
                style = WeTheme.type.caption2,
                color = colors.accent,
                modifier = Modifier.clip(RoundedCornerShape(WeRadius.r8)).pressable(onClick = onPickUser).padding(6.dp),
            )
            Spacer(Modifier.weight(1f))
            WeText("${page.total} ${if (zh) "条" else "views"}", style = WeTheme.type.caption2, color = colors.ink3)
            Spacer(Modifier.width(6.dp))
            WeButton(if (zh) "导出" else "Export", onExport, variant = WeButtonVariant.Secondary)
        }
        if (loading) {
            WeText(if (zh) "加载中…" else "Loading…", style = WeTheme.type.caption2, color = colors.ink3, modifier = Modifier.padding(8.dp))
        }
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(bottom = 110.dp)) {
            items(page.logs, key = { it.id }) { log ->
                Column(
                    Modifier.fillMaxWidth().padding(vertical = 3.dp).clip(RoundedCornerShape(WeRadius.r10)).background(colors.surface).padding(10.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        WeText(log.userName.ifBlank { log.userId }, style = WeTheme.type.caption1, color = colors.ink, modifier = Modifier.weight(1f))
                        WeText(log.typeLabel.ifBlank { log.type }, style = WeTheme.type.caption2, color = colors.accent)
                    }
                    WeText(log.title, style = WeTheme.type.caption1, color = colors.ink2, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        WeText(isoLabel(log.createdAt), style = WeTheme.type.caption2, color = colors.ink3, modifier = Modifier.weight(1f))
                        WeText(log.ip, style = WeTheme.type.caption2, color = colors.ink3)
                    }
                    if (log.type == "video" && !log.videoUrl.isNullOrBlank()) {
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            WeText(
                                if (zh) "查看视频" else "Open video",
                                style = WeTheme.type.caption2,
                                color = colors.accent,
                                modifier = Modifier.clip(RoundedCornerShape(WeRadius.r8)).pressable(onClick = { onOpenMedia(log.videoUrl.orEmpty(), log.title) }).padding(6.dp),
                            )
                            if (!log.sourceVideoUrl.isNullOrBlank()) {
                                WeText(
                                    if (zh) "复制视频 URL" else "Copy URL",
                                    style = WeTheme.type.caption2,
                                    color = colors.ink3,
                                    modifier = Modifier.clip(RoundedCornerShape(WeRadius.r8)).pressable(onClick = { onCopy(log.sourceVideoUrl.orEmpty()) }).padding(6.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AdminAudit(
    page: AdminAuditPage,
    loading: Boolean,
    query: String,
    onQuery: (String) -> Unit,
    userById: Map<String, WeUser>,
    onSearch: () -> Unit,
    onExport: () -> Unit,
    onOpenUser: (String) -> Unit,
) {
    val zh = LocalStrings.current === ZhStrings
    val colors = WeTheme.colors
    Column(Modifier.fillMaxSize()) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            WeTextField(
                value = query,
                onValueChange = onQuery,
                placeholder = if (zh) "搜索操作人、动作、对象或 IP" else "Search operator, action, target or IP",
                leading = { WeIcon(WeIcons.Search, contentDescription = null, size = 15.dp, tint = colors.ink3) },
                modifier = Modifier.weight(1f),
            )
            WeButton(if (zh) "查询" else "Search", onSearch, variant = WeButtonVariant.Secondary)
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            WeText("${page.total} ${if (zh) "条日志" else "logs"}", style = WeTheme.type.caption2, color = colors.ink3, modifier = Modifier.weight(1f))
            WeButton(if (zh) "导出 CSV" else "Export CSV", onExport, variant = WeButtonVariant.Secondary)
        }
        if (loading) {
            WeText(if (zh) "加载中…" else "Loading…", style = WeTheme.type.caption2, color = colors.ink3, modifier = Modifier.padding(8.dp))
        }
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(bottom = 110.dp)) {
            items(page.logs, key = { it.id }) { log ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(vertical = 2.dp)
                        .clip(RoundedCornerShape(WeRadius.r10))
                        .background(colors.surface)
                        .pressable(onClick = { if (log.userId.isNotBlank()) onOpenUser(log.userId) })
                        .padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            WeText(log.action, style = WeTheme.type.caption1.copy(fontWeight = FontWeight.SemiBold), color = colors.ink, modifier = Modifier.weight(1f), maxLines = 1)
                            WeText(isoLabel(log.createdAt), style = WeTheme.type.caption2, color = colors.ink3)
                        }
                        WeText(
                            "${userById[log.userId]?.name ?: log.userId} · ${log.target}",
                            style = WeTheme.type.caption2,
                            color = colors.ink2,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    WeText(log.ip, style = WeTheme.type.caption2, color = colors.ink3)
                }
            }
        }
    }
}

@Composable
private fun UserPickerSheet(
    members: List<WeUser>,
    title: String,
    onDismiss: () -> Unit,
    onPick: (WeUser?) -> Unit,
) {
    val zh = LocalStrings.current === ZhStrings
    var query by remember { mutableStateOf("") }
    val filtered = remember(members, query) {
        val q = query.trim()
        if (q.isBlank()) members.take(30) else members.filter { it.name.contains(q, true) || it.title.orEmpty().contains(q, true) }.take(40)
    }
    WeSheet(onDismiss = onDismiss, title = title) {
        WeTextField(
            value = query,
            onValueChange = { query = it },
            placeholder = if (zh) "搜索成员" else "Search member",
            leading = { WeIcon(WeIcons.Search, contentDescription = null, size = 15.dp, tint = WeTheme.colors.ink3) },
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(6.dp))
        WeText(
            if (zh) "清除筛选" else "Clear filter",
            style = WeTheme.type.caption1,
            color = WeTheme.colors.accent,
            modifier = Modifier.clip(RoundedCornerShape(WeRadius.r8)).pressable(onClick = { onPick(null) }).padding(6.dp),
        )
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            filtered.forEach { user ->
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(WeRadius.r10)).pressable(onClick = { onPick(user) }).padding(horizontal = 6.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    WeAvatar(name = user.name, size = 28.dp, url = user.avatarUrl)
                    Spacer(Modifier.width(8.dp))
                    WeText(user.name, style = WeTheme.type.caption1, color = WeTheme.colors.ink, modifier = Modifier.weight(1f))
                    WeText(user.title.orEmpty(), style = WeTheme.type.caption2, color = WeTheme.colors.ink3, maxLines = 1)
                }
            }
        }
    }
}
