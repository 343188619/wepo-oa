package org.wepo2021.office.feature.messages

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.provider.Settings
import android.util.LruCache
import android.util.Size
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.wepo2021.office.designsystem.i18n.LocalStrings
import org.wepo2021.office.designsystem.i18n.ZhStrings
import org.wepo2021.office.designsystem.material.WeButton
import org.wepo2021.office.designsystem.material.WeButtonVariant
import org.wepo2021.office.designsystem.material.pressable
import org.wepo2021.office.designsystem.material.WeIcon
import org.wepo2021.office.designsystem.material.WeIcons
import org.wepo2021.office.designsystem.material.WeSegmented
import org.wepo2021.office.designsystem.material.WeText
import org.wepo2021.office.designsystem.theme.WeTheme
import org.wepo2021.office.designsystem.token.WeRadius

/** 应用内选择器选中的媒体项（图片或视频）。 */
data class PickedMedia(
    val uri: Uri,
    val id: Long,
    val name: String,
    val mime: String,
    val isVideo: Boolean,
    val durationMs: Long = 0L,
    val size: Long = 0L,
    val dateAdded: Long = 0L,
)

/** 缩略图内存缓存：相册网格快速滚动时不重复解码。 */
private object MediaThumbCache {
    private val cache = LruCache<String, Bitmap>(180)

    fun get(key: String): Bitmap? = cache.get(key)

    fun put(key: String, bitmap: Bitmap) {
        cache.put(key, bitmap)
    }
}

/** 请求访问相册（图片+视频）所需的运行时权限组。 */
private fun mediaPermissions(): Array<String> = when {
    Build.VERSION.SDK_INT >= 34 -> arrayOf(
        Manifest.permission.READ_MEDIA_IMAGES,
        Manifest.permission.READ_MEDIA_VIDEO,
        "android.permission.READ_MEDIA_VISUAL_USER_SELECTED",
    )
    Build.VERSION.SDK_INT >= 33 -> arrayOf(
        Manifest.permission.READ_MEDIA_IMAGES,
        Manifest.permission.READ_MEDIA_VIDEO,
    )
    else -> arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
}

private fun hasMediaPermission(context: Context): Boolean =
    mediaPermissions().any {
        ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
    }

/** 通过 MediaStore 查询本机图片/视频（最新在前），支持按 tab 过滤。 */
private suspend fun loadMediaItems(context: Context, only: String): List<PickedMedia> = withContext(Dispatchers.IO) {
    val result = ArrayList<PickedMedia>()
    if (only != "video") {
        val projection = arrayOf(
            MediaStore.Images.Media._ID,
            MediaStore.Images.Media.DISPLAY_NAME,
            MediaStore.Images.Media.MIME_TYPE,
            MediaStore.Images.Media.SIZE,
            MediaStore.Images.Media.DATE_ADDED,
        )
        runCatching {
            context.contentResolver.query(
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                projection,
                null,
                null,
                "${MediaStore.Images.Media.DATE_ADDED} DESC",
            )?.use { c ->
                val idCol = c.getColumnIndexOrThrow(MediaStore.Images.Media._ID)
                val nameCol = c.getColumnIndexOrThrow(MediaStore.Images.Media.DISPLAY_NAME)
                val mimeCol = c.getColumnIndexOrThrow(MediaStore.Images.Media.MIME_TYPE)
                val sizeCol = c.getColumnIndexOrThrow(MediaStore.Images.Media.SIZE)
                val dateCol = c.getColumnIndexOrThrow(MediaStore.Images.Media.DATE_ADDED)
                var count = 0
                while (c.moveToNext() && count < 400) {
                    val id = c.getLong(idCol)
                    val uri = ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, id)
                    result.add(
                        PickedMedia(
                            uri = uri,
                            id = id,
                            name = c.getString(nameCol) ?: "image-$id.jpg",
                            mime = c.getString(mimeCol) ?: "image/jpeg",
                            isVideo = false,
                            size = c.getLong(sizeCol),
                            dateAdded = c.getLong(dateCol),
                        ),
                    )
                    count += 1
                }
            }
        }
    }
    if (only != "image") {
        val projection = arrayOf(
            MediaStore.Video.Media._ID,
            MediaStore.Video.Media.DISPLAY_NAME,
            MediaStore.Video.Media.MIME_TYPE,
            MediaStore.Video.Media.SIZE,
            MediaStore.Video.Media.DATE_ADDED,
            MediaStore.Video.Media.DURATION,
        )
        runCatching {
            context.contentResolver.query(
                MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                projection,
                null,
                null,
                "${MediaStore.Video.Media.DATE_ADDED} DESC",
            )?.use { c ->
                val idCol = c.getColumnIndexOrThrow(MediaStore.Video.Media._ID)
                val nameCol = c.getColumnIndexOrThrow(MediaStore.Video.Media.DISPLAY_NAME)
                val mimeCol = c.getColumnIndexOrThrow(MediaStore.Video.Media.MIME_TYPE)
                val sizeCol = c.getColumnIndexOrThrow(MediaStore.Video.Media.SIZE)
                val dateCol = c.getColumnIndexOrThrow(MediaStore.Video.Media.DATE_ADDED)
                val durCol = c.getColumnIndexOrThrow(MediaStore.Video.Media.DURATION)
                var count = 0
                while (c.moveToNext() && count < 200) {
                    val id = c.getLong(idCol)
                    val uri = ContentUris.withAppendedId(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, id)
                    result.add(
                        PickedMedia(
                            uri = uri,
                            id = id,
                            name = c.getString(nameCol) ?: "video-$id.mp4",
                            mime = c.getString(mimeCol) ?: "video/mp4",
                            isVideo = true,
                            durationMs = c.getLong(durCol),
                            size = c.getLong(sizeCol),
                            dateAdded = c.getLong(dateCol),
                        ),
                    )
                    count += 1
                }
            }
        }
    }
    result.sortByDescending { it.dateAdded }
    result
}

