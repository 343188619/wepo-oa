package org.wepo2021.office.accelwidget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.os.SystemClock
import android.view.View
import android.widget.RemoteViews
import org.wepo2021.office.MainActivity
import org.wepo2021.office.R
import org.wepo2021.office.WepoApplication
import org.wepo2021.office.core.model.BootstrapParser
import org.wepo2021.office.core.model.WeBootstrap
import org.wepo2021.office.core.model.WeUser
import org.wepo2021.office.core.net.WeJson
import org.wepo2021.office.feature.accel.data.AccelVpn
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.max
import kotlin.math.sin

/**
 * 「维科办公」桌面智能卡片：延续 App「维科版画」设计语言（暖米纸底、深松绿页头、砂金点缀、圆角卡片）。
 * - 小卡片：个人信息 + 待办/待审批/DING/未读 + 一键加速；
 * - 宽卡片（默认 4×3 及以上）：左侧加速与节点选择、待办列表，右侧动态流量波形 + 事项分布条形图；
 * - 尺寸越大展示内容越多，所有分区使用权重适配，避免文字裁切与大面积留白。
 */
object WepoCardWidgets {
    private const val PREFS = "wepo_card_widget"
    private val handler = Handler(Looper.getMainLooper())
    private var pending = false

    private const val COLOR_INK = 0xFF22302A.toInt()
    private const val COLOR_INK2 = 0xFF586A5F.toInt()
    private const val COLOR_INK3 = 0xFF8B9A90.toInt()
    private const val COLOR_GREEN = 0xFF2C4A3C.toInt()
    private const val COLOR_LINE = 0xFFE6DDC8.toInt()
    private const val COLOR_SAND = 0xFFC9A45E.toInt()
    private const val COLOR_BLUE = 0xFF6F8FA3.toInt()
    private const val COLOR_RED = 0xFF9A3B31.toInt()
    private const val COLOR_CREAM = 0xFFFBF7EC.toInt()

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** 合并短时间内的多次刷新请求，避免消息频繁到达时反复重绘。 */
    fun requestUpdate(context: Context) {
        if (pending) return
        pending = true
        val app = context.applicationContext
        handler.postDelayed({
            pending = false
            runCatching { updateAll(app) }
        }, 700L)
    }

    fun updateAll(context: Context) {
        val app = context.applicationContext
        val manager = AppWidgetManager.getInstance(app) ?: return
        runCatching {
            val ids = manager.getAppWidgetIds(ComponentName(app, WepoCardWidgetProvider::class.java))
            // 桌面没有放置卡片时不构建任何视图，避免每次消息/在线状态变化都在主线程空跑一遍 RemoteViews
            if (ids.isEmpty()) return@runCatching
            ids.forEach { bind(app, manager, it) }
        }
    }

