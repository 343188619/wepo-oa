package org.wepo2021.office.navigation

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.Ringtone
import android.media.RingtoneManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import kotlinx.coroutines.flow.MutableStateFlow
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.Executors
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

/**
 * 通话提示音（由代码合成 PCM 并写成 WAV，再用 MediaPlayer 播放，避免 AudioTrack 流式写入在某些机型上静音）：
 * - 来电铃声：大调自然音阶钟琴质感分解旋律（E5→G5→C6 上行，回落 B5→G5→E5→D5→C5），温润高级，循环播放；
 * - 去电回铃音：柔和的 C5→G5 上行双音，低音量短循环；
 * - 接通提示音：E5→A5 明亮上行双音；
 * - 挂断提示音：G5→D5 柔和下行双音。
 * 音量策略：响铃模式且铃声音量可用时走来电铃声通道；静音/振动模式或铃声为 0 时自动改走媒体通道，确保一定能听见主叫/被叫铃声。
 */
object CallTones {
    private const val SAMPLE_RATE = 44_100

    private data class Note(val freq: Float, val startMs: Int, val durMs: Int, val gain: Float = 1f)

    private val mainHandler = Handler(Looper.getMainLooper())
    private val executor = Executors.newSingleThreadExecutor()

    private var incomingPlayer: MediaPlayer? = null
    private var outgoingPlayer: MediaPlayer? = null
    private var incomingFallback: Ringtone? = null
    private var connectedPlayer: MediaPlayer? = null
    private var hangupPlayer: MediaPlayer? = null
    private var incomingGen = 0
    private var outgoingGen = 0

    private fun freq(note: String): Float = when (note) {
        "G4" -> 392.00f
        "A4" -> 440.00f
        "C5" -> 523.25f
        "D5" -> 587.33f
        "E5" -> 659.25f
        "G5" -> 783.99f
        "A5" -> 880.00f
        "B5" -> 987.77f
        "C6" -> 1046.50f
        else -> 440f
    }

    private val incomingNotes: List<Note> by lazy {
        listOf(
            Note(freq("E5"), 0, 520, 0.92f),
            Note(freq("G5"), 280, 560, 0.78f),
            Note(freq("C6"), 560, 820, 0.95f),
            Note(freq("B5"), 1_180, 520, 0.55f),
            Note(freq("G5"), 1_480, 620, 0.68f),
            Note(freq("E5"), 2_060, 640, 0.72f),
            Note(freq("D5"), 2_440, 520, 0.52f),
            Note(freq("C5"), 2_800, 940, 0.66f),
            Note(freq("C5") / 2f, 560, 1_500, 0.28f),
            Note(freq("G4") / 2f, 2_440, 1_400, 0.22f),
        )
    }

    private val outgoingNotes: List<Note> by lazy {
        listOf(
            Note(freq("C5"), 0, 440, 0.62f),
            Note(freq("G5"), 300, 660, 0.54f),
            Note(freq("C5") / 2f, 300, 700, 0.20f),
        )
    }

    private val connectedNotes: List<Note> by lazy {
        listOf(
            Note(freq("E5"), 0, 300, 0.92f),
            Note(freq("A5"), 150, 540, 0.86f),
            Note(freq("A4"), 150, 520, 0.28f),
        )
    }

    private val hangupNotes: List<Note> by lazy {
        listOf(
            Note(freq("G5"), 0, 300, 0.86f),
            Note(freq("D5"), 160, 540, 0.78f),
            Note(freq("G4"), 160, 520, 0.24f),
        )
    }