private suspend fun loadThumb(context: Context, item: PickedMedia): Bitmap? = withContext(Dispatchers.IO) {
    val key = item.uri.toString()
    MediaThumbCache.get(key)?.let { return@withContext it }
    val bitmap = runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            context.contentResolver.loadThumbnail(item.uri, Size(360, 360), null)
        } else if (item.isVideo) {
            val mmr = MediaMetadataRetriever()
            try {
                mmr.setDataSource(context, item.uri)
                mmr.getFrameAtTime(0)
            } finally {
                runCatching { mmr.release() }
            }
        } else {
            val opts = BitmapFactory.Options().apply { inSampleSize = 4 }
            context.contentResolver.openInputStream(item.uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
        }
    }.getOrNull()
    if (bitmap != null) MediaThumbCache.put(key, bitmap)
    bitmap
}

private fun formatDuration(ms: Long): String {
    val total = (ms / 1000).coerceAtLeast(0)
    val m = total / 60
    val s = total % 60
    return "%d:%02d".format(m, s)
}

/**
 * 应用内图片/视频选择器（不依赖系统选择器）：
 * - 相册网格：全部 / 图片 / 视频 切换，最新在前；
 * - 单选 / 多选切换：多选最多 [maxCount] 项，可同时选择多张照片与多个视频；
 * - 选中项显示序号，完成返回按选择顺序排列的 [PickedMedia] 列表。
 */
