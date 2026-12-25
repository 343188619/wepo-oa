package org.wepo2021.office.navigation

import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.PixelFormat
import android.graphics.Rect
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.SystemClock
import android.util.Base64
import android.view.WindowManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import java.io.ByteArrayOutputStream
import java.lang.ref.WeakReference

/**
 * 原生屏幕共享：为 WebView 里不支持 getDisplayMedia 的 Web 会议页提供「共享本机画面」能力。
 * 用 Android MediaProjection 采集屏幕 → VirtualDisplay + ImageReader → JPEG 帧 → 注入网页 Canvas 流，
 * 网页用 canvas.captureStream() 得到 MediaStreamTrack 并通过 WebRTC replaceTrack 发送给参会者。
 */
object ScreenShareBus {
    @Volatile
    var webView: WeakReference<android.webkit.WebView>? = null

    fun prepared(width: Int, height: Int) {
        evaluate("window.__wepoShareReady && window.__wepoShareReady($width,$height)")
    }

    fun frame(base64Jpeg: String) {
        evaluate("window.__wepoShareFrame && window.__wepoShareFrame('$base64Jpeg')")
    }

    fun fail(reason: String) {
        val safe = reason.replace("'", "")
        evaluate("window.__wepoShareFail && window.__wepoShareFail('$safe')")
    }

    fun ended() {
        evaluate("window.__wepoShareStop && window.__wepoShareStop()")
    }

    private fun evaluate(script: String) {
        val view = webView?.get() ?: return
        view.post { runCatching { view.evaluateJavascript(script, null) } }
    }
}

class ScreenShareService : Service() {

    private var mediaProjection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var imageReader: ImageReader? = null
    private var workerThread: HandlerThread? = null
    private var worker: Handler? = null
    private var configured = false

    private var paddedBitmap: Bitmap? = null
    private var outputBitmap: Bitmap? = null
    private var frameWidth = 0
    private var frameHeight = 0
    private var lastFrameAt = 0L
    private val jpegBuffer = ByteArrayOutputStream(64 * 1024)

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        startForegroundCompat()
        if (configured) return START_NOT_STICKY
        val resultCode = intent?.getIntExtra(EXTRA_RESULT_CODE, Activity.RESULT_CANCELED) ?: Activity.RESULT_CANCELED
        val data: Intent? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent?.getParcelableExtra(EXTRA_DATA, Intent::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent?.getParcelableExtra(EXTRA_DATA)
        }
        if (resultCode != Activity.RESULT_OK || data == null) {
            ScreenShareBus.fail("NotAllowedError")
            stopSelf()
            return START_NOT_STICKY
        }
        val manager = getSystemService(MediaProjectionManager::class.java)
        val projection = runCatching { manager?.getMediaProjection(resultCode, data) }.getOrNull()
        if (projection == null) {
            ScreenShareBus.fail("NotReadableError")
            stopSelf()
            return START_NOT_STICKY
        }
        configured = true
        mediaProjection = projection
        val thread = HandlerThread("WepoScreenShare").apply { start() }
        workerThread = thread
        val handler = Handler(thread.looper)
        worker = handler
        projection.registerCallback(object : MediaProjection.Callback() {
            override fun onStop() {
                ScreenShareBus.ended()
                stopSelf()
            }
        }, handler)

        val metrics = resources.displayMetrics
        val fullW = metrics.widthPixels.coerceAtLeast(1)
        val fullH = metrics.heightPixels.coerceAtLeast(1)
        val scale = minOf(1f, 360f / fullW, 800f / fullH)
        val w = ((fullW * scale).toInt() and 0x7FFFFFFE).coerceAtLeast(2)
        val h = ((fullH * scale).toInt() and 0x7FFFFFFE).coerceAtLeast(2)
        frameWidth = w
        frameHeight = h

