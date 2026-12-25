package org.wepo2021.office.feature.auth

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import org.wepo2021.office.core.model.WeAnnouncement
import org.wepo2021.office.core.model.WeUser
import org.wepo2021.office.core.repo.UpdateDownloadState
import org.wepo2021.office.core.repo.UpdateDownloadStatus
import org.wepo2021.office.core.repo.UpdateInfo
import org.wepo2021.office.designsystem.i18n.LocalStrings
import org.wepo2021.office.designsystem.i18n.ZhStrings
import org.wepo2021.office.designsystem.material.WeBlockingOverlay
import org.wepo2021.office.designsystem.material.WeButton
import org.wepo2021.office.designsystem.material.WeButtonVariant
import org.wepo2021.office.designsystem.material.WeDialog
import org.wepo2021.office.designsystem.material.WeDivider
import org.wepo2021.office.designsystem.material.WeIcon
import org.wepo2021.office.designsystem.material.WeIcons
import org.wepo2021.office.designsystem.material.WeKeyValueRow
import org.wepo2021.office.designsystem.material.WeScreen
import org.wepo2021.office.designsystem.material.WeText
import org.wepo2021.office.designsystem.material.pressable
import org.wepo2021.office.designsystem.theme.WeTheme
import org.wepo2021.office.designsystem.token.WeRadius
import org.wepo2021.office.designsystem.token.WeSpace

/**
 * 封禁弹窗：收到封禁通知（登录返回 / WS account:status 实时推送）后立即全屏弹出，
 * 以大号红字展示冻结原因，并列出处理部门与解封时间；返回键与点击遮罩均不可关闭，只保留退出登录。
 */
@Composable
fun FrozenOverlay(
    user: WeUser,
    onLogout: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val strings = LocalStrings.current
    val colors = WeTheme.colors
    val zh = strings === ZhStrings
    // 拦截系统返回键，避免弹窗展示期间误触后退到底层页面
    BackHandler(enabled = true) { }
    val reason = user.freezeReason?.takeIf { it.isNotBlank() }
    Box(
        modifier
            .fillMaxSize()
            .background(colors.canvas.copy(alpha = 0.94f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = {},
            ),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier
                .widthIn(max = 480.dp)
                .heightIn(max = androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp.dp * 0.9f)
                .padding(24.dp)
                .verticalScroll(rememberScrollState())
                .clip(RoundedCornerShape(WeRadius.r22))
                .background(colors.page)
                .padding(22.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                Modifier
                    .size(54.dp)
                    .clip(CircleShape)
                    .background(colors.danger.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center,
            ) {
                WeIcon(WeIcons.Lock, contentDescription = null, size = 26.dp, tint = colors.danger)
            }
            Spacer(Modifier.height(14.dp))
            WeText(
                text = strings.frozenTitle,
                style = WeTheme.type.title2,
                color = colors.ink,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(14.dp))
            // 冻结原因：大号红色提示，第一眼即可看清
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(WeRadius.r12))
                    .background(colors.danger.copy(alpha = 0.08f))
                    .border(1.dp, colors.danger.copy(alpha = 0.32f), RoundedCornerShape(WeRadius.r12))
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                WeText(
                    text = if (zh) "冻结原因" else "Reason",
                    style = WeTheme.type.caption2,
                    color = colors.danger,
                )
                Spacer(Modifier.height(5.dp))
                WeText(
                    text = reason ?: strings.frozenFallbackReason,
                    style = WeTheme.type.title3,
                    color = colors.danger,
                    textAlign = TextAlign.Center,
                )
            }
            Spacer(Modifier.height(14.dp))
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(WeRadius.r10))
                    .background(colors.surface)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
            ) {
                WeKeyValueRow(
                    key = strings.frozenDept,
                    value = user.freezeDept?.takeIf { it.isNotBlank() } ?: "—",
                )
                user.frozenUntil?.let { until ->
                    WeKeyValueRow(
                        key = if (zh) "解封时间" else "Unfreeze at",
                        value = formatFreezeUntil(until),
                    )
                }
                WeDivider()
                Spacer(Modifier.height(6.dp))
                WeText(
                    text = strings.frozenContact,
                    style = WeTheme.type.caption1,
                    color = colors.ink3,
                )
            }
            Spacer(Modifier.height(20.dp))
            WeButton(
                text = strings.logout,
                onClick = onLogout,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

private fun formatFreezeUntil(until: Long): String =
    runCatching {
        java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.getDefault()).format(java.util.Date(until))
    }.getOrDefault("—")