@Composable
fun MediaPickerOverlay(
    initialTab: String = "all",
    maxCount: Int = 9,
    onDismiss: () -> Unit,
    onPicked: (List<PickedMedia>) -> Unit,
) {
    val context = LocalContext.current
    val colors = WeTheme.colors
    val zh = LocalStrings.current === ZhStrings
    var tab by remember { mutableStateOf(if (initialTab == "image" || initialTab == "video") initialTab else "all") }
    var singleMode by remember { mutableStateOf(false) }
    var items by remember { mutableStateOf<List<PickedMedia>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf<List<PickedMedia>>(emptyList()) }
    var notice by remember { mutableStateOf<String?>(null) }
    var permTick by remember { mutableIntStateOf(0) }
    var permitted by remember { mutableStateOf(hasMediaPermission(context)) }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) {
        permitted = hasMediaPermission(context)
        permTick += 1
    }

    LaunchedEffect(Unit) {
        if (!permitted) {
            runCatching { permissionLauncher.launch(mediaPermissions()) }
        }
    }

    LaunchedEffect(tab, permTick, permitted) {
        if (!permitted) {
            items = emptyList()
            return@LaunchedEffect
        }
        loading = true
        items = loadMediaItems(context, tab)
        loading = false
    }

    LaunchedEffect(notice) {
        if (notice != null) {
            kotlinx.coroutines.delay(2_200)
            notice = null
        }
    }

    BackHandler(enabled = true) { onDismiss() }

    Box(Modifier.fillMaxSize().background(colors.canvas)) {
        Column(Modifier.fillMaxSize()) {
            // 顶栏：取消 / 标题 / 完成(N)
            Row(
                Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier
                        .clip(RoundedCornerShape(50))
                        .pressable(onClick = onDismiss, scaleDown = 0.94f)
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                ) {
                    WeText(text = if (zh) "取消" else "Cancel", style = WeTheme.type.callout, color = colors.ink2)
                }
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    WeText(
                        text = when (tab) {
                            "image" -> if (zh) "照片" else "Photos"
                            "video" -> if (zh) "视频" else "Videos"
                            else -> if (zh) "最近项目" else "Recent"
                        },
                        style = WeTheme.type.headline,
                        color = colors.ink,
                    )
                    WeText(
                        text = if (singleMode) (if (zh) "单选模式" else "Single select")
                        else (if (zh) "可同时选择照片和视频 · 最多 $maxCount 项" else "Photos & videos · up to $maxCount"),
                        style = WeTheme.type.caption2,
                        color = colors.ink3,
                    )
                }
                val canDone = selected.isNotEmpty()
                Box(
                    Modifier
                        .clip(RoundedCornerShape(50))
                        .background(if (canDone) colors.header else colors.surfaceSunken)
                        .pressable(enabled = canDone, scaleDown = 0.94f, onClick = { onPicked(selected) })
                        .padding(horizontal = 14.dp, vertical = 9.dp),
                ) {
                    WeText(
                        text = if (selected.isEmpty()) (if (zh) "完成" else "Done")
                        else (if (zh) "完成(${selected.size})" else "Done(${selected.size})"),
                        style = WeTheme.type.caption1.copy(fontWeight = FontWeight.SemiBold),
                        color = if (canDone) colors.headerInk else colors.ink3,
                    )
                }
            }

            // 分类（分段滑块）与单选/多选切换
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                val tabKeys = listOf("all", "image", "video")
                WeSegmented(
                    options = listOf(if (zh) "全部" else "All", if (zh) "图片" else "Photos", if (zh) "视频" else "Videos"),
                    selectedIndex = tabKeys.indexOf(tab).coerceAtLeast(0),
                    onSelect = { tab = tabKeys[it] },
                    fillWidth = true,
                    modifier = Modifier.weight(1f),
                )
                Row(
                    Modifier
                        .clip(RoundedCornerShape(50))
                        .background(colors.surface)
                        .border(1.dp, colors.line, RoundedCornerShape(50))
                        .pressable(onClick = {
                            singleMode = !singleMode
                            if (singleMode) selected = emptyList()
                        })
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(if (singleMode) colors.blue else colors.ink3.copy(alpha = 0.4f)),
                    )
                    Spacer(Modifier.width(6.dp))
                    WeText(
                        text = if (singleMode) (if (zh) "单选" else "Single") else (if (zh) "多选" else "Multi"),
                        style = WeTheme.type.caption2,
                        color = if (singleMode) colors.blue else colors.ink2,
                    )
                }
            }

            if (notice != null) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 4.dp)
                        .clip(RoundedCornerShape(WeRadius.r8))
                        .background(colors.surface)
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                ) {
                    WeText(text = notice!!, style = WeTheme.type.caption1, color = colors.danger)
                }
            }

            Box(Modifier.weight(1f).fillMaxWidth().padding(top = 6.dp)) {
                when {
                    !permitted -> Column(
                        Modifier.fillMaxSize().padding(horizontal = 28.dp),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        WeIcon(WeIcons.Image, contentDescription = null, size = 40.dp, tint = colors.ink3)
                        Spacer(Modifier.height(12.dp))
                        WeText(
                            text = if (zh) "需要照片和视频访问权限" else "Photo & video access is needed",
                            style = WeTheme.type.title3,
                            color = colors.ink,
                            textAlign = TextAlign.Center,
                        )
                        Spacer(Modifier.height(6.dp))
                        WeText(
                            text = if (zh) "授权后即可在应用内选择照片和视频，支持一次发送多个。" else "Grant access to pick multiple photos and videos in-app.",
                            style = WeTheme.type.caption1,
                            color = colors.ink3,
                            textAlign = TextAlign.Center,
                        )
                        Spacer(Modifier.height(16.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            WeButton(
                                text = if (zh) "授权访问" else "Allow",
                                onClick = { runCatching { permissionLauncher.launch(mediaPermissions()) } },
                                variant = WeButtonVariant.Primary,
                            )
                            WeButton(
                                text = if (zh) "去设置" else "Settings",
                                onClick = {
                                    runCatching {
                                        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
                                            .setData(Uri.parse("package:${context.packageName}"))
                                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                        context.startActivity(intent)
                                    }
                                },
                                variant = WeButtonVariant.Secondary,
                            )
                        }
                    }
                    loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        WeText(text = if (zh) "正在读取相册…" else "Loading…", style = WeTheme.type.caption1, color = colors.ink3)
                    }
                    items.isEmpty() -> Column(
                        Modifier.fillMaxSize().padding(28.dp),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        WeIcon(WeIcons.Image, contentDescription = null, size = 40.dp, tint = colors.ink3)
                        Spacer(Modifier.height(10.dp))
                        WeText(
                            text = if (zh) "相册里还没有可发送的照片或视频" else "No photos or videos yet",
                            style = WeTheme.type.subhead,
                            color = colors.ink2,
                            textAlign = TextAlign.Center,
                        )
                    }
                    else -> LazyVerticalGrid(
                        columns = GridCells.Fixed(4),
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(start = 3.dp, end = 3.dp, bottom = 20.dp),
                        horizontalArrangement = Arrangement.spacedBy(3.dp),
                        verticalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        items(items, key = { it.uri.toString() }) { item ->
                            val index = selected.indexOfFirst { it.uri == item.uri }
                            MediaTile(
                                item = item,
                                index = index,
                                multi = !singleMode,
                                onClick = {
                                    if (singleMode) {
                                        onPicked(listOf(item))
                                    } else if (index >= 0) {
                                        selected = selected.filterNot { it.uri == item.uri }
                                    } else if (selected.size >= maxCount) {
                                        notice = if (zh) "最多选择 $maxCount 项，请先取消部分已选项" else "You can pick up to $maxCount items"
                                    } else {
                                        selected = selected + item
                                    }
                                },
                            )
                        }
                    }
                }
            }
        }
        // 悬浮提示（最多选择提示等）
        notice?.let { text ->
            Box(
                Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(bottom = 24.dp)
                    .clip(RoundedCornerShape(50))
                    .background(Color(0xCC000000))
                    .padding(horizontal = 16.dp, vertical = 9.dp),
            ) {
                WeText(text = text, style = WeTheme.type.caption1, color = Color.White)
            }
        }
    }
}

