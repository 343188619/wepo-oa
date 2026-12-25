package org.wepo2021.office.navigation

import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import android.util.Xml
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.wepo2021.office.core.ui.WeToast
import org.wepo2021.office.designsystem.material.WeGlassBackButton
import org.wepo2021.office.designsystem.material.pressable
import org.wepo2021.office.designsystem.material.WeIcon
import org.wepo2021.office.designsystem.material.WeIcons
import org.wepo2021.office.designsystem.material.WeSkeleton
import org.wepo2021.office.designsystem.material.WeText
import org.wepo2021.office.designsystem.theme.WeTheme
import org.wepo2021.office.designsystem.token.WeRadius
import org.wepo2021.office.designsystem.material.weLiquidGlassCircle
import org.xmlpull.v1.XmlPullParser
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.util.zip.ZipFile

internal val ViewerSand = Color(0xFFE9C57C)
internal val ViewerInk = Color(0xFF1E2A23)

internal fun formatFileSize(bytes: Long): String {
    if (bytes <= 0L) return "—"
    val kb = bytes / 1024.0
    return when {
        kb < 1 -> "$bytes B"
        kb < 1024 -> "%.1f KB".format(kb)
        kb < 1024 * 1024 -> "%.1f MB".format(kb / 1024.0)
        else -> "%.2f GB".format(kb / 1024.0 / 1024.0)
    }
}

internal fun viewerKindLabel(kind: String, zh: Boolean): String = when (kind) {
    "video" -> if (zh) "视频" else "Video"
    "voice", "audio" -> if (zh) "音频" else "Audio"
    "pdf" -> "PDF"
    "docx" -> if (zh) "Word 文档" else "Word document"
    "xlsx" -> if (zh) "Excel 表格" else "Excel spreadsheet"
    "pptx" -> if (zh) "PPT 演示" else "Presentation"
    "office-legacy" -> if (zh) "Office 文档" else "Office document"
    "text" -> if (zh) "文本文档" else "Text document"
    "image" -> if (zh) "图片" else "Image"
    else -> if (zh) "文件" else "File"
}

private fun viewerIcon(kind: String): ImageVector = when (kind) {
    "video" -> WeIcons.Video
    "voice", "audio" -> WeIcons.Horn
    "image" -> WeIcons.Image
    else -> WeIcons.File
}

