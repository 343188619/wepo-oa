package org.wepo2021.office.accelwidget

import android.app.Activity
import android.os.Bundle
import android.widget.Toast
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.wepo2021.office.WepoApplication

/**
 * 桌面小卡片一键加速的透明中转页：点击后不进入 App 界面直接连接；
 * 若需要每日宣导/条款/授权，则跳到加速页继续走完整流程。
 */
class QuickActionActivity : Activity() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var job: kotlinx.coroutines.Job? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState != null) {
            finish()
            return
        }
        val action = intent?.action
        if (action != ACTION_TOGGLE_ACCEL && action != ACTION_NEXT_NODE) {
            finish()
            return
        }
        val app = application as? WepoApplication
        job = scope.launch {
            if (action == ACTION_NEXT_NODE) {
                val node = org.wepo2021.office.feature.accel.data.AccelVpn.currentNode.orEmpty()
                val outcome = runCatching { QuickAccel.cycleNode(this@QuickActionActivity) }
                    .getOrElse { QuickAccel.Outcome.OpenApp("accel", it.message) }
                when (outcome) {
                    is QuickAccel.Outcome.Connected -> {
                        val now = org.wepo2021.office.feature.accel.data.AccelVpn.currentNode ?: node
                        Toast.makeText(this@QuickActionActivity, "已切换节点：$now", Toast.LENGTH_SHORT).show()
                    }
                    is QuickAccel.Outcome.OpenApp -> {
                        outcome.reason?.let { Toast.makeText(this@QuickActionActivity, it, Toast.LENGTH_SHORT).show() }
                        QuickAccel.openApp(this@QuickActionActivity, outcome.link)
                    }
                    else -> Unit
                }
                runCatching { app?.let { AccelWidgets.updateAll(it) } }
                runCatching { WepoCardWidgets.updateAll(this@QuickActionActivity) }
                finish()
                return@launch
            }
            val outcome = runCatching { QuickAccel.toggle(this@QuickActionActivity) }
                .getOrElse { QuickAccel.Outcome.OpenApp("accel", it.message) }
            when (outcome) {
                is QuickAccel.Outcome.Connected -> {
                    Toast.makeText(this@QuickActionActivity, "全球加速已开启", Toast.LENGTH_SHORT).show()
                }
                is QuickAccel.Outcome.Disconnected -> {
                    Toast.makeText(this@QuickActionActivity, "全球加速已关闭", Toast.LENGTH_SHORT).show()
                }
                is QuickAccel.Outcome.OpenApp -> {
                    outcome.reason?.let { Toast.makeText(this@QuickActionActivity, it, Toast.LENGTH_SHORT).show() }
                    QuickAccel.openApp(this@QuickActionActivity, outcome.link)
                }
            }
            runCatching { app?.let { AccelWidgets.updateAll(it) } }
            runCatching { WepoCardWidgets.updateAll(this@QuickActionActivity) }
            finish()
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        job?.cancel()
    }

    companion object {
        const val ACTION_TOGGLE_ACCEL = "org.wepo2021.office.action.WIDGET_TOGGLE_ACCEL"
        const val ACTION_NEXT_NODE = "org.wepo2021.office.action.WIDGET_NEXT_NODE"
    }
}
