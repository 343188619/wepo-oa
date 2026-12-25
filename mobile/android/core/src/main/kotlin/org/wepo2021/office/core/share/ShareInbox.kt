package org.wepo2021.office.core.share

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import org.wepo2021.office.core.ui.ProgressHub
import org.wepo2021.office.core.ui.WeToast
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.atomic.AtomicLong

/** 系统分享进来的一份内容（已复制到应用私有缓存，不受临时授权过期影响）。 */
data class ShareItem(
    val id: String,
    val name: String,
    val mime: String,
    val size: Long,
    val kind: String,
    val filePath: String?,
)

/** 一次系统分享的完整载荷：文件列表 + 可选文字。 */
data class SharePayload(
    val id: Long,
    val items: List<ShareItem> = emptyList(),
    val text: String? = null,
    val loading: Boolean = false,
)

/**
 * 系统分享收件箱：其他 App 通过 ACTION_SEND / ACTION_SEND_MULTIPLE 分享文件、图片、视频或文字到维科办公。
 * 先把内容 Uri 复制到私有缓存，再交给「分享到」目标选择页发送到会话 / 好友 / 群聊。
 */
object ShareInbox {
    private const val PREFS = "wepo_share_inbox"
    private const val KEY_PAYLOAD = "payload_json"
    private val counter = AtomicLong(0L)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _pending = MutableStateFlow<SharePayload?>(null)
    val pending: StateFlow<SharePayload?> = _pending

