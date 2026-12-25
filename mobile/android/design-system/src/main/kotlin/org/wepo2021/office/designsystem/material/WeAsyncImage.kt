package org.wepo2021.office.designsystem.material

import android.content.Context
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.graphicsLayer
import org.wepo2021.office.designsystem.theme.WeTheme
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * 极简图片加载：带 OA Token、按目标尺寸下采样、内存 LRU + 应用内磁盘缓存。
 * 磁盘缓存以去掉 token 后的 URL 为键：命中且未过期直接读本地，过期后用 ETag/Last-Modified
 * 条件请求校验，只有内容确实变化（200）才重新下载；离线/请求失败时回退旧缓存。
 */
object WeImageLoader {
    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .build()
    }

    /** 按字节计量的内存 LRU（上限为堆内存的 1/8，8~48MB），避免按条数缓存导致大图挤占或频繁抖动。 */
    private val cache: LruCache<String, ImageBitmap> by lazy {
        val maxKb = ((Runtime.getRuntime().maxMemory() / 1024L) / 8L).toInt().coerceIn(8 * 1024, 48 * 1024)
        object : LruCache<String, ImageBitmap>(maxKb) {
            override fun sizeOf(key: String, value: ImageBitmap): Int =
                (value.width.toLong() * value.height.toLong() * 4L / 1024L).toInt().coerceAtLeast(1)
        }
    }
    /** 同一张图并发请求合并：列表/群头像同时加载同一 URL 时只下载解码一次，避免重复 IO 与内存峰值。 */
    private val inFlight = ConcurrentHashMap<String, Deferred<ImageBitmap?>>()
    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val tokenRegex = Regex("([?&])token=[^&]*")

    /** 磁盘缓存有效期：版本化/不可变地址在有效期内不发请求；过期的用条件请求校验。 */
    private const val FRESH_TTL_MS = 7L * 24 * 60 * 60 * 1000
    private const val MAX_DISK_BYTES = 256L * 1024 * 1024

    @Volatile
    private var diskDir: File? = null

    /** 由 app 启动时注入：返回当前 OA Token，用于媒体请求的 ?token= 形式。 */
    var tokenProvider: () -> String? = { null }

    /** 由 app 启动时注入：后端根地址，用来把 /api/users/:id/avatar 这类相对路径补全。 */
    var baseUrlProvider: () -> String = { "" }

    /** 由 app 启动时调用：开启图片磁盘缓存并后台清理超额文件。 */
    fun init(context: Context) {
        val dir = File(context.filesDir, "image-cache")
        runCatching { dir.mkdirs() }
        diskDir = dir
        ioScope.launch { pruneDisk(dir) }
    }

    fun peek(url: String, targetWidthPx: Int = 720): ImageBitmap? = cache.get(cacheKey(url, targetWidthPx))

    suspend fun load(url: String, targetWidthPx: Int = 720): ImageBitmap? {
        if (url.isBlank()) return null
        val key = cacheKey(url, targetWidthPx)
        cache.get(key)?.let { return it }
        val width = bucketWidth(targetWidthPx)
        val deferred = inFlight.computeIfAbsent(key) { k ->
            ioScope.async {
                try {
                    loadInternal(url, width, k)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    null
                }
            }.also { d -> d.invokeOnCompletion { inFlight.remove(k, d) } }
        }
        return deferred.await()
    }

    /** 实际加载：磁盘读写、Base64 解码全部在 IO 线程，图片解码在 Default 线程，绝不在主线程读盘/解码。 */
    private suspend fun loadInternal(url: String, targetWidthPx: Int, key: String): ImageBitmap? {
        cache.get(key)?.let { return it }
        val bytes = if (url.startsWith("data:")) {
            // 自己上传的头像/封面：服务端对本人返回 data URL，这里直接解码，不走网络
            withContext(Dispatchers.IO) { decodeDataUrl(url) } ?: return null
        } else {
            val requestUrl = resolveUrl(url) ?: return null
            withContext(Dispatchers.IO) { loadNetworkBytes(url, requestUrl) } ?: return null
        }
        val bitmap = withContext(Dispatchers.Default) { decodeSampled(bytes, targetWidthPx) } ?: return null
        // 本地新上传的图片可能覆盖同名地址：顺手清掉旧的内存缓存
        if (url.startsWith("data:")) cache.evictAll()
        cache.put(key, bitmap)
        return bitmap
    }

    private suspend fun loadNetworkBytes(url: String, requestUrl: String): ByteArray? {
        val dir = diskDir
        val diskKey = sha1(normalizeUrl(url))
        val meta = if (dir != null) readMeta(dir, diskKey) else null
        val hasFile = dir != null && File(dir, "$diskKey.bin").let { it.exists() && it.length() > 0L }
        if (dir != null && hasFile && meta != null && System.currentTimeMillis() - meta.storedAt < FRESH_TTL_MS) {
            readBytes(File(dir, "$diskKey.bin"))?.let { return it }
        }
        val result = withContext(Dispatchers.IO) {
            fetchWithCache(requestUrl, if (hasFile) meta else null)
        }
        if (result.notModified) {
            readBytes(File(dir!!, "$diskKey.bin"))?.let { return it }
        }
        if (result.ok && result.bytes != null) {
            if (dir != null) writeCache(dir, diskKey, result.bytes!!, result.etag, result.lastModified)
            return result.bytes
        }
        // 网络失败或服务端异常：回退旧缓存，保证离线也能看到头像与图片
        if (hasFile) readBytes(File(dir!!, "$diskKey.bin"))?.let { return it }
        return null
    }

    private data class DiskMeta(val etag: String?, val lastModified: String?, val storedAt: Long)

    private data class FetchResult(
        val bytes: ByteArray? = null,
        val etag: String? = null,
        val lastModified: String? = null,
        val notModified: Boolean = false,
        val ok: Boolean = false,
    )

    private fun readMeta(dir: File, key: String): DiskMeta? {
        val file = File(dir, "$key.meta")
        if (!file.exists()) return null
        return runCatching {
            val lines = file.readLines()
            DiskMeta(
                etag = lines.getOrNull(0)?.takeIf { it.isNotBlank() },
                lastModified = lines.getOrNull(1)?.takeIf { it.isNotBlank() },
                storedAt = lines.getOrNull(2)?.toLongOrNull() ?: 0L,
            )
        }.getOrNull()
    }

    private fun writeCache(dir: File, key: String, bytes: ByteArray, etag: String?, lastModified: String?) {
        runCatching {
            val tmp = File(dir, "$key.bin.tmp")
            tmp.writeBytes(bytes)
            val target = File(dir, "$key.bin")
            if (!tmp.renameTo(target)) {
                target.writeBytes(bytes)
                tmp.delete()
            }
            File(dir, "$key.meta").writeText(
                listOf(etag.orEmpty(), lastModified.orEmpty(), System.currentTimeMillis().toString()).joinToString("\n"),
            )
        }
    }

    private fun readBytes(file: File): ByteArray? = runCatching {
        if (file.exists() && file.length() > 0L) file.readBytes() else null
    }.getOrNull()

    private fun pruneDisk(dir: File) {
        runCatching {
            val files = dir.listFiles()?.filter { it.isFile } ?: return
            val total = files.sumOf { it.length() }
            if (total <= MAX_DISK_BYTES) return
            var remaining = total
            files.sortedBy { it.lastModified() }.forEach { f ->
                if (remaining > MAX_DISK_BYTES * 3 / 4) {
                    remaining -= f.length()
                    f.delete()
                }
            }
        }
    }

    /** 去掉 token 参数后的缓存键：Token 轮换不会导致重复下载。 */
    private fun normalizeUrl(url: String): String {
        if (url.startsWith("data:")) return url
        val cleaned = url.replace(tokenRegex, "$1").trimEnd('&', '?')
        return cleaned.replace("?&", "?").replace("&&", "&")
    }

    /** 目标宽度归档到固定档位，避免同一张头像因尺寸差几像素被重复解码缓存。 */
    private fun bucketWidth(px: Int): Int = when {
        px <= 96 -> 96
        px <= 160 -> 160
        px <= 256 -> 256
        px <= 512 -> 512
        px <= 720 -> 720
        else -> 1080
    }

    private fun cacheKey(url: String, targetWidthPx: Int = 720): String {
        val bucket = bucketWidth(targetWidthPx)
        return if (url.startsWith("data:")) "data:${url.hashCode()}:${url.length}#$bucket" else "${normalizeUrl(url)}#$bucket"
    }

    private fun sha1(text: String): String {
        val digest = MessageDigest.getInstance("SHA-1").digest(text.toByteArray())
        return digest.joinToString("") { "%02x".format(it) }
    }

    private fun decodeDataUrl(url: String): ByteArray? = runCatching {
        val comma = url.indexOf(',')
        if (comma < 0) return@runCatching null
        val meta = url.substring(0, comma).lowercase()
        val payload = url.substring(comma + 1)
        if (meta.contains(";base64")) {
            android.util.Base64.decode(payload, android.util.Base64.DEFAULT)
        } else {
            java.net.URLDecoder.decode(payload, "UTF-8").toByteArray()
        }
    }.getOrNull()

    /** 单个资源失效（头像/封面地址不带版本参数时，更新后主动清掉旧图，下一帧立即拉新内容）。 */
    fun evict(url: String?) {
        val target = url?.takeIf { it.isNotBlank() } ?: return
        if (target.startsWith("data:")) {
            cache.evictAll()
            return
        }
        val key = normalizeUrl(target)
        // 同一 URL 可能按不同目标宽度缓存了多份，全部失效
        cache.snapshot().keys.filter { it == key || it.startsWith("$key#") }.forEach { cache.remove(it) }
        val dir = diskDir ?: return
        val diskKey = sha1(key)
        ioScope.launch {
            runCatching {
                File(dir, "$diskKey.bin").delete()
                File(dir, "$diskKey.meta").delete()
            }
        }
    }

    /** 清除内存与磁盘缓存（设置里的「清除缓存」）。 */
    fun clear() {
        cache.evictAll()
        diskDir?.let { dir ->
            ioScope.launch {
                runCatching { dir.listFiles()?.forEach { it.delete() } }
            }
        }
    }

    /** 系统内存紧张时只清理图片内存缓存，保留磁盘缓存，降低 OOM/渲染异常（绿屏、闪退）风险。 */
    fun trimMemory() {
        runCatching { cache.evictAll() }
    }

    /** 相对路径补全成绝对地址并附带 Token；补不全返回 null，不把异常抛给 UI。语音/文件播放也复用它。 */
    fun resolveUrl(url: String): String? {
        val absolute = when {
            url.startsWith("http://") || url.startsWith("https://") -> url
            url.startsWith("/") -> {
                val base = baseUrlProvider().trimEnd('/')
                if (base.isEmpty()) {
                    android.util.Log.w("WepoImage", "no base url for $url")
                    return null
                } else {
                    base + url
                }
            }
            else -> {
                android.util.Log.w("WepoImage", "unresolvable $url")
                return null
            }
        }
        return withToken(absolute)
    }

    private fun withToken(url: String): String {
        if (url.contains("token=")) return url
        // 仅对 OA 自有域名附带登录 Token；外站图片/链接绝不携带凭据，避免 Token 外泄
        val baseHost = runCatching { android.net.Uri.parse(baseUrlProvider()).host }.getOrNull()
            ?.lowercase()
            ?.takeIf { it.isNotBlank() }
        val targetHost = runCatching { android.net.Uri.parse(url).host }.getOrNull()
            ?.lowercase()
            ?.takeIf { it.isNotBlank() }
        if (baseHost == null || targetHost == null || targetHost != baseHost) return url
        val token = tokenProvider() ?: return url
        return if (url.contains("?")) "$url&token=$token" else "$url?token=$token"
    }

    private suspend fun fetchWithCache(url: String, cached: DiskMeta?): FetchResult {
        return try {
            val builder = Request.Builder().url(url).get()
            cached?.etag?.let { builder.header("If-None-Match", it) }
            cached?.lastModified?.let { builder.header("If-Modified-Since", it) }
            val response = client.newCall(builder.build()).awaitResponse()
            response.use {
                when {
                    it.code == 304 -> FetchResult(notModified = true, ok = true)
                    it.isSuccessful -> FetchResult(
                        bytes = it.body?.bytes(),
                        etag = it.header("ETag"),
                        lastModified = it.header("Last-Modified"),
                        ok = true,
                    )
                    else -> {
                        android.util.Log.w("WepoImage", "HTTP ${it.code}")
                        FetchResult()
                    }
                }
            }
        } catch (e: IOException) {
            android.util.Log.w("WepoImage", "IO ${e.javaClass.simpleName}")
            FetchResult()
        } catch (e: IllegalArgumentException) {
            android.util.Log.w("WepoImage", "bad url ${e.message}")
            FetchResult()
        } catch (e: SecurityException) {
            android.util.Log.w("WepoImage", "security ${e.message}")
            FetchResult()
        }
    }

    private fun decodeSampled(bytes: ByteArray, targetWidthPx: Int): ImageBitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
            android.util.Log.w("WepoImage", "decode bounds invalid bytes=${bytes.size}")
            return null
        }
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= targetWidthPx) sample *= 2
        val options = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = android.graphics.Bitmap.Config.ARGB_8888
        }
        val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
        if (bitmap == null) android.util.Log.w("WepoImage", "decode failed bytes=${bytes.size} w=${bounds.outWidth} h=${bounds.outHeight}")
        return bitmap?.asImageBitmap()
    }

    private suspend fun Call.awaitResponse(): Response = suspendCancellableCoroutine { cont ->
        enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                if (cont.isActive) cont.resumeWithException(e)
            }

            override fun onResponse(call: Call, response: Response) {
                cont.resume(response)
            }
        })
        cont.invokeOnCancellation { cancel() }
    }
}

