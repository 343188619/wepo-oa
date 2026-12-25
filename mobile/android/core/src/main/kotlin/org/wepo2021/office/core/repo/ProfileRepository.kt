package org.wepo2021.office.core.repo

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.wepo2021.office.core.api.OaApi
import org.wepo2021.office.core.model.WeSearchResults
import org.wepo2021.office.core.model.WeSession
import org.wepo2021.office.core.model.WeUser
import org.wepo2021.office.core.net.ApiResult
import org.wepo2021.office.core.net.bool
import org.wepo2021.office.core.net.epochMillis
import org.wepo2021.office.core.net.runApiSuspend
import org.wepo2021.office.core.net.str

/** 「我的」与设置：资料、设备、密码、全局搜索。 */
class ProfileRepository(
    private val api: OaApi,
    private val workspace: WorkspaceRepository,
    private val auth: AuthRepository,
) {

    suspend fun updateProfile(
        name: String? = null,
        title: String? = null,
        email: String? = null,
        avatarDataUrl: String? = null,
        coverDataUrl: String? = null,
        settings: JsonObject? = null,
    ): ApiResult<WeUser> = runApiSuspend {
        val payload = buildJsonObject {
            if (name != null) put("name", name)
            if (title != null) put("title", title)
            if (email != null) put("email", email)
            if (avatarDataUrl != null) put("avatarUrl", avatarDataUrl)
            if (coverDataUrl != null) put("coverUrl", coverDataUrl)
            if (settings != null) put("settings", settings)
        }
        val response = api.patchMe(payload) as? JsonObject
        val user = response?.get("user") as? JsonObject
        val base = workspace.bootstrap.value.me
        val raw = user?.let { enrichUser(WeUser.from(it), base) } ?: base?.copy(
            name = name ?: base.name,
            title = title ?: base.title,
            email = email ?: base.email,
            avatarUrl = avatarDataUrl ?: base.avatarUrl,
            coverUrl = coverDataUrl ?: base.coverUrl,
        ) ?: requireNotNull(base)
        // 头像/封面地址可能按用户 id 固定不变：加版本参数强制界面重新加载新图
        val parsed = raw.copy(
            avatarUrl = if (avatarDataUrl != null) bustImageUrl(raw.avatarUrl) else raw.avatarUrl,
            coverUrl = if (coverDataUrl != null) bustImageUrl(raw.coverUrl) else raw.coverUrl,
        )
        // 立即同步到 me / 成员 / 好友 / 单聊会话，避免头像或资料要等全量刷新才变化
        workspace.applyUserUpdate(parsed)
        auth.onBootstrapUser(parsed)
        workspace.refreshSoon()
        parsed
    }

    /** 服务端返回的用户对象只带 deptId：按本机部门表或已有资料回填 deptName，防止部门显示为空。 */
    private fun enrichUser(user: WeUser, fallback: WeUser? = null): WeUser =
        WeUser.resolveDepartments(user, deptNames()) .let { resolved ->
            if (!resolved.deptName.isNullOrBlank()) resolved
            else resolved.copy(deptName = fallback?.deptName ?: workspace.bootstrap.value.me?.deptName)
        }

    private fun deptNames(): Map<String, String> =
        workspace.bootstrap.value.departments.associate { it.id to it.name }

    private fun bustImageUrl(url: String?): String? {
        if (url.isNullOrBlank() || url.startsWith("data:")) return url
        val sep = if (url.contains("?")) "&" else "?"
        return "$url${sep}v=${System.currentTimeMillis()}"
    }

    suspend fun updateSettings(settings: JsonObject): ApiResult<Unit> = runApiSuspend {
        val response = api.patchMe(buildJsonObject { put("settings", settings) }) as? JsonObject
        val user = response?.get("user") as? JsonObject
        if (user != null) {
            val parsed = enrichUser(WeUser.from(user), workspace.bootstrap.value.me)
            workspace.applyUserUpdate(parsed)
            auth.onBootstrapUser(parsed)
        }
        workspace.refreshSoon()
        Unit
    }

    suspend fun sessions(): ApiResult<List<WeSession>> = runApiSuspend {
        val response = api.sessions()
        val array = (response as? JsonObject)?.get("sessions") as? kotlinx.serialization.json.JsonArray
            ?: kotlinx.serialization.json.JsonArray(emptyList())
        array.mapNotNull { item ->
            val o = item as? JsonObject ?: return@mapNotNull null
            WeSession(
                id = o.str("id").orEmpty(),
                deviceName = o.str("deviceName").orEmpty().ifBlank { o.str("platform").orEmpty() },
                platform = o.str("platform").orEmpty(),
                appVersion = o.str("appVersion").orEmpty(),
                lastSeen = o.epochMillis("lastSeen") ?: 0L,
                current = o.bool("current") ?: (o.str("current") == "true"),
            )
        }
    }

    suspend fun revokeSession(id: String): ApiResult<Unit> = runApiSuspend {
        api.revokeSession(id)
        Unit
    }

    suspend fun changePassword(current: String, next: String): ApiResult<Unit> = runApiSuspend {
        api.changePassword(current, next)
        Unit
    }

    suspend fun requestPhoneSms(phone: String): ApiResult<Int> = runApiSuspend {
        val response = api.phoneSms(phone) as? JsonObject
        response?.str("expiresIn")?.toIntOrNull() ?: 60
    }

    suspend fun changePhone(phone: String, smsCode: String): ApiResult<Unit> = runApiSuspend {
        val response = api.patchMe(
            buildJsonObject {
                put("phone", phone)
                put("smsCode", smsCode)
            },
        ) as? JsonObject
        val user = response?.get("user") as? JsonObject
        if (user != null) {
            val parsed = enrichUser(WeUser.from(user), workspace.bootstrap.value.me)
            workspace.applyUserUpdate(parsed)
            auth.onBootstrapUser(parsed)
        } else {
            workspace.bootstrap.value.me?.let { workspace.applyUserUpdate(it.copy(phone = phone)) }
        }
        workspace.refreshSoon()
        Unit
    }

    suspend fun search(query: String, meId: String): ApiResult<WeSearchResults> = runApiSuspend {
        val parsed = WeSearchResults.parse(api.search(query), meId)
        // 搜索结果里的成员同样只有 deptId：用部门表回填部门名，搜索列表才能显示「职位 · 部门」
        val names = deptNames()
        parsed.copy(contacts = parsed.contacts.map { WeUser.resolveDepartments(it, names) })
    }
}
