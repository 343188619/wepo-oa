package org.wepo2021.office.service

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.net.ConnectivityManager
import android.net.Network
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.os.SystemClock
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.wepo2021.office.WepoApplication
import org.wepo2021.office.core.repo.ConnectionState
import org.wepo2021.office.notify.WepoNotifications
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * 常驻前台服务（极致保活）：
 * - 前台服务类型优先 mediaPlayback（配合静音音频循环，系统将其视为正在播放媒体的活跃应用，最不容易被清理），
 *   失败时依次降级 specialUse → dataSync，保证任何机型都能挂上前台通知；
 * - 通知渠道 wope.keepalive.v2（IMPORTANCE_LOW，静音但常驻可见），用户可在通知栏看到「维科办公正在后台运行」；
 * - 服务存活期间持有 PARTIAL_WAKE_LOCK，息屏后 CPU 不休眠，WS 心跳/消息与全球加速隧道持续在线；
 * - 定时守护：AlarmManager 精确闹钟（60 秒）、JobScheduler 持久任务（15 分钟）、WorkManager（15 分钟）、
 *   开机/更新广播、任务列表划掉后 1 秒重新预约，多层兜底互相补偿。
 */
class WepoKeepAliveService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var networkCallback: ConnectivityManager.NetworkCallback? = null
    private var networkPokeJob: kotlinx.coroutines.Job? = null
    private var silentPlayer: MediaPlayer? = null
    private var wakeLock: PowerManager.WakeLock? = null

    private val container get() = (application as? WepoApplication)?.container

    override fun onCreate() {
        super.onCreate()
        running = true
        WepoNotifications.ensureChannels(this)
        acquireWakeLock()
        startAsForeground()
        registerNetworkCallback()
        scope.launch { keepAliveLoop() }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startAsForeground()
        if (container?.session?.token?.value.isNullOrBlank()) {
            stopSelf()
            return START_NOT_STICKY
        }
        KeepAliveAlarm.schedule(this)
        runCatching { KeepAliveJobService.schedule(this) }
        return START_STICKY
    }

    private fun acquireWakeLock() {
        runCatching {
            if (wakeLock?.isHeld == true) return
            val pm = getSystemService(PowerManager::class.java) ?: return
            wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "wepo:keepalive-service").apply {
                setReferenceCounted(false)
                acquire()
            }
        }
    }

    private fun startAsForeground() {
        val notification = WepoNotifications.keepAlive(this)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val attempts: IntArray = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                intArrayOf(
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
                )
            } else {
                intArrayOf(
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
                )
            }
            for (type in attempts) {
                if (type == ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK) startSilentPlayback()
                val ok = runCatching {
                    ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, type)
                    true
                }.getOrDefault(false)
                if (ok) return
            }
            runCatching { startForeground(NOTIFICATION_ID, notification) }
        } else {
            runCatching { startForeground(NOTIFICATION_ID, notification) }
        }
    }

    /** 极低音量循环播放一段静音 WAV：让系统把本进程当作活跃媒体应用，显著降低被厂商 ROM 清理的概率。 */
    private fun startSilentPlayback() {
        if (silentPlayer != null) return
        runCatching {
            val file = ensureSilenceFile()
            val player = MediaPlayer()
            player.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build(),
            )
            player.setDataSource(file.absolutePath)
            player.isLooping = true
            player.setVolume(0f, 0f)
            player.prepare()
            player.start()
            silentPlayer = player
        }
    }

    private fun ensureSilenceFile(): File {
        val file = File(cacheDir, "keepalive_silence.wav")
        if (file.exists() && file.length() > 100L) return file
        val sampleRate = 8000
        val dataSize = sampleRate * 2 // 1 秒 16-bit 单声道静音
        val buf = ByteBuffer.allocate(44 + dataSize).order(ByteOrder.LITTLE_ENDIAN)
        buf.put("RIFF".toByteArray(Charsets.US_ASCII))
        buf.putInt(36 + dataSize)
        buf.put("WAVE".toByteArray(Charsets.US_ASCII))
        buf.put("fmt ".toByteArray(Charsets.US_ASCII))
        buf.putInt(16)
        buf.putShort(1.toShort())
        buf.putShort(1.toShort())
        buf.putInt(sampleRate)
        buf.putInt(sampleRate * 2)
        buf.putShort(2.toShort())
        buf.putShort(16.toShort())
        buf.put("data".toByteArray(Charsets.US_ASCII))
        buf.putInt(dataSize)
        file.writeBytes(buf.array())
        return file
    }

    private fun registerNetworkCallback() {
        val manager = getSystemService(ConnectivityManager::class.java) ?: return
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                // Wi-Fi/蜂窝切换时系统会连续回调，先合并 1.5 秒再决定是否重连
                scheduleNetworkPoke()
            }

            override fun onLost(network: Network) {
                // 网络断开时不要立刻发起重连：此时发起只会失败并叠加退避，
                // 真正恢复由 onAvailable 统一处理，避免「掉线-重连」互相踩踏。
                networkPokeJob?.cancel()
                networkPokeJob = null
            }
        }
        networkCallback = callback
        runCatching { manager.registerDefaultNetworkCallback(callback) }
    }

    /** 网络变化后延迟合并重连：短时间内多次变化只发起一次（RealTimeClient 内部还有 2 秒最小间隔兜底）。 */
    private fun scheduleNetworkPoke() {
        networkPokeJob?.cancel()
        networkPokeJob = scope.launch {
            delay(1_500L)
            container?.realtime?.poke()
        }
    }

    private suspend fun keepAliveLoop() {
        var lastRefreshAt = 0L
        while (scope.isActive) {
            val c = container
            if (c == null || c.session.token.value.isNullOrBlank()) {
                stopSelf()
                return
            }
            val now = SystemClock.elapsedRealtime()
            val offline = c.workspace.connection.value == ConnectionState.Offline
            if (offline) {
                c.realtime.poke()
                // 离线时低频兜底刷新（3 分钟）：整份 bootstrap 体积大，过于频繁会在移动网络/加速隧道里拖垮连接
                if (now - lastRefreshAt > 180_000L) {
                    lastRefreshAt = now
                    runCatching { c.workspace.refresh() }
                }
            } else if (now - lastRefreshAt > 600_000L) {
                // 在线时完全依赖 WS 增量；仅每 10 分钟低频补拉一次防漏事件
                lastRefreshAt = now
                runCatching { c.workspace.refresh() }
            }
            delay(if (offline) 15_000L else 45_000L)
        }
    }

    /** 任务列表划掉后仍尽量存活：立即预约 1 秒后的定时守护重新拉起，并重新排 JobScheduler。 */
    override fun onTaskRemoved(rootIntent: Intent?) {
        if (!container?.session?.token?.value.isNullOrBlank()) {
            KeepAliveAlarm.schedule(this, delayMs = 1_000L)
            runCatching { KeepAliveJobService.schedule(this) }
        }
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        running = false
        networkCallback?.let { callback ->
            runCatching {
                getSystemService(ConnectivityManager::class.java)?.unregisterNetworkCallback(callback)
            }
        }
        networkCallback = null
        runCatching { silentPlayer?.stop() }
        runCatching { silentPlayer?.release() }
        silentPlayer = null
        runCatching { if (wakeLock?.isHeld == true) wakeLock?.release() }
        wakeLock = null
        scope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        private const val NOTIFICATION_ID = 1001

        @Volatile
        private var running = false

        fun start(context: Context) {
            val app = context.applicationContext
            // 服务已在前台运行时不再重复 startForegroundService：避免每隔一段时间重复 onStartCommand/重发通知
            if (!running) {
                val intent = Intent(app, WepoKeepAliveService::class.java)
                runCatching {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        ContextCompat.startForegroundService(app, intent)
                    } else {
                        app.startService(intent)
                    }
                }
            }
            runCatching { KeepAliveAlarm.schedule(app) }
            // JobScheduler 周期任务只由启动/登录流程统一登记，不在这里反复 schedule（避免覆盖运行中的周期任务）
        }

        fun stop(context: Context) {
            val app = context.applicationContext
            runCatching { app.stopService(Intent(app, WepoKeepAliveService::class.java)) }
            runCatching { KeepAliveAlarm.cancel(app) }
            runCatching { KeepAliveJobService.cancel(app) }
        }
    }
}
