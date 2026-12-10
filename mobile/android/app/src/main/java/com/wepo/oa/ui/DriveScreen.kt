package com.wepo.oa.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.wepo.oa.data.AppState
import com.wepo.oa.data.DriveItem
import com.wepo.oa.ui.theme.Acid
import com.wepo.oa.ui.theme.Danger
import com.wepo.oa.ui.theme.Faint
import com.wepo.oa.ui.theme.Ink
import com.wepo.oa.ui.theme.Line
import com.wepo.oa.ui.theme.Muted
import com.wepo.oa.ui.theme.Panel
import com.wepo.oa.ui.theme.Paper
import com.wepo.oa.ui.theme.Paper2
import com.wepo.oa.util.fileNameOf
import com.wepo.oa.util.fileSize
import com.wepo.oa.util.openLocalFile
import com.wepo.oa.util.readBytes
import com.wepo.oa.util.relativeTime
import kotlinx.coroutines.launch
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DriveScreen(state: AppState) {
    val boot = state.boot ?: return
    val scope = rememberCoroutineScope()
    val dockInset = com.wepo.oa.LocalDockInset.current
    val context = androidx.compose.ui.platform.LocalContext.current
    var path by remember { mutableStateOf<List<DriveItem>>(emptyList()) }
    var category by remember { mutableStateOf(0) }
    var driveQuery by remember { mutableStateOf("") }
    var preview by remember { mutableStateOf<DriveItem?>(null) }
    var showNewFolder by remember { mutableStateOf(false) }
    var folderName by remember { mutableStateOf("") }
    var selected by remember { mutableStateOf<DriveItem?>(null) }
    var renameItem by remember { mutableStateOf<DriveItem?>(null) }
    var renameText by remember { mutableStateOf("") }
    var deleteTarget by remember { mutableStateOf<DriveItem?>(null) }
    var deleteBusy by remember { mutableStateOf(false) }

    val parentId = path.lastOrNull()?.id
    val driveListState = rememberPersistentLazyListState("drive:${parentId ?: "root"}:$category")
    val me = boot.me
    val items = remember(boot.drive, parentId, category, driveQuery) {
        val query = driveQuery.trim()
        boot.drive.filter {
            if (query.isNotBlank()) {
                // 全局搜索只返回文件，避免跨目录结果点击文件夹后路径栈错乱。
                it.type == "file" && it.name.contains(query, true)
            } else {
                it.parentId == parentId &&
                    (it.type == "folder" || driveCategoryOf(it) == category)
            }
        }.sortedWith(compareByDescending<DriveItem> { it.type == "folder" }.thenByDescending { it.createdAt })
    }

    val uploader = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        // 通过全局队列流式读取 Uri；15GiB 上限，不经过 Base64 或 readBytes。
        state.transfers.uploadUri(uri, parentId = parentId, source = "drive") {
            scope.launch {
                state.refresh()
                state.success("上传成功")
            }
        }
    }

    fun download(item: DriveItem) {
        state.info("开始下载 ${item.name}，可在顶部查看进度")
        state.transfers.downloadFile(item) { file ->
            openLocalFile(context, file, item.mime)
        }
    }

    Column(modifier = Modifier.fillMaxSize().background(Paper)) {
        AppHeader(
            title = "云盘",
            subtitle = "共 ${boot.drive.count { it.type == "file" }} 个文件 · ${fileSize(boot.drive.sumOf { it.size })}",
            actions = {
                SmallAction("刷新") { scope.launch { state.refresh(silent = false, announce = true) } }
                SmallAction("上传") { uploader.launch(arrayOf("*/*")) }
                SmallAction("新建") { folderName = ""; showNewFolder = true }
            }
        )
        // 本人云盘用量：普通成员显示已用/上限，管理员与执行角色显示不限额。
        val usedBytes = remember(boot.drive, me.id) {
            boot.drive.filter { it.type == "file" && it.ownerId == me.id }.sumOf { it.size }
        }
        val quotaBytes = me.storageQuota ?: 0L
        val unlimited = me.role == "admin" || me.role == "exec"
        Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("我的用量", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Muted)
                Spacer(Modifier.weight(1f))
                Text(
                    if (unlimited) "${fileSize(usedBytes)} · 不限额" else "${fileSize(usedBytes)} / ${fileSize(quotaBytes)}",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = Ink
                )
            }
            if (!unlimited) {
                Spacer(Modifier.height(6.dp))
                val ratio = if (quotaBytes > 0) (usedBytes.toFloat() / quotaBytes).coerceIn(0f, 1f) else 0f
                Box(modifier = Modifier.fillMaxWidth().height(6.dp).background(Paper2)) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(ratio)
                            .height(6.dp)
                            .background(if (ratio >= 0.9f) Danger else Acid)
                    )
                }
            }
        }
        Hairline()
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                "全部文件",
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                color = if (path.isEmpty()) Ink else Muted,
                modifier = Modifier.clickable { path = emptyList() }
            )
            path.forEach { folder ->
                Text(" / ", fontSize = 12.sp, color = Faint)
                Text(
                    folder.name,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (folder.id == path.lastOrNull()?.id) Ink else Muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.clickable {
                        val index = path.indexOfFirst { it.id == folder.id }
                        if (index >= 0) path = path.take(index + 1)
                    }
                )
            }
            Spacer(Modifier.weight(1f))
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 18.dp, vertical = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            driveCategoryLabels.forEachIndexed { index, label ->
                Chip(label, selected = category == index) { category = index }
            }
        }
        Spacer(Modifier.height(6.dp))
        Box(modifier = Modifier.padding(horizontal = 18.dp, vertical = 4.dp)) {
            WField("搜索云盘", driveQuery, { driveQuery = it }, "搜索全部文件名称")
        }
        Hairline()
        LazyColumn(
            state = driveListState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = dockInset)
        ) {
            itemsIndexed(items, key = { _, item -> item.id }) { index, item ->
                StaggeredAppear(index = index, key = item.id) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .pressClickable(pressScale = 0.985f) {
                            if (item.type == "folder") {
                                path = path + item
                            } else if (driveMediaKind(item) != null) {
                                preview = item
                            } else {
                                selected = item
                            }
                        }
                        .padding(horizontal = 18.dp, vertical = 11.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .background(if (item.type == "folder") Acid else Paper2),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = if (item.type == "folder") "D" else (item.ext ?: "F").uppercase().take(2),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Black,
                            color = Ink
                        )
                    }
                    Column(modifier = Modifier.padding(start = 12.dp).weight(1f)) {
                        Text(item.name, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            if (item.type == "folder") {
                                "文件夹 · ${state.userById(item.ownerId)?.name ?: ""}"
                            } else {
                                "${fileSize(item.size)} · ${relativeTime(item.createdAt)} · ${state.userById(item.ownerId)?.name ?: ""}"
                            },
                            fontSize = 10.sp,
                            color = Muted
                        )
                    }
                    if (item.type == "folder" && (item.ownerId == me.id || me.role == "admin")) {
                        Text(
                            "管理",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = Ink,
                            modifier = Modifier.clickable { selected = item }.padding(6.dp)
                        )
                    } else {
                        Text("›", fontSize = 20.sp, color = Faint)
                    }
                }
                Hairline(Line)
                }
            }
            if (items.isEmpty()) {
                item { EmptyState("这里还没有文件", "点击右上角上传文件或新建文件夹") }
            }
            item { Spacer(Modifier.height(24.dp)) }
        }
    }

    if (showNewFolder) {
        Dialog(onDismissRequest = { showNewFolder = false }) {
            Column(modifier = Modifier.background(Panel).padding(20.dp)) {
                Text("新建文件夹", fontSize = 18.sp, fontWeight = FontWeight.Black, color = Ink)
                Spacer(Modifier.height(12.dp))
                WField("文件夹名称", folderName, { folderName = it }, "例如：项目资料")
                Spacer(Modifier.height(14.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    GhostButton("取消") { showNewFolder = false }
                    PrimaryButton("创建", modifier = Modifier.weight(1f)) {
                        if (folderName.isBlank()) {
                            state.toast("请输入文件夹名称")
                            return@PrimaryButton
                        }
                        scope.launch {
                            try {
                                state.api.createFolder(folderName.trim(), parentId)
                                state.refresh()
                                showNewFolder = false
                                state.toast("文件夹已创建")
                            } catch (e: Exception) {
                                state.toast(e.message ?: "创建失败")
                            }
                        }
                    }
                }
            }
        }
    }

    val item = selected
    if (item != null) {
        ModalBottomSheet(onDismissRequest = { selected = null }, containerColor = Panel) {
            Column(modifier = Modifier.padding(bottom = 24.dp)) {
                Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(42.dp).background(Paper2), contentAlignment = Alignment.Center) {
                        Text((item.ext ?: "FILE").uppercase().take(4), fontSize = 9.sp, fontWeight = FontWeight.Black, color = Ink)
                    }
                    Column(modifier = Modifier.padding(start = 12.dp).weight(1f)) {
                        Text(item.name, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Ink)
                        Text("${fileSize(item.size)} · ${relativeTime(item.createdAt)}", fontSize = 10.sp, color = Muted)
                    }
                }
                Hairline()
                if (driveMediaKind(item) != null) {
                    DriveAction("预览") {
                        preview = item
                        selected = null
                    }
                }
                DriveAction("下载 / 打开") { download(item); selected = null }
                DriveAction("系统分享", description = "使用其他应用发送此文件") {
                    selected = null
                    scope.launch {
                        state.info("正在准备分享文件…")
                        runCatching {
                            com.wepo.oa.data.OutgoingShare(context, state.api).shareRemoteFile(
                                "/api/drive/${item.id}/download",
                                item.name,
                                item.mime
                            )
                        }.onSuccess { state.success("已打开系统分享") }
                            .onFailure { state.error("分享准备失败：${it.message}") }
                    }
                }
                if (item.source == "message" || item.savedToDrive != true) {
                    DriveAction("存入云盘", description = "drive-save:${item.id}") {
                        selected = null
                        scope.launch {
                            runCatching { state.api.saveDriveToCloud(item.id, parentId) }
                                .onSuccess {
                                    state.refresh()
                                    state.success("已存入云盘")
                                }
                                .onFailure { state.error(it.message) }
                        }
                    }
                }
                if (item.ownerId == me.id || me.role == "admin") {
                    DriveAction("重命名") {
                        renameText = item.name
                        renameItem = item
                        selected = null
                    }
                    DriveAction("删除", danger = true, description = "drive-delete:${item.id}") {
                        deleteTarget = item
                        selected = null
                    }
                }
            }
        }
    }
    val itemToDelete = deleteTarget
    if (itemToDelete != null) {
        ConfirmDialog(
            title = if (itemToDelete.type == "folder") "删除文件夹" else "删除文件",
            message = if (itemToDelete.type == "folder") {
                "确定删除文件夹「${itemToDelete.name}」？文件夹内的全部文件和子文件夹会一并删除，且无法恢复。"
            } else {
                "确定删除文件「${itemToDelete.name}」？删除后无法恢复，也不能撤销。"
            },
            confirmText = "确认删除",
            danger = true,
            busy = deleteBusy,
            onConfirm = {
                if (deleteBusy) return@ConfirmDialog
                deleteBusy = true
                scope.launch {
                    try {
                        state.api.deleteDriveItem(itemToDelete.id)
                        state.refresh()
                        path = path.filter { it.id != itemToDelete.id }
                        deleteTarget = null
                        state.toast("已删除，无法恢复")
                    } catch (e: Exception) {
                        state.toast(e.message ?: "删除失败，请重试")
                    } finally {
                        deleteBusy = false
                    }
                }
            },
            onDismiss = { deleteTarget = null }
        )
    }

    val renameTarget = renameItem
    if (renameTarget != null) {
        Dialog(onDismissRequest = { renameItem = null }) {
            Column(modifier = Modifier.background(Panel).padding(20.dp)) {
                Text("重命名", fontSize = 18.sp, fontWeight = FontWeight.Black, color = Ink)
                Spacer(Modifier.height(12.dp))
                WField("名称", renameText, { renameText = it }, "输入新名称")
                Spacer(Modifier.height(14.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    GhostButton("取消") { renameItem = null }
                    PrimaryButton("保存", modifier = Modifier.weight(1f)) {
                        if (renameText.isBlank()) {
                            state.toast("名称不能为空")
                            return@PrimaryButton
                        }
                        scope.launch {
                            try {
                                state.api.renameDriveItem(renameTarget.id, renameText.trim())
                                state.refresh()
                                renameItem = null
                                state.toast("已重命名")
                            } catch (e: Exception) {
                                state.toast(e.message ?: "重命名失败")
                            }
                        }
                    }
                }
            }
        }
    }
    val previewItem = preview
    if (previewItem != null) {
        DrivePreviewDialog(
            state = state,
            item = previewItem,
            onClose = { preview = null },
            onMore = {
                selected = previewItem
                preview = null
            }
        )
    }
}

@Composable
private fun DriveAction(text: String, danger: Boolean = false, description: String? = null, onClick: () -> Unit) {
    Text(
        text = text,
        fontSize = 14.sp,
        fontWeight = FontWeight.Bold,
        color = if (danger) Danger else Ink,
        modifier = Modifier
            .fillMaxWidth()
            .then(if (description != null) Modifier.semantics { contentDescription = description } else Modifier)
            .clickable { onClick() }
            .padding(horizontal = 18.dp, vertical = 13.dp)
    )
}
