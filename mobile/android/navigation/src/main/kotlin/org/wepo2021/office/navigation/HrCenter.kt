package org.wepo2021.office.navigation

import androidx.compose.foundation.background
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import org.wepo2021.office.core.AppContainer
import org.wepo2021.office.core.model.CreatedAdminUser
import org.wepo2021.office.core.model.HrActionDraft
import org.wepo2021.office.core.model.WeBootstrap
import org.wepo2021.office.core.model.WeDepartment
import org.wepo2021.office.core.model.WeUser
import org.wepo2021.office.core.net.ApiResult
import org.wepo2021.office.core.ui.WeToast
import org.wepo2021.office.core.util.TimeFormat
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

private enum class HrTab(val zh: String, val en: String) {
    Overview("概览", "Overview"),
    Staff("员工", "People"),
    Contract("合同", "Contracts"),
    Flow("流程", "Flows"),
}

private fun hrDate(value: String?): java.time.LocalDate? = runCatching {
    if (value.isNullOrBlank()) null else java.time.LocalDate.parse(value.take(10))
}.getOrNull()

private fun hrDateLabel(value: String?): String = value?.take(10).orEmpty().ifBlank { "—" }

private fun hrContractEnd(user: WeUser): java.time.LocalDate? {
    hrDate(user.contractEnd)?.let { return it }
    val join = hrDate(user.joinDate) ?: return null
    return join.plusYears(3)
}

private fun hrDaysLeft(end: java.time.LocalDate?): Long? =
    end?.let { java.time.temporal.ChronoUnit.DAYS.between(java.time.LocalDate.now(), it) }

/**
 * 人事中心：管理员、高管与人事线成员可用。
 * 覆盖员工档案、合同到期、人事异动（转正/调岗调薪/合同续签/离职）与入职办理；
 * 人事异动统一走审批流，终审通过后由服务端自动改档并写入审计。
 */
