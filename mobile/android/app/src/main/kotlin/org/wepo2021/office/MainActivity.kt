package org.wepo2021.office

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import org.wepo2021.office.core.nav.WeDeepLinks
import org.wepo2021.office.core.share.ShareInbox
import org.wepo2021.office.navigation.WepoRoot
import org.wepo2021.office.notify.WepoNotifications

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        // App 画布固定为深绿版画底色：状态栏/导航栏始终使用浅色图标，避免深底深字看不清
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)
        // 强制透明系统栏 + 关闭对比度蒙层 + 内容延展到挖孔/刘海区域，避免状态栏或底部手势条出现黑色区块
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
            window.isStatusBarContrastEnforced = false
            window.isNavigationBarContrastEnforced = false
        }
        @Suppress("DEPRECATION")
        run {
            window.statusBarColor = android.graphics.Color.TRANSPARENT
            window.navigationBarColor = android.graphics.Color.TRANSPARENT
        }
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
            window.attributes = window.attributes.apply {
                layoutInDisplayCutoutMode =
                    android.view.WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
        applyHighRefreshRate()
        // 仅冷启动处理一次 Intent：旋转/深色切换/字体缩放等导致 Activity 重建时，
        // 系统会重新投递原始 Intent，重复消费会把同一个深链页面再压入一次。
        if (savedInstanceState == null) handleIntent(intent)
        val container = (application as WepoApplication).container
        setContent {
            WepoRoot(container)
        }
    }

    /**
     * 强制请求屏幕支持的最高刷新率（平板 120Hz / 144Hz 等）：
     * 很多高刷平板默认只给普通应用 60Hz，需要窗口显式声明 preferredDisplayModeId / preferredRefreshRate；
     * Android 15+ 再用 View.setRequestedFrameRate 声明窗口期望帧率（与 Compose Modifier.preferredFrameRate 呼应），
     * Android 16+ 开启触控期间的高刷提升，避免滑动时被系统降回 60Hz。
     * 在保持最高分辨率的前提下选取刷新率最高的显示模式，避免切到低分辨率高刷模式。
     */
    private fun applyHighRefreshRate() {
        runCatching {
            val currentDisplay = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
                display
            } else {
                @Suppress("DEPRECATION")
                windowManager.defaultDisplay
            } ?: return
            val modes = currentDisplay.supportedModes
            if (modes.isEmpty()) return
            val maxArea = modes.maxOf { it.physicalWidth.toLong() * it.physicalHeight.toLong() }
            val best = modes
                .filter { it.physicalWidth.toLong() * it.physicalHeight.toLong() >= maxArea }
                .maxByOrNull { it.refreshRate }
                ?: modes.maxByOrNull { it.refreshRate }
                ?: return
            window.attributes = window.attributes.apply {
                preferredDisplayModeId = best.modeId
                preferredRefreshRate = best.refreshRate
            }
            if (android.os.Build.VERSION.SDK_INT >= 35) {
                runCatching { window.decorView.setRequestedFrameRate(best.refreshRate) }
            }
            if (android.os.Build.VERSION.SDK_INT >= 36) {
                runCatching { window.setFrameRateBoostOnTouchEnabled(true) }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        // 系统返回前台/解锁后重新声明高刷新模式，避免部分平板在息屏后回落 60Hz
        applyHighRefreshRate()
        // 回到自身界面时立即撤掉应用外悬浮横幅，避免悬浮窗盖在自己应用上触发系统「应用运行在应用上」的提示
        runCatching { org.wepo2021.office.notify.WepoHeadsUp.dismissNow() }
        // 每次进入/回到 App：确保后台保活服务在运行并立即探测实时连接
        runCatching { (application as? WepoApplication)?.onAppForeground() }
    }

    /**
     * - 系统分享（ACTION_SEND / ACTION_SEND_MULTIPLE）：文件/图片/视频/文字进入维科办公的分享收件箱；
     * - 通知与 DING 点击进来时带 /chat/:id 之类的路径，交给导航树跳转。
     */
    private fun handleIntent(intent: Intent?) {
        if (intent == null) return
        if (intent.action == Intent.ACTION_SEND || intent.action == Intent.ACTION_SEND_MULTIPLE) {
            ShareInbox.cleanupOldCache(applicationContext)
            ShareInbox.receive(applicationContext, intent)
            // 标记为已消费，避免 Activity 重建时重复读取同一份分享
            intent.action = Intent.ACTION_MAIN
            intent.removeExtra(Intent.EXTRA_STREAM)
            intent.clipData = null
            return
        }
        // 桌面小组件 / 控制中心磁贴的快捷入口：accel → 打开加速页，accel-start → 打开并自动走开启流程
        val deepLink = intent.getStringExtra("deepLink")?.trim()?.lowercase()
        val shortcutLink = when (deepLink) {
            "accel" -> "/accel"
            "accel-start" -> "/accel-start"
            else -> null
        }
        val link = shortcutLink
            ?: intent.getStringExtra(WepoNotifications.EXTRA_LINK)
            ?: intent.dataString?.takeIf { it.startsWith("/") }
        WeDeepLinks.post(link)
        intent.removeExtra(WepoNotifications.EXTRA_LINK)
        intent.removeExtra("deepLink")
    }
}
