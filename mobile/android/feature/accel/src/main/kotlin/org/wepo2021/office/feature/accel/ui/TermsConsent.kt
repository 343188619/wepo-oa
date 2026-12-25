package org.wepo2021.office.feature.accel.ui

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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import org.wepo2021.office.designsystem.material.WeIcon
import org.wepo2021.office.designsystem.material.WeIcons
import org.wepo2021.office.designsystem.material.pressable
import org.wepo2021.office.designsystem.material.WeText
import org.wepo2021.office.designsystem.theme.WeTheme
import org.wepo2021.office.feature.accel.data.TermsInfo

/**
 * 全球加速使用条款同意弹窗（依据参考 TermsConsent.kt 移植，配色改为应用品牌深祖母绿 + 砂金）。
 * readOnly 为 true 时只展示正文（用于事后查阅），不要求再次勾选。
 */
@Composable
fun TermsConsentDialog(
    info: TermsInfo,
    zh: Boolean,
    readOnly: Boolean = false,
    submitting: Boolean = false,
    onAgree: () -> Unit,
    onClose: () -> Unit,
) {
    var agreed by remember(info.version) { mutableStateOf(readOnly || info.accepted) }
    val sand = Color(0xFFE9C57C)
    val mint = Color(0xFF8FE3BC)
    val ink = Color(0xFF0F1E17)
    val muted = Color(0xFF9FB3A8)

    Dialog(
        onDismissRequest = { if (readOnly) onClose() },
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
            dismissOnBackPress = readOnly,
            dismissOnClickOutside = false,
        ),
    ) {
        org.wepo2021.office.designsystem.material.ConfigureWeEdgeToEdgeWindow()
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xF204100B))
                .padding(horizontal = 14.dp, vertical = 18.dp),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(22.dp))
                    .background(Brush.verticalGradient(listOf(Color(0xFF17352A), Color(0xFF0B1C16))))
                    .border(1.dp, sand.copy(alpha = 0.32f), RoundedCornerShape(22.dp))
                    .padding(18.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier
                            .width(3.dp)
                            .height(20.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(Brush.verticalGradient(listOf(sand, mint))),
                    )
                    Spacer(Modifier.width(9.dp))
                    Column(Modifier.weight(1f)) {
                        WeText(
                            text = info.title.ifBlank { if (zh) "全球加速使用条款与责任声明" else "Global Acceleration Terms" },
                            style = WeTheme.type.headline,
                            color = Color.White,
                            maxLines = 2,
                        )
                        WeText(
                            text = if (zh) "版本 ${info.version} · 请逐条阅读后再继续使用" else "Version ${info.version} · Read before continuing",
                            style = WeTheme.type.caption2,
                            color = Color(0x99FFFFFF),
                        )
                    }
                    if (!readOnly) {
                        Box(
                            Modifier
                                .clip(RoundedCornerShape(9.dp))
                                .background(Color(0x33E9C57C))
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                        ) {
                            WeText(
                                text = if (zh) "必读" else "Required",
                                style = WeTheme.type.caption2.copy(fontWeight = FontWeight.Bold),
                                color = sand,
                            )
                        }
                    }
                }

                Spacer(Modifier.height(12.dp))

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                        .heightIn(max = 430.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0x14FFFFFF))
                        .verticalScroll(rememberScrollState())
                        .padding(14.dp),
                ) {
                    info.body.split("\n").forEach { line ->
                        val trimmed = line.trim()
                        val heading = trimmed.startsWith("【") ||
                            Regex("^[一二三四五六七八九十]+、").containsMatchIn(trimmed)
                        WeText(
                            text = line,
                            style = WeTheme.type.footnote.copy(
                                fontSize = if (heading) 13.5.sp else 12.5.sp,
                                lineHeight = 20.sp,
                                fontWeight = if (heading) FontWeight.Bold else FontWeight.Normal,
                            ),
                            color = if (heading) Color(0xFFEAF3E9) else Color(0xD9FFFFFF),
                            modifier = Modifier.padding(bottom = 6.dp),
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                }

                if (!readOnly) {
                    Spacer(Modifier.height(12.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (agreed) Color(0x1F8FE3BC) else Color(0x10FFFFFF))
                            .pressable(onClick = { agreed = !agreed })
                            .padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            Modifier
                                .size(22.dp)
                                .clip(CircleShape)
                                .background(if (agreed) mint else Color.Transparent)
                                .border(1.5.dp, if (agreed) mint else Color(0x66FFFFFF), CircleShape),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (agreed) WeIcon(WeIcons.Check, contentDescription = null, size = 14.dp, tint = ink)
                        }
                        Spacer(Modifier.width(10.dp))
                        WeText(
                            text = if (zh) {
                                "我已完整阅读并同意上述全部条款，理解并接受免责约定；承诺仅将本服务用于全球生态协作相关用途，绝不用于任何违法违规用途。"
                            } else {
                                "I have read and agree to all terms above, understand the disclaimer, and will use this service only for lawful global collaboration."
                            },
                            style = WeTheme.type.caption1.copy(lineHeight = 17.sp),
                            color = Color(0xE6FFFFFF),
                            modifier = Modifier.weight(1f),
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    WeText(
                        text = if (zh) "你的同意记录（账号、条款版本、时间、IP）将留存备查。" else "Your consent record (account, version, time, IP) will be kept for audit.",
                        style = WeTheme.type.caption2,
                        color = muted,
                    )
                }

                Spacer(Modifier.height(14.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (readOnly) {
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color(0x1FFFFFFF))
                                .border(1.dp, Color(0x33FFFFFF), RoundedCornerShape(12.dp))
                                .pressable(onClick = onClose, scaleDown = 0.97f)
                                .padding(vertical = 13.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            WeText(
                                text = if (zh) "关闭" else "Close",
                                style = WeTheme.type.callout.copy(fontWeight = FontWeight.SemiBold),
                                color = Color.White,
                            )
                        }
                    } else {
                        Box(
                            Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color(0x18FFFFFF))
                                .pressable(enabled = !submitting, onClick = onClose, scaleDown = 0.97f)
                                .padding(vertical = 13.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            WeText(
                                text = if (zh) "暂不同意" else "Decline",
                                style = WeTheme.type.callout.copy(fontWeight = FontWeight.SemiBold),
                                color = Color(0xB3FFFFFF),
                            )
                        }
                        Box(
                            Modifier
                                .weight(1.5f)
                                .clip(RoundedCornerShape(12.dp))
                                .background(
                                    if (agreed && !submitting) {
                                        Brush.linearGradient(listOf(mint, sand))
                                    } else {
                                        Brush.linearGradient(listOf(Color(0xFF1A2C25), Color(0xFF24463A)))
                                    },
                                )
                                .pressable(enabled = agreed && !submitting, onClick = onAgree, scaleDown = 0.97f)
                                .padding(vertical = 13.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            WeText(
                                text = when {
                                    submitting -> if (zh) "提交中…" else "Submitting…"
                                    else -> if (zh) "同意并开始使用" else "Agree & continue"
                                },
                                style = WeTheme.type.callout.copy(fontWeight = FontWeight.SemiBold),
                                color = if (agreed) ink else Color(0x66FFFFFF),
                            )
                        }
                    }
                }
            }
        }
    }
}
