package org.wepo2021.office.feature.workbench

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Paint
import android.graphics.Path as AndroidPath
import android.util.Base64
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.wepo2021.office.core.model.WeDocument
import org.wepo2021.office.core.model.WeDocumentStep
import org.wepo2021.office.core.util.TimeFormat
import org.wepo2021.office.designsystem.material.WeButton
import org.wepo2021.office.designsystem.material.WeButtonVariant
import org.wepo2021.office.designsystem.material.pressable
import org.wepo2021.office.designsystem.material.WeChip
import org.wepo2021.office.designsystem.material.WeDivider
import org.wepo2021.office.designsystem.material.WeEmptyState
import org.wepo2021.office.designsystem.material.WeHeader
import org.wepo2021.office.designsystem.material.WeIcon
import org.wepo2021.office.designsystem.material.WeIconButton
import org.wepo2021.office.designsystem.material.WeIcons
import org.wepo2021.office.designsystem.material.WeInlineMessage
import org.wepo2021.office.designsystem.material.WeScreen
import org.wepo2021.office.designsystem.material.WeSectionLabel
import org.wepo2021.office.designsystem.material.WeSegmented
import org.wepo2021.office.designsystem.material.WeSheet
import org.wepo2021.office.designsystem.material.WeText
import org.wepo2021.office.designsystem.material.WeTextField
import org.wepo2021.office.designsystem.theme.WeTheme
import org.wepo2021.office.designsystem.token.WeRadius

/**
 * 公文流转：列表（全部/待我办理/已归档）、详情时间线、同意与退回、签发手写签名、退回重提、发起公文。
 * 与网页版一致：当前节点负责人或管理员才能流转；签发节点必须提交手写签名；已退回只能由拟稿人/管理员重新提交。
 */
@Composable
fun DocumentsScreen(
    documents: List<WeDocument>,
    meId: String,
    isAdmin: Boolean,
    busy: Boolean,
    notice: String?,
    onBack: () -> Unit,
    onCreate: (title: String, type: String, secrecy: String, content: String) -> Unit,
    onAction: (WeDocument, Boolean, String, String?) -> Unit,
    onResubmit: (WeDocument) -> Unit,
    modifier: Modifier = Modifier,
    listState: androidx.compose.foundation.lazy.LazyListState = androidx.compose.foundation.lazy.rememberLazyListState(),
    /** 外部（全局搜索/链接）直达某份公文详情。 */
    openDocId: String? = null,
) {
    val colors = WeTheme.colors
    val filterState = org.wepo2021.office.designsystem.material.rememberPageState("documents-filter") { 0 }
    var filter by filterState
    val queryState = org.wepo2021.office.designsystem.material.rememberPageState("documents-query") { "" }
    var query by queryState
    var selectedId by remember(openDocId) { mutableStateOf(openDocId) }
    var creating by remember { mutableStateOf(false) }
    val filters = listOf("全部", "待我办理", "已归档")

    val filtered = documents.filter { doc ->
        val todoOk = when (filter) {
            1 -> canAct(doc, meId, isAdmin)
            2 -> doc.status == "已归档" || doc.status == "已签发"
            else -> true
        }
        val queryOk = query.isBlank() || doc.title.contains(query, true) || doc.docNo.contains(query, true)
        todoOk && queryOk
    }

    WeScreen(
        modifier = modifier,
        header = {
            WeHeader(
                onBack = onBack,
                title = "公文流转",
                meta = "${documents.size} 份公文",
                actions = {
                    Row {
                        WeIconButton(label = "发起公文", onClick = { creating = true }) {
                            WeIcon(WeIcons.Plus, contentDescription = null, size = 20.dp, tint = colors.headerInk)
                        }
                    }
                },
            )
        },
    ) {
        Column(Modifier.fillMaxSize().padding(horizontal = 14.dp)) {
            Spacer(Modifier.height(10.dp))
            WeTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = "搜索标题或文号",
                maxLength = 40,
            )
            Spacer(Modifier.height(10.dp))
            WeSegmented(
                options = filters,
                selectedIndex = filter,
                onSelect = { filter = it },
                fillWidth = true,
                modifier = Modifier.fillMaxWidth(),
            )
            notice?.let {
                Spacer(Modifier.height(10.dp))
                WeInlineMessage(text = it)
            }
            Spacer(Modifier.height(12.dp))
            if (filtered.isEmpty()) {
                WeEmptyState(
                    title = "没有公文",
                    hint = "换个筛选条件，或者发起一份新公文。",
                    actionText = "发起公文",
                    onAction = { creating = true },
                )
            } else {
                LazyColumn(
                    Modifier.fillMaxSize(),
                    state = listState,
                    contentPadding = PaddingValues(bottom = 28.dp),
                ) {
                    items(filtered, key = { it.id }) { doc ->
                        DocumentRow(doc = doc, onClick = { selectedId = doc.id })
                        WeDivider()
                    }
                }
            }
        }

        val selected = filtered.firstOrNull { it.id == selectedId } ?: documents.firstOrNull { it.id == selectedId }
        if (selected != null) {
            DocumentDetailSheet(
                doc = selected,
                meId = meId,
                isAdmin = isAdmin,
                busy = busy,
                notice = notice,
                onDismiss = { selectedId = null },
                onAction = onAction,
                onResubmit = onResubmit,
            )
        }

        if (creating) {
            CreateDocumentSheet(
                busy = busy,
                onDismiss = { creating = false },
                onSubmit = { title, type, secrecy, content ->
                    creating = false
                    onCreate(title, type, secrecy, content)
                },
            )
        }
    }
}

