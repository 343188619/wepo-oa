package com.wepo.oa.data

import java.net.URI

/** 仅允许向当前 OA 服务器的 /api/ 路径附加访问令牌。 */
object AttachmentUrls {
    fun resolve(raw: String?, serverBase: String?): String? {
        if (raw.isNullOrBlank() || serverBase.isNullOrBlank()) return null
        return runCatching {
            val base = URI(serverBase.trimEnd('/'))
            val full = URI(if (raw.startsWith("/")) base.toString() + raw else raw)
            if (!base.isAbsolute || !full.isAbsolute) return@runCatching null
            if (base.scheme == null || full.scheme == null) return@runCatching null
            if (!full.scheme.equals(base.scheme, ignoreCase = true)) return@runCatching null
            if (full.host == null || base.host == null) return@runCatching null
            if (!full.host.equals(base.host, ignoreCase = true)) return@runCatching null
            if (effectivePort(full) != effectivePort(base)) return@runCatching null
            if (full.rawUserInfo != null) return@runCatching null
            if (!full.rawPath.orEmpty().startsWith("/api/")) return@runCatching null
            full.toString()
        }.getOrNull()
    }

    private fun effectivePort(uri: URI): Int {
        if (uri.port >= 0) return uri.port
        return if (uri.scheme.equals("https", ignoreCase = true)) 443 else 80
    }
}
