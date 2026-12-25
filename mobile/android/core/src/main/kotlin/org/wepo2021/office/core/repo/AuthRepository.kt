package org.wepo2021.office.core.repo

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.json.JsonObject
import org.wepo2021.office.core.api.OaApi
import org.wepo2021.office.core.auth.SessionStore
import org.wepo2021.office.core.model.WeUser
import org.wepo2021.office.core.net.ApiResult
import org.wepo2021.office.core.net.runApiSuspend
import org.wepo2021.office.core.net.str

sealed interface AuthState {
    data object Initializing : AuthState
    data object SignedOut : AuthState
    data class SignedIn(val user: WeUser) : AuthState
    data class Frozen(val user: WeUser) : AuthState
}

class AuthRepository(
    private val api: OaApi,
    private val session: SessionStore,
) {
    private val _state = MutableStateFlow<AuthState>(
        if (session.hasSession) AuthState.Initializing else AuthState.SignedOut,
    )
    val state: StateFlow<AuthState> = _state

    private val _lastError = MutableStateFlow<String?>(null)
    val lastError: StateFlow<String?> = _lastError

    /**
     * 登录密码只在内存里留一份，用于端到端加密身份备份（换机可恢复旧密钥）。
     * 不落盘、不打日志，退出登录即清空；短信登录时为空。
     */
    @Volatile
    var loginPassword: String? = null
        private set

    val cachedUser: WeUser? = session.user.value?.let(WeUser::from)

    suspend fun signInWithPassword(username: String, password: String): ApiResult<WeUser> =
        runApiSuspend {
            val response = api.login(username.trim(), password).asObject()
            val token = response.str("token").orEmpty()
            val userObj = response["user"] as? JsonObject
                ?: throw org.wepo2021.office.core.net.ApiException(
                    org.wepo2021.office.core.net.ApiErrors.map(400, message = "登录返回缺少用户信息"),
                )
            loginPassword = password
            applySession(token, userObj)
        }

    suspend fun signInWithSms(phone: String, code: String): ApiResult<WeUser> =
        runApiSuspend {
            val response = api.loginSms(phone.trim(), code.trim()).asObject()
            val token = response.str("token").orEmpty()
            val userObj = response["user"] as? JsonObject
                ?: throw org.wepo2021.office.core.net.ApiException(
                    org.wepo2021.office.core.net.ApiErrors.map(400, message = "登录返回缺少用户信息"),
                )
            applySession(token, userObj)
        }

    suspend fun requestSmsCode(phone: String): ApiResult<Int> = runApiSuspend {
        val response = api.loginSmsSend(phone.trim()).asObject()
        response.str("expiresIn")?.toIntOrNull() ?: 60
    }

    private fun applySession(token: String, userObj: JsonObject): WeUser {
        val user = WeUser.from(userObj)
        session.save(token, userObj)
        _state.value = if (user.isFrozen) AuthState.Frozen(user) else AuthState.SignedIn(user)
        return user
    }

    /** 登录后 /api/bootstrap 返回的 me 是权威值，用它校正本地用户。 */
    fun onBootstrapUser(user: WeUser) {
        session.updateUser(user.raw)
        _state.value = if (user.isFrozen) AuthState.Frozen(user) else AuthState.SignedIn(user)
    }

    /**
     * 实时封禁/解封通知（WS account:status）：
     * 保留当前登录会话，立即切换到 Frozen 状态弹出封禁弹窗，并同步原因、处理部门与解封时间；
     * 解封时清空封禁字段并恢复 SignedIn，用户无需重新登录。
     */
    fun onAccountStatus(frozen: Boolean, reason: String?, dept: String? = null, until: Long? = null) {
        val current = (_state.value as? AuthState.SignedIn)?.user
            ?: (_state.value as? AuthState.Frozen)?.user
            ?: return
        val updated = if (frozen) {
            current.copy(
                status = "frozen",
                freezeReason = reason?.takeIf { it.isNotBlank() } ?: current.freezeReason,
                freezeDept = dept?.takeIf { it.isNotBlank() } ?: current.freezeDept,
                frozenUntil = until ?: current.frozenUntil,
            )
        } else {
            current.copy(
                status = "active",
                freezeReason = null,
                freezeDept = null,
                frozenUntil = null,
            )
        }
        // 同步写入本地会话缓存：进程被杀/重开后仍能恢复最新的封禁原因与处理部门
        val merged = current.raw.toMutableMap()
        merged["status"] = kotlinx.serialization.json.JsonPrimitive(updated.status)
        if (frozen) {
            updated.freezeReason?.let { merged["freezeReason"] = kotlinx.serialization.json.JsonPrimitive(it) }
            updated.freezeDept?.let { merged["freezeDept"] = kotlinx.serialization.json.JsonPrimitive(it) }
            updated.frozenUntil?.let { merged["frozenUntil"] = kotlinx.serialization.json.JsonPrimitive(it) }
        } else {
            merged.remove("freezeReason")
            merged.remove("freezeDept")
            merged.remove("frozenUntil")
        }
        val raw = JsonObject(merged)
        val synced = updated.copy(raw = raw)
        session.updateUser(raw)
        _state.value = if (frozen) AuthState.Frozen(synced) else AuthState.SignedIn(synced)
    }

    suspend fun signOut() {
        try {
            api.logout()
        } catch (e: Exception) {
            // 退出登录以本地清除为准，网络失败不阻断用户。
        }
        loginPassword = null
        session.clear()
        _state.value = AuthState.SignedOut
    }

    fun forceSignOut() {
        loginPassword = null
        session.clear()
        _state.value = AuthState.SignedOut
    }

    fun reportError(message: String?) {
        _lastError.value = message
    }

    private fun kotlinx.serialization.json.JsonElement.asObject(): JsonObject =
        this as? JsonObject ?: JsonObject(emptyMap())
}
