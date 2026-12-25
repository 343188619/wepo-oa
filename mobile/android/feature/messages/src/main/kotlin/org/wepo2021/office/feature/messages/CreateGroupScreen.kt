package org.wepo2021.office.feature.messages

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import org.wepo2021.office.core.model.WeUser
import org.wepo2021.office.designsystem.i18n.LocalStrings
import org.wepo2021.office.designsystem.i18n.ZhStrings
import org.wepo2021.office.designsystem.material.WeAvatar
import org.wepo2021.office.designsystem.material.WeButton
import org.wepo2021.office.designsystem.material.WeCheckbox
import org.wepo2021.office.designsystem.material.WeHeader
import org.wepo2021.office.designsystem.material.WeIcon
import org.wepo2021.office.designsystem.material.WeIconButton
import org.wepo2021.office.designsystem.material.WeIcons
import org.wepo2021.office.designsystem.material.WeInlineMessage
import org.wepo2021.office.designsystem.material.WeScreen
import org.wepo2021.office.designsystem.material.WeText
import org.wepo2021.office.designsystem.material.WeTextField
import org.wepo2021.office.designsystem.material.pressable
import org.wepo2021.office.designsystem.theme.WeTheme

/** 新建群聊：命名 + 勾选同事，至少选 1 人。 */
@Composable
fun CreateGroupScreen(
    candidates: List<WeUser>,
    meId: String,
    onBack: () -> Unit,
    onCreate: (name: String, memberIds: List<String>) -> Unit,
    busy: Boolean = false,
    error: String? = null,
    modifier: Modifier = Modifier,
) {
    val zh = LocalStrings.current === ZhStrings
    val colors = WeTheme.colors
    var name by remember { mutableStateOf("") }
    var search by remember { mutableStateOf("") }
    var selected by remember { mutableStateOf(setOf<String>()) }
    val pool = remember(candidates, meId, search) {
        candidates.filter { it.id != meId && it.role != "bot" }.filter { user ->
            val q = search.trim()
            q.isEmpty() ||
                user.name.contains(q, ignoreCase = true) ||
                user.title?.contains(q, ignoreCase = true) == true ||
                user.deptName?.contains(q, ignoreCase = true) == true ||
                user.employeeNo?.contains(q, ignoreCase = true) == true
        }
    }

    WeScreen(
        modifier = modifier,
        header = {
            WeHeader(
                onBack = onBack,
                title = if (zh) "新建群聊" else "New group",
                meta = if (zh) "已选 ${selected.size} 人" else "${selected.size} selected",
            )
        },
    ) {
        Column(Modifier.fillMaxSize().padding(horizontal = 14.dp)) {
            Spacer(Modifier.height(12.dp))
            WeTextField(
                value = name,
                onValueChange = { name = it.take(30) },
                placeholder = if (zh) "群聊名称（可不填）" else "Group name (optional)",
                label = if (zh) "名称" else "Name",
                maxLength = 30,
            )
            Spacer(Modifier.height(10.dp))
            WeTextField(
                value = search,
                onValueChange = { search = it.take(30) },
                placeholder = if (zh) "搜索姓名、职务或部门" else "Search name, title or department",
                label = if (zh) "搜索成员" else "Search members",
                maxLength = 30,
            )
            Spacer(Modifier.height(10.dp))
            if (!error.isNullOrBlank()) {
                WeInlineMessage(text = error)
                Spacer(Modifier.height(8.dp))
            }
            LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(vertical = 6.dp)) {
                if (pool.isEmpty()) {
                    item {
                        WeText(
                            text = if (zh) "没有匹配的成员" else "No matching members",
                            style = WeTheme.type.caption1,
                            color = colors.ink3,
                            modifier = Modifier.padding(vertical = 16.dp),
                        )
                    }
                }
                items(pool, key = { it.id }) { user ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .pressable(onClick = {
                                selected = if (selected.contains(user.id)) selected - user.id else selected + user.id
                            })
                            .padding(horizontal = 4.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        WeAvatar(name = user.name, size = 36.dp, url = user.avatarUrl, online = user.online)
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                WeText(
                                    text = user.name,
                                    style = WeTheme.type.callout,
                                    color = colors.ink,
                                    modifier = Modifier.weight(1f, fill = false),
                                )
                                if (user.verified) {
                                    Spacer(Modifier.width(4.dp))
                                    org.wepo2021.office.designsystem.material.WeVerifiedBadge(14.dp)
                                }
                            }
                            val sub = listOfNotNull(user.title, user.deptName).joinToString(" · ")
                            if (sub.isNotBlank()) {
                                WeText(text = sub, style = WeTheme.type.caption2, color = colors.ink3)
                            }
                        }
                        WeCheckbox(checked = selected.contains(user.id), onCheckedChange = {
                            selected = if (it) selected + user.id else selected - user.id
                        })
                    }
                }
            }
            WeButton(
                text = if (zh) "创建群聊" else "Create group",
                onClick = {
                    val finalName = name.trim().ifBlank {
                        candidates.filter { selected.contains(it.id) }.joinToString("、") { it.name }
                            .take(30).ifBlank { if (zh) "群聊" else "Group" }
                    }
                    onCreate(finalName, selected.toList())
                },
                enabled = selected.isNotEmpty() && !busy,
                loading = busy,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(20.dp))
        }
    }
}
