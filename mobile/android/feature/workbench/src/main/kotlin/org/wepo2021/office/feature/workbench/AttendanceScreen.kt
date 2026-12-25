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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.wepo2021.office.core.model.WeAttendanceRecord
import org.wepo2021.office.designsystem.i18n.LocalStrings
import org.wepo2021.office.designsystem.i18n.ZhStrings
import org.wepo2021.office.designsystem.material.WeButton
import org.wepo2021.office.designsystem.material.WeButtonVariant
import org.wepo2021.office.designsystem.material.pressable
import org.wepo2021.office.designsystem.material.WeChip
import org.wepo2021.office.designsystem.material.WeEmptyState
import org.wepo2021.office.designsystem.material.WeHeader
import org.wepo2021.office.designsystem.material.WeIcon
import org.wepo2021.office.designsystem.material.WeIconButton
import org.wepo2021.office.designsystem.material.WeIcons
import org.wepo2021.office.designsystem.material.WeInlineMessage
import org.wepo2021.office.designsystem.material.WeScreen
import org.wepo2021.office.designsystem.material.WeSwitch
import org.wepo2021.office.designsystem.material.WeText
import org.wepo2021.office.designsystem.theme.WeTheme
import org.wepo2021.office.designsystem.token.WeRadius

/**
 * 考勤：真实定位、外勤开关、今日状态与历史记录。
 * 规则（服务端）：非外勤必须有经纬度且在办公区半径内；下班必须先有上班记录；09:00 之后记迟到。
 */
