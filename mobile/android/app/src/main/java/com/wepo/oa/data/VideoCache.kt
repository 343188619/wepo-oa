package com.wepo.oa.data

import android.content.Context
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.datasource.okhttp.OkHttpDataSource
import okhttp3.OkHttpClient
import java.io.File

/** 最多 1GB 的视频分片 LRU；只缓存已播放内容，不提供完整离线下载承诺。 */
object VideoCache {
    private const val MAX_BYTES = 1024L * 1024 * 1024
    @Volatile private var cache: SimpleCache? = null

    fun get(context: Context): SimpleCache = cache ?: synchronized(this) {
        cache ?: SimpleCache(
            File(context.applicationContext.cacheDir, "video_cache"),
            LeastRecentlyUsedCacheEvictor(MAX_BYTES),
            StandaloneDatabaseProvider(context.applicationContext)
        ).also { cache = it }
    }

    fun dataSourceFactory(context: Context, client: OkHttpClient, token: String): CacheDataSource.Factory {
        val upstream = OkHttpDataSource.Factory(client)
            .setDefaultRequestProperties(
                if (token.isBlank()) emptyMap() else mapOf("Authorization" to "Bearer $token")
            )
        return CacheDataSource.Factory()
            .setCache(get(context))
            .setUpstreamDataSourceFactory(upstream)
            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
    }

    fun release() {
        synchronized(this) {
            runCatching { cache?.release() }
            cache = null
        }
    }
}