@Composable
private fun DocumentDetailSheet(
    doc: WeDocument,
    meId: String,
    isAdmin: Boolean,
    busy: Boolean,
    notice: String?,
    onDismiss: () -> Unit,
    onAction: (WeDocument, Boolean, String, String?) -> Unit,
    onResubmit: (WeDocument) -> Unit,
) {
    val colors = WeTheme.colors
    val currentStep = currentStepOf(doc)
    val actionable = canAct(doc, meId, isAdmin)
    val resubmittable = canResubmit(doc, meId, isAdmin)
    val signatureNeeded = actionable && currentStep?.name == "签发"
    var comment by remember(doc.id) { mutableStateOf("") }
    var strokes by remember(doc.id) { mutableStateOf<List<List<Offset>>>(emptyList()) }
    var canvasSize by remember(doc.id) { mutableStateOf(IntSize.Zero) }
    var signError by remember(doc.id) { mutableStateOf<String?>(null) }

    WeSheet(
        onDismiss = onDismiss,
        title = doc.title,
        subtitle = listOfNotNull(
            doc.docNo.ifBlank { null },
            doc.type,
            doc.status,
        ).joinToString(" · "),
    ) {
        LazyColumn(Modifier.fillMaxWidth().height(320.dp)) {
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    WeChip(text = doc.secrecy)
                    WeChip(text = doc.status)
                    WeChip(text = "${doc.steps.size} 个节点")
                }
                Spacer(Modifier.height(8.dp))
                WeText(
                    text = "拟稿人 ${doc.authorName.ifBlank { "—" }} · ${TimeFormat.full(doc.createdAt)}",
                    style = WeTheme.type.caption2,
                    color = colors.ink3,
                )
                currentStep?.let { step ->
                    Spacer(Modifier.height(2.dp))
                    WeText(
                        text = "当前节点：${step.name}${if (step.userName.isNotBlank()) " · ${step.userName}" else ""}",
                        style = WeTheme.type.caption1,
                        color = colors.ink2,
                    )
                }
                if (doc.content.isNotBlank()) {
                    Spacer(Modifier.height(10.dp))
                    WeText(text = doc.content, style = WeTheme.type.subhead, color = colors.ink)
                }
                if (doc.attachments.isNotEmpty()) {
                    Spacer(Modifier.height(10.dp))
                    WeText(
                        text = "附件：${doc.attachments.joinToString("、")}",
                        style = WeTheme.type.caption1,
                        color = colors.ink2,
                    )
                }
                if (!doc.signature.isNullOrBlank()) {
                    Spacer(Modifier.height(10.dp))
                    WeText(text = "签发签名", style = WeTheme.type.caption2, color = colors.ink3)
                    Spacer(Modifier.height(4.dp))
                    SignatureImage(
                        dataUrl = doc.signature.orEmpty(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(84.dp)
                            .clip(RoundedCornerShape(WeRadius.r8))
                            .background(Color.White)
                            .border(1.dp, colors.line, RoundedCornerShape(WeRadius.r8)),
                    )
                }
                Spacer(Modifier.height(12.dp))
                WeSectionLabel(text = "流转进度")
                Spacer(Modifier.height(4.dp))
            }
            items(doc.steps) { step -> StepRow(step) }
        }

        notice?.let {
            Spacer(Modifier.height(8.dp))
            WeInlineMessage(text = it)
        }

        if (actionable) {
            Spacer(Modifier.height(6.dp))
            WeTextField(
                value = comment,
                onValueChange = { comment = it },
                placeholder = "签署意见（可留空）",
                maxLength = 200,
            )
            if (signatureNeeded) {
                Spacer(Modifier.height(8.dp))
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    WeText(
                        text = "签发需手写签名（在下方区域签名）",
                        style = WeTheme.type.caption1,
                        color = colors.danger,
                        modifier = Modifier.weight(1f),
                    )
                    WeText(
                        text = "清除",
                        style = WeTheme.type.caption1,
                        color = colors.blue,
                        modifier = Modifier
                            .clip(RoundedCornerShape(WeRadius.r8))
                            .pressable(onClick = {
                                strokes = emptyList()
                                signError = null
                            })
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                }
                Spacer(Modifier.height(4.dp))
                SignaturePad(
                    strokes = strokes,
                    modifier = Modifier.onSizeChanged { canvasSize = it },
                    onBegin = { offset ->
                        strokes = strokes + listOf(listOf(offset))
                        signError = null
                    },
                    onAppend = { offset ->
                        val last = strokes.lastOrNull()
                        if (last != null) strokes = strokes.dropLast(1) + listOf(last + offset)
                    },
                )
            }
            signError?.let {
                Spacer(Modifier.height(6.dp))
                WeInlineMessage(text = it)
            }
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                WeButton(
                    text = actionLabel(currentStep?.name, busy),
                    onClick = {
                        if (signatureNeeded) {
                            val dataUrl = buildSignatureDataUrl(strokes, canvasSize)
                            if (dataUrl == null) {
                                signError = "请先在签名区手写签名后再签发。"
                            } else {
                                signError = null
                                onAction(doc, true, comment, dataUrl)
                            }
                        } else {
                            onAction(doc, true, comment, null)
                        }
                    },
                    enabled = !busy,
                    modifier = Modifier.weight(1f),
                )
                WeButton(
                    text = "退回",
                    onClick = { onAction(doc, false, comment, null) },
                    enabled = !busy,
                    variant = WeButtonVariant.Secondary,
                    modifier = Modifier.weight(1f),
                )
            }
        } else if (resubmittable) {
            Spacer(Modifier.height(10.dp))
            WeText(
                text = "公文已被退回，可修改后重新提交，将重新进入拟稿节点流转。",
                style = WeTheme.type.caption1,
                color = colors.ink2,
            )
            Spacer(Modifier.height(8.dp))
            WeButton(
                text = if (busy) "提交中…" else "重新提交",
                onClick = { onResubmit(doc) },
                enabled = !busy,
                modifier = Modifier.fillMaxWidth(),
            )
        } else {
            Spacer(Modifier.height(10.dp))
            WeText(
                text = when {
                    doc.status == "已归档" || doc.status == "已签发" -> "该公文已归档，可在「已归档」中检索查看。"
                    doc.status == "已退回" -> "公文已退回，仅拟稿人或管理员可重新提交。"
                    else -> "当前节点不是你办理，只能查看。"
                },
                style = WeTheme.type.caption1,
                color = colors.ink3,
            )
        }
        Spacer(Modifier.height(8.dp))
    }
}

