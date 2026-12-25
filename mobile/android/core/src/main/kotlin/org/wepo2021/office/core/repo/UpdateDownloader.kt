package org.wepo2021.office.core.repo

import android.app.DownloadManager
import android.app.PendingIntent
import android.content.ClipData
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.content.pm.Signature
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.Settings
import androidx.core.content.FileProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.wepo2021.office.core.BuildConfig
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

enum class UpdateDownloadStatus { Idle, Downloading, Paused, Downloaded, Installing, Failed }

data class UpdateDownloadState(
    val versionCode: Int = 0,
    val status: UpdateDownloadStatus = UpdateDownloadStatus.Idle,
    val downloaded: Long = 0L,
    val total: Long = 0L,
    val error: String? = null,
    /** 已复制到系统「下载」目录的文件名，用于提示用户在系统文件管理中点击安装。 */
    val savedName: String? = null,
) {
    val progress: Float?
        get() = if (total > 0L) (downloaded.toFloat() / total.toFloat()).coerceIn(0f, 1f) else null
}

/**
 * 安装包下载与安装：
 * - HTTP Range 断点续传：暂停/网络中断/进程被杀后，下次从已下载字节继续；
 * - 安装包与进度保存在 filesDir/updates，下载完成即保留，可直接安装；
 * - 安装走系统安装器（ACTION_VIEW + FileProvider content://），已声明 REQUEST_INSTALL_PACKAGES；
 *   若用户未授予「安装未知应用」权限，会先跳转授权页，授权返回后再点安装即可。
 */
class UpdateDownloader(context: Context) {

    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences("wepo_update", Context.MODE_PRIVATE)
    private val dir = File(appContext.filesDir, "updates").apply { mkdirs() }
    private val apkFile = File(dir, "wepo-update.apk")

    init {
        active = this
    }

    private val _state = MutableStateFlow(UpdateDownloadState())
    val state: StateFlow<UpdateDownloadState> = _state.asStateFlow()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var job: Job? = null
    /** 校验失败后的自动重新下载次数（每次更新最多自动重下一次，避免服务端文件异常导致死循环）。 */
    private var autoRetryCount = 0
    /** 传输中断后的自动续传次数：弱网下安装包下载经常被打断，自动用 Range 续传，不再停下来等用户点。 */
    private var networkRetryCount = 0

    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    /** 根据本地残留的安装包与偏好恢复进度（应用重启后仍可续传/直接安装）。 */
    @Synchronized
    fun prepare(info: UpdateInfo) {
        if (_state.value.versionCode == info.versionCode && _state.value.status == UpdateDownloadStatus.Downloading) return
        val storedCode = prefs.getInt(KEY_VERSION_CODE, 0)
        if (storedCode != info.versionCode) {
            job?.cancel()
            job = null
            autoRetryCount = 0
            networkRetryCount = 0
            if (apkFile.exists()) apkFile.delete()
            prefs.edit()
                .clear()
                .putInt(KEY_VERSION_CODE, info.versionCode)
                .putString(KEY_VERSION_NAME, info.versionName)
                .putLong(KEY_TOTAL, info.size ?: 0L)
                .putString(KEY_SHA256, info.sha256.orEmpty())
                .putString(KEY_APK_URL, resolveUrl(info.apkUrl))
                .apply()
            _state.value = UpdateDownloadState(
                versionCode = info.versionCode,
                status = UpdateDownloadStatus.Idle,
                downloaded = 0L,
                total = info.size ?: 0L,
            )
            return
        }
        val storedTotal = prefs.getLong(KEY_TOTAL, 0L).takeIf { it > 0L } ?: (info.size ?: 0L)
        val length = if (apkFile.exists()) apkFile.length() else 0L
        // 服务端最新清单优先；清单未提供哈希时才回退本地记录
        val expectedSha = info.sha256?.takeIf { it.isNotBlank() }
            ?: prefs.getString(KEY_SHA256, null)?.takeIf { it.isNotBlank() }
        if (length > 0L && storedTotal > 0L && length == storedTotal) {
            _state.value = UpdateDownloadState(
                versionCode = info.versionCode,
                status = UpdateDownloadStatus.Downloaded,
                downloaded = length,
                total = storedTotal,
            )
        } else if (length > 0L && (storedTotal <= 0L || length < storedTotal)) {
            _state.value = UpdateDownloadState(
                versionCode = info.versionCode,
                status = UpdateDownloadStatus.Paused,
                downloaded = length,
                total = storedTotal,
            )
        } else {
            if (length > 0L && storedTotal > 0L && length > storedTotal) {
                apkFile.delete()
            }
            _state.value = UpdateDownloadState(
                versionCode = info.versionCode,
                status = UpdateDownloadStatus.Idle,
                downloaded = if (apkFile.exists()) apkFile.length() else 0L,
                total = storedTotal,
            )
        }
        // 记录最新一次清单里的哈希/大小/版本名，供后续校验与命名安装包使用
        prefs.edit()
            .putString(KEY_VERSION_NAME, info.versionName)
            .putString(KEY_SHA256, expectedSha.orEmpty())
            .putLong(KEY_TOTAL, if (storedTotal > 0L) storedTotal else (info.size ?: 0L))
            .putString(KEY_APK_URL, resolveUrl(info.apkUrl))
            .apply()
    }

