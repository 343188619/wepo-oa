package org.wepo2021.office.accelwidget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.os.SystemClock
import android.service.quicksettings.TileService
import android.view.View
import android.widget.RemoteViews
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.wepo2021.office.MainActivity
import org.wepo2021.office.R
import org.wepo2021.office.WepoApplication
import org.wepo2021.office.feature.accel.data.AccelVpn

/**
 * 全球加速桌面小组件与控制中心磁贴的数据/刷新中心（依据参考模块 WepoWidgets 移植）。
 * 所有「启动加速」都只通过 deepLink 回到 App 内的加速页，由加速页统一走每日宣导与条款校验，
 * 绝不在这里直接连接 VPN。
 */
object AccelWidgets {
    private const val PREFS = "wepo_widget_state"

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun fmtBytes(bytes: Long): String {
        if (bytes <= 0) return "0 B"
        val units = arrayOf("B", "KB", "MB", "GB", "TB")
        var value = bytes.toDouble()
        var index = 0
        while (value >= 1024 && index < units.lastIndex) {
            value /= 1024
            index++
        }
        return if (index == 0) "${value.toInt()} ${units[index]}"
        else String.format(java.util.Locale.US, "%.1f %s", value, units[index])
    }

    fun updateAll(context: Context) {
        refreshAccel(context)
        requestTileUpdate(context)
        WepoCardWidgets.requestUpdate(context)
    }

    private fun requestTileUpdate(context: Context) {
        runCatching {
            TileService.requestListeningState(
                context,
                ComponentName(context, AccelTileService::class.java),
            )
        }
    }

    private fun refreshAccel(context: Context) {
        val manager = AppWidgetManager.getInstance(context) ?: return
        runCatching {
            manager.getAppWidgetIds(ComponentName(context, AccelWidgetProvider::class.java))
                .forEach { bindAccel(context, manager, it) }
        }
    }

    private fun str(o: JsonObject?, vararg keys: String): String {
        if (o == null) return ""
        for (key in keys) {
            val p = o[key] as? JsonPrimitive ?: continue
            val c = p.content
            if (c.isNotBlank() && c != "null") return c
        }
        return ""
    }

    private fun accountMetrics(context: Context): Pair<String, String> {
        val raw = runCatching {
            (context.applicationContext as WepoApplication).container.session.accelAccount
        }.getOrDefault("")
        val o = runCatching { Json.parseToJsonElement(raw) as? JsonObject }.getOrNull()
        val plan = str(o, "plan_name", "plan").ifBlank { "WEPO GLOBAL" }
        val used = str(o, "traffic_used").toLongOrNull() ?: 0L
        val limit = str(o, "traffic_limit").toLongOrNull() ?: 0L
        val traffic = if (limit <= 0) "不限流量 · 已用 ${fmtBytes(used)}"
        else "${fmtBytes(used)} / ${fmtBytes(limit)}"
        return plan to traffic
    }

    fun bindAccel(context: Context, manager: AppWidgetManager, widgetId: Int) {
        val options = runCatching { manager.getAppWidgetOptions(widgetId) }.getOrDefault(Bundle())
        val w = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH)
        val h = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT)
        val large = w >= 240 && h >= 140
        val views = RemoteViews(
            context.packageName,
            if (large) R.layout.widget_accel_large else R.layout.widget_accel,
        )
        val connected = runCatching { AccelVpn.isRunning }.getOrDefault(false)
        val node = AccelVpn.currentNode ?: "WEPO 香港节点"
        val (plan, traffic) = accountMetrics(context)

        views.setTextViewText(R.id.accel_state, if (connected) "CONNECTED" else "STANDBY")
        views.setTextColor(
            R.id.accel_state,
            Color.parseColor(if (connected) "#8CFFB2" else "#F0D27A"),
        )
        views.setTextViewText(R.id.accel_node, "NODE · $node")

        if (large) {
            views.setTextViewText(R.id.accel_plan, plan)
            views.setTextViewText(R.id.accel_traffic, traffic)
            views.setTextViewText(
                R.id.accel_protocol,
                if (connected) "VLESS · REALITY" else "READY · TLS 1.3",
            )
        }

        val prefs = prefs(context)
        var since = prefs.getLong("accel_since", 0L)
        val elapsedNow = SystemClock.elapsedRealtime()
        if (connected && since == 0L) {
            since = elapsedNow
            prefs.edit().putLong("accel_since", since).apply()
        } else if (!connected && since != 0L) {
            since = 0L
            prefs.edit().putLong("accel_since", 0L).apply()
        }
        if (connected && since in 1..elapsedNow) {
            views.setChronometer(R.id.accel_timer, since, "SESSION %s", true)
            views.setViewVisibility(R.id.accel_scan, View.VISIBLE)
        } else {
            views.setChronometer(R.id.accel_timer, elapsedNow, "SESSION 00:00", false)
            views.setViewVisibility(R.id.accel_scan, View.GONE)
        }

        val link = if (connected) "accel" else "accel-start"
        val actionText = if (connected) "查看网络" else "启动加速"
        views.setTextViewText(R.id.accel_action, actionText)
        views.setOnClickPendingIntent(R.id.accel_action, openApp(context, link, 21))
        views.setOnClickPendingIntent(R.id.widget_accel_root, openApp(context, link, 22))
        runCatching { manager.updateAppWidget(widgetId, views) }
    }

    private fun openApp(context: Context, link: String, requestCode: Int): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra("deepLink", link)
        }
        return PendingIntent.getActivity(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }
}
