package org.wepo2021.office.feature.workbench

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.wepo2021.office.core.model.WeMeeting
import org.wepo2021.office.core.util.TimeFormat
import org.wepo2021.office.designsystem.material.WeButton
import org.wepo2021.office.designsystem.material.WeButtonVariant
import org.wepo2021.office.designsystem.material.WeCard
import org.wepo2021.office.designsystem.material.WeChip
import org.wepo2021.office.designsystem.material.WeDivider
import org.wepo2021.office.designsystem.material.WeEmptyState
import org.wepo2021.office.designsystem.material.WeHeader
import org.wepo2021.office.designsystem.material.WeIcon
import org.wepo2021.office.designsystem.material.WeIconButton
import org.wepo2021.office.designsystem.material.WeIcons
import org.wepo2021.office.designsystem.material.WeInlineMessage
import org.wepo2021.office.designsystem.material.WeKeyValueRow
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
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

private val roomCodePattern = Regex("^WEPO-[0-9]+$")

/**
 * 会议：按房间号加入、创建会议与会议列表。
 * 列表按开始时间升序；meId 用于标记「我主持」，调用方拿不到时留空即可。
 */
@Composable
fun MeetingsScreen(
    meetings: List<WeMeeting>,
    onBack: () -> Unit,
    onCreate: (title: String, startIso: String, durationMinutes: Int, password: String?) -> Unit,
    onJoinByCode: (String) -> Unit,
    onOpen: (WeMeeting) -> Unit,
    notice: String?,
    modifier: Modifier = Modifier,
    meId: String = "",
    listState: androidx.compose.foundation.lazy.LazyListState = androidx.compose.foundation.lazy.rememberLazyListState(),
) {
    val colors = WeTheme.colors

    var joinCode by rememberSaveable { mutableStateOf("") }
    var joinError by remember { mutableStateOf<String?>(null) }
    var creating by remember { mutableStateOf(false) }

    val submitJoin: () -> Unit = {
        val code = joinCode.trim().uppercase()
        if (roomCodePattern.matches(code)) {
            joinError = null
            joinCode = ""
            onJoinByCode(code)
        } else {
            joinError = "房间号格式如 WEPO-1234"
        }
    }

    val sorted = meetings.sortedBy { it.startAt }

    WeScreen(
        modifier = modifier,
        header = {
            WeHeader(
                onBack = onBack,
                title = "会议",
                meta = "${meetings.size} 场会议",
                actions = {
                    Row {
                        WeIconButton(label = "创建会议", onClick = { creating = true }) {
                            WeIcon(WeIcons.Plus, contentDescription = null, size = 20.dp, tint = colors.headerInk)
                        }

                    }
                },
            )
        },
    ) {
        Column(Modifier.fillMaxSize().padding(horizontal = 14.dp)) {
            Spacer(Modifier.height(12.dp))
            WeCard {
                WeText(text = "按房间号加入", style = WeTheme.type.headline, color = colors.ink)
                Spacer(Modifier.height(4.dp))
                WeText(
                    text = "输入房间号就能进入，不需要提前报名。",
                    style = WeTheme.type.caption1,
                    color = colors.ink3,
                )
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    WeTextField(
                        value = joinCode,
                        onValueChange = {
                            joinCode = it.uppercase()
                            joinError = null
                        },
                        placeholder = "WEPO-1234",
                        modifier = Modifier.weight(1f),
                        error = joinError,
                        maxLength = 20,
                        imeAction = ImeAction.Done,
                        onImeAction = { submitJoin() },
                    )
                    WeButton(
                        text = "加入",
                        onClick = { submitJoin() },
                        variant = WeButtonVariant.Secondary,
                    )
                }
            }
            if (notice != null) {
                Spacer(Modifier.height(10.dp))
                WeInlineMessage(text = notice)
            }
            Spacer(Modifier.height(14.dp))
            WeSectionLabel(text = "会议列表")
            Spacer(Modifier.height(6.dp))
            if (sorted.isEmpty()) {
                WeEmptyState(
                    title = "还没有会议",
                    hint = "可以创建一场会议，或按房间号加入别人的会议。",
                )
            } else {
                LazyColumn(
                    Modifier.fillMaxSize(),
                    state = listState,
                    contentPadding = PaddingValues(bottom = 24.dp),
                ) {
                    items(sorted, key = { it.id }) { meeting ->
                        MeetingRow(meeting = meeting, hostIsMe = meId.isNotBlank() && meeting.hostId == meId, onOpen = { onOpen(meeting) })
                        WeDivider()
                    }
                }
            }
        }

        if (creating) {
            CreateMeetingSheet(
                onDismiss = { creating = false },
                onSubmit = { title, startIso, durationMinutes, password ->
                    creating = false
                    onCreate(title, startIso, durationMinutes, password)
                },
            )
        }
    }
}

