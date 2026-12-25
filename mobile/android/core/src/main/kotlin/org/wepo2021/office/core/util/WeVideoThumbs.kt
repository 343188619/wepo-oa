package org.wepo2021.office.core.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.util.Base64
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream

/**
 * 视频封面（首帧缩略图）工具：
 * - 发送视频时生成小尺寸 JPEG data URL 写进消息 meta.thumb，其他端无需下载整个视频即可显示封面；
 * - 接收端优先读 meta.thumb，其次读本地持久化封面缓存、本地已缓存视频首帧；仍没有时静默下载视频到附件缓存后抽帧并持久化；
 * - 气泡、分享预览与播放器共用同一份封面缓存（filesDir/video-thumbs）。
 */
object WeVideoThumbs {
    private fun cacheDir(context: Context): File = File(context.filesDir, "video-thumbs").apply { mkdirs() }

    private fun keyOf(url: String): String = WeMediaCache.sha1(WeMediaCache.normalizeUrl(url)).take(24)

    fun cachedFile(context: Context, url: String): File? {
        val file = File(cacheDir(context), "${keyOf(url)}.jpg")
        return file.takeIf { it.exists() && it.length() > 0L }
    }

    fun cacheFileFor(context: Context, url: String): File = File(cacheDir(context), "${keyOf(url)}.jpg")

    /** 从 data:image/...;base64 形式的小封面解码。 */
    fun decodeDataUrl(dataUrl: String?): Bitmap? {
        val raw = dataUrl?.takeIf { it.startsWith("data:") } ?: return null
        val comma = raw.indexOf(',')
        if (comma < 0) return null
        return runCatching {
            val meta = raw.substring(0, comma)
            val payload = raw.substring(comma + 1)
            val bytes = if (meta.contains(";base64", true)) {
                Base64.decode(payload, Base64.DEFAULT)
            } else {
                java.net.URLDecoder.decode(payload, "UTF-8").toByteArray()
            }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        }.getOrNull()
    }

