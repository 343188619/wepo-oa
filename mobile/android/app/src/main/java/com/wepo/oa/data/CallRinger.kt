package com.wepo.oa.data

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.util.Log
import com.wepo.oa.R

/**
 * 来电/会议强提醒与主叫回铃。
 * 来电：循环播放裁剪后的来电铃声，并按音频包络做同步振动；
 * 回铃：主叫进入通话页时循环播放去电铃声，到时自动停止。
 * 为兼容静音/低音量与压缩资源，统一强制铃声可听并申请临时音频焦点。
 */
object CallRinger {
    private var ringPlayer: MediaPlayer? = null
    private var ringbackPlayer: MediaPlayer? = null
    private var vibrator: Vibrator? = null
    private var audioContext: Context? = null
    private var focusRequest: AudioFocusRequest? = null
    private val handler = Handler(Looper.getMainLooper())
    private val ringtoneAttributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_ALARM)
        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
        .build()
    private val stopRingRunnable = Runnable {
        val callback = incomingTimeout
        incomingTimeout = null
        silenceIncoming()
        callback?.invoke()
    }
    private val stopRingbackRunnable = Runnable { stopRingback() }
    private var incomingTimeout: (() -> Unit)? = null

    fun startIncoming(context: Context, timeoutMs: Long = 60_000L, onTimeout: (() -> Unit)? = null) {
        stopRingback()
        incomingTimeout = onTimeout
        prepareAudio(context)
        if (ringPlayer == null) {
            ringPlayer = createPlayer(context, R.raw.wepo_incoming, 1f)?.also {
                runCatching { it.start() }.onFailure { error ->
                    Log.w("WepoCallRinger", "来电铃声启动失败", error)
                }
            }
            startVibration(context)
        }
        handler.removeCallbacks(stopRingRunnable)
        handler.postDelayed(stopRingRunnable, timeoutMs)
    }

    /** 好友申请使用短促双振动，不强行拉满闹钟音量，也不占用持续铃声状态。 */
    fun startFriendRequest(context: Context) {
        runCatching {
            val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                context.getSystemService(VibratorManager::class.java)?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            } ?: return
            if (!vibrator.hasVibrator()) return
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vibrator.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 90, 70, 130), -1))
            } else {
                @Suppress("DEPRECATION")
                vibrator.vibrate(longArrayOf(0, 90, 70, 130), -1)
            }
        }
    }

    fun stopIncoming() {
        incomingTimeout = null
        handler.removeCallbacks(stopRingRunnable)
        silenceIncoming()
    }

    private fun silenceIncoming() {
        runCatching { ringPlayer?.stop() }
        runCatching { ringPlayer?.release() }
        ringPlayer = null
        runCatching { vibrator?.cancel() }
        vibrator = null
        releaseAudioIfIdle()
    }

    fun startRingback(context: Context, timeoutMs: Long = 60_000L) {
        stopIncoming()
        prepareAudio(context)
        if (ringbackPlayer == null) {
            ringbackPlayer = createPlayer(context, R.raw.wepo_ringback, 0.85f)?.also {
                runCatching { it.start() }.onFailure { error ->
                    Log.w("WepoCallRinger", "回铃音启动失败", error)
                }
            }
        }
        handler.removeCallbacks(stopRingbackRunnable)
        handler.postDelayed(stopRingbackRunnable, timeoutMs)
    }

    fun stopRingback() {
        handler.removeCallbacks(stopRingbackRunnable)
        runCatching { ringbackPlayer?.stop() }
        runCatching { ringbackPlayer?.release() }
        ringbackPlayer = null
        releaseAudioIfIdle()
    }

    fun stopAll() {
        stopIncoming()
        stopRingback()
    }

    /** 走闹钟通道并拉满音量，确保静音/低音量时仍能听到来电与回铃。 */
    private fun prepareAudio(context: Context) {
        audioContext = context.applicationContext
        runCatching {
            val manager = context.getSystemService(AudioManager::class.java) ?: return
            val max = manager.getStreamMaxVolume(AudioManager.STREAM_ALARM)
            manager.setStreamVolume(AudioManager.STREAM_ALARM, max, 0)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
                    .setAudioAttributes(ringtoneAttributes)
                    .setAcceptsDelayedFocusGain(false)
                    .setOnAudioFocusChangeListener { }
                    .build()
                manager.requestAudioFocus(request)
                focusRequest = request
            } else {
                @Suppress("DEPRECATION")
                manager.requestAudioFocus(null, AudioManager.STREAM_ALARM, AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
            }
        }.onFailure { error ->
            Log.w("WepoCallRinger", "设置铃声音量失败", error)
        }
    }

    private fun releaseAudioIfIdle() {
        if (ringPlayer != null || ringbackPlayer != null) return
        val context = audioContext ?: return
        audioContext = null
        runCatching {
            val manager = context.getSystemService(AudioManager::class.java) ?: return
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                focusRequest?.let { manager.abandonAudioFocusRequest(it) }
            } else {
                @Suppress("DEPRECATION")
                manager.abandonAudioFocus(null)
            }
            focusRequest = null
        }
    }

    private fun createPlayer(context: Context, resId: Int, volume: Float): MediaPlayer? = runCatching {
        MediaPlayer.create(context, resId)?.apply {
            setAudioAttributes(ringtoneAttributes)
            isLooping = true
            setVolume(volume, volume)
        }
    }.onFailure { error ->
        Log.w("WepoCallRinger", "创建铃声播放器失败 res=$resId", error)
    }.getOrNull()

    private fun startVibration(context: Context) {
        val manager = context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator ?: return
        vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            (context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
                ?: manager
        } else manager
        val v = vibrator ?: return
        if (!v.hasVibrator()) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val timings = LongArray(WEPO_INCOMING_AMPLITUDES.size) { 50L }
            runCatching {
                val effect = if (v.hasAmplitudeControl()) {
                    VibrationEffect.createWaveform(timings, WEPO_INCOMING_AMPLITUDES, 0)
                } else {
                    VibrationEffect.createWaveform(timings, 0)
                }
                v.vibrate(effect)
            }
        } else {
            @Suppress("DEPRECATION")
            runCatching { v.vibrate(LongArray(WEPO_INCOMING_AMPLITUDES.size) { 50L }, 0) }
        }
    }
}

