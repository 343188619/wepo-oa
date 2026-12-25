package org.wepo2021.office.feature.messages

import android.media.AudioAttributes
import android.media.MediaPlayer
import org.wepo2021.office.designsystem.material.WeImageLoader

/**
 * 语音消息气泡内播放：直接播放服务端语音地址，不打开新页面。
 * 同一时间只播一条；播放结束/失败通过回调通知 UI 复位。
 */
object VoicePlayer {

    private var player: MediaPlayer? = null
    private var currentId: String? = null
    private var onDone: ((String) -> Unit)? = null

    fun isPlaying(messageId: String): Boolean = currentId == messageId

    fun toggle(messageId: String, url: String, onDone: (String) -> Unit) {
        if (currentId == messageId) {
            stop()
            return
        }
        stop()
        val resolved = WeImageLoader.resolveUrl(url) ?: run {
            onDone(messageId)
            return
        }
        runCatching {
            val mp = MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build(),
                )
                setDataSource(resolved)
                setOnCompletionListener { stop() }
                setOnErrorListener { _, _, _ ->
                    stop()
                    true
                }
                prepareAsync()
                setOnPreparedListener { start() }
            }
            player = mp
            currentId = messageId
            this.onDone = onDone
        }.onFailure {
            stop()
            onDone(messageId)
        }
    }

    fun stop() {
        val id = currentId
        runCatching { player?.stop() }
        runCatching { player?.release() }
        player = null
        currentId = null
        val callback = onDone
        onDone = null
        if (id != null && callback != null) callback(id)
    }
}
