package org.wepo2021.office.feature.workbench

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import org.wepo2021.office.core.model.WeDriveItem
import org.wepo2021.office.core.util.TimeFormat
import org.wepo2021.office.designsystem.material.MessageTone
import org.wepo2021.office.designsystem.material.pressable
import org.wepo2021.office.designsystem.material.WeChip
import org.wepo2021.office.designsystem.material.WeDialog
import org.wepo2021.office.designsystem.material.WeDivider
import org.wepo2021.office.designsystem.material.WeEmptyState
import org.wepo2021.office.designsystem.material.WeHeader
import org.wepo2021.office.designsystem.material.WeIcon
import org.wepo2021.office.designsystem.material.WeIconButton
import org.wepo2021.office.designsystem.material.WeIcons
import org.wepo2021.office.designsystem.material.WeInlineMessage
import org.wepo2021.office.designsystem.material.WeListRow
import org.wepo2021.office.designsystem.material.WeScreen
import org.wepo2021.office.designsystem.material.WeSheet
import org.wepo2021.office.designsystem.material.WeSkeletonList
import org.wepo2021.office.designsystem.material.WeSwitch
import org.wepo2021.office.designsystem.material.WeText
import org.wepo2021.office.designsystem.material.WeTextField
import org.wepo2021.office.designsystem.theme.WeTheme
import org.wepo2021.office.designsystem.token.WeRadius
import org.wepo2021.office.designsystem.token.WeSpace

/**
 * 云盘：展示当前文件夹的条目，支持新建文件夹、上传、重命名、分享开关与删除。
 * 文件夹在前、文件在后；点文件夹进入下一层，点文件直接下载。
 * 单文件不限大小：按内容流分片直传腾讯云对象存储，支持断点续传与真实进度。
 */