@Composable
fun WeAsyncImage(
    url: String?,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop,
    fallbackColor: Color = Color.Transparent,
    /** 解码目标宽度（px）：头像等小图传小值可显著降低解码耗时与内存占用。 */
    targetWidthPx: Int = 720,
    /** 小头像不做呼吸脉冲动画，避免列表里几十个占位同时逐帧重绘。 */
    animatePlaceholder: Boolean = true,
    /** 图片解码完成后回传真实宽高，供聊天气泡按图片比例自适应尺寸并完整预览。 */
    onIntrinsicSize: ((Int, Int) -> Unit)? = null,
) {
    // 内存缓存命中（列表切页/返回时绝大多数头像与封面都在缓存里）：初始直接显示，不再重播淡入动画
    val cached = remember(url, targetWidthPx) { url?.let { WeImageLoader.peek(it, targetWidthPx) } }
    // Pair(bitmap, loadDone)：加载结束（包括失败）后立即停止占位呼吸动画，
    // 避免失效/离线图片让无限动画常驻，每个可见占位都逐帧失效、抢占帧调度拖慢滚动。
    val state by produceState<Pair<ImageBitmap?, Boolean>>(
        initialValue = cached to (cached != null || url.isNullOrBlank()),
        url,
        targetWidthPx,
    ) {
        if (url.isNullOrBlank()) {
            value = null to true
        } else {
            val loaded = WeImageLoader.load(url, targetWidthPx)
            value = loaded to true
        }
    }
    val colors = WeTheme.colors
    val motion = WeTheme.motion
    val bitmap = state.first
    val loadDone = state.second
    LaunchedEffect(bitmap) {
        bitmap?.let { onIntrinsicSize?.invoke(it.width, it.height) }
    }
    val loading = bitmap == null && !url.isNullOrBlank()
    // 只在真正等待加载时运行动画；加载失败、减少动态效果或图片已就绪时不常驻动画器
    val animatePulse = loading && !loadDone && !motion.reduceMotion && animatePlaceholder
    val pulse: Float = if (animatePulse) {
        val pulseTransition = rememberInfiniteTransition(label = "imagePlaceholder")
        val p by pulseTransition.animateFloat(
            initialValue = 0.32f,
            targetValue = 0.72f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 850),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "imagePlaceholderAlpha",
        )
        p
    } else {
        1f
    }
    // 只有真正异步加载完成的新图才短淡入；缓存命中的图片直接呈现，避免切页时几十个头像同时播放动画
    val reveal = remember(url, targetWidthPx) {
        Animatable(if (cached != null || motion.reduceMotion) 1f else 0f)
    }
    // 淡入结束后移除 graphicsLayer，列表里缓存命中的头像不再各自常驻一个 RenderNode
    var revealDone by remember(url, targetWidthPx) { mutableStateOf(cached != null || motion.reduceMotion) }
    LaunchedEffect(bitmap, url, targetWidthPx) {
        if (bitmap == null) {
            reveal.snapTo(if (motion.reduceMotion || cached != null) 1f else 0f)
            revealDone = cached != null || motion.reduceMotion
        } else if (motion.reduceMotion || cached != null) {
            reveal.snapTo(1f)
            revealDone = true
        } else {
            reveal.animateTo(1f, tween(durationMillis = 200, easing = FastOutSlowInEasing))
            revealDone = true
        }
    }
    Box(modifier.background(fallbackColor), contentAlignment = Alignment.Center) {
        if (bitmap != null) {
            Image(
                bitmap = bitmap,
                contentDescription = contentDescription,
                contentScale = contentScale,
                modifier = if (revealDone) {
                    Modifier.fillMaxSize()
                } else {
                    Modifier
                        .fillMaxSize()
                        .graphicsLayer { alpha = reveal.value }
                },
            )
        } else if (loading) {
            // 图片加载中：呼吸脉冲占位，避免头像/封面/聊天图片出现空白块
            Box(
                Modifier
                    .fillMaxSize()
                    .then(if (animatePulse) Modifier.graphicsLayer { alpha = pulse } else Modifier)
                    .background(colors.surfaceSunken),
            )
        }
    }
}
