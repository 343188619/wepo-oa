package org.wepo2021.office.core.util

import android.content.Context
import java.io.File

/**
 * 聊天附件（图片/视频/文件/语音）应用内持久化缓存：
 * 以「去掉 token 的地址」哈希 + 文件名作为键，文件存在即直接复用，不重复向服务器请求。
 */
object WeMediaCache {
    fun fileFor(context: Context, url: String, preferredName: String?): File {
        val dir = File(context.filesDir, "media-cache").apply { mkdirs() }
        val normalized = normalizeUrl(url)
        val base = sha1(normalized)
        val rawName = preferredName?.takeIf { it.isNotBlank() }
            ?: normalized.substringBefore('?').substringAfterLast('/').ifBlank { "wepo-media" }
        val ext = rawName.substringAfterLast('.', "").takeIf { it.length in 1..8 && it.all { c -> c.isLetterOrDigit() } }.orEmpty()
        val stem = rawName.substringBeforeLast('.').replace(Regex("[^A-Za-z0-9._\\u4e00-\\u9fa5-]"), "_").take(40).ifBlank { "media" }
        val fileName = if (ext.isNotBlank()) "$base-$stem.$ext" else "$base-$stem"
        return File(dir, fileName)
    }

    fun normalizeUrl(url: String): String {
        val cleaned = url.replace(Regex("([?&])token=[^&]*"), "$1").trimEnd('&', '?')
        return cleaned.replace("?&", "?").replace("&&", "&")
    }

    fun sha1(text: String): String =
        java.security.MessageDigest.getInstance("SHA-1")
            .digest(text.toByteArray())
            .joinToString("") { "%02x".format(it) }
            .take(20)
}
