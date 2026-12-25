package org.wepo2021.office.navigation

import android.annotation.SuppressLint
import android.view.MotionEvent
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.wepo2021.office.core.AppContainer
import org.wepo2021.office.core.model.RemoteLocationPage
import org.wepo2021.office.core.model.RemoteLocationReport
import org.wepo2021.office.core.model.RemoteLocationRequestItem
import org.wepo2021.office.core.model.WeUser
import org.wepo2021.office.core.net.ApiResult
import org.wepo2021.office.core.ui.WeToast
import org.wepo2021.office.core.util.TimeFormat
import org.wepo2021.office.designsystem.material.WeAvatar
import org.wepo2021.office.designsystem.material.WeButton
import org.wepo2021.office.designsystem.material.WeButtonVariant
import org.wepo2021.office.designsystem.material.WeEmptyState
import org.wepo2021.office.designsystem.material.WeIcon
import org.wepo2021.office.designsystem.material.WeIcons
import org.wepo2021.office.designsystem.material.WeSheet
import org.wepo2021.office.designsystem.material.WeText
import org.wepo2021.office.designsystem.material.WeTextField
import org.wepo2021.office.designsystem.material.pressable
import org.wepo2021.office.designsystem.theme.WeTheme
import org.wepo2021.office.designsystem.token.WeRadius
import java.util.Locale

/**
 * 管理后台 · 远程定位：
 * 管理员选择成员发起定位，仅管理员发起后成员 APP 才采集并上报一次位置与手机状态；
 * 成员不在线时请求保持待处理，上线后第一时间上报；地图使用高德地图瓦片。
 */