@Composable
private fun MediaTile(
    item: PickedMedia,
    index: Int,
    multi: Boolean,
    onClick: () -> Unit,
) {
    val context = LocalContext.current
    val colors = WeTheme.colors
    val thumb by produceState<Bitmap?>(
        initialValue = MediaThumbCache.get(item.uri.toString()),
        item.uri,
    ) {
        value = loadThumb(context, item)
    }
    val selected = index >= 0
    Box(
        Modifier
            .fillMaxWidth()
            .aspectRatio(1f)
            .clip(RoundedCornerShape(4.dp))
            .background(colors.surfaceSunken)
            .pressable(onClick = onClick, scaleDown = 0.95f),
    ) {
        val bitmap = thumb
        if (bitmap != null) {
            Image(
                bitmap = bitmap.asImageBitmap(),
                contentDescription = item.name,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                WeIcon(
                    if (item.isVideo) WeIcons.Video else WeIcons.Image,
                    contentDescription = null,
                    size = 22.dp,
                    tint = colors.ink3,
                )
            }
        }
        if (item.isVideo) {
            // 视频：居中播放标记 + 右下角时长
            Box(
                Modifier
                    .align(Alignment.Center)
                    .size(30.dp)
                    .clip(CircleShape)
                    .background(Color(0x88000000)),
                contentAlignment = Alignment.Center,
            ) {
                WeIcon(WeIcons.Video, contentDescription = null, size = 14.dp, tint = Color.White)
            }
            if (item.durationMs > 0) {
                Box(
                    Modifier
                        .align(Alignment.BottomEnd)
                        .padding(4.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(Color(0x99000000))
                        .padding(horizontal = 4.dp, vertical = 1.dp),
                ) {
                    WeText(
                        text = formatDuration(item.durationMs),
                        style = WeTheme.type.caption2.copy(fontSize = 10.sp),
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Clip,
                    )
                }
            }
        }
        if (selected) {
            Box(Modifier.fillMaxSize().background(Color(0x33000000)))
        }
        if (multi) {
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .padding(5.dp)
                    .size(21.dp)
                    .clip(CircleShape)
                    .background(if (selected) colors.accent else Color(0x55000000))
                    .border(1.2.dp, if (selected) colors.accent else Color.White, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                if (selected) {
                    WeText(
                        text = "${index + 1}",
                        style = WeTheme.type.caption2.copy(fontWeight = FontWeight.Bold),
                        color = Color.White,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}
