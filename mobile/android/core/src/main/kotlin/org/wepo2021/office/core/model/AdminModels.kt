package org.wepo2021.office.core.model

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.wepo2021.office.core.net.arr
import org.wepo2021.office.core.net.bool
import org.wepo2021.office.core.net.int
import org.wepo2021.office.core.net.long
import org.wepo2021.office.core.net.obj
import org.wepo2021.office.core.net.str
import org.wepo2021.office.core.net.stringList

/** 管理后台概览统计（服务端 /api/admin/stats；客户端同时会用 bootstrap 兜底计算）。 */
data class AdminStats(
    val users: Int = 0,
    val departments: Int = 0,
    val conversations: Int = 0,
    val groups: Int = 0,
    val messages: Int = 0,
    val pendingApprovals: Int = 0,
    val pendingDocuments: Int = 0,
    val storage: Long = 0L,
    val online: Int = 0,
    val audit: Int = 0,
    val views: Int = 0,
) {
    companion object {
        fun from(o: JsonObject) = AdminStats(
            users = o.int("users") ?: 0,
            departments = o.int("departments") ?: 0,
            conversations = o.int("conversations") ?: 0,
            groups = o.int("groups") ?: 0,
            messages = o.int("messages") ?: 0,
            pendingApprovals = o.int("pendingApprovals") ?: 0,
            pendingDocuments = o.int("pendingDocuments") ?: 0,
            storage = o.long("storage") ?: 0L,
            online = o.int("online") ?: 0,
            audit = o.int("audit") ?: 0,
            views = o.int("views") ?: 0,
        )
    }
}

data class AdminAuditLog(
    val id: String,
    val userId: String,
    val action: String,
    val target: String,
    val ip: String,
    val createdAt: String,
) {
    companion object {
        fun from(o: JsonObject) = AdminAuditLog(
            id = o.str("id").orEmpty(),
            userId = o.str("userId").orEmpty(),
            action = o.str("action").orEmpty(),
            target = o.str("target").orEmpty(),
            ip = o.str("ip").orEmpty(),
            createdAt = o.str("createdAt").orEmpty(),
        )
    }
}

data class AdminAuditPage(
    val logs: List<AdminAuditLog> = emptyList(),
    val total: Int = 0,
)

data class AdminViewLog(
    val id: String,
    val userId: String,
    val userName: String,
    val userTitle: String,
    val userUsername: String,
    val type: String,
    val typeLabel: String,
    val contentId: String,
    val title: String,
    val ip: String,
    val createdAt: String,
    val videoUrl: String? = null,
    val sourceVideoUrl: String? = null,
) {
    companion object {
        fun from(o: JsonObject) = AdminViewLog(
            id = o.str("id").orEmpty(),
            userId = o.str("userId").orEmpty(),
            userName = o.str("userName").orEmpty(),
            userTitle = o.str("userTitle").orEmpty(),
            userUsername = o.str("userUsername").orEmpty(),
            type = o.str("type").orEmpty(),
            typeLabel = o.str("typeLabel").orEmpty(),
            contentId = o.str("contentId").orEmpty(),
            title = o.str("title").orEmpty(),
            ip = o.str("ip").orEmpty(),
            createdAt = o.str("createdAt").orEmpty(),
            videoUrl = o.str("videoUrl"),
            sourceVideoUrl = o.str("sourceVideoUrl"),
        )
    }
}

data class AdminViewPage(
    val logs: List<AdminViewLog> = emptyList(),
    val total: Int = 0,
    val types: List<Pair<String, String>> = emptyList(),
)

data class RegisterLink(
    val id: String,
    val url: String,
    val createdAt: String,
    val expiresAt: String,
    val maxUses: Int,
    val usedCount: Int,
    val deptId: String,
    val title: String,
    val name: String,
    val status: String,
) {
    val statusLabel: String
        get() = when (status) {
            "active" -> "可用"
            "expired" -> "已过期"
            "used" -> "已用完"
            "revoked" -> "已撤销"
            else -> status
        }

    companion object {
        fun from(o: JsonObject) = RegisterLink(
            id = o.str("id").orEmpty(),
            url = o.str("url").orEmpty(),
            createdAt = o.str("createdAt").orEmpty(),
            expiresAt = o.str("expiresAt").orEmpty(),
            maxUses = o.int("maxUses") ?: 0,
            usedCount = o.int("usedCount") ?: 0,
            deptId = o.str("deptId").orEmpty(),
            title = o.str("title").orEmpty(),
            name = o.str("name").orEmpty(),
            status = o.str("status").orEmpty(),
        )
    }
}