@Composable
internal fun RemoteLocationPanel(
    container: AppContainer,
    members: List<WeUser>,
    zh: Boolean,
    refreshKey: Int = 0,
) {
    val colors = WeTheme.colors
    val scope = rememberCoroutineScope()
    var selected by remember { mutableStateOf<WeUser?>(null) }
    var pickerOpen by remember { mutableStateOf(false) }
    var page by remember { mutableStateOf(RemoteLocationPage()) }
    var loading by remember { mutableStateOf(false) }
    var requesting by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var selectedReport by remember { mutableStateOf<RemoteLocationReport?>(null) }
    var refreshTick by remember { mutableIntStateOf(0) }
    var revokingId by remember { mutableStateOf<String?>(null) }
    val latestRequest = page.requests.firstOrNull()
    val hasPending = page.requests.any { it.isPending }

    LaunchedEffect(selected?.id, refreshTick, refreshKey) {
        val targetId = selected?.id.orEmpty()
        error = null
        loading = true
        while (true) {
            when (val r = container.admin.locationRequests(targetId, 30)) {
                is ApiResult.Ok -> {
                    page = r.value
                    error = null
                    if (targetId.isNotBlank()) {
                        val latestWithCoords = r.value.requests.firstOrNull { it.report?.hasCoordinates == true }?.report
                        val latestLocation = r.value.location?.takeIf { it.hasCoordinates }
                        if (latestWithCoords != null || latestLocation != null) {
                            selectedReport = latestLocation ?: latestWithCoords
                        }
                    }
                    loading = false
                    val pending = r.value.requests.any { it.isPending }
                    if (!pending) break
                    delay(3000)
                }
                is ApiResult.Err -> {
                    error = r.error.serverMessage.orEmpty().ifBlank { if (zh) "定位记录加载失败" else "Failed to load" }
                    loading = false
                    break
                }
            }
        }
    }

    fun revokeRequest(item: RemoteLocationRequestItem) {
        if (revokingId != null) return
        revokingId = item.id
        scope.launch {
            when (val r = container.admin.revokeLocationRequest(item.id)) {
                is ApiResult.Ok -> {
                    page = page.copy(requests = page.requests.map { if (it.id == item.id) r.value else it })
                    error = null
                    WeToast.success(if (zh) "已撤销该定位请求" else "Location request revoked")
                    refreshTick++
                }
                is ApiResult.Err -> {
                    val msg = r.error.serverMessage.orEmpty().ifBlank { if (zh) "撤销失败" else "Revoke failed" }
                    error = msg
                    WeToast.error(msg)
                }
            }
            revokingId = null
        }
    }

    fun selectMember(user: WeUser?) {
        selected = user
        page = RemoteLocationPage()
        selectedReport = null
        error = null
        refreshTick++
    }

    fun requestLocation(user: WeUser) {
        if (requesting) return
        requesting = true
        scope.launch {
            when (val r = container.admin.requestLocation(user.id)) {
                is ApiResult.Ok -> {
                    val (request, online) = r.value
                    page = page.copy(requests = listOf(request) + page.requests.filterNot { it.id == request.id })
                    selectedReport = selectedReport ?: page.location
                    error = null
                    refreshTick++
                    WeToast.success(
                        if (online) {
                            if (zh) "已发起定位，对方在线将立即上报" else "Location requested; online member will report now"
                        } else {
                            if (zh) "已发起定位，对方当前离线，上线后会自动上报" else "Location requested; member is offline and will report once online"
                        },
                    )
                }
                is ApiResult.Err -> {
                    val msg = r.error.serverMessage.orEmpty().ifBlank { if (zh) "发起定位失败" else "Failed to request location" }
                    error = msg
                    WeToast.error(msg)
                }
            }
            requesting = false
        }
    }

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = 4.dp, bottom = 110.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        // 成员选择
        item(key = "member") {
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(WeRadius.r12))
                    .background(colors.surface)
                    .padding(12.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (selected != null) {
                        WeAvatar(name = selected!!.name, size = 40.dp, url = selected!!.avatarUrl, online = selected!!.online)
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            WeText(selected!!.name, style = WeTheme.type.callout.copy(fontWeight = FontWeight.SemiBold), color = colors.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            WeText(
                                listOfNotNull(
                                    selected!!.deptName,
                                    selected!!.title,
                                    if (selected!!.online) (if (zh) "在线" else "Online") else (if (zh) "离线" else "Offline"),
                                ).filter { it.isNotBlank() }.joinToString(" · "),
                                style = WeTheme.type.caption2,
                                color = colors.ink3,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    } else {
                        Column(Modifier.weight(1f)) {
                            WeText(if (zh) "选择要定位的成员" else "Choose a member", style = WeTheme.type.callout.copy(fontWeight = FontWeight.SemiBold), color = colors.ink)
                            WeText(
                                if (zh) "只有发起定位后，对方 App 才会采集并上传一次位置" else "The member's app uploads location only after you request it",
                                style = WeTheme.type.caption2,
                                color = colors.ink3,
                            )
                        }
                    }
                    Spacer(Modifier.width(8.dp))
                    WeButton(
                        text = if (zh) (if (selected == null) "选择成员" else "更换") else (if (selected == null) "Select" else "Change"),
                        onClick = { pickerOpen = true },
                        variant = WeButtonVariant.Secondary,
                    )
                }
                if (selected != null) {
                    Spacer(Modifier.height(10.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        WeButton(
                            text = if (requesting) (if (zh) "正在发起…" else "Requesting…") else if (zh) "发起定位" else "Request location",
                            onClick = { selected?.let(::requestLocation) },
                            enabled = !requesting,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }

        if (selected == null) {
            if (page.requests.isNotEmpty()) {
                item(key = "all-history") {
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(WeRadius.r12))
                            .background(colors.surface)
                            .padding(12.dp),
                    ) {
                        WeText(
                            text = if (zh) "最近定位记录" else "Recent location requests",
                            style = WeTheme.type.subhead.copy(fontWeight = FontWeight.SemiBold),
                            color = colors.ink,
                        )
                        WeText(
                            text = if (zh) "点击记录查看该成员最新位置；未上报的请求会一直保留，直到对方上报或手动撤销" else "Tap a record to view the member; pending requests stay until reported or revoked",
                            style = WeTheme.type.caption2,
                            color = colors.ink3,
                        )
                        Spacer(Modifier.height(6.dp))
                        page.requests.take(20).forEach { item ->
                            LocationHistoryRow(
                                item = item,
                                zh = zh,
                                active = false,
                                showTarget = true,
                                revoking = revokingId == item.id,
                                onClick = {
                                    val member = members.firstOrNull { it.id == item.targetId }
                                    if (member != null) {
                                        selected = member
                                        page = RemoteLocationPage(requests = listOf(item))
                                        selectedReport = item.report?.takeIf { it.hasCoordinates }
                                        error = null
                                        refreshTick++
                                    }
                                },
                                onRevoke = { revokeRequest(item) },
                            )
                        }
                    }
                }
            } else {
                item(key = "empty") {
                    WeEmptyState(
                        title = if (zh) "尚未选择成员" else "No member selected",
                        hint = if (zh) "选择成员并发起定位后，可在地图上查看精确位置、电量、WiFi 与手机状态；离线成员会在上线后第一时间自动上报。" else "Select a member and request location to view precise position, battery, Wi-Fi and device status on the map.",
                    )
                }
            }
        } else {
            if (latestRequest?.isPending == true) {
                item(key = "pending") {
                    val targetOnline = page.online ?: selected?.online ?: false
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(WeRadius.r12))
                            .background(colors.accentSoft.copy(alpha = 0.7f))
                            .border(1.dp, colors.sand.copy(alpha = 0.5f), RoundedCornerShape(WeRadius.r12))
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        WeIcon(WeIcons.Location, contentDescription = null, size = 18.dp, tint = colors.accent)
                        Spacer(Modifier.width(8.dp))
                        Column(Modifier.weight(1f)) {
                            WeText(
                                if (zh) "正在等待对方上报位置…" else "Waiting for location report…",
                                style = WeTheme.type.subhead.copy(fontWeight = FontWeight.SemiBold),
                                color = colors.ink,
                            )
                            WeText(
                                if (targetOnline) {
                                    if (zh) "对方当前在线，通常数秒内完成上报；请求不会自动失效" else "Member is online; reporting shortly; request never expires automatically"
                                } else {
                                    if (zh) "对方当前离线，将在其上线后第一时间自动上报；请求不会自动失效" else "Member is offline; will report once online; request never expires automatically"
                                },
                                style = WeTheme.type.caption2,
                                color = colors.ink3,
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        WeText(
                            text = if (revokingId == latestRequest?.id) (if (zh) "撤销中…" else "Revoking…") else (if (zh) "撤销" else "Revoke"),
                            style = WeTheme.type.caption1.copy(fontWeight = FontWeight.SemiBold),
                            color = colors.danger,
                            modifier = Modifier
                                .clip(RoundedCornerShape(WeRadius.r8))
                                .pressable(enabled = revokingId == null, onClick = { latestRequest?.let(::revokeRequest) })
                                .padding(horizontal = 8.dp, vertical = 6.dp),
                        )
                    }
                }
            }
            error?.let { msg ->
                item(key = "error") {
                    WeText(msg, style = WeTheme.type.caption1, color = colors.danger, modifier = Modifier.padding(horizontal = 4.dp))
                }
            }
            // 地图
            item(key = "map") {
                val report = selectedReport
                if (report?.hasCoordinates == true) {
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(WeRadius.r12))
                            .background(colors.surface)
                            .border(1.dp, colors.line, RoundedCornerShape(WeRadius.r12))
                            .padding(8.dp),
                    ) {
                        AmapMapView(
                            lat = report.lat ?: 0.0,
                            lng = report.lng ?: 0.0,
                            label = listOfNotNull(selected?.name, report.address).joinToString(" · "),
                            accuracy = report.accuracy,
                            client = container.http.client,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(300.dp)
                                .clip(RoundedCornerShape(WeRadius.r10)),
                        )
                        Spacer(Modifier.height(6.dp))
                        WeText(
                            text = if (zh) "地图数据 © 高德地图 · 可拖动地图、点击 +/− 缩放" else "Map data © Amap · Drag to pan, +/− to zoom",
                            style = WeTheme.type.caption2,
                            color = colors.ink3,
                        )
                    }
                } else {
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .height(160.dp)
                            .clip(RoundedCornerShape(WeRadius.r12))
                            .background(colors.surface)
                            .border(1.dp, colors.line, RoundedCornerShape(WeRadius.r12)),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        WeIcon(WeIcons.Location, contentDescription = null, size = 28.dp, tint = colors.ink3)
                        Spacer(Modifier.height(6.dp))
                        WeText(
                            if (loading) (if (zh) "加载中…" else "Loading…") else (if (zh) "暂无位置数据，点击上方「发起定位」" else "No location yet. Tap “Request location”"),
                            style = WeTheme.type.subhead,
                            color = colors.ink3,
                        )
                    }
                }
            }
            // 最近一次上报的位置与设备详情
            val report = selectedReport
            if (report != null) {
                item(key = "position") { LocationDetailCard(title = if (zh) "位置信息" else "Position", zh = zh) { PositionRows(report, zh) } }
                item(key = "device") { LocationDetailCard(title = if (zh) "手机状态" else "Device status", zh = zh) { DeviceRows(report, zh) } }
                item(key = "network") { LocationDetailCard(title = if (zh) "网络与 WiFi" else "Network & Wi-Fi", zh = zh) { NetworkRows(report, zh) } }
            }
            // 历史定位记录
            item(key = "history") {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(WeRadius.r12))
                        .background(colors.surface)
                        .padding(12.dp),
                ) {
                    WeText(
                        text = if (zh) "定位记录" else "Location history",
                        style = WeTheme.type.subhead.copy(fontWeight = FontWeight.SemiBold),
                        color = colors.ink,
                    )
                    Spacer(Modifier.height(6.dp))
                    if (page.requests.isEmpty()) {
                        WeText(
                            if (zh) "还没有发起过定位" else "No location requests yet",
                            style = WeTheme.type.caption1,
                            color = colors.ink3,
                        )
                    } else {
                        page.requests.take(20).forEach { item ->
                            LocationHistoryRow(
                                item = item,
                                zh = zh,
                                active = item.report != null && item.report === selectedReport,
                                revoking = revokingId == item.id,
                                onClick = { item.report?.let { selectedReport = it } },
                                onRevoke = { revokeRequest(item) },
                            )
                        }
                    }
                }
            }
            item { Spacer(Modifier.height(6.dp)) }
        }
    }

    if (pickerOpen) {
        MemberPickerSheet(
            members = members,
            zh = zh,
            onDismiss = { pickerOpen = false },
            onPick = { user ->
                pickerOpen = false
                selectMember(user)
            },
        )
    }
}