private fun currentStepOf(doc: WeDocument): WeDocumentStep? =
    doc.steps.firstOrNull { it.status == "current" || it.status == "waiting" }

/** 已归档/已签发/已退回的公文不可继续办理；当前节点负责人或管理员可流转。 */
private fun canAct(doc: WeDocument, meId: String, isAdmin: Boolean): Boolean {
    if (doc.status in setOf("已归档", "已签发", "已退回", "completed", "archived", "rejected")) return false
    val step = currentStepOf(doc) ?: return false
    return step.userId == meId || isAdmin
}

private fun canResubmit(doc: WeDocument, meId: String, isAdmin: Boolean): Boolean =
    doc.status == "已退回" && (doc.authorId == meId || isAdmin)

private fun actionLabel(stepName: String?, busy: Boolean): String = when {
    busy -> "提交中…"
    stepName == "签发" -> "签发"
    stepName == "归档" -> "归档"
    stepName == "核稿" -> "通过核稿"
    stepName == "拟办" -> "完成拟办"
    stepName == "批办" -> "完成批办"
    stepName == "承办" -> "承办完成"
    stepName == "登记" -> "登记完成"
    stepName == "会签" -> "同意会签"
    else -> "同意流转"
}

@Composable
private fun SignaturePad(
    strokes: List<List<Offset>>,
    onBegin: (Offset) -> Unit,
    onAppend: (Offset) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = WeTheme.colors
    Canvas(
        modifier
            .fillMaxWidth()
            .height(140.dp)
            .clip(RoundedCornerShape(WeRadius.r12))
            .background(Color.White)
            .border(1.dp, colors.line, RoundedCornerShape(WeRadius.r12))
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    onBegin(down.position)
                    down.consume()
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed) break
                        onAppend(change.position)
                        change.consume()
                    }
                }
            },
    ) {
        strokes.forEach { stroke ->
            if (stroke.isEmpty()) return@forEach
            if (stroke.size == 1) {
                drawCircle(color = Color(0xFF111111), radius = 2.2f * density, center = stroke.first())
            } else {
                val path = Path()
                path.moveTo(stroke.first().x, stroke.first().y)
                for (index in 1 until stroke.size) {
                    path.lineTo(stroke[index].x, stroke[index].y)
                }
                drawPath(
                    path = path,
                    color = Color(0xFF111111),
                    style = Stroke(
                        width = 3.2f * density,
                        cap = StrokeCap.Round,
                        join = StrokeJoin.Round,
                    ),
                )
            }
        }
    }
}