// 由来电铃声前 10 秒的音频包络生成，50ms 一格，振幅 0–150，跟随音乐强弱振动。
private val WEPO_INCOMING_TIMINGS = longArrayOf(0,50,50,50,50,50,50,50,50,50,50,50,50,50,50,50,50,50,50,50,50,50,50,50,50,50,50,50,50,50,50,50,50,50,50,50,50,50,50,50,50,50,50,50,50,50,50,50,50,50,50,50,50,50,50,50,50,50,50,50,50,50,50,50,50,50,50,50,50,50,50,50,50,50,50,50,50,50,50,50,50,50,50,50,50,50,50,50,50,50,50,50,50,50,50,50,50,50,50,50,50,50,50,50,50,50,50,50,50,50,50,50,50,50,50,50,50,50,50,50,50,50,50,50,50,50,50,50,50,50,50,50,50,50,50,50,50,50,50,50,50,50,50,50,50,50,50,50,50,50,50,50,50,50,50,50,50,50,50,50,50,50,50,50,50,50,50,50,50,50,50,50,50,50,50,50,50,50,50,50,50,50,50,50,50,50,50,50,50,50,50,50,50,50,50,50,50,50,50,50,50,50)

private val WEPO_INCOMING_AMPLITUDES = intArrayOf(0,97,96,113,119,121,110,125,115,123,134,119,94,92,94,94,94,97,92,102,100,94,96,99,104,107,104,128,116,108,123,89,120,105,99,100,99,98,99,99,100,97,94,111,104,99,99,104,99,99,99,104,103,100,99,99,95,93,94,92,93,95,94,99,104,112,147,118,148,115,117,104,145,96,116,102,104,100,99,150,124,141,92,104,97,96,94,93,92,92,120,109,131,119,90,103,98,97,102,98,100,102,92,99,95,91,127,122,129,97,94,101,100,100,107,99,98,99,97,97,94,97,95,97,96,94,94,94,92,90,129,114,108,131,97,101,109,110,96,87,87,87,93,90,87,89,90,92,86,90,90,90,86,85,90,88,86,88,92,89,86,81,91,86,89,87,85,85,87,81,86,81,85,83,80,77,79,73,75,73,64,74,71,69,65,65,67,60,55,60,54,49,41,69,86,78,85,83,87,83,84)
