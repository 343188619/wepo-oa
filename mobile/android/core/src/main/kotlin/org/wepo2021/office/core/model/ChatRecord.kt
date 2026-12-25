package org.wepo2021.office.core.model

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import org.wepo2021.office.core.net.str

/** 合并转发（聊天记录卡片）里的单条记录。 */
data class ChatRecordItem(
    val senderId: String,
    val senderName: String,
    val type: String = "text",
    val text: String = "",
    val time: Long = 0L,
)

/** 合并转发的聊天记录：来源会话名称 + 双方头像由 senderId 关联，点击卡片整页查看。 */
data class ChatRecord(
    val source: String = "",
    val records: List<ChatRecordItem> = emptyList(),
) {
    fun toJson(): JsonObject = buildJsonObject {
        put("v", 1)
        put("source", source)
        put("records", JsonArray(records.map { item ->
            buildJsonObject {
                put("senderId", item.senderId)
                put("senderName", item.senderName)
                put("type", item.type)
                put("text", item.text)
                put("time", item.time)
            }
        }))
    }

    /**
     * 序列化成 JSON 并控制长度：服务端正文上限 20000 字符，端到端加密后 base64 还会膨胀约 1.34 倍，
     * 所以这里限制在 13000 字符内，超出时从最早的消息开始舍弃，优先保留最新内容。
     */
    fun encodeLimited(maxChars: Int = 13_000): String {
        var items = records
        while (true) {
            val text = copy(records = items).toJson().toString()
            if (text.length <= maxChars || items.size <= 1) return text
            items = items.drop(1)
        }
    }

    companion object {
        fun parse(text: String?): ChatRecord? {
            if (text.isNullOrBlank()) return null
            val obj = runCatching { Json.parseToJsonElement(text) as? JsonObject }.getOrNull() ?: return null
            return parse(obj)
        }

        fun parse(obj: JsonObject?): ChatRecord? {
            if (obj == null) return null
            val arr = obj["records"] as? JsonArray ?: return null
            val list = arr.mapNotNull { element ->
                val o = element as? JsonObject ?: return@mapNotNull null
                ChatRecordItem(
                    senderId = o.str("senderId").orEmpty(),
                    senderName = o.str("senderName").orEmpty(),
                    type = o.str("type") ?: "text",
                    text = o.str("text").orEmpty(),
                    time = (o["time"] as? JsonPrimitive)?.longOrNull ?: 0L,
                )
            }
            return ChatRecord(source = obj.str("source").orEmpty(), records = list)
        }
    }
}

/** 把一条已解密/可见的消息转成聊天记录条目（媒体以文字占位）。 */
fun WeMessage.toChatRecordItem(fallbackName: String = ""): ChatRecordItem {
    val preview = when {
        e2eEncrypted && plaintext == null -> if (e2eFailed) "[加密消息·无法解密]" else "[加密消息]"
        type == "image" -> "[图片]"
        type == "video" -> "[视频]"
        type == "voice" -> "[语音] ${duration ?: 0}″"
        type == "file" -> "[文件] ${fileName.orEmpty()}".trim()
        type == "card" -> "[" + (meta?.str("title") ?: "卡片消息") + "]"
        else -> plaintext ?: content
    }
    return ChatRecordItem(
        senderId = senderId,
        senderName = senderName.ifBlank { fallbackName }.ifBlank { "成员" },
        type = type,
        text = preview,
        time = createdAt,
    )
}