    /** 读取本地图片缩略图（限制最大边，避免大图占内存）。 */
    fun decodeFile(file: File, maxSide: Int = 640): Bitmap? {
        if (!file.exists() || file.length() == 0L) return null
        return runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
            var sample = 1
            val side = maxOf(bounds.outWidth, bounds.outHeight)
            while (side / (sample * 2) >= maxSide) sample *= 2
            val opts = BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            BitmapFactory.decodeFile(file.absolutePath, opts)
        }.getOrNull()
    }

    private fun frameFromRetriever(retriever: MediaMetadataRetriever, atUs: Long = 0L): Bitmap? = runCatching {
        retriever.getFrameAtTime(atUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
    }.getOrNull()

    private fun scaleDown(bitmap: Bitmap, maxSide: Int): Bitmap {
        val side = maxOf(bitmap.width, bitmap.height)
        if (side <= maxSide) return bitmap
        val ratio = maxSide.toFloat() / side
        val w = (bitmap.width * ratio).toInt().coerceAtLeast(1)
        val h = (bitmap.height * ratio).toInt().coerceAtLeast(1)
        val scaled = Bitmap.createScaledBitmap(bitmap, w, h, true)
        if (scaled !== bitmap) bitmap.recycle()
        return scaled
    }

    private fun writeJpeg(file: File, bitmap: Bitmap, quality: Int = 80): Boolean = runCatching {
        file.parentFile?.mkdirs()
        val tmp = File(file.parentFile, file.name + ".tmp")
        FileOutputStream(tmp).use { out -> bitmap.compress(Bitmap.CompressFormat.JPEG, quality, out) }
        if (file.exists()) file.delete()
        if (!tmp.renameTo(file)) {
            tmp.copyTo(file, overwrite = true)
            tmp.delete()
        }
        file.exists() && file.length() > 0L
    }.getOrDefault(false)

    /** 从本地视频文件抽首帧，保存到封面缓存并返回 Bitmap。 */
    fun extractFromFile(context: Context, url: String, video: File): Bitmap? {
        if (!video.exists() || video.length() == 0L) return null
        val retriever = MediaMetadataRetriever()
        val frame = runCatching {
            retriever.setDataSource(video.absolutePath)
            frameFromRetriever(retriever, 0L) ?: frameFromRetriever(retriever, 500_000L)
        }.getOrNull() ?: run {
            runCatching { retriever.release() }
            return null
        }
        runCatching { retriever.release() }
        val scaled = scaleDown(frame, 640)
        writeJpeg(cacheFileFor(context, url), scaled, 80)
        return scaled
    }

    /** 发送前从 Uri 生成小封面 data URL（读取失败返回 null，不影响视频发送）。 */
    fun dataUrlFromUri(context: Context, uri: Uri): String? {
        val retriever = MediaMetadataRetriever()
        val frame = runCatching {
            retriever.setDataSource(context, uri)
            frameFromRetriever(retriever, 0L) ?: frameFromRetriever(retriever, 500_000L)
        }.getOrNull() ?: run {
            runCatching { retriever.release() }
            return null
        }
        runCatching { retriever.release() }
        return compactThumb(frame)
    }

    /** 从本地文件抽首帧为 Bitmap（分享预览 / 封面展示用，不写缓存）。 */
    fun frameFromFile(file: File, maxSide: Int = 480): Bitmap? {
        if (!file.exists() || file.length() == 0L) return null
        val retriever = MediaMetadataRetriever()
        val frame = runCatching {
            retriever.setDataSource(file.absolutePath)
            frameFromRetriever(retriever, 0L) ?: frameFromRetriever(retriever, 500_000L)
        }.getOrNull() ?: run {
            runCatching { retriever.release() }
            return null
        }
        runCatching { retriever.release() }
        return scaleDown(frame, maxSide)
    }

    fun durationSecondsFromFile(file: File): Int? {
        if (!file.exists() || file.length() == 0L) return null
        val retriever = MediaMetadataRetriever()
        val ms = runCatching {
            retriever.setDataSource(file.absolutePath)
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
        }.getOrNull()
        runCatching { retriever.release() }
        return ms?.let { (it / 1000L).toInt().coerceAtLeast(1) }
    }

    fun dataUrlFromFile(file: File): String? {
        if (!file.exists() || file.length() == 0L) return null
        val retriever = MediaMetadataRetriever()
        val frame = runCatching {
            retriever.setDataSource(file.absolutePath)
            frameFromRetriever(retriever, 0L) ?: frameFromRetriever(retriever, 500_000L)
        }.getOrNull() ?: run {
            runCatching { retriever.release() }
            return null
        }
        runCatching { retriever.release() }
        return compactThumb(frame)
    }

    private fun bitmapToDataUrl(bitmap: Bitmap, quality: Int = 72): String? = runCatching {
        val out = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.JPEG, quality, out)
        "data:image/jpeg;base64," + Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
    }.getOrNull()

    /**
     * 压缩为可放进消息 meta 的封面 data URL。
     * 服务端限制 meta ≤ 20000 字符（"消息附加信息过大"），base64 封面须控制在 ~13.5K 字符内；
     * 按 320→240→176px、质量 58→46→40 阶梯压缩，取第一个不超限的档位。
     */
    fun compactThumb(frame: Bitmap): String? {
        fun dataUrlOf(side: Int, quality: Int): String? {
            val copy = runCatching { frame.copy(Bitmap.Config.ARGB_8888, false) }.getOrNull() ?: return null
            return bitmapToDataUrl(scaleDown(copy, side), quality)
        }
        dataUrlOf(320, 58)?.let { if (it.length <= 13_500) return it }
        dataUrlOf(240, 46)?.let { if (it.length <= 13_500) return it }
        dataUrlOf(176, 40)?.let { return it }
        return null
    }

    /** 把 meta.thumb 落盘缓存并返回。 */
    fun cacheFromDataUrl(context: Context, url: String, dataUrl: String?): Bitmap? {
        val bitmap = decodeDataUrl(dataUrl) ?: return null
        writeJpeg(cacheFileFor(context, url), bitmap, 78)
        return bitmap
    }

    /**
     * 气泡封面统一入口（在 IO 线程调用）：
     * meta.thumb → 本地封面缓存 → 已缓存视频文件抽帧 → 静默下载视频后抽帧。
     */
    suspend fun loadOrCreate(
        context: Context,
        url: String,
        metaThumb: String?,
        cachedVideoFile: File,
        download: (suspend (File) -> Boolean)? = null,
    ): Bitmap? {
        // 1) 已有本地封面缓存（且没有更新的 meta.thumb 需要覆盖时直接使用）
        val existing = cachedFile(context, url)
        val hasMetaThumb = metaThumb?.startsWith("data:") == true
        if (existing != null && !hasMetaThumb) {
            decodeFile(existing, 640)?.let { return it }
        }
        // 2) 消息自带的封面 data URL
        if (hasMetaThumb) {
            val bitmap = cacheFromDataUrl(context, url, metaThumb)
            if (bitmap != null) return bitmap
        }
        // 3) 本地已经缓存过视频：直接抽帧
        if (cachedVideoFile.exists() && cachedVideoFile.length() > 0L) {
            extractFromFile(context, url, cachedVideoFile)?.let { return it }
        }
        // 4) 静默下载视频到附件缓存后抽帧
        if (download != null) {
            val ok = runCatching { download(cachedVideoFile) }.getOrDefault(false)
            if (ok && cachedVideoFile.exists() && cachedVideoFile.length() > 0L) {
                extractFromFile(context, url, cachedVideoFile)?.let { return it }
            }
        }
        return existing?.let { decodeFile(it, 640) }
    }
}
