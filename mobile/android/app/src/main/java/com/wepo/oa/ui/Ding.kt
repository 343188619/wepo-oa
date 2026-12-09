package com.wepo.oa.ui

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.os.Build
import android.os.PowerManager
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.wepo.oa.data.Api
import com.wepo.oa.data.AppState
import com.wepo.oa.data.SessionStore
import com.wepo.oa.ui.theme.Danger
import com.wepo.oa.ui.theme.Ink
import com.wepo.oa.ui.theme.Muted
import com.wepo.oa.ui.theme.Panel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest

/** DING 强提醒：在线语音合成、警报最大音量、音频焦点与 WakeLock，播放两遍。 */
object DingSpeech {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var requestJob: Job? = null
    private var progressJob: Job? = null
    private var player: MediaPlayer? = null
    private var generation = 0
    private var lastUnavailableAt = 0L
    private var appContext: Context? = null
    private var audioManager: AudioManager? = null
    private var focusRequest: AudioFocusRequest? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var originalAlarmVolume: Int? = null
    private var audioResourcesActive = false
    private var firstPassCallback: (() -> Unit)? = null
    private var firstPassNotified = false

    private val audioAttributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_ALARM)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
        .build()

    fun speak(
        context: Context,
        text: String,
        onUnavailable: (() -> Unit)? = null,
        onProgress: ((remainingMs: Int, totalMs: Int) -> Unit)? = null,
        onFirstPassCompleted: (() -> Unit)? = null,
        audioPath: String? = null
    ) {
        val app = context.applicationContext
        requestJob?.cancel()
        releasePlaybackResources(restoreVolume = true)
        firstPassCallback = onFirstPassCompleted
        firstPassNotified = false
        appContext = app
        acquireWakeLock(app, 120_000L)
        val token = ++generation
        requestJob = scope.launch {
            try {
                val file = if (!audioPath.isNullOrBlank()) {
                    val audio = Api(SessionStore(app), callTimeoutSeconds = 60).downloadRaw(audioPath)
                    if (audio.size !in 512..12_000_000) throw IllegalStateException("音频长度异常")
                    File(app.cacheDir, "ding-custom-${sha256(audioPath)}.mp3").apply {
                        if (!exists() || length() != audio.size.toLong()) writeBytes(audio)
                    }
                } else {
                    val audio = synthesize(app, text)
                    File(app.cacheDir, "ding-tts-${sha256(text)}.mp3").apply {
                        if (!exists() || length() != audio.size.toLong()) writeBytes(audio)
                    }
                }
                if (token != generation) return@launch
                withContext(Dispatchers.Main.immediate) {
                    if (token == generation) {
                        playTwice(app, file, token, onUnavailable, onProgress, onFirstPassCompleted)
                    }
                }
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                if (token == generation) {
                    onProgress?.invoke(0, 0)
                    markFirstPassCompleted()
                    reportUnavailable(onUnavailable)
                    releasePlaybackResources(restoreVolume = true)
                }
            }
        }
    }

    private fun markFirstPassCompleted() {
        if (firstPassNotified) return
        firstPassNotified = true
        firstPassCallback?.invoke()
    }

    private suspend fun synthesize(context: Context, text: String): ByteArray {
        synchronized(this) { memoryCache[text] }?.let { return it }
        val api = Api(SessionStore(context), callTimeoutSeconds = 40)
        val audio = api.dingSpeech(text)
        if (audio.size !in 512..8_000_000) throw IllegalStateException("语音长度异常")
        synchronized(this) {
            if (memoryCache.size >= 8) memoryCache.clear()
            memoryCache[text] = audio
        }
        return audio
    }

    private val memoryCache = object : LinkedHashMap<String, ByteArray>(8, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, ByteArray>?): Boolean = size > 8
    }

    private fun playTwice(
        context: Context,
        file: File,
        token: Int,
        onUnavailable: (() -> Unit)?,
        onProgress: ((remainingMs: Int, totalMs: Int) -> Unit)?,
        onFirstPassCompleted: (() -> Unit)?
    ) {
        releasePlayerOnly()
        prepareAlarmAudio(context)
        var playCount = 0
        val mp = MediaPlayer()
        player = mp
        try {
            mp.setAudioAttributes(audioAttributes)
            mp.setVolume(1f, 1f)
            mp.setDataSource(file.absolutePath)
            mp.setOnPreparedListener { ready ->
                if (token != generation) {
                    ready.release()
                    return@setOnPreparedListener
                }
                runCatching {
                    ready.start()
                    acquireWakeLock(context, 90_000L)
                    onProgress?.invoke(ready.duration.coerceAtLeast(0), ready.duration.coerceAtLeast(0))
                    startProgressTicker(token, ready, onProgress)
                }.onFailure {
                    if (token == generation) {
                        onProgress?.invoke(0, 0)
                        markFirstPassCompleted()
                        reportUnavailable(onUnavailable)
                    }
                    releasePlaybackResources(restoreVolume = true)
                }
            }
            mp.setOnCompletionListener { completed ->
                playCount += 1
                if (token != generation) return@setOnCompletionListener
                if (playCount == 1) {
                    // 第一遍读完：允许关闭弹窗，但语音继续播放第二遍。
                    progressJob?.cancel()
                    progressJob = null
                    onProgress?.invoke(0, completed.duration.coerceAtLeast(0))
                    markFirstPassCompleted()
                }
                if (playCount < 2) {
                    completed.seekTo(0)
                    completed.start()
                } else {
                    releasePlaybackResources(restoreVolume = true)
                }
            }
            mp.setOnErrorListener { _, _, _ ->
                if (token == generation) {
                    onProgress?.invoke(0, 0)
                    markFirstPassCompleted()
                    reportUnavailable(onUnavailable)
                }
                releasePlaybackResources(restoreVolume = true)
                true
            }
            mp.prepareAsync()
        } catch (_: Exception) {
            onProgress?.invoke(0, 0)
            markFirstPassCompleted()
            releasePlaybackResources(restoreVolume = true)
            reportUnavailable(onUnavailable)
        }
    }

    private fun startProgressTicker(
        token: Int,
        mp: MediaPlayer,
        onProgress: ((remainingMs: Int, totalMs: Int) -> Unit)?
    ) {
        if (onProgress == null) return
        progressJob?.cancel()
        progressJob = scope.launch(Dispatchers.Main.immediate) {
            while (token == generation) {
                val total = runCatching { mp.duration }.getOrDefault(0).coerceAtLeast(0)
                val position = runCatching { mp.currentPosition }.getOrDefault(0).coerceAtLeast(0)
                val remaining = (total - position).coerceAtLeast(0)
                onProgress(remaining, total)
                if (remaining <= 0) break
                kotlinx.coroutines.delay(500)
            }
        }
    }

    private fun prepareAlarmAudio(context: Context) {
        appContext = context.applicationContext
        runCatching {
            val manager = context.getSystemService(AudioManager::class.java) ?: return
            audioManager = manager
            if (!audioResourcesActive) {
                originalAlarmVolume = manager.getStreamVolume(AudioManager.STREAM_ALARM)
                audioResourcesActive = true
            }
            val max = manager.getStreamMaxVolume(AudioManager.STREAM_ALARM)
            if (originalAlarmVolume != null && originalAlarmVolume!! < max) {
                manager.setStreamVolume(AudioManager.STREAM_ALARM, max, 0)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
                    .setAudioAttributes(audioAttributes)
                    .setAcceptsDelayedFocusGain(false)
                    .setWillPauseWhenDucked(false)
                    .setOnAudioFocusChangeListener { change ->
                        if (change == AudioManager.AUDIOFOCUS_LOSS ||
                            change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT
                        ) {
                            stop()
                        }
                    }
                    .build()
                manager.requestAudioFocus(request)
                focusRequest = request
            } else {
                @Suppress("DEPRECATION")
                manager.requestAudioFocus(
                    null,
                    AudioManager.STREAM_ALARM,
                    AudioManager.AUDIOFOCUS_GAIN_TRANSIENT
                )
            }
        }
    }

    private fun acquireWakeLock(context: Context, timeoutMs: Long) {
        runCatching {
            val power = context.getSystemService(PowerManager::class.java) ?: return
            val lock = wakeLock ?: power.newWakeLock(
                PowerManager.PARTIAL_WAKE_LOCK,
                "wepo:ding-speech"
            ).apply { setReferenceCounted(false) }.also { wakeLock = it }
            if (!lock.isHeld) lock.acquire(timeoutMs)
        }
    }

    private fun releasePlayerOnly() {
        progressJob?.cancel()
        progressJob = null
        runCatching { player?.stop() }
        runCatching { player?.release() }
        player = null
    }

    private fun releasePlaybackResources(restoreVolume: Boolean) {
        releasePlayerOnly()
        val context = appContext
        runCatching {
            val manager = audioManager ?: context?.getSystemService(AudioManager::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                focusRequest?.let { manager?.abandonAudioFocusRequest(it) }
            } else {
                @Suppress("DEPRECATION")
                manager?.abandonAudioFocus(null)
            }
            if (restoreVolume && audioResourcesActive) {
                originalAlarmVolume?.let { volume ->
                    manager?.setStreamVolume(AudioManager.STREAM_ALARM, volume, 0)
                }
            }
        }
        focusRequest = null
        originalAlarmVolume = null
        audioResourcesActive = false
        runCatching {
            if (wakeLock?.isHeld == true) wakeLock?.release()
        }
        wakeLock = null
        appContext = null
        audioManager = null
    }

    private fun reportUnavailable(onUnavailable: (() -> Unit)?) {
        val now = System.currentTimeMillis()
        if (now - lastUnavailableAt < 8000) return
        lastUnavailableAt = now
        scope.launch(Dispatchers.Main.immediate) { onUnavailable?.invoke() }
    }

    fun stop() {
        generation += 1
        requestJob?.cancel()
        requestJob = null
        progressJob?.cancel()
        progressJob = null
        // 系统打断或退出登录时也要解锁弹窗，避免用户被永久困住。
        markFirstPassCompleted()
        releasePlaybackResources(restoreVolume = true)
    }

    fun shutdown() = stop()

    private fun sha256(value: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(value.toByteArray())
        return digest.joinToString("") { "%02x".format(it) }.take(32)
    }
}

