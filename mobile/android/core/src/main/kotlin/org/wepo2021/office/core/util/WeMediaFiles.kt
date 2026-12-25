package org.wepo2021.office.core.util

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.webkit.MimeTypeMap
import androidx.core.content.FileProvider
import java.io.File

/** 文件分享 / 保存到本地 / 保存到相册：统一走系统能力，不申请额外存储权限（Android 10+）。 */
object WeMediaFiles {

    fun mimeOf(name: String, fallback: String = "application/octet-stream"): String {
        val ext = name.substringAfterLast('.', "").lowercase()
        if (ext.isBlank()) return fallback
        return MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: fallback
    }

    private fun safeName(name: String, fallback: String): String {
        val cleaned = name.replace(Regex("[\\\\/:*?\"<>|\\u0000-\\u001f]"), "_").trim().trim('.')
        return cleaned.ifBlank { fallback }
    }

    /** 调起系统分享面板：把缓存文件用 FileProvider 暴露给目标应用。 */
    fun shareFile(context: Context, file: File, mime: String, title: String? = null): Boolean {
        if (!file.exists() || file.length() == 0L) return false
        return runCatching {
            val uri = FileProvider.getUriForFile(context, context.packageName + ".fileprovider", file)
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = mime
                putExtra(Intent.EXTRA_STREAM, uri)
                if (!title.isNullOrBlank()) putExtra(Intent.EXTRA_SUBJECT, title)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val chooser = Intent.createChooser(intent, title?.takeIf { it.isNotBlank() } ?: "分享")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(chooser)
            true
        }.getOrDefault(false)
    }

    /** 分享一段文本（如云盘直链）。 */
    fun shareText(context: Context, text: String, title: String? = null): Boolean = runCatching {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
            if (!title.isNullOrBlank()) putExtra(Intent.EXTRA_SUBJECT, title)
        }
        context.startActivity(
            Intent.createChooser(intent, title?.takeIf { it.isNotBlank() } ?: "分享")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
        true
    }.getOrDefault(false)

    /** 保存文件到系统「下载」目录；返回展示用位置描述，失败返回 null。 */
    fun saveToDownloads(context: Context, file: File, displayName: String, mime: String): String? {
        if (!file.exists() || file.length() == 0L) return null
        val name = safeName(displayName, "wepo-${System.currentTimeMillis()}")
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, name)
                    put(MediaStore.Downloads.MIME_TYPE, mime)
                    put(MediaStore.Downloads.IS_PENDING, 1)
                }
                val resolver = context.contentResolver
                val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                    ?: return null
                resolver.openOutputStream(uri)?.use { out -> file.inputStream().use { it.copyTo(out) } }
                val done = ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) }
                resolver.update(uri, done, null, null)
                "下载/$name"
            } else {
                @Suppress("DEPRECATION")
                val dir = File(
                    Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                    "WEPO",
                ).apply { mkdirs() }
                val target = File(dir, name)
                file.copyTo(target, overwrite = true)
                target.absolutePath
            }
        }.getOrNull()
    }

    /** 保存图片到系统相册（Pictures/WEPO）。 */
    fun saveBitmapToAlbum(context: Context, bitmap: Bitmap, displayName: String): String? {
        val name = safeName(displayName, "wepo-${System.currentTimeMillis()}.png")
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Images.Media.DISPLAY_NAME, name)
                    put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                    put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/WEPO")
                    put(MediaStore.Images.Media.IS_PENDING, 1)
                }
                val resolver = context.contentResolver
                val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                    ?: return null
                resolver.openOutputStream(uri)?.use { out ->
                    bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
                }
                val done = ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }
                resolver.update(uri, done, null, null)
                "相册/Pictures/WEPO/$name"
            } else {
                @Suppress("DEPRECATION")
                val dir = File(
                    Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES),
                    "WEPO",
                ).apply { mkdirs() }
                val target = File(dir, name)
                target.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
                target.absolutePath
            }
        }.getOrNull()
    }

    /** 保存图片文件到相册（从缓存文件拷贝，避免重新编码）。 */
    fun saveImageFileToAlbum(context: Context, file: File, displayName: String, mime: String): String? {
        if (!file.exists() || file.length() == 0L) return null
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val name = safeName(displayName, "wepo-${System.currentTimeMillis()}.jpg")
                val values = ContentValues().apply {
                    put(MediaStore.Images.Media.DISPLAY_NAME, name)
                    put(MediaStore.Images.Media.MIME_TYPE, mime)
                    put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/WEPO")
                    put(MediaStore.Images.Media.IS_PENDING, 1)
                }
                val resolver = context.contentResolver
                val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                    ?: return null
                resolver.openOutputStream(uri)?.use { out -> file.inputStream().use { it.copyTo(out) } }
                val done = ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }
                resolver.update(uri, done, null, null)
                "相册/Pictures/WEPO/$name"
            } else {
                val bitmap = android.graphics.BitmapFactory.decodeFile(file.absolutePath) ?: return null
                saveBitmapToAlbum(context, bitmap, displayName)
            }
        }.getOrNull()
    }

    /** 提供给系统应用的 content:// 地址（用于打开或分享）。 */
    fun contentUri(context: Context, file: File): Uri? = runCatching {
        FileProvider.getUriForFile(context, context.packageName + ".fileprovider", file)
    }.getOrNull()
}