data class CreatedAdminUser(val user: WeUser, val username: String, val initialPassword: String)

/** 人事异动草稿：对应服务端 approvals 的 form + hrAction。 */
data class HrActionDraft(
    val kind: String,
    val userId: String,
    val effectiveAt: String = "",
    val deptId: String = "",
    val title: String = "",
    val contractEnd: String = "",
) {
    fun toJson(): JsonObject = buildJsonObject {
        put("kind", kind)
        put("userId", userId)
        if (effectiveAt.isNotBlank()) put("effectiveAt", effectiveAt)
        if (deptId.isNotBlank()) put("deptId", deptId)
        if (title.isNotBlank()) put("title", title)
        if (contractEnd.isNotBlank()) put("contractEnd", contractEnd)
    }
}

/** 审计/浏览记录里的类型筛选项。 */
val AdminViewTypes: List<Pair<String, String>> = listOf(
    "video" to "视频",
    "announcement" to "公告",
    "document" to "公文",
    "approval" to "审批",
    "meeting" to "会议",
    "moment" to "动态",
)

/** 远程定位上报的成员位置与手机状态快照。 */
data class RemoteLocationReport(
    val ok: Boolean = false,
    val error: String? = null,
    val lat: Double? = null,
    val lng: Double? = null,
    val accuracy: Double? = null,
    val altitude: Double? = null,
    val speed: Double? = null,
    val bearing: Double? = null,
    val provider: String? = null,
    val address: String? = null,
    val capturedAt: String? = null,
    val reportedAt: String? = null,
    val batteryLevel: Int? = null,
    val charging: Boolean = false,
    val batteryStatus: String? = null,
    val batteryTemperature: Double? = null,
    val batteryVoltage: Double? = null,
    val wifiConnected: Boolean = false,
    val wifiEnabled: Boolean = false,
    val wifiSsid: String? = null,
    val wifiBssid: String? = null,
    val wifiRssi: Int? = null,
    val wifiIp: String? = null,
    val wifiLinkSpeed: Int? = null,
    val networkType: String? = null,
    val networkValidated: Boolean = true,
    val airplaneMode: Boolean = false,
    val brand: String? = null,
    val model: String? = null,
    val manufacturer: String? = null,
    val android: String? = null,
    val sdk: Int? = null,
    val screenOn: Boolean = false,
    val locked: Boolean = false,
    val ringerMode: String? = null,
    val appVersion: String? = null,
    val deviceName: String? = null,
    val ip: String? = null,
) {
    val hasCoordinates: Boolean get() = lat != null && lng != null

    companion object {
        fun from(o: JsonObject): RemoteLocationReport {
            val battery = o.obj("battery") ?: JsonObject(emptyMap())
            val wifi = o.obj("wifi") ?: JsonObject(emptyMap())
            val network = o.obj("network") ?: JsonObject(emptyMap())
            val device = o.obj("device") ?: JsonObject(emptyMap())
            return RemoteLocationReport(
                ok = o.bool("ok") == true,
                error = o.str("error"),
                lat = o.dbl("lat"),
                lng = o.dbl("lng"),
                accuracy = o.dbl("accuracy"),
                altitude = o.dbl("altitude"),
                speed = o.dbl("speed"),
                bearing = o.dbl("bearing"),
                provider = o.str("provider"),
                address = o.str("address"),
                capturedAt = o.str("capturedAt"),
                reportedAt = o.str("reportedAt"),
                batteryLevel = battery.int("level"),
                charging = battery.bool("charging") == true,
                batteryStatus = battery.str("status"),
                batteryTemperature = battery.dbl("temperature"),
                batteryVoltage = battery.dbl("voltage"),
                wifiConnected = wifi.bool("connected") == true,
                wifiEnabled = wifi.bool("enabled") == true,
                wifiSsid = wifi.str("ssid"),
                wifiBssid = wifi.str("bssid"),
                wifiRssi = wifi.int("rssi"),
                wifiIp = wifi.str("ip"),
                wifiLinkSpeed = wifi.int("linkSpeed"),
                networkType = network.str("type"),
                networkValidated = network.bool("validated") != false,
                airplaneMode = network.bool("airplaneMode") == true,
                brand = device.str("brand"),
                model = device.str("model"),
                manufacturer = device.str("manufacturer"),
                android = device.str("android"),
                sdk = device.int("sdk"),
                screenOn = device.bool("screenOn") == true,
                locked = device.bool("locked") == true,
                ringerMode = device.str("ringerMode"),
                appVersion = device.str("appVersion"),
                deviceName = device.str("deviceName"),
                ip = o.str("ip"),
            )
        }
    }
}