    /** 由 MainActivity 在 onCreate/onNewIntent 调用；只处理 SEND / SEND_MULTIPLE。 */
    fun receive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (action != Intent.ACTION_SEND && action != Intent.ACTION_SEND_MULTIPLE) return
        val appContext = context.applicationContext
        val uris = LinkedHashSet<Uri>()
        if (action == Intent.ACTION_SEND_MULTIPLE) {
            val list: List<Uri> = if (Build.VERSION.SDK_INT >= 33) {
                intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java).orEmpty()
            } else {
                @Suppress("DEPRECATION")
                intent.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM).orEmpty()
            }
            uris.addAll(list.filterNotNull())
        } else {
            val single: Uri? = if (Build.VERSION.SDK_INT >= 33) {
                intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
            } else {
                @Suppress("DEPRECATION")
                intent.getParcelableExtra(Intent.EXTRA_STREAM)
            }
            if (single != null) uris.add(single)
        }
        intent.clipData?.let { clip ->
            for (i in 0 until clip.itemCount) clip.getItemAt(i)?.uri?.let { uris.add(it) }
        }
        val rawText = intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString()?.trim()?.takeIf { it.isNotBlank() }
        val subject = intent.getStringExtra(Intent.EXTRA_SUBJECT)?.trim().orEmpty()
        val text = when {
            rawText == null -> null
            subject.isNotBlank() && !rawText.contains(subject) -> "$subject\n$rawText"
            else -> rawText
        }
        if (uris.isEmpty() && text == null) {
            WeToast.error("没有可分享的内容")
            return
        }
        val payloadId = counter.incrementAndGet()
        if (uris.isEmpty()) {
            // 纯文字分享无需复制文件
            _pending.value = SharePayload(id = payloadId, text = text, loading = false)
            return
        }
        _pending.value = SharePayload(id = payloadId, text = text, loading = true)
        val progress = ProgressHub.start(
            title = "正在读取分享内容",
            detail = "共 ${uris.size} 个文件",
            fraction = if (uris.isEmpty()) null else 0f,
        )
        scope.launch {
            val dir = File(appContext.cacheDir, "share-inbox/$payloadId").apply { mkdirs() }
            val items = mutableListOf<ShareItem>()
            val uriList = uris.toList()
            var doneBytes = 0L
            var totalBytes = 0L
            val metas = uriList.map { metaOf(appContext, it) }
            totalBytes = metas.sumOf { it.second }
            uriList.forEachIndexed { index, uri ->
                val (name, declaredSize, mime) = metas[index]
                val kind = when {
                    mime.startsWith("image/") -> "image"
                    mime.startsWith("video/") -> "video"
                    else -> "file"
                }
                val safeName = name.replace(Regex("[\\\\/:*?\"<>|\\r\\n]"), "_").take(80).ifBlank { "shared-${index + 1}" }
                val target = File(dir, "${index + 1}-$safeName")
                var copied = 0L
                val ok = runCatching {
                    appContext.contentResolver.openInputStream(uri)?.use { input ->
                        FileOutputStream(target).use { out ->
                            val buffer = ByteArray(32 * 1024)
                            while (true) {
                                val read = input.read(buffer)
                                if (read < 0) break
                                out.write(buffer, 0, read)
                                copied += read
                                if (totalBytes > 0) {
                                    val fraction = ((doneBytes + copied).toFloat() / totalBytes).coerceIn(0f, 1f)
                                    progress.update(fraction, "正在读取 ${name}", "${index + 1}/${uriList.size}")
                                } else {
                                    progress.update(null, "正在读取 ${name}", "${index + 1}/${uriList.size}")
                                }
                            }
                        }
                        true
                    } ?: false
                }.getOrDefault(false)
                doneBytes += copied
                if (ok && target.length() > 0L) {
                    items += ShareItem(
                        id = "item-$index",
                        name = name.ifBlank { safeName },
                        mime = mime,
                        size = copied,
                        kind = kind,
                        filePath = target.absolutePath,
                    )
                } else {
                    runCatching { target.delete() }
                    items += ShareItem(
                        id = "item-$index",
                        name = name.ifBlank { safeName },
                        mime = mime,
                        size = 0L,
                        kind = kind,
                        filePath = null,
                    )
                }
            }
            progress.dismiss()
            val current = _pending.value
            if (current?.id == payloadId) {
                _pending.value = current.copy(items = items, loading = false)
            }
            if (items.none { it.filePath != null }) {
                WeToast.error("读取分享的文件失败，请重新分享")
            }
        }
    }

    private data class Meta(val name: String, val size: Long, val mime: String)

    private fun metaOf(context: Context, uri: Uri): Triple<String, Long, String> {
        var name = uri.lastPathSegment?.substringAfterLast('/').orEmpty()
        var size = 0L
        runCatching {
            context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (nameIdx >= 0) cursor.getString(nameIdx)?.takeIf { it.isNotBlank() }?.let { name = it }
                    if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) size = cursor.getLong(sizeIdx)
                }
            }
        }
        val mime = runCatching { context.contentResolver.getType(uri) }.getOrNull()
            ?.takeIf { it.isNotBlank() && it != "*/*" }
            ?: guessMime(name)
        if (name.isBlank()) name = if (mime.startsWith("image/")) "分享图片.jpg" else if (mime.startsWith("video/")) "分享视频.mp4" else "分享文件"
        return Triple(name, size, mime)
    }

    private fun guessMime(name: String): String {
        val ext = name.substringAfterLast('.', "").lowercase()
        return when (ext) {
            "jpg", "jpeg" -> "image/jpeg"
            "png" -> "image/png"
            "gif" -> "image/gif"
            "webp" -> "image/webp"
            "heic", "heif" -> "image/heic"
            "mp4" -> "video/mp4"
            "mov" -> "video/quicktime"
            "mkv" -> "video/x-matroska"
            "3gp" -> "video/3gpp"
            "m4a", "aac" -> "audio/mp4"
            "mp3" -> "audio/mpeg"
            "wav" -> "audio/wav"
            "pdf" -> "application/pdf"
            "txt", "log", "md" -> "text/plain"
            "doc" -> "application/msword"
            "docx" -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
            "xls" -> "application/vnd.ms-excel"
            "xlsx" -> "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
            "ppt" -> "application/vnd.ms-powerpoint"
            "pptx" -> "application/vnd.openxmlformats-officedocument.presentationml.presentation"
            "zip" -> "application/zip"
            "apk" -> "application/vnd.android.package-archive"
            else -> "application/octet-stream"
        }
    }

    /** 离开「分享到」页或发送完成后清空收件箱。 */
    fun consume(id: Long? = null) {
        val current = _pending.value ?: return
        if (id == null || current.id == id) _pending.value = null
    }

    /** 清理遗留的分享缓存目录。 */
    fun cleanupOldCache(context: Context) {
        val root = File(context.cacheDir, "share-inbox")
        if (!root.exists()) return
        val cutoff = System.currentTimeMillis() - 24L * 60 * 60 * 1000
        runCatching {
            root.listFiles()?.forEach { dir ->
                if (dir.lastModified() < cutoff) dir.deleteRecursively()
            }
        }
    }
}