@Composable
fun DingAlertLayer(state: AppState) {
    val alert = state.dingAlert ?: return
    val canClose = state.dingCanClose
    val remainingSeconds = state.dingRemainingSeconds
    Dialog(onDismissRequest = { state.dismissDing() }) {
        Column(modifier = Modifier.fillMaxWidth().background(Panel).padding(20.dp)) {
            Text("DING 强提醒", fontSize = 22.sp, fontWeight = FontWeight.Black, color = Danger)
            Spacer(Modifier.height(10.dp))
            Text(
                "${alert.deptName ?: "维科生态协会"} · ${alert.senderName ?: alert.title}",
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                color = Ink
            )
            Spacer(Modifier.height(6.dp))
            Text(alert.body, fontSize = 14.sp, lineHeight = 21.sp, color = Ink)
            Spacer(Modifier.height(16.dp))
            PrimaryButton(
                text = when {
                    canClose -> "我知道了"
                    remainingSeconds > 0 -> "朗读中 ${remainingSeconds}s"
                    else -> "正在准备朗读…"
                },
                enabled = canClose
            ) { state.dismissDing() }
            if (!canClose) {
                Spacer(Modifier.height(6.dp))
                Text(
                    "必须完整听完一遍才能关闭；关闭弹窗后语音仍会继续播放。",
                    fontSize = 11.sp,
                    lineHeight = 16.sp,
                    color = Danger
                )
            }
            Spacer(Modifier.height(8.dp))
            Text(
                "立即查看",
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                color = if (canClose) Muted else Muted.copy(alpha = 0.35f),
                modifier = Modifier.pressClickable(pressScale = 0.97f) {
                    if (!state.dingCanClose) {
                        state.toast("请先听完本遍 DING 提醒")
                        return@pressClickable
                    }
                    val link = alert.link
                    val conversationId = if (link.startsWith("/chat/")) {
                        link.removePrefix("/chat/").trim('/')
                    } else ""
                    state.dismissDing()
                    state.routes.clear()
                    if (conversationId.isNotBlank()) state.push("chat", conversationId)
                    else state.push("notifications")
                }.padding(vertical = 6.dp)
            )
        }
    }
}
