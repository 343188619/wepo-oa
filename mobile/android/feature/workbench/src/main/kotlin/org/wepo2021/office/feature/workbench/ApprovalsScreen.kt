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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import org.wepo2021.office.core.model.ApprovalStep
import org.wepo2021.office.core.model.WeApproval
import org.wepo2021.office.core.model.WeUser
import org.wepo2021.office.core.util.TimeFormat
import org.wepo2021.office.designsystem.i18n.LocalStrings
import org.wepo2021.office.designsystem.i18n.ZhStrings
import org.wepo2021.office.designsystem.material.WeAvatar
import org.wepo2021.office.designsystem.material.WeButton
import org.wepo2021.office.designsystem.material.WeButtonVariant
import org.wepo2021.office.designsystem.material.WeChip
import org.wepo2021.office.designsystem.material.WeEmptyState
import org.wepo2021.office.designsystem.material.WeHeader
import org.wepo2021.office.designsystem.material.WeIcon
import org.wepo2021.office.designsystem.material.WeIconButton
import org.wepo2021.office.designsystem.material.WeIcons
import org.wepo2021.office.designsystem.material.LocalHeaderCollapse
import org.wepo2021.office.designsystem.material.WeInlineMessage
import org.wepo2021.office.designsystem.material.WeScreen
import org.wepo2021.office.designsystem.material.WeSegmented
import org.wepo2021.office.designsystem.material.WeSheet
import org.wepo2021.office.designsystem.material.WeText
import org.wepo2021.office.designsystem.material.WeTextField
import org.wepo2021.office.designsystem.material.pressable
import org.wepo2021.office.designsystem.theme.WeTheme
import org.wepo2021.office.designsystem.token.WeRadius
import kotlin.math.roundToInt

private fun statusTone(status: String): String = when (status) {
    "approved" -> "已通过"
    "rejected" -> "已驳回"
    "withdrawn" -> "已撤回"
    "pending" -> "进行中"
    else -> status
}

