package org.wepo2021.office.core.notify

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.Ringtone
import android.media.RingtoneManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * DING 强提醒语音播报：
 * - 自动把系统闹钟音量调到最大，并以闹钟音频通道播放；
 * - 优先调用服务端 `/api/tts/ding`（返回 MP3）朗读 DING 内容，循环播放直到用户处理；
 * - 服务端未配置/网络失败时回退为系统闹钟铃声循环，保证强提醒仍然有效。
 */
object DingAlertPlayer {

    private const val ORG_NAME = "维科生态协会"
    private const val TTS_LOOPS = 2

    /**
     * DING 语音播报文案：维科生态协会 + 部门 + 职务 + 姓名 + 发来了一条Ding消息，请及时打开内部加密办公系统查看。
     * 部门/职务为空时自动省略，避免播报出现空白停顿。
     */
    fun announcementText(
        senderName: String,
        deptName: String,
        senderTitle: String = "",
        fallbackSpeaker: String = "",
    ): String {
        val dept = deptName.trim()
        val title = senderTitle.trim()
        val name = senderName.trim().ifBlank { fallbackSpeaker.trim() }.ifBlank { "同事" }
        val who = buildString {
            append(ORG_NAME).append("，")
            if (dept.isNotEmpty()) append(dept).append("，")
            if (title.isNotEmpty()) append(title).append("，")
            append(name)
        }
        return "$who，发来了一条Ding消息，请及时打开内部加密办公系统查看"
    }

    var tokenProvider: () -> String? = { null }
    var baseUrlProvider: () -> String = { "" }

    private val mainHandler = Handler(Looper.getMainLooper())
    private val executor = Executors.newSingleThreadExecutor()
    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(25, TimeUnit.SECONDS)
            .build()
    }

    private var activeText: String? = null
    private var generation = 0
    private var mediaPlayer: MediaPlayer? = null
    private var ringtone: Ringtone? = null
    private var audioManager: AudioManager? = null
    private var focusRequest: AudioFocusRequest? = null
    private var appContext: Context? = null

    private val ringLoop = object : Runnable {
        override fun run() {
            if (activeText == null) return
            val context = appContext ?: return
            raiseAlarmVolume(context)
            runCatching {
                ringtone?.stop()
                ringtone?.play()
            }
            mainHandler.postDelayed(this, RING_INTERVAL_MS)
        }
    }

    /** 开始/切换播报某条 DING 文本（同一文本正在播报时不重启，仅重新把闹钟音量拉满）。 */
    fun start(context: Context, text: String) {
        val content = text.trim().ifBlank { "请尽快查看消息" }
        val app = context.applicationContext
        mainHandler.post { startOnMain(app, content) }
    }

    /** 停止播报（用户点击「知道了 / 查看会话」或 DING 页面关闭时调用）。 */
    fun stop() {
        mainHandler.post { stopOnMain() }
    }

    private fun startOnMain(app: Context, text: String) {
        appContext = app
        raiseAlarmVolume(app)
        if (activeText == text && (mediaPlayer != null || ringtone != null || preparing)) {
            requestFocus(app)
            return
        }
        stopOnMain()
        activeText = text
        val gen = ++generation
        requestFocus(app)
        executor.execute {
            val bytes = runCatching { fetchTts(text) }.getOrNull()
            mainHandler.post {
                if (gen != generation || activeText != text) return@post
                preparing = false
                if (bytes != null && bytes.isNotEmpty()) {
                    if (!playTts(app, bytes, gen)) playFallbackRingtone(app)
                } else {
                    playFallbackRingtone(app)
                }
            }
        }
        preparing = true
    }

    @Volatile
    private var preparing = false

    private fun stopOnMain() {
        generation += 1
        activeText = null
        preparing = false
        mainHandler.removeCallbacks(ringLoop)
        runCatching { mediaPlayer?.stop() }
        runCatching { mediaPlayer?.release() }
        mediaPlayer = null
        runCatching { ringtone?.stop() }
        ringtone = null
        abandonFocus()
    }

    private fun raiseAlarmVolume(context: Context) {
        runCatching {
            val am = context.getSystemService(AudioManager::class.java) ?: return
            audioManager = am
            val max = am.getStreamMaxVolume(AudioManager.STREAM_ALARM)
            if (am.getStreamVolume(AudioManager.STREAM_ALARM) < max) {
                am.setStreamVolume(AudioManager.STREAM_ALARM, max, 0)
            }
        }
    }

    private fun requestFocus(context: Context) {
        runCatching {
            val am = context.getSystemService(AudioManager::class.java) ?: return
            abandonFocus()
            val attrs = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ALARM)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .build()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
                    .setAudioAttributes(attrs)
                    .setAcceptsDelayedFocusGain(false)
                    .build()
                focusRequest = request
                am.requestAudioFocus(request)
            } else {
                @Suppress("DEPRECATION")
                am.requestAudioFocus(null, AudioManager.STREAM_ALARM, AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
            }
        }
    }

    private fun abandonFocus() {
        runCatching {
            val am = audioManager ?: return
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                focusRequest?.let { am.abandonAudioFocusRequest(it) }
            } else {
                @Suppress("DEPRECATION")
                am.abandonAudioFocus(null)
            }
            focusRequest = null
        }
    }

    private fun fetchTts(text: String): ByteArray? {
        val base = baseUrlProvider().trimEnd('/')
        if (base.isEmpty()) return null
        val body = buildJsonObject { put("text", text.take(500)) }.toString()
            .toRequestBody("application/json; charset=utf-8".toMediaType())
        val builder = Request.Builder()
            .url("$base/api/tts/ding")
            .post(body)
            .header("Accept", "audio/mpeg")
        tokenProvider()?.takeIf { it.isNotBlank() }?.let { builder.header("Authorization", "Bearer $it") }
        client.newCall(builder.build()).execute().use { response ->
            if (!response.isSuccessful) return null
            val type = response.header("Content-Type").orEmpty()
            if (!type.startsWith("audio/", ignoreCase = true)) return null
            return response.body?.bytes()?.takeIf { it.isNotEmpty() }
        }
    }

    private fun playTts(context: Context, bytes: ByteArray, gen: Int): Boolean = runCatching {
        val file = File(context.cacheDir, "ding-tts.mp3")
        file.writeBytes(bytes)
        raiseAlarmVolume(context)
        val player = MediaPlayer()
        player.setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ALARM)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .build(),
        )
        player.setDataSource(file.absolutePath)
        player.isLooping = false
        player.setVolume(1f, 1f)
        // 播报固定循环两遍：两遍播完即停止语音（全屏提醒与强振动继续等待用户处理）
        var played = 0
        player.setOnCompletionListener { mp ->
            played += 1
            if (gen != generation || activeText == null) {
                runCatching { mp.release() }
                if (mediaPlayer === mp) mediaPlayer = null
                return@setOnCompletionListener
            }
            if (played < TTS_LOOPS) {
                runCatching {
                    mp.seekTo(0)
                    mp.start()
                }
            } else {
                runCatching { mp.release() }
                if (mediaPlayer === mp) mediaPlayer = null
            }
        }
        player.prepare()
        player.start()
        mediaPlayer = player
        true
    }.getOrDefault(false)

    private fun playFallbackRingtone(context: Context) {
        raiseAlarmVolume(context)
        runCatching {
            val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
            ringtone = RingtoneManager.getRingtone(context, uri)?.apply {
                audioAttributes = AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
            }
            mainHandler.post(ringLoop)
        }
    }

    private const val RING_INTERVAL_MS = 4_000L
}
