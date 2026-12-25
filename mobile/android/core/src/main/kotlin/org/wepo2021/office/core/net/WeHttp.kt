package org.wepo2021.office.core.net

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import okhttp3.MediaType
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okio.Buffer
import okio.BufferedSink
import okio.ForwardingSink
import okio.buffer
import org.wepo2021.office.core.BuildConfig
import org.wepo2021.office.core.auth.DeviceName
import org.wepo2021.office.core.auth.SessionStore
import java.io.FileOutputStream
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit

/**
 * 双后端 HTTP 通道。OA 与 GA 是两套 Token，这里分开两个入口，绝不混用。
 */
class WeHttp(
    private val session: SessionStore,
    val oaBaseUrl: String = BuildConfig.OA_BASE,
    val gaBaseUrl: String = BuildConfig.GA_BASE,
    private val appVersion: String = BuildConfig.APP_VERSION,
) {
    val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        // 弱网下图片/视频分片上传及大文件下载耗时较长：放宽读写超时，避免传输中途被本地超时误杀。
        .readTimeout(90, TimeUnit.SECONDS)
        .writeTimeout(120, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    private val jsonMedia = "application/json; charset=utf-8".toMediaType()

    suspend fun oa(
        method: String,
        path: String,
        query: Map<String, String?> = emptyMap(),
        body: JsonElement? = null,
        authorized: Boolean = true,
        onProgress: ((Float) -> Unit)? = null,
    ): JsonElement = withContext(Dispatchers.IO) {
        val url = buildUrl(oaBaseUrl, path, query)
        val builder = Request.Builder().url(url)
        if (authorized) {
            val token = session.token.value
                ?: throw ApiException(ApiErrors.map(401, message = "no session"))
            builder.header("Authorization", "Bearer $token")
        }
        builder.header("X-Device-Name", DeviceName.of())
        builder.header("X-App-Version", appVersion)
        builder.header("X-Device-Platform", "Android")
        builder.header("Accept", "application/json")
        val rawBody = body?.toString()?.toRequestBody(jsonMedia)
        val requestBody = if (rawBody != null && onProgress != null) ProgressRequestBody(rawBody, onProgress) else rawBody
        when (method.uppercase()) {
            "GET" -> builder.get()
            "DELETE" -> if (requestBody != null) builder.delete(requestBody) else builder.delete()
            "PATCH" -> builder.patch(requestBody ?: "{}".toRequestBody(jsonMedia))
            "PUT" -> builder.put(requestBody ?: "{}".toRequestBody(jsonMedia))
            else -> builder.post(requestBody ?: "{}".toRequestBody(jsonMedia))
        }
        val result = execute(builder.build(), "oa")
        onProgress?.invoke(1f)
        result
    }

    /** 上传原始二进制分片（OA 分片上传接口 PUT application/octet-stream）。 */
    suspend fun oaBytes(
        method: String,
        path: String,
        bytes: ByteArray,
        contentType: String = "application/octet-stream",
    ): JsonElement = withContext(Dispatchers.IO) {
        val url = buildUrl(oaBaseUrl, path, emptyMap())
        val token = session.token.value
            ?: throw ApiException(ApiErrors.map(401, message = "no session"))
        val media = contentType.toMediaType()
        val builder = Request.Builder().url(url)
            .header("Authorization", "Bearer $token")
            .header("X-Device-Name", DeviceName.of())
            .header("X-App-Version", appVersion)
            .header("X-Device-Platform", "Android")
            .header("Accept", "application/json")
        val body = bytes.toRequestBody(media)
        when (method.uppercase()) {
            "GET" -> builder.get()
            "DELETE" -> builder.delete()
            "PATCH" -> builder.patch(body)
            "PUT" -> builder.put(body)
            else -> builder.post(body)
        }
        execute(builder.build(), "oa")
    }

    /** 给大请求体（如 base64 上传）包一层写入进度：按约 80ms 节流回调 0f..1f。 */
    private class ProgressRequestBody(
        private val delegate: RequestBody,
        private val onProgress: (Float) -> Unit,
    ) : RequestBody() {
        override fun contentType(): MediaType? = delegate.contentType()

        override fun contentLength(): Long = delegate.contentLength()

        override fun writeTo(sink: BufferedSink) {
            val total = contentLength()
            var written = 0L
            var lastReport = 0L
            val counting = object : ForwardingSink(sink) {
                override fun write(source: Buffer, byteCount: Long) {
                    super.write(source, byteCount)
                    written += byteCount
                    if (total > 0L) {
                        val now = System.currentTimeMillis()
                        if (now - lastReport >= 80L || written >= total) {
                            lastReport = now
                            onProgress((written.toFloat() / total).coerceIn(0f, 1f))
                        }
                    }
                }
            }
            val buffered = counting.buffer()
            delegate.writeTo(buffered)
            buffered.flush()
            if (total > 0L) onProgress(1f)
        }
    }

    /**
     * 下载媒体/附件到本地文件（带 Bearer，供图片、视频、文件预览使用）；onProgress 回传 0f..1f，长度未知时传 -1f。
     * 支持协作式取消：协程被取消时立即 cancel OkHttp Call 解除阻塞读取、清理 .part 临时文件并抛出 CancellationException。
     */
    suspend fun oaDownload(
        pathOrUrl: String,
        destination: java.io.File,
        onProgress: ((Float) -> Unit)? = null,
    ): Boolean = withContext(Dispatchers.IO) {
        val url = if (pathOrUrl.startsWith("http://") || pathOrUrl.startsWith("https://")) {
            pathOrUrl
        } else {
            oaBaseUrl.trimEnd('/') + pathOrUrl
        }
        destination.parentFile?.mkdirs()
        val part = java.io.File(destination.parentFile, destination.name + ".part")
        // 断流自动续传：弱网下大文件常在传输中途断开，这里用 Range 从已下载字节继续，最多分 3 段完成
        for (pass in 0 until 3) {
            if (pass > 0) delay(if (pass == 1) 600L else 1_800L)
            val finished = try {
                downloadRange(url, destination, part, onProgress)
            } catch (e: CancellationException) {
                runCatching { part.delete() }
                throw e
            } catch (e: Exception) {
                if (!isActive) throw CancellationException("download cancelled", e)
                false
            }
            if (finished) return@withContext true
        }
        false
    }

    /** 单段下载：从 `.part` 已有长度续传；服务端不支持 Range 时自动从头重下。 */
    private suspend fun downloadRange(
        url: String,
        destination: java.io.File,
        part: java.io.File,
        onProgress: ((Float) -> Unit)?,
    ): Boolean = withContext(Dispatchers.IO) {
        val existing = if (part.exists()) part.length() else 0L
        val builder = Request.Builder().url(url).get()
        session.token.value?.let { builder.header("Authorization", "Bearer $it") }
        if (existing > 0L) builder.header("Range", "bytes=$existing-")
        val call = client.newCall(builder.build())
        // 监听取消的伴随协程：父协程一被取消就立刻 cancel 底层 OkHttp 调用
        val watcher = launch(start = CoroutineStart.UNDISPATCHED) {
            try {
                awaitCancellation()
            } finally {
                runCatching { call.cancel() }
            }
        }
        try {
            call.execute().use { response ->
                if (!response.isSuccessful) return@withContext false
                val body = response.body ?: return@withContext false
                // 206 表示服务端按 Range 续传；200 说明不支持断点，需要从头覆盖
                val partial = response.code == 206 && existing > 0L
                val offset = if (partial) existing else 0L
                if (!partial) runCatching { part.delete() }
                val total = when {
                    partial -> response.header("Content-Range")
                        ?.substringAfterLast('/')
                        ?.trim()
                        ?.toLongOrNull()
                        ?: -1L
                    else -> body.contentLength()
                }
                var written = offset
                var lastReport = 0L
                try {
                    body.byteStream().use { input ->
                        FileOutputStream(part, partial).use { out ->
                            val buffer = ByteArray(32 * 1024)
                            while (true) {
                                // 每轮读写前检查取消，取消后立即跳出并清理临时文件
                                coroutineContext.ensureActive()
                                val read = input.read(buffer)
                                if (read < 0) break
                                out.write(buffer, 0, read)
                                written += read
                                if (onProgress != null) {
                                    val now = System.currentTimeMillis()
                                    if (now - lastReport >= 80L || (total > 0L && written >= total)) {
                                        lastReport = now
                                        onProgress(if (total > 0L) (written.toFloat() / total).coerceIn(0f, 1f) else -1f)
                                    }
                                }
                            }
                        }
                    }
                    coroutineContext.ensureActive()
                    // 长度不足说明这一段被中断：保留 .part，交给下一次续传
                    if (total > 0L && part.length() < total) return@withContext false
                    if (part.length() == 0L) return@withContext false
                    if (destination.exists()) destination.delete()
                    if (!part.renameTo(destination)) {
                        part.copyTo(destination, overwrite = true)
                        part.delete()
                    }
                    if (onProgress != null) onProgress(1f)
                    true
                } catch (e: Exception) {
                    // 保留已下载部分，下一段用 Range 续传；仅取消时清理临时文件
                    if (!isActive) runCatching { part.delete() }
                    throw e
                }
            }
        } catch (e: CancellationException) {
            runCatching { call.cancel() }
            throw e
        } finally {
            watcher.cancel()
        }
    }

    /** GA 接口：用加速 Token，并带 X-Wepo-* 头。 */
    suspend fun ga(
        method: String,
        path: String,
        accelToken: String,
        query: Map<String, String?> = emptyMap(),
        body: JsonElement? = null,
    ): JsonElement = withContext(Dispatchers.IO) {
        val url = buildUrl(gaBaseUrl, path, query)
        val builder = Request.Builder().url(url)
            .header("Authorization", "Bearer $accelToken")
            .header("X-Wepo-Client", "android")
            .header("X-Wepo-Version", appVersion)
            .header("X-Device-Id", session.deviceId)
            .header("Accept", "application/json")
        val requestBody = body?.toString()?.toRequestBody(jsonMedia)
        when (method.uppercase()) {
            "GET" -> builder.get()
            "DELETE" -> builder.delete()
            "PATCH" -> builder.patch(requestBody ?: "{}".toRequestBody(jsonMedia))
            "PUT" -> builder.put(requestBody ?: "{}".toRequestBody(jsonMedia))
            else -> builder.post(requestBody ?: "{}".toRequestBody(jsonMedia))
        }
        execute(builder.build(), "ga")
    }

    /** 更新检查：GA 的 /api/app/version 是扁平对象，且不需要登录。 */
    suspend fun publicJson(url: String): JsonElement = withContext(Dispatchers.IO) {
        val request = Request.Builder().url(url)
            .header("Accept", "application/json")
            .header("X-Wepo-Client", "android")
            .header("X-Wepo-Version", appVersion)
            .header("X-Device-Id", session.deviceId)
            .get()
            .build()
        execute(request, "ga")
    }

    /** 公开 JSON（不套 GA 包装、不要求登录）：用于热更新远程配置的调试/备用源。 */
    suspend fun publicJsonPlain(url: String): JsonElement = withContext(Dispatchers.IO) {
        val request = Request.Builder().url(url)
            .header("Accept", "application/json")
            .header("X-Wepo-Client", "android")
            .header("X-Wepo-Version", appVersion)
            .header("X-Device-Id", session.deviceId)
            .get()
            .build()
        val response: Response = try {
            client.newCall(request).execute()
        } catch (e: SocketTimeoutException) {
            throw ApiException(ApiErrors.timeout)
        } catch (e: UnknownHostException) {
            throw ApiException(ApiErrors.network)
        } catch (e: IOException) {
            throw ApiException(ApiErrors.network)
        }
        response.use { res ->
            val raw = res.body?.string().orEmpty()
            if (!res.isSuccessful) {
                throw ApiException(ApiErrors.map(res.code, message = raw.take(300)))
            }
            if (raw.isBlank()) JsonObject(emptyMap())
            else runCatching { WeJson.parseToJsonElement(raw) }.getOrDefault(JsonObject(emptyMap()))
        }
    }

    suspend fun publicText(url: String, accelToken: String? = null): String = withContext(Dispatchers.IO) {
        val builder = Request.Builder().url(url).get()
        if (accelToken != null) builder.header("Authorization", "Bearer $accelToken")
        try {
            client.newCall(builder.build()).execute().use { response ->
                if (!response.isSuccessful) {
                    throw ApiException(
                        ApiErrors.map(
                            response.code,
                            message = response.body?.string()?.take(300),
                        ),
                    )
                }
                response.body?.string().orEmpty()
            }
        } catch (e: SocketTimeoutException) {
            throw ApiException(ApiErrors.timeout)
        } catch (e: UnknownHostException) {
            throw ApiException(ApiErrors.network)
        } catch (e: IOException) {
            throw ApiException(ApiErrors.network)
        }
    }

    private fun execute(request: Request, backend: String): JsonElement {
        val response: Response = try {
            client.newCall(request).execute()
        } catch (e: SocketTimeoutException) {
            throw ApiException(ApiErrors.timeout)
        } catch (e: UnknownHostException) {
            throw ApiException(ApiErrors.network)
        } catch (e: IOException) {
            throw ApiException(ApiErrors.network)
        }
        response.use { res ->
            val raw = res.body?.string().orEmpty()
            if (res.isSuccessful) {
                if (raw.isBlank()) return JsonObject(emptyMap())
                val parsed = runCatching { WeJson.parseToJsonElement(raw) }.getOrNull()
                    ?: return JsonPrimitive(raw)
                // GA 统一包装：{code, success, message, data}
                if (backend == "ga") {
                    val obj = parsed as? JsonObject
                    val success = obj?.bool("success")
                    val code = obj?.int("code")
                    if (obj != null && (success == false || (code != null && code != 0))) {
                        throw ApiException(
                            ApiErrors.map(
                                if (code != null && code in 100..599) code else res.code,
                                code = obj.str("code"),
                                message = obj.str("message", "error"),
                            ),
                        )
                    }
                    return obj?.get("data") ?: JsonNull
                }
                return parsed
            }
            val obj = runCatching { WeJson.parseToJsonElement(raw) as? JsonObject }.getOrNull()
            val error = ApiErrors.map(
                httpStatus = res.code,
                code = obj?.str("code") ?: (obj?.get("code") as? JsonPrimitive)?.content,
                message = obj?.str("error", "message"),
                retryAfterSeconds = res.header("Retry-After")?.toIntOrNull(),
            )
            if (error.kind == ApiErrorKind.Unauthorized && backend == "oa") {
                session.clear()
            }
            throw ApiException(error)
        }
    }

    private fun buildUrl(base: String, path: String, query: Map<String, String?>): String {
        val normalizedBase = base.trimEnd('/')
        val normalizedPath = if (path.startsWith("/")) path else "/$path"
        if (query.isEmpty()) return normalizedBase + normalizedPath
        val qs = query.entries
            .filter { it.value != null }
            .joinToString("&") { "${urlEncode(it.key)}=${urlEncode(it.value!!)}" }
        return if (qs.isEmpty()) normalizedBase + normalizedPath else "$normalizedBase$normalizedPath?$qs"
    }

    private fun urlEncode(value: String): String =
        java.net.URLEncoder.encode(value, "UTF-8")

    /** 媒体直链（带 ?token=），用于图片/视频/下载。 */
    fun mediaUrl(path: String): String {
        val base = oaBaseUrl.trimEnd('/')
        val token = session.token.value ?: return base + path
        val sep = if (path.contains("?")) "&" else "?"
        return "$base$path${sep}token=$token"
    }
}