@Composable
private fun MemberPickerSheet(
    members: List<WeUser>,
    zh: Boolean,
    onDismiss: () -> Unit,
    onPick: (WeUser) -> Unit,
) {
    val colors = WeTheme.colors
    var query by remember { mutableStateOf("") }
    val filtered = remember(members, query) {
        val q = query.trim()
        val list = if (q.isBlank()) members else members.filter {
            it.name.contains(q, true) || it.title.orEmpty().contains(q, true) ||
                it.deptName.orEmpty().contains(q, true) || it.employeeNo.orEmpty().contains(q, true)
        }
        list.sortedWith(compareByDescending<WeUser> { it.online }.thenBy { it.name })
    }
    WeSheet(
        onDismiss = onDismiss,
        title = if (zh) "选择要定位的成员" else "Choose a member",
        subtitle = if (zh) "仅管理员可发起远程定位" else "Only administrators can request location",
    ) {
        WeTextField(
            value = query,
            onValueChange = { query = it },
            placeholder = if (zh) "搜索姓名、职位、部门或工号" else "Search name, title, department or ID",
            leading = { WeIcon(WeIcons.Search, contentDescription = null, size = 15.dp, tint = colors.ink3) },
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(6.dp))
        LazyColumn(Modifier.heightIn(max = 380.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            items(filtered, key = { it.id }) { user ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(WeRadius.r10))
                        .pressable(onClick = { onPick(user) })
                        .padding(horizontal = 6.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    WeAvatar(name = user.name, size = 32.dp, url = user.avatarUrl, online = user.online)
                    Spacer(Modifier.width(9.dp))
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
                    WeText(
                        if (user.online) (if (zh) "在线" else "Online") else (if (zh) "离线" else "Offline"),
                        style = WeTheme.type.caption2,
                        color = if (user.online) colors.accent else colors.ink3,
                    )
                }
            }
        }
    }
}