@Composable
fun HrCenterScreen(
    container: AppContainer,
    me: WeUser,
    bootstrap: WeBootstrap,
    onBack: () -> Unit,
    onOpenUser: (String) -> Unit,
) {
    val zh = LocalStrings.current === ZhStrings
    val colors = WeTheme.colors
    val scope = rememberCoroutineScope()

    if (!me.canManageHr) {
        WeScreen(header = { WeHeader(title = if (zh) "人事中心" else "People", onBack = onBack) }) {
            WeEmptyState(
                title = if (zh) "没有访问权限" else "No access",
                hint = if (zh) "仅管理员、高管与人事线成员可进入人事中心。" else "Only admins, executives and HR can access this center.",
            )
        }
        return
    }

    val tabs = remember(zh) { HrTab.values().toList() }
    var tab by org.wepo2021.office.designsystem.material.rememberPageState("hr-center-tab") { HrTab.Overview }
    var query by org.wepo2021.office.designsystem.material.rememberPageState("hr-center-query") { "" }
    var selected by remember { mutableStateOf<WeUser?>(null) }
    var flowKind by remember { mutableStateOf<String?>(null) }
    var onboardOpen by remember { mutableStateOf(false) }
    var created by remember { mutableStateOf<CreatedAdminUser?>(null) }

    val members = remember(bootstrap.users) { bootstrap.users.filter { it.role != "bot" && !it.isFrozen } }
    val departments = bootstrap.departments
    val today = java.time.LocalDate.now()
    val contracts = remember(members) {
        members.map { it to hrContractEnd(it) }
            .sortedBy { it.second ?: java.time.LocalDate.MAX }
    }
    val expiring = contracts.filter { (_, end) -> hrDaysLeft(end)?.let { it in 0..120 } == true }
    val newHires = remember(members, today) {
        members.filter { user ->
            val join = hrDate(user.joinDate) ?: return@filter false
            java.time.temporal.ChronoUnit.DAYS.between(join, today) in 0..90
        }
    }
    val probation = members.filter { it.employmentType.orEmpty().equals("probation", true) }
    val filtered = remember(members, query) {
        val q = query.trim()
        if (q.isBlank()) members else members.filter {
            it.name.contains(q, true) || it.title.orEmpty().contains(q, true) ||
                it.employeeNo.orEmpty().contains(q, true) || it.deptName.orEmpty().contains(q, true)
        }
    }

    WeScreen(
        header = {
            WeHeader(
                title = if (zh) "人事中心" else "People Center",
                meta = if (zh) "员工档案 · 合同 · 人事流程" else "Profiles · Contracts · HR flows",
                onBack = onBack,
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
            Box(Modifier.weight(1f).fillMaxWidth()) {
                when (tab) {
                    HrTab.Overview -> HrOverview(
                        me = me,
                        members = members,
                        departments = departments,
                        expiring = expiring,
                        newHires = newHires,
                        probation = probation,
                        onOpenFlow = { flowKind = it },
                    )
                    HrTab.Staff -> HrStaff(
                        members = filtered,
                        query = query,
                        onQuery = { query = it },
                        onMember = { selected = it },
                        canOnboard = me.isSuperAdmin,
                        onOnboard = { onboardOpen = true },
                    )
                    HrTab.Contract -> HrContracts(
                        contracts = contracts,
                        onMember = { selected = it },
                    )
                    HrTab.Flow -> HrFlows(onOpen = { flowKind = it })
                }
            }
        }
    }

    selected?.let { user ->
        HrMemberSheet(
            user = user,
            departments = departments,
            onDismiss = { selected = null },
            onViewProfile = { selected = null; onOpenUser(user.id) },
            onFlow = { kind -> selected = null; flowKind = kind },
        )
    }
    flowKind?.let { kind ->
        HrFlowSheet(
            kind = kind,
            members = members,
            departments = departments,
            onDismiss = { flowKind = null },
            onSubmit = { target, draft, reason ->
                scope.launch {
                    when (val r = container.admin.createHrApproval(target, draft, reason)) {
                        is ApiResult.Ok -> {
                            flowKind = null
                            WeToast.success(if (zh) "人事流程已提交审批" else "HR flow submitted")
                        }
                        is ApiResult.Err -> WeToast.error(r.error.serverMessage.orEmpty().ifBlank { if (zh) "提交失败" else "Failed" })
                    }
                }
            },
        )
    }
    if (onboardOpen) {
        CreateMemberSheet(
            departments = departments,
            onDismiss = { onboardOpen = false },
            onSubmit = { name, title, deptId, role ->
                scope.launch {
                    when (val r = container.admin.createUser(name, title, deptId, role)) {
                        is ApiResult.Ok -> {
                            onboardOpen = false
                            created = r.value
                        }
                        is ApiResult.Err -> WeToast.error(r.error.serverMessage.orEmpty().ifBlank { "创建失败" })
                    }
                }
            },
        )
    }
    created?.let { c ->
        WeDialog(
            title = if (zh) "入职办理完成" else "Onboarding complete",
            message = if (zh) {
                "姓名：${c.user.name}\n账号：${c.username}\n初始密码：${c.initialPassword}\n\n请将凭据安全发送给成员，首次登录后需修改密码。"
            } else "Username: ${c.username}\nPassword: ${c.initialPassword}",
            confirmText = if (zh) "关闭" else "Close",
            onConfirm = { created = null },
            onDismiss = { created = null },
        )
    }
}

@Composable
private fun HrOverview(
    me: WeUser,
    members: List<WeUser>,
    departments: List<WeDepartment>,
    expiring: List<Pair<WeUser, java.time.LocalDate?>>,
    newHires: List<WeUser>,
    probation: List<WeUser>,
    onOpenFlow: (String) -> Unit,
) {
    val zh = LocalStrings.current === ZhStrings
    val colors = WeTheme.colors
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 110.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
        item {
            Box(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(WeRadius.r16))
                    .background(Brush.linearGradient(listOf(colors.header, colors.header.copy(alpha = 0.84f), colors.canvas)))
                    .padding(16.dp),
            ) {
                Column {
                    WeText(if (zh) "人事工作台" else "People desk", style = WeTheme.type.headline, color = colors.headerInk)
                    WeText(
                        if (zh) "${me.name} · ${me.roleLabelZh} · 人事异动需经审批后生效" else "${me.name} · ${me.roleLabelEn}",
                        style = WeTheme.type.caption1,
                        color = colors.headerInk.copy(alpha = 0.72f),
                    )
                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        HrStatCard("${members.size}", if (zh) "在职成员" else "Headcount", Modifier.weight(1f))
                        HrStatCard("${newHires.size}", if (zh) "近 90 天入职" else "New hires", Modifier.weight(1f))
                        HrStatCard("${expiring.size}", if (zh) "合同将到期" else "Expiring", Modifier.weight(1f))
                    }
                }
            }
        }
        item {
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(WeRadius.r12)).background(colors.surface).padding(14.dp)) {
                WeText(if (zh) "快捷人事流程" else "Quick HR flows", style = WeTheme.type.callout, color = colors.ink)
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("转正", "调岗调薪", "合同续签", "离职").forEach { kind ->
                        WeText(
                            kind,
                            style = WeTheme.type.caption1,
                            color = colors.ink2,
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(WeRadius.r10))
                                .background(colors.surfaceSunken)
                                .pressable(onClick = { onOpenFlow(kind) })
                                .padding(vertical = 9.dp),
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        )
                    }
                }
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                HrMetric("${probation.size}", if (zh) "试用期" else "Probation", Modifier.weight(1f))
                HrMetric("${departments.size}", if (zh) "部门" else "Departments", Modifier.weight(1f))
                HrMetric("${members.count { it.employmentType.isNullOrBlank() }}", if (zh) "正式员工" else "Formal", Modifier.weight(1f))
            }
        }
        item { WeSectionLabel(text = if (zh) "合同即将到期（120 天内）" else "Contracts expiring", trailing = "${expiring.size}") }
        if (expiring.isEmpty()) {
            item { WeText(if (zh) "近 120 天没有合同到期" else "No contracts expiring soon", style = WeTheme.type.caption1, color = colors.ink3, modifier = Modifier.padding(8.dp)) }
        } else {
            items(expiring.take(8), key = { it.first.id }) { (user, end) ->
                val days = hrDaysLeft(end)
                WeListRow(
                    title = user.name,
                    subtitle = "${user.deptName.orEmpty()} · ${user.title.orEmpty()} · ${hrDateLabel(user.contractEnd ?: end?.toString())}",
                    meta = days?.let { if (it < 0) (if (zh) "已到期" else "Expired") else "$it ${if (zh) "天" else "d"}" },
                    leading = { WeAvatar(name = user.name, size = 30.dp, url = user.avatarUrl) },
                )
            }
        }
        item { WeSectionLabel(text = if (zh) "近 90 天新成员" else "New hires", trailing = "${newHires.size}") }
        items(newHires.take(8), key = { "new-${it.id}" }) { user ->
            WeListRow(
                title = user.name,
                subtitle = "${user.deptName.orEmpty()} · ${user.title.orEmpty()} · ${hrDateLabel(user.joinDate)}",
                leading = { WeAvatar(name = user.name, size = 30.dp, url = user.avatarUrl) },
            )
        }
    }
}

