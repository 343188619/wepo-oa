package com.follow.clash.service

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.net.ConnectivityManager
import android.net.Network
import android.net.VpnService as SystemVpnService
import android.os.Binder
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.getSystemService
import com.follow.clash.common.AccessControlMode
import com.follow.clash.common.GlobalState
import com.follow.clash.core.Core
import com.follow.clash.service.models.VpnOptions
import com.follow.clash.service.models.getIpv4RouteAddress
import com.follow.clash.service.models.getIpv6RouteAddress
import com.follow.clash.service.models.toCIDR
import com.follow.clash.service.models.tunMtu
import com.follow.clash.service.models.tunOptions
import org.wepo2021.office.feature.accel.R
import java.net.InetSocketAddress
import java.util.concurrent.ConcurrentHashMap

class WepoVpnService : SystemVpnService() {
    private val binder = LocalBinder()
    private val tunLock = Any()
    private var tunRunning = false
    private val uidPackageNameMap = ConcurrentHashMap<Int, String>()

    private val connectivity by lazy { getSystemService<ConnectivityManager>() }
    @Volatile private var lastError: String? = null
    private var restartAttempts = 0
    private var networkCallback: ConnectivityManager.NetworkCallback? = null
    private val restartHandler = android.os.Handler(android.os.Looper.getMainLooper())
    private val restartRunnable = Runnable {
        if (tunRunning) return@Runnable
        runCatching {
            lastError = null
            start()
            restartAttempts = 0
        }.onFailure { error ->
            lastError = error.message ?: "VPN 恢复失败"
            updateErrorNotification(lastError!!)
            scheduleRestart()
        }
    }

    /** 默认网络变化后的合并检查：短时间内多次切换只检查一次，避免反复拆建隧道。 */
    private val networkRecoveryHandler = android.os.Handler(android.os.Looper.getMainLooper())
    private val networkRecoveryRunnable = Runnable {
        if (ServiceConfig.vpnOptions == null) return@Runnable
        if (!tunRunning) scheduleRestart()
    }

    inner class LocalBinder : Binder() {
        val service: WepoVpnService get() = this@WepoVpnService
    }