@Composable
private fun LocationDetailCard(
    title: String,
    zh: Boolean,
    content: @Composable () -> Unit,
) {
    val colors = WeTheme.colors
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(WeRadius.r12))
            .background(colors.surface)
            .padding(12.dp),
    ) {
        WeText(title, style = WeTheme.type.subhead.copy(fontWeight = FontWeight.SemiBold), color = colors.ink)
        Spacer(Modifier.height(8.dp))
        content()
    }
}

@Composable
private fun DetailRow(label: String, value: String, zh: Boolean) {
    val colors = WeTheme.colors
    if (value.isBlank()) return
    Row(
        Modifier.fillMaxWidth().padding(vertical = 3.dp),
        verticalAlignment = Alignment.Top,
    ) {
        WeText(label, style = WeTheme.type.caption1, color = colors.ink3, modifier = Modifier.width(92.dp))
        WeText(value, style = WeTheme.type.caption1, color = colors.ink, modifier = Modifier.weight(1f))
    }
}

@Composable
private fun PositionRows(report: RemoteLocationReport, zh: Boolean) {
    val colors = WeTheme.colors
    if (!report.hasCoordinates) {
        WeText(
            report.error?.takeIf { it.isNotBlank() } ?: if (zh) "未获取到有效位置" else "No valid location",
            style = WeTheme.type.caption1,
            color = colors.danger,
        )
        return
    }
    WeText(
        text = report.address?.takeIf { it.isNotBlank() } ?: if (zh) "已获取经纬度（暂无文字地址）" else "Coordinates obtained (no address)",
        style = WeTheme.type.body.copy(fontWeight = FontWeight.SemiBold),
        color = colors.ink,
    )
    Spacer(Modifier.height(6.dp))
    DetailRow(if (zh) "经纬度" else "Lat/Lng", String.format(Locale.US, "%.6f, %.6f", report.lat ?: 0.0, report.lng ?: 0.0), zh)
    DetailRow(if (zh) "定位精度" else "Accuracy", report.accuracy?.let { String.format(Locale.US, "±%.0f 米", it) } ?: "—", zh)
    DetailRow(if (zh) "定位方式" else "Provider", report.provider ?: "—", zh)
    DetailRow(if (zh) "采集时间" else "Captured", isoLabel(report.capturedAt), zh)
    DetailRow(if (zh) "上报时间" else "Reported", isoLabel(report.reportedAt), zh)
}