@Composable
private fun HrStatCard(value: String, label: String, modifier: Modifier = Modifier) {
    val colors = WeTheme.colors
    Column(
        modifier.clip(RoundedCornerShape(WeRadius.r10)).background(Color.White.copy(alpha = 0.10f)).padding(10.dp),
    ) {
        WeText(value, style = WeTheme.type.title3, color = colors.headerInk)
        WeText(label, style = WeTheme.type.caption2, color = colors.headerInk.copy(alpha = 0.62f))
    }
}

@Composable
private fun HrMetric(value: String, label: String, modifier: Modifier = Modifier) {
    val colors = WeTheme.colors
    Column(modifier.clip(RoundedCornerShape(WeRadius.r12)).background(colors.surface).padding(12.dp)) {
        WeText(value, style = WeTheme.type.title3, color = colors.ink)
        WeText(label, style = WeTheme.type.caption2, color = colors.ink3)
    }
}

@Composable
private fun HrStaff(
    members: List<WeUser>,
    query: String,
    onQuery: (String) -> Unit,
    onMember: (WeUser) -> Unit,
    canOnboard: Boolean,
    onOnboard: () -> Unit,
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
        Row(verticalAlignment = Alignment.CenterVertically) {
            WeText("${members.size}", style = WeTheme.type.caption2, color = colors.ink3, modifier = Modifier.weight(1f))
            if (canOnboard) {
                WeButton(if (zh) "入职办理" else "Onboard", onOnboard, variant = WeButtonVariant.Secondary)
            }
        }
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
                        WeText(user.name, style = WeTheme.type.callout, color = colors.ink, maxLines = 1)
                        WeText(
                            "${user.deptName.orEmpty()} · ${user.title.orEmpty()}",
                            style = WeTheme.type.caption2,
                            color = colors.ink3,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        WeText(user.employeeNo.orEmpty(), style = WeTheme.type.caption2, color = colors.ink3)
                        WeText(
                            if (user.employmentType.orEmpty().equals("probation", true)) (if (zh) "试用期" else "Probation")
                            else (if (zh) "正式" else "Formal"),
                            style = WeTheme.type.caption2,
                            color = colors.accent,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HrContracts(
    contracts: List<Pair<WeUser, java.time.LocalDate?>>,
    onMember: (WeUser) -> Unit,
) {
    val zh = LocalStrings.current === ZhStrings
    val colors = WeTheme.colors
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 110.dp)) {
        item {
            WeText(
                if (zh) "合同到期按日期排序；到期前 120 天内会出现在概览提醒。合同续签请通过人事流程发起。"
                else "Contracts sorted by expiry. Use HR flows to renew.",
                style = WeTheme.type.caption2,
                color = colors.ink3,
                modifier = Modifier.padding(vertical = 6.dp),
            )
        }
        items(contracts, key = { it.first.id }) { (user, end) ->
            val days = hrDaysLeft(end)
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(vertical = 3.dp)
                    .clip(RoundedCornerShape(WeRadius.r10))
                    .background(colors.surface)
                    .pressable(onClick = { onMember(user) })
                    .padding(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    WeText(user.name, style = WeTheme.type.callout, color = colors.ink)
                    WeText("${user.deptName.orEmpty()} · ${hrDateLabel(end?.toString())}", style = WeTheme.type.caption2, color = colors.ink3)
                }
                WeText(
                    when {
                        days == null -> "—"
                        days < 0 -> if (zh) "已到期" else "Expired"
                        else -> "$days ${if (zh) "天" else "days"}"
                    },
                    style = WeTheme.type.caption1.copy(fontWeight = FontWeight.SemiBold),
                    color = when {
                        days == null -> colors.ink3
                        days < 0 -> colors.danger
                        days <= 30 -> colors.danger
                        days <= 120 -> Color(0xFFB3761C)
                        else -> colors.accent
                    },
                )
            }
        }
    }
}

