package com.wepo.oa.data

import android.content.Intent
import android.net.Uri
import java.net.URLDecoder

data class SharedFile(
    val uri: String,
    val name: String = "",
    val mimeType: String = "*/*"
)

/** 系统分享入口的纯字符串解析逻辑；只接受 Intent 明确授权的内容 URI 或文件 URI。 */
object IncomingShare {
    fun parse(intent: Intent?): List<SharedFile> {
        if (intent == null) return emptyList()
        if (intent.action != Intent.ACTION_SEND && intent.action != Intent.ACTION_SEND_MULTIPLE) return emptyList()
        val uris = when (intent.action) {
            Intent.ACTION_SEND -> listOfNotNull(intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM))
            Intent.ACTION_SEND_MULTIPLE -> intent.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM).orEmpty()
            else -> emptyList()
        }
        return parseUris(intent.action, intent.type, uris.map { it.toString() })
    }

    fun restore(raw: String?): List<SharedFile> {
        if (raw.isNullOrBlank()) return emptyList()
        return raw.split('\n').mapNotNull { line ->
            val parts = line.split('\t')
            if (parts.size < 3 || !parts[0].startsWith("content://") && !parts[0].startsWith("file://")) {
                null
            } else {
                SharedFile(parts[0], parts[1], parts[2])
            }
        }
    }

    fun serialize(files: List<SharedFile>): String = files.joinToString("\n") {
        listOf(it.uri, it.name.replace('\t', ' '), it.mimeType.replace('\t', ' ')).joinToString("\t")
    }

    internal fun parseUris(action: String?, type: String?, uris: List<String>): List<SharedFile> {
        if (action != Intent.ACTION_SEND && action != Intent.ACTION_SEND_MULTIPLE) return emptyList()
        return uris.filter { it.startsWith("content://") || it.startsWith("file://") }
            .distinct()
            .mapIndexed { index, raw ->
                val rawName = if (raw.startsWith("file://")) {
                    raw.substringBefore('?').substringAfterLast('/')
                        .let { runCatching { URLDecoder.decode(it, "UTF-8") }.getOrNull() ?: it }
                } else {
                    // content URI 的最后一段通常是数据库编号，不能当作真实文件名；稍后由 ContentResolver 查询。
                    ""
                }
                SharedFile(raw, rawName, type ?: "*/*")
            }
    }
}
