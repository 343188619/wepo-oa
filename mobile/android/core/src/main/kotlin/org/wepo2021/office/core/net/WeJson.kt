package org.wepo2021.office.core.net

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.longOrNull

/** 全局 JSON：容忍未知字段、容忍 null，避免后端加字段就崩。 */
val WeJson: Json = Json {
    ignoreUnknownKeys = true
    isLenient = true
    explicitNulls = false
    coerceInputValues = true
    encodeDefaults = true
}

private fun JsonObject.first(vararg keys: String): JsonElement? {
    for (k in keys) {
        val v = this[k]
        if (v != null && v !is JsonNull) return v
    }
    return null
}

fun JsonObject.str(vararg keys: String): String? {
    val v = first(*keys) as? JsonPrimitive ?: return null
    return if (v.isString) v.content else v.content
}

fun JsonObject.long(vararg keys: String): Long? = (first(*keys) as? JsonPrimitive)?.longOrNull

fun JsonObject.int(vararg keys: String): Int? = long(*keys)?.toInt()

fun JsonObject.bool(vararg keys: String): Boolean? = (first(*keys) as? JsonPrimitive)?.booleanOrNull

fun JsonObject.obj(vararg keys: String): JsonObject? = first(*keys) as? JsonObject

fun JsonObject.arr(vararg keys: String): JsonArray = (first(*keys) as? JsonArray) ?: JsonArray(emptyList())

fun JsonObject.stringList(vararg keys: String): List<String> =
    arr(*keys).mapNotNull { (it as? JsonPrimitive)?.content }

fun JsonElement?.asObjectOrNull(): JsonObject? = this as? JsonObject

fun JsonElement?.asArrayOrNull(): JsonArray? = this as? JsonArray

/** 时间戳/ISO8601 统一转成毫秒。后端既有 ISO 字符串也有秒/毫秒数字。 */
fun JsonObject.epochMillis(vararg keys: String): Long? {
    val element = first(*keys) ?: return null
    val primitive = element as? JsonPrimitive ?: return null
    primitive.longOrNull?.let { raw ->
        return if (raw in 1..9_999_999_999L) raw * 1000 else raw
    }
    val text = primitive.content
    return parseIsoMillis(text)
}

internal fun parseIsoMillis(text: String): Long? {
    if (text.isBlank()) return null
    return try {
        java.time.Instant.parse(text).toEpochMilli()
    } catch (e: Exception) {
        try {
            java.time.OffsetDateTime.parse(text).toInstant().toEpochMilli()
        } catch (e2: Exception) {
            try {
                java.time.LocalDateTime.parse(text.replace(" ", "T"))
                    .atZone(java.time.ZoneId.systemDefault())
                    .toInstant()
                    .toEpochMilli()
            } catch (e3: Exception) {
                null
            }
        }
    }
}