    /** 开始或继续下载（已下载完成则直接忽略）。 */
    @Synchronized
    fun start(info: UpdateInfo) {
        if (job?.isActive == true) return
        if (_state.value.versionCode != info.versionCode) prepare(info)
        if (_state.value.status == UpdateDownloadStatus.Downloaded) return
        val existing = if (apkFile.exists()) apkFile.length() else 0L
        val knownTotal = _state.value.total.takeIf { it > 0L } ?: (info.size ?: 0L)
        val url = resolveUrl(info.apkUrl)
        prefs.edit().putString(KEY_APK_URL, url).apply()
        if (existing > 0L && knownTotal > 0L && existing == knownTotal) {
            // 已有完整长度的文件也要先校验；损坏则删除并重新下载，绝不直接安装
            _state.value = _state.value.copy(
                status = UpdateDownloadStatus.Installing,
                downloaded = existing,
                total = knownTotal,
                error = "正在校验安装包…",
            )
            job = scope.launch {
                val expected = prefs.getString(KEY_SHA256, null)?.takeIf { it.isNotBlank() } ?: info.sha256
                val valid = withContext(Dispatchers.IO) { verifyPackage(apkFile, expected) }
                if (valid) {
                    autoRetryCount = 0
                    _state.value = UpdateDownloadState(
                        versionCode = info.versionCode,
                        status = UpdateDownloadStatus.Downloaded,
                        downloaded = apkFile.length(),
                        total = knownTotal,
                    )
                } else {
                    apkFile.delete()
                    prefs.edit().remove(KEY_TOTAL).remove(KEY_ETAG).apply()
                    _state.value = UpdateDownloadState(
                        versionCode = info.versionCode,
                        status = UpdateDownloadStatus.Downloading,
                        downloaded = 0L,
                        total = knownTotal,
                        error = "安装包校验失败，已自动重新下载",
                    )
                    autoRetryCount += 1
                    download(info, url)
                }
            }
            return
        }
        job = scope.launch {
            networkRetryCount = 0
            download(info, url)
        }
    }

    @Synchronized
    fun pause() {
        job?.cancel()
        job = null
        val current = _state.value
        if (current.status == UpdateDownloadStatus.Downloading || current.status == UpdateDownloadStatus.Paused) {
            val length = if (apkFile.exists()) apkFile.length() else 0L
            _state.value = current.copy(
                status = UpdateDownloadStatus.Paused,
                downloaded = length,
                error = null,
            )
        }
    }