@Composable
fun DriveScreen(
    items: List<WeDriveItem>,
    folderStack: List<WeDriveItem>,
    loading: Boolean,
    uploading: Boolean,
    error: String?,
    onBack: () -> Unit,
    onOpenFolder: (WeDriveItem) -> Unit,
    onNavigateUp: () -> Unit,
    onCreateFolder: (String) -> Unit,
    onUpload: () -> Unit,
    onRename: (WeDriveItem, String) -> Unit,
    onDelete: (WeDriveItem) -> Unit,
    onToggleShare: (WeDriveItem) -> Unit = {},
    onDownload: (WeDriveItem) -> Unit,
    onView: (WeDriveItem) -> Unit = onDownload,
    onShareToChat: (WeDriveItem) -> Unit = {},
    onSystemShare: (WeDriveItem) -> Unit = {},
    onSaveLocal: (WeDriveItem) -> Unit = {},
    onDirectLink: (WeDriveItem) -> Unit = {},
    modifier: Modifier = Modifier,
    listState: androidx.compose.foundation.lazy.LazyListState = androidx.compose.foundation.lazy.rememberLazyListState(),
) {
    val colors = WeTheme.colors

    var menuId by remember { mutableStateOf<String?>(null) }
    var renameId by remember { mutableStateOf<String?>(null) }
    var renameDraft by remember { mutableStateOf("") }
    var deleteId by remember { mutableStateOf<String?>(null) }
    var creatingFolder by remember { mutableStateOf(false) }
    var folderDraft by remember { mutableStateOf("") }

    val sorted = items.sortedWith(
        compareByDescending<WeDriveItem> { it.isFolder }.thenBy { it.name.lowercase() },
    )
    val menuItem = menuId?.let { id -> items.firstOrNull { it.id == id } }
    val renameItem = renameId?.let { id -> items.firstOrNull { it.id == id } }
    val deleteItem = deleteId?.let { id -> items.firstOrNull { it.id == id } }
    val path = folderStack.joinToString(" / ") { it.name }.ifBlank { "我的云盘" }

    WeScreen(
        modifier = modifier,
        header = {
            WeHeader(
                title = "云盘",
                meta = path,
                onBack = { if (folderStack.isEmpty()) onBack() else onNavigateUp() },
                actions = {
                    Row {
                        WeIconButton(label = "上传文件", onClick = onUpload, enabled = !uploading) {
                            WeIcon(WeIcons.Upload, contentDescription = null, size = 19.dp, tint = colors.headerInk)
                        }
                        WeIconButton(
                            label = "新建文件夹",
                            onClick = { folderDraft = ""; creatingFolder = true },
                        ) {
                            WeIcon(WeIcons.Plus, contentDescription = null, size = 20.dp, tint = colors.headerInk)
                        }
                    }
                },
            )
        },
    ) {
        Column(Modifier.fillMaxSize().padding(horizontal = 14.dp)) {
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                WeIcon(WeIcons.Upload, contentDescription = null, size = 13.dp, tint = colors.ink3)
                Spacer(Modifier.width(6.dp))
                WeText(
                    text = "单文件不限大小，分片直传云端对象存储，可断点续传。",
                    style = WeTheme.type.caption1,
                    color = colors.ink3,
                    modifier = Modifier.weight(1f),
                )
            }
            if (uploading) {
                Spacer(Modifier.height(8.dp))
                WeInlineMessage(text = "正在上传，完成后会出现在这个文件夹里。", tone = MessageTone.Info)
            }
            if (error != null) {
                Spacer(Modifier.height(8.dp))
                WeInlineMessage(text = error)
            }
            Spacer(Modifier.height(10.dp))
            when {
                loading && items.isEmpty() -> WeSkeletonList(rows = 5)
                sorted.isEmpty() -> WeEmptyState(
                    title = "这个文件夹是空的",
                    hint = "可以新建文件夹，或上传任意大小的文件。",
                    actionText = "新建文件夹",
                    onAction = { folderDraft = ""; creatingFolder = true },
                )
                else -> LazyColumn(
                    Modifier.fillMaxSize(),
                    state = listState,
                    contentPadding = PaddingValues(bottom = 24.dp),
                ) {
                    itemsIndexed(sorted, key = { _, item -> item.id }) { _, item ->
                        DriveRow(
                            item = item,
                            onOpen = { if (item.isFolder) onOpenFolder(item) else onView(item) },
                            onMore = { menuId = item.id },
                        )
                        WeDivider()
                    }
                }
            }
        }

        if (menuItem != null) {
            val item = menuItem
            WeSheet(onDismiss = { menuId = null }, title = item.name, subtitle = driveMeta(item)) {
                if (!item.isFolder) {
                    SheetActionRow(
                        title = "查看",
                        hint = "在应用内直接预览图片、视频或文档。",
                        icon = WeIcons.Search,
                        onClick = {
                            menuId = null
                            onView(item)
                        },
                    )
                    WeDivider()
                    SheetActionRow(
                        title = "分享到聊天",
                        hint = "把文件发送给同事或群聊。",
                        icon = WeIcons.Send,
                        onClick = {
                            menuId = null
                            onShareToChat(item)
                        },
                    )
                    WeDivider()
                    SheetActionRow(
                        title = "系统分享",
                        hint = "调用手机系统分享面板发送给其他应用。",
                        icon = WeIcons.Upload,
                        onClick = {
                            menuId = null
                            onSystemShare(item)
                        },
                    )
                    WeDivider()
                    SheetActionRow(
                        title = "保存到本地",
                        hint = "保存到手机「下载」目录，可在文件管理里找到。",
                        icon = WeIcons.Download,
                        onClick = {
                            menuId = null
                            onSaveLocal(item)
                        },
                    )
                    WeDivider()
                    SheetActionRow(
                        title = "下载",
                        hint = "应用内下载并保存到手机「下载」目录，可随时取消。",
                        icon = WeIcons.Cloud,
                        onClick = {
                            menuId = null
                            onDownload(item)
                        },
                    )
                    WeDivider()
                    SheetActionRow(
                        title = "获取直链",
                        hint = "生成无需登录即可下载的分享链接，可复制或发送。",
                        icon = WeIcons.Link,
                        onClick = {
                            menuId = null
                            onDirectLink(item)
                        },
                    )
                    WeDivider()
                }
                SheetActionRow(
                    title = "重命名",
                    hint = "改名后，这个条目的链接与位置不变。",
                    icon = WeIcons.Edit,
                    onClick = {
                        renameDraft = item.name
                        renameId = item.id
                        menuId = null
                    },
                )
                WeDivider()
                SheetActionRow(
                    title = "删除",
                    hint = if (item.isFolder) "文件夹里的内容会一起删除，无法恢复。" else "删除后无法恢复。",
                    icon = WeIcons.Trash,
                    danger = true,
                    onClick = {
                        deleteId = item.id
                        menuId = null
                    },
                )
            }
        }

        if (creatingFolder) {
            WeDialog(
                title = "新建文件夹",
                confirmText = "创建",
                onConfirm = {
                    val name = folderDraft.trim()
                    if (name.isNotEmpty()) {
                        onCreateFolder(name)
                        creatingFolder = false
                    }
                },
                onDismiss = { creatingFolder = false },
                message = "名称在同一个文件夹里不能重复。",
                content = {
                    WeTextField(
                        value = folderDraft,
                        onValueChange = { folderDraft = it },
                        placeholder = "文件夹名称",
                        maxLength = 120,
                    )
                },
            )
        }

        if (renameItem != null) {
            val item = renameItem
            WeDialog(
                title = "重命名",
                confirmText = "保存",
                onConfirm = {
                    val name = renameDraft.trim()
                    if (name.isNotEmpty()) {
                        onRename(item, name)
                        renameId = null
                    }
                },
                onDismiss = { renameId = null },
                message = "现在叫「${item.name}」。",
                content = {
                    WeTextField(
                        value = renameDraft,
                        onValueChange = { renameDraft = it },
                        placeholder = "新名称",
                        maxLength = 120,
                    )
                },
            )
        }

        if (deleteItem != null) {
            val item = deleteItem
            WeDialog(
                title = "删除「${item.name}」",
                confirmText = "删除",
                onConfirm = {
                    onDelete(item)
                    deleteId = null
                },
                onDismiss = { deleteId = null },
                message = if (item.isFolder) "文件夹里的内容会一起删除，无法恢复。" else "删除后无法恢复。",
                destructive = true,
            )
        }
    }
}

