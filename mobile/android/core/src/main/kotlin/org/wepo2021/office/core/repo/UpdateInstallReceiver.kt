package org.wepo2021.office.core.repo

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build
import android.widget.Toast

/**
 * 系统 PackageInstaller 会话回调接收器：
 * - PENDING_USER_ACTION：拉起系统安装确认界面；
 * - SUCCESS：安装完成；
 * - ABORTED：用户取消，保留文件可再次安装；
 * - 其他失败：提示具体原因，清除本地副本以便重新下载。
 */
class UpdateInstallReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent == null || intent.action != ACTION_INSTALL_STATUS) return
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        val message = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)
        when (status) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                val confirm = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(Intent.EXTRA_INTENT)
                }
                if (confirm != null) {
                    confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    runCatching { context.startActivity(confirm) }.onFailure { error ->
                        Toast.makeText(context, "无法打开系统安装界面：${error.message.orEmpty()}", Toast.LENGTH_LONG).show()
                        UpdateDownloader.active?.onInstallFailed("无法打开系统安装界面")
                    }
                } else {
                    UpdateDownloader.active?.onInstallFailed("系统未返回安装确认界面")
                }
            }
            PackageInstaller.STATUS_SUCCESS -> {
                runCatching { Toast.makeText(context, "安装成功", Toast.LENGTH_SHORT).show() }
            }
            PackageInstaller.STATUS_FAILURE_ABORTED -> {
                UpdateDownloader.active?.onInstallAborted(message)
            }
            else -> {
                val reason = message?.takeIf { it.isNotBlank() } ?: "系统安装器拒绝了该安装包"
                runCatching { Toast.makeText(context, "安装失败：$reason", Toast.LENGTH_LONG).show() }
                UpdateDownloader.active?.onInstallFailed("安装失败：$reason")
            }
        }
    }

    companion object {
        const val ACTION_INSTALL_STATUS = "org.wepo2021.office.action.UPDATE_INSTALL_STATUS"
    }
}