@Composable
private fun DeviceRows(report: RemoteLocationReport, zh: Boolean) {
    val ringer = when (report.ringerMode) {
        "silent" -> if (zh) "静音" else "Silent"
        "vibrate" -> if (zh) "振动" else "Vibrate"
        "normal" -> if (zh) "响铃" else "Normal"
        else -> "—"
    }
    DetailRow(
        if (zh) "电量" else "Battery",
        listOfNotNull(
            report.batteryLevel?.let { "$it%" },
            if (zh) (if (report.charging) "充电中" else "未充电") else (if (report.charging) "Charging" else "Not charging"),
            report.batteryTemperature?.let { String.format(Locale.US, "%.1f℃", it) },
        ).joinToString(" · ").ifBlank { "—" },
        zh,
    )
    DetailRow(
        if (zh) "屏幕状态" else "Screen",
        when {
            report.screenOn && report.locked -> if (zh) "亮屏 · 已锁屏" else "On · Locked"
            report.screenOn -> if (zh) "亮屏 · 使用中" else "On · Unlocked"
            else -> if (zh) "息屏" else "Screen off"
        },
        zh,
    )
    DetailRow(if (zh) "铃声模式" else "Ringer", ringer, zh)
    DetailRow(if (zh) "飞行模式" else "Airplane", if (report.airplaneMode) (if (zh) "已开启" else "On") else (if (zh) "未开启" else "Off"), zh)
    DetailRow(
        if (zh) "设备型号" else "Device",
        listOfNotNull(report.manufacturer, report.model).filter { it.isNotBlank() }.joinToString(" ").ifBlank { report.deviceName ?: "—" },
        zh,
    )
    DetailRow(if (zh) "系统版本" else "Android", listOfNotNull(report.android?.let { "Android $it" }, report.sdk?.let { "SDK $it" }).joinToString(" · ").ifBlank { "—" }, zh)
    DetailRow(if (zh) "客户端版本" else "App", report.appVersion ?: "—", zh)
    DetailRow(if (zh) "设备 IP" else "IP", report.ip?.takeIf { it.isNotBlank() } ?: "—", zh)
}

@Composable
private fun NetworkRows(report: RemoteLocationReport, zh: Boolean) {
    val netLabel = when (report.networkType) {
        "wifi" -> "WiFi"
        "cellular" -> if (zh) "移动蜂窝网络" else "Cellular"
        "ethernet" -> if (zh) "有线网络" else "Ethernet"
        "vpn" -> "VPN"
        "none" -> if (zh) "无网络" else "No network"
        "unknown", null -> "—"
        else -> report.networkType.orEmpty()
    }
    DetailRow(if (zh) "当前网络" else "Network", netLabel, zh)
    DetailRow(
        if (zh) "WiFi 状态" else "WiFi",
        if (report.wifiConnected) (if (zh) "已连接" else "Connected") else if (report.wifiEnabled) (if (zh) "未连接" else "Not connected") else (if (zh) "已关闭" else "Off"),
        zh,
    )
    DetailRow(if (zh) "WiFi 名称" else "SSID", report.wifiSsid ?: "—", zh)
    DetailRow(if (zh) "WiFi BSSID" else "BSSID", report.wifiBssid ?: "—", zh)
    DetailRow(
        if (zh) "WiFi 信号" else "RSSI",
        report.wifiRssi?.let { "$it dBm" } ?: "—",
        zh,
    )
    DetailRow(if (zh) "WiFi IP" else "WiFi IP", report.wifiIp ?: "—", zh)
    DetailRow(if (zh) "WiFi 速率" else "Link speed", report.wifiLinkSpeed?.let { "$it Mbps" } ?: "—", zh)
}