@Composable
private fun DriveRow(item: WeDriveItem, onOpen: () -> Unit, onMore: () -> Unit) {
    val colors = WeTheme.colors
    val icon = when {
        item.isFolder -> WeIcons.File
        item.mime?.startsWith("image/") == true -> WeIcons.Image
        else -> WeIcons.File
    }
    WeListRow(
        title = item.name,
        subtitle = driveMeta(item),
        onClick = onOpen,
        padding = PaddingValues(start = 4.dp, end = 0.dp, top = 10.dp, bottom = 10.dp),
        leading = {
            Box(
                Modifier
                    .size(34.dp)
                    .clip(RoundedCornerShape(WeRadius.r10))
                    .background(colors.surfaceSunken),
                contentAlignment = Alignment.Center,
            ) {
                WeIcon(icon, contentDescription = null, size = 16.dp, tint = colors.ink2)
            }
        },
        trailing = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (item.shared) {
                    WeChip(text = "已分享", tone = colors.blue)
                }
                WeIconButton(label = "更多操作", onClick = onMore) {
                    WeIcon(WeIcons.More, contentDescription = null, size = 16.dp, tint = colors.ink3)
                }
            }
        },
    )
}

@Composable
private fun SheetActionRow(
    title: String,
    hint: String,
    icon: ImageVector,
    danger: Boolean = false,
    onClick: () -> Unit,
) {
    val colors = WeTheme.colors
    val tint = if (danger) colors.danger else colors.ink2
    Row(
        Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = WeSpace.touch)
            .clip(RoundedCornerShape(WeRadius.r8))
            .pressable(onClick = onClick, scaleDown = 0.98f)
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        WeIcon(icon, contentDescription = null, size = 18.dp, tint = tint)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            WeText(
                text = title,
                style = WeTheme.type.callout,
                color = if (danger) colors.danger else colors.ink,
            )
            WeText(text = hint, style = WeTheme.type.caption2, color = colors.ink3)
        }
        WeIcon(WeIcons.ChevronRight, contentDescription = null, size = 14.dp, tint = colors.ink3)
    }
}

private fun driveMeta(item: WeDriveItem): String {
    if (item.isFolder) return "文件夹"
    return listOf(TimeFormat.fileSize(item.size), TimeFormat.listLabel(item.updatedAt))
        .filter { it.isNotBlank() }
        .joinToString(" · ")
}
