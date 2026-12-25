package org.wepo2021.office.navigation

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import org.wepo2021.office.core.AppContainer
import org.wepo2021.office.core.model.AppReleasePolicy
import org.wepo2021.office.core.model.WeUser
import org.wepo2021.office.core.net.ApiResult
import org.wepo2021.office.core.ui.WeToast
import org.wepo2021.office.designsystem.material.WeAvatar
import org.wepo2021.office.designsystem.material.WeButton
import org.wepo2021.office.designsystem.material.WeButtonVariant
import org.wepo2021.office.designsystem.material.WeIcon
import org.wepo2021.office.designsystem.material.WeIcons
import org.wepo2021.office.designsystem.material.WeSheet
import org.wepo2021.office.designsystem.material.WeText
import org.wepo2021.office.designsystem.material.WeTextField
import org.wepo2021.office.designsystem.material.pressable
import org.wepo2021.office.designsystem.theme.WeTheme
import org.wepo2021.office.designsystem.token.WeRadius

/**
 * 管理后台 · 版本策略：
 * - 最低可用版本：低于该版本的客户端收到更新后必须强制更新；高于等于该版本为可选更新；
 * - 最高可用版本：超出该版本的客户端不可用（0 表示不限制）；
 * - 推送名单：仅名单内成员的网络请求会拿到更新，留空表示全员推送。
 */
