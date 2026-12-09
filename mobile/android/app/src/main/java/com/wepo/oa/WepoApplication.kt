package com.wepo.oa

import android.app.Application
import android.graphics.BitmapFactory
import android.graphics.drawable.BitmapDrawable
import android.net.Uri
import android.util.Base64
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.memory.MemoryCache
import coil.decode.DataSource
import coil.fetch.DrawableResult
import coil.fetch.FetchResult
import coil.fetch.Fetcher
import coil.request.Options
import com.follow.clash.common.GlobalState

class WepoApplication : Application(), ImageLoaderFactory {
    val appState by lazy { com.wepo.oa.data.AppState(this) }

    override fun onCreate() {
        super.onCreate()
        GlobalState.init(this)
    }

    override fun newImageLoader(): ImageLoader {
        return ImageLoader.Builder(this)
            .memoryCache {
                MemoryCache.Builder(this)
                    .maxSizePercent(0.20)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(cacheDir.resolve("image_cache"))
                    .maxSizeBytes(256L * 1024 * 1024)
                    .build()
            }
            .respectCacheHeaders(false)
            .components { add(DataImageFetcher.Factory(this@WepoApplication)) }
            .build()
    }
}

/**
 * Coil 2.x 不内置 data URI 解码，头像/封面以 base64 保存时会静默失败。
 * 这里统一把 data:image 类型的 base64 图片解码成 Bitmap，供 AsyncImage 使用。
 */
private class DataImageFetcher(
    private val context: Application,
    private val raw: String
) : Fetcher {
    override suspend fun fetch(): FetchResult {
        val comma = raw.indexOf(',')
        if (comma <= 5) throw IllegalArgumentException("无效的图片数据")
        val meta = raw.substring(5, comma)
        val payload = raw.substring(comma + 1)
        val bytes = if (meta.contains(";base64", ignoreCase = true)) {
            Base64.decode(payload, Base64.DEFAULT)
        } else {
            Uri.decode(payload).toByteArray()
        }
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) throw IllegalArgumentException("图片解码失败")
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= 2048 || bounds.outHeight / (sample * 2) >= 2048) sample *= 2
        val options = BitmapFactory.Options().apply { inSampleSize = sample }
        val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
            ?: throw IllegalArgumentException("图片解码失败")
        return DrawableResult(
            drawable = BitmapDrawable(context.resources, bitmap),
            isSampled = false,
            dataSource = DataSource.MEMORY
        )
    }

    class Factory(private val context: Application) : Fetcher.Factory<Any> {
        override fun create(data: Any, options: Options, imageLoader: ImageLoader): Fetcher? {
            val value = when (data) {
                is String -> data
                is Uri -> data.toString()
                else -> null
            } ?: return null
            if (!value.startsWith("data:image/", ignoreCase = true)) return null
            return DataImageFetcher(context, value)
        }
    }
}
