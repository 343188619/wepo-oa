package com.wepo.oa.ui

import android.Manifest
import android.content.pm.PackageManager
import android.util.Base64
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.core.content.ContextCompat
import coil.compose.AsyncImage
import com.wepo.oa.data.AppState
import com.wepo.oa.data.Department
import com.wepo.oa.data.User
import com.wepo.oa.ui.theme.Acid
import com.wepo.oa.ui.theme.Danger
import com.wepo.oa.ui.theme.Faint
import com.wepo.oa.ui.theme.Ink
import com.wepo.oa.ui.theme.Line
import com.wepo.oa.ui.theme.Muted
import com.wepo.oa.ui.theme.Panel
import com.wepo.oa.ui.theme.Paper
import com.wepo.oa.ui.theme.Paper2
import com.wepo.oa.util.compressImage
import com.wepo.oa.util.roleLabel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private sealed class OrgRow {
    data class DeptRow(val dept: Department, val depth: Int, val expanded: Boolean, val hasChildren: Boolean) : OrgRow()
    data class MemberRow(val user: User, val depth: Int) : OrgRow()
}

@Composable
fun ContactsScreen(state: AppState, onOpenProfile: ((String) -> Unit)? = null) {
    val boot = state.boot ?: return
    val scope = rememberCoroutineScope()
    val dockInset = com.wepo.oa.LocalDockInset.current
    val orgListState = rememberPersistentLazyListState("contacts:org")
    val friendListState = rememberPersistentLazyListState("contacts:friends")
    val searchListState = rememberPersistentLazyListState("contacts:search")
    var query by remember { mutableStateOf("") }
    var mode by remember { mutableStateOf(0) }
    var expanded by remember { mutableStateOf(setOf<String>()) }
    // 首屏错峰入场只在进入页面后的短时间内生效；后续滚动新出现的行直接显示，避免逐行动画造成卡顿。
    var staggerEntrance by remember { mutableStateOf(true) }
    LaunchedEffect(Unit) {
        delay(700)
        staggerEntrance = false
    }
    var contactTab by remember { mutableStateOf(0) }
    var showRequests by remember { mutableStateOf(state.showFriendRequests) }
    val incomingRequests = state.friendRequests.filter { it.status == "pending" && it.direction == "incoming" }
    var friendQuery by remember { mutableStateOf("") }
    var friendResults by remember { mutableStateOf<List<User>>(emptyList()) }
    var searchingFriends by remember { mutableStateOf(false) }
    var searchError by remember { mutableStateOf("") }

    LaunchedEffect(state.friendRequestFocusToken) {
        if (state.showFriendRequests || state.friendRequestFocusToken > 0) {
            contactTab = 1
            showRequests = true
            state.showFriendRequests = false
        }
    }

    val departments = boot.departments
    val users = remember(boot.users) { boot.users.filter { it.role != "bot" } }
    // 部门成员索引只在 users/departments 变化时重建，展开/搜索不再全量 filter。
    val membersByDept = remember(users) { users.groupBy { it.deptId } }
    val orgDepartments = remember(departments) {
        val positionNames = setOf("主席（理事长）", "主席", "副主席", "秘书长")
        departments.filter { it.name !in positionNames }
    }

    val rows = remember(orgDepartments, membersByDept, expanded, mode) {
        if (mode == 1) {
            users.map { OrgRow.MemberRow(it, 0) }
        } else {
            val result = mutableListOf<OrgRow>()
            orgDepartments.forEach { dept ->
                val members = membersByDept[dept.id].orEmpty()
                result.add(OrgRow.DeptRow(dept, 0, expanded.contains(dept.id), members.isNotEmpty()))
                if (expanded.contains(dept.id)) {
                    members.forEach { result.add(OrgRow.MemberRow(it, 1)) }
                }
            }
            result
        }
    }

    val filteredUsers = remember(query, users, boot.departments) {
        if (query.isBlank()) emptyList() else users.asSequence().filter { user ->
            val deptName = state.deptName(user.deptId)
            user.searchableByViewer && (user.name.contains(query, true) || user.title.contains(query, true) ||
                user.employeeNo.contains(query, true) || user.username.contains(query, true) ||
                user.phone.contains(query, true) || deptName.contains(query, true))
        }.take(50).toList()
    }

    fun searchFriends() {
        if (friendQuery.trim().length < 2) {
            searchError = "请输入至少 2 位手机号、账号或姓名"
            return
        }
        searchingFriends = true
        searchError = ""
        scope.launch {
            runCatching { state.api.searchFriends(friendQuery) }
                .onSuccess { friendResults = it.users.take(30) }
                .onFailure { searchError = state.sanitizeError(it.message) }
            searchingFriends = false
        }
    }

    Column(modifier = Modifier.fillMaxSize().background(Paper)) {
        AppHeader(
            title = "通讯录",
            subtitle = "${boot.tenant.name} · ${users.size} 位成员 / ${departments.size} 个部门",
            actions = {
                SmallAction("刷新") { scope.launch { state.refresh(silent = false, announce = true) } }
                SmallAction("发起") { state.push("new-chat") }
            }
        )
        Box(modifier = Modifier.padding(horizontal = 18.dp, vertical = 8.dp)) {
            WField("搜索成员", query, { query = it }, "姓名 / 职位 / 工号 / 部门")
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Chip("组织架构", selected = contactTab == 0) { contactTab = 0; mode = 0 }
            FriendTabChip(
                text = "好友",
                count = incomingRequests.size,
                selected = contactTab == 1,
                onClick = { contactTab = 1 }
            )
            Chip("全部成员", selected = contactTab == 2) { contactTab = 2; mode = 1 }
        }
        Spacer(Modifier.height(6.dp))
        if (contactTab == 1) {
            LazyColumn(
                state = friendListState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = dockInset)
            ) {
                item {
                    Column(modifier = Modifier.padding(horizontal = 18.dp, vertical = 6.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text("新的朋友", fontSize = 15.sp, fontWeight = FontWeight.Black, color = Ink)
                                    if (incomingRequests.isNotEmpty()) {
                                        Spacer(Modifier.width(8.dp))
                                        FriendCountBadge(incomingRequests.size)
                                    }
                                }
                                Text(
                                    if (incomingRequests.isNotEmpty()) "${incomingRequests.size} 条新申请待处理 · 点击接受即可添加好友"
                                    else "暂无待处理申请 · 接受后可发起新单聊",
                                    fontSize = 10.sp,
                                    color = if (incomingRequests.isNotEmpty()) Danger else Muted,
                                    fontWeight = if (incomingRequests.isNotEmpty()) FontWeight.Bold else FontWeight.Medium
                                )
                            }
                            SmallAction(if (showRequests) "收起" else "查看") { showRequests = !showRequests }
                        }
                        if (showRequests) {
                            state.friendRequests.take(30).forEach { request ->
                                FriendRequestRow(
                                    state = state,
                                    request = request,
                                    highlighted = request.id == state.highlightedFriendRequestId
                                )
                                Hairline()
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        WField("搜索手机号 / 账号 / 姓名", friendQuery, { friendQuery = it }, "至少 2 个字符")
                        if (searchError.isNotBlank()) {
                            Text(searchError, fontSize = 10.sp, color = Danger, modifier = Modifier.padding(top = 6.dp))
                        }
                        Row(modifier = Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            PrimaryButton(if (searchingFriends) "搜索中…" else "搜索好友", modifier = Modifier.weight(1f), enabled = !searchingFriends) { searchFriends() }
                        }
                    }
                }
                items(friendResults, key = { "friend-search-" + it.id }) { user ->
                    Row(modifier = Modifier.fillMaxWidth().padding(end = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.weight(1f)) {
                            UserRow(state, user, indent = 18) { state.push("profile", user.id) }
                        }
                        FriendActionButton(state, user)
                    }
                }
                item { SectionLabel("我的好友", "${state.friends.size}") }
                items(state.friends, key = { "friend-" + it.id }) { user ->
                    UserRow(state, user) { state.push("profile", user.id) }
                }
                if (state.friends.isEmpty()) item { EmptyState("还没有好友", "可通过上方搜索手机号、账号或姓名发起申请") }
            }
            return@Column
        }
        if (query.isNotBlank()) {
            LazyColumn(
                state = searchListState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = dockInset)
            ) {
                items(filteredUsers, key = { it.id }) { user ->
                    UserRow(state, user) {
                        if (onOpenProfile != null) onOpenProfile(user.id) else state.push("profile", user.id)
                    }
                }
                if (filteredUsers.isEmpty()) item { EmptyState("没有匹配的成员") }
            }
            return@Column
        }
        LazyColumn(
            state = orgListState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = dockInset)
        ) {
            items(rows.size, key = { index ->
                when (val row = rows[index]) {
                    is OrgRow.DeptRow -> "d" + row.dept.id
                    is OrgRow.MemberRow -> "u" + row.user.id
                }
            }) { index ->
                val row = rows[index]
                val rowKey = when (row) {
                    is OrgRow.DeptRow -> "d" + row.dept.id
                    is OrgRow.MemberRow -> "u" + row.user.id
                }
                StaggeredAppear(index = index.coerceAtMost(8), key = rowKey, animate = staggerEntrance) {
                    when (row) {
                    is OrgRow.DeptRow -> {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .pressClickable(pressScale = 0.985f) {
                                    expanded = if (expanded.contains(row.dept.id)) expanded - row.dept.id else expanded + row.dept.id
                                }
                                .background(if (row.depth == 0) Paper2 else Paper)
                                .padding(start = (18 + row.depth * 14).dp, end = 18.dp, top = 11.dp, bottom = 11.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (row.hasChildren) {
                                Text(
                                    text = if (row.expanded) "−" else "+",
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Black,
                                    color = Ink,
                                    modifier = Modifier.width(20.dp)
                                )
                            } else {
                                Spacer(Modifier.width(20.dp))
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    row.dept.name,
                                    fontSize = if (row.depth == 0) 15.sp else 14.sp,
                                    fontWeight = if (row.depth == 0) FontWeight.Black else FontWeight.Bold,
                                    color = Ink
                                )
                                Text(
                                    "负责人 ${state.userById(row.dept.leaderId)?.name ?: "—"} · ${row.dept.memberCount} 人",
                                    fontSize = 10.sp,
                                    color = Muted
                                )
                            }
                            Text(
                                text = if (row.expanded) "收起" else "展开",
                                fontSize = 10.sp,
                                color = Faint
                            )
                        }
                        Hairline()
                    }
                    is OrgRow.MemberRow -> UserRow(state, row.user, indent = 30 + row.depth * 14) {
                        if (onOpenProfile != null) onOpenProfile(row.user.id) else state.push("profile", row.user.id)
                    }
                    }
                }
            }
            item { Spacer(Modifier.height(24.dp)) }
        }
    }
}