@Composable
internal fun ReleasePolicyPanel(
    container: AppContainer,
    members: List<WeUser>,
    zh: Boolean,
    refreshKey: Int = 0,
) {
    val colors = WeTheme.colors
    val scope = rememberCoroutineScope()
    var policy by remember { mutableStateOf(AppReleasePolicy()) }
    var minInput by remember { mutableStateOf("") }
    var maxInput by remember { mutableStateOf("") }
    var pushAll by remember { mutableStateOf(true) }
    var selectedTargets by remember { mutableStateOf<Set<String>>(emptySet()) }
    var pickerOpen by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var loadedOnce by remember { mutableStateOf(false) }

    LaunchedEffect(refreshKey) {
        loading = true
        when (val r = container.admin.appReleasePolicy()) {
            is ApiResult.Ok -> {
                val p = r.value
                policy = p
                if (!loadedOnce) {
                    minInput = p.minSupportedVersionCode.toString()
                    maxInput = p.maxSupportedVersionCode.toString()
                    pushAll = p.targetsAll
                    selectedTargets = p.targetUserIds.toSet()
                    loadedOnce = true
                }
                error = null
            }
            is ApiResult.Err -> error = r.error.serverMessage.orEmpty().ifBlank { if (zh) "版本配置加载失败" else "Failed to load release policy" }
        }
        loading = false
    }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(bottom = 110.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        // 当前线上版本
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(WeRadius.r12))
                .background(colors.surface)
                .padding(12.dp),
        ) {
            WeText(if (zh) "当前线上版本" else "Current release", style = WeTheme.type.caption2, color = colors.ink3)
            Spacer(Modifier.height(3.dp))
            WeText(
                text = if (policy.versionName.isBlank()) "—" else "${policy.versionName}（${policy.versionCode}）",
                style = WeTheme.type.title3.copy(fontWeight = FontWeight.SemiBold),
                color = colors.ink,
            )
            if (policy.notes.isNotBlank()) {
                Spacer(Modifier.height(5.dp))
                WeText(policy.notes, style = WeTheme.type.caption1, color = colors.ink2, maxLines = 4, overflow = TextOverflow.Ellipsis)
            }
        }

        // 版本可用范围
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(WeRadius.r12))
                .background(colors.surface)
                .padding(12.dp),
        ) {
            WeText(if (zh) "版本可用范围" else "Version range", style = WeTheme.type.subhead.copy(fontWeight = FontWeight.SemiBold), color = colors.ink)
            Spacer(Modifier.height(8.dp))
            WeTextField(
                value = minInput,
                onValueChange = { minInput = it.filter(Char::isDigit).take(10) },
                placeholder = if (zh) "最低可用版本，例如 2026122304" else "Minimum usable version",
                label = if (zh) "最低可用版本（低于该版本强制更新）" else "Minimum usable version",
                keyboardType = KeyboardType.Number,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(8.dp))
            WeTextField(
                value = maxInput,
                onValueChange = { maxInput = it.filter(Char::isDigit).take(10) },
                placeholder = if (zh) "最高可用版本，0 表示不限制" else "Maximum usable version, 0 = unlimited",
                label = if (zh) "最高可用版本（0 表示不限制）" else "Maximum usable version (0 = unlimited)",
                keyboardType = KeyboardType.Number,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(6.dp))
            WeText(
                if (zh) "规则：当前版本低于最低可用版本时收到更新必须强制更新；处于可用范围内时为可选更新；超出最高可用版本时同样强制更新。" else "Below minimum: forced update. Within range: optional update. Above maximum: forced update.",
                style = WeTheme.type.caption2,
                color = colors.ink3,
            )
        }

        // 推送名单
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(WeRadius.r12))
                .background(colors.surface)
                .padding(12.dp),
        ) {
            WeText(if (zh) "更新推送名单" else "Update recipients", style = WeTheme.type.subhead.copy(fontWeight = FontWeight.SemiBold), color = colors.ink)
            Spacer(Modifier.height(4.dp))
            WeText(
                if (zh) "仅名单内的成员会收到更新；不在名单内的成员无法收到更新，除非后续版本将其重新加入。" else "Only listed members receive updates. Others won't get updates until added back in a later version.",
                style = WeTheme.type.caption2,
                color = colors.ink3,
            )
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ModeChip(
                    text = if (zh) "全员推送" else "All members",
                    active = pushAll,
                    modifier = Modifier.weight(1f),
                    onClick = { pushAll = true; selectedTargets = emptySet() },
                )
                ModeChip(
                    text = if (zh) "指定成员" else "Selected members",
                    active = !pushAll,
                    modifier = Modifier.weight(1f),
                    onClick = { pushAll = false },
                )
            }
            if (!pushAll) {
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    WeText(
                        if (zh) "已选 ${selectedTargets.size} 人" else "${selectedTargets.size} selected",
                        style = WeTheme.type.caption1,
                        color = if (selectedTargets.isEmpty()) colors.danger else colors.ink2,
                        modifier = Modifier.weight(1f),
                    )
                    WeButton(
                        text = if (zh) "选择成员" else "Select",
                        onClick = { pickerOpen = true },
                        variant = WeButtonVariant.Secondary,
                    )
                }
                if (selectedTargets.isNotEmpty()) {
                    Spacer(Modifier.height(6.dp))
                    val names = selectedTargets.mapNotNull { id -> members.firstOrNull { it.id == id }?.name }
                    WeText(
                        names.take(12).joinToString("、") + if (names.size > 12) "…" else "",
                        style = WeTheme.type.caption2,
                        color = colors.ink3,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                    )
                } else {
                    Spacer(Modifier.height(4.dp))
                    WeText(
                        if (zh) "指定成员模式至少选择 1 人，否则无法保存" else "Select at least one member",
                        style = WeTheme.type.caption2,
                        color = colors.danger,
                    )
                }
            }
        }

        error?.let { msg ->
            WeText(msg, style = WeTheme.type.caption1, color = colors.danger, modifier = Modifier.padding(horizontal = 4.dp))
        }

        WeButton(
            text = if (saving) (if (zh) "正在保存…" else "Saving…") else if (zh) "保存版本策略" else "Save policy",
            onClick = {
                if (saving) return@WeButton
                val min = minInput.trim().toIntOrNull()
                val max = maxInput.trim().toIntOrNull() ?: 0
                if (min == null || min < 1) {
                    error = if (zh) "最低可用版本必须为正整数" else "Minimum version must be a positive integer"
                    return@WeButton
                }
                if (max < 0 || (max > 0 && max < min)) {
                    error = if (zh) "最高可用版本不能低于最低可用版本（0 表示不限制）" else "Maximum version must be 0 or >= minimum"
                    return@WeButton
                }
                if (!pushAll && selectedTargets.isEmpty()) {
                    error = if (zh) "指定成员模式至少选择 1 人" else "Select at least one member"
                    return@WeButton
                }
                saving = true
                scope.launch {
                    val targets = if (pushAll) emptyList() else selectedTargets.toList()
                    when (val r = container.admin.updateAppPolicy(min, max, targets)) {
                        is ApiResult.Ok -> {
                            policy = r.value
                            error = null
                            WeToast.success(if (zh) "版本策略已保存并下发" else "Policy saved")
                        }
                        is ApiResult.Err -> {
                            val msg = r.error.serverMessage.orEmpty().ifBlank { if (zh) "保存失败" else "Save failed" }
                            error = msg
                            WeToast.error(msg)
                        }
                    }
                    saving = false
                }
            },
            enabled = !saving && !loading,
            modifier = Modifier.fillMaxWidth(),
        )
    }

    if (pickerOpen) {
        MemberMultiPickerSheet(
            members = members,
            selected = selectedTargets,
            zh = zh,
            onDismiss = { pickerOpen = false },
            onDone = { next ->
                selectedTargets = next
                pickerOpen = false
            },
        )
    }
}