/** 登录后公告弹窗：一条一屏，可标记已读。 */
@Composable
fun AnnouncementDialog(
    announcement: WeAnnouncement,
    onRead: () -> Unit,
    onDismiss: () -> Unit,
) {
    val strings = LocalStrings.current
    val colors = WeTheme.colors
    WeDialog(
        title = announcement.title,
        message = null,
        confirmText = strings.gotIt,
        onConfirm = {
            onRead()
            onDismiss()
        },
        onDismiss = onDismiss,
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .height(220.dp)
                .clip(RoundedCornerShape(WeRadius.r10))
                .background(colors.surface)
                .verticalScroll(rememberScrollState())
                .padding(12.dp),
        ) {
            WeText(
                text = announcement.content.ifBlank { strings.announcementBadge },
                style = WeTheme.type.subhead,
                color = colors.ink2,
            )
        }
    }
}

/**
 * 更新提示：
 * - 可选更新可「稍后」；强制更新禁用返回键、点击外部、遮罩与关闭按钮，任何方式都无法绕过；
 * - 下载中显示进度，可暂停/继续（断点续传）；下载完成保留安装包，点击「立即安装」交给系统安装器。
 */
@Composable
fun UpdateDialog(
    info: UpdateInfo,
    state: UpdateDownloadState,
    onUpdate: () -> Unit,
    onPause: () -> Unit,
    onInstall: () -> Unit,
    onLater: () -> Unit,
    vpnActive: Boolean = false,
    onDisableVpn: (() -> Unit)? = null,
) {
    val strings = LocalStrings.current
    val colors = WeTheme.colors
    val active = if (state.versionCode == info.versionCode) state else UpdateDownloadState(versionCode = info.versionCode, total = info.size)
    val status = active.status
    val totalBytes = active.total.takeIf { it > 0L } ?: info.size
    val fraction = when (status) {
        UpdateDownloadStatus.Downloaded -> 1f
        else -> active.progress ?: 0f
    }
    val percent = (fraction * 100f).toInt().coerceIn(0, 100)
    val downloading = status == UpdateDownloadStatus.Downloading

    androidx.compose.ui.window.Dialog(
        onDismissRequest = { if (!info.mustUpgrade) onLater() },
        properties = androidx.compose.ui.window.DialogProperties(
            dismissOnBackPress = !info.mustUpgrade,
            dismissOnClickOutside = !info.mustUpgrade,
            usePlatformDefaultWidth = false,
        ),
    ) {
        org.wepo2021.office.designsystem.material.ConfigureWeEdgeToEdgeWindow()
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            org.wepo2021.office.designsystem.material.WeScrim(onDismiss = { if (!info.mustUpgrade) onLater() })
            // 弹窗整体限制在屏幕高度内：标题与按钮固定，更新说明占据剩余空间并可上下滑动
            val maxDialogHeight = androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp.dp * 0.9f
            val notes = info.notes.orEmpty()
            val noteScroll = rememberScrollState()
            Column(
                Modifier
                    .widthIn(max = 520.dp)
                    .heightIn(max = maxDialogHeight)
                    .padding(horizontal = 20.dp, vertical = 12.dp)
                    .clip(RoundedCornerShape(WeRadius.r22))
                    .background(colors.surface)
                    .padding(20.dp),
            ) {
                WeText(text = strings.updateTitle, style = WeTheme.type.title3, color = colors.ink)
                Spacer(Modifier.height(8.dp))
                WeText(
                    text = "${info.versionName} · ${info.versionCode}",
                    style = WeTheme.type.caption1,
                    color = colors.ink3,
                )
                if (notes.isNotBlank()) {
                    Spacer(Modifier.height(10.dp))
                    Column(
                        Modifier
                            .weight(1f, fill = false)
                            .fillMaxWidth()
                            .verticalScroll(noteScroll),
                    ) {
                        WeText(text = notes, style = WeTheme.type.subhead, color = colors.ink2)
                    }
                    if (notes.length > 240) {
                        Spacer(Modifier.height(6.dp))
                        WeText(
                            text = "上下滑动可查看完整更新说明",
                            style = WeTheme.type.caption2,
                            color = colors.ink3,
                        )
                    }
                }
                // 检测到全球加速 VPN 正在运行：提示用户一键关闭 VPN 后更新，避免下载绕行加速隧道导致速度很慢
                if (vpnActive && onDisableVpn != null && status != UpdateDownloadStatus.Downloaded && status != UpdateDownloadStatus.Installing) {
                    Spacer(Modifier.height(12.dp))
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(WeRadius.r12))
                            .background(colors.surfaceSunken)
                            .padding(12.dp),
                    ) {
                        WeText(
                            text = "检测到全球加速（VPN）正在运行",
                            style = WeTheme.type.footnote,
                            color = colors.ink,
                        )
                        Spacer(Modifier.height(3.dp))
                        WeText(
                            text = "开着 VPN 更新会绕行加速线路，下载速度会明显变慢。建议先一键关闭 VPN，再继续更新。",
                            style = WeTheme.type.caption1,
                            color = colors.ink2,
                        )
                        Spacer(Modifier.height(8.dp))
                        WeButton(
                            text = "一键关闭 VPN 并继续更新",
                            onClick = onDisableVpn,
                            variant = WeButtonVariant.Secondary,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
                Spacer(Modifier.height(14.dp))
                when (status) {
                    UpdateDownloadStatus.Downloaded, UpdateDownloadStatus.Installing -> {
                        ProgressTrack(fraction = 1f, color = colors.accent)
                        Spacer(Modifier.height(8.dp))
                        WeText(
                            text = if (status == UpdateDownloadStatus.Installing) {
                                "正在校验安装包完整性…"
                            } else {
                                "${strings.updateDownloaded}（${formatBytes(active.downloaded)}）"
                            },
                            style = WeTheme.type.callout,
                            color = colors.accent,
                        )
                        Spacer(Modifier.height(4.dp))
                        val saved = active.savedName
                        WeText(
                            text = when {
                                status == UpdateDownloadStatus.Installing -> "正在校验安装包完整性，通过后将自动打开系统安装器…"
                                saved != null -> "已保存到系统「下载」：$saved\n请在打开的系统界面中点击该安装包完成安装。"
                                else -> if (info.mustUpgrade) strings.updateForceHint else strings.updateKeepHint
                            },
                            style = WeTheme.type.caption1,
                            color = colors.ink3,
                        )
                        if (status != UpdateDownloadStatus.Installing && !active.error.isNullOrBlank()) {
                            Spacer(Modifier.height(6.dp))
                            WeText(text = active.error.orEmpty(), style = WeTheme.type.caption1, color = colors.danger)
                        }
                        if (info.mustUpgrade && status != UpdateDownloadStatus.Installing) {
                            Spacer(Modifier.height(8.dp))
                            WeText(text = strings.updateForceHint, style = WeTheme.type.caption1, color = colors.danger)
                        }
                    }
                    UpdateDownloadStatus.Downloading, UpdateDownloadStatus.Paused, UpdateDownloadStatus.Failed -> {
                        ProgressTrack(
                            fraction = fraction,
                            color = if (status == UpdateDownloadStatus.Failed) colors.danger else colors.header,
                        )
                        Spacer(Modifier.height(8.dp))
                        val label = when (status) {
                            UpdateDownloadStatus.Downloading -> strings.updateDownloading
                            UpdateDownloadStatus.Paused -> strings.updatePaused
                            else -> active.error ?: strings.updatePaused
                        }
                        val sizeText = if (totalBytes > 0L) {
                            "${formatBytes(active.downloaded)} / ${formatBytes(totalBytes)}"
                        } else {
                            formatBytes(active.downloaded)
                        }
                        WeText(
                            text = "$label $percent% · $sizeText",
                            style = WeTheme.type.callout,
                            color = if (status == UpdateDownloadStatus.Failed) colors.danger else colors.ink,
                        )
                        if (status != UpdateDownloadStatus.Downloading) {
                            Spacer(Modifier.height(4.dp))
                            if (status == UpdateDownloadStatus.Paused && !active.error.isNullOrBlank()) {
                                WeText(text = active.error.orEmpty(), style = WeTheme.type.caption1, color = colors.danger)
                                Spacer(Modifier.height(2.dp))
                            }
                            WeText(text = strings.updateResumeHint, style = WeTheme.type.caption1, color = colors.ink3)
                        }
                        if (info.mustUpgrade) {
                            Spacer(Modifier.height(8.dp))
                            WeText(text = strings.updateForceHint, style = WeTheme.type.caption1, color = colors.danger)
                        }
                    }
                    else -> {
                        if (totalBytes > 0L) {
                            WeText(
                                text = "安装包大小 ${formatBytes(totalBytes)}",
                                style = WeTheme.type.caption2,
                                color = colors.ink3,
                            )
                            Spacer(Modifier.height(4.dp))
                        }
                        WeText(text = strings.updateKeepHint, style = WeTheme.type.caption1, color = colors.ink3)
                        if (info.mustUpgrade) {
                            Spacer(Modifier.height(8.dp))
                            WeText(text = strings.updateForceHint, style = WeTheme.type.caption1, color = colors.danger)
                        }
                    }
                }
                Spacer(Modifier.height(18.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (!info.mustUpgrade) {
                        WeButton(
                            text = if (downloading) strings.updatePause else strings.updateLater,
                            onClick = { if (downloading) onPause() else onLater() },
                            variant = WeButtonVariant.Secondary,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    WeButton(
                        text = when (status) {
                            UpdateDownloadStatus.Downloading -> strings.updatePause
                            UpdateDownloadStatus.Downloaded -> strings.updateInstall
                            UpdateDownloadStatus.Installing -> "正在打开系统安装…"
                            UpdateDownloadStatus.Paused -> strings.updateResume
                            UpdateDownloadStatus.Failed -> strings.retry
                            else -> strings.updateNow
                        },
                        onClick = {
                            when (status) {
                                UpdateDownloadStatus.Downloading -> onPause()
                                UpdateDownloadStatus.Downloaded -> onInstall()
                                UpdateDownloadStatus.Installing -> Unit
                                else -> onUpdate()
                            }
                        },
                        enabled = status != UpdateDownloadStatus.Installing,
                        modifier = Modifier.weight(1f),
                    )
                }
                if (info.mustUpgrade && status != UpdateDownloadStatus.Downloading && status != UpdateDownloadStatus.Installing) {
                    Spacer(Modifier.height(8.dp))
                    WeText(
                        text = "强制更新不可跳过，请完成安装后继续使用。",
                        style = WeTheme.type.caption2,
                        color = colors.ink3,
                    )
                }
            }
        }
    }
}

@Composable
private fun ProgressTrack(fraction: Float, color: androidx.compose.ui.graphics.Color) {
    val colors = WeTheme.colors
    Box(
        Modifier
            .fillMaxWidth()
            .height(8.dp)
            .clip(RoundedCornerShape(WeRadius.r8))
            .background(colors.surfaceSunken),
    ) {
        val value = fraction.coerceIn(0f, 1f)
        if (value > 0f) {
            Box(
                Modifier
                    .fillMaxWidth(value)
                    .height(8.dp)
                    .background(color),
            )
        }
    }
}

private fun formatBytes(bytes: Long): String {
    if (bytes <= 0L) return "0 B"
    val mb = bytes / 1024.0 / 1024.0
    return if (mb >= 1.0) String.format(java.util.Locale.US, "%.1f MB", mb)
    else String.format(java.util.Locale.US, "%d KB", ((bytes + 1023) / 1024).coerceAtLeast(1))
}