@Composable
private fun UserRow(state: AppState, user: User, indent: Int = 18, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .pressClickable(pressScale = 0.985f) { onClick() }
            .padding(start = indent.dp, end = 18.dp, top = 9.dp, bottom = 9.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Avatar(user = user, size = 38.dp, state = state, showOnline = true)
        Column(modifier = Modifier.padding(start = 11.dp).weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(user.name, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Ink)
                if (user.status == "frozen") {
                    Spacer(Modifier.width(6.dp))
                    Badge("已冻结", tone = Line, textColor = Muted)
                }
            }
            Text(
                text = "${user.title} · ${state.deptName(user.deptId)}",
                fontSize = 10.sp,
                color = Muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Text(
            text = if (user.online) "在线" else "离线",
            fontSize = 9.sp,
            color = if (user.online) Ink else Faint
        )
    }
    Hairline(Line)
}

@Composable
fun ProfileScreen(state: AppState, userId: String, embedded: Boolean = false) {
    val user = state.userById(userId)
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    if (user == null) {
        Column(modifier = Modifier.fillMaxSize().background(Paper)) {
            AppHeader(title = "成员资料", onBack = { state.pop() })
            EmptyState("未找到该成员")
        }
        return
    }
    val profileListState = rememberPersistentLazyListState("profile:$userId")
    val isMe = user.id == state.me?.id
    val dept = state.deptById(user.deptId)
    val moments = state.momentsOf(user.id)
    var editing by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var editName by remember { mutableStateOf("") }
    var editTitle by remember { mutableStateOf("") }
    var editPhone by remember { mutableStateOf("") }
    var editPhoneCode by remember { mutableStateOf("") }
    var phoneCodeCountdown by remember { mutableStateOf(0) }
    var sendingPhoneCode by remember { mutableStateOf(false) }
    var editEmail by remember { mutableStateOf("") }
    var editAvatar by remember { mutableStateOf<String?>(null) }
    var confirmRemoveCover by remember { mutableStateOf(false) }
    var confirmRemoveAvatar by remember { mutableStateOf(false) }
    var friendRequiredFor by remember { mutableStateOf<String?>(null) }
    var deleteFriendConfirm by remember { mutableStateOf(false) }
    LaunchedEffect(phoneCodeCountdown) {
        if (phoneCodeCountdown > 0) {
            delay(1000)
            phoneCodeCountdown -= 1
        }
    }

    fun openChat() {
        scope.launch {
            try {
                val existing = state.boot?.conversations?.firstOrNull {
                    it.type == "direct" && it.memberIds.contains(user.id)
                }
                if (existing != null) {
                    state.push("chat", existing.id)
                    return@launch
                }
                val response = state.api.createConversation("direct", null, listOf(user.id))
                state.refresh()
                if (state.routes.isNotEmpty() && state.routes.last().name == "profile") state.pop()
                state.push("chat", response.conversation.id)
            } catch (e: Exception) {
                if (e is com.wepo.oa.data.ApiException && e.friendRequired) {
                    friendRequiredFor = user.id
                } else {
                    state.error(e.message)
                }
            }
        }
    }

    fun launchCall(mode: String) {
        state.startPrivateCall(user.id, user.name, mode)
    }

    var pendingCallMode by remember { mutableStateOf<String?>(null) }
    val callPermissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        val mode = pendingCallMode ?: return@rememberLauncherForActivityResult
        pendingCallMode = null
        val micOk = result[Manifest.permission.RECORD_AUDIO] == true ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        val cameraOk = result[Manifest.permission.CAMERA] == true ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        if (micOk && (mode == "audio" || cameraOk)) launchCall(mode)
        else state.toast("需要摄像头和麦克风权限才能通话")
    }

    fun call(mode: String) {
        val needed = if (mode == "video") {
            arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO)
        } else {
            arrayOf(Manifest.permission.RECORD_AUDIO)
        }
        val missing = needed.any {
            ContextCompat.checkSelfPermission(context, it) != PackageManager.PERMISSION_GRANTED
        }
        if (missing) {
            pendingCallMode = mode
            callPermissionLauncher.launch(needed)
            return
        }
        launchCall(mode)
    }

    val avatarPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            scope.launch {
                val bytes = compressImage(context, uri, 480, 84)
                if (bytes == null) {
                    state.toast("头像读取失败")
                } else {
                    editAvatar = "data:image/jpeg;base64," + Base64.encodeToString(bytes, Base64.NO_WRAP)
                }
            }
        }
    }
    val coverPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            scope.launch {
                val bytes = compressImage(context, uri, 1600, 82)
                if (bytes == null) {
                    state.toast("封面读取失败")
                    return@launch
                }
                val dataUrl = "data:image/jpeg;base64," + Base64.encodeToString(bytes, Base64.NO_WRAP)
                state.updateProfile(coverUrl = dataUrl)
                    .onSuccess { state.toast("封面已更新") }
                    .onFailure { state.toast(it.message ?: "封面上传失败") }
            }
        }
    }
    val quickCoverPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            scope.launch {
                val bytes = compressImage(context, uri, 1600, 82)
                if (bytes == null) {
                    state.toast("封面读取失败")
                    return@launch
                }
                val dataUrl = "data:image/jpeg;base64," + Base64.encodeToString(bytes, Base64.NO_WRAP)
                state.updateProfile(coverUrl = dataUrl)
                    .onSuccess { state.toast("封面已更新") }
                    .onFailure { state.toast(it.message ?: "封面上传失败") }
            }
        }
    }

    fun sendPhoneCode() {
        if (sendingPhoneCode || phoneCodeCountdown > 0) return
        val nextPhone = editPhone.trim()
        if (!Regex("^1[3-9]\\d{9}$").matches(nextPhone)) {
            state.toast("请输入有效的 11 位手机号")
            return
        }
        if (nextPhone == user.phone) {
            state.toast("新手机号不能与当前手机号相同")
            return
        }
        sendingPhoneCode = true
        scope.launch {
            runCatching { state.api.sendPhoneChangeSms(nextPhone) }
                .onSuccess {
                    phoneCodeCountdown = 60
                    state.success("验证码已发送，请留意短信")
                }
                .onFailure { state.error(it.message) }
            sendingPhoneCode = false
        }
    }

    fun saveProfile() {
        if (editName.isBlank()) {
            state.toast("姓名不能为空")
            return
        }
        val nextPhone = editPhone.trim()
        val phoneChanged = nextPhone != user.phone
        if (phoneChanged && !Regex("^1[3-9]\\d{9}$").matches(nextPhone)) {
            state.toast("请输入有效的 11 位手机号")
            return
        }
        if (phoneChanged && !Regex("^\\d{6}$").matches(editPhoneCode.trim())) {
            state.toast("请填写新手机号的短信验证码")
            return
        }
        if (busy) return
        busy = true
        scope.launch {
            state.updateProfile(
                name = editName.trim(),
                title = editTitle.trim(),
                phone = nextPhone,
                email = editEmail.trim(),
                avatarUrl = editAvatar,
                coverUrl = null,
                phoneSmsCode = if (phoneChanged) editPhoneCode.trim() else null
            ).onSuccess {
                editing = false
                editAvatar = null
                editPhoneCode = ""
                state.toast("资料已更新")
            }.onFailure {
                state.toast(it.message ?: "资料更新失败")
            }
            busy = false
        }
    }

    LazyColumn(state = profileListState, modifier = Modifier.fillMaxSize().background(Paper)) {
        item {
            Column {
                AppHeader(title = "成员资料", onBack = if (embedded) null else ({ state.pop() }))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(158.dp)
                        .background(Paper2)
                ) {
                    val cover = state.api.fileUrl(
                        com.wepo.oa.data.MediaCache.profileImage(
                            user.coverUrl,
                            user.coverVersion ?: user.profileImageVersion
                        )
                    )
                    if (!cover.isNullOrBlank()) {
                        AsyncImage(
                            model = coil.request.ImageRequest.Builder(context)
                                .data(cover)
                                .memoryCacheKey(com.wepo.oa.data.MediaCache.imageKey(cover))
                                .diskCacheKey(com.wepo.oa.data.MediaCache.imageKey(cover))
                                .build(),
                            contentDescription = t("朋友圈封面"),
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        Text(
                            "还没有设置朋友圈封面",
                            fontSize = 11.sp,
                            color = Muted,
                            modifier = Modifier.align(Alignment.Center)
                        )
                    }
                    if (isMe) {
                        Text(
                            if (cover.isNullOrBlank()) "设置封面" else "更换封面",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = Ink,
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .background(Paper.copy(alpha = 0.86f))
                                .clickable { quickCoverPicker.launch("image/*") }
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                    }
                }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Panel)
                        .padding(18.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Avatar(user = user, size = 64.dp, state = state, showOnline = true)
                        Column(modifier = Modifier.padding(start = 14.dp).weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    user.name,
                                    fontSize = 24.sp,
                                    fontWeight = FontWeight.Black,
                                    color = Ink,
                                    letterSpacing = (-0.5).sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false)
                                )
                                Spacer(Modifier.width(7.dp))
                                VerifiedBadge(state, user.id, size = 19.dp)
                            }
                            Text("${user.title} · ${state.deptName(user.deptId)}", fontSize = 12.sp, color = Muted)
                            Spacer(Modifier.height(6.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Badge(roleLabel(user.role))
                                Badge(if (user.online) "在线" else "离线", tone = if (user.online) Acid else Line, textColor = if (user.online) Ink else Muted)
                            }
                        }
                    }
                    Spacer(Modifier.height(16.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (!isMe) {
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .background(Ink)
                                    .clickable { openChat() }
                                    .padding(vertical = 11.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text("发消息", color = Paper, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                            }
                            FriendActionButton(state, user)
                            GhostButton("语音", modifier = Modifier.weight(1f)) { call("audio") }
                            GhostButton("视频", modifier = Modifier.weight(1f)) { call("video") }
                        } else {
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .background(Ink)
                                    .clickable { state.tab = 6; state.routes.clear() }
                                    .padding(vertical = 11.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text("进入我的工作台", color = Paper, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                    if (isMe) {
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            GhostButton("编辑资料", modifier = Modifier.weight(1f)) {
                                editName = user.name
                                editTitle = user.title
                                editPhone = user.phone
                                editEmail = user.email
                                editAvatar = null
                                editing = true
                            }
                            GhostButton("更换封面", modifier = Modifier.weight(1f)) {
                                quickCoverPicker.launch("image/*")
                            }
                            if (!user.coverUrl.isNullOrBlank()) {
                                GhostButton("移除封面", modifier = Modifier.weight(1f), tone = com.wepo.oa.ui.theme.Danger) {
                                    confirmRemoveCover = true
                                }
                            }
                        }
                    }
                }
                Hairline()
                SectionLabel("组织信息")
                InfoRow("工号", user.employeeNo)
                InfoRow("部门", dept?.name ?: state.deptName(user.deptId))
                InfoRow("部门负责人", state.userById(dept?.leaderId)?.name ?: "—")
                InfoRow("角色", roleLabel(user.role))
                InfoRow("入职日期", user.joinDate.ifBlank { "—" })
                user.gender?.takeIf { it.isNotBlank() }?.let { InfoRow("性别", it) }
                user.birthDate?.takeIf { it.isNotBlank() }?.let { raw ->
                    InfoRow("生日 / 年龄", raw.take(10) + ageText(raw))
                }
                InfoRow("账号状态", if (user.status == "active") "在职" else "已冻结")
                SectionLabel("联系方式")
                InfoRow("邮箱", user.email.ifBlank { "—" })
                InfoRow("手机", user.phone.ifBlank { "—" })
                SectionLabel("朋友圈动态", "${moments.size}")
                if (moments.isEmpty()) {
                    Text(
                        "暂无朋友圈动态",
                        fontSize = 11.sp,
                        color = Muted,
                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 8.dp)
                    )
                } else {
                    moments.take(5).forEach { moment ->
                        Column(modifier = Modifier.padding(horizontal = 18.dp, vertical = 8.dp)) {
                            Text(moment.content.ifBlank { "[图片动态]" }, fontSize = 13.sp, color = Ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Text(
                                "${moment.visibility} · ${moment.images.size} 张图片",
                                fontSize = 9.sp,
                                color = Faint
                            )
                        }
                        Hairline(Line)
                    }
                    Text(
                        "查看全部朋友圈 →",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = Ink,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { state.push("moments") }
                            .padding(horizontal = 18.dp, vertical = 10.dp)
                    )
                }
                Spacer(Modifier.height(16.dp))
                if (!isMe) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { state.push("new-chat") }
                            .padding(horizontal = 18.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("添加到群聊", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Ink)
                        Spacer(Modifier.weight(1f))
                        Text("→", fontSize = 16.sp, color = Faint)
                    }
                    Hairline()
                    if (state.isFriend(user.id)) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { deleteFriendConfirm = true }
                                .padding(horizontal = 18.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("删除好友", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Danger)
                            Spacer(Modifier.weight(1f))
                            Text("删除不影响历史会话", fontSize = 10.sp, color = Muted)
                        }
                        Hairline()
                    }
                }
                Spacer(Modifier.height(30.dp))
            }
        }
    }

    friendRequiredFor?.let { target ->
        FriendRequiredDialog(state, target) { friendRequiredFor = null }
    }

    if (deleteFriendConfirm) {
        ConfirmDialog(
            title = "删除好友",
            message = "删除后，历史单聊和群聊仍保留；之后新建单聊需要重新申请好友。此操作可再次通过申请恢复。",
            confirmText = "确认删除",
            danger = true,
            onConfirm = {
                scope.launch {
                    runCatching { state.api.deleteFriend(user.id) }
                        .onSuccess {
                            deleteFriendConfirm = false
                            state.success("好友已删除，历史会话未删除")
                            state.refreshFriends()
                        }
                        .onFailure { state.error(it.message) }
                }
            },
            onDismiss = { deleteFriendConfirm = false }
        )
    }

    if (editing) {
        Dialog(onDismissRequest = { if (!busy) editing = false }) {
            Column(modifier = Modifier.background(Panel).padding(18.dp)) {
                Text("编辑资料", fontSize = 19.sp, fontWeight = FontWeight.Black, color = Ink)
                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val previewAvatar = editAvatar
                    if (!previewAvatar.isNullOrBlank()) {
                        AsyncImage(
                            model = previewAvatar,
                            contentDescription = t("头像预览"),
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.size(58.dp)
                        )
                    } else {
                        Avatar(
                            user = if (previewAvatar != null) user.copy(avatarUrl = null) else user,
                            size = 58.dp,
                            state = state
                        )
                    }
                    GhostButton("更换头像", modifier = Modifier.padding(start = 12.dp)) {
                        avatarPicker.launch("image/*")
                    }
                    if (!user.avatarUrl.isNullOrBlank() || editAvatar != null) {
                        GhostButton(
                            "移除头像",
                            modifier = Modifier.padding(start = 8.dp),
                            tone = com.wepo.oa.ui.theme.Danger
                        ) {
                            confirmRemoveAvatar = true
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                WField("姓名", editName, { editName = it }, "真实姓名")
                Spacer(Modifier.height(8.dp))
                WField("职位", editTitle, { editTitle = it }, "例如：项目负责人")
                Spacer(Modifier.height(8.dp))
                WField("手机号", editPhone, { editPhone = it }, "11 位手机号")
                if (editPhone.trim() != user.phone) {
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.Bottom) {
                        WField(
                            "新手机号验证码",
                            editPhoneCode,
                            { editPhoneCode = it },
                            "6 位验证码",
                            keyboardType = androidx.compose.ui.text.input.KeyboardType.Number,
                            modifier = Modifier.weight(1f)
                        )
                        Box(
                            modifier = Modifier
                                .height(56.dp)
                                .border(1.dp, if (phoneCodeCountdown > 0 || sendingPhoneCode) Line else Ink)
                                .pressClickable(enabled = phoneCodeCountdown == 0 && !sendingPhoneCode) { sendPhoneCode() }
                                .padding(horizontal = 12.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                when {
                                    sendingPhoneCode -> "发送中…"
                                    phoneCodeCountdown > 0 -> "${phoneCodeCountdown}s"
                                    else -> "获取验证码"
                                },
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (phoneCodeCountdown > 0 || sendingPhoneCode) Muted else Ink
                            )
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                WField("邮箱", editEmail, { editEmail = it }, "name@example.com")
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    GhostButton("更换封面") { coverPicker.launch("image/*") }
                }
                Spacer(Modifier.height(14.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    GhostButton("取消") { if (!busy) editing = false }
                    PrimaryButton(if (busy) "保存中…" else "保存资料", modifier = Modifier.weight(1f), enabled = !busy) {
                        saveProfile()
                    }
                }
            }
        }
    }

    if (confirmRemoveCover) {
        ConfirmDialog(
            title = "移除封面",
            message = "确定移除当前朋友圈封面？移除后不会保留原图，需要重新上传才能恢复。",
            confirmText = "确认移除",
            danger = true,
            busy = busy,
            onConfirm = {
                if (busy) return@ConfirmDialog
                busy = true
                scope.launch {
                    state.updateProfile(coverUrl = "")
                        .onSuccess {
                            confirmRemoveCover = false
                            state.toast("封面已移除，无法撤销")
                        }
                        .onFailure { state.toast(it.message ?: "移除失败") }
                    busy = false
                }
            },
            onDismiss = { confirmRemoveCover = false }
        )
    }

    if (confirmRemoveAvatar) {
        ConfirmDialog(
            title = "移除头像",
            message = if (editAvatar != null) {
                "确定移除本次选择的新头像，并继续使用原头像？此更改在保存资料后生效。"
            } else {
                "确定移除当前头像？移除后将显示默认头像，需要重新上传才能恢复。"
            },
            confirmText = "确认移除",
            danger = true,
            busy = busy,
            onConfirm = {
                if (busy) return@ConfirmDialog
                if (editAvatar != null) {
                    editAvatar = null
                    confirmRemoveAvatar = false
                    state.toast("已取消新头像选择")
                } else {
                    busy = true
                    scope.launch {
                        state.updateProfile(avatarUrl = "")
                            .onSuccess {
                                confirmRemoveAvatar = false
                                state.toast("头像已移除，无法撤销")
                            }
                            .onFailure { state.toast(it.message ?: "移除失败") }
                        busy = false
                    }
                }
            },
            onDismiss = { confirmRemoveAvatar = false }
        )
    }

}

private fun ageText(birthDate: String): String {
    val date = runCatching {
        java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).apply { isLenient = false }
            .parse(birthDate.take(10))
    }.getOrNull() ?: return ""
    val birth = java.util.Calendar.getInstance().apply { time = date }
    val now = java.util.Calendar.getInstance()
    var age = now.get(java.util.Calendar.YEAR) - birth.get(java.util.Calendar.YEAR)
    if (now.get(java.util.Calendar.DAY_OF_YEAR) < birth.get(java.util.Calendar.DAY_OF_YEAR)) age--
    return if (age >= 0) " · $age 岁" else ""
}

@Composable
private fun InfoRow(label: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 18.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, fontSize = 12.sp, color = Muted, modifier = Modifier.width(92.dp))
        Text(value, fontSize = 13.sp, color = Ink, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
    }
    Hairline(Line)
}
