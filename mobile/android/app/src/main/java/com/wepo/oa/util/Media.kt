package com.wepo.oa.util

import android.Manifest
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.media.MediaMetadataRetriever
import android.media.MediaRecorder
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.MediaStore
import android.provider.OpenableColumns
import androidx.core.content.ContextCompat
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import kotlinx.coroutines.suspendCancellableCoroutine
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.coroutines.resume

fun readBytes(context: Context, uri: Uri): ByteArray? = runCatching {
    context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
}.getOrNull()

fun fileNameOf(context: Context, uri: Uri): String {
    runCatching {
        context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (index >= 0) {
                    val name = cursor.getString(index)
                    if (!name.isNullOrBlank()) return name
                }
            }
        }
    }
    return uri.lastPathSegment?.substringAfterLast('/') ?: "文件"
}

fun mimeOf(context: Context, uri: Uri): String {
    return context.contentResolver.getType(uri) ?: "application/octet-stream"
}

fun compressImage(context: Context, uri: Uri, maxDimension: Int = 1600, quality: Int = 86): ByteArray? {
    val raw = readBytes(context, uri) ?: return null
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(raw, 0, raw.size, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return raw
    var sample = 1
    var width = bounds.outWidth
    var height = bounds.outHeight
    while (width / 2 >= maxDimension && height / 2 >= maxDimension) {
        width /= 2
        height /= 2
        sample *= 2
    }
    val bitmap = runCatching {
        BitmapFactory.decodeByteArray(raw, 0, raw.size, BitmapFactory.Options().apply { inSampleSize = sample })
    }.getOrNull() ?: return raw
    val scaled = if (bitmap.width > maxDimension || bitmap.height > maxDimension) {
        val ratio = maxDimension.toFloat() / maxOf(bitmap.width, bitmap.height)
        Bitmap.createScaledBitmap(
            bitmap,
            (bitmap.width * ratio).toInt().coerceAtLeast(1),
            (bitmap.height * ratio).toInt().coerceAtLeast(1),
            true
        )
    } else bitmap
    val output = ByteArrayOutputStream()
    scaled.compress(Bitmap.CompressFormat.JPEG, quality, output)
    if (scaled !== bitmap) scaled.recycle()
    bitmap.recycle()
    return output.toByteArray()
}

class VoiceRecorder(
    private val context: Context,
    private val onFocusLost: () -> Unit = {}
) {
    private var recorder: MediaRecorder? = null
    private var file: File? = null
    private var startAt = 0L
    @Volatile private var elapsed = 0L

    val recording: Boolean get() = recorder != null
    val elapsedMs: Long get() = if (recorder != null) SystemClock.elapsedRealtime() - startAt else elapsed

    private var audioFocus: android.media.AudioFocusRequest? = null

    private fun requestAudioFocus() {
        val manager = context.getSystemService(Context.AUDIO_SERVICE) as? android.media.AudioManager ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val request = android.media.AudioFocusRequest.Builder(android.media.AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
                .setOnAudioFocusChangeListener { focus ->
                    if (focus == android.media.AudioManager.AUDIOFOCUS_LOSS ||
                        focus == android.media.AudioManager.AUDIOFOCUS_LOSS_TRANSIENT
                    ) {
                        cancel()
                        onFocusLost()
                    }
                }.build()
            audioFocus = request
            manager.requestAudioFocus(request)
        } else {
            @Suppress("DEPRECATION")
            manager.requestAudioFocus(null, android.media.AudioManager.STREAM_MUSIC, android.media.AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
        }
    }

    private fun abandonAudioFocus() {
        val manager = context.getSystemService(Context.AUDIO_SERVICE) as? android.media.AudioManager ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            audioFocus?.let { manager.abandonAudioFocusRequest(it) }
            audioFocus = null
        } else {
            @Suppress("DEPRECATION")
            manager.abandonAudioFocus(null)
        }
    }

    fun start(): Boolean {
        if (recorder != null) return false
        val target = File(context.cacheDir, "voice_${System.currentTimeMillis()}.m4a")
        @Suppress("DEPRECATION")
        var instance: MediaRecorder? = null
        return try {
            instance = MediaRecorder()
            instance.setAudioSource(MediaRecorder.AudioSource.MIC)
            instance.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            instance.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            instance.setAudioEncodingBitRate(64_000)
            instance.setAudioSamplingRate(44_100)
            instance.setOutputFile(target.absolutePath)
            instance.prepare()
            instance.start()
            recorder = instance
            file = target
            startAt = SystemClock.elapsedRealtime()
            elapsed = 0L
            requestAudioFocus()
            true
        } catch (e: Exception) {
            runCatching { instance?.release() }
            recorder = null
            target.delete()
            abandonAudioFocus()
            false
        }
    }

    fun stop(): Pair<File, Int>? {
        val instance = recorder ?: return null
        val target = file
        elapsed = SystemClock.elapsedRealtime() - startAt
        val seconds = ((elapsed + 500) / 1000).toInt().coerceAtLeast(1)
        return try {
            instance.stop()
            instance.release()
            recorder = null
            file = null
            abandonAudioFocus()
            if (target != null && target.exists() && target.length() > 0) {
                target to seconds
            } else {
                target?.delete()
                null
            }
        } catch (e: Exception) {
            runCatching { instance.release() }
            recorder = null
            file = null
            target?.delete()
            abandonAudioFocus()
            null
        }
    }

    fun cancel() {
        val instance = recorder ?: return
        elapsed = SystemClock.elapsedRealtime() - startAt
        runCatching { instance.stop() }
        runCatching { instance.release() }
        recorder = null
        file?.delete()
        file = null
        abandonAudioFocus()
    }
}

fun videoDurationSeconds(context: Context, uri: Uri): Int? {
    val retriever = MediaMetadataRetriever()
    return try {
        retriever.setDataSource(context, uri)
        retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
            ?.toLongOrNull()
            ?.div(1000)
            ?.toInt()
    } catch (_: Exception) {
        null
    } finally {
        runCatching { retriever.release() }
    }
}

fun saveImageToGallery(context: Context, bytes: ByteArray, name: String = "WEPO_${System.currentTimeMillis()}.jpg"): Boolean {
    val mime = if (name.endsWith(".png", ignoreCase = true)) "image/png" else "image/jpeg"
    return saveMedia(context, bytes, name, mime, Environment.DIRECTORY_PICTURES)
}

fun saveVideoToGallery(context: Context, bytes: ByteArray, name: String = "WEPO_${System.currentTimeMillis()}.mp4"): Boolean =
    saveMedia(context, bytes, name, "video/mp4", Environment.DIRECTORY_MOVIES)

private fun saveMedia(context: Context, bytes: ByteArray, name: String, mime: String, folder: String): Boolean {
    return try {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val collection = if (mime.startsWith("video")) {
                MediaStore.Video.Media.EXTERNAL_CONTENT_URI
            } else {
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI
            }
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, name)
                put(MediaStore.MediaColumns.MIME_TYPE, mime)
                put(MediaStore.MediaColumns.RELATIVE_PATH, "$folder/WEPO")
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            val resolver = context.contentResolver
            val uri = resolver.insert(collection, values) ?: return false
            resolver.openOutputStream(uri)?.use { it.write(bytes) } ?: return false
            values.clear()
            values.put(MediaStore.MediaColumns.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
            true
        } else {
            @Suppress("DEPRECATION")
            val dir = File(Environment.getExternalStoragePublicDirectory(folder), "WEPO").apply { mkdirs() }
            val file = File(dir, name)
            file.writeBytes(bytes)
            MediaScannerConnection.scanFile(context, arrayOf(file.absolutePath), arrayOf(mime), null)
            true
        }
    } catch (_: Exception) {
        false
    }
}