@Composable
fun ApprovalsScreen(
    approvals: List<WeApproval>,
    selectedTab: Int,
    onTabChange: (Int) -> Unit,
    onOpen: (WeApproval) -> Unit,
    onCreate: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    /** 平台管理员/高管拥有终审权（服务端允许管理员审批任意待处理节点）：待办列表与详情按钮对管理员开放全部 pending 审批。 */
    isPlatformAdmin: Boolean = false,
    /** 当前登录用户 id：与步骤 approverId 比对，避免仅依赖解析结果导致待办按钮丢失。 */
    meId: String = "",
) {
    val colors = WeTheme.colors
    // 三个审批标签各自使用独立的滚动状态，并存入全局页面状态：进入审批详情/切换页面返回后仍保留各标签滚动高度。
    val tabListStates = listOf(
        org.wepo2021.office.designsystem.material.rememberStoredLazyListState("approvals-tab-0"),
        org.wepo2021.office.designsystem.material.rememberStoredLazyListState("approvals-tab-1"),
        org.wepo2021.office.designsystem.material.rememberStoredLazyListState("approvals-tab-2"),
    )
    val listState = tabListStates[selectedTab.coerceIn(0, 2)]
    val zh = LocalStrings.current === ZhStrings
    val tabs = listOf(
        if (zh) "待我审批" else "To review",
        if (zh) "我发起" else "Mine",
        if (zh) "全部" else "All",
    )
    fun canHandle(approval: WeApproval): Boolean {
        if (approval.status != "pending") return false
        if (approval.canAct || isPlatformAdmin) return true
        val current = approval.steps.firstOrNull { it.status == "current" }
            ?: approval.steps.firstOrNull { it.status == "pending" }
        return meId.isNotBlank() && current?.approverId == meId
    }
    val visible = when (selectedTab) {
        0 -> approvals.filter { canHandle(it) }
        1 -> approvals.filter { it.mine }
        else -> approvals
    }

    WeScreen(
        modifier = modifier,
        header = {
            WeHeader(
                onBack = onBack,
                title = if (zh) "审批" else "Approvals",
                meta = if (zh) "${approvals.count { canHandle(it) }} 条待处理" else "${approvals.count { canHandle(it) }} to review",
                actions = {
                    Row {
                        WeIconButton(label = if (zh) "发起审批" else "New", onClick = onCreate) {
                            WeIcon(WeIcons.Plus, contentDescription = null, size = 20.dp, tint = colors.headerInk)
                        }

                    }
                },
            )
        },
    ) {
        Column(Modifier.fillMaxSize().padding(horizontal = 14.dp)) {
            Spacer(Modifier.height(12.dp))
            WeSegmented(
                options = tabs,
                selectedIndex = selectedTab,
                onSelect = onTabChange,
                fillWidth = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(8.dp))
            if (visible.isEmpty()) {
                WeEmptyState(
                    title = if (zh) "没有需要处理的审批" else "Nothing to review",
                    hint = if (zh) "新审批会通过实时推送过来。" else "New requests arrive over the live connection.",
                )
            } else {
                LazyColumn(
                    Modifier.fillMaxSize(),
                    state = listState,
                    contentPadding = PaddingValues(bottom = 24.dp),
                ) {
                    items(visible, key = { it.id }) { approval ->
                        Column(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(WeRadius.r8))
                                .pressable(onClick = { onOpen(approval) })
                                .padding(vertical = 12.dp),
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                WeText(
                                    text = approval.title,
                                    style = WeTheme.type.headline,
                                    color = colors.ink,
                                    maxLines = 1,
                                    modifier = Modifier.weight(1f),
                                )
                                Spacer(Modifier.width(8.dp))
                                WeChip(
                                    text = statusTone(approval.status),
                                    tone = when (approval.status) {
                                        "approved" -> colors.blue
                                        "rejected" -> colors.danger
                                        else -> colors.ink2
                                    },
                                )
                            }
                            Spacer(Modifier.height(4.dp))
                            WeText(
                                text = listOfNotNull(
                                    approval.applicantName.ifBlank { null },
                                    approval.type.ifBlank { null },
                                    TimeFormat.listLabel(approval.createdAt),
                                ).joinToString(" · "),
                                style = WeTheme.type.caption1,
                                color = colors.ink3,
                                maxLines = 1,
                            )
                            if (canHandle(approval) && approval.status == "pending") {
                                Spacer(Modifier.height(4.dp))
                                WeText(
                                    text = if (zh) "轮到你处理" else "Waiting on you",
                                    style = WeTheme.type.caption2,
                                    color = colors.header,
                                )
                            }
                        }
                        Box(Modifier.fillMaxWidth().height(1.dp).background(colors.line.copy(alpha = 0.55f)))
                    }
                }
            }
        }
    }
}