    private fun synth(totalMs: Int, notes: List<Note>, targetPeak: Float): ShortArray {
        val total = SAMPLE_RATE * totalMs / 1000
        val mix = FloatArray(total)
        val attack = (SAMPLE_RATE * 0.008f).toInt().coerceAtLeast(1)
        for (note in notes) {
            val start = SAMPLE_RATE * note.startMs / 1000
            val dur = (SAMPLE_RATE * note.durMs / 1000).coerceAtLeast(1)
            val decayPerSample = 4.2f / dur
            for (i in 0 until dur) {
                val idx = start + i
                if (idx >= total) break
                val t = i.toFloat() / SAMPLE_RATE
                val attackEnv = if (i < attack) i.toFloat() / attack else 1f
                val decayEnv = exp(-decayPerSample * i)
                val w = 2f * PI.toFloat() * note.freq * t
                val h2 = exp(-5.5f * t)
                val h3 = exp(-9f * t)
                val sample = (sin(w) + 0.38f * h2 * sin(2f * w) + 0.16f * h3 * sin(3f * w)) *
                    attackEnv * decayEnv * note.gain
                mix[idx] += sample
            }
        }
        var peak = 0f
        for (v in mix) {
            val a = if (v < 0f) -v else v
            if (a > peak) peak = a
        }
        val norm = if (peak > 0.001f) targetPeak / peak else 0f
        return ShortArray(total) { i ->
            (mix[i] * norm * 32767f).toInt().coerceIn(-32768, 32767).toShort()
        }
    }