@Composable
private fun HrFlows(onOpen: (String) -> Unit) {
    val zh = LocalStrings.current === ZhStrings
    val colors = WeTheme.colors
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 110.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            WeText(
                if (zh) "人事异动统一走审批：提交后由系统按组织架构生成审批链，终审通过后自动更新员工档案并通知本人。"
                else "HR changes go through approval and are applied automatically on final approval.",
                style = WeTheme.type.caption2,
                color = colors.ink3,
                modifier = Modifier.padding(vertical = 6.dp),
            )
        }
        items(
            listOf(
                Triple("转正", "试用期结束转正式员工", WeIcons.Check),
                Triple("调岗调薪", "调整部门、职位或薪酬", WeIcons.People),
                Triple("合同续签", "更新合同到期日", WeIcons.File),
                Triple("离职", "办理离职并冻结账号", WeIcons.Lock),
            ),
            key = { it.first },
        ) { (kind, desc, icon) ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(WeRadius.r12))
                    .background(colors.surface)
                    .pressable(onClick = { onOpen(kind) })
                    .padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(38.dp).clip(CircleShape).background(colors.accentSoft), contentAlignment = Alignment.Center) {
                    WeIcon(icon, contentDescription = null, size = 18.dp, tint = colors.ink)
                }
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    WeText(kind, style = WeTheme.type.callout, color = colors.ink)
                    WeText(desc, style = WeTheme.type.caption2, color = colors.ink3)
                }
                WeIcon(WeIcons.ChevronRight, contentDescription = null, size = 15.dp, tint = colors.ink3)
            }
        }
    }
}

