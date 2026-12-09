package com.wepo.oa.util

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

private val isoFormat = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSSX", Locale.US).apply {
    timeZone = TimeZone.getTimeZone("UTC")
}

private val isoFormatNoMs = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssX", Locale.US).apply {
    timeZone = TimeZone.getTimeZone("UTC")
}

fun parseIso(raw: String?): Date? {
    if (raw.isNullOrBlank()) return null
    return try {
        isoFormat.parse(raw) ?: isoFormatNoMs.parse(raw)
    } catch (_: Exception) {
        try {
            isoFormatNoMs.parse(raw)
        } catch (_: Exception) {
            null
        }
    }
}

fun formatClock(raw: String?): String {
    val date = parseIso(raw) ?: return "--:--"
    return SimpleDateFormat("HH:mm", Locale.CHINA).format(date)
}

fun formatDate(raw: String?): String {
    val date = parseIso(raw) ?: return "—"
    return SimpleDateFormat("yyyy/MM/dd", Locale.CHINA).format(date)
}

fun formatDateTime(raw: String?): String {
    val date = parseIso(raw) ?: return "—"
    return SimpleDateFormat("MM-dd HH:mm", Locale.CHINA).format(date)
}

fun formatDateLong(raw: String?): String {
    val date = parseIso(raw) ?: return "—"
    val english = com.wepo.oa.ui.I18n.isEnglish
    return SimpleDateFormat(if (english) "MMM d, yyyy HH:mm" else "yyyy年M月d日 HH:mm", com.wepo.oa.ui.I18n.locale).format(date)
}

fun relativeTime(raw: String?): String {
    val date = parseIso(raw) ?: return ""
    val now = System.currentTimeMillis()
    val diff = now - date.time
    if (diff < 60_000) return "刚刚"
    if (diff < 3_600_000) return "${diff / 60_000} 分钟前"
    val calendar = java.util.Calendar.getInstance()
    val target = java.util.Calendar.getInstance().apply { time = date }
    val sameDay = calendar.get(java.util.Calendar.YEAR) == target.get(java.util.Calendar.YEAR) &&
        calendar.get(java.util.Calendar.DAY_OF_YEAR) == target.get(java.util.Calendar.DAY_OF_YEAR)
    if (sameDay) return SimpleDateFormat("HH:mm", Locale.CHINA).format(date)
    val yesterday = calendar.clone() as java.util.Calendar
    yesterday.add(java.util.Calendar.DAY_OF_YEAR, -1)
    if (yesterday.get(java.util.Calendar.YEAR) == target.get(java.util.Calendar.YEAR) &&
        yesterday.get(java.util.Calendar.DAY_OF_YEAR) == target.get(java.util.Calendar.DAY_OF_YEAR)
    ) {
        val yesterday = if (com.wepo.oa.ui.I18n.isEnglish) "Yesterday" else "昨天"
        return yesterday + " " + SimpleDateFormat("HH:mm", Locale.CHINA).format(date)
    }
    return SimpleDateFormat("MM-dd", Locale.CHINA).format(date)
}

fun clockTextMinute(): String = SimpleDateFormat("HH:mm", Locale.CHINA).format(Date())

fun todayKey(): String = SimpleDateFormat("yyyy-MM-dd", Locale.CHINA).format(Date())

fun nowIso(): String = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US).apply {
    timeZone = TimeZone.getTimeZone("UTC")
}.format(Date())

private val localInputFormats = listOf(
    "yyyy-MM-dd'T'HH:mm",
    "yyyy-MM-dd HH:mm",
    "yyyy-MM-dd HH:mm:ss",
    "yyyy-MM-dd"
)

fun localInputToIso(raw: String): String? {
    val trimmed = raw.trim()
    if (trimmed.isBlank()) return null
    localInputFormats.forEach { pattern ->
        val parsed = runCatching {
            SimpleDateFormat(pattern, Locale.CHINA).apply {
                isLenient = false
                timeZone = TimeZone.getDefault()
            }.parse(trimmed)
        }.getOrNull()
        if (parsed != null) {
            return SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US).apply {
                timeZone = TimeZone.getTimeZone("UTC")
            }.format(parsed)
        }
    }
    return null
}