    private fun writeWav(file: File, samples: ShortArray) {
        val dataSize = samples.size * 2
        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray())
            putInt(36 + dataSize)
            put("WAVE".toByteArray())
            put("fmt ".toByteArray())
            putInt(16)
            putShort(1)
            putShort(1)
            putInt(SAMPLE_RATE)
            putInt(SAMPLE_RATE * 2)
            putShort(2)
            putShort(16)
            put("data".toByteArray())
            putInt(dataSize)
        }.array()
        val data = ByteBuffer.allocate(dataSize).order(ByteOrder.LITTLE_ENDIAN)
        samples.forEach { data.putShort(it) }
        val tmp = File(file.parentFile, file.name + ".tmp")
        FileOutputStream(tmp).use { out ->
            out.write(header)
            out.write(data.array())
            out.flush()
        }
        if (!tmp.renameTo(file)) {
            runCatching { file.delete() }
            tmp.renameTo(file)
        }
    }

    private fun ensureWav(
        context: Context,
        name: String,
        totalMs: Int,
        notes: List<Note>,
        targetPeak: Float,
    ): File? = runCatching {
        val file = File(context.cacheDir, "wepo-tone-$name.wav")
        if (file.exists() && file.length() > 44L) return file
        writeWav(file, synth(totalMs, notes, targetPeak))
        file.takeIf { it.exists() && it.length() > 44L }
    }.getOrNull()

    private fun mediaAttributes(usage: Int = AudioAttributes.USAGE_MEDIA): AudioAttributes =
        AudioAttributes.Builder()
            .setUsage(usage)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()

    /**
     * 来电/回铃通道选择：响铃模式且铃声音量 > 0 时使用 USAGE_NOTIFICATION_RINGTONE（跟随铃声设置），
     * 否则回落到 USAGE_MEDIA（媒体音量），避免静音/振动模式或铃声为 0 时完全听不到铃声。
     */
    private fun ringAttributes(context: Context): AudioAttributes {
        val am = runCatching { context.getSystemService(AudioManager::class.java) }.getOrNull()
        val ringVol = runCatching { am?.getStreamVolume(AudioManager.STREAM_RING) ?: 0 }.getOrDefault(0)
        val mode = runCatching { am?.ringerMode ?: AudioManager.RINGER_MODE_NORMAL }.getOrDefault(AudioManager.RINGER_MODE_NORMAL)
        val useRing = mode == AudioManager.RINGER_MODE_NORMAL && ringVol > 0
        return mediaAttributes(if (useRing) AudioAttributes.USAGE_NOTIFICATION_RINGTONE else AudioAttributes.USAGE_MEDIA)
    }

    private fun startLoopPlayer(context: Context, file: File, incoming: Boolean): Boolean {
        var mp: MediaPlayer? = null
        val ok = runCatching {
            mp = MediaPlayer().apply {
                setAudioAttributes(if (incoming) ringAttributes(context) else mediaAttributes())
                setDataSource(file.absolutePath)
                isLooping = true
                setVolume(if (incoming) 1f else 0.85f, if (incoming) 1f else 0.85f)
                prepare()
                start()
            }
            true
        }.getOrDefault(false)
        if (ok && mp != null) {
            if (incoming) incomingPlayer = mp else outgoingPlayer = mp
            return true
        }
        runCatching { mp?.release() }
        return false
    }

    @Synchronized
    fun startIncoming(context: Context) {
        val app = context.applicationContext
        stopIncomingLocked()
        stopOutgoingLocked()
        val gen = ++incomingGen
        executor.execute {
            val file = ensureWav(app, "incoming-v2", 4_600, incomingNotes, 0.88f)
            mainHandler.post {
                if (gen != incomingGen) return@post
                val started = if (file != null) startLoopPlayer(app, file, incoming = true) else false
                if (!started) startFallbackRingtone(app, gen)
            }
        }
    }

    @Synchronized
    fun stopIncoming() {
        stopIncomingLocked()
    }

    private fun stopIncomingLocked() {
        incomingGen += 1
        val p = incomingPlayer
        incomingPlayer = null
        runCatching { p?.stop() }
        runCatching { p?.release() }
        val r = incomingFallback
        incomingFallback = null
        runCatching { r?.stop() }
    }

    private fun startFallbackRingtone(context: Context, gen: Int) {
        runCatching {
            val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
            val ringtone = RingtoneManager.getRingtone(context, uri) ?: return
            ringtone.audioAttributes = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) ringtone.isLooping = true
            ringtone.play()
            if (gen == incomingGen) incomingFallback = ringtone else runCatching { ringtone.stop() }
        }
    }

    @Synchronized
    fun startOutgoingRingback(context: Context) {
        val app = context.applicationContext
        stopOutgoingLocked()
        stopIncomingLocked()
        val gen = ++outgoingGen
        executor.execute {
            val file = ensureWav(app, "outgoing-v2", 2_600, outgoingNotes, 0.62f)
            mainHandler.post {
                if (gen != outgoingGen) return@post
                if (file != null) startLoopPlayer(app, file, incoming = false)
            }
        }
    }

    @Synchronized
    fun stopOutgoingRingback() {
        stopOutgoingLocked()
    }

    private fun stopOutgoingLocked() {
        outgoingGen += 1
        val p = outgoingPlayer
        outgoingPlayer = null
        runCatching { p?.stop() }
        runCatching { p?.release() }
    }

    private fun playOnce(context: Context, file: File, isHangup: Boolean) {
        val mp = runCatching {
            MediaPlayer().apply {
                setAudioAttributes(mediaAttributes())
                setDataSource(file.absolutePath)
                isLooping = false
                setVolume(1f, 1f)
                setOnCompletionListener { p ->
                    runCatching { p.release() }
                    if (isHangup && hangupPlayer === p) hangupPlayer = null
                    if (!isHangup && connectedPlayer === p) connectedPlayer = null
                }
                prepare()
                start()
            }
        }.getOrNull() ?: return
        if (isHangup) {
            runCatching { hangupPlayer?.release() }
            hangupPlayer = mp
        } else {
            runCatching { connectedPlayer?.release() }
            connectedPlayer = mp
        }
    }

    /** 接通提示音（单次）。 */
    fun playConnected(context: Context) {
        val app = context.applicationContext
        executor.execute {
            val file = ensureWav(app, "connected-v2", 760, connectedNotes, 0.82f) ?: return@execute
            mainHandler.post { playOnce(app, file, isHangup = false) }
        }
    }

    /** 挂断 / 拒绝提示音（单次；即使通话页立即关闭也能播完）。 */
    fun playHangup(context: Context) {
        stopOutgoingRingback()
        val app = context.applicationContext
        executor.execute {
            val file = ensureWav(app, "hangup-v2", 760, hangupNotes, 0.78f) ?: return@execute
            mainHandler.post { playOnce(app, file, isHangup = true) }
        }
    }

    @Synchronized
    fun stopAll() {
        stopIncomingLocked()
        stopOutgoingLocked()
        runCatching { connectedPlayer?.release() }
        connectedPlayer = null
        runCatching { hangupPlayer?.release() }
        hangupPlayer = null
    }
}

/**
 * 通话信令中继：仓库层 WS 事件（接听/拒接/挂断/忙线/不在线）先写入这里，
 * 由原生通话页按 callId 精确匹配消费，确保未接通前对方挂断也能立即退出通话页。
 */
object CallSignalRelay {
    var latest by mutableStateOf<org.wepo2021.office.core.repo.AppEvent.CallSignal?>(null)
        private set

    fun post(signal: org.wepo2021.office.core.repo.AppEvent.CallSignal) {
        latest = signal
    }
}