fun qrBitmap(content: String, size: Int = 720): Bitmap? = runCatching {
    val matrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, size, size)
    val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    for (x in 0 until size) {
        for (y in 0 until size) {
            bitmap.setPixel(x, y, if (matrix[x, y]) Color.BLACK else Color.WHITE)
        }
    }
    bitmap
}.getOrNull()

suspend fun locate(context: Context): Location? = suspendCancellableCoroutine { continuation ->
    val fine = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION)
    val coarse = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION)
    if (fine != PackageManager.PERMISSION_GRANTED && coarse != PackageManager.PERMISSION_GRANTED) {
        continuation.resume(null)
        return@suspendCancellableCoroutine
    }
    val manager = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
    if (manager == null) {
        continuation.resume(null)
        return@suspendCancellableCoroutine
    }
    val providers = listOf(
        LocationManager.GPS_PROVIDER,
        LocationManager.NETWORK_PROVIDER,
        LocationManager.PASSIVE_PROVIDER
    ).filter { runCatching { manager.isProviderEnabled(it) }.getOrDefault(false) }
    val lastKnown = providers.mapNotNull {
        runCatching { manager.getLastKnownLocation(it) }.getOrNull()
    }.maxByOrNull { it.time }
    if (providers.isEmpty()) {
        continuation.resume(lastKnown)
        return@suspendCancellableCoroutine
    }
    var settled = false
    val listener = object : LocationListener {
        override fun onLocationChanged(location: Location) {
            if (settled) return
            settled = true
            manager.removeUpdates(this)
            continuation.resume(location)
        }

        @Deprecated("Deprecated in Java")
        override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) = Unit
        override fun onProviderEnabled(provider: String) = Unit
        override fun onProviderDisabled(provider: String) = Unit
    }
    runCatching {
        providers.forEach { manager.requestLocationUpdates(it, 0L, 0f, listener, Looper.getMainLooper()) }
    }
    Handler(Looper.getMainLooper()).postDelayed({
        if (!settled) {
            settled = true
            runCatching { manager.removeUpdates(listener) }
            continuation.resume(lastKnown)
        }
    }, 8000)
    continuation.invokeOnCancellation {
        runCatching { manager.removeUpdates(listener) }
    }
}
