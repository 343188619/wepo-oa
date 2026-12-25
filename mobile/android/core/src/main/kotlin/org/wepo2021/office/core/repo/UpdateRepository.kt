package org.wepo2021.office.core.repo

import org.wepo2021.office.core.BuildConfig
import org.wepo2021.office.core.api.OaApi
import org.wepo2021.office.core.net.ApiResult
import org.wepo2021.office.core.net.bool
import org.wepo2021.office.core.net.int
import org.wepo2021.office.core.net.long
import org.wepo2021.office.core.net.runApiSuspend
import org.wepo2021.office.core.net.str
import kotlinx.serialization.json.JsonObject

data class UpdateInfo(
    val versionName: String,
    val versionCode: Int,
    val minSupportedVersionCode: Int,
    val maxSupportedVersionCode: Int = 0,
    val force: Boolean,
    val apkUrl: String?,
    val notes: String?,
    val size: Long = 0L,
    val sha256: String? = null,
) {
    /**
     * GA 的 versionCode 是日期流水号（如 2026122005），与本应用 20045 这种版本号不同量纲，
     * 直接比大小会永远提示「有新版本」。这里以 versionName 的语义版本为准。
     */
    val isNewer: Boolean get() = compareVersions(versionName, BuildConfig.APP_VERSION) > 0

    /**
     * 版本控制规则：
     * - 当前版本低于最低可用版本 → 强制更新；
     * - 当前版本超出最高可用版本（设置了上限时）→ 强制更新；
     * - 当前版本处于可用范围内 → 收到更新只是可选更新（即使服务端 force 标记为 true）。
     */
    val mustUpgrade: Boolean
        get() = isNewer && (
            (minSupportedVersionCode in 1..99_999_999 && BuildConfig.APP_VERSION_CODE < minSupportedVersionCode) ||
                (maxSupportedVersionCode in 1..99_999_999 && BuildConfig.APP_VERSION_CODE > maxSupportedVersionCode)
            )

    private fun compareVersions(a: String, b: String): Int {
        val left = a.trim().removePrefix("v").split('.', '-', '+')
        val right = b.trim().removePrefix("v").split('.', '-', '+')
        for (index in 0 until maxOf(left.size, right.size)) {
            val l = left.getOrNull(index)?.takeWhile { it.isDigit() }?.toIntOrNull() ?: 0
            val r = right.getOrNull(index)?.takeWhile { it.isDigit() }?.toIntOrNull() ?: 0
            if (l != r) return l.compareTo(r)
        }
        return 0
    }
}

class UpdateRepository(
    private val oa: OaApi,
    context: android.content.Context? = null,
) {
    private val prefs = context?.applicationContext
        ?.getSharedPreferences("wepo_update_policy", android.content.Context.MODE_PRIVATE)

    /** 仅在登录后调用：走 OA 鉴权接口，服务端按推送名单与版本策略返回更新信息。 */
    suspend fun check(): ApiResult<UpdateInfo?> = runApiSuspend {
        val obj = oa.appUpdateInfo() as? JsonObject ?: return@runApiSuspend null
        interpret(obj)
    }

    /**
     * 解析 WS 实时推送的版本清单（app:update / app:release 等，可能是扁平对象或嵌套 release）。
     * 不含版本字段（只是通知信号）时返回 null，调用方回退走 [check] 拉取权威清单。
     */
    fun fromPush(obj: JsonObject): UpdateInfo? {
        val versionName = obj.str("versionName", "version", "latestVersion")
        val versionCode = obj.int("versionCode", "version_code", "code")
        if (versionName.isNullOrBlank() && (versionCode == null || versionCode <= 0)) return null
        return interpret(obj)
    }

    private fun interpret(obj: JsonObject): UpdateInfo? {
        // 不在管理员推送名单内：该用户无法收到任何更新，除非下次版本重新加入名单
        if (obj.bool("eligible") == false) {
            saveMandatory(null)
            return null
        }
        val versionCode = obj.int("versionCode", "version_code", "code") ?: 0
        val info = UpdateInfo(
            versionName = obj.str("versionName", "version", "latestVersion") ?: BuildConfig.APP_VERSION,
            versionCode = versionCode,
            minSupportedVersionCode = obj.int("minSupportedVersionCode", "minSupported", "minVersionCode") ?: 0,
            maxSupportedVersionCode = obj.int("maxSupportedVersionCode", "maxSupported", "maxVersionCode") ?: 0,
            force = obj.bool("force", "forced") ?: false,
            apkUrl = obj.str("apkUrl", "downloadUrl", "apk_url", "url"),
            notes = obj.str("notes", "changelog", "releaseNotes"),
            size = obj.long("size", "apkSize") ?: 0L,
            sha256 = obj.str("sha256", "hash"),
        )
        val newer = info.takeIf { it.isNewer || it.mustUpgrade }
        // 记住最近一次确认的强制更新：断网/杀进程重启后依然强制弹窗，不能靠离线绕过
        saveMandatory(if (newer?.mustUpgrade == true) newer else null)
        return newer
    }

    /** 上次成功检查确认过的强制更新；离线启动时直接恢复，直到安装新版本或服务端解除强制。 */
    fun cachedMandatory(): UpdateInfo? {
        val p = prefs ?: return null
        val versionName = p.getString(KEY_NAME, null) ?: return null
        val info = UpdateInfo(
            versionName = versionName,
            versionCode = p.getInt(KEY_CODE, 0),
            minSupportedVersionCode = p.getInt(KEY_MIN, 0),
            maxSupportedVersionCode = p.getInt(KEY_MAX, 0),
            force = true,
            apkUrl = p.getString(KEY_URL, null),
            notes = p.getString(KEY_NOTES, null),
            size = p.getLong(KEY_SIZE, 0L),
            sha256 = p.getString(KEY_SHA, null),
        )
        if (!info.mustUpgrade && !info.isNewer) {
            p.edit().clear().apply()
            return null
        }
        return info.takeIf { it.mustUpgrade }
    }

    private fun saveMandatory(info: UpdateInfo?) {
        val p = prefs ?: return
        if (info == null) {
            p.edit().clear().apply()
            return
        }
        p.edit()
            .putString(KEY_NAME, info.versionName)
            .putInt(KEY_CODE, info.versionCode)
            .putInt(KEY_MIN, info.minSupportedVersionCode)
            .putInt(KEY_MAX, info.maxSupportedVersionCode)
            .putString(KEY_URL, info.apkUrl)
            .putString(KEY_NOTES, info.notes)
            .putLong(KEY_SIZE, info.size)
            .putString(KEY_SHA, info.sha256)
            .apply()
    }

    private companion object {
        const val KEY_NAME = "versionName"
        const val KEY_CODE = "versionCode"
        const val KEY_MIN = "minSupportedVersionCode"
        const val KEY_MAX = "maxSupportedVersionCode"
        const val KEY_URL = "apkUrl"
        const val KEY_NOTES = "notes"
        const val KEY_SIZE = "size"
        const val KEY_SHA = "sha256"
    }
}