@Composable
private fun LocationHistoryRow(
    item: RemoteLocationRequestItem,
    zh: Boolean,
    active: Boolean,
    showTarget: Boolean = false,
    revoking: Boolean = false,
    onClick: () -> Unit,
    onRevoke: (() -> Unit)? = null,
) {
    val colors = WeTheme.colors
    val (statusText, statusColor) = when (item.status) {
        "pending" -> (if (zh) "等待上报" else "Pending") to colors.accent
        "delivered" -> (if (zh) "已上报" else "Reported") to colors.accent
        "failed" -> (if (zh) "上报失败" else "Failed") to colors.danger
        "revoked" -> (if (zh) "已撤销" else "Revoked") to colors.ink3
        "expired" -> (if (zh) "已过期" else "Expired") to colors.ink3
        else -> item.status to colors.ink3
    }
    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp)
            .clip(RoundedCornerShape(WeRadius.r10))
            .background(if (active) colors.accentSoft.copy(alpha = 0.45f) else Color.Transparent)
            .pressable(enabled = item.report != null || showTarget, onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            WeText(
                text = listOfNotNull(
                    item.targetName.takeIf { showTarget && it.isNotBlank() },
                    isoLabel(item.createdAt),
                    item.requesterName.takeIf { it.isNotBlank() },
                ).joinToString(" · "),
                style = WeTheme.type.caption1.copy(fontWeight = if (showTarget) FontWeight.SemiBold else FontWeight.Normal),
                color = colors.ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val report = item.report
            val detail = when {
                item.status == "failed" -> item.error ?: (if (zh) "对方未能获取定位" else "Member could not get location")
                item.status == "revoked" -> if (zh) "已由管理员手动撤销" else "Revoked by administrator"
                report != null && report.hasCoordinates -> report.address ?: String.format(Locale.US, "%.6f, %.6f", report.lat ?: 0.0, report.lng ?: 0.0)
                item.isPending -> if (zh) "等待成员上报位置" else "Waiting for member"
                else -> item.note
            }
            if (detail.isNotBlank()) {
                WeText(detail, style = WeTheme.type.caption2, color = colors.ink3, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        Spacer(Modifier.width(8.dp))
        Column(horizontalAlignment = Alignment.End) {
            WeText(statusText, style = WeTheme.type.caption2, color = statusColor)
            if (item.isPending && onRevoke != null) {
                Spacer(Modifier.height(2.dp))
                WeText(
                    text = if (revoking) (if (zh) "撤销中…" else "…") else (if (zh) "撤销" else "Revoke"),
                    style = WeTheme.type.caption2,
                    color = colors.danger,
                    modifier = Modifier
                        .clip(RoundedCornerShape(WeRadius.r8))
                        .pressable(enabled = !revoking, onClick = { onRevoke() })
                        .padding(horizontal = 4.dp, vertical = 2.dp),
                )
            }
        }
    }
}

private fun isoLabel(iso: String?): String {
    if (iso.isNullOrBlank()) return "—"
    val millis = runCatching { java.time.Instant.parse(iso).toEpochMilli() }.getOrNull() ?: return iso
    return runCatching { TimeFormat.full(millis) }.getOrDefault(iso)
}

/* ------------------------------ 高德瓦片地图 ------------------------------ */

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun AmapTileMap(
    lat: Double,
    lng: Double,
    label: String,
    accuracy: Double?,
    modifier: Modifier = Modifier,
) {
    val html = remember(lat, lng, label, accuracy) { buildAmapHtml(lat, lng, label, accuracy) }
    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            WebView(ctx).apply {
                setBackgroundColor(android.graphics.Color.rgb(232, 237, 242))
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                settings.loadWithOverviewMode = true
                settings.useWideViewPort = true
                webViewClient = WebViewClient()
                setOnTouchListener { v, event ->
                    when (event.actionMasked) {
                        MotionEvent.ACTION_DOWN -> v.parent?.requestDisallowInterceptTouchEvent(true)
                        MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> v.parent?.requestDisallowInterceptTouchEvent(false)
                    }
                    false
                }
            }
        },
        update = { webView ->
            if (webView.tag != html) {
                webView.tag = html
                webView.loadDataWithBaseURL("https://amap.wepo2021.org/", html, "text/html", "utf-8", null)
            }
        },
    )
}