@Composable
private fun MeetingRow(meeting: WeMeeting, hostIsMe: Boolean, onOpen: () -> Unit) {
    val colors = WeTheme.colors
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(WeRadius.r8))
            .pressable(onClick = onOpen, scaleDown = 0.985f)
            .padding(vertical = 12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            WeText(
                text = meeting.title,
                style = WeTheme.type.headline,
                color = colors.ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(8.dp))
            WeChip(
                text = meetingStatusLabel(meeting.status),
                tone = when {
                    meeting.isEnded -> colors.ink3
                    meeting.status == "ongoing" -> colors.blue
                    else -> colors.ink2
                },
            )
        }
        Spacer(Modifier.height(4.dp))
        WeText(
            text = meetingTimeLabel(meeting),
            style = WeTheme.type.caption1,
            color = colors.ink2,
            maxLines = 1,
        )
        Spacer(Modifier.height(2.dp))
        val meta = listOfNotNull(
            meeting.roomCode.ifBlank { null },
            "${meeting.participants.size} 人",
            if (hostIsMe) "我主持" else meeting.hostName.ifBlank { null },
        ).joinToString(" · ")
        WeText(
            text = meta,
            style = WeTheme.type.caption2,
            color = colors.ink3,
            maxLines = 1,
        )
    }
}

/**
 * 创建会议：标题、开始时间、时长、密码与公开范围。
 * 接口只收标题、开始时间、时长与密码，所以「私密」在这里等价于必须设置密码。
 */