/** 手写笔迹渲染为 1040×400 的真 PNG（RGBA 8-bit、非隔行），服务端会校验非空白像素。 */
private fun buildSignatureDataUrl(strokes: List<List<Offset>>, canvasSize: IntSize): String? {
    if (strokes.none { it.isNotEmpty() }) return null
    val width = 1040
    val height = 400
    val srcW = canvasSize.width.takeIf { it > 0 } ?: width
    val srcH = canvasSize.height.takeIf { it > 0 } ?: height
    val scaleX = width / srcW.toFloat()
    val scaleY = height / srcH.toFloat()
    val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    val canvas = AndroidCanvas(bitmap)
    val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.BLACK
        style = Paint.Style.STROKE
        strokeWidth = 7f
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.BLACK
        style = Paint.Style.FILL
    }
    strokes.forEach { stroke ->
        if (stroke.isEmpty()) return@forEach
        val first = stroke.first()
        val x = first.x * scaleX
        val y = first.y * scaleY
        if (stroke.size == 1) {
            canvas.drawCircle(x, y, 4f, dotPaint)
        } else {
            val path = AndroidPath()
            path.moveTo(x, y)
            for (index in 1 until stroke.size) {
                val point = stroke[index]
                path.lineTo(point.x * scaleX, point.y * scaleY)
            }
            canvas.drawPath(path, strokePaint)
        }
    }
    val out = java.io.ByteArrayOutputStream()
    val ok = runCatching { bitmap.compress(Bitmap.CompressFormat.PNG, 100, out) }.getOrDefault(false)
    bitmap.recycle()
    if (!ok) return null
    val bytes = out.toByteArray()
    if (bytes.isEmpty()) return null
    return "data:image/png;base64," + Base64.encodeToString(bytes, Base64.NO_WRAP)
}

@Composable
private fun SignatureImage(dataUrl: String, modifier: Modifier = Modifier) {
    val bitmap by produceState<ImageBitmap?>(initialValue = null, dataUrl) {
        value = withContext(Dispatchers.Default) {
            runCatching {
                val payload = dataUrl.substringAfter(',', dataUrl)
                val bytes = Base64.decode(payload, Base64.DEFAULT)
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
            }.getOrNull()
        }
    }
    Box(modifier, contentAlignment = Alignment.Center) {
        bitmap?.let {
            Image(
                bitmap = it,
                contentDescription = "签发签名",
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize().padding(4.dp),
            )
        }
    }
}

