package org.wepo2021.office.core.repo

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.wepo2021.office.core.api.OaApi
import org.wepo2021.office.core.model.AdminAuditPage
import org.wepo2021.office.core.model.AdminStats
import org.wepo2021.office.core.model.RemoteLocationPage
import org.wepo2021.office.core.model.RemoteLocationReport
import org.wepo2021.office.core.model.RemoteLocationRequestItem
import org.wepo2021.office.core.model.AdminViewPage
import org.wepo2021.office.core.model.AdminViewTypes
import org.wepo2021.office.core.model.AppReleasePolicy
import org.wepo2021.office.core.model.CreatedAdminUser
import org.wepo2021.office.core.model.HrActionDraft
import org.wepo2021.office.core.model.RegisterLink
import org.wepo2021.office.core.model.WeDepartment
import org.wepo2021.office.core.model.WeUser
import org.wepo2021.office.core.model.adminLogs
import org.wepo2021.office.core.model.adminViews
import org.wepo2021.office.core.model.registerLinks
import org.wepo2021.office.core.net.ApiResult
import org.wepo2021.office.core.net.arr
import org.wepo2021.office.core.net.bool
import org.wepo2021.office.core.net.int
import org.wepo2021.office.core.net.obj
import org.wepo2021.office.core.net.runApiSuspend
import org.wepo2021.office.core.net.str

/**
 * 管理后台与人事中心仓库：所有请求直接对齐 OA 管理接口与 /api/approvals。
 * 角色权限由服务端强制校验，客户端只负责按角色展示入口与操作；越权请求会返回 403 并统一提示。
 */