@Composable
fun ApprovalDetailScreen(
    approval: WeApproval?,
    busy: Boolean,
    notice: String?,
    onBack: () -> Unit,
    onApprove: (String?) -> Unit,
    onReject: (String?) -> Unit,
    onWithdraw: () -> Unit,
    onResubmit: () -> Unit,
    modifier: Modifier = Modifier,
    /** 管理员/高管拥有任意待处理审批的终审权，避免节点不属于自己时看不到「通过/驳回」按钮。 */
    isPlatformAdmin: Boolean = false,
    /** 当前登录用户 id：与当前待处理节点的 approverId 比对，确保轮到本人时按钮一定显示。 */
    meId: String = "",
) {
    val colors = WeTheme.colors
    val zh = LocalStrings.current === ZhStrings
    var comment by remember { mutableStateOf("") }

    WeScreen(
        modifier = modifier,
        header = {
            WeHeader(
                onBack = onBack,
                title = if (zh) "审批详情" else "Approval",
                meta = approval?.type?.ifBlank { null },
            )
        },
    ) {
        if (approval == null) {
            WeEmptyState(title = if (zh) "审批不存在" else "Not found", hint = null)
            return@WeScreen
        }
        // 必须在 WeScreen 的 content 作用域内读取：WeScreen 纸面随页头展开会整体下移（底部超出屏幕），
        // 底部固定栏据此反向抵消纸面位移（在 content 外读取拿到的是外层空 Provider，恒为 null）
        val collapse = LocalHeaderCollapse.current
        val currentStep = approval.steps.firstOrNull { it.status == "current" }
            ?: approval.steps.firstOrNull { it.status == "pending" }
        val myTurnByStep = meId.isNotBlank() && currentStep?.approverId == meId
        val myTurn = approval.status == "pending" && (approval.canAct || myTurnByStep || isPlatformAdmin)
        // 兼容历史/异常数据：任何「非本人发起且仍在进行中」的审批都展示通过/驳回按钮（服务端会做最终权限校验），
        // 避免 approverId/role 字段异常时按钮整块消失；本人发起的待审批默认展示撤回（管理员/当前节点可同时终审）。
        val actionable = approval.status == "pending" && (myTurn || !approval.mine)
        // 关键修复：Box 叠层布局——内容区整屏滚动、底部操作栏固定绘制在最上层，任何机型/横竖屏/长内容都不会把按钮挤没
        Box(
            Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp),
        ) {
            Column(
                Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(bottom = if (actionable) 200.dp else 104.dp),
            ) {
                Spacer(Modifier.height(14.dp))
                WeText(text = approval.title, style = WeTheme.type.title2, color = colors.ink)
                Spacer(Modifier.height(6.dp))
                WeText(
                    text = listOfNotNull(
                        approval.applicantName.ifBlank { null },
                        TimeFormat.full(approval.createdAt),
                    ).joinToString(" · "),
                    style = WeTheme.type.caption1,
                    color = colors.ink3,
                )
                Spacer(Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    WeChip(
                        text = statusTone(approval.status),
                        tone = when (approval.status) {
                            "approved" -> colors.blue
                            "rejected" -> colors.danger
                            else -> colors.ink2
                        },
                    )
                    Spacer(Modifier.width(8.dp))
                    WeText(
                        text = "v${approval.revision}",
                        style = WeTheme.type.caption2,
                        color = colors.ink3,
                    )
                    if (isPlatformAdmin && approval.status == "pending" && !myTurn) {
                        Spacer(Modifier.width(8.dp))
                        WeChip(
                            text = if (zh) "管理员终审" else "Admin review",
                            tone = colors.header,
                        )
                    }
                }
                if (approval.reason.isNotBlank()) {
                    Spacer(Modifier.height(14.dp))
                    WeText(text = approval.reason, style = WeTheme.type.body, color = colors.ink2)
                }
                if (!approval.amount.isNullOrBlank()) {
                    Spacer(Modifier.height(8.dp))
                    WeText(
                        text = "${if (zh) "金额" else "Amount"}：${approval.amount}",
                        style = WeTheme.type.subhead,
                        color = colors.ink,
                    )
                }
                Spacer(Modifier.height(18.dp))
                WeText(
                    text = if (zh) "审批流程" else "Flow",
                    style = WeTheme.type.caption1,
                    color = colors.ink3,
                )
                Spacer(Modifier.height(8.dp))
                approval.steps.forEachIndexed { idx, step ->
                    StepRow(
                        step = step,
                        isCurrent = approval.currentStepIndex == idx ||
                            (approval.currentStepIndex < 0 && idx == 0 && approval.status == "pending"),
                    )
                }
                Spacer(Modifier.height(10.dp))
            }
            // —— 固定底部操作区（叠在滚动内容之上，始终可见） ——
            Column(
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    // 纸面 Box 底部在页头展开时超出屏幕约 126dp：反向抵消纸面下移量，
                    // 使操作栏始终锚定在真实屏幕底部（随页头折叠平滑收敛，不会落到屏幕外）
                    .offset { IntOffset(0, -(collapse?.paperTopShiftPx ?: 0f).roundToInt()) }
                    .background(colors.page)
                    // 底部安全区：避免手势导航条/系统导航栏遮住按钮，操作栏整体上移并留出底部呼吸空间
                    .navigationBarsPadding()
                    .padding(top = 4.dp, bottom = 14.dp),
            ) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(colors.line.copy(alpha = 0.6f)),
                )
                Spacer(Modifier.height(8.dp))
                if (notice != null) {
                    WeInlineMessage(text = notice)
                    Spacer(Modifier.height(8.dp))
                }
                if (actionable) {
                    WeTextField(
                        value = comment,
                        onValueChange = { comment = it },
                        placeholder = if (zh) "审批意见（可选）" else "Comment (optional)",
                        maxLength = 500,
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        WeButton(
                            text = if (zh) "驳回" else "Reject",
                            onClick = { onReject(comment.ifBlank { null }) },
                            variant = WeButtonVariant.Danger,
                            enabled = !busy,
                            modifier = Modifier.weight(1f),
                        )
                        WeButton(
                            text = if (zh) "通过" else "Approve",
                            onClick = { onApprove(comment.ifBlank { null }) },
                            enabled = !busy,
                            loading = busy,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    if (approval.mine && approval.status == "pending") {
                        Spacer(Modifier.height(8.dp))
                        WeText(
                            text = if (zh) "撤回审批" else "Withdraw",
                            style = WeTheme.type.caption1,
                            color = colors.ink2,
                            modifier = Modifier
                                .align(Alignment.CenterHorizontally)
                                .clip(RoundedCornerShape(WeRadius.r8))
                                .pressable(enabled = !busy, onClick = onWithdraw)
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                        )
                    }
                } else if (approval.mine && approval.status == "pending") {
                    WeButton(
                        text = if (zh) "撤回审批" else "Withdraw",
                        onClick = onWithdraw,
                        variant = WeButtonVariant.Secondary,
                        modifier = Modifier.fillMaxWidth(),
                        enabled = !busy,
                    )
                } else if (approval.mine && approval.status == "rejected") {
                    WeButton(
                        text = if (zh) "重新提交" else "Resubmit",
                        onClick = onResubmit,
                        modifier = Modifier.fillMaxWidth(),
                        enabled = !busy,
                    )
                }
            }
        }
    }
}