@Composable
private fun DocumentRow(doc: WeDocument, onClick: () -> Unit) {
    val colors = WeTheme.colors
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(WeRadius.r8))
            .pressable(onClick = onClick, scaleDown = 0.985f)
            .padding(vertical = 12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            WeText(
                text = doc.title,
                style = WeTheme.type.callout,
                color = colors.ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(8.dp))
            WeChip(
                text = doc.status,
                tone = when (doc.status) {
                    "已归档", "已签发" -> colors.accent
                    "已退回" -> colors.danger
                    else -> colors.ink2
                },
            )
        }
        Spacer(Modifier.height(4.dp))
        val meta = listOfNotNull(
            doc.docNo.ifBlank { null },
            doc.type,
            doc.secrecy,
            TimeFormat.listLabel(doc.createdAt),
        ).joinToString(" · ")
        WeText(text = meta, style = WeTheme.type.caption2, color = colors.ink3, maxLines = 1)
    }
}

@Composable
private fun StepRow(step: WeDocumentStep) {
    val colors = WeTheme.colors
    val tone = when (step.status) {
        "done" -> colors.accent
        "rejected" -> colors.danger
        "current" -> colors.blue
        else -> colors.ink3
    }
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.Top) {
        Box(
            Modifier
                .padding(top = 4.dp)
                .size(8.dp)
                .clip(CircleShape)
                .background(tone),
        )
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                WeText(text = step.name, style = WeTheme.type.subhead, color = colors.ink)
                Spacer(Modifier.width(8.dp))
                WeText(
                    text = when (step.status) {
                        "done" -> "已完成"
                        "rejected" -> "已退回"
                        "current" -> "办理中"
                        else -> "待办理"
                    },
                    style = WeTheme.type.caption2,
                    color = tone,
                )
            }
            val meta = listOfNotNull(
                step.userName.ifBlank { null },
                step.time?.let { TimeFormat.full(it) },
            ).joinToString(" · ")
            if (meta.isNotBlank()) {
                WeText(text = meta, style = WeTheme.type.caption2, color = colors.ink3, maxLines = 1)
            }
            if (step.comment.isNotBlank()) {
                WeText(text = step.comment, style = WeTheme.type.caption1, color = colors.ink2)
            }
        }
    }
}

@Composable
private fun CreateDocumentSheet(
    busy: Boolean,
    onDismiss: () -> Unit,
    onSubmit: (String, String, String, String) -> Unit,
) {
    val colors = WeTheme.colors
    var title by remember { mutableStateOf("") }
    var typeIndex by remember { mutableStateOf(0) }
    var secrecyIndex by remember { mutableStateOf(0) }
    var content by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    val types = listOf("发文", "收文", "签报")
    val secrecies = listOf("公开", "内部", "秘密")

    WeSheet(
        onDismiss = onDismiss,
        title = "发起公文",
        subtitle = "创建后进入拟稿节点，按流程逐级流转；签发节点需要手写签名。",
    ) {
        WeTextField(
            value = title,
            onValueChange = { title = it },
            placeholder = "公文标题",
            maxLength = 80,
        )
        Spacer(Modifier.height(10.dp))
        WeText(text = "类型", style = WeTheme.type.caption1, color = colors.ink3)
        Spacer(Modifier.height(6.dp))
        WeSegmented(
            options = types,
            selectedIndex = typeIndex,
            onSelect = { typeIndex = it },
            fillWidth = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(10.dp))
        WeText(text = "密级", style = WeTheme.type.caption1, color = colors.ink3)
        Spacer(Modifier.height(6.dp))
        WeSegmented(
            options = secrecies,
            selectedIndex = secrecyIndex,
            onSelect = { secrecyIndex = it },
            fillWidth = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(10.dp))
        WeTextField(
            value = content,
            onValueChange = { content = it },
            placeholder = "正文摘要（可留空）",
            maxLength = 500,
        )
        error?.let {
            Spacer(Modifier.height(8.dp))
            WeInlineMessage(text = it)
        }
        Spacer(Modifier.height(14.dp))
        WeButton(
            text = if (busy) "提交中…" else "发起公文",
            onClick = {
                if (title.isBlank()) {
                    error = "请填写公文标题。"
                } else {
                    error = null
                    onSubmit(title.trim(), types[typeIndex], secrecies[secrecyIndex], content.trim())
                }
            },
            enabled = !busy,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(8.dp))
    }
}