    /**
     * 安装已下载的安装包：
     * - 已持有「安装未知应用」权限时，直接把安装包通过 FileProvider content:// 交给系统安装器一键安装；
     * - 未授权时先跳转本应用的「安装未知应用」授权页，授权返回后再点安装即可；
     * - 直接拉起安装器失败时，回退为复制到系统「下载」目录并打开系统文件管理界面。
     */
    fun install(info: UpdateInfo? = null) {
        val file = apkFile
        if (!file.exists() || file.length() == 0L) return
        if (_state.value.status == UpdateDownloadStatus.Installing) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            !appContext.packageManager.canRequestPackageInstalls()
        ) {
            _state.value = _state.value.copy(
                status = UpdateDownloadStatus.Downloaded,
                error = "请先开启「安装未知应用」权限，返回后再次点击安装",
            )
            val intent = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${appContext.packageName}"),
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            val ok = runCatching { appContext.startActivity(intent) }.isSuccess
            if (!ok) {
                runCatching {
                    appContext.startActivity(
                        Intent(
                            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                            Uri.parse("package:${appContext.packageName}"),
                        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                    )
                }
            }
            return
        }
        // 安装前强制校验：本地文件被截断、写入损坏或哈希不符时，删除并自动重新下载，绝不安装损坏包
        _state.value = _state.value.copy(status = UpdateDownloadStatus.Installing, error = "正在校验安装包…")
        scope.launch {
            val expected = prefs.getString(KEY_SHA256, null)?.takeIf { it.isNotBlank() } ?: info?.sha256
            val valid = withContext(Dispatchers.IO) { verifyPackage(file, expected) }
            if (!valid) {
                file.delete()
                prefs.edit().remove(KEY_TOTAL).remove(KEY_ETAG).apply()
                val current = _state.value
                val target = info ?: storedInfo()
                if (target != null && autoRetryCount < 1) {
                    autoRetryCount += 1
                    job?.cancel()
                    job = null
                    _state.value = UpdateDownloadState(
                        versionCode = target.versionCode,
                        status = UpdateDownloadStatus.Downloading,
                        downloaded = 0L,
                        total = target.size,
                        error = "安装包校验失败，已删除损坏文件并重新下载",
                    )
                    start(target)
                } else {
                    _state.value = current.copy(
                        status = UpdateDownloadStatus.Failed,
                        downloaded = 0L,
                        error = "安装包校验失败，请重新下载",
                    )
                }
                return@launch
            }
            autoRetryCount = 0
            _state.value = _state.value.copy(status = UpdateDownloadStatus.Installing, error = "正在准备系统安装…")
            // 首选 PackageInstaller Session：由本应用直接把已校验的 APK 流式写入系统安装会话，
            // 不依赖 FileProvider 与厂商文件管理器/第三方安装器，避免被中转组件误判「安装包已损坏」。
            val sessionStarted = withContext(Dispatchers.IO) { installViaSession() }
            if (sessionStarted) {
                _state.value = _state.value.copy(
                    status = UpdateDownloadStatus.Installing,
                    error = "请在系统安装界面确认安装",
                )
                return@launch
            }
            val direct = withContext(Dispatchers.Main) { openDirectInstaller() }
            if (direct) {
                _state.value = _state.value.copy(status = UpdateDownloadStatus.Downloaded, error = null)
                return@launch
            }
            val exportedName = withContext(Dispatchers.IO) {
                runCatching { exportToDownloads() }.onFailure {
                    android.util.Log.w("WepoUpdate", "exportToDownloads failed", it)
                }.getOrNull()
            }
            withContext(Dispatchers.Main) {
                val opened = exportedName != null && openSystemDownloads()
                val current = _state.value
                _state.value = if (opened) {
                    current.copy(
                        status = UpdateDownloadStatus.Downloaded,
                        error = null,
                        savedName = exportedName ?: current.savedName,
                    )
                } else {
                    current.copy(
                        status = UpdateDownloadStatus.Downloaded,
                        downloaded = if (apkFile.exists()) apkFile.length() else current.downloaded,
                        error = "无法打开系统安装界面，请重试",
                    )
                }
            }
        }
    }

