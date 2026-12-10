package com.wepo.oa.data

import android.content.Context
import android.content.SharedPreferences
import com.wepo.oa.BuildConfig

class SessionStore(context: Context) {
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences("wepo.session", Context.MODE_PRIVATE)

    /** 服务器地址由构建产物固定；历史版本保存的自定义地址一律忽略并清除。 */
    val server: String
        get() = BuildConfig.DEFAULT_SERVER_URL.trimEnd('/')

    init {
        if (prefs.contains("server")) prefs.edit().remove("server").apply()
        // 2.7.6 起端到端加密默认关闭；对已有安装执行一次强制关闭，之后仍可在设置中手动开启。
        if (!prefs.getBoolean("e2e_default_off_applied", false)) {
            prefs.edit()
                .putBoolean("e2e_enabled", false)
                .putBoolean("e2e_default_off_applied", true)
                .apply()
        }
    }

    var token: String
        get() = prefs.getString("token", null).orEmpty()
        set(value) {
            prefs.edit().putString("token", value).apply()
        }

    var lastUsername: String
        get() = prefs.getString("username", "").orEmpty()
        set(value) {
            prefs.edit().putString("username", value).apply()
        }

    var languageCode: String
        get() = prefs.getString("language_code", "")?.takeIf { it in setOf("zh", "en") }.orEmpty()
        set(value) {
            prefs.edit().putString("language_code", if (value in setOf("zh", "en")) value else "").apply()
        }

    var themeMode: String
        get() = prefs.getString("theme_mode", "system")?.takeIf { it in setOf("system", "light", "dark") } ?: "system"
        set(value) {
            prefs.edit().putString("theme_mode", if (value in setOf("system", "light", "dark")) value else "system").apply()
        }

    var notificationsRequested: Boolean
        get() = prefs.getBoolean("notifications_requested", false)
        set(value) = prefs.edit().putBoolean("notifications_requested", value).apply()

    /** 最近一次展示/完成通知权限引导时的 versionCode；升级后允许再提示一次。 */
    var notificationPromptVersion: Int
        get() = prefs.getInt("notification_prompt_version", 0)
        set(value) = prefs.edit().putInt("notification_prompt_version", value).apply()

    var syncForeground: Boolean
        get() = prefs.getBoolean("sync_foreground", true)
        set(value) = prefs.edit().putBoolean("sync_foreground", value).apply()

    /** 最近已播报的 DING，防止 WS、重连补拉和轮询重复朗读。 */
    var spokenDingIds: Set<String>
        get() = prefs.getStringSet("spoken_ding_ids", emptySet()).orEmpty()
        set(value) {
            val recent: List<String> = value.toList()
            prefs.edit().putStringSet("spoken_ding_ids", recent.takeLast(80).toSet()).apply()
        }

    var e2eEnabled: Boolean
        get() = prefs.getBoolean("e2e_enabled", false)
        set(value) = prefs.edit().putBoolean("e2e_enabled", value).apply()

    var batteryGuideShown: Boolean
        get() = prefs.getBoolean("battery_guide_shown", false)
        set(value) = prefs.edit().putBoolean("battery_guide_shown", value).apply()

    var keepAliveGuideShown: Boolean
        get() = prefs.getBoolean("keep_alive_guide_shown", false)
        set(value) = prefs.edit().putBoolean("keep_alive_guide_shown", value).apply()

    /** 最近一次自动展示保活引导的版本，避免权限未补齐时每次冷启动都阻断首页。 */
    var keepAlivePromptVersion: Int
        get() = prefs.getInt("keep_alive_prompt_version", 0)
        set(value) = prefs.edit().putInt("keep_alive_prompt_version", value).apply()

    /** 已同意的法律条款版本；低于当前版本时进入应用前需要重新同意。 */
    var legalConsentVersion: Int
        get() = prefs.getInt("legal_consent_version", 0)
        set(value) = prefs.edit().putInt("legal_consent_version", value).apply()

    /** 待发送的系统分享；仅保存 URI/名称/MIME，不复制文件内容。 */
    var pendingIncomingShare: String
        get() = prefs.getString("pending_incoming_share", "").orEmpty()
        set(value) = prefs.edit().putString("pending_incoming_share", value).apply()

    var autoStartAcknowledged: Boolean
        get() = prefs.getBoolean("auto_start_acknowledged", false)
        set(value) = prefs.edit().putBoolean("auto_start_acknowledged", value).apply()

    var accelToken: String
        get() = prefs.getString("accel_token", "").orEmpty()
        set(value) {
            prefs.edit().putString("accel_token", value).apply()
        }

    var accelAccount: String
        get() = prefs.getString("accel_account", "").orEmpty()
        set(value) {
            prefs.edit().putString("accel_account", value).apply()
        }

    var accelPhone: String
        get() = prefs.getString("accel_phone", "").orEmpty()
        set(value) {
            prefs.edit().putString("accel_phone", value).apply()
        }

    var accelMode: String
        get() = prefs.getString("accel_mode", "rule")?.takeIf { it == "global" } ?: "rule"
        set(value) {
            prefs.edit().putString("accel_mode", if (value == "global") "global" else "rule").apply()
        }

    fun clearAccel() {
        prefs.edit().remove("accel_token").remove("accel_account").remove("accel_phone").apply()
    }

    val loggedIn: Boolean get() = token.isNotBlank()

    fun clear() {
        prefs.edit().remove("token").remove("accel_token").remove("accel_account").remove("accel_phone").apply()
    }
}