@Composable
private fun StepRow(step: ApprovalStep, isCurrent: Boolean) {
    val colors = WeTheme.colors
    val active = step.status == "current" || (isCurrent && step.status == "pending")
    val dotColor = when {
        step.status == "approved" -> colors.blue
        step.status == "rejected" -> colors.danger
        active -> colors.header
        else -> colors.line
    }
    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(20.dp)) {
            Box(Modifier.size(9.dp).clip(CircleShape).background(dotColor))
            Box(Modifier.width(1.dp).height(26.dp).background(colors.line))
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            WeText(
                text = step.approverName.ifBlank { step.approverId },
                style = WeTheme.type.subhead,
                color = colors.ink,
            )
            val label = when {
                step.status == "approved" -> if (LocalStrings.current === ZhStrings) "已通过" else "Approved"
                step.status == "rejected" -> if (LocalStrings.current === ZhStrings) "已驳回" else "Rejected"
                active -> if (LocalStrings.current === ZhStrings) "处理中" else "In progress"
                step.status == "skipped" -> if (LocalStrings.current === ZhStrings) "已跳过" else "Skipped"
                else -> if (LocalStrings.current === ZhStrings) "等待中" else "Waiting"
            }
            WeText(text = label, style = WeTheme.type.caption2, color = colors.ink3)
            step.comment?.takeIf { it.isNotBlank() }?.let {
                Spacer(Modifier.height(2.dp))
                WeText(text = it, style = WeTheme.type.caption1, color = colors.ink2)
            }
        }
    }
}