/** 媒体/文档查看页统一顶栏：液态玻璃返回 + 文件标题/类型 + 右上角「用其他应用打开」。 */
@Composable
internal fun MediaTopBar(
    title: String,
    subtitle: String,
    zh: Boolean,
    onBack: () -> Unit,
    actionText: String? = null,
    onAction: (() -> Unit)? = null,
    actionIcon: ImageVector = WeIcons.Link,
) {
    Column(
        Modifier
            .fillMaxWidth()
            .background(Brush.verticalGradient(listOf(Color(0xE6000000), Color(0x99000000), Color.Transparent)))
            .statusBarsPadding()
            .padding(horizontal = 12.dp, vertical = 8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            WeGlassBackButton(
                onClick = onBack,
                label = if (zh) "返回" else "Back",
                tint = Color.White,
                onDark = true,
            )
            Spacer(Modifier.width(6.dp))
            Column(Modifier.weight(1f)) {
                WeText(
                    text = title.ifBlank { if (zh) "预览" else "Preview" },
                    style = WeTheme.type.callout,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (subtitle.isNotBlank()) {
                    Spacer(Modifier.height(1.dp))
                    WeText(
                        text = subtitle,
                        style = WeTheme.type.caption2,
                        color = Color.White.copy(alpha = 0.62f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (actionText != null && onAction != null) {
                Box(
                    Modifier
                        .size(44.dp)
                        .pressable(onClick = onAction, onClickLabel = actionText, scaleDown = 0.9f),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        Modifier
                            .size(38.dp)
                            .weLiquidGlassCircle(onDark = true),
                        contentAlignment = Alignment.Center,
                    ) {
                        WeIcon(actionIcon, contentDescription = actionText, size = 18.dp, tint = Color.White)
                    }
                }
            }
        }
    }
}

@Composable
private fun ViewerBackground(content: @Composable () -> Unit) {
    Box(
        Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(Color(0xFF0B1511), Color(0xFF13231C), Color(0xFF0A120F)),
                ),
            ),
    ) {
        content()
    }
}

@Composable
private fun ViewerScaffold(
    title: String,
    subtitle: String,
    zh: Boolean,
    onBack: () -> Unit,
    onOpenExternal: (() -> Unit)?,
    content: @Composable ColumnScope.() -> Unit,
) {
    ViewerBackground {
        Column(Modifier.fillMaxSize()) {
            MediaTopBar(
                title = title,
                subtitle = subtitle,
                zh = zh,
                onBack = onBack,
                actionText = if (onOpenExternal != null) (if (zh) "用其他应用打开" else "Open in another app") else null,
                onAction = onOpenExternal,
                actionIcon = WeIcons.Link,
            )
            content()
        }
    }
}

@Composable
private fun DocumentSkeleton(label: String) {
    Column(
        Modifier
            .fillMaxSize()
            .padding(horizontal = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Column(Modifier.fillMaxWidth().graphicsLayer { alpha = 0.34f }) {
            WeSkeleton(width = 180.dp, height = 16.dp)
            Spacer(Modifier.height(16.dp))
            repeat(7) { index ->
                WeSkeleton(height = 11.dp)
                Spacer(Modifier.height(if (index == 1 || index == 4) 20.dp else 10.dp))
                if (index % 2 == 0) {
                    WeSkeleton(width = 240.dp, height = 11.dp)
                    Spacer(Modifier.height(10.dp))
                }
            }
        }
        Spacer(Modifier.height(26.dp))
        VideoSpinner(Modifier.size(28.dp))
        Spacer(Modifier.height(12.dp))
        WeText(text = label, style = WeTheme.type.caption1, color = Color.White.copy(alpha = 0.7f))
    }
}

@Composable
private fun DocumentErrorState(message: String, zh: Boolean, onRetry: (() -> Unit)?, onOpenExternal: (() -> Unit)?) {
    Column(
        Modifier
            .fillMaxSize()
            .padding(horizontal = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(
            Modifier
                .size(62.dp)
                .clip(CircleShape)
                .background(Color.White.copy(alpha = 0.10f)),
            contentAlignment = Alignment.Center,
        ) {
            WeIcon(WeIcons.File, contentDescription = null, size = 28.dp, tint = Color.White)
        }
        Spacer(Modifier.height(14.dp))
        WeText(text = message, style = WeTheme.type.body, color = Color.White, textAlign = TextAlign.Center)
        Spacer(Modifier.height(18.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (onRetry != null) {
                ViewerPillButton(
                    text = if (zh) "重试" else "Retry",
                    onClick = onRetry,
                    primary = true,
                )
            }
            if (onOpenExternal != null) {
                ViewerPillButton(
                    text = if (zh) "用其他应用打开" else "Open in another app",
                    onClick = onOpenExternal,
                    primary = onRetry == null,
                )
            }
        }
    }
}

@Composable
private fun ViewerPillButton(text: String, onClick: () -> Unit, primary: Boolean = true) {
    Box(
        Modifier
            .clip(CircleShape)
            .background(if (primary) Color.White else Color.White.copy(alpha = 0.14f))
            .border(1.dp, if (primary) Color.Transparent else Color.White.copy(alpha = 0.24f), CircleShape)
            .pressable(onClick = onClick, scaleDown = 0.95f)
            .padding(horizontal = 20.dp, vertical = 11.dp),
        contentAlignment = Alignment.Center,
    ) {
        WeText(
            text = text,
            style = WeTheme.type.callout,
            color = if (primary) Color(0xFF101613) else Color.White,
        )
    }
}

/**
 * 下载中 / 下载失败占位页（视频/音频/文档下载共用）。
 * 下载中提供「取消下载」按钮，取消后展示已取消状态并可重新下载。
 */
@Composable
internal fun ViewerDownloadScreen(
    kind: String,
    title: String,
    zh: Boolean,
    status: String?,
    failed: Boolean,
    progress: Float? = null,
    cancelled: Boolean = false,
    onRetry: () -> Unit,
    onCancel: (() -> Unit)? = null,
    onBack: () -> Unit,
) {
    ViewerScaffold(
        title = title.ifBlank { viewerKindLabel(kind, zh) },
        subtitle = viewerKindLabel(kind, zh),
        zh = zh,
        onBack = onBack,
        onOpenExternal = null,
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .weight(1f)
                .padding(horizontal = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Box(
                Modifier
                    .size(92.dp)
                    .clip(RoundedCornerShape(28.dp))
                    .background(Color.White.copy(alpha = 0.09f))
                    .border(1.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(28.dp)),
                contentAlignment = Alignment.Center,
            ) {
                WeIcon(viewerIcon(kind), contentDescription = null, size = 40.dp, tint = Color.White)
            }
            Spacer(Modifier.height(22.dp))
            WeText(
                text = title.ifBlank { viewerKindLabel(kind, zh) },
                style = WeTheme.type.title3,
                color = Color.White,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(18.dp))
            if (failed) {
                WeText(
                    text = status ?: if (zh) "下载失败，请检查网络后重试" else "Download failed. Check the network.",
                    style = WeTheme.type.subhead,
                    color = Color(0xFFFFB4A8),
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(18.dp))
                ViewerPillButton(text = if (zh) "重新下载" else "Retry", onClick = onRetry, primary = true)
            } else if (cancelled) {
                WeText(
                    text = if (zh) "已取消下载" else "Download cancelled",
                    style = WeTheme.type.subhead,
                    color = Color.White.copy(alpha = 0.78f),
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(18.dp))
                ViewerPillButton(text = if (zh) "重新下载" else "Retry", onClick = onRetry, primary = true)
            } else {
                if (progress != null) {
                    val pct = (progress * 100f).toInt().coerceIn(0, 100)
                    Box(
                        Modifier
                            .width(220.dp)
                            .height(6.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.14f)),
                    ) {
                        Box(
                            Modifier
                                .fillMaxWidth(progress.coerceIn(0.02f, 1f))
                                .height(6.dp)
                                .clip(CircleShape)
                                .background(Brush.horizontalGradient(listOf(ViewerSand, Color(0xFF7FE0B0)))),
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                    WeText(
                        text = "${status ?: (if (zh) "正在下载…" else "Downloading…")} $pct%",
                        style = WeTheme.type.subhead,
                        color = Color.White.copy(alpha = 0.82f),
                    )
                } else {
                    VideoSpinner(Modifier.size(32.dp))
                    Spacer(Modifier.height(14.dp))
                    WeText(
                        text = status ?: if (zh) "正在准备文件…" else "Preparing file…",
                        style = WeTheme.type.subhead,
                        color = Color.White.copy(alpha = 0.78f),
                    )
                }
                Spacer(Modifier.height(8.dp))
                WeText(
                    text = if (zh) "下载完成后将直接在应用内打开" else "It will open in the app once downloaded",
                    style = WeTheme.type.caption2,
                    color = Color.White.copy(alpha = 0.45f),
                    textAlign = TextAlign.Center,
                )
                if (onCancel != null) {
                    Spacer(Modifier.height(20.dp))
                    ViewerPillButton(
                        text = if (zh) "取消下载" else "Cancel download",
                        onClick = onCancel,
                        primary = false,
                    )
                }
            }
        }
    }
}

/** 文档查看总入口：按类型分发到 PDF / 文本 / Word / Excel / PPT / 其他格式。 */
@Composable
internal fun DocumentViewerScreen(
    file: File,
    kind: String,
    title: String,
    zh: Boolean,
    onBack: () -> Unit,
    onOpenExternal: () -> Unit,
) {
    when (kind) {
        "pdf" -> PdfViewerScreen(file, title, zh, onBack, onOpenExternal)
        "text" -> TextViewerScreen(file, kind, title, zh, onBack, onOpenExternal)
        "docx" -> DocxViewerScreen(file, title, zh, onBack, onOpenExternal)
        "xlsx" -> XlsxViewerScreen(file, title, zh, onBack, onOpenExternal)
        "pptx" -> PptxViewerScreen(file, title, zh, onBack, onOpenExternal)
        else -> ViewerScaffold(
            title = title,
            subtitle = viewerKindLabel(kind, zh),
            zh = zh,
            onBack = onBack,
            onOpenExternal = onOpenExternal,
        ) {
            UnsupportedDocumentContent(
                file = file,
                kind = kind,
                zh = zh,
                onOpenExternal = onOpenExternal,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun UnsupportedDocumentContent(
    file: File,
    kind: String,
    zh: Boolean,
    onOpenExternal: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier
            .fillMaxWidth()
            .padding(horizontal = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(
            Modifier
                .size(92.dp)
                .clip(RoundedCornerShape(28.dp))
                .background(Color.White.copy(alpha = 0.09f))
                .border(1.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(28.dp)),
            contentAlignment = Alignment.Center,
        ) {
            WeIcon(WeIcons.File, contentDescription = null, size = 40.dp, tint = Color.White)
        }
        Spacer(Modifier.height(20.dp))
        WeText(
            text = file.name,
            style = WeTheme.type.title3,
            color = Color.White,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(8.dp))
        WeText(
            text = "${viewerKindLabel(kind, zh)} · ${formatFileSize(file.length())}",
            style = WeTheme.type.caption1,
            color = Color.White.copy(alpha = 0.55f),
        )
        Spacer(Modifier.height(14.dp))
        WeText(
            text = if (zh) "该格式暂不支持在应用内直接预览，可用其他应用打开。" else "This format can't be previewed in the app yet. You can open it in another app.",
            style = WeTheme.type.subhead,
            color = Color.White.copy(alpha = 0.72f),
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(22.dp))
        ViewerPillButton(text = if (zh) "用其他应用打开" else "Open in another app", onClick = onOpenExternal, primary = true)
    }
}

/* ------------------------------ 文本 / 代码文档 ------------------------------ */

private sealed interface DocState<out T> {
    data object Loading : DocState<Nothing>
    data class Ready<T>(val data: T) : DocState<T>
    data class Failed(val message: String) : DocState<Nothing>
}

private fun readBytesLimited(file: File, limit: Int = 2_000_000): Pair<ByteArray, Boolean> {
    val out = ByteArrayOutputStream()
    var truncated = false
    file.inputStream().buffered().use { input ->
        val buf = ByteArray(16 * 1024)
        var total = 0
        while (total < limit) {
            val want = minOf(buf.size, limit - total)
            val n = input.read(buf, 0, want)
            if (n < 0) break
            out.write(buf, 0, n)
            total += n
        }
        if (input.read() >= 0) truncated = true
    }
    return out.toByteArray() to truncated
}

private fun decodeDocumentBytes(bytes: ByteArray): String {
    val start = if (bytes.size >= 3 && bytes[0] == 0xEF.toByte() && bytes[1] == 0xBB.toByte() && bytes[2] == 0xBF.toByte()) 3 else 0
    val slice = if (start > 0) bytes.copyOfRange(start, bytes.size) else bytes
    val utf8 = runCatching {
        Charsets.UTF_8.newDecoder()
            .onMalformedInput(java.nio.charset.CodingErrorAction.REPORT)
            .onUnmappableCharacter(java.nio.charset.CodingErrorAction.REPORT)
            .decode(java.nio.ByteBuffer.wrap(slice))
            .toString()
    }.getOrNull()
    return utf8 ?: runCatching {
        String(slice, java.nio.charset.Charset.forName("GB18030"))
    }.getOrElse { String(slice, Charsets.UTF_8) }
}

@Composable
private fun TextViewerScreen(
    file: File,
    kind: String,
    title: String,
    zh: Boolean,
    onBack: () -> Unit,
    onOpenExternal: () -> Unit,
) {
    var state by remember(file.absolutePath) { mutableStateOf<DocState<Pair<String, Boolean>>>(DocState.Loading) }
    var attempt by remember { mutableIntStateOf(0) }
    LaunchedEffect(file.absolutePath, attempt) {
        state = DocState.Loading
        state = withContext(Dispatchers.IO) {
            runCatching {
                val (bytes, truncated) = readBytesLimited(file)
                decodeDocumentBytes(bytes) to truncated
            }.fold(
                onSuccess = { DocState.Ready(it) },
                onFailure = { DocState.Failed(it.message ?: "文档读取失败") },
            )
        }
    }
    val ready = state as? DocState.Ready
    val lineCount = ready?.data?.first?.count { it == '\n' }?.plus(1) ?: 0
    ViewerScaffold(
        title = title,
        subtitle = if (ready != null) {
            "${viewerKindLabel(kind, zh)} · $lineCount ${if (zh) "行" else "lines"} · ${formatFileSize(file.length())}"
        } else {
            viewerKindLabel(kind, zh)
        },
        zh = zh,
        onBack = onBack,
        onOpenExternal = onOpenExternal,
    ) {
        when (val s = state) {
            DocState.Loading -> DocumentSkeleton(if (zh) "正在解析文档…" else "Opening document…")
            is DocState.Failed -> DocumentErrorState(
                message = s.message,
                zh = zh,
                onRetry = { attempt += 1 },
                onOpenExternal = onOpenExternal,
            )
            is DocState.Ready -> {
                val (text, truncated) = s.data
                val ext = file.extension.lowercase()
                val codeLike = ext in setOf("json", "xml", "java", "kt", "js", "ts", "tsx", "jsx", "py", "sh", "sql", "yml", "yaml", "ini", "conf", "cfg", "properties", "html", "htm", "css")
                Column(
                    Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .padding(horizontal = 12.dp),
                ) {
                    if (truncated) {
                        WeText(
                            text = if (zh) "文件较大，仅显示前约 2MB 内容；可点右上角用其他应用打开完整文件。" else "Large file: showing the first ~2 MB. Open in another app for the full file.",
                            style = WeTheme.type.caption2,
                            color = ViewerSand,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 6.dp),
                        )
                    }
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .clip(RoundedCornerShape(18.dp))
                            .background(Color(0xFFFBF8EF))
                            .border(1.dp, Color.White.copy(alpha = 0.4f), RoundedCornerShape(18.dp))
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 18.dp, vertical = 18.dp),
                    ) {
                        SelectionContainer {
                            WeText(
                                text = text.ifBlank { if (zh) "（空文档）" else "(Empty document)" },
                                style = WeTheme.type.body.copy(
                                    fontFamily = if (codeLike) FontFamily.Monospace else FontFamily.Default,
                                    fontSize = if (codeLike) 13.sp else WeTheme.type.body.fontSize,
                                    lineHeight = if (codeLike) 20.sp else 25.sp,
                                ),
                                color = ViewerInk,
                            )
                        }
                    }
                    Spacer(Modifier.height(14.dp))
                }
            }
        }
    }
}

/* ------------------------------ Word (docx) ------------------------------ */

private data class DocParagraph(val text: String, val style: String = "")

private fun parseDocx(file: File): List<DocParagraph> {
    ZipFile(file).use { zip ->
        val entry = zip.getEntry("word/document.xml") ?: throw IllegalStateException("缺少 Word 正文")
        val parser = Xml.newPullParser()
        parser.setInput(zip.getInputStream(entry), "UTF-8")
        val out = mutableListOf<DocParagraph>()
        var inParagraph = false
        var inText = false
        var style = ""
        val sb = StringBuilder()
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> when (parser.name) {
                    "w:p", "p" -> {
                        inParagraph = true
                        style = ""
                        sb.setLength(0)
                    }
                    "w:pStyle", "pStyle" -> if (inParagraph) {
                        style = parser.getAttributeValue(null, "w:val")
                            ?: parser.getAttributeValue(null, "val")
                            ?: ""
                    }
                    "w:t", "t" -> if (inParagraph) inText = true
                    "w:br", "br" -> if (inParagraph) sb.append('\n')
                    "w:tab", "tab" -> if (inParagraph) sb.append('\t')
                }
                XmlPullParser.TEXT -> if (inParagraph && inText) sb.append(parser.text.orEmpty())
                XmlPullParser.END_TAG -> when (parser.name) {
                    "w:t", "t" -> inText = false
                    "w:p", "p" -> if (inParagraph) {
                        val text = sb.toString().trimEnd()
                        if (text.isNotBlank()) out += DocParagraph(text, style)
                        inParagraph = false
                        inText = false
                    }
                    else -> Unit
                }
            }
            event = parser.next()
        }
        return out
    }
}

@Composable
private fun DocxViewerScreen(
    file: File,
    title: String,
    zh: Boolean,
    onBack: () -> Unit,
    onOpenExternal: () -> Unit,
) {
    var state by remember(file.absolutePath) { mutableStateOf<DocState<List<DocParagraph>>>(DocState.Loading) }
    var attempt by remember { mutableIntStateOf(0) }
    LaunchedEffect(file.absolutePath, attempt) {
        state = DocState.Loading
        state = withContext(Dispatchers.IO) {
            runCatching { parseDocx(file) }.fold(
                onSuccess = { if (it.isEmpty()) DocState.Failed(if (zh) "文档为空或无法解析" else "Empty or unreadable document") else DocState.Ready(it) },
                onFailure = { DocState.Failed(if (zh) "文档解析失败，文件可能已损坏" else "Couldn't read this document") },
            )
        }
    }
    val ready = state as? DocState.Ready
    ViewerScaffold(
        title = title,
        subtitle = if (ready != null) "${viewerKindLabel("docx", zh)} · ${ready.data.size} ${if (zh) "段" else "paragraphs"}" else viewerKindLabel("docx", zh),
        zh = zh,
        onBack = onBack,
        onOpenExternal = onOpenExternal,
    ) {
        when (val s = state) {
            DocState.Loading -> DocumentSkeleton(if (zh) "正在解析 Word 文档…" else "Opening Word document…")
            is DocState.Failed -> DocumentErrorState(
                message = s.message, zh = zh, onRetry = { attempt += 1 }, onOpenExternal = onOpenExternal,
            )
            is DocState.Ready -> {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .padding(horizontal = 12.dp),
                ) {
                    Column(
                        Modifier
                            .fillMaxSize()
                            .clip(RoundedCornerShape(18.dp))
                            .background(Color(0xFFFBF8EF))
                            .border(1.dp, Color.White.copy(alpha = 0.4f), RoundedCornerShape(18.dp))
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 20.dp, vertical = 20.dp),
                    ) {
                        SelectionContainer {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                s.data.forEachIndexed { index, para ->
                                    val heading = when {
                                        para.style.equals("Title", true) -> 1
                                        para.style.startsWith("Heading", true) ->
                                            para.style.filter { it.isDigit() }.toIntOrNull()?.coerceIn(1, 3) ?: 1
                                        para.style in setOf("1", "2", "3") -> para.style.toInt()
                                        else -> 0
                                    }
                                    when {
                                        heading == 1 -> WeText(
                                            text = para.text,
                                            style = WeTheme.type.title2.copy(fontWeight = FontWeight.Bold),
                                            color = ViewerInk,
                                            modifier = Modifier.padding(top = if (index == 0) 0.dp else 8.dp),
                                        )
                                        heading > 1 -> WeText(
                                            text = para.text,
                                            style = WeTheme.type.title3.copy(fontWeight = FontWeight.SemiBold),
                                            color = ViewerInk,
                                            modifier = Modifier.padding(top = 6.dp),
                                        )
                                        else -> {
                                            val bullet = para.text.startsWith("•") || para.text.startsWith("- ") || para.text.startsWith("· ")
                                            WeText(
                                                text = if (bullet) para.text else para.text,
                                                style = WeTheme.type.body.copy(lineHeight = 25.sp),
                                                color = ViewerInk,
                                                modifier = Modifier.padding(start = if (bullet) 6.dp else 0.dp),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        Spacer(Modifier.height(18.dp))
                    }
                }
                Spacer(Modifier.height(14.dp))
            }
        }
    }
}

/* ------------------------------ Excel (xlsx) ------------------------------ */

private data class XlsxSheet(val name: String, val rows: List<List<String>>)

private fun parseXlsx(file: File): List<XlsxSheet> {
    ZipFile(file).use { zip ->
        val shared = readSharedStrings(zip)
        val rels = mutableMapOf<String, String>()
        zip.getEntry("xl/_rels/workbook.xml.rels")?.let { entry ->
            val p = Xml.newPullParser()
            p.setInput(zip.getInputStream(entry), "UTF-8")
            var ev = p.eventType
            while (ev != XmlPullParser.END_DOCUMENT) {
                if (ev == XmlPullParser.START_TAG && p.name == "Relationship") {
                    val id = p.getAttributeValue(null, "Id") ?: p.getAttributeValue(null, "id")
                    val target = p.getAttributeValue(null, "Target")
                    if (id != null && target != null) rels[id] = target
                }
                ev = p.next()
            }
        }
        val sheets = mutableListOf<Pair<String, String>>()
        zip.getEntry("xl/workbook.xml")?.let { entry ->
            val p = Xml.newPullParser()
            p.setInput(zip.getInputStream(entry), "UTF-8")
            var ev = p.eventType
            while (ev != XmlPullParser.END_DOCUMENT) {
                if (ev == XmlPullParser.START_TAG && p.name == "sheet") {
                    val name = p.getAttributeValue(null, "name") ?: "Sheet"
                    val rid = p.getAttributeValue(null, "r:id") ?: p.getAttributeValue(null, "id")
                    val target = rid?.let { rels[it] }
                    if (target != null) sheets += name to target
                }
                ev = p.next()
            }
        }
        if (sheets.isEmpty()) {
            zip.entries().asSequence()
                .filter { it.name.matches(Regex("xl/worksheets/sheet\\d+\\.xml")) }
                .sortedBy { it.name }
                .forEachIndexed { idx, entry -> sheets += "Sheet${idx + 1}" to entry.name.removePrefix("xl/") }
        }
        val out = mutableListOf<XlsxSheet>()
        sheets.forEach { (name, target) ->
            val path = when {
                target.startsWith("/") -> target.removePrefix("/")
                target.startsWith("xl/") -> target
                else -> "xl/$target"
            }
            val entry = zip.getEntry(path)
                ?: zip.entries().asSequence().firstOrNull { it.name == path || it.name.endsWith(target) }
                ?: return@forEach
            val rows = parseSheetRows(zip.getInputStream(entry), shared)
            if (rows.isNotEmpty()) out += XlsxSheet(name, rows)
        }
        if (out.isEmpty()) throw IllegalStateException("未找到工作表")
        return out
    }
}

private fun readSharedStrings(zip: ZipFile): List<String> {
    val entry = zip.getEntry("xl/sharedStrings.xml") ?: return emptyList()
    val p = Xml.newPullParser()
    p.setInput(zip.getInputStream(entry), "UTF-8")
    val list = mutableListOf<String>()
    var inSi = false
    var inText = false
    val sb = StringBuilder()
    var ev = p.eventType
    while (ev != XmlPullParser.END_DOCUMENT) {
        when (ev) {
            XmlPullParser.START_TAG -> when (p.name) {
                "si" -> { inSi = true; sb.setLength(0) }
                "t" -> if (inSi) inText = true
            }
            XmlPullParser.TEXT -> if (inSi && inText) sb.append(p.text.orEmpty())
            XmlPullParser.END_TAG -> when (p.name) {
                "t" -> inText = false
                "si" -> if (inSi) {
                    list += sb.toString()
                    inSi = false
                    inText = false
                }
                else -> Unit
            }
        }
        ev = p.next()
    }
    return list
}

private fun excelColIndex(ref: String?): Int? {
    val letters = ref?.takeWhile { it.isLetter() }?.uppercase() ?: return null
    if (letters.isEmpty()) return null
    var idx = 0
    for (ch in letters) idx = idx * 26 + (ch - 'A' + 1)
    return idx - 1
}

private fun parseSheetRows(input: InputStream, shared: List<String>): List<List<String>> {
    val p = Xml.newPullParser()
    p.setInput(input, "UTF-8")
    val rows = mutableListOf<MutableList<String>>()
    var currentRow: MutableList<String>? = null
    var cellCol = 0
    var cellType = ""
    var inCell = false
    var inInlineStr = false
    var inValue = false
    var inInlineText = false
    val cellText = StringBuilder()
    var ev = p.eventType
    while (ev != XmlPullParser.END_DOCUMENT) {
        when (ev) {
            XmlPullParser.START_TAG -> when (p.name) {
                "row" -> {
                    currentRow = mutableListOf()
                    rows += currentRow!!
                }
                "c" -> {
                    inCell = true
                    cellType = p.getAttributeValue(null, "t") ?: ""
                    val ref = p.getAttributeValue(null, "r")
                    cellCol = excelColIndex(ref) ?: (currentRow?.size ?: 0)
                    cellText.setLength(0)
                    inInlineStr = false
                    inValue = false
                    inInlineText = false
                }
                "v" -> if (inCell) inValue = true
                "is" -> if (inCell) inInlineStr = true
                "t" -> if (inCell && inInlineStr) inInlineText = true
            }
            XmlPullParser.TEXT -> if (inCell && (inValue || inInlineText)) cellText.append(p.text.orEmpty())
            XmlPullParser.END_TAG -> when (p.name) {
                "v" -> inValue = false
                "t" -> inInlineText = false
                "c" -> {
                    if (inCell) {
                        val raw = cellText.toString().trim()
                        val value = when (cellType) {
                            "s" -> raw.toIntOrNull()?.let { shared.getOrNull(it) } ?: ""
                            "b" -> if (raw == "1") "TRUE" else "FALSE"
                            else -> raw
                        }
                        val row = currentRow
                        if (row != null) {
                            while (row.size <= cellCol) row += ""
                            row[cellCol] = value
                        }
                    }
                    inCell = false
                    inInlineStr = false
                    inValue = false
                    inInlineText = false
                }
                "row" -> currentRow = null
                "is" -> inInlineStr = false
                else -> Unit
            }
        }
        ev = p.next()
    }
    return rows.filter { row -> row.any { it.isNotBlank() } }.map { it.toList() }
}

@Composable
private fun XlsxViewerScreen(
    file: File,
    title: String,
    zh: Boolean,
    onBack: () -> Unit,
    onOpenExternal: () -> Unit,
) {
    var state by remember(file.absolutePath) { mutableStateOf<DocState<List<XlsxSheet>>>(DocState.Loading) }
    var attempt by remember { mutableIntStateOf(0) }
    var sheetIndex by remember { mutableIntStateOf(0) }
    LaunchedEffect(file.absolutePath, attempt) {
        state = DocState.Loading
        state = withContext(Dispatchers.IO) {
            runCatching { parseXlsx(file) }.fold(
                onSuccess = { DocState.Ready(it) },
                onFailure = { DocState.Failed(if (zh) "表格解析失败，文件可能已损坏" else "Couldn't read this spreadsheet") },
            )
        }
    }
    val ready = state as? DocState.Ready
    ViewerScaffold(
        title = title,
        subtitle = if (ready != null) {
            "${viewerKindLabel("xlsx", zh)} · ${ready.data.size} ${if (zh) "个工作表" else "sheets"}"
        } else {
            viewerKindLabel("xlsx", zh)
        },
        zh = zh,
        onBack = onBack,
        onOpenExternal = onOpenExternal,
    ) {
        when (val s = state) {
            DocState.Loading -> DocumentSkeleton(if (zh) "正在解析 Excel 表格…" else "Opening spreadsheet…")
            is DocState.Failed -> DocumentErrorState(
                message = s.message, zh = zh, onRetry = { attempt += 1 }, onOpenExternal = onOpenExternal,
            )
            is DocState.Ready -> {
                val sheets = s.data
                val safeIndex = sheetIndex.coerceIn(0, sheets.lastIndex)
                val rows = sheets[safeIndex].rows
                val maxCols = rows.maxOfOrNull { it.size }?.coerceIn(1, 40) ?: 1
                val header = rows.firstOrNull() ?: emptyList()
                val body = rows.drop(1)
                if (sheets.size > 1) {
                    LazyRow(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        itemsIndexed(sheets) { index, sheet ->
                            val selected = index == safeIndex
                            Box(
                                Modifier
                                    .clip(CircleShape)
                                    .background(if (selected) ViewerSand else Color.White.copy(alpha = 0.10f))
                                    .border(1.dp, if (selected) Color.Transparent else Color.White.copy(alpha = 0.18f), CircleShape)
                                    .pressable(onClick = { sheetIndex = index })
                                    .padding(horizontal = 14.dp, vertical = 8.dp),
                            ) {
                                WeText(
                                    text = sheet.name,
                                    style = WeTheme.type.caption1,
                                    color = if (selected) Color(0xFF141A17) else Color.White,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }
                val cellWidth = 118.dp
                val indexWidth = 46.dp
                val tableWidth = indexWidth + cellWidth * maxCols
                val hScroll = rememberScrollState()
                Box(
                    Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .padding(horizontal = 10.dp, vertical = 8.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color(0xFFFCF9F0))
                        .border(1.dp, Color.White.copy(alpha = 0.35f), RoundedCornerShape(16.dp)),
                ) {
                    Box(Modifier.fillMaxSize().horizontalScroll(hScroll)) {
                        Column(Modifier.width(tableWidth).fillMaxHeight()) {
                            // 表头行固定
                            Row(
                                Modifier
                                    .width(tableWidth)
                                    .height(40.dp)
                                    .background(Color(0xFFE7DAB8)),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Box(Modifier.width(indexWidth).height(40.dp), contentAlignment = Alignment.Center) {
                                    WeText(text = "#", style = WeTheme.type.caption2.copy(fontWeight = FontWeight.Bold), color = Color(0xFF6B5B3E))
                                }
                                repeat(maxCols) { col ->
                                    Box(
                                        Modifier
                                            .width(cellWidth)
                                            .height(40.dp)
                                            .padding(horizontal = 8.dp),
                                        contentAlignment = Alignment.CenterStart,
                                    ) {
                                        WeText(
                                            text = header.getOrNull(col).orEmpty(),
                                            style = WeTheme.type.caption1.copy(fontWeight = FontWeight.SemiBold),
                                            color = Color(0xFF3A2F1C),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }
                            LazyColumn(Modifier.width(tableWidth).weight(1f)) {
                                itemsIndexed(body) { rIdx, row ->
                                    Row(
                                        Modifier
                                            .width(tableWidth)
                                            .height(38.dp)
                                            .background(if (rIdx % 2 == 0) Color(0xFFFCF9F0) else Color(0xFFF6F0E2)),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Box(
                                            Modifier
                                                .width(indexWidth)
                                                .height(38.dp)
                                                .background(Color(0xFFF0E9D8)),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            WeText(
                                                text = "${rIdx + 2}",
                                                style = WeTheme.type.caption2,
                                                color = Color(0xFF8A7A5C),
                                            )
                                        }
                                        repeat(maxCols) { col ->
                                            Box(
                                                Modifier
                                                    .width(cellWidth)
                                                    .height(38.dp)
                                                    .border(0.5.dp, Color(0xFFE8E0CD))
                                                    .padding(horizontal = 8.dp),
                                                contentAlignment = Alignment.CenterStart,
                                            ) {
                                                WeText(
                                                    text = row.getOrNull(col).orEmpty(),
                                                    style = WeTheme.type.caption1,
                                                    color = ViewerInk,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                            }
                                        }
                                    }
                                }
                                item { Spacer(Modifier.height(12.dp)) }
                            }
                        }
                    }
                }
                WeText(
                    text = if (zh) {
                        "${sheets[safeIndex].name} · ${rows.size} 行 × $maxCols 列 · 可左右滑动查看"
                    } else {
                        "${sheets[safeIndex].name} · ${rows.size} rows × $maxCols columns · swipe sideways"
                    },
                    style = WeTheme.type.caption2,
                    color = Color.White.copy(alpha = 0.5f),
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                )
            }
        }
    }
}

/* ------------------------------ PPT (pptx) ------------------------------ */

private data class PptxSlide(val index: Int, val paragraphs: List<String>)

private fun parsePptx(file: File): List<PptxSlide> {
    ZipFile(file).use { zip ->
        val entries = zip.entries().asSequence()
            .filter { it.name.matches(Regex("ppt/slides/slide\\d+\\.xml")) }
            .sortedBy { it.name.removePrefix("ppt/slides/slide").removeSuffix(".xml").toIntOrNull() ?: 0 }
            .toList()
        if (entries.isEmpty()) throw IllegalStateException("未找到幻灯片")
        return entries.mapIndexed { idx, entry ->
            val p = Xml.newPullParser()
            p.setInput(zip.getInputStream(entry), "UTF-8")
            val paras = mutableListOf<String>()
            val sb = StringBuilder()
            var inP = false
            var inText = false
            var ev = p.eventType
            while (ev != XmlPullParser.END_DOCUMENT) {
                when (ev) {
                    XmlPullParser.START_TAG -> when (p.name) {
                        "a:p", "p" -> { inP = true; inText = false; sb.setLength(0) }
                        "a:t", "t" -> if (inP) inText = true
                        "a:br", "br" -> if (inP) sb.append('\n')
                    }
                    XmlPullParser.TEXT -> if (inP && inText) sb.append(p.text.orEmpty())
                    XmlPullParser.END_TAG -> when (p.name) {
                        "a:t", "t" -> inText = false
                        "a:p", "p" -> if (inP) {
                            val text = sb.toString().trim()
                            if (text.isNotBlank()) paras += text
                            inP = false
                            inText = false
                        }
                        else -> Unit
                    }
                }
                ev = p.next()
            }
            PptxSlide(idx + 1, paras)
        }
    }
}

@Composable
private fun PptxViewerScreen(
    file: File,
    title: String,
    zh: Boolean,
    onBack: () -> Unit,
    onOpenExternal: () -> Unit,
) {
    var state by remember(file.absolutePath) { mutableStateOf<DocState<List<PptxSlide>>>(DocState.Loading) }
    var attempt by remember { mutableIntStateOf(0) }
    LaunchedEffect(file.absolutePath, attempt) {
        state = DocState.Loading
        state = withContext(Dispatchers.IO) {
            runCatching { parsePptx(file) }.fold(
                onSuccess = { DocState.Ready(it) },
                onFailure = { DocState.Failed(if (zh) "演示文稿解析失败，文件可能已损坏" else "Couldn't read this presentation") },
            )
        }
    }
    val ready = state as? DocState.Ready
    ViewerScaffold(
        title = title,
        subtitle = if (ready != null) "${viewerKindLabel("pptx", zh)} · ${ready.data.size} ${if (zh) "页" else "slides"}" else viewerKindLabel("pptx", zh),
        zh = zh,
        onBack = onBack,
        onOpenExternal = onOpenExternal,
    ) {
        when (val s = state) {
            DocState.Loading -> DocumentSkeleton(if (zh) "正在解析演示文稿…" else "Opening presentation…")
            is DocState.Failed -> DocumentErrorState(
                message = s.message, zh = zh, onRetry = { attempt += 1 }, onOpenExternal = onOpenExternal,
            )
            is DocState.Ready -> {
                val slides = s.data
                var current by remember { mutableIntStateOf(0) }
                Box(
                    Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .pointerInput(slides.size) {
                            var drag = 0f
                            detectHorizontalDragGestures(
                                onDragStart = { drag = 0f },
                                onDragCancel = { drag = 0f },
                                onHorizontalDrag = { change, amount ->
                                    change.consume()
                                    drag += amount
                                },
                                onDragEnd = {
                                    if (drag < -70f && current < slides.lastIndex) current += 1
                                    else if (drag > 70f && current > 0) current -= 1
                                    drag = 0f
                                },
                            )
                        },
                ) {
                    Column(
                        Modifier
                            .fillMaxSize()
                            .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 104.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Crossfade(targetState = current, animationSpec = tween(200), label = "pptxSlide") { idx ->
                            val slide = slides[idx.coerceIn(0, slides.lastIndex)]
                            val isTitle = slide.paragraphs.size > 1
                            Box(
                                Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(22.dp))
                                    .background(Brush.linearGradient(listOf(Color(0xFFFDFAF1), Color(0xFFF0E8D5))))
                                    .border(1.dp, Color.White.copy(alpha = 0.55f), RoundedCornerShape(22.dp))
                                    .padding(horizontal = 24.dp, vertical = 22.dp),
                            ) {
                                Column(Modifier.fillMaxWidth().heightIn(min = 280.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Box(
                                            Modifier
                                                .clip(CircleShape)
                                                .background(Color(0xFF1F3A2F))
                                                .padding(horizontal = 11.dp, vertical = 5.dp),
                                        ) {
                                            WeText(
                                                text = "%02d / %02d".format(slide.index, slides.size),
                                                style = WeTheme.type.caption1,
                                                color = Color(0xFFF4EFDF),
                                            )
                                        }
                                        Spacer(Modifier.weight(1f))
                                        Box(
                                            Modifier
                                                .width(38.dp)
                                                .height(3.dp)
                                                .clip(CircleShape)
                                                .background(ViewerSand),
                                        )
                                    }
                                    Spacer(Modifier.height(20.dp))
                                    SelectionContainer {
                                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                            if (slide.paragraphs.isEmpty()) {
                                                WeText(
                                                    text = if (zh) "（此页无文字内容）" else "(No text on this slide)",
                                                    style = WeTheme.type.subhead,
                                                    color = ViewerInk.copy(alpha = 0.5f),
                                                )
                                            } else {
                                                slide.paragraphs.forEachIndexed { pIdx, para ->
                                                    if (isTitle && pIdx == 0) {
                                                        WeText(
                                                            text = para,
                                                            style = WeTheme.type.title2.copy(fontWeight = FontWeight.Bold, lineHeight = 34.sp),
                                                            color = Color(0xFF1B2B23),
                                                        )
                                                    } else {
                                                        val line = if (isTitle) "•  $para" else para
                                                        WeText(
                                                            text = line,
                                                            style = if (!isTitle && pIdx == 0) {
                                                                WeTheme.type.title3.copy(fontWeight = FontWeight.SemiBold, lineHeight = 32.sp)
                                                            } else {
                                                                WeTheme.type.headline.copy(fontWeight = FontWeight.Normal, lineHeight = 30.sp)
                                                            },
                                                            color = ViewerInk,
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        Spacer(Modifier.height(16.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            repeat(slides.size) { index ->
                                Box(
                                    Modifier
                                        .size(width = if (index == current) 18.dp else 6.dp, height = 6.dp)
                                        .clip(CircleShape)
                                        .background(if (index == current) ViewerSand else Color.White.copy(alpha = 0.25f)),
                                )
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        WeText(
                            text = if (zh) "左右滑动或点击下方按钮切换幻灯片" else "Swipe or use the buttons to change slides",
                            style = WeTheme.type.caption2,
                            color = Color.White.copy(alpha = 0.42f),
                        )
                    }
                    GlassPagerBar(
                        current = current,
                        total = slides.size,
                        zh = zh,
                        onPrev = { if (current > 0) current -= 1 },
                        onNext = { if (current < slides.lastIndex) current += 1 },
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(bottom = 20.dp),
                    )
                }
            }
        }
    }
}

/* ------------------------------ PDF ------------------------------ */

private class PdfHandle(file: File) {
    private val pfd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
    private val renderer = PdfRenderer(pfd)
    val pageCount: Int = renderer.pageCount
    private val lock = Any()

    fun renderPage(index: Int, targetWidth: Int): Bitmap? = synchronized(lock) {
        if (index !in 0 until pageCount) return null
        val page = renderer.openPage(index)
        try {
            val ratio = if (page.width > 0) page.height.toFloat() / page.width.toFloat() else 1.414f
            val w = targetWidth.coerceIn(240, 2200)
            val h = (w * ratio).toInt().coerceAtLeast(240)
            val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            bitmap.eraseColor(android.graphics.Color.WHITE)
            page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
            bitmap
        } finally {
            page.close()
        }
    }

    fun close() {
        synchronized(lock) {
            runCatching { renderer.close() }
            runCatching { pfd.close() }
        }
    }
}

@Composable
private fun PdfViewerScreen(
    file: File,
    title: String,
    zh: Boolean,
    onBack: () -> Unit,
    onOpenExternal: () -> Unit,
) {
    var handle by remember(file.absolutePath) { mutableStateOf<Result<PdfHandle>?>(null) }
    LaunchedEffect(file.absolutePath) {
        handle = withContext(Dispatchers.IO) { runCatching { PdfHandle(file) } }
    }
    val loaded = handle
    val doc = loaded?.getOrNull()
    DisposableEffect(doc) {
        onDispose { doc?.close() }
    }
    var zoom by remember { mutableFloatStateOf(1f) }
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    var current by remember { mutableIntStateOf(0) }
    LaunchedEffect(listState, doc) {
        snapshotFlow { listState.firstVisibleItemIndex }.collect { current = it }
    }
    ViewerScaffold(
        title = title,
        subtitle = if (doc != null) "PDF · ${doc.pageCount} ${if (zh) "页" else "pages"}" else "PDF",
        zh = zh,
        onBack = onBack,
        onOpenExternal = onOpenExternal,
    ) {
        when {
            loaded == null -> DocumentSkeleton(if (zh) "正在打开 PDF…" else "Opening PDF…")
            loaded.isFailure -> DocumentErrorState(
                message = if (zh) "PDF 无法打开或文件已损坏" else "Cannot open this PDF",
                zh = zh,
                onRetry = null,
                onOpenExternal = onOpenExternal,
            )
            doc != null && doc.pageCount == 0 -> DocumentErrorState(
                message = if (zh) "PDF 没有页面" else "This PDF has no pages",
                zh = zh,
                onRetry = null,
                onOpenExternal = onOpenExternal,
            )
            doc != null -> {
                BoxWithConstraints(
                    Modifier
                        .fillMaxWidth()
                        .weight(1f),
                ) {
                    val density = LocalDensity.current
                    val baseWidthDp = (maxWidth - 24.dp).coerceAtLeast(200.dp)
                    val pageWidthDp = baseWidthDp * zoom
                    val targetWidthPx = with(density) { pageWidthDp.toPx() }.toInt().coerceIn(400, 2200)
                    val hScroll = rememberScrollState()
                    Box(
                        Modifier
                            .fillMaxSize()
                            .horizontalScroll(hScroll),
                    ) {
                        LazyColumn(
                            state = listState,
                            modifier = Modifier
                                .width(pageWidthDp + 24.dp)
                                .fillMaxHeight(),
                            contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 6.dp, bottom = 96.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            itemsIndexed(List(doc.pageCount) { it }) { index, _ ->
                                val bitmap by produceState<ImageBitmap?>(null, doc, index, targetWidthPx) {
                                    value = withContext(Dispatchers.IO) {
                                        runCatching { doc.renderPage(index, targetWidthPx)?.asImageBitmap() }.getOrNull()
                                    }
                                }
                                val bmp = bitmap
                                if (bmp != null) {
                                    Image(
                                        bitmap = bmp,
                                        contentDescription = if (zh) "第 ${index + 1} 页" else "Page ${index + 1}",
                                        contentScale = ContentScale.Fit,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(6.dp))
                                            .border(1.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(6.dp)),
                                    )
                                } else {
                                    Box(
                                        Modifier
                                            .fillMaxWidth()
                                            .height(520.dp)
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(Color(0xFFFBF8EF)),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                            VideoSpinner(Modifier.size(28.dp))
                                            Spacer(Modifier.height(10.dp))
                                            WeText(
                                                text = if (zh) "正在渲染第 ${index + 1} 页…" else "Rendering page ${index + 1}…",
                                                style = WeTheme.type.caption2,
                                                color = Color(0xFF5E6B62),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                    GlassPagerBar(
                        current = current.coerceIn(0, (doc.pageCount - 1).coerceAtLeast(0)),
                        total = doc.pageCount,
                        zh = zh,
                        onPrev = {
                            if (current > 0) scope.launch { listState.animateScrollToItem(current - 1) }
                        },
                        onNext = {
                            if (current < doc.pageCount - 1) scope.launch { listState.animateScrollToItem(current + 1) }
                        },
                        extraLabel = "${(zoom * 100).toInt()}%",
                        onExtra = {
                            zoom = when (zoom) {
                                1f -> 1.5f
                                1.5f -> 2f
                                else -> 1f
                            }
                        },
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(bottom = 20.dp),
                    )
                }
            }
        }
    }
}

/** PDF / PPT 通用的底部玻璃翻页条：上一页 / 页码 / 下一页 / 可选额外按钮（如缩放）。 */
@Composable
private fun GlassPagerBar(
    current: Int,
    total: Int,
    zh: Boolean,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    modifier: Modifier = Modifier,
    extraLabel: String? = null,
    onExtra: (() -> Unit)? = null,
) {
    Row(
        modifier
            .clip(CircleShape)
            .background(Color(0xCC0E1714))
            .border(1.dp, Color.White.copy(alpha = 0.14f), CircleShape)
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Box(
            Modifier
                .size(40.dp)
                .weLiquidGlassCircle(onDark = true)
                .pressable(enabled = current > 0, onClick = onPrev, scaleDown = 0.9f),
            contentAlignment = Alignment.Center,
        ) {
            WeIcon(
                WeIcons.ChevronRight,
                contentDescription = if (zh) "上一页" else "Previous",
                size = 17.dp,
                tint = Color.White.copy(alpha = if (current > 0) 1f else 0.3f),
                modifier = Modifier.graphicsLayer { rotationZ = 180f },
            )
        }
        WeText(
            text = "${current + 1} / $total",
            style = WeTheme.type.caption1,
            color = Color.White,
            modifier = Modifier.padding(horizontal = 10.dp),
        )
        Box(
            Modifier
                .size(40.dp)
                .weLiquidGlassCircle(onDark = true)
                .pressable(enabled = current < total - 1, onClick = onNext, scaleDown = 0.9f),
            contentAlignment = Alignment.Center,
        ) {
            WeIcon(
                WeIcons.ChevronRight,
                contentDescription = if (zh) "下一页" else "Next",
                size = 17.dp,
                tint = Color.White.copy(alpha = if (current < total - 1) 1f else 0.3f),
            )
        }
        if (extraLabel != null && onExtra != null) {
            Box(
                Modifier
                    .padding(start = 4.dp)
                    .height(40.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.12f))
                    .pressable(onClick = onExtra, scaleDown = 0.95f)
                    .padding(horizontal = 14.dp),
                contentAlignment = Alignment.Center,
            ) {
                WeText(text = extraLabel, style = WeTheme.type.caption1, color = Color.White)
            }
        }
    }
}
