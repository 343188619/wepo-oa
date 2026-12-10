package com.wepo.oa.data

import java.net.URLDecoder

/**
 * 系统通知与服务端业务 ID 的纯 Kotlin 解析。
 *
 * 应用内既有格式：chat:<conversationId>、meeting:<id>、rtc:<id>、friends、notifications。
 * 同时兼容服务端 Web 链接中的 /chat/<id>、/notifications/<id> 以及
 * conversation:<id>、notification:<id>，便于通知动作直接调用正确的已读接口。
 */
object NotificationTargets {
    private val SAFE_ID = Regex("^[A-Za-z0-9_-]{1,128}$")
    private val CONVERSATION_PATH = Regex("""(?:^|/)(?:chat|conversations?)/([^/?#]+)""", RegexOption.IGNORE_CASE)
    private val NOTIFICATION_PATH = Regex("""(?:^|/)(?:notifications?)/([^/?#]+)$""", RegexOption.IGNORE_CASE)

    data class Parsed(
        val conversationId: String? = null,
        val notificationId: String? = null
    )

    fun parse(
        deepLink: String?,
        explicitNotificationId: String? = null,
        explicitConversationId: String? = null
    ): Parsed {
        val link = deepLink.orEmpty().trim()
        val withoutQuery = link.substringBefore('?').substringBefore('#').trimEnd('/')

        val conversation = cleanId(explicitConversationId)
            ?: when {
                withoutQuery.startsWith("chat:", ignoreCase = true) ->
                    cleanId(withoutQuery.substringAfter(':'))
                withoutQuery.startsWith("conversation:", ignoreCase = true) ->
                    cleanId(withoutQuery.substringAfter(':'))
                else -> cleanId(CONVERSATION_PATH.find(withoutQuery)?.groupValues?.getOrNull(1))
            }

        val notification = cleanId(explicitNotificationId)
            ?: cleanId(queryParameter(link, "notificationId"))
            ?: cleanId(queryParameter(link, "notification"))
            ?: when {
                withoutQuery.startsWith("notification:", ignoreCase = true) ->
                    cleanId(withoutQuery.substringAfter(':'))
                withoutQuery.startsWith("notifications:", ignoreCase = true) ->
                    cleanId(withoutQuery.substringAfter(':'))
                else -> cleanId(NOTIFICATION_PATH.find(withoutQuery)?.groupValues?.getOrNull(1))
            }

        return Parsed(conversationId = conversation, notificationId = notification)
    }

    /** 只接受服务端现有 UUID/ID 字符，避免把任意 deep link 内容拼进 API 路径。 */
    fun cleanId(raw: String?): String? {
        val value = raw?.trim().orEmpty()
        if (value.isBlank()) return null
        val decoded = runCatching { URLDecoder.decode(value, "UTF-8") }.getOrNull() ?: return null
        return decoded.takeIf { SAFE_ID.matches(it) }
    }

    private fun queryParameter(link: String, key: String): String? {
        if (!link.contains('?')) return null
        val query = link.substringAfter('?').substringBefore('#')
        return query.split('&').firstNotNullOfOrNull { entry ->
            val parts = entry.split('=', limit = 2)
            if (parts.size == 2 && parts[0] == key) parts[1] else null
        }
    }
}