class AdminRepository(
    private val api: OaApi,
    private val workspace: WorkspaceRepository,
) {

    suspend fun stats(): ApiResult<AdminStats> = runApiSuspend {
        AdminStats.from(api.adminStats() as? JsonObject ?: JsonObject(emptyMap()))
    }

    suspend fun audit(query: String, limit: Int = 200): ApiResult<AdminAuditPage> = runApiSuspend {
        val o = api.adminAudit(query, limit, 0) as? JsonObject ?: JsonObject(emptyMap())
        AdminAuditPage(logs = o.adminLogs(), total = o.int("total") ?: o.adminLogs().size)
    }

    suspend fun views(
        query: String,
        type: String,
        userId: String,
        limit: Int = 200,
    ): ApiResult<AdminViewPage> = runApiSuspend {
        val o = api.adminViews(query, type, userId, limit, 0) as? JsonObject ?: JsonObject(emptyMap())
        val types = o.arr("types").mapNotNull { item ->
            (item as? JsonObject)?.let { it.str("value").orEmpty() to it.str("label").orEmpty() }
        }.filter { it.first.isNotBlank() }
        AdminViewPage(
            logs = o.adminViews(),
            total = o.int("total") ?: 0,
            types = types.ifEmpty { AdminViewTypes },
        )
    }

    suspend fun registerLinks(): ApiResult<List<RegisterLink>> = runApiSuspend {
        val o = api.adminRegisterLinks() as? JsonObject ?: JsonObject(emptyMap())
        o.registerLinks()
    }

    suspend fun createRegisterLink(
        name: String,
        deptId: String,
        title: String,
        expiresInHours: Int,
        maxUses: Int,
    ): ApiResult<RegisterLink> = runApiSuspend {
        val o = api.adminCreateRegisterLink(name, deptId, title, expiresInHours, maxUses) as? JsonObject
        val link = o?.obj("link") ?: o ?: error("注册链接为空")
        RegisterLink.from(link)
    }

    suspend fun revokeRegisterLink(id: String): ApiResult<RegisterLink> = runApiSuspend {
        val o = api.adminRevokeRegisterLink(id) as? JsonObject
        RegisterLink.from(o?.obj("link") ?: o ?: error("注册链接为空"))
    }

    suspend fun createUser(
        name: String,
        title: String,
        deptId: String,
        role: String,
    ): ApiResult<CreatedAdminUser> = runApiSuspend {
        val o = api.adminCreateUser(name, title, deptId, role) as? JsonObject ?: error("响应为空")
        val userObj = o.obj("user") ?: error("成员创建失败")
        workspace.refreshSoon()
        CreatedAdminUser(
            user = WeUser.from(userObj),
            username = userObj.str("username").orEmpty(),
            initialPassword = o.str("initialPassword").orEmpty(),
        )
    }

    suspend fun updateUser(id: String, payload: JsonObject): ApiResult<WeUser> = runApiSuspend {
        val o = api.adminPatchUser(id, payload) as? JsonObject
        val userObj = o?.obj("user") ?: o ?: error("成员更新失败")
        workspace.refreshSoon()
        WeUser.from(userObj)
    }

    suspend fun updateUserRole(id: String, role: String): ApiResult<WeUser> =
        updateUser(id, buildJsonObject { put("role", role) })

    suspend fun updateUserStatus(
        id: String,
        frozen: Boolean,
        reason: String = "",
        freezeUntil: String = "",
        freezeDept: String = "",
    ): ApiResult<WeUser> = updateUser(
        id,
        buildJsonObject {
            put("status", if (frozen) "frozen" else "active")
            if (frozen) {
                put("freezeReason", reason)
                if (freezeUntil.isNotBlank()) put("freezeUntil", freezeUntil)
                if (freezeDept.isNotBlank()) put("freezeDept", freezeDept)
            }
        },
    )

    suspend fun updateUserStorage(id: String, quotaBytes: Long): ApiResult<WeUser> =
        updateUser(id, buildJsonObject { put("storageQuota", quotaBytes) })

    suspend fun updateUserProfile(
        id: String,
        title: String? = null,
        deptId: String? = null,
    ): ApiResult<WeUser> = updateUser(
        id,
        buildJsonObject {
            title?.let { put("title", it) }
            deptId?.let { put("deptId", it) }
        },
    )

    suspend fun createDepartment(name: String, leaderId: String = ""): ApiResult<WeDepartment> = runApiSuspend {
        val o = api.adminCreateDepartment(name, leaderId) as? JsonObject
        val d = o?.obj("department") ?: o ?: error("部门创建失败")
        workspace.refreshSoon()
        parseDepartment(d)
    }

    suspend fun updateDepartment(id: String, name: String, leaderId: String): ApiResult<WeDepartment> = runApiSuspend {
        val o = api.adminPatchDepartment(id, name, leaderId) as? JsonObject
        val d = o?.obj("department") ?: o ?: error("部门更新失败")
        workspace.refreshSoon()
        parseDepartment(d)
    }

    suspend fun deleteDepartment(id: String): ApiResult<Unit> = runApiSuspend {
        api.adminDeleteDepartment(id)
        workspace.refreshSoon()
        Unit
    }

    suspend fun approveAllPending(): ApiResult<Pair<Int, Int>> = runApiSuspend {
        val o = api.adminApprovePending() as? JsonObject ?: JsonObject(emptyMap())
        workspace.refreshSoon()
        (o.int("approvals") ?: 0) to (o.int("documents") ?: 0)
    }

    suspend fun simulationStatus(): ApiResult<JsonObject> = runApiSuspend {
        api.adminSimulationStatus() as? JsonObject ?: JsonObject(emptyMap())
    }

    // ---- 版本策略（仅管理员）----

    suspend fun appReleasePolicy(): ApiResult<AppReleasePolicy> = runApiSuspend {
        val o = api.adminAppReleaseConfig() as? JsonObject ?: JsonObject(emptyMap())
        AppReleasePolicy.from(o)
    }

    suspend fun updateAppPolicy(
        minSupportedVersionCode: Int,
        maxSupportedVersionCode: Int,
        targetUserIds: List<String>,
    ): ApiResult<AppReleasePolicy> = runApiSuspend {
        val payload = buildJsonObject {
            put("minSupportedVersionCode", minSupportedVersionCode)
            put("maxSupportedVersionCode", maxSupportedVersionCode)
            put(
                "targetUserIds",
                kotlinx.serialization.json.JsonArray(targetUserIds.map { kotlinx.serialization.json.JsonPrimitive(it) }),
            )
        }
        val o = api.adminPatchAppPolicy(payload) as? JsonObject ?: JsonObject(emptyMap())
        AppReleasePolicy.from(o)
    }

    // ---- 远程定位（仅管理员）----

    /** 发起定位请求：返回请求记录与对方当前是否在线。 */
    suspend fun requestLocation(userId: String, note: String = ""): ApiResult<Pair<RemoteLocationRequestItem, Boolean>> = runApiSuspend {
        val o = api.locationRequest(userId, note) as? JsonObject ?: error("响应为空")
        val request = o.obj("request")?.let(RemoteLocationRequestItem::from) ?: error("定位请求失败")
        request to (o.bool("online") == true)
    }

    /** 查询某成员的定位请求历史与最近一次上报位置。 */
    suspend fun locationRequests(targetId: String, limit: Int = 20): ApiResult<RemoteLocationPage> = runApiSuspend {
        val o = api.locationRequests(targetId, limit) as? JsonObject ?: JsonObject(emptyMap())
        val requests = o.arr("requests").mapNotNull { (it as? JsonObject)?.let(RemoteLocationRequestItem::from) }
        val location = o.obj("location")?.let(RemoteLocationReport::from)
        RemoteLocationPage(requests = requests, location = location, online = o.bool("online"))
    }

    /** 手动撤销尚未完成的定位请求（不再自动失效）。 */
    suspend fun revokeLocationRequest(requestId: String): ApiResult<RemoteLocationRequestItem> = runApiSuspend {
        val o = api.revokeLocationRequest(requestId) as? JsonObject ?: error("响应为空")
        o.obj("request")?.let(RemoteLocationRequestItem::from) ?: error("撤销失败")
    }

    suspend fun simulationTrigger(): ApiResult<Boolean> = runApiSuspend {
        val o = api.adminSimulationTrigger() as? JsonObject
        o?.get("queued")?.let { (it as? JsonPrimitive)?.content?.toBooleanStrictOrNull() } ?: true
    }

    /** 人事异动：提交「人事」审批，终审通过后由服务端自动改档。 */
    suspend fun createHrApproval(
        target: WeUser,
        draft: HrActionDraft,
        reason: String,
    ): ApiResult<Unit> = runApiSuspend {
        val title = when (draft.kind) {
            "转正" -> "${target.name} · 转正"
            "调岗调薪" -> "${target.name} · 调岗调薪"
            "合同续签" -> "${target.name} · 合同续签"
            "离职" -> "${target.name} · 离职"
            else -> "${target.name} · 人事异动"
        }
        val form = buildJsonObject {
            put("员工", target.name)
            put("事项", draft.kind)
            put("部门", target.deptName.orEmpty())
            if (draft.title.isNotBlank()) put("新职位", draft.title)
            if (draft.contractEnd.isNotBlank()) put("合同到期", draft.contractEnd)
            if (reason.isNotBlank()) put("说明", reason)
        }
        val payload = buildJsonObject {
            put("title", title)
            put("type", "人事")
            put("reason", reason.ifBlank { "${draft.kind}流程，发起人：${workspace.bootstrap.value.me?.name.orEmpty()}" })
            put("approverIds", JsonArray(emptyList()))
            put("form", form)
            put("hrAction", draft.toJson())
        }
        api.createApproval(payload)
        workspace.refreshSoon()
        Unit
    }

    /** 导出 CSV 到本地缓存（审计/浏览记录），由界面调用系统分享。 */
    suspend fun downloadCsv(
        path: String,
        query: Map<String, String>,
        destination: java.io.File,
    ): Boolean {
        val suffix = query.entries
            .filter { it.value.isNotBlank() }
            .joinToString("&") { "${it.key}=${java.net.URLEncoder.encode(it.value, "UTF-8")}" }
        val url = if (suffix.isBlank()) path else "$path?$suffix"
        return workspace.downloadMedia(url, destination)
    }

    private fun parseDepartment(o: JsonObject): WeDepartment {
        val leaderId = o.str("leaderId").orEmpty()
        val leader = workspace.bootstrap.value.users.firstOrNull { it.id == leaderId }?.name
        return WeDepartment(
            id = o.str("id").orEmpty(),
            name = o.str("name").orEmpty().ifBlank { "未命名部门" },
            parentId = o.str("parentId"),
            memberCount = o.int("memberCount") ?: 0,
            leaderId = leaderId.ifBlank { null },
            leaderName = leader ?: o.str("leaderName"),
        )
    }
}