/** 发起审批：标题、类型、事由、金额、审批人。 */
@Composable
fun CreateApprovalSheet(
    users: List<WeUser>,
    busy: Boolean,
    error: String?,
    onDismiss: () -> Unit,
    onSubmit: (title: String, type: String, reason: String, amount: String?, approverIds: List<String>) -> Unit,
) {
    val zh = LocalStrings.current === ZhStrings
    var title by remember { mutableStateOf("") }
    var type by remember { mutableStateOf(if (zh) "请假" else "Leave") }
    var reason by remember { mutableStateOf("") }
    var amount by remember { mutableStateOf("") }
    var selected by remember { mutableStateOf<Set<String>>(emptySet()) }
    val types = if (zh) listOf("请假", "报销", "出差", "采购", "用印") else listOf("Leave", "Expense", "Trip", "Purchase", "Seal")

    WeSheet(onDismiss = onDismiss, title = if (zh) "发起审批" else "New approval") {
        WeTextField(value = title, onValueChange = { title = it }, placeholder = if (zh) "审批标题" else "Title", maxLength = 120)
        Spacer(Modifier.height(10.dp))
        WeSegmented(
            options = types,
            selectedIndex = types.indexOf(type).coerceAtLeast(0),
            onSelect = { type = types[it] },
            fillWidth = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(10.dp))
        WeTextField(value = reason, onValueChange = { reason = it }, placeholder = if (zh) "事由" else "Reason", maxLength = 1000)
        Spacer(Modifier.height(10.dp))
        WeTextField(
            value = amount,
            onValueChange = { amount = it },
            placeholder = if (zh) "金额（可选）" else "Amount (optional)",
            maxLength = 20,
        )
        Spacer(Modifier.height(14.dp))
        WeText(
            text = if (zh) "审批人" else "Approvers",
            style = WeTheme.type.caption1,
            color = WeTheme.colors.ink3,
        )
        Spacer(Modifier.height(6.dp))
        ExtremePicker(users = users, selected = selected, onToggle = { id ->
            selected = if (selected.contains(id)) selected - id else selected + id
        })
        if (error != null) {
            Spacer(Modifier.height(10.dp))
            WeInlineMessage(text = error)
        }
        Spacer(Modifier.height(14.dp))
        WeButton(
            text = if (zh) "提交" else "Submit",
            onClick = { onSubmit(title.trim(), type, reason.trim(), amount.ifBlank { null }, selected.toList()) },
            enabled = !busy && title.isNotBlank() && selected.isNotEmpty(),
            loading = busy,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun ExtremePicker(users: List<WeUser>, selected: Set<String>, onToggle: (String) -> Unit) {
    val colors = WeTheme.colors
    Column(Modifier.fillMaxWidth().height(180.dp)) {
        LazyColumn(Modifier.fillMaxSize()) {
            items(users.filter { it.role != "bot" }, key = { it.id }) { user ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(WeRadius.r8))
                        .pressable(onClick = { onToggle(user.id) })
                        .padding(vertical = 7.dp, horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    WeAvatar(name = user.name, size = 30.dp, url = user.avatarUrl)
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        WeText(text = user.name, style = WeTheme.type.subhead, color = colors.ink, maxLines = 1)
                        WeText(
                            text = listOfNotNull(user.title, user.deptName).joinToString(" · "),
                            style = WeTheme.type.caption2,
                            color = colors.ink3,
                            maxLines = 1,
                        )
                    }
                    Box(
                        Modifier
                            .size(18.dp)
                            .clip(CircleShape)
                            .background(if (selected.contains(user.id)) colors.header else colors.surfaceSunken),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (selected.contains(user.id)) {
                            WeIcon(WeIcons.Check, contentDescription = null, size = 11.dp, tint = colors.headerInk)
                        }
                    }
                }
            }
        }
    }
}
