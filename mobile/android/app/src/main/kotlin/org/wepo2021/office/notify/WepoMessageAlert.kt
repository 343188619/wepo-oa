package org.wepo2021.office.notify

import android.app.NotificationManager
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.Ringtone
import android.media.RingtoneManager
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager

/**
 * App 在前台时的消息提醒：系统通知只在后台展示，前台由这里补齐提示音与振动，
 * 与后台通知渠道（messages / notice / ding / calls）的听感、触感保持一致。
 * 遵循系统铃声模式与勿扰；DING 属于强提醒，无视静音与勿扰（与闹钟通道语音播报一致）。
 */
object WepoMessageAlert {

    private var activeRingtone: Ringtone? = null

    private fun canAlert(context: Context, bypassDnd: Boolean): Boolean {
        if (bypassDnd) return true
        val am = context.getSystemService(AudioManager::class.java) ?: return true
        if (am.ringerMode == AudioManager.RINGER_MODE_SILENT) return false
        val nm = context.getSystemService(NotificationManager::class.java)
        val filter = nm?.currentInterruptionFilter
        if (filter == NotificationManager.INTERRUPTION_FILTER_NONE ||
            filter == NotificationManager.INTERRUPTION_FILTER_ALARMS
        ) {
            return false
        }
        return true
    }

    private fun ringerNormal(context: Context): Boolean =
        context.getSystemService(AudioManager::class.java)?.ringerMode == AudioManager.RINGER_MODE_NORMAL

    /** 普通消息：短促双振 + 系统默认通知提示音（静音模式下不发声不振动，振动模式仅振动）。 */
    fun message(context: Context) {
        if (!canAlert(context, bypassDnd = false)) return
        vibrate(context, longArrayOf(0, 150, 90, 150))
        if (ringerNormal(context)) playNotificationSound(context)
    }

    /** 业务通知：比普通消息更轻的提示。 */
    fun notice(context: Context) {
        if (!canAlert(context, bypassDnd = false)) return
        vibrate(context, longArrayOf(0, 120, 80, 120))
        if (ringerNormal(context)) playNotificationSound(context)
    }

    /** DING 强提醒：无视静音/勿扰，长振动（语音与闹钟通道由 DingAlertPlayer 负责）。 */
    fun ding(context: Context) {
        vibrate(context, longArrayOf(0, 900, 350, 900, 350, 1400, 300, 900, 350, 900))
    }

    /** 来电提醒：长振动 + 来电铃声（前台来电界面由 IncomingCallHost 循环播放，这里仅兜底后台通知）。 */
    fun call(context: Context) {
        if (!canAlert(context, bypassDnd = false)) return
        vibrate(context, longArrayOf(0, 800, 500, 800, 500, 1200))
    }

    private fun vibrate(context: Context, pattern: LongArray) {
        runCatching {
            val v = vibrator(context) ?: return
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                v.vibrate(VibrationEffect.createWaveform(pattern, -1))
            } else {
                @Suppress("DEPRECATION")
                v.vibrate(pattern, -1)
            }
        }
    }

    private fun vibrator(context: Context): Vibrator? = runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            (context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }
    }.getOrNull()

    private fun playNotificationSound(context: Context) {
        runCatching {
            activeRingtone?.stop()
            val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION) ?: return
            val ringtone = RingtoneManager.getRingtone(context, uri) ?: return
            ringtone.audioAttributes = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_NOTIFICATION)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
            ringtone.play()
            activeRingtone = ringtone
        }
    }
}