@Composable
private fun ModeChip(
    text: String,
    active: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val colors = WeTheme.colors
    Box(
        modifier
            .clip(RoundedCornerShape(WeRadius.r10))
            .background(if (active) colors.accent else colors.surfaceSunken)
            .pressable(onClick = onClick)
            .padding(vertical = 9.dp, horizontal = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        WeText(
            text,
            style = WeTheme.type.caption1.copy(fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal),
            color = if (active) colors.accentInk else colors.ink2,
            maxLines = 1,
        )
    }
}

@Composable
private fun MemberMultiPickerSheet(
    members: List<WeUser>,
    selected: Set<String>,
    zh: Boolean,
    onDismiss: () -> Unit,
    onDone: (Set<String>) -> Unit,
) {
    val colors = WeTheme.colors
    var query by remember { mutableStateOf("") }
    var picked by remember { mutableStateOf(selected) }
    val filtered = remember(members, query) {
        val q = query.trim()
        if (q.isBlank()) members else members.filter {
            it.name.contains(q, true) || it.title.orEmpty().contains(q, true) ||
                it.deptName.orEmpty().contains(q, true) || it.employeeNo.orEmpty().contains(q, true)
        }
    }
    WeSheet(
        onDismiss = onDismiss,
        title = if (zh) "选择推送名单" else "Choose recipients",
        subtitle = if (zh) "已选 ${picked.size} 人" else "${picked.size} selected",
    ) {
        WeTextField(
            value = query,
            onValueChange = { query = it },
            placeholder = if (zh) "搜索姓名、职位、部门或工号" else "Search name, title, department or ID",
            leading = { WeIcon(WeIcons.Search, contentDescription = null, size = 15.dp, tint = colors.ink3) },
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(6.dp))
        LazyColumn(Modifier.heightIn(max = 360.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            items(filtered, key = { it.id }) { user ->
                val checked = picked.contains(user.id)
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(WeRadius.r10))
                        .background(if (checked) colors.accentSoft.copy(alpha = 0.45f) else Color.Transparent)
                        .pressable(onClick = {
                            picked = if (checked) picked - user.id else picked + user.id
                        })
                        .padding(horizontal = 6.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        Modifier
                            .size(20.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(if (checked) colors.accent else colors.surfaceSunken)
                            .border(1.dp, if (checked) colors.accent else colors.line, RoundedCornerShape(6.dp)),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (checked) WeIcon(WeIcons.Check, contentDescription = null, size = 13.dp, tint = colors.accentInk)
                    }
                    Spacer(Modifier.width(8.dp))
                    WeAvatar(name = user.name, size = 28.dp, url = user.avatarUrl)
                    Spacer(Modifier.width(8.dp))
                    Column(Modifier.weight(1f)) {
                        WeText(user.name, style = WeTheme.type.callout, color = colors.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        WeText(
                            listOfNotNull(user.deptName, user.title).filter { it.isNotBlank() }.joinToString(" · "),
                            style = WeTheme.type.caption2,
                            color = colors.ink3,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        WeButton(
            text = if (zh) "确定（已选 ${picked.size} 人）" else "Confirm (${picked.size})",
            onClick = { onDone(picked) },
            modifier = Modifier.fillMaxWidth(),
        )
    }
}