data class RemoteLocationRequestItem(
    val id: String,
    val targetId: String,
    val targetName: String,
    val requestedBy: String,
    val requesterName: String,
    val note: String,
    val status: String,
    val error: String?,
    val createdAt: String,
    val expiresAt: String,
    val deliveredAt: String?,
    val report: RemoteLocationReport?,
) {
    val isPending: Boolean get() = status == "pending"
    val isDelivered: Boolean get() = status == "delivered"

    companion object {
        fun from(o: JsonObject): RemoteLocationRequestItem = RemoteLocationRequestItem(
            id = o.str("id").orEmpty(),
            targetId = o.str("targetId").orEmpty(),
            targetName = o.str("targetName").orEmpty(),
            requestedBy = o.str("requestedBy").orEmpty(),
            requesterName = o.str("requesterName").orEmpty(),
            note = o.str("note").orEmpty(),
            status = o.str("status").orEmpty(),
            error = o.str("error"),
            createdAt = o.str("createdAt").orEmpty(),
            expiresAt = o.str("expiresAt").orEmpty(),
            deliveredAt = o.str("deliveredAt"),
            report = o.obj("report")?.let(RemoteLocationReport::from),
        )
    }
}

data class RemoteLocationPage(
    val requests: List<RemoteLocationRequestItem> = emptyList(),
    val location: RemoteLocationReport? = null,
    val online: Boolean? = null,
)

private fun JsonObject.dbl(vararg keys: String): Double? {
    for (key in keys) {
        val value = (this[key] as? JsonPrimitive)?.content ?: continue
        value.toDoubleOrNull()?.let { return it }
    }
    return null
}

/** 版本发布配置：最低/最高可用版本与更新推送名单（targetUserIds 为空表示全员）。 */
data class AppReleasePolicy(
    val versionName: String = "",
    val versionCode: Int = 0,
    val minSupportedVersionCode: Int = 1,
    val maxSupportedVersionCode: Int = 0,
    val targetUserIds: List<String> = emptyList(),
    val notes: String = "",
    val publishedAt: String? = null,
) {
    val targetsAll: Boolean get() = targetUserIds.isEmpty()

    companion object {
        fun from(o: JsonObject) = AppReleasePolicy(
            versionName = o.str("versionName").orEmpty(),
            versionCode = o.int("versionCode") ?: 0,
            minSupportedVersionCode = o.int("minSupportedVersionCode") ?: 1,
            maxSupportedVersionCode = o.int("maxSupportedVersionCode") ?: 0,
            targetUserIds = o.stringList("targetUserIds"),
            notes = o.str("notes").orEmpty(),
            publishedAt = o.str("publishedAt"),
        )
    }
}

fun JsonObject.adminLogs(): List<AdminAuditLog> = arr("logs").mapNotNull { (it as? JsonObject)?.let(AdminAuditLog::from) }
fun JsonObject.adminViews(): List<AdminViewLog> = arr("logs").mapNotNull { (it as? JsonObject)?.let(AdminViewLog::from) }
fun JsonObject.registerLinks(): List<RegisterLink> = arr("links").mapNotNull { (it as? JsonObject)?.let(RegisterLink::from) }