        val reader = ImageReader.newInstance(w, h, PixelFormat.RGBA_8888, 2)
        imageReader = reader
        reader.setOnImageAvailableListener({ r ->
            val image = runCatching { r.acquireLatestImage() }.getOrNull() ?: return@setOnImageAvailableListener
            try {
                val now = SystemClock.uptimeMillis()
                if (now - lastFrameAt < FRAME_INTERVAL_MS) return@setOnImageAvailableListener
                lastFrameAt = now
                val plane = image.planes[0]
                val buffer = plane.buffer
                val pixelStride = plane.pixelStride
                val rowStride = plane.rowStride
                if (pixelStride <= 0 || rowStride <= 0) return@setOnImageAvailableListener
                // 以 image 实际宽高为准（部分机型 VirtualDisplay 会对齐到 8/16 像素）
                val srcW = image.width
                val srcH = image.height
                val paddedW = rowStride / pixelStride
                if (paddedW < srcW || srcH <= 0) return@setOnImageAvailableListener
                var padded = paddedBitmap
                if (padded == null || padded.width != paddedW || padded.height != srcH) {
                    padded?.recycle()
                    padded = Bitmap.createBitmap(paddedW, srcH, Bitmap.Config.ARGB_8888)
                    paddedBitmap = padded
                }
                buffer.rewind()
                padded.copyPixelsFromBuffer(buffer)
                var output = outputBitmap
                if (output == null || output.width != w || output.height != h) {
                    output?.recycle()
                    output = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                    outputBitmap = output
                }
                Canvas(output).drawBitmap(padded, Rect(0, 0, srcW, srcH), Rect(0, 0, w, h), null)
                jpegBuffer.reset()
                output.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, jpegBuffer)
                if (jpegBuffer.size() > 0) {
                    val b64 = Base64.encodeToString(jpegBuffer.toByteArray(), Base64.NO_WRAP)
                    ScreenShareBus.frame(b64)
                }
            } catch (_: Exception) {
                // 单帧失败忽略，继续下一帧
            } finally {
                runCatching { image.close() }
            }
        }, handler)

        val display = projection.createVirtualDisplay(
            "WepoScreenShare",
            w,
            h,
            metrics.densityDpi,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
            reader.surface,
            null,
            handler,
        )
        virtualDisplay = display
        ScreenShareBus.prepared(w, h)
        return START_NOT_STICKY
    }

    private fun startForegroundCompat() {
        val manager = getSystemService(NotificationManager::class.java)
        if (manager != null && manager.getNotificationChannel(CHANNEL_ID) == null) {
            val channel = NotificationChannel(CHANNEL_ID, "屏幕共享", NotificationManager.IMPORTANCE_LOW).apply {
                description = "视频会议共享屏幕时显示"
                setShowBadge(false)
            }
            manager.createNotificationChannel(channel)
        }
        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_menu_share)
            .setContentTitle("正在共享屏幕")
            .setContentText("视频会议正在共享本机画面")
            .setOngoing(true)
            .setShowWhen(false)
            .setPriority(NotificationCompat.PRIORITY_LOW)
        packageManager.getLaunchIntentForPackage(packageName)?.let { launch ->
            val pending = PendingIntent.getActivity(
                this,
                0,
                launch,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            builder.setContentIntent(pending)
        }
        val notification: Notification = builder.build()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceCompat.startForeground(
                this,
                NOTIF_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION,
            )
        } else {
            startForeground(NOTIF_ID, notification)
        }
    }

    override fun onDestroy() {
        configured = false
        runCatching { virtualDisplay?.release() }
        virtualDisplay = null
        runCatching { imageReader?.close() }
        imageReader = null
        runCatching { mediaProjection?.stop() }
        mediaProjection = null
        runCatching { paddedBitmap?.recycle() }
        runCatching { outputBitmap?.recycle() }
        paddedBitmap = null
        outputBitmap = null
        worker?.removeCallbacksAndMessages(null)
        runCatching { workerThread?.quitSafely() }
        workerThread = null
        ScreenShareBus.ended()
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL_ID = "wepo.screen.share"
        private const val NOTIF_ID = 3101
        private const val EXTRA_RESULT_CODE = "resultCode"
        private const val EXTRA_DATA = "data"
        private const val ACTION_STOP = "org.wepo2021.office.action.STOP_SCREEN_SHARE"
        private const val FRAME_INTERVAL_MS = 110L
        private const val JPEG_QUALITY = 55

        fun start(context: Context, resultCode: Int, data: Intent) {
            val intent = Intent(context, ScreenShareService::class.java).apply {
                putExtra(EXTRA_RESULT_CODE, resultCode)
                putExtra(EXTRA_DATA, data)
            }
            context.startForegroundService(intent)
        }

        fun stop(context: Context) {
            runCatching { context.stopService(Intent(context, ScreenShareService::class.java)) }
        }
    }
}