    /** 把安装包复制到系统「下载」目录（同名覆盖），返回文件名；不需要存储权限。 */
    private fun exportToDownloads(): String? {
        val file = apkFile
        if (!file.exists() || file.length() == 0L) return null
        val versionName = prefs.getString(KEY_VERSION_NAME, null)?.takeIf { it.isNotBlank() } ?: "update"
        val displayName = "wepo-office-${versionName.replace(Regex("[^0-9A-Za-z._-]"), "_")}.apk"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val resolver = appContext.contentResolver
            val collection = MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            val relativePath = Environment.DIRECTORY_DOWNLOADS + "/"
            val selection = "${MediaStore.Downloads.DISPLAY_NAME} = ? AND ${MediaStore.Downloads.RELATIVE_PATH} = ?"
            val args = arrayOf(displayName, relativePath)
            runCatching { resolver.delete(collection, selection, args) }
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, displayName)
                put(MediaStore.Downloads.MIME_TYPE, "application/vnd.android.package-archive")
                put(MediaStore.Downloads.RELATIVE_PATH, relativePath)
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val uri = runCatching { resolver.insert(collection, values) }.getOrNull() ?: return null
            val copied = runCatching {
                val out = resolver.openOutputStream(uri) ?: error("no output stream")
                out.use { output -> file.inputStream().use { input -> input.copyTo(output) } }
                true
            }.getOrDefault(false)
            if (!copied) {
                runCatching { resolver.delete(uri, null, null) }
                return null
            }
            val done = ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) }
            runCatching { resolver.update(uri, done, null, null) }
            return displayName
        }
        // Android 8/9：写入公共下载目录依赖存储权限；失败时由调用方回退到 FileProvider 直接打开
        val dir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
        val dest = File(dir, displayName)
        val copied = runCatching {
            dir.mkdirs()
            file.inputStream().use { input -> dest.outputStream().use { output -> input.copyTo(output) } }
            true
        }.getOrDefault(false)
        if (!copied) return null
        runCatching {
            MediaScannerConnection.scanFile(
                appContext,
                arrayOf(dest.absolutePath),
                arrayOf("application/vnd.android.package-archive"),
                null,
            )
        }
        return displayName
    }

    /** 打开系统下载/文件管理界面（DocumentsUI 或厂商文件管理），由系统组件负责点击后的安装。 */
    private fun openSystemDownloads(): Boolean {
        val intent = Intent(DownloadManager.ACTION_VIEW_DOWNLOADS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching {
            appContext.startActivity(intent)
            true
        }.onFailure {
            android.util.Log.w("WepoUpdate", "openSystemDownloads failed", it)
        }.getOrDefault(false)
    }

    /** 通过系统 PackageInstaller 会话安装：把已校验的 APK 字节直接写入会话，系统弹出确认后完成安装。 */
    private fun installViaSession(): Boolean = runCatching {
        val installer = appContext.packageManager.packageInstaller ?: return false
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setSize(apkFile.length())
        }
        val sessionId = installer.createSession(params)
        val session = installer.openSession(sessionId)
        try {
            session.openWrite("base.apk", 0L, apkFile.length()).use { out ->
                apkFile.inputStream().use { input -> input.copyTo(out, 256 * 1024) }
                out.flush()
            }
            val statusIntent = Intent(appContext, UpdateInstallReceiver::class.java)
                .setAction(UpdateInstallReceiver.ACTION_INSTALL_STATUS)
            val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
            } else {
                PendingIntent.FLAG_UPDATE_CURRENT
            }
            val callback = PendingIntent.getBroadcast(appContext, sessionId, statusIntent, flags)
            session.commit(callback.intentSender)
        } catch (error: Throwable) {
            runCatching { session.abandon() }
            throw error
        } finally {
            runCatching { session.close() }
        }
        true
    }.onFailure {
        android.util.Log.w("WepoUpdate", "PackageInstaller session failed", it)
    }.getOrDefault(false)

    /** 用户在系统安装确认界面取消：保留已下载文件，回到可再次安装状态。 */
    fun onInstallAborted(message: String? = null) {
        val current = _state.value
        _state.value = current.copy(
            status = UpdateDownloadStatus.Downloaded,
            downloaded = if (apkFile.exists()) apkFile.length() else current.downloaded,
            error = message?.ifBlank { null } ?: "已取消安装，可再次点击安装",
        )
    }

    /** 系统安装失败：删除本地副本并提示可重新下载，避免反复使用同一份异常安装包。 */
    fun onInstallFailed(reason: String) {
        val total = prefs.getLong(KEY_TOTAL, 0L)
        runCatching { if (apkFile.exists()) apkFile.delete() }
        prefs.edit().remove(KEY_TOTAL).remove(KEY_ETAG).apply()
        _state.value = UpdateDownloadState(
            versionCode = prefs.getInt(KEY_VERSION_CODE, 0),
            status = UpdateDownloadStatus.Failed,
            downloaded = 0L,
            total = total,
            error = reason,
        )
    }

    /** 兜底：直接把已下载文件以 content:// 交给系统安装器（旧系统/无安装会话时）。 */
    private fun openDirectInstaller(): Boolean {
        val file = apkFile
        if (!file.exists() || file.length() == 0L) return false
        val uri = runCatching {
            FileProvider.getUriForFile(appContext, "${appContext.packageName}.fileprovider", file)
        }.onFailure {
            android.util.Log.w("WepoUpdate", "getUriForFile failed", it)
        }.getOrNull() ?: return false
        val base = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            putExtra(Intent.EXTRA_NOT_UNKNOWN_SOURCE, true)
            clipData = ClipData.newRawUri("apk", uri)
        }
        return runCatching {
            appContext.startActivity(base)
            true
        }.onFailure {
            android.util.Log.w("WepoUpdate", "openDirectInstaller failed", it)
        }.getOrDefault(false)
    }

    private fun resolveUrl(raw: String?): String {
        val value = raw?.trim().orEmpty().ifBlank { "/downloads/wepo-android.apk" }
        return when {
            value.startsWith("http://") || value.startsWith("https://") -> value
            value.startsWith("/") -> BuildConfig.GA_BASE.trimEnd('/') + value
            else -> BuildConfig.GA_BASE.trimEnd('/') + "/" + value
        }
    }

    private suspend fun download(info: UpdateInfo, url: String) {
        var existing = if (apkFile.exists()) apkFile.length() else 0L
        var total = _state.value.total.takeIf { it > 0L } ?: (info.size ?: 0L)
        val etag = prefs.getString(KEY_ETAG, null)
        val builder = Request.Builder().url(url).get()
        if (existing > 0L) {
            builder.header("Range", "bytes=$existing-")
            if (!etag.isNullOrBlank()) builder.header("If-Range", etag)
        }
        try {
            client.newCall(builder.build()).execute().use { response ->
                if (!response.isSuccessful) {
                    _state.value = UpdateDownloadState(
                        versionCode = info.versionCode,
                        status = UpdateDownloadStatus.Failed,
                        downloaded = existing,
                        total = total,
                        error = "下载失败（HTTP ${response.code}）",
                    )
                    return
                }
                val append = existing > 0L && response.code == 206
                val contentRange = response.header("Content-Range")
                val rangeStart = parseRangeStart(contentRange)
                if (append && rangeStart != null && rangeStart != existing) {
                    // 服务端返回的区间与本地不一致时以服务端为准，重新定位
                    existing = rangeStart
                }
                if (!append) existing = 0L
                val body = response.body ?: run {
                    _state.value = UpdateDownloadState(info.versionCode, UpdateDownloadStatus.Failed, existing, total, "下载内容为空")
                    return
                }
                val remaining = body.contentLength()
                val rangeTotal = parseRangeTotal(contentRange)
                if (rangeTotal != null && rangeTotal > 0L) {
                    total = rangeTotal
                } else if (remaining > 0L) {
                    total = existing + remaining
                }
                response.header("ETag")?.let { prefs.edit().putString(KEY_ETAG, it).apply() }
                prefs.edit()
                    .putInt(KEY_VERSION_CODE, info.versionCode)
                    .putLong(KEY_TOTAL, total)
                    .putString(
                        KEY_SHA256,
                        info.sha256?.takeIf { it.isNotBlank() }
                            ?: prefs.getString(KEY_SHA256, "").orEmpty(),
                    )
                    .apply()
                _state.value = UpdateDownloadState(
                    versionCode = info.versionCode,
                    status = UpdateDownloadStatus.Downloading,
                    downloaded = existing,
                    total = total,
                )
                var downloaded = existing
                var lastEmit = existing
                RandomAccessFile(apkFile, "rw").use { raf ->
                    raf.setLength(existing)
                    raf.seek(existing)
                    body.byteStream().use { input ->
                        val buffer = ByteArray(64 * 1024)
                        while (true) {
                            if (!currentCoroutineContext().isActive) break
                            val read = input.read(buffer)
                            if (read < 0) break
                            raf.write(buffer, 0, read)
                            downloaded += read
                            if (downloaded - lastEmit >= 128 * 1024 || (total > 0L && downloaded >= total)) {
                                lastEmit = downloaded
                                _state.value = UpdateDownloadState(
                                    versionCode = info.versionCode,
                                    status = UpdateDownloadStatus.Downloading,
                                    downloaded = downloaded,
                                    total = total,
                                )
                            }
                        }
                    }
                    raf.fd.sync()
                }
                if (!currentCoroutineContext().isActive) {
                    _state.value = UpdateDownloadState(
                        versionCode = info.versionCode,
                        status = UpdateDownloadStatus.Paused,
                        downloaded = apkFile.length(),
                        total = total,
                    )
                    return
                }
                val finalLength = apkFile.length()
                if (total > 0L && finalLength < total) {
                    // 服务端提前结束连接（无异常）：同样自动续传，避免停在「可继续下载」状态
                    if (networkRetryCount < 4) {
                        networkRetryCount += 1
                        _state.value = UpdateDownloadState(
                            versionCode = info.versionCode,
                            status = UpdateDownloadStatus.Downloading,
                            downloaded = finalLength,
                            total = total,
                            error = "连接中断，正在自动续传（第 ${networkRetryCount} 次）",
                        )
                        job = scope.launch {
                            kotlinx.coroutines.delay(1_000L * networkRetryCount)
                            download(info, url)
                        }
                        return
                    }
                    _state.value = UpdateDownloadState(
                        versionCode = info.versionCode,
                        status = UpdateDownloadStatus.Paused,
                        downloaded = finalLength,
                        total = total,
                        error = "连接中断，已保留进度，可继续下载",
                    )
                    return
                }
                val finalTotal = if (total > 0L) total else finalLength
                prefs.edit().putLong(KEY_TOTAL, finalTotal).apply()
                val expectedSha = info.sha256?.takeIf { it.isNotBlank() }
                    ?: prefs.getString(KEY_SHA256, null)?.takeIf { it.isNotBlank() }
                // 下载完成后严格校验：哈希（服务端提供时）+ APK 结构与包名；无哈希时做完整 ZIP CRC 校验
                if (!verifyPackage(apkFile, expectedSha)) {
                    apkFile.delete()
                    prefs.edit().remove(KEY_TOTAL).remove(KEY_ETAG).apply()
                    if (autoRetryCount < 1) {
                        autoRetryCount += 1
                        _state.value = UpdateDownloadState(
                            versionCode = info.versionCode,
                            status = UpdateDownloadStatus.Downloading,
                            downloaded = 0L,
                            total = total,
                            error = "安装包校验失败，已自动重新下载",
                        )
                        // 让当前协程先结束，再从头拉取完整安装包（不复用损坏文件）
                        job = scope.launch {
                            kotlinx.coroutines.delay(400)
                            download(info, url)
                        }
                        return
                    }
                    _state.value = UpdateDownloadState(
                        versionCode = info.versionCode,
                        status = UpdateDownloadStatus.Failed,
                        downloaded = 0L,
                        total = 0L,
                        error = "安装包校验失败，请重新下载",
                    )
                    return
                }
                autoRetryCount = 0
                networkRetryCount = 0
                _state.value = UpdateDownloadState(
                    versionCode = info.versionCode,
                    status = UpdateDownloadStatus.Downloaded,
                    downloaded = finalLength,
                    total = finalTotal,
                )
            }
        } catch (e: CancellationException) {
            val length = if (apkFile.exists()) apkFile.length() else 0L
            _state.value = UpdateDownloadState(
                versionCode = info.versionCode,
                status = UpdateDownloadStatus.Paused,
                downloaded = length,
                total = total,
            )
            throw e
        } catch (e: IOException) {
            val length = if (apkFile.exists()) apkFile.length() else 0L
            // 弱网断流：自动续传（Range 从已下载字节继续），连续 4 次仍失败才停下来提示手动继续
            if (networkRetryCount < 4) {
                networkRetryCount += 1
                _state.value = UpdateDownloadState(
                    versionCode = info.versionCode,
                    status = UpdateDownloadStatus.Downloading,
                    downloaded = length,
                    total = total,
                    error = "网络中断，正在自动续传（第 ${networkRetryCount} 次）",
                )
                job = scope.launch {
                    kotlinx.coroutines.delay(1_000L * networkRetryCount)
                    download(info, url)
                }
                return
            }
            _state.value = UpdateDownloadState(
                versionCode = info.versionCode,
                status = UpdateDownloadStatus.Paused,
                downloaded = length,
                total = total,
                error = "网络中断，已保留进度，可继续下载",
            )
        } catch (e: Exception) {
            val length = if (apkFile.exists()) apkFile.length() else 0L
            _state.value = UpdateDownloadState(
                versionCode = info.versionCode,
                status = UpdateDownloadStatus.Failed,
                downloaded = length,
                total = total,
                error = e.message ?: "下载失败",
            )
        }
    }

    private fun parseRangeStart(header: String?): Long? =
        header?.let { Regex("bytes\\s+(\\d+)-").find(it)?.groupValues?.getOrNull(1)?.toLongOrNull() }

    private fun parseRangeTotal(header: String?): Long? =
        header?.let { Regex("/(\\d+)\\s*$").find(it)?.groupValues?.getOrNull(1)?.toLongOrNull() }

    /**
     * 安装包校验入口：
     * 1) 有哈希时比对 SHA-256（与发布清单逐字节一致）；
     * 2) 始终做完整 ZIP CRC 校验（检测截断、拼接、字节损坏）；
     * 3) 校验包名、versionCode 与目标版本一致；
     * 4) 校验 APK 签名证书与当前已安装应用一致（避免签名不兼容导致系统安装器报「安装包已损坏」）。
     */
    private fun verifyPackage(file: File, expectedSha: String?): Boolean {
        if (!file.exists() || file.length() <= 0L) return false
        if (!expectedSha.isNullOrBlank() && !verifySha256(file, expectedSha)) return false
        if (!verifyApkStructure(file)) return false
        return verifyApkSigner(file)
    }

    private fun verifyApkStructure(file: File): Boolean = runCatching {
        val archive = appContext.packageManager.getPackageArchiveInfo(file.absolutePath, 0)
            ?: return@runCatching false
        if (archive.packageName != appContext.packageName) return@runCatching false
        if (archive.versionCode <= 0) return@runCatching false
        val expectedCode = prefs.getInt(KEY_VERSION_CODE, 0)
        if (expectedCode > 0 && archive.versionCode != expectedCode) return@runCatching false
        // 完整读取每个 ZIP 条目，触发 CRC 校验：截断、拼接错误或局部字节损坏都会在这里失败
        java.util.zip.ZipFile(file).use { zip ->
            val buffer = ByteArray(64 * 1024)
            zip.entries().asSequence().forEach { entry ->
                if (!entry.isDirectory) {
                    zip.getInputStream(entry).use { input ->
                        while (input.read(buffer) >= 0) {
                            // 只读完整内容以触发 CRC 校验
                        }
                    }
                }
            }
        }
        true
    }.getOrDefault(false)

    /** 比对安装包签名证书与当前应用证书是否一致（同签名才可覆盖安装）。 */
    private fun verifyApkSigner(file: File): Boolean = runCatching {
        val pm = appContext.packageManager
        val flags = signingFlags()
        val own = packageSigningDigests(pm.getPackageInfo(appContext.packageName, flags))
        val archive = pm.getPackageArchiveInfo(file.absolutePath, flags) ?: return@runCatching false
        val target = packageSigningDigests(archive)
        own.isNotEmpty() && target.isNotEmpty() && own.any { it in target }
    }.getOrDefault(false)

    private fun signingFlags(): Int =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            PackageManager.GET_SIGNING_CERTIFICATES
        } else {
            @Suppress("DEPRECATION")
            PackageManager.GET_SIGNATURES
        }

    @Suppress("DEPRECATION")
    private fun packageSigningDigests(info: PackageInfo): Set<String> {
        val sigs: List<Signature> = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val signing = info.signingInfo ?: return emptySet()
            if (signing.hasMultipleSigners()) {
                signing.apkContentsSigners.toList()
            } else {
                signing.signingCertificateHistory.toList()
            }
        } else {
            info.signatures?.toList() ?: emptyList()
        }
        return sigs.map { sig ->
            MessageDigest.getInstance("SHA-256").digest(sig.toByteArray())
                .joinToString("") { "%02x".format(it) }
        }.toSet()
    }

    /** 从本地记录恢复下载目标，用于校验失败后无需等待上层再次传入 UpdateInfo 也能自动重新下载。 */
    private fun storedInfo(): UpdateInfo? {
        val code = prefs.getInt(KEY_VERSION_CODE, 0)
        if (code <= 0) return null
        return UpdateInfo(
            versionName = prefs.getString(KEY_VERSION_NAME, "").orEmpty(),
            versionCode = code,
            minSupportedVersionCode = 0,
            force = true,
            apkUrl = prefs.getString(KEY_APK_URL, null),
            notes = null,
            size = prefs.getLong(KEY_TOTAL, 0L),
            sha256 = prefs.getString(KEY_SHA256, null),
        )
    }

    private fun verifySha256(file: File, expected: String): Boolean = runCatching {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                digest.update(buffer, 0, read)
            }
        }
        val actual = digest.digest().joinToString("") { "%02x".format(it) }
        actual.equals(expected.trim().lowercase(), ignoreCase = true)
    }.getOrDefault(false)

    companion object {
        /** 当前进程内的下载器实例，供安装结果广播接收器回写状态。 */
        @Volatile
        var active: UpdateDownloader? = null
            private set

        private const val KEY_VERSION_CODE = "versionCode"
        private const val KEY_VERSION_NAME = "versionName"
        private const val KEY_TOTAL = "total"
        private const val KEY_SHA256 = "sha256"
        private const val KEY_ETAG = "etag"
        private const val KEY_APK_URL = "apkUrl"
    }
}
