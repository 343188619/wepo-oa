package org.wepo2021.office.core.store

import android.content.Context
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * 黑名单（本机持久化）：被拉黑的成员不显示好友申请、其申请被静默拒绝。
 * 服务端当前没有黑名单接口，这里先用加密本地存储兜底，换设备后不自动同步。
 */
class BlockStore(context: Context) {

    private val prefs = EncryptedSharedPreferences.create(
        context,
        "wepo_blocklist",
        MasterKey.Builder(context).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build(),
        EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
        EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
    )

    private val _blocked = MutableStateFlow(read())
    val blocked: StateFlow<Set<String>> = _blocked

    private fun read(): Set<String> =
        prefs.getStringSet(KEY, emptySet()).orEmpty().toSet()

    @Synchronized
    fun setBlocked(userId: String, blocked: Boolean) {
        val next = if (blocked) _blocked.value + userId else _blocked.value - userId
        prefs.edit().putStringSet(KEY, next).apply()
        _blocked.value = next
    }

    /** 用服务端黑名单覆盖本地（拉黑后多设备/重装后可恢复）。 */
    @Synchronized
    fun syncFromServer(ids: Set<String>) {
        if (ids == _blocked.value) return
        prefs.edit().putStringSet(KEY, ids).apply()
        _blocked.value = ids
    }

    fun isBlocked(userId: String): Boolean = _blocked.value.contains(userId)

    fun clear() {
        prefs.edit().remove(KEY).apply()
        _blocked.value = emptySet()
    }

    private companion object {
        const val KEY = "ids"
    }
}