@Composable
private fun CreateMeetingSheet(
    onDismiss: () -> Unit,
    onSubmit: (title: String, startIso: String, durationMinutes: Int, password: String?) -> Unit,
) {
    val colors = WeTheme.colors
    var title by remember { mutableStateOf("") }
    var dayIndex by remember { mutableStateOf(0) }
    var hourText by remember { mutableStateOf("") }
    var minuteText by remember { mutableStateOf("") }
    var durationIndex by remember { mutableStateOf(0) }
    var password by remember { mutableStateOf("") }
    var visibilityIndex by remember { mutableStateOf(0) }
    var error by remember { mutableStateOf<String?>(null) }

    val days = listOf("今天", "明天")
    val durations = listOf(30, 45, 60)
    val durationLabels = durations.map { "$it 分钟" }
    val visibilities = listOf("公开", "私密")

    WeSheet(
        onDismiss = onDismiss,
        title = "创建会议",
        subtitle = "填好标题与开始时间，创建后会生成房间号。",
    ) {
        WeTextField(
            value = title,
            onValueChange = { title = it },
            placeholder = "会议标题",
            maxLength = 80,
        )
        Spacer(Modifier.height(12.dp))
        WeSegmented(
            options = days,
            selectedIndex = dayIndex,
            onSelect = { dayIndex = it },
            fillWidth = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            WeTextField(
                value = hourText,
                onValueChange = { hourText = it.filter { char -> char.isDigit() }.take(2) },
                placeholder = "09",
                label = "时",
                keyboardType = KeyboardType.Number,
                modifier = Modifier.weight(1f),
            )
            WeTextField(
                value = minuteText,
                onValueChange = { minuteText = it.filter { char -> char.isDigit() }.take(2) },
                placeholder = "30",
                label = "分",
                keyboardType = KeyboardType.Number,
                modifier = Modifier.weight(1f),
            )
        }
        Spacer(Modifier.height(12.dp))
        WeText(
            text = "时长",
            style = WeTheme.type.caption1.copy(letterSpacing = 0.6.sp),
            color = colors.ink3,
        )
        Spacer(Modifier.height(6.dp))
        WeSegmented(
            options = durationLabels,
            selectedIndex = durationIndex,
            onSelect = { durationIndex = it },
            fillWidth = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(12.dp))
        WeTextField(
            value = password,
            onValueChange = { password = it },
            placeholder = if (visibilityIndex == 1) "至少 4 位" else "可不填",
            label = "密码",
            maxLength = 32,
        )
        Spacer(Modifier.height(12.dp))
        WeText(
            text = "谁能加入",
            style = WeTheme.type.caption1.copy(letterSpacing = 0.6.sp),
            color = colors.ink3,
        )
        Spacer(Modifier.height(6.dp))
        WeSegmented(
            options = visibilities,
            selectedIndex = visibilityIndex,
            onSelect = { visibilityIndex = it },
            fillWidth = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(6.dp))
        WeText(
            text = if (visibilityIndex == 1) {
                "私密会议必须设置密码，其他人凭密码加入。"
            } else {
                "公开会议同公司可见，密码可以不填。"
            },
            style = WeTheme.type.caption2,
            color = colors.ink3,
        )
        error?.let {
            Spacer(Modifier.height(10.dp))
            WeInlineMessage(text = it)
        }
        Spacer(Modifier.height(14.dp))
        WeButton(
            text = "创建会议",
            onClick = {
                val hour = hourText.toIntOrNull()
                val minute = minuteText.toIntOrNull()
                val trimmedPassword = password.trim()
                if (title.isBlank()) {
                    error = "请填写会议标题。"
                } else if (hour == null || hour !in 0..23 || minute == null || minute !in 0..59) {
                    error = "时间请填 0 到 23 时、0 到 59 分。"
                } else if ((visibilityIndex == 1 || trimmedPassword.isNotEmpty()) && trimmedPassword.length < 4) {
                    error = if (visibilityIndex == 1) {
                        "私密会议需要设置至少 4 位密码。"
                    } else {
                        "密码至少 4 位，或留空不设密码。"
                    }
                } else {
                    error = null
                    val start = LocalDateTime.of(
                        LocalDate.now().plusDays(dayIndex.toLong()),
                        LocalTime.of(hour, minute),
                    )
                    onSubmit(
                        title.trim(),
                        start.atZone(ZoneId.systemDefault()).toOffsetDateTime().toString(),
                        durations[durationIndex],
                        trimmedPassword.ifBlank { null },
                    )
                }
            },
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(8.dp))
    }
}

/**
 * 会议详情：房间号、时间、主持人、参会人数、聊天与底部动作。
 * 成员只显示人数，模型里没有参会的姓名。
 */
