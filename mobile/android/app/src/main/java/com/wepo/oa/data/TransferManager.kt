package com.wepo.oa.data

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.wepo.oa.util.fileNameOf
import com.wepo.oa.util.mimeOf
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withContext as withContextMain
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.RequestBody
import okio.BufferedSink
import java.io.File
import java.io.IOException
import java.util.concurrent.atomic.AtomicLong
import kotlin.coroutines.coroutineContext

enum class TransferStatus { RUNNING, SUCCESS, ERROR, CANCELLED }

data class TransferTask(
    val id: String,
    val name: String,
    val total: Long,
    val received: Long = 0,
    val speed: Long = 0,
    val status: TransferStatus = TransferStatus.RUNNING,
    val error: String? = null,
    val kind: String = "upload",
    val source: String = "drive"
) {
    val progress: Float get() = if (total > 0) (received.toFloat() / total).coerceIn(0f, 1f) else 0f
}

/** 全局传输队列：Uri 流式读取，禁止将大文件整体 readBytes 到内存。 */
class TransferManager(
    private val context: Context,
    private val api: Api,
    private val scope: CoroutineScope
) {
    val tasks = androidx.compose.runtime.mutableStateListOf<TransferTask>()
    private val sequence = AtomicLong(1)
    private val jobs = HashMap<String, Job>()
    private val retries = HashMap<String, () -> Unit>()
    private val sessions = HashMap<String, String>()

    private fun upsert(task: TransferTask) {
        val index = tasks.indexOfFirst { it.id == task.id }
        if (index >= 0) tasks[index] = task else tasks.add(0, task)
    }

    fun cancel(id: String) {
        jobs[id]?.cancel()
        jobs.remove(id)
        val current = tasks.firstOrNull { it.id == id } ?: return
        upsert(current.copy(status = TransferStatus.CANCELLED, error = "已取消"))
        scheduleRemoval(id)
    }

    fun retry(id: String) {
        retries[id]?.invoke()
    }

    fun dismiss(id: String) {
        tasks.removeAll { it.id == id }
        retries.remove(id)
        jobs.remove(id)
        sessions.remove(id)
    }

    private fun scheduleRemoval(id: String) {
        scope.launch {
            delay(6000)
            if (tasks.firstOrNull { it.id == id }?.status in setOf(TransferStatus.SUCCESS, TransferStatus.CANCELLED)) {
                dismiss(id)
            }
        }
    }

    fun uploadUri(
        uri: Uri,
        parentId: String? = null,
        source: String = "drive",
        preferredName: String? = null,
        mimeType: String? = null,
        onError: (String) -> Unit = {},
        onSuccess: (DriveItem) -> Unit = {}
    ): String {
        val id = "u" + sequence.incrementAndGet()
        val name = preferredName ?: fileNameOf(context, uri)
        val mime = mimeType ?: mimeOf(context, uri)
        return startUpload(id, uri, name, mime, parentId, source, onSuccess, onError)
    }

    private fun startUpload(
        id: String,
        uri: Uri,
        name: String,
        mime: String,
        parentId: String?,
        source: String,
        onSuccess: (DriveItem) -> Unit,
        onError: (String) -> Unit
    ): String {
        retries[id] = { startUpload(id, uri, name, mime, parentId, source, onSuccess, onError) }
        jobs.remove(id)?.cancel()
        val job = scope.launch(Dispatchers.IO) {
            var uploadId: String? = null
            try {
                val size = querySize(uri)
                if (size <= 0) throw IOException("无法读取文件大小，请重新选择文件")
                if (size > MAX_FILE_SIZE) throw IOException("单个文件不能超过 15 GiB")
                upsert(TransferTask(id, name, size, kind = "upload", source = source))
                var received = 0L
                var chunkSize = 4L * 1024L * 1024L
                val savedSession = sessions[id]
                if (savedSession != null) {
                    val remote = runCatching { api.uploadStatus(savedSession) }.getOrNull()?.upload
                    if (remote != null && remote.status != "cancelled") {
                        uploadId = remote.id
                        received = remote.received.coerceIn(0, size)
                        chunkSize = remote.chunkSize.coerceIn(256 * 1024, 16 * 1024 * 1024)
                        if (remote.status == "completed" && remote.fileId.isNotBlank()) {
                            val item = api.driveItem(remote.fileId)
                            upsert(TransferTask(id, name, size, size, status = TransferStatus.SUCCESS, kind = "upload", source = source))
                            withContextMain(Dispatchers.Main.immediate) { onSuccess(item) }
                            scheduleRemoval(id)
                            return@launch
                        }
                    }
                }
                if (uploadId == null) {
                    val init = api.initUpload(
                        name = name,
                        mime = mime,
                        size = size,
                        source = source,
                        parentId = parentId
                    )
                    uploadId = init.upload.id
                    received = init.upload.received
                    chunkSize = init.upload.chunkSize.coerceIn(256 * 1024, 16 * 1024 * 1024)
                }
                sessions[id] = uploadId!!
                val resolver = context.contentResolver
                resolver.openInputStream(uri)?.use { input ->
                    val buffer = ByteArray(chunkSize.toInt())
                    var offset = received
                    if (offset > 0) {
                        var skipped = 0L
                        while (skipped < offset) {
                            val step = input.skip(offset - skipped)
                            if (step <= 0) break
                            skipped += step
                        }
                        if (skipped != offset) throw IOException("无法定位到续传位置，请重新选择文件")
                    }
                    var lastUi = 0L
                    var lastBytes = 0L
                    var lastTime = System.currentTimeMillis()
                    while (offset < size) {
                        coroutineContext.ensureActive()
                        var length = 0
                        val wanted = minOf(buffer.size.toLong(), size - offset).toInt()
                        while (length < wanted) {
                            val read = input.read(buffer, length, wanted - length)
                            if (read < 0) break
                            length += read
                        }
                        if (length <= 0) throw IOException("文件读取中断，请重试")
                        val chunk = buffer.copyOf(length)
                        val chunkOffset = offset
                        val body = object : RequestBody() {
                            override fun contentType() = "application/octet-stream".toMediaTypeOrNull()
                            override fun contentLength() = length.toLong()
                            override fun writeTo(sink: BufferedSink) {
                                sink.write(chunk, 0, length)
                            }
                        }
                        val response = api.uploadChunk(uploadId, offset, body)
                        offset = response.upload.received.takeIf { it >= offset + length } ?: (offset + length)
                        val now = System.currentTimeMillis()
                        if (now - lastUi > 250 || offset >= size) {
                            val elapsed = (now - lastTime).coerceAtLeast(1)
                            val speed = (offset - lastBytes) * 1000 / elapsed
                            lastTime = now
                            lastBytes = offset
                            lastUi = now
                            upsert(TransferTask(id, name, size, offset, speed, TransferStatus.RUNNING, kind = "upload", source = source))
                        }
                        if (offset < size) delay(1)
                    }
                } ?: throw IOException("无法打开所选文件")
                upsert(TransferTask(id, name, size, size, status = TransferStatus.RUNNING, kind = "upload", source = source))
                val completed = try {
                    api.completeUpload(uploadId)
                } catch (completeError: Exception) {
                    val remote = runCatching { api.uploadStatus(uploadId) }.getOrNull()?.upload
                    if (remote?.status == "completed" && remote.fileId.isNotBlank()) {
                        api.driveItem(remote.fileId).let { UploadCompleteResponse(it, remote) }
                    } else throw completeError
                }
                sessions.remove(id)
                upsert(TransferTask(id, name, size, size, status = TransferStatus.SUCCESS, kind = "upload", source = source))
                withContextMain(Dispatchers.Main.immediate) { onSuccess(completed.item) }
                scheduleRemoval(id)
            } catch (e: CancellationException) {
                uploadId?.let { runCatching { withContext(NonCancellable + Dispatchers.IO) { api.cancelUpload(it) } } }
                upsert(tasks.firstOrNull { it.id == id }?.copy(status = TransferStatus.CANCELLED, error = "已取消")
                    ?: TransferTask(id, name, 0, status = TransferStatus.CANCELLED, error = "已取消"))
            } catch (e: Exception) {
                val safe = friendlyTransferError(e)
                upsert(tasks.firstOrNull { it.id == id }?.copy(status = TransferStatus.ERROR, error = safe)
                    ?: TransferTask(id, name, 0, status = TransferStatus.ERROR, error = safe))
                withContextMain(Dispatchers.Main.immediate) { onError(safe) }
            } finally {
                jobs.remove(id)
            }
        }
        jobs[id] = job
        return id
    }

    fun downloadFile(item: DriveItem, onOpen: (File) -> Unit = {}) {
        val id = "d" + sequence.incrementAndGet()
        retries[id] = { downloadFile(item, onOpen) }
        val job = scope.launch(Dispatchers.IO) {
            var target: File? = null
            try {
                val dir = File(context.cacheDir, "downloads").apply { mkdirs() }
                val safeName = item.name.replace(Regex("[\\\\/:*?\"<>|]"), "_")
                target = File(dir, "${item.id}-$safeName")
                upsert(TransferTask(id, item.name, item.size, kind = "download"))
                val request = okhttp3.Request.Builder()
                    .url(api.url("/api/drive/${item.id}/download"))
                    .header("Authorization", "Bearer ${api.session.token}")
                    .build()
                api.client.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) throw ApiException("下载失败 (${response.code})", response.code)
                    val body = response.body ?: throw IOException("下载内容为空")
                    val total = body.contentLength().takeIf { it > 0 } ?: item.size
                    body.byteStream().use { input ->
                        target!!.outputStream().use { output ->
                            val buffer = ByteArray(64 * 1024)
                            var received = 0L
                            var lastUi = 0L
                            while (true) {
                                coroutineContext.ensureActive()
                                val read = input.read(buffer)
                                if (read < 0) break
                                output.write(buffer, 0, read)
                                received += read
                                val now = System.currentTimeMillis()
                                if (now - lastUi > 250) {
                                    lastUi = now
                                    upsert(TransferTask(id, item.name, total, received, status = TransferStatus.RUNNING, kind = "download"))
                                }
                            }
                            upsert(TransferTask(id, item.name, total, received, status = TransferStatus.RUNNING, kind = "download"))
                        }
                    }
                }
                upsert(TransferTask(id, item.name, item.size, item.size, status = TransferStatus.SUCCESS, kind = "download"))
                withContextMain(Dispatchers.Main.immediate) { onOpen(target!!) }
                scheduleRemoval(id)
            } catch (e: CancellationException) {
                target?.delete()
                upsert(tasks.firstOrNull { it.id == id }?.copy(status = TransferStatus.CANCELLED, error = "已取消")
                    ?: TransferTask(id, item.name, item.size, status = TransferStatus.CANCELLED, kind = "download"))
            } catch (e: Exception) {
                target?.delete()
                upsert(tasks.firstOrNull { it.id == id }?.copy(status = TransferStatus.ERROR, error = friendlyTransferError(e))
                    ?: TransferTask(id, item.name, item.size, status = TransferStatus.ERROR, kind = "download"))
            } finally {
                jobs.remove(id)
            }
        }
        jobs[id] = job
    }

    private fun querySize(uri: Uri): Long {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val index = cursor.getColumnIndex(OpenableColumns.SIZE)
                if (index >= 0 && !cursor.isNull(index)) {
                    val value = cursor.getLong(index)
                    if (value > 0) return value
                }
            }
        }
        context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { descriptor ->
            if (descriptor.length > 0) return descriptor.length
        }
        return -1
    }

    private fun friendlyTransferError(error: Exception): String = when (error) {
        is ApiException -> (error.message ?: "服务器拒绝了本次传输").take(180)
        is IOException -> "网络或文件读写中断，请重试"
        else -> "传输失败，请检查网络与存储空间后重试"
    }

    companion object {
        const val MAX_FILE_SIZE = 15L * 1024 * 1024 * 1024
    }
}
