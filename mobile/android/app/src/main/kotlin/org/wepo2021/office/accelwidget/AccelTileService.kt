package org.wepo2021.office.accelwidget

import android.app.PendingIntent
import android.content.Intent
import android.graphics.drawable.Icon
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import android.widget.Toast
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.wepo2021.office.MainActivity
import org.wepo2021.office.R
import org.wepo2021.office.WepoApplication
import org.wepo2021.office.feature.accel.data.AccelVpn

/**
 * 控制中心「维客办公」磁贴：一键开启/关闭全球加速。
 * - 已登录加速、条款已同意、当天时段已看完每日宣导且系统已授权 VPN 时，点击直接连接，不打开 App；
 * - 未看每日宣导 / 未同意条款 / 未授权 VPN 时，回到 App 的加速页完成对应流程，绝不跳过每日宣导。
 */
class AccelTileService : TileService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    override fun onStartListening() {
        super.onStartListening()
        updateTile()
    }

    override fun onClick() {
        super.onClick()
        val connected = runCatching { AccelVpn.isRunning }.getOrDefault(false)
        if (connected) {
            scope.launch {
                val outcome = runCatching { QuickAccel.toggle(this@AccelTileService) }
                    .getOrElse { QuickAccel.Outcome.OpenApp("accel", it.message) }
                afterOutcome(outcome)
            }
            return
        }
        // 已连接时点击即断开；未连接时先尝试直接连接，需宣导/条款/授权则回 App
        scope.launch {
            val outcome = runCatching { QuickAccel.toggle(this@AccelTileService) }
                .getOrElse { QuickAccel.Outcome.OpenApp("accel", it.message) }
            afterOutcome(outcome)
        }
    }

    private fun afterOutcome(outcome: QuickAccel.Outcome) {
        when (outcome) {
            is QuickAccel.Outcome.Connected -> {
                runCatching { Toast.makeText(this, "全球加速已开启", Toast.LENGTH_SHORT).show() }
                refreshWidgets()
                updateTile()
            }
            is QuickAccel.Outcome.Disconnected -> {
                runCatching { Toast.makeText(this, "全球加速已关闭", Toast.LENGTH_SHORT).show() }
                refreshWidgets()
                updateTile()
            }
            is QuickAccel.Outcome.OpenApp -> {
                outcome.reason?.let { runCatching { Toast.makeText(this, it, Toast.LENGTH_SHORT).show() } }
                openAccelPage(outcome.link)
            }
        }
    }

    private fun refreshWidgets() {
        val app = application as? WepoApplication
        if (app != null) {
            runCatching { AccelWidgets.updateAll(app) }
            runCatching { WepoCardWidgets.updateAll(app) }
        }
        runCatching {
            applicationContext.sendBroadcast(
                Intent("org.wepo2021.office.action.ACCEL_STATE_CHANGED").setPackage(packageName),
            )
        }
    }

    private fun openAccelPage(link: String) {
        val intent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra("deepLink", link)
        }
        if (Build.VERSION.SDK_INT >= 34) {
            val pending = PendingIntent.getActivity(
                this,
                40,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            startActivityAndCollapse(pending)
        } else {
            @Suppress("DEPRECATION")
            startActivityAndCollapse(intent)
        }
    }

    private fun updateTile() {
        val tile = qsTile ?: return
        val connected = runCatching { AccelVpn.isRunning }.getOrDefault(false)
        tile.state = if (connected) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.label = "维科办公"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            tile.subtitle = if (connected) (AccelVpn.currentNode ?: "全球加速已开启") else "一键开启全球加速"
        }
        tile.icon = Icon.createWithResource(this, R.drawable.ic_tile_accel)
        tile.updateTile()
    }
}
