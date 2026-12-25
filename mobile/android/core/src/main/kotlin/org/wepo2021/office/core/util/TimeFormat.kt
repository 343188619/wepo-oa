package org.wepo2021.office.core.util

import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** 时间显示：列表用「今天 HH:mm / 昨天 / 周x / 月-日」，正文用完整日期时间。 */
object TimeFormat {

    private val zone: ZoneId get() = ZoneId.systemDefault()

    fun listLabel(millis: Long, english: Boolean = false): String {
        if (millis <= 0L) return ""
        val dateTime = LocalDateTime.ofInstant(Instant.ofEpochMilli(millis), zone)
        val today = LocalDate.now(zone)
        val date = dateTime.toLocalDate()
        val locale = if (english) Locale.ENGLISH else Locale.SIMPLIFIED_CHINESE
        return when {
            date == today -> dateTime.format(DateTimeFormatter.ofPattern("HH:mm"))
            date == today.minusDays(1) -> if (english) "Yesterday" else "昨天"
            date.isAfter(today.minusDays(7)) -> dateTime.format(DateTimeFormatter.ofPattern("EEE", locale))
            else -> dateTime.format(DateTimeFormatter.ofPattern(if (english) "MMM d" else "M月d日", locale))
        }
    }

    fun full(millis: Long, english: Boolean = false): String {
        if (millis <= 0L) return ""
        val dateTime = LocalDateTime.ofInstant(Instant.ofEpochMilli(millis), zone)
        val locale = if (english) Locale.ENGLISH else Locale.SIMPLIFIED_CHINESE
        val pattern = if (english) "MMM d, yyyy HH:mm" else "yyyy年M月d日 HH:mm"
        return dateTime.format(DateTimeFormatter.ofPattern(pattern, locale))
    }

    fun time(millis: Long): String {
        if (millis <= 0L) return ""
        return LocalDateTime.ofInstant(Instant.ofEpochMilli(millis), zone)
            .format(DateTimeFormatter.ofPattern("HH:mm"))
    }

    fun dayLabel(millis: Long, english: Boolean = false): String {
        if (millis <= 0L) return ""
        val date = LocalDateTime.ofInstant(Instant.ofEpochMilli(millis), zone).toLocalDate()
        val today = LocalDate.now(zone)
        val locale = if (english) Locale.ENGLISH else Locale.SIMPLIFIED_CHINESE
        return when (date) {
            today -> if (english) "Today" else "今天"
            today.minusDays(1) -> if (english) "Yesterday" else "昨天"
            else -> date.format(DateTimeFormatter.ofPattern(if (english) "MMM d" else "M月d日", locale))
        }
    }

    fun hhmm(millis: Long): String = time(millis)

    fun fileSize(bytes: Long): String {
        if (bytes <= 0) return "—"
        val kb = bytes / 1024.0
        val mb = kb / 1024.0
        val gb = mb / 1024.0
        return when {
            gb >= 1 -> String.format(Locale.US, "%.1f GB", gb)
            mb >= 1 -> String.format(Locale.US, "%.1f MB", mb)
            else -> String.format(Locale.US, "%.0f KB", kb)
        }
    }
}