fun isoToLocalInput(raw: String?): String {
    val date = parseIso(raw) ?: return SimpleDateFormat("yyyy-MM-dd'T'HH:mm", Locale.CHINA).format(Date())
    return SimpleDateFormat("yyyy-MM-dd'T'HH:mm", Locale.CHINA).format(date)
}

fun defaultStartInput(): String {
    val calendar = java.util.Calendar.getInstance()
    calendar.add(java.util.Calendar.HOUR_OF_DAY, 1)
    calendar.set(java.util.Calendar.MINUTE, 0)
    calendar.set(java.util.Calendar.SECOND, 0)
    return SimpleDateFormat("yyyy-MM-dd'T'HH:mm", Locale.CHINA).format(calendar.time)
}

fun defaultDueInput(): String {
    val calendar = java.util.Calendar.getInstance()
    calendar.set(java.util.Calendar.HOUR_OF_DAY, 18)
    calendar.set(java.util.Calendar.MINUTE, 0)
    calendar.set(java.util.Calendar.SECOND, 0)
    return SimpleDateFormat("yyyy-MM-dd'T'HH:mm", Locale.CHINA).format(calendar.time)
}

fun fileSize(bytes: Long): String {
    if (bytes <= 0) return "0 B"
    val units = arrayOf("B", "KB", "MB", "GB")
    var value = bytes.toDouble()
    var index = 0
    while (value >= 1024 && index < units.size - 1) {
        value /= 1024
        index++
    }
    return if (index == 0) "${bytes} B" else String.format(Locale.CHINA, "%.1f %s", value, units[index])
}

fun initialsOf(name: String): String {
    val trimmed = name.trim()
    if (trimmed.isEmpty()) return "W"
    val first = trimmed.first()
    return if (first.code in 0x4E00..0x9FFF) {
        if (trimmed.length >= 2) trimmed.takeLast(2) else trimmed
    } else {
        trimmed.take(2).uppercase(Locale.getDefault())
    }
}

fun roleLabel(role: String?): String = when (role) {
    "admin" -> "系统管理员"
    "exec" -> "高管"
    "manager" -> "部门负责人"
    "bot" -> "机器人"
    else -> "员工"
}

fun statusLabel(status: String?): String = when (status) {
    "active" -> "在职"
    "frozen" -> "已冻结"
    "pending" -> "审批中"
    "waiting" -> "等待中"
    "current" -> "办理中"
    "processing" -> "处理中"
    "done" -> "已完成"
    "completed" -> "已完成"
    "approved" -> "已通过"
    "rejected" -> "已驳回"
    "returned" -> "已退回"
    "withdrawn" -> "已撤回"
    "cancelled", "canceled" -> "已取消"
    "draft" -> "草稿"
    "archived" -> "已归档"
    "upcoming" -> "未开始"
    "ongoing" -> "进行中"
    "ended" -> "已结束"
    else -> status ?: ""
}

fun canInstallApk(context: Context): Boolean =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        context.packageManager.canRequestPackageInstalls()
    } else true

fun openInstallPermission(context: Context) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        val intent = Intent(
            Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
            Uri.parse("package:${context.packageName}")
        )
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
    }
}

fun installApk(context: Context, file: File) {
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    val intent = Intent(Intent.ACTION_VIEW).apply {
        setDataAndType(uri, "application/vnd.android.package-archive")
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    context.startActivity(intent)
}

fun openLocalFile(context: Context, file: File, mime: String?) {
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    val intent = Intent(Intent.ACTION_VIEW).apply {
        setDataAndType(uri, mime ?: "*/*")
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    runCatching { context.startActivity(intent) }
}

fun shareText(context: Context, text: String, title: String = "分享") {
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, text)
    }
    runCatching {
        context.startActivity(Intent.createChooser(intent, title))
    }
}