    fun bind(context: Context, manager: AppWidgetManager, widgetId: Int) {
        val options = runCatching { manager.getAppWidgetOptions(widgetId) }.getOrDefault(Bundle())
        val minW = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 0)
        val maxW = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, 0)
        val minH = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 0)
        val maxH = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 0)
        // Android 的 Options 约定：minWidth/ maxHeight 为竖屏，maxWidth/ minHeight 为横屏
        val portrait = context.resources.configuration.orientation != android.content.res.Configuration.ORIENTATION_LANDSCAPE
        val widthDp = (if (portrait) minW.takeIf { it > 0 } ?: maxW else maxW.takeIf { it > 0 } ?: minW)
            ?.takeIf { it > 0 } ?: 320
        val heightDp = (if (portrait) maxH.takeIf { it > 0 } ?: minH else minH.takeIf { it > 0 } ?: maxH)
            ?.takeIf { it > 0 } ?: 240
        val data = collectData(context)
        val views = buildViews(context, widthDp.coerceAtLeast(120), heightDp.coerceAtLeast(70), data)
        runCatching { manager.updateAppWidget(widgetId, views) }
    }

    // ------------------------------------------------------------------ 数据

    data class WepoCardData(
        val name: String,
        val initial: String,
        val roleLine: String,
        val dateLine: String,
        val todos: List<String>,
        val todoCount: Int,
        val approvals: Int,
        val ding: Int,
        val unread: Int,
        val accelConnected: Boolean,
        val accelNode: String,
        val speedBps: Long,
        val peakBps: Long,
        val samples: List<Long>,
    )

    fun demoData(): WepoCardData {
        val now = Date()
        return WepoCardData(
            name = "康朗凯",
            initial = "凯",
            roleLine = "常任理事会 · 主席 · 管理员",
            dateLine = SimpleDateFormat("M月d日 EEE", Locale.CHINA).format(now),
            todos = listOf(
                "审阅年度工作报告并确认终稿",
                "确认常务理事会议程与参会名单",
                "回复会员单位入会申请",
                "跟进季度预算执行情况",
                "整理理事会会议纪要",
            ),
            todoCount = 5,
            approvals = 3,
            ding = 1,
            unread = 12,
            accelConnected = true,
            accelNode = "香港 01 · 专线",
            speedBps = 2_460_000L,
            peakBps = 8_200_000L,
            samples = listOf(180_000, 520_000, 310_000, 1_900_000, 900_000, 2_400_000, 1_200_000, 3_100_000, 2_200_000, 4_600_000, 2_800_000, 8_200_000, 3_400_000, 2_460_000),
        )
    }

    fun collectData(context: Context): WepoCardData {
        val app = context.applicationContext as? WepoApplication
        val container = app?.container
        val boot = loadBootstrap(context, container)
        val me: WeUser? = boot?.me ?: container?.session?.user?.value?.let { WeUser.from(it) }
        val todos = boot?.todos?.filter { !it.done }.orEmpty()
            .sortedBy { it.dueAt ?: Long.MAX_VALUE }
        val pendingApprovals = boot?.approvals?.count { it.status == "pending" && it.canAct } ?: 0
        val unreadNotices = boot?.notifications?.count { !it.read } ?: 0
        val dingCount = boot?.notifications?.count { n ->
            !n.read && (n.type.contains("ding", true) || n.title.contains("DING", true))
        } ?: 0
        val unreadAll = (boot?.unreadTotal ?: 0) + unreadNotices

        val connected = runCatching { AccelVpn.isRunning }.getOrDefault(false)
        val node = runCatching { AccelVpn.currentNode }.getOrNull()?.takeIf { it.isNotBlank() } ?: "WEPO 香港节点"
        val (speed, peak, samples) = sampleTraffic(context)

        val roleParts = listOfNotNull(
            me?.deptName?.takeIf { it.isNotBlank() },
            me?.title?.takeIf { it.isNotBlank() },
            me?.roleLabelZh?.takeIf { it.isNotBlank() && it != "员工" },
        )
        val name = me?.name?.takeIf { it.isNotBlank() } ?: "维科办公"
        val roleLine = roleParts.joinToString(" · ").ifBlank {
            if (me != null) "维科办公成员" else "点击打开应用登录"
        }
        return WepoCardData(
            name = name,
            initial = me?.initial?.takeIf { it.isNotBlank() } ?: "维",
            roleLine = roleLine,
            dateLine = SimpleDateFormat("M月d日 EEE", Locale.CHINA).format(Date()),
            todos = todos.take(8).map { it.title },
            todoCount = todos.size,
            approvals = pendingApprovals,
            ding = dingCount,
            unread = unreadAll,
            accelConnected = connected,
            accelNode = node,
            speedBps = if (connected) speed else 0L,
            peakBps = peak,
            samples = samples,
        )
    }

    private fun loadBootstrap(context: Context, container: org.wepo2021.office.core.AppContainer?): WeBootstrap? {
        val live = container?.workspace?.bootstrap?.value
        if (live?.me != null) return live
        val file = File(context.applicationContext.filesDir, "workspace_snapshot.json")
        if (!file.exists()) return live
        val fresh = System.currentTimeMillis() - file.lastModified() <= 7L * 24 * 3600 * 1000
        if (!fresh) return live
        return runCatching {
            BootstrapParser.parse(WeJson.parseToJsonElement(file.readText())).takeIf { it.me != null }
        }.getOrNull() ?: live
    }

    // ------------------------------------------------------------------ 渲染

    fun buildViews(context: Context, widthDp: Int, heightDp: Int, data: WepoCardData): RemoteViews {
        val density = context.resources.displayMetrics.density
        val wide = widthDp >= 300 && heightDp >= 290
        val layout = if (wide) R.layout.widget_wepo_card else R.layout.widget_wepo_small
        val views = RemoteViews(context.packageName, layout)

        // ---- 页头
        views.setTextViewText(R.id.wax_avatar, data.initial)
        views.setTextViewText(R.id.wax_name, data.name)
        views.setTextViewText(R.id.wax_role, data.roleLine)
        views.setTextViewText(R.id.wax_date, data.dateLine)
        if (!wide) {
            views.setViewVisibility(R.id.wax_date, if (widthDp >= 200) View.VISIBLE else View.GONE)
        }

        // ---- 四项统计
        views.setTextViewText(R.id.wax_todos_num, data.todoCount.toString())
        views.setTextViewText(R.id.wax_approvals_num, data.approvals.toString())
        views.setTextViewText(R.id.wax_ding_num, data.ding.toString())
        views.setTextViewText(R.id.wax_unread_num, data.unread.toString())

        // ---- 全球加速
        val connected = data.accelConnected
        views.setTextViewText(R.id.wax_accel_dot, "●")
        views.setTextColor(R.id.wax_accel_dot, if (connected) 0xFF2E7D5B.toInt() else 0xFFB9B1A0.toInt())
        views.setTextViewText(R.id.wax_accel_node, "节点 · ${data.accelNode} ›")
        views.setTextViewText(
            R.id.wax_speed_line,
            if (connected) "已连接 · ${fmtBps(data.speedBps)}" else "未开启 · 点右侧一键加速",
        )
        views.setTextViewText(R.id.wax_accel_btn, if (connected) "断开连接" else "开启加速")
        views.setTextColor(R.id.wax_accel_btn, if (connected) COLOR_GREEN else 0xFFF6F1E2.toInt())
        views.setInt(
            R.id.wax_accel_btn,
            "setBackgroundResource",
            if (connected) R.drawable.widget_wepo_pill_soft else R.drawable.widget_wepo_pill_green,
        )
        views.setTextViewText(R.id.wax_peak, "峰值 ${fmtBps(data.peakBps)}")

        // ---- 待办列表（每条单独一行，单行省略，避免换行后被裁切）
        val smallShowChart = heightDp >= 292 && widthDp >= 150
        val todoLimit = when {
            wide -> when {
                heightDp >= 356 -> 6
                heightDp >= 339 -> 5
                heightDp >= 322 -> 4
                heightDp >= 300 -> 3
                else -> 2
            }
            smallShowChart -> when {
                heightDp >= 450 -> 6
                heightDp >= 400 -> 5
                heightDp >= 350 -> 4
                heightDp >= 320 -> 3
                else -> 2
            }
            heightDp >= 280 -> 6
            heightDp >= 265 -> 5
            heightDp >= 250 -> 4
            heightDp >= 235 -> 3
            heightDp >= 222 -> 2
            heightDp >= 208 -> 1
            else -> 0
        }
        views.setTextViewText(R.id.wax_todo_title, "待办事项 · ${data.todoCount}")
        val todoIds = intArrayOf(
            R.id.wax_todo_1, R.id.wax_todo_2, R.id.wax_todo_3,
            R.id.wax_todo_4, R.id.wax_todo_5, R.id.wax_todo_6,
        )
        todoIds.forEachIndexed { index, id ->
            val title = data.todos.getOrNull(index)
            when {
                index == 0 && data.todos.isEmpty() -> {
                    views.setTextViewText(id, "暂无待办，一切从容")
                    views.setViewVisibility(id, View.VISIBLE)
                }
                title != null && index < todoLimit -> {
                    views.setTextViewText(id, "• $title")
                    views.setViewVisibility(id, View.VISIBLE)
                }
                else -> views.setViewVisibility(id, View.GONE)
            }
            views.setOnClickPendingIntent(id, openApp(context, "/workbench", 530 + index))
        }

        // ---- 按尺寸决定显示层级
        val showChart: Boolean
        val showTodos: Boolean
        val showSpeed: Boolean
        if (wide) {
            showChart = true
            showTodos = true
            showSpeed = true
            views.setViewVisibility(R.id.wax_todo_footer, if (heightDp >= 312) View.VISIBLE else View.GONE)
        } else {
            showChart = smallShowChart
            showTodos = todoLimit > 0
            showSpeed = heightDp >= 184
            views.setViewVisibility(R.id.wax_chart_wrap, if (showChart) View.VISIBLE else View.GONE)
            views.setViewVisibility(R.id.wax_accel_divider, if (showTodos) View.VISIBLE else View.GONE)
            views.setViewVisibility(R.id.wax_todo_header, if (showTodos) View.VISIBLE else View.GONE)
            if (!showTodos) todoIds.forEach { views.setViewVisibility(it, View.GONE) }
            views.setViewVisibility(R.id.wax_speed_line, if (showSpeed) View.VISIBLE else View.GONE)
        }

        // ---- 图表位图（与 App 同色系的暖米纸风格，不再是深色霓虹风）
        if (showChart) {
            val waveW: Int
            val barsW: Int
            val chartH: Int
            if (wide) {
                val bodyW = widthDp - 20
                val rightW = (bodyW - 8) * (1.08f / 2.0f)
                val avail = rightW - 20
                val gap = 6
                waveW = max(48, ((avail - gap) * (1.1f / 2.0f) * density).toInt())
                barsW = max(44, ((avail - gap) * (0.9f / 2.0f) * density).toInt())
                val bodyH = heightDp - 132
                val innerH = bodyH - 40
                chartH = max(40, (innerH.coerceAtLeast(46) * density).toInt())
            } else {
                val bodyW = widthDp - 16 - 14
                val gap = 6
                waveW = max(36, ((bodyW - gap) * (1.1f / 2.0f) * density).toInt())
                barsW = max(34, ((bodyW - gap) * (0.9f / 2.0f) * density).toInt())
                val accelH = 59 + (if (showSpeed) 13 else 0) +
                    (if (showTodos) 38 + max(0, todoLimit - 1) * 14 else 0)
                val innerH = heightDp - (40 + 16 + 38 + 6 + accelH + 6 + 14 + 12 + 4)
                chartH = max(36, (innerH.coerceAtLeast(40) * density).toInt())
            }
            val frames = intArrayOf(R.id.wax_wave_0, R.id.wax_wave_1, R.id.wax_wave_2)
            frames.forEachIndexed { index, id ->
                views.setImageViewBitmap(id, drawWave(waveW, chartH, index * 1.1f, data.samples, density))
            }
            val barItems = listOf(
                BarItem("待办", data.todoCount, COLOR_GREEN),
                BarItem("审批", data.approvals, COLOR_BLUE),
                BarItem("提醒", data.ding, COLOR_RED),
                BarItem("未读", data.unread, COLOR_SAND),
            )
            views.setImageViewBitmap(R.id.wax_bars, drawBars(barsW, chartH, barItems, density))
        }

        // ---- 点击区域
        views.setOnClickPendingIntent(R.id.wax_root, openApp(context, "/workbench", 501))
        views.setOnClickPendingIntent(R.id.wax_header, openApp(context, "/me", 502))
        views.setOnClickPendingIntent(R.id.wax_accel_btn, quickAction(context, QuickActionActivity.ACTION_TOGGLE_ACCEL, 503))
        views.setOnClickPendingIntent(R.id.wax_accel_node, quickAction(context, QuickActionActivity.ACTION_NEXT_NODE, 504))
        views.setOnClickPendingIntent(R.id.wax_stat_todos, openApp(context, "/workbench", 505))
        views.setOnClickPendingIntent(R.id.wax_stat_approvals, openApp(context, "/approvals", 506))
        views.setOnClickPendingIntent(R.id.wax_stat_ding, openApp(context, "/notifications", 507))
        views.setOnClickPendingIntent(R.id.wax_stat_unread, openApp(context, "/messages", 508))
        views.setOnClickPendingIntent(R.id.wax_chart_wrap, openApp(context, "/accel", 509))
        views.setOnClickPendingIntent(R.id.wax_accel_panel, openApp(context, "/accel", 510))
        views.setOnClickPendingIntent(R.id.wax_todo_header, openApp(context, "/workbench", 512))
        if (wide) {
            views.setOnClickPendingIntent(R.id.wax_todo_footer, openApp(context, "/workbench", 513))
        }
        return views
    }

    // ------------------------------------------------------------------ 流量采样（本机 UID 实时速率）

    private data class TrafficSample(val speedBps: Long, val peakBps: Long, val samples: List<Long>)

    private fun sampleTraffic(context: Context): TrafficSample {
        val p = prefs(context)
        val uid = Process.myUid()
        val rx = runCatching { android.net.TrafficStats.getUidRxBytes(uid) }.getOrDefault(-1L)
        val tx = runCatching { android.net.TrafficStats.getUidTxBytes(uid) }.getOrDefault(-1L)
        val now = SystemClock.elapsedRealtime()
        val lastBytes = p.getLong("bytes", -1L)
        val lastAt = p.getLong("at", 0L)
        val total = if (rx > 0 || tx > 0) max(rx, 0L) + max(tx, 0L) else -1L
        var bps = 0L
        if (total >= 0L && lastBytes >= 0L && total >= lastBytes && now > lastAt) {
            val dt = (now - lastAt).coerceAtLeast(300L)
            bps = ((total - lastBytes) * 1000L / dt).coerceAtLeast(0L)
        }
        if (total >= 0L) {
            p.edit().putLong("bytes", total).putLong("at", now).apply()
        }
        val history = p.getString("samples", "").orEmpty()
            .split(",").mapNotNull { it.trim().toLongOrNull() }.toMutableList()
        history.add(bps)
        while (history.size > 24) history.removeAt(0)
        p.edit().putString("samples", history.joinToString(",")).apply()
        val peak = max(p.getLong("peak", 0L), max(bps, history.maxOrNull() ?: 0L))
        if (peak > 0L) p.edit().putLong("peak", peak).apply()
        return TrafficSample(bps, peak, history)
    }

    private fun fmtBps(v: Long): String {
        if (v <= 0L) return "0 KB/s"
        return when {
            v < 1024L -> "$v B/s"
            v < 1024L * 1024L -> String.format(Locale.US, "%.1f KB/s", v / 1024.0)
            else -> String.format(Locale.US, "%.2f MB/s", v / (1024.0 * 1024.0))
        }
    }

    // ------------------------------------------------------------------ 图表绘制（暖米纸 · 松绿 · 砂金）

    private data class BarItem(val label: String, val value: Int, val color: Int)

    /** 动态折线图：松绿主线 + 砂金面积 + 峰值圆点；3 帧轻微相位起伏形成流动感。 */
    private fun drawWave(w: Int, h: Int, phase: Float, samples: List<Long>, density: Float): Bitmap {
        val bmp = Bitmap.createBitmap(w.coerceAtLeast(1), h.coerceAtLeast(1), Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)

        // 网格：两横两纵，细而克制
        val grid = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0x55D9CEB6.toInt()
            strokeWidth = 1f
        }
        for (i in 1..2) {
            val y = h * i / 3f
            c.drawLine(0f, y, w.toFloat(), y, grid)
        }
        for (i in 1..3) {
            val x = w * i / 4f
            c.drawLine(x, 0f, x, h.toFloat(), grid)
        }

        // 数据序列：真实采样不足时使用柔和的呼吸基线，避免一片空白
        val raw = if (samples.count { it > 0L } >= 3) samples.takeLast(18) else List(18) { 0L }
        val maxV = max(1L, raw.maxOrNull() ?: 0L).toFloat()
        val n = 40
        val pts = ArrayList<Pair<Float, Float>>(n + 1)
        val top = h * 0.10f
        val bottom = h * 0.94f
        for (i in 0..n) {
            val t = i / n.toFloat()
            val fx = t * (raw.size - 1)
            val idx = fx.toInt().coerceIn(0, raw.lastIndex)
            val next = (idx + 1).coerceAtMost(raw.lastIndex)
            val frac = fx - idx
            val value = raw[idx] * (1 - frac) + raw[next] * frac
            val norm = (value / maxV).coerceIn(0f, 1f)
            val idle = 0.44f + 0.16f * sin(t * 6.283f * 1.4f + 0.6f)
            val level = if (raw.any { it > 0L }) (0.30f + 0.62f * norm) else idle
            // 轻微流动起伏：幅度很小，保持图表干净
            val sway = sin(t * 9.0f + phase) * 0.035f + sin(t * 15.0f + phase * 1.8f) * 0.015f
            val yLevel = (level + sway).coerceIn(0.06f, 0.96f)
            val y = bottom - (bottom - top) * yLevel
            pts.add(t * w to y)
        }
        val line = Path()
        val fill = Path()
        pts.forEachIndexed { i, (x, y) ->
            val px = x.coerceIn(0f, w.toFloat())
            if (i == 0) {
                line.moveTo(px, y)
                fill.moveTo(px, y)
            } else {
                val (prevX, prevY) = pts[i - 1]
                val cx = (prevX + px) / 2f
                line.quadTo(prevX, prevY, cx, (prevY + y) / 2f)
                fill.quadTo(prevX, prevY, cx, (prevY + y) / 2f)
            }
        }
        val lastX = pts.last().first
        val lastY = pts.last().second
        line.lineTo(lastX, lastY)
        fill.lineTo(lastX, lastY)

        val fillPath = Path(fill).apply {
            lineTo(lastX, h.toFloat())
            lineTo(pts.first().first, h.toFloat())
            close()
        }
        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, top, 0f, h.toFloat(),
                intArrayOf(0x66C9A45E, 0x14C9A45E, 0x00C9A45E),
                floatArrayOf(0f, 0.55f, 1f),
                Shader.TileMode.CLAMP,
            )
        }
        c.drawPath(fillPath, fillPaint)

        val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = max(1.8f * density, 3f)
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
            color = COLOR_GREEN
        }
        c.drawPath(line, linePaint)

        // 峰值点：砂金圆点 + 纸色描边
        val peak = pts.minByOrNull { it.second }
        if (peak != null) {
            val glow = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x33C9A45E }
            c.drawCircle(peak.first, peak.second, 5.5f * density, glow)
            val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = COLOR_CREAM }
            c.drawCircle(peak.first, peak.second, 3.3f * density, ring)
            val dot = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = COLOR_SAND }
            c.drawCircle(peak.first, peak.second, 2.4f * density, dot)
        }
        return bmp
    }

    /** 事项分布条形图：圆角柱体 + 细轨道 + 数值与标签，暖米纸配色。 */
    private fun drawBars(w: Int, h: Int, items: List<BarItem>, density: Float): Bitmap {
        val bmp = Bitmap.createBitmap(w.coerceAtLeast(1), h.coerceAtLeast(1), Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)

        val labelSize = 7.4f * density
        val topPad = 13f * density
        val bottom = h - labelSize - 3f * density
        val slot = w.toFloat() / items.size
        val barW = (slot * 0.36f).coerceAtMost(14f * density).coerceAtLeast(5f * density)
        val maxValue = max(1, items.maxOfOrNull { it.value } ?: 1)
        val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFECE5D3.toInt() }
        val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textAlign = Paint.Align.CENTER
            textSize = labelSize
            color = 0xFF6F7D74.toInt()
            typeface = Typeface.create("sans-serif", Typeface.NORMAL)
        }
        val valuePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textAlign = Paint.Align.CENTER
            textSize = 9f * density
            color = COLOR_INK2
            typeface = Typeface.create("sans-serif", Typeface.BOLD)
        }
        items.forEachIndexed { index, item ->
            val cx = slot * index + slot / 2f
            val left = cx - barW / 2f
            val right = cx + barW / 2f
            val radius = barW / 2f
            val trackTop = topPad
            c.drawRoundRect(RectF(left, trackTop, right, bottom), radius, radius, trackPaint)
            val ratio = if (items.all { it.value == 0 }) 0.18f else (0.20f + 0.80f * (item.value.toFloat() / maxValue))
            val barTop = (bottom - (bottom - trackTop) * ratio).coerceAtLeast(trackTop)
            val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = item.color }
            c.drawRoundRect(RectF(left, barTop, right, bottom), radius, radius, fill)
            // 柱体顶部柔光
            val hi = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x33FFFFFF }
            c.drawRoundRect(
                RectF(left + barW * 0.22f, barTop + 1.5f * density, right - barW * 0.22f, barTop + 2.8f * density),
                1.2f, 1.2f, hi,
            )
            val valueY = (barTop - 3f * density).coerceAtLeast(labelSize * 0.9f)
            c.drawText(item.value.toString(), cx, valueY, valuePaint)
            c.drawText(item.label, cx, h - 2.5f * density, labelPaint)
        }
        return bmp
    }

    // ------------------------------------------------------------------ PendingIntent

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

    private fun quickAction(context: Context, action: String, requestCode: Int): PendingIntent {
        val intent = Intent(context, QuickActionActivity::class.java).apply {
            this.action = action
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS
        }
        return PendingIntent.getActivity(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }
}