    override fun onBind(intent: Intent): IBinder? =
        if (intent.action == SystemVpnService.SERVICE_INTERFACE) {
            super.onBind(intent)
        } else {
            binder
        }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_MANUAL_RESTART) {
            restartHandler.removeCallbacks(restartRunnable)
            restartRunnable.run()
        } else if (intent == null) {
            // 系统重建：内存配置可能已丢失，无法安全重建 TUN 时明确停止，避免前台服务超时崩溃。
            if (ServiceConfig.vpnOptions == null) {
                lastError = "系统已重建加速服务，请在应用内手动重连"
                stopSelf()
                return START_NOT_STICKY
            }
            runCatching { start() }.onFailure { scheduleRestart() }
        }
        // START_STICKY 仅争取系统重建机会，不承诺所有 ROM 均能恢复。
        return START_STICKY
    }

    override fun onRevoke() {
        lastError = "VPN 授权已被系统或用户撤销，请在应用内重新授权"
        runCatching { updateErrorNotification(lastError!!) }
        stop()
    }

    private fun registerNetworkRecovery() {
        if (networkCallback != null) return
        val manager = connectivity ?: return
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                if (!tunRunning) scheduleRestart()
            }

            override fun onLost(network: Network) {
                // 默认网络切换（Wi-Fi ↔ 蜂窝）时 TUN 本身仍然有效，内核会自动重拨；
                // 这里只在隧道确实没起来时延迟补一次重启，避免每换一次网络就拆建隧道造成加速反复掉线。
                networkRecoveryHandler.removeCallbacks(networkRecoveryRunnable)
                networkRecoveryHandler.postDelayed(networkRecoveryRunnable, 2_500L)
            }
        }
        networkCallback = callback
        runCatching {
            // 只关心系统默认网络的变化；注册「任意可用网络」会在 Wi-Fi/蜂窝并存时收到大量无关回调
            manager.registerDefaultNetworkCallback(callback)
        }
    }

    private fun scheduleRestart() {
        if (ServiceConfig.vpnOptions == null) return
        restartAttempts = (restartAttempts + 1).coerceAtMost(6)
        val delay = minOf(30_000L, 1_000L * (1 shl (restartAttempts - 1)))
        restartHandler.removeCallbacks(restartRunnable)
        restartHandler.postDelayed(restartRunnable, delay)
    }

    fun statusText(): String = when {
        tunRunning -> "已连接"
        lastError != null -> lastError!!
        else -> "未连接"
    }

    fun manualRestart() {
        restartHandler.removeCallbacks(restartRunnable)
        restartRunnable.run()
    }

    fun start() {
        val options = requireNotNull(ServiceConfig.vpnOptions) { "VPN 配置已失效，请重新连接" }
        try {
            registerNetworkRecovery()
            startForeground()
            val fd = with(Builder()) {
                val ipv4 = IPV4_ADDRESS.toCIDR()
                addAddress(ipv4.address, ipv4.prefixLength)
                if (options.routeAddress.isEmpty()) {
                    addRoute(NET_ANY, 0)
                } else {
                    options.getIpv4RouteAddress().forEach { addRoute(it.address, it.prefixLength) }
                }
                if (options.ipv6) {
                    runCatching {
                        val ipv6 = IPV6_ADDRESS.toCIDR()
                        addAddress(ipv6.address, ipv6.prefixLength)
                        if (options.routeAddress.isEmpty()) addRoute(NET_ANY6, 0)
                    }
                }
                addDnsServer(DNS)
                if (options.ipv6) addDnsServer(DNS6)
                setMtu(options.tunMtu)
                setBlocking(false)
                // 不排除本应用：WEPO 内的网页/会议等流量也应经过加速内核。
                setSession("WEPO 全球加速")
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    setMetered(false)
                }
                establish()?.detachFd() ?: error("VPN establishment was rejected by the system")
            }
            synchronized(tunLock) {
                tunRunning = true
                try {
                    check(
                        Core.startTun(
                            fd = fd,
                            protect = { fd -> protect(fd) },
                            resolveUid = this::resolveUid,
                            resolvePackage = this::resolvePackage,
                            stack = options.stack,
                            address = if (options.ipv6) "$IPV4_ADDRESS,$IPV6_ADDRESS" else IPV4_ADDRESS,
                            dns = if (options.dnsHijacking) NET_ANY else if (options.ipv6) "$DNS,$DNS6" else DNS,
                            options = options.tunOptions
                        )
                    ) { "Core rejected the tun file descriptor" }
                } catch (error: Exception) {
                    stopTunLocked()
                    throw error
                }
            }
        } catch (error: Exception) {
            lastError = error.message ?: "VPN 核心启动失败"
            updateErrorNotification(lastError!!)
            stopTun()
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
            scheduleRestart()
            throw error
        }
    }

    private fun resolveUid(protocol: Int, source: InetSocketAddress, target: InetSocketAddress): Int {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return -1
        return connectivity?.getConnectionOwnerUid(protocol, source, target) ?: -1
    }

    private fun resolvePackage(uid: Int): String {
        val cached = uidPackageNameMap[uid]
        if (cached != null) return cached
        val packageName = packageManager
            .getPackagesForUid(uid)
            ?.firstOrNull()
            ?.takeIf { it.isNotEmpty() }
            .orEmpty()
        return uidPackageNameMap.putIfAbsent(uid, packageName) ?: packageName
    }

    private fun startForeground() {
        val manager = getSystemService<NotificationManager>() ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "全球加速", NotificationManager.IMPORTANCE_LOW)
            )
        }
        val launchIntent = packageManager.getLaunchIntentForPackage(packageName)
        val pendingIntent = launchIntent?.let {
            PendingIntent.getActivity(
                this,
                0,
                it,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }
        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_accel)
            .setContentTitle("WEPO 全球加速")
            .setContentText("已连接安全专线，流量正在加速")
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .apply { pendingIntent?.let { setContentIntent(it) } }
            .build()
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
        } else {
            0
        }
        ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, type)
    }

    fun stop() {
        restartHandler.removeCallbacks(restartRunnable)
        networkRecoveryHandler.removeCallbacks(networkRecoveryRunnable)
        networkCallback?.let { runCatching { connectivity?.unregisterNetworkCallback(it) } }
        networkCallback = null
        try {
            cleanup()
        } finally {
            stopSelf()
        }
    }

    private fun cleanup() {
        stopTun()
        runCatching { ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE) }
    }

    private fun stopTun() = synchronized(tunLock) {
        stopTunLocked()
    }

    private fun stopTunLocked() {
        if (tunRunning) {
            runCatching { Core.stopTun() }
            tunRunning = false
        }
    }

    override fun onDestroy() {
        try {
            cleanup()
        } finally {
            super.onDestroy()
        }
    }

    private fun updateErrorNotification(error: String) {
        val manager = getSystemService<NotificationManager>() ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "全球加速", NotificationManager.IMPORTANCE_LOW)
            )
        }
        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_accel)
            .setContentTitle("WEPO 全球加速需要恢复")
            .setContentText(error.take(120))
            .setStyle(NotificationCompat.BigTextStyle().bigText(error))
            .setOngoing(false)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
        runCatching { manager.notify(ERROR_NOTIFICATION_ID, notification) }
    }

    companion object {
        const val ACTION_MANUAL_RESTART = "com.wepo.oa.action.VPN_RESTART"
        private const val ERROR_NOTIFICATION_ID = 4102
        private const val CHANNEL_ID = "wepo_accel"
        private const val NOTIFICATION_ID = 4101
        private const val IPV4_ADDRESS = "198.18.0.1/30"
        private const val IPV6_ADDRESS = "fdfe:dcba:9876::1/126"
        private const val DNS = "198.18.0.2"
        private const val DNS6 = "fdfe:dcba:9876::2"
        private const val NET_ANY = "0.0.0.0"
        private const val NET_ANY6 = "::"
    }
}
