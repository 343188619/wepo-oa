package com.wepo.oa.data

import java.security.MessageDigest

object MediaCache {
    /**
     * 只用于缓存索引，不用于实际请求。token 随登录变化，不能导致同一图片失效；
     * v/avatarVersion/fileId 等内容版本必须保留，以便换图后立即获取新资源。
     */
    fun stableKey(raw: String?): String {
        if (raw.isNullOrBlank()) return "empty"
        val normalized = when {
            raw.startsWith("data:", ignoreCase = true) -> "data:" + sha256(raw)
            else -> {
                val withoutFragment = raw.substringBefore('#')
                val question = withoutFragment.indexOf('?')
                if (question < 0) {
                    withoutFragment
                } else {
                    val base = withoutFragment.substring(0, question)
                    val query = withoutFragment.substring(question + 1)
                        .split('&')
                        .filter { it.isNotBlank() }
                        .filter { it.substringBefore('=').lowercase() != "token" }
                        .sorted()
                    if (query.isEmpty()) base else "$base?${query.joinToString("&")}"
                }
            }
        }
        return "media:" + sha256(normalized)
    }

    fun imageKey(raw: String?, retry: Int = 0): String {
        return stableKey(raw) + if (retry > 0) ":retry:$retry" else ""
    }

    fun profileImage(raw: String?, version: Int?): String? {
        if (raw.isNullOrBlank()) return null
        if (!raw.startsWith("/api/users/")) return raw
        val withoutVersion = raw.substringBefore("?")
        return "$withoutVersion?v=${version ?: 0}"
    }

    private fun sha256(value: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(value.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }
}