private fun buildAmapHtml(lat: Double, lng: Double, label: String, accuracy: Double?): String {
    val safeLabel = label
        .replace("\\", "\\\\")
        .replace("\"", "\\\"")
        .replace("\n", " ")
        .replace("<", "\\u003c")
        .replace(">", "\\u003e")
        .take(80)
    val latText = String.format(Locale.US, "%.7f", lat)
    val lngText = String.format(Locale.US, "%.7f", lng)
    val accText = String.format(Locale.US, "%.1f", accuracy ?: 0.0)
    return """
<!DOCTYPE html>
<html><head><meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1.0, maximum-scale=1.0, user-scalable=no">
<style>
html,body{margin:0;padding:0;height:100%;overflow:hidden;background:#e8edf2;font-family:-apple-system,'PingFang SC',sans-serif}
#map{position:relative;width:100%;height:100%;overflow:hidden;touch-action:none;cursor:grab}
#tiles{position:absolute;left:0;top:0;width:100%;height:100%}
.tile{position:absolute;width:256px;height:256px;user-select:none;-webkit-user-drag:none;pointer-events:none}
#acc{position:absolute;border-radius:50%;background:rgba(214,69,65,.16);border:1px solid rgba(214,69,65,.55);pointer-events:none;z-index:5;transform:translate(-50%,-50%);display:none}
#marker{position:absolute;width:26px;height:34px;margin-left:-13px;margin-top:-34px;pointer-events:none;z-index:10}
.pin{width:24px;height:24px;border-radius:50% 50% 50% 0;background:#d64541;transform:rotate(-45deg);border:2.5px solid #fff;box-shadow:0 2px 6px rgba(0,0,0,.35);position:absolute;left:0;top:0}
.pin:after{content:'';position:absolute;width:8px;height:8px;background:#fff;border-radius:50%;left:8px;top:8px}
#label{position:absolute;transform:translate(-50%,-100%);background:rgba(17,24,39,.86);color:#fff;font-size:12px;padding:4px 8px;border-radius:8px;white-space:nowrap;max-width:78vw;overflow:hidden;text-overflow:ellipsis;z-index:11;pointer-events:none;display:none}
#ctrl{position:absolute;right:10px;top:10px;z-index:20;display:flex;flex-direction:column;gap:6px}
#ctrl button{width:34px;height:34px;border-radius:10px;border:1px solid rgba(0,0,0,.12);background:rgba(255,255,255,.96);font-size:20px;line-height:1;color:#111;box-shadow:0 1px 4px rgba(0,0,0,.18);font-weight:600}
#attr{position:absolute;left:8px;bottom:6px;z-index:20;font-size:10px;color:#4b5563;background:rgba(255,255,255,.72);padding:2px 6px;border-radius:5px}
</style></head>
<body>
<div id="map">
  <div id="tiles"></div>
  <div id="acc"></div>
  <div id="marker"><div class="pin"></div></div>
  <div id="label"></div>
  <div id="ctrl"><button id="zin">+</button><button id="zout">−</button></div>
  <div id="attr">地图数据 © 高德地图</div>
</div>
<script>
(function(){
  var MARKER={lat:$latText,lng:$lngText};
  var ACCURACY=$accText;
  var LABEL="$safeLabel";
  var map=document.getElementById('map'), tilesEl=document.getElementById('tiles'), markerEl=document.getElementById('marker'), labelEl=document.getElementById('label'), accEl=document.getElementById('acc');
  var zoom=16, centerPx, W=0,H=0, tilePool={}, dragging=false, lastX=0,lastY=0;
  function proj(lat,lng,z){
    var s=Math.sin(lat*Math.PI/180);
    var scale=Math.pow(2,z)*256;
    return {x:(lng+180)/360*scale, y:(0.5-Math.log((1+s)/(1-s))/(4*Math.PI))*scale};
  }
  function pxToLatLng(px,z){
    var scale=Math.pow(2,z)*256;
    var lng=px.x/scale*360-180;
    var n=Math.PI-2*Math.PI*px.y/scale;
    var lat=180/Math.PI*Math.atan(0.5*(Math.exp(n)-Math.exp(-n)));
    return {lat:lat,lng:lng};
  }
  function meterPerPx(lat,z){ return 156543.03392*Math.cos(lat*Math.PI/180)/Math.pow(2,z); }
  function tileUrl(x,y,z){ var sub=1+(Math.abs(x+y)%4); return 'https://webrd0'+sub+'.is.autonavi.com/appmaptile?lang=zh_cn&size=1&scale=1&style=8&x='+x+'&y='+y+'&z='+z; }
  function init(){
    W=map.clientWidth||window.innerWidth; H=map.clientHeight||window.innerHeight;
    var p=proj(MARKER.lat,MARKER.lng,zoom);
    centerPx={x:p.x,y:p.y};
    render();
  }
  function render(){
    if(!centerPx) return;
    var z=zoom, n=Math.pow(2,z);
    var minX=Math.floor((centerPx.x-W/2)/256)-1, maxX=Math.floor((centerPx.x+W/2)/256)+1;
    var minY=Math.floor((centerPx.y-H/2)/256)-1, maxY=Math.floor((centerPx.y+H/2)/256)+1;
    var need={};
    for(var tx=minX;tx<=maxX;tx++){
      for(var ty=minY;ty<=maxY;ty++){
        if(ty<0||ty>=n) continue;
        var wx=((tx%n)+n)%n;
        var key=z+'/'+wx+'/'+ty;
        need[key]=true;
        var img=tilePool[key];
        if(!img){
          img=document.createElement('img');
          img.className='tile';
          img.src=tileUrl(wx,ty,z);
          img.draggable=false;
          tilesEl.appendChild(img);
          tilePool[key]=img;
        }
        img.style.left=(tx*256-centerPx.x+W/2)+'px';
        img.style.top=(ty*256-centerPx.y+H/2)+'px';
        img.style.display='block';
      }
    }
    for(var k in tilePool){ if(!need[k]) tilePool[k].style.display='none'; }
    var mp=proj(MARKER.lat,MARKER.lng,z);
    var mx=mp.x-centerPx.x+W/2, my=mp.y-centerPx.y+H/2;
    markerEl.style.left=mx+'px';
    markerEl.style.top=my+'px';
    if(LABEL){
      labelEl.textContent=LABEL;
      labelEl.style.left=mx+'px';
      labelEl.style.top=(my-34)+'px';
      labelEl.style.display='block';
    } else { labelEl.style.display='none'; }
    if(ACCURACY>0){
      var r=ACCURACY/meterPerPx(MARKER.lat,z);
      if(r>2 && r<Math.max(W,H)*1.6){
        accEl.style.display='block';
        accEl.style.left=mx+'px';
        accEl.style.top=my+'px';
        accEl.style.width=(r*2)+'px';
        accEl.style.height=(r*2)+'px';
      } else { accEl.style.display='none'; }
    } else { accEl.style.display='none'; }
  }
  function panBy(dx,dy){ centerPx.x-=dx; centerPx.y-=dy; render(); }
  function zoomBy(delta){
    var next=Math.max(4,Math.min(19,zoom+delta));
    if(next===zoom) return;
    var c=pxToLatLng(centerPx,zoom);
    zoom=next;
    centerPx=proj(c.lat,c.lng,zoom);
    render();
  }
  map.addEventListener('touchstart',function(e){
    if(e.touches.length===1){ dragging=true; lastX=e.touches[0].clientX; lastY=e.touches[0].clientY; }
  },{passive:true});
  map.addEventListener('touchmove',function(e){
    if(!dragging||e.touches.length!==1) return;
    var x=e.touches[0].clientX, y=e.touches[0].clientY;
    var dx=x-lastX, dy=y-lastY;
    lastX=x; lastY=y;
    panBy(dx,dy);
    e.preventDefault();
  },{passive:false});
  map.addEventListener('touchend',function(){ dragging=false; },{passive:true});
  map.addEventListener('touchcancel',function(){ dragging=false; },{passive:true});
  map.addEventListener('mousedown',function(e){ dragging=true; lastX=e.clientX; lastY=e.clientY; map.style.cursor='grabbing'; });
  window.addEventListener('mousemove',function(e){
    if(!dragging) return;
    var dx=e.clientX-lastX, dy=e.clientY-lastY;
    lastX=e.clientX; lastY=e.clientY;
    panBy(dx,dy);
  });
  window.addEventListener('mouseup',function(){ dragging=false; map.style.cursor='grab'; });
  document.getElementById('zin').onclick=function(){ zoomBy(1); };
  document.getElementById('zout').onclick=function(){ zoomBy(-1); };
  window.addEventListener('resize',function(){
    W=map.clientWidth||window.innerWidth;
    H=map.clientHeight||window.innerHeight;
    render();
  });
  init();
  setTimeout(init,300);
})();
</script>
</body></html>
    """.trimIndent()
}