@Composable
fun AttendanceScreen(
    today: WeAttendanceRecord?,
    records: List<WeAttendanceRecord>,
    fieldMode: Boolean,
    locationLabel: String?,
    locationDenied: Boolean,
    submitting: Boolean,
    error: String?,
    onFieldModeChange: (Boolean) -> Unit,
    onRequestLocation: () -> Unit,
    onClock: (String) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = WeTheme.colors
    val zh = LocalStrings.current === ZhStrings

    WeScreen(
        modifier = modifier,
        header = {
            WeHeader(
                onBack = onBack,
                title = if (zh) "考勤打卡" else "Attendance",
                meta = if (zh) "非外勤需在办公区范围内" else "Office check-in needs to be on site",
            )
        },
    ) {
        Column(Modifier.fillMaxSize().padding(horizontal = 14.dp)) {
            Spacer(Modifier.height(14.dp))
            Box(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(WeRadius.r12))
                    .background(colors.surface)
                    .padding(16.dp),
            ) {
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        WeText(
                            text = if (zh) "今日" else "Today",
                            style = WeTheme.type.caption1.copy(letterSpacing = 1.2.sp),
                            color = colors.ink3,
                        )
                        Spacer(Modifier.weight(1f))
                        today?.let {
                            WeChip(
                                text = it.status,
                                tone = when {
                                    it.status.contains("迟到") -> colors.danger
                                    it.clockIn != null -> colors.blue
                                    else -> colors.ink3
                                },
                            )
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    Row {
                        ClockBlock(
                            label = if (zh) "上班" else "In",
                            value = today?.clockIn,
                            modifier = Modifier.weight(1f),
                        )
                        Box(Modifier.width(1.dp).height(44.dp).background(colors.line))
                        ClockBlock(
                            label = if (zh) "下班" else "Out",
                            value = today?.clockOut,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    today?.location?.let {
                        Spacer(Modifier.height(10.dp))
                        WeText(text = it, style = WeTheme.type.caption2, color = colors.ink3)
                    }
                }
            }

            Spacer(Modifier.height(12.dp))
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(WeRadius.r10))
                    .background(colors.surface)
                    .padding(start = 14.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    WeText(
                        text = if (zh) "外勤打卡" else "Field check-in",
                        style = WeTheme.type.callout,
                        color = colors.ink,
                    )
                    WeText(
                        text = if (zh) "不在办公区时打开，仍会记录真实定位" else "Use outside the office; location is still recorded",
                        style = WeTheme.type.caption2,
                        color = colors.ink3,
                    )
                }
                WeSwitch(checked = fieldMode, onCheckedChange = onFieldModeChange)
            }

            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                WeIcon(
                    WeIcons.Location,
                    contentDescription = null,
                    size = 14.dp,
                    tint = if (locationDenied) colors.danger else colors.ink2,
                )
                Spacer(Modifier.width(6.dp))
                WeText(
                    text = locationLabel ?: if (zh) "还没取到定位" else "No location yet",
                    style = WeTheme.type.caption1,
                    color = if (locationDenied) colors.danger else colors.ink2,
                    modifier = Modifier.weight(1f),
                )
                WeText(
                    text = if (zh) "重新定位" else "Locate",
                    style = WeTheme.type.caption1,
                    color = colors.header,
                    modifier = Modifier
                        .clickableNoRipple(onRequestLocation)
                        .padding(6.dp),
                )
            }

            if (error != null) {
                Spacer(Modifier.height(10.dp))
                WeInlineMessage(text = error)
            }

            Spacer(Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                WeButton(
                    text = if (zh) "上班打卡" else "Clock in",
                    onClick = { onClock("in") },
                    enabled = !submitting && today?.clockIn == null,
                    loading = submitting && today?.clockIn == null,
                    modifier = Modifier.weight(1f),
                )
                WeButton(
                    text = if (zh) "下班打卡" else "Clock out",
                    onClick = { onClock("out") },
                    enabled = !submitting && today?.clockIn != null && today?.clockOut == null,
                    variant = WeButtonVariant.Secondary,
                    modifier = Modifier.weight(1f),
                )
            }

            Spacer(Modifier.height(18.dp))
            WeText(
                text = if (zh) "打卡记录" else "Records",
                style = WeTheme.type.caption1,
                color = colors.ink3,
            )
            Spacer(Modifier.height(6.dp))
            if (records.isEmpty()) {
                WeEmptyState(
                    title = if (zh) "还没有打卡记录" else "No records yet",
                    hint = if (zh) "今天上班打卡后会出现在这里。" else "Your check-ins will show up here.",
                )
            } else {
                val recordsListState = org.wepo2021.office.designsystem.material.rememberStoredLazyListState("attendance-records")
                LazyColumn(
                    state = recordsListState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = 24.dp),
                ) {
                    items(records, key = { it.id }) { record ->
                        Row(
                            Modifier.fillMaxWidth().padding(vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                WeText(text = record.date, style = WeTheme.type.subhead, color = colors.ink)
                                val sub = listOfNotNull(record.location, record.method).joinToString(" · ")
                                if (sub.isNotBlank()) {
                                    WeText(
                                        text = sub,
                                        style = WeTheme.type.caption2,
                                        color = colors.ink3,
                                        maxLines = 1,
                                    )
                                }
                            }
                            WeText(
                                text = listOfNotNull(record.clockIn, record.clockOut).joinToString("  →  "),
                                style = WeTheme.type.caption1,
                                color = colors.ink2,
                            )
                        }
                        Box(Modifier.fillMaxWidth().height(1.dp).background(colors.line.copy(alpha = 0.6f)))
                    }
                }
            }
        }
    }
}

@Composable
private fun ClockBlock(label: String, value: String?, modifier: Modifier = Modifier) {
    val colors = WeTheme.colors
    Column(modifier.padding(vertical = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        WeText(
            text = value ?: "--:--",
            style = WeTheme.type.title2,
            color = if (value == null) colors.ink3 else colors.ink,
        )
        Spacer(Modifier.height(3.dp))
        WeText(text = label, style = WeTheme.type.caption2, color = colors.ink3)
    }
}

@Composable
private fun Modifier.clickableNoRipple(onClick: () -> Unit): Modifier =
    this.pressable(onClick = onClick)

@Suppress("unused")
private val circle = CircleShape
