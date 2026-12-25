package org.wepo2021.office.core.store

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(name = "wepo_settings")

/** 本地偏好：语言、主题、减少动效、装饰纹样、条款同意、端到端加密与后台保活。均为本地偏好，无服务端字段。 */
data class WeSettings(
    val language: String = "zh",
    val themeMode: String = "system",
    val reduceMotion: Boolean = false,
    val decor: Boolean = true,
    val termsAccepted: Boolean = false,
    val announcementSeenId: String? = null,
    val permissionPrompted: Boolean = false,
    val dismissedUpdateCode: Int = 0,
    /** 端到端加密默认开启；关闭后新消息以普通消息发送，已加密的旧消息仍会解密展示。 */
    val e2eEnabled: Boolean = true,
    /** 前台服务保活，默认开启。 */
    val keepAlive: Boolean = true,
    /** 首次进入使用向导是否已完成（完成前每次进入都会强制展示，不可跳过）。 */
    val guideSeen: Boolean = false,
)

class SettingsRepository(private val context: Context) {

    private object Keys {
        val language = stringPreferencesKey("language")
        val themeMode = stringPreferencesKey("theme_mode")
        val reduceMotion = booleanPreferencesKey("reduce_motion")
        val decor = booleanPreferencesKey("decor")
        val termsAccepted = booleanPreferencesKey("terms_accepted")
        val announcementSeen = stringPreferencesKey("announcement_seen")
        val permissionPrompted = booleanPreferencesKey("permission_prompted")
        val dismissedUpdate = stringPreferencesKey("dismissed_update")
        val e2eEnabled = booleanPreferencesKey("e2e_enabled")
        val keepAlive = booleanPreferencesKey("keep_alive")
        val guideSeen = booleanPreferencesKey("guide_seen")
    }

    val settings: Flow<WeSettings> = context.settingsDataStore.data.map { prefs ->
        WeSettings(
            language = prefs[Keys.language] ?: "zh",
            themeMode = prefs[Keys.themeMode] ?: "system",
            reduceMotion = prefs[Keys.reduceMotion] ?: false,
            // 装饰纹样（版画、米纸颗粒与同心弧）始终开启，不允许关闭；旧版本关闭过的偏好也强制恢复
            decor = true,
            termsAccepted = prefs[Keys.termsAccepted] ?: false,
            announcementSeenId = prefs[Keys.announcementSeen],
            permissionPrompted = prefs[Keys.permissionPrompted] ?: false,
            dismissedUpdateCode = prefs[Keys.dismissedUpdate]?.toIntOrNull() ?: 0,
            e2eEnabled = prefs[Keys.e2eEnabled] ?: true,
            // 后台连接为强制要求，始终开启；旧版本关闭过的偏好也强制恢复
            keepAlive = true,
            guideSeen = prefs[Keys.guideSeen] ?: false,
        )
    }

    suspend fun setLanguage(value: String) = context.settingsDataStore.edit { it[Keys.language] = value }

    suspend fun setThemeMode(value: String) = context.settingsDataStore.edit { it[Keys.themeMode] = value }

    suspend fun setReduceMotion(value: Boolean) = context.settingsDataStore.edit { it[Keys.reduceMotion] = value }

    /** 装饰纹样开关已锁定：无论传入什么都保持开启。 */
    suspend fun setDecor(value: Boolean) = context.settingsDataStore.edit { it[Keys.decor] = true }

    suspend fun setTermsAccepted(value: Boolean) = context.settingsDataStore.edit { it[Keys.termsAccepted] = value }

    suspend fun setAnnouncementSeen(id: String?) = context.settingsDataStore.edit {
        if (id == null) it.remove(Keys.announcementSeen) else it[Keys.announcementSeen] = id
    }

    suspend fun setPermissionPrompted(value: Boolean) = context.settingsDataStore.edit {
        it[Keys.permissionPrompted] = value
    }

    /** 可选更新「稍后」后不再重复打扰，同一版本只问一次。 */
    suspend fun setDismissedUpdate(versionCode: Int) = context.settingsDataStore.edit {
        it[Keys.dismissedUpdate] = versionCode.toString()
    }

    suspend fun setE2eEnabled(value: Boolean) = context.settingsDataStore.edit {
        it[Keys.e2eEnabled] = value
    }

    /** 后台连接为强制要求，不可关闭：无论传入什么都保持开启。 */
    suspend fun setKeepAlive(value: Boolean) = context.settingsDataStore.edit {
        it[Keys.keepAlive] = true
    }

    /** 首次使用向导已完成（仅在向导最后一页点击「开始使用」后写入）。 */
    suspend fun setGuideSeen(value: Boolean) = context.settingsDataStore.edit {
        it[Keys.guideSeen] = value
    }
}