@Composable
private fun HrMemberSheet(
    user: WeUser,
    departments: List<WeDepartment>,
    onDismiss: () -> Unit,
    onViewProfile: () -> Unit,
    onFlow: (String) -> Unit,
) {
    val zh = LocalStrings.current === ZhStrings
    val colors = WeTheme.colors
    val end = hrContractEnd(user)
    WeSheet(
        onDismiss = onDismiss,
        title = user.name,
        subtitle = "${user.roleLabelZh} · ${user.deptName.orEmpty()} · ${user.title.orEmpty()}",
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            WeAvatar(name = user.name, size = 56.dp, url = user.avatarUrl, online = user.online)
            Spacer(Modifier.width(12.dp))
            Column {
                WeText(user.employeeNo.orEmpty().ifBlank { "—" }, style = WeTheme.type.caption2, color = colors.ink3)
                WeText(user.email.orEmpty().ifBlank { user.safePhone.ifBlank { "—" } }, style = WeTheme.type.caption1, color = colors.ink2)
                WeText(
                    "${hrDateLabel(user.joinDate)} ${if (zh) "入职" else "joined"}",
                    style = WeTheme.type.caption2,
                    color = colors.ink3,
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            HrInfo("${if (zh) "合同到期" else "Contract"}", hrDateLabel(end?.toString()), Modifier.weight(1f))
            HrInfo(
                if (zh) "用工类型" else "Type",
                if (user.employmentType.orEmpty().equals("probation", true)) (if (zh) "试用期" else "Probation") else (if (zh) "正式" else "Formal"),
                Modifier.weight(1f),
            )
        }
        Spacer(Modifier.height(10.dp))
        WeSectionLabel(text = if (zh) "发起人事流程" else "Start HR flow")
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("转正", "调岗调薪", "合同续签", "离职").forEach { kind ->
                WeText(
                    kind,
                    style = WeTheme.type.caption2,
                    color = colors.ink2,
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(WeRadius.r8))
                        .background(colors.surfaceSunken)
                        .pressable(onClick = { onFlow(kind) })
                        .padding(vertical = 8.dp),
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        WeListRow(title = if (zh) "查看完整资料" else "View profile", onClick = onViewProfile)
    }
}

@Composable
private fun HrInfo(label: String, value: String, modifier: Modifier = Modifier) {
    Column(
        modifier.clip(RoundedCornerShape(WeRadius.r10)).background(WeTheme.colors.surfaceSunken.copy(alpha = 0.55f)).padding(10.dp),
    ) {
        WeText(label, style = WeTheme.type.caption2, color = WeTheme.colors.ink3)
        WeText(value, style = WeTheme.type.callout, color = WeTheme.colors.ink)
    }
}

@Composable
private fun HrFlowSheet(
    kind: String,
    members: List<WeUser>,
    departments: List<WeDepartment>,
    onDismiss: () -> Unit,
    onSubmit: (WeUser, HrActionDraft, String) -> Unit,
) {
    val zh = LocalStrings.current === ZhStrings
    val colors = WeTheme.colors
    var query by remember { mutableStateOf("") }
    var target by remember { mutableStateOf<WeUser?>(null) }
    var reason by remember { mutableStateOf("") }
    var deptId by remember { mutableStateOf("") }
    var title by remember { mutableStateOf("") }
    var contractEnd by remember { mutableStateOf("") }
    val filtered = remember(members, query) {
        val q = query.trim()
        if (q.isBlank()) members.take(20) else members.filter { it.name.contains(q, true) || it.title.orEmpty().contains(q, true) }.take(30)
    }
    WeSheet(
        onDismiss = onDismiss,
        title = if (zh) "发起 · $kind" else kind,
        subtitle = if (zh) "选择成员并填写异动信息，提交后进入审批流程" else "Select a member and submit for approval",
    ) {
        if (target == null) {
            WeTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = if (zh) "搜索成员" else "Search member",
                leading = { WeIcon(WeIcons.Search, contentDescription = null, size = 15.dp, tint = colors.ink3) },
                modifier = Modifier.fillMaxWidth(),
            )
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                filtered.forEach { user ->
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(WeRadius.r10)).pressable(onClick = {
                            target = user
                            deptId = user.deptId.orEmpty()
                            title = user.title.orEmpty()
                        }).padding(horizontal = 6.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        WeAvatar(name = user.name, size = 30.dp, url = user.avatarUrl)
                        Spacer(Modifier.width(8.dp))
                        WeText(user.name, style = WeTheme.type.caption1, color = colors.ink, modifier = Modifier.weight(1f))
                        WeText(user.title.orEmpty(), style = WeTheme.type.caption2, color = colors.ink3, maxLines = 1)
                    }
                }
            }
        } else {
            val user = target!!
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(WeRadius.r10)).background(colors.surfaceSunken.copy(alpha = 0.5f)).padding(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                WeAvatar(name = user.name, size = 34.dp, url = user.avatarUrl)
                Spacer(Modifier.width(8.dp))
                Column(Modifier.weight(1f)) {
                    WeText(user.name, style = WeTheme.type.callout, color = colors.ink)
                    WeText("${user.deptName.orEmpty()} · ${user.title.orEmpty()}", style = WeTheme.type.caption2, color = colors.ink3)
                }
                WeText(
                    if (zh) "更换" else "Change",
                    style = WeTheme.type.caption2,
                    color = colors.accent,
                    modifier = Modifier.pressable(onClick = { target = null }).padding(6.dp),
                )
            }
            Spacer(Modifier.height(8.dp))
            if (kind == "调岗调薪") {
                WeText(if (zh) "目标部门" else "New department", style = WeTheme.type.caption2, color = colors.ink3)
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    departments.chunked(2).forEach { row ->
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            row.forEach { d ->
                                val active = deptId == d.id
                                WeText(
                                    d.name,
                                    style = WeTheme.type.caption2,
                                    color = if (active) colors.accentInk else colors.ink2,
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(WeRadius.r8))
                                        .background(if (active) colors.accent else colors.surfaceSunken)
                                        .pressable(onClick = { deptId = d.id })
                                        .padding(vertical = 7.dp, horizontal = 6.dp),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            if (row.size == 1) Spacer(Modifier.weight(1f))
                        }
                    }
                }
                Spacer(Modifier.height(6.dp))
                WeTextField(value = title, onValueChange = { title = it }, placeholder = if (zh) "新职位" else "New title", label = if (zh) "新职位" else "New title", modifier = Modifier.fillMaxWidth())
            }
            if (kind == "合同续签") {
                WeTextField(
                    value = contractEnd,
                    onValueChange = { contractEnd = it },
                    placeholder = "yyyy-MM-dd",
                    label = if (zh) "新的合同到期日" else "New contract end",
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            Spacer(Modifier.height(8.dp))
            WeTextField(
                value = reason,
                onValueChange = { reason = it },
                placeholder = if (zh) "异动原因 / 说明" else "Reason",
                label = if (zh) "原因说明" else "Reason",
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(12.dp))
            val valid = when (kind) {
                "合同续签" -> Regex("^\\d{4}-\\d{2}-\\d{2}$").matches(contractEnd.trim())
                "调岗调薪" -> deptId.isNotBlank() || title.isNotBlank()
                else -> true
            }
            WeButton(
                text = if (zh) "提交审批" else "Submit",
                onClick = {
                    if (valid) {
                        onSubmit(
                            user,
                            HrActionDraft(
                                kind = kind,
                                userId = user.id,
                                effectiveAt = java.time.LocalDate.now().toString(),
                                deptId = if (kind == "调岗调薪") deptId else "",
                                title = if (kind == "调岗调薪") title.trim() else "",
                                contractEnd = if (kind == "合同续签") contractEnd.trim() else "",
                            ),
                            reason.trim(),
                        )
                    }
                },
                enabled = valid,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}