@Composable
fun MeetingDetailScreen(
    meeting: WeMeeting?,
    chat: List<String>,
    busy: Boolean,
    notice: String?,
    onBack: () -> Unit,
    onJoin: () -> Unit,
    onSendChat: (String) -> Unit,
    onEnd: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = WeTheme.colors
    val context = LocalContext.current
    var draft by remember { mutableStateOf("") }

    WeScreen(
        modifier = modifier,
        header = {
            WeHeader(
                onBack = onBack,
                title = "会议详情",
                meta = meeting?.let { meetingStatusLabel(it.status) },
            )
        },
    ) {
        if (meeting == null) {
            WeEmptyState(title = "会议不存在", hint = "这场会议可能已经被删除。")
            return@WeScreen
        }
        Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
            Spacer(Modifier.height(14.dp))
            WeText(text = meeting.title, style = WeTheme.type.title2, color = colors.ink, maxLines = 2)
            Spacer(Modifier.height(10.dp))
            WeCard(padding = PaddingValues(horizontal = 14.dp, vertical = 12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        WeText(
                            text = "房间号",
                            style = WeTheme.type.caption2.copy(letterSpacing = 1.2.sp),
                            color = colors.ink3,
                        )
                        Spacer(Modifier.height(3.dp))
                        WeText(
                            text = meeting.roomCode.ifBlank { "还没生成" },
                            style = WeTheme.type.title1.copy(fontFamily = FontFamily.Monospace),
                            color = colors.ink,
                        )
                    }
                    Box(
                        Modifier
                            .defaultMinSize(minWidth = WeSpace.touch, minHeight = WeSpace.touch)
                            .clip(RoundedCornerShape(WeRadius.r10))
                            .background(colors.surfaceSunken)
                            .pressable(
                                onClick = { copyRoomCode(context, meeting.roomCode) },
                                enabled = meeting.roomCode.isNotBlank(),
                            )
                            .padding(horizontal = 12.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        WeText(
                            text = "复制",
                            style = WeTheme.type.callout,
                            color = if (meeting.roomCode.isNotBlank()) colors.ink else colors.ink3,
                        )
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            WeKeyValueRow(key = "时间", value = meetingTimeLabel(meeting))
            WeKeyValueRow(key = "主持人", value = meeting.hostName.ifBlank { "没记录" })
            WeKeyValueRow(key = "参会", value = "${meeting.participants.size} 人 · 含你")
            if (meeting.hasPassword) {
                WeKeyValueRow(key = "密码", value = "已设置，加入时需要用")
            }
            if (notice != null) {
                Spacer(Modifier.height(10.dp))
                WeInlineMessage(text = notice)
            }
            Spacer(Modifier.height(14.dp))
            WeSectionLabel(text = "聊天")
            Spacer(Modifier.height(6.dp))
            Box(Modifier.weight(1f).fillMaxWidth()) {
                if (chat.isEmpty()) {
                    WeText(
                        text = "还没有人发言。",
                        style = WeTheme.type.caption1,
                        color = colors.ink3,
                        modifier = Modifier.padding(vertical = 10.dp),
                    )
                } else {
                    LazyColumn(
                        Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(bottom = 8.dp),
                    ) {
                        items(chat) { line ->
                            WeText(
                                text = line,
                                style = WeTheme.type.subhead,
                                color = colors.ink,
                                modifier = Modifier.fillMaxWidth().padding(vertical = 5.dp),
                            )
                        }
                    }
                }
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                WeTextField(
                    value = draft,
                    onValueChange = { draft = it },
                    placeholder = "输入内容",
                    modifier = Modifier.weight(1f),
                    maxLength = 500,
                    imeAction = ImeAction.Send,
                    onImeAction = {
                        val text = draft.trim()
                        if (text.isNotEmpty() && !busy) {
                            draft = ""
                            onSendChat(text)
                        }
                    },
                )
                WeButton(
                    text = "发送",
                    onClick = {
                        val text = draft.trim()
                        draft = ""
                        onSendChat(text)
                    },
                    enabled = draft.isNotBlank() && !busy,
                    variant = WeButtonVariant.Secondary,
                    modifier = Modifier.width(88.dp),
                )
            }
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                WeButton(
                    text = if (meeting.isEnded) "会议已结束" else "加入会议",
                    onClick = onJoin,
                    enabled = !busy && !meeting.isEnded,
                    modifier = Modifier.weight(1f),
                )
                WeButton(
                    text = "结束会议",
                    onClick = onEnd,
                    variant = WeButtonVariant.Secondary,
                    enabled = !busy && !meeting.isEnded,
                    modifier = Modifier.weight(1f),
                )
            }
            Spacer(Modifier.height(14.dp))
        }
    }
}

private fun meetingStatusLabel(status: String): String = when (status) {
    "ongoing" -> "进行中"
    "ended" -> "已结束"
    else -> "未开始"
}

private fun meetingTimeLabel(meeting: WeMeeting): String {
    val start = TimeFormat.time(meeting.startAt)
    val end = TimeFormat.time(meeting.endAt)
    return when {
        start.isBlank() -> "时间待定"
        end.isBlank() -> "$start · ${meeting.durationMinutes} 分钟"
        else -> "$start – $end · ${meeting.durationMinutes} 分钟"
    }
}

private fun copyRoomCode(context: Context, roomCode: String) {
    if (roomCode.isBlank()) return
    val manager = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
    manager.setPrimaryClip(ClipData.newPlainText("会议房间号", roomCode))
}
