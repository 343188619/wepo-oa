package com.wepo.oa.data

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import java.io.File
import java.io.IOException

/** 先把鉴权文件落到应用缓存，再通过 FileProvider 分享，避免泄露 token 或私有 API 地址。 */
class OutgoingShare(private val context: Context, private val api: Api) {
    suspend fun shareRemoteFile(
        url: String,
        fileName: String,
        mimeType: String? = null
    ): Result<Unit> = runCatching {
        val local = download(url, fileName)
        shareLocal(local, mimeType)
    }

    suspend fun download(url: String, fileName: String): File = withContext(Dispatchers.IO) {
        val dir = File(context.cacheDir, "shared").apply {
            mkdirs()
            // 仅清理本目录最旧的分享临时文件，不碰图片/视频缓存。
            listFiles()?.sortedBy { it.lastModified() }?.takeIf { it.size > 20 }?.forEach { old ->
                if (old != null) old.delete()
            }
        }
        val safeName = fileName.replace(Regex("[\\\\/:*?\"<>|\\u0000]"), "_")
            .ifBlank { "WEPO文件" }
        val target = File(dir, "${System.currentTimeMillis()}-$safeName")
        val request = Request.Builder()
            .url(api.url(url))
            .header("Authorization", "Bearer ${api.session.token}")
            .get()
            .build()
        api.client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IOException("下载失败 (${response.code})")
            val body = response.body ?: throw IOException("文件内容为空")
            body.byteStream().use { input ->
                target.outputStream().use { output -> input.copyTo(output, 64 * 1024) }
            }
        }
        if (target.length() <= 0L) {
            target.delete()
            throw IOException("下载文件为空")
        }
        target
    }

    fun shareLocal(file: File, mimeType: String? = null) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mimeType ?: guessMime(file.name)
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, "系统分享").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        })
    }

    private fun guessMime(name: String): String {
        val ext = name.substringAfterLast('.', "").lowercase()
        return when (ext) {
            "jpg", "jpeg" -> "image/jpeg"
            "png" -> "image/png"
            "gif" -> "image/gif"
            "webp" -> "image/webp"
            "mp4" -> "video/mp4"
            "mov" -> "video/quicktime"
            "mp3" -> "audio/mpeg"
            "pdf" -> "application/pdf"
            "txt" -> "text/plain"
            else -> "*/*"
        }
    }
}
